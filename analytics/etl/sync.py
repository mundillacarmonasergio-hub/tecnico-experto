"""Snapshot ELT completo desde PostgreSQL operacional al warehouse.

No es CDC ni extracción incremental. Excluye usuarios, mensajes y texto libre.
"""
from __future__ import annotations
from dataclasses import dataclass
import json
import logging
from pathlib import Path
import psycopg

from .config import settings

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class TableSpec:
    name: str
    columns: tuple[str, ...]

    @property
    def select_sql(self) -> str:
        order = ", ".join(self.columns[:2]) if self.name == "downtime_incidents" else self.columns[0]
        return f"SELECT {', '.join(self.columns)} FROM public.{self.name} ORDER BY {order}"

    @property
    def insert_sql(self) -> str:
        placeholders = ", ".join(["%s"] * len(self.columns))
        return f"INSERT INTO raw.{self.name} ({', '.join(self.columns)}) VALUES ({placeholders})"


TABLES = (
    TableSpec("machines", ("id", "uid", "name", "model", "manufacturer", "location",
                           "install_date", "last_maintenance", "active", "created_at")),
    TableSpec("causes", ("id", "name", "category")),
    TableSpec("incidents", ("id", "machine_id", "status", "opened_at", "closed_at")),
    TableSpec("incident_resolutions", ("incident_id", "cause_id", "repair_minutes", "confirmed_at")),
    TableSpec("machine_downtimes", ("id", "machine_id", "started_at", "ended_at")),
    TableSpec("downtime_incidents", ("downtime_id", "incident_id", "machine_id")),
)
BOOTSTRAP = Path(__file__).resolve().parents[1] / "sql" / "bootstrap.sql"


def run_sync() -> dict[str, int]:
    source_cfg, dw_cfg = settings()
    # Las tablas se leen en una única instantánea coherente.
    with psycopg.connect(**source_cfg.connection()) as src:
        src.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY")
        snapshots = {spec.name: src.execute(spec.select_sql).fetchall() for spec in TABLES}

    counts = {name: len(rows) for name, rows in snapshots.items()}
    # CREATE/TRUNCATE/INSERT en una sola transacción, con rollback ante fallos.
    with psycopg.connect(**dw_cfg.connection()) as dw:
        dw.execute(BOOTSTRAP.read_text(encoding="utf-8"))
        dw.execute("""
            TRUNCATE raw.downtime_incidents, raw.machine_downtimes,
                     raw.incident_resolutions, raw.incidents, raw.causes, raw.machines
        """)
        for spec in TABLES:
            if snapshots[spec.name]:
                with dw.cursor() as cursor:
                    cursor.executemany(spec.insert_sql, snapshots[spec.name])
        dw.execute("INSERT INTO raw.pipeline_runs (row_counts) VALUES (%s::jsonb)",
                   (json.dumps(counts, sort_keys=True),))
    logger.info("Carga Raw completa: %s", counts)
    return counts


if __name__ == "__main__":
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    print(json.dumps({"status": "ok", "row_counts": run_sync()}, sort_keys=True))
