# Pipeline analítico: Técnico Experto

**Estado: implementado y validado localmente el 24/11/2026.** El pipeline se ejecuta manualmente: todavía no hay planificador, CDC, extracción incremental ni dashboard.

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

## Validaciones documentadas (24/11/2026)

- Pruebas unitarias: 8/8 correctas.
- dbt build: 44 operaciones correctas, sin errores.
- Recargas repetidas: mismos recuentos, sin duplicados.
- E2E con bases temporales: inserción, actualización, eliminación y recálculo de marts.
- Ante un error de escritura provocado deliberadamente, la carga de Raw se revierte.
- Las dos bases temporales de prueba se eliminan al terminar.

Para repetir la prueba E2E: desde `analytics/`, activa el entorno virtual, carga las variables de `../.env` y ejecuta `python scripts/verify_pipeline_e2e.py`.

## Límites conocidos

- Este pipeline es **manual**: `bash scripts/run_pipeline.sh`. No contiene orquestador.
- La extracción es **snapshot completo**, no incremental ni CDC.
- `lifecycle_minutes` representa apertura a cierre administrativo, no parada física.
- La transacción de carga Raw se confirma antes del `dbt build`: si dbt falla, los marts podrían quedar desactualizados. Se debe monitorizar el código de salida y no consumir la ejecución fallida como actualizada.
- No incluye dashboard ni conexión a herramientas BI.
