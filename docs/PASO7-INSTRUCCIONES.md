# Paso 7 — Incidencias y chat

## Estado

Código preparado sobre la copia facilitada por el usuario. **No se han podido ejecutar las pruebas Java ni el build del frontend en este entorno** (Maven y dependencias npm no disponibles). Validar en el Mac **antes de crear el PR**.

## Descubrimiento importante

`V1__init_schema.sql` **ya crea** `incidents`, `messages`, `incident_resolutions` y `knowledge_chunks`. Por ello este paso **no añade una V3** ni altera migraciones aplicadas. Se reutilizan las tablas existentes.

## Instalación en Mac (rama feat/07-incidencias-chat)

1. Comprueba la rama: `git branch --show-current`.
2. Haz copia o commit de los cambios propios antes de instalar.
3. Descomprime el ZIP de entrega en una **carpeta temporal**. Copia sus carpetas `backend/src` y `frontend/src` dentro del repositorio, conservando las rutas, y copia el archivo `backend/src/main/resources/application-dev.yml`. La entrega incluye **solo los archivos añadidos/modificados**.
4. Ejecuta `git diff --check`, revisa `git status --short` y los cambios de seguridad.
5. En la raíz, con Docker Desktop encendido: `docker compose up -d postgres` y `docker compose run --rm flyway` si la base aún no ha sido migrada. **No ejecutes `docker compose down -v`.**
6. En backend, con `.env` cargado como normalmente: `mvn test` y después `mvn spring-boot:run`.
7. En frontend: `npm ci && npm run build && npm run lint`, después `npm run dev`.
8. Abre la ficha de una máquina activa, crea una incidencia, selecciona la incidencia y manda un mensaje. Comprueba los permisos con dos usuarios diferentes.

## Seguridad y límites deliberados

- El perfil `dev` habilita mensajes de prueba **sin diagnósticos**. Para uso real se requiere una IA documental verificada y controles de seguridad.
- El perfil `prod` no habilita respuestas ficticias.
- Un `OPERARIO` solo consulta sus propias incidencias. `TECNICO` y `ADMIN` pueden consultar las incidencias de las máquinas visibles.
- Solo `TECNICO` y `ADMIN` pueden cambiar el estado a `EN_CURSO` o de vuelta a `ABIERTA` vía API. El cierre queda pendiente de la confirmación de resolución (paso 10).
- Esta versión muestra hasta 50 incidencias y 50 mensajes por consulta. El backend admite paginación, pero la interfaz aún no incluye controles para avanzar de página.
- `docker-compose.yml` del proyecto monta los datos demo de Flyway; **no reutilizarlo como despliegue de producción** sin quitar la ruta `/flyway/dev` y sin separar bases de datos, secretos y servicios.
- No alterar `V1` ni `V2` ya ejecutadas.

## API nueva

- `POST /api/machines/{uid}/incidents` — JSON `{ "symptomText": "..." }`.
- `GET /api/machines/{uid}/incidents` — paginado.
- `GET /api/incidents/{id}` — detalle.
- `PATCH /api/incidents/{id}/status` — JSON `{ "status": "EN_CURSO" }`, técnico/admin.
- `GET /api/incidents/{id}/messages` — paginado.
- `POST /api/incidents/{id}/messages` — JSON `{ "content": "..." }`.

## GitHub

Cuando los tests hayan pasado: `git add backend/src frontend/src docs/PASO7-INSTRUCCIONES.md`, revisa `git diff --cached --stat`, haz commit y push a la rama actual. Después abre PR hacia `main`.
