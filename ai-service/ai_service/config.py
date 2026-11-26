"""Configuración sin credenciales por defecto."""

import os
from dataclasses import dataclass


@dataclass(frozen=True)
class DatabaseConfig:
    host: str
    port: int
    dbname: str
    user: str
    password: str


def database_config() -> DatabaseConfig:
    required = ("DB_NAME", "AI_DB_USER", "AI_DB_PASSWORD")
    missing = [name for name in required if not os.environ.get(name)]
    if missing:
        raise ValueError("Falta configuración de BD: " + ", ".join(missing))
    return DatabaseConfig(
        host=os.environ.get("DB_HOST", "127.0.0.1"),
        port=int(os.environ.get("DB_PORT", "5432")),
        dbname=os.environ["DB_NAME"],
        user=os.environ["AI_DB_USER"],
        password=os.environ["AI_DB_PASSWORD"],
    )
