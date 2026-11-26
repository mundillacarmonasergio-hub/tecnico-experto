"""Verificación E2E en dos bases TEMPORALES dentro del servidor analítico.

No modifica el PostgreSQL operacional ni las tablas del Data Warehouse real.
Las bases de prueba se eliminan al finalizar, también si falla una comprobación.
"""
from __future__ import annotations

from contextlib import contextmanager
from datetime import datetime, timedelta, timezone
import os
from pathlib import Path
import subprocess
import sys
from uuid import uuid4

import psycopg
from psycopg import sql

ROOT = Path(__file__).resolve().parents[1]
# Permite ejecutar directamente: python scripts/verify_pipeline_e2e.py
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from etl import sync


def require(condition: bool, message: str) -> None:
    if not condition:
        raise AssertionError(message)


@contextmanager
def use_disposable_databases(source_name: str, warehouse_name: str):
    # Se cambia el ORIGEN para que los SELECT de sync.py NO lean datos reales.
    values = {
        "DB_HOST": os.environ.get("DW_HOST", "127.0.0.1"),
        "DB_PORT": os.environ.get("DW_PORT", "5434"),
        "DB_NAME": source_name,
        "ETL_DB_USER": os.environ["DW_DB_USER"],
        "ETL_DB_PASSWORD": os.environ["DW_DB_PASSWORD"],
        "DW_DB_NAME": warehouse_name,
    }
    old = {key: os.environ.get(key) for key in values}
    try:
        os.environ.update(values)
        yield
    finally:
        for key, previous in old.items():
            if previous is None:
                os.environ.pop(key, None)
            else:
                os.environ[key] = previous


def dbt_build() -> None:
    result = subprocess.run(
        ["dbt", "build", "--profiles-dir", ".", "--project-dir", "."],
        cwd=ROOT, text=True, capture_output=True, check=False,
    )
    if result.returncode:
        print(result.stdout, file=sys.stderr)
        print(result.stderr, file=sys.stderr)
        raise RuntimeError(f"dbt build ha fallado ({result.returncode})")
    lines = [line for line in result.stdout.splitlines() if "Done. PASS=" in line]
    require(bool(lines), "dbt terminó sin mostrar un resumen verificable")
    print("  dbt:", lines[-1].strip())


def create_fixture(db, machines, causes, incidents, moment):
    for ddl in (
        """CREATE TABLE public.machines (
            id UUID PRIMARY KEY, uid TEXT, name TEXT, model TEXT,
            manufacturer TEXT, location TEXT, install_date DATE,
            last_maintenance DATE, active BOOLEAN, created_at TIMESTAMPTZ)""",
        "CREATE TABLE public.causes (id UUID PRIMARY KEY, name TEXT, category TEXT)",
        """CREATE TABLE public.incidents (
            id UUID PRIMARY KEY, machine_id UUID REFERENCES public.machines(id),
            status TEXT, opened_at TIMESTAMPTZ, closed_at TIMESTAMPTZ)""",
        """CREATE TABLE public.incident_resolutions (
            incident_id UUID PRIMARY KEY REFERENCES public.incidents(id),
            cause_id UUID REFERENCES public.causes(id),
            repair_minutes INTEGER, confirmed_at TIMESTAMPTZ)""",
    ):
        db.execute(ddl)

    with db.cursor() as cur:
        cur.executemany(
            """INSERT INTO public.machines
               (id, uid, name, model, manufacturer, location, install_date,
                last_maintenance, active, created_at)
               VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)""",
            [
                (machines[0], "E2E-001", "Prensa de prueba", "X1", "Demo", "Zona A",
                 None, None, True, moment),
                (machines[1], "E2E-002", "Bomba de prueba", "Y2", "Demo", "Zona B",
                 None, None, True, moment),
            ],
        )
        cur.executemany(
            "INSERT INTO public.causes (id,name,category) VALUES (%s,%s,%s)",
            [(causes[0], "Desgaste", "MECANICA"),
             (causes[1], "Sensor", "ELECTRICA")],
        )
        cur.executemany(
            """INSERT INTO public.incidents
               (id,machine_id,status,opened_at,closed_at)
               VALUES (%s,%s,%s,%s,%s)""",
            [
                (incidents[0], machines[0], "CERRADA",
                 moment - timedelta(hours=4), moment - timedelta(hours=3)),
                (incidents[1], machines[0], "ABIERTA",
                 moment - timedelta(hours=1), None),
                (incidents[2], machines[1], "ABIERTA",
                 moment - timedelta(minutes=20), None),
            ],
        )
    db.execute(
        """INSERT INTO public.incident_resolutions
           (incident_id,cause_id,repair_minutes,confirmed_at)
           VALUES (%s,%s,%s,%s)""",
        (incidents[0], causes[0], 25, moment - timedelta(hours=3)),
    )


def raw_counts(db):
    return (
        db.execute("SELECT count(*) FROM raw.machines").fetchone()[0],
        db.execute("SELECT count(*) FROM raw.causes").fetchone()[0],
        db.execute("SELECT count(*) FROM raw.incidents").fetchone()[0],
        db.execute("SELECT count(*) FROM raw.incident_resolutions").fetchone()[0],
        db.execute("SELECT count(*) FROM raw.pipeline_runs").fetchone()[0],
    )


