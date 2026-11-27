# 12.8 — Validación integral del paso 12 y arranque local

## Evidencia
Commit ba2a2a3: [Security checks](https://github.com/mundillacarmonasergio-hub/tecnico-experto/actions/runs/45908355783) y [Security deep scans](https://github.com/mundillacarmonasergio-hub/tecnico-experto/actions/runs/45908355754) completados con éxito. 11 jobs ejecutados correctos; CodeQL y OWASP/NVD omitidos. El pipeline restringido y el E2E de paradas se ejecutaron; el commit ec1be5b registró 83 operaciones dbt correctas en cada build. No implica validación del Mac ni certificación.

## Preparación
En Mac usar Java 21, Maven, Node 24, Python 3.12 recomendado, Docker Desktop. Desde raíz del proyecto, conservar .env y credenciales existentes, parar backend, FastAPI, frontend y cualquier pipeline; no detener PostgreSQL antiguo antes de su dump. git status --short, git switch feat/12-tiempos-parada, git pull --ff-only. No resetear cambios locales. Comprobar docker ps y docker volume ls. Si existe volumen antiguo y no reforzado, seguir HARDENED-DATABASE.md. Si ambos existen y no se conoce el estado de la migración, detenerse: no crear ni eliminar volúmenes. Si ya está activo el reforzado y validado, omitir migración lógica y aplicar flyway migrate/validate. Si no hay datos anteriores, seguir README para nueva instalación.

## Roles
Con servicios detenidos, conservar DB_OWNER_PASSWORD, DB_APP_PASSWORD y JWT_SECRET. Añadir AI_DB_USER=tecnico_ai, ETL_DB_USER=tecnico_etl y contraseñas independientes hex de 32 bytes (openssl rand -hex 32); conservar AI_INTERNAL_TOKEN existente o generar uno independiente si falta. Configurar DW_DB_* según analytics/.env.example. No publicar valores. Una vez arrancada la base reforzada, flyway migrate, flyway validate y bash scripts/configure-db-roles.sh. Esperar DATABASE SERVICE ROLES VERIFIED. Si se tiene MFA previamente configurado, conservar su clave; de otro modo seguir MFA.md para enrolarlo, sin activar MFA obligatorio hasta tener administradores enrolados.

## Terminales de desarrollo local
Raíz: docker compose -f docker-compose.yml -f docker-compose.analytics.yml up -d --wait postgres warehouse (solo después de la migración/validación anterior).
Backend: cd backend; set -a; source ../.env; set +a; export SPRING_PROFILES_ACTIVE=dev TECNICO_COOKIE_SECURE=false SERVER_ADDRESS=127.0.0.1; mvn spring-boot:run. Cookie no Secure SOLO para HTTP de desarrollo local.
FastAPI: cd ai-service; activar .venv (crear con python3.12 -m venv .venv si no existe); python -m pip install -r requirements.txt; set -a; source ../.env; set +a; python -m uvicorn ai_service.main:app --host 127.0.0.1 --port 8000 --limit-concurrency 8.
Frontend: cd frontend; npm ci; npm run dev. Abrir http://localhost:5173.
Analytics: cd analytics; activar .venv (crear si no existe); python -m pip install -r requirements-dev.txt; bash scripts/run_pipeline.sh. El pipeline es manual, no servidor HTTP.

## Checklist manual (solo datos de prueba)
- Salud backend /actuator/health UP y FastAPI /ready 200.
- Iniciar sesión con cuenta habitual, QR y acceso manual; comprobar permisos de cámara.
- Admin crea/consulta máquina de prueba; operario no accede a lista de usuarios ni historial administrativo.
- Dos usuarios en sesiones separadas (perfiles del navegador, no pestañas que comparten cookie): registrar incidencias de misma máquina con parada, comprobar que comparten parada; confirmar vuelta a producción y que la segunda incidencia no se cierra automáticamente.
- Historial: una sola parada, duración física coherente, fechas y filtros. No confundir tiempo de parada con tiempo de incidencia.
- Probar cierre de sesión e invalidación; MFA con admin enrolado si aplica. No rotar credenciales reales a ciegas.
- FastAPI: cargar manual sintético por API interna, verificar rechazo sin token y duplicado idempotente; no usar documentos industriales.
- Ejecutar pipeline y comprobar marts.fct_machine_downtime, bridge_downtime_incident, mart_machine_downtime_metrics. Repetir y comparar recuentos, sin sumar duración tras join del puente.
- Restauración cifrada según BACKUPS.md, en contenedores temporales. No eliminar volúmenes originales.
- Validación Mac pendiente hasta que el usuario confirme cada punto. Requisitos de producción separados en SECURITY-VALIDATION.md.
