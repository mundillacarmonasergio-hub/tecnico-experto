"""Configuración aislada de la fuente operacional y el DW."""
from __future__ import annotations
from dataclasses import dataclass
import os


@dataclass(frozen=True)
class DatabaseSettings:
    host: str
    port: int
    dbname: str
    user: str
    password: str

    def connection(self) -> dict:
        return dict(host=self.host, port=self.port, dbname=self.dbname,
                    user=self.user, password=self.password, connect_timeout=5)


def required(name: str) -> str:
    value = os.environ.get(name)
    if not value:
        raise ValueError(f"Falta la variable {name}")
    return value


def port(name: str, fallback: int) -> int:
    try:
        value = int(os.environ.get(name, str(fallback)))
    except ValueError:
        raise ValueError(f"Puerto inválido: {name}") from None
    if not 1 <= value <= 65535:
        raise ValueError(f"Puerto fuera de rango: {name}")
    return value


def normalized_host(hostname: str) -> str:
    return "localhost" if hostname.lower() in {"localhost", "127.0.0.1", "::1"} else hostname.lower()


def settings() -> tuple[DatabaseSettings, DatabaseSettings]:
    src = DatabaseSettings(os.environ.get("DB_HOST", "127.0.0.1"), port("DB_PORT", 5432),
                           required("DB_NAME"), required("ETL_DB_USER"), required("ETL_DB_PASSWORD"))
    dw = DatabaseSettings(os.environ.get("DW_HOST", "127.0.0.1"), port("DW_PORT", 5434),
                          required("DW_DB_NAME"), required("DW_DB_USER"), required("DW_DB_PASSWORD"))
    if (normalized_host(src.host), src.port, src.dbname) == (normalized_host(dw.host), dw.port, dw.dbname):
        raise ValueError("El DW no puede apuntar a la misma base operacional")
    return src, dw