def verify():
    for key in ("DW_DB_USER", "DW_DB_PASSWORD", "DW_DB_NAME"):
        if not os.environ.get(key):
            raise ValueError(f"Falta {key}; carga el .env antes de ejecutar")
    admin_settings = dict(
        host=os.environ.get("DW_HOST", "127.0.0.1"),
        port=int(os.environ.get("DW_PORT", "5434")),
        user=os.environ["DW_DB_USER"],
        password=os.environ["DW_DB_PASSWORD"],
        connect_timeout=5,
    )
    suffix = uuid4().hex[:10]
    src_name, dst_name = f"te_e2e_src_{suffix}", f"te_e2e_dw_{suffix}"
    print("Creando dos bases temporales de prueba...")
    with psycopg.connect(
        dbname=os.environ["DW_DB_NAME"], autocommit=True, **admin_settings
    ) as admin:
        try:
            for db_name in (src_name, dst_name):
                admin.execute(
                    sql.SQL("CREATE DATABASE {}").format(sql.Identifier(db_name))
                )

            machines, causes, incidents = (
                [uuid4() for _ in range(n)] for n in (2, 2, 3)
            )
            now = datetime.now(timezone.utc)
            with psycopg.connect(dbname=src_name, **admin_settings) as source:
                create_fixture(source, machines, causes, incidents, now)

            with use_disposable_databases(src_name, dst_name):
                first = sync.run_sync()
                require(first == {
                    "machines": 2, "causes": 2, "incidents": 3,
                    "incident_resolutions": 1,
                }, f"Carga inicial incorrecta: {first}")
                dbt_build()
                with psycopg.connect(dbname=dst_name, **admin_settings) as dw:
                    require(raw_counts(dw) == (2, 2, 3, 1, 1),
                            "Recuentos Raw iniciales incorrectos")
                    metrics = dw.execute(
                        """SELECT total_incidents,closed_incidents,open_incidents
                           FROM marts.mart_machine_metrics
                           WHERE machine_uid='E2E-001'"""
                    ).fetchone()
                    require(metrics == (2, 1, 1),
                            f"Métricas iniciales incorrectas: {metrics}")
                print("OK: extracción, Raw, Staging y Marts iniciales")

                second = sync.run_sync()
                require(second == first, "La repetición cambió los recuentos")
                with psycopg.connect(dbname=dst_name, **admin_settings) as dw:
                    require(raw_counts(dw) == (2, 2, 3, 1, 2),
                            "La segunda carga ha generado duplicados")
                print("OK: carga idempotente")

                with psycopg.connect(dbname=src_name, **admin_settings) as source:
                    source.execute(
                        """UPDATE public.incidents
                           SET status='CERRADA', closed_at=%s WHERE id=%s""",
                        (now, incidents[1]),
                    )
                    source.execute("DELETE FROM public.incidents WHERE id=%s",
                                   (incidents[2],))
                    source.execute("DELETE FROM public.causes WHERE id=%s",
                                   (causes[1],))
                    source.execute("UPDATE public.machines SET active=false WHERE id=%s",
                                   (machines[1],))
                third = sync.run_sync()
                require(third == {
                    "machines": 2, "causes": 1, "incidents": 2,
                    "incident_resolutions": 1,
                }, f"Cambios o borrados no propagados: {third}")
                dbt_build()
                with psycopg.connect(dbname=dst_name, **admin_settings) as dw:
                    require(raw_counts(dw) == (2, 1, 2, 1, 3),
                            "La tercera carga no refleja los cambios")
                    metrics = dw.execute(
                        """SELECT total_incidents,closed_incidents,open_incidents
                           FROM marts.mart_machine_metrics
                           WHERE machine_uid='E2E-001'"""
                    ).fetchone()
                    require(metrics == (2, 2, 0),
                            f"Métricas desactualizadas: {metrics}")
                    second_machine = dw.execute(
                        """SELECT total_incidents,active
                           FROM marts.mart_machine_metrics
                           WHERE machine_uid='E2E-002'"""
                    ).fetchone()
                    require(second_machine == (0, False),
                            f"Borrado no reflejado: {second_machine}")
                print("OK: actualización, eliminación y recalculo de Marts")

                class BrokenResolutionSpec(sync.TableSpec):
                    @property
                    def insert_sql(self):
                        return (
                            "INSERT INTO raw.incident_resolutions "
                            "(columna_inexistente,cause_id,repair_minutes,confirmed_at) "
                            "VALUES (%s,%s,%s,%s)"
                        )

                previous = sync.TABLES
                sync.TABLES = previous[:-1] + (
                    BrokenResolutionSpec(previous[-1].name, previous[-1].columns),
                )
                try:
                    try:
                        sync.run_sync()
                    except psycopg.errors.UndefinedColumn:
                        pass
                    else:
                        raise AssertionError("No falló el INSERT defectuoso")
                finally:
                    sync.TABLES = previous
                with psycopg.connect(dbname=dst_name, **admin_settings) as dw:
                    require(raw_counts(dw) == (2, 1, 2, 1, 3),
                            "Fallo crítico: una carga parcial no se ha revertido")
                print("OK: ROLLBACK ante error a mitad de carga")
        finally:
            for db_name in (dst_name, src_name):
                admin.execute(
                    sql.SQL("DROP DATABASE IF EXISTS {} WITH (FORCE)").format(
                        sql.Identifier(db_name)
                    )
                )
    print("OK: bases temporales eliminadas; bases reales intactas")
    print("E2E ANALÍTICO: TODAS LAS PRUEBAS SUPERADAS")


if __name__ == "__main__":
    verify()
