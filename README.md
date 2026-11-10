# Técnico experto por máquina

App para reducir el tiempo de parada de la maquinaria. El operario escanea el
QR de la máquina, describe el fallo y recibe causas probables, pasos de
reparación, avisos de seguridad y las fuentes (manual / incidencias previas).
Todo corre en el servidor de la empresa con un LLM local.

## Estructura

| Carpeta | Contenido | Paso |
|---|---|---|
| `db/` | init de PostgreSQL y datos de ejemplo | 1 (hecho) |
| `backend/` | API Spring Boot (+ migraciones Flyway) | 2-4, 7 |
| `frontend/` | React + TypeScript | 5-6 |
| `ai-service/` | FastAPI: RAG y clasificador | 8-10 |
| `scripts/` | utilidades (generar QR, importar manuales) | 11 |
| `docs/` | arquitectura, roadmap y decisiones (ADR) | |

El estado de cada paso está en [docs/ROADMAP.md](docs/ROADMAP.md).

## Arranque rápido (paso 1: base de datos)

Necesitas Docker. Desde la raíz:

```bash
cat > .env <<EOT
DB_NAME=tecnico
DB_PORT=5432
DB_OWNER_USER=tecnico_owner
DB_OWNER_PASSWORD=$(openssl rand -hex 24)
DB_APP_USER=tecnico_app
DB_APP_PASSWORD=$(openssl rand -hex 24)
EOT

docker compose up -d postgres
docker compose run --rm flyway
```

Más detalle en [db/README.md](db/README.md). El `.env` no se sube a git.

## Cómo trabajamos

Mira [CONTRIBUTING.md](CONTRIBUTING.md).
