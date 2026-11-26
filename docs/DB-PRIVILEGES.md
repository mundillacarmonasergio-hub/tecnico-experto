# 12.6B.4 — Mínimo privilegio operacional

Tras la migración lógica, con aplicaciones detenidas, añade al .env de la raíz AI_DB_USER=tecnico_ai y ETL_DB_USER=tecnico_etl, y genera dos contraseñas distintas mediante openssl rand -hex 32. Guárdalas como AI_DB_PASSWORD y ETL_DB_PASSWORD, sin publicarlas. Ejecuta bash scripts/configure-db-roles.sh tras flyway migrate. El script aplica una transacción, valida privilegios y prueba autenticación TCP. Es idempotente para roles propios; rechaza colisiones, roles privilegiados o membresías. No ejecutarlo sobre la base antigua antes de migrar: pg_dump no incluye roles globales. Reejecutar después de nuevas migraciones que necesiten permisos, revisando listas explícitas. No dar acceso por defecto a futuras tablas.

- Backend: CRUD solo en diez tablas operacionales; sin acceso directo a documentación ni historial Flyway.
- FastAPI: SELECT id, uid, active de máquinas, SELECT/INSERT en documentos, páginas, fragmentos y vectores; UPDATE(created_at) en documentos por el bloqueo SELECT FOR UPDATE existente. Este permiso aún permite modificar ese metadato.
- ETL: SELECT por columna únicamente de las cuatro tablas del snapshot actual; sin credenciales, mensajes ni texto libre. Configuración read-only por defecto más permisos efectivos sin escritura. El paso 12.7 deberá ampliar expresamente columnas para paradas.
- Flyway sigue utilizando DB_OWNER_USER, actualmente usuario inicial superusuario de PostgreSQL; separar DBA y migrador y revisar los roles del DW/dbt sigue pendiente.
- No exportar todo .env a procesos de producción: inyectar solo las variables necesarias a cada proceso. En desarrollo .env sigue compartido, por lo que no equivale a aislamiento de secretos del host.
- CI verifica permisos, consultas y autenticación en base desechable por arquitectura. Pendiente validar servicios en Mac.
