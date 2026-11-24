# Pipeline analítico: Técnico Experto

**Estado: código implementado en rama, pendiente de ejecutar y validar de extremo a extremo en tu entorno.**

Origen: `public.machines`, `public.causes`, `public.incidents`, `public.incident_resolutions`.
Destino: otro PostgreSQL (contenedor `warehouse`, puerto local 5434).
Flujo: extracción Python -> carga transaccional `raw` -> transformaciones dbt `staging` (vistas) -> `marts` (tablas).

El extractor hace un **snapshot completo**, no CDC ni carga incremental. Su diseño evita perder actualizaciones de incidencias cuando no existe `updated_at`. No se copian usuarios, credenciales, tokens, mensajes, síntomas ni soluciones en texto libre. `raw.pipeline_runs` registra recuentos de cargas exitosas.

## Prueba local en Mac

1. Añade las variables de `analytics/.env.example` al archivo `.env` de la raíz. Genera contraseña propia: `openssl rand -hex 24`.
2. Desde la raíz arranca ambos motores:
   `docker compose -f docker-compose.yml -f docker-compose.analytics.yml up -d postgres warehouse`
3. Entra en `analytics` y ejecuta:
   `python3 -m venv .venv`
   `source .venv/bin/activate`
   `python -m pip install -r requirements-dev.txt`
   `bash scripts/run_pipeline.sh`
4. Comprueba que los recuentos de `raw` coincidan con los de la extracción y que `dbt build` termine sin errores.

El script ejecuta tests Python, carga el snapshot y ejecuta `dbt build` con pruebas de calidad. Si una instrucción falla, detén el proceso y comparte el error.

## Capas de negocio
- `marts.fct_incident`: grano de una incidencia, estado, duración entre apertura y cierre y reparación confirmada.
- `marts.mart_machine_metrics`: incidencias abiertas, cerradas, media del ciclo y duración declarada de reparación.
- `marts.mart_cause_metrics`: incidencias con causa confirmada.

**Importante:** `lifecycle_minutes` mide el tiempo administrativo abierto-cerrado, NO el tiempo real de parada de la máquina.

## Pendiente para cerrar el PR
Repetir la ejecución, comprobar idempotencia y reconciliación de recuentos, verificar cambios/eliminaciones en base de prueba y el rollback transaccional. No fusionar en `main` antes de la validación.
