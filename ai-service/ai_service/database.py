"""Conexión de solo consulta para la comprobación de disponibilidad."""

from .config import database_config


def check_database() -> None:
    import psycopg

    cfg = database_config()
    with psycopg.connect(
        host=cfg.host,
        port=cfg.port,
        dbname=cfg.dbname,
        user=cfg.user,
        password=cfg.password,
        connect_timeout=3,
    ) as conn:
        with conn.cursor() as cursor:
            cursor.execute("SELECT 1")
            if cursor.fetchone() != (1,):
                raise RuntimeError("La comprobación de BD no devolvió 1")
