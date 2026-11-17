# Backend (Spring Boot)

Java 21 + Spring Boot 4.1. Estado: paso 4 (máquinas).

## Requisitos
- JDK 21 y Maven 3.9+
- Docker en marcha (los tests levantan un PostgreSQL desechable)

## Tests

```bash
cd backend
mvn test
```

## Variables de entorno

Las lee de `../.env` (ver `.env.example`):

| Variable | Obligatoria | Para qué |
|---|---|---|
| `DB_NAME`, `DB_APP_USER`, `DB_APP_PASSWORD` | sí | conexión a la BD |
| `DB_HOST`, `DB_PORT` | no (localhost, 5432) | dónde está la BD |
| `JWT_SECRET` | sí | firma de tokens, base64 de al menos 32 bytes |
| `BOOTSTRAP_ADMIN_USERNAME` / `_PASSWORD` | no | crea el primer admin si no hay usuarios |

## Arrancar la app contra la BD del compose

Con la BD levantada y migrada (ver `db/README.md`), desde `backend/`:

```bash
set -a; source ../.env; set +a
mvn spring-boot:run
```

## API

| Método y ruta | Quién | Qué hace |
|---|---|---|
| `GET /actuator/health` | público | estado de la app y la BD |
| `POST /api/auth/login` | público | `{username, password}` → `{accessToken, tokenType, expiresIn, refreshToken}` |
| `POST /api/auth/refresh` | con refresh token | `{refreshToken}` → tokens nuevos (el viejo deja de valer) |
| `POST /api/auth/logout` | con refresh token | `{refreshToken}` → 204, cierra la sesión |
| `GET /api/users/me` | cualquier usuario con token | datos del usuario del token |
| `POST /api/users` | solo ADMIN | crea un usuario (`username`, `displayName`, `password`, `role`) |
| `POST /api/users/{id}/disable` | solo ADMIN | desactiva al usuario y cierra sus sesiones |
| `POST /api/users/{id}/enable` | solo ADMIN | lo vuelve a activar |
| `GET /api/machines/{uid}` | cualquier usuario con token | ficha de la máquina (el `uid` es el del QR); 404 si no existe o está desactivada |
| `GET /api/machines?page=0&size=20` | cualquier usuario con token | listado paginado (tamaño máximo 50) |
| `POST /api/machines` | solo ADMIN | da de alta una máquina |
| `PUT /api/machines/{uid}` | solo ADMIN | modifica su ficha (el `uid` no cambia) |
| `POST /api/machines/{uid}/deactivate` y `/activate` | solo ADMIN | retira o recupera la máquina |

El token de acceso va en `Authorization: Bearer <token>` y caduca a los 15 minutos.
El refresh token vale 12 horas desde que se emite, se usa una sola vez y la sesión
completa caduca a los 7 días. Los errores salen en formato ProblemDetail (RFC 9457).

## Máquinas
- El `uid` es lo que lleva el QR: mayúsculas, números y guiones, de 3 a 32 caracteres.
  No cambia nunca, porque ya estaría impreso en la máquina.
- La búsqueda por `uid` no distingue mayúsculas. Un `uid` mal formado, inexistente o de
  una máquina desactivada da el mismo 404; solo un ADMIN ve las desactivadas.
- Cada consulta de una ficha queda en el log con la máquina y el usuario.

## Notas
- La app entra con `DB_APP_USER` (sin permisos DDL). Flyway NO corre dentro de la
  app: lo hace el servicio `flyway` del compose con el owner.
- Contraseñas con Argon2id (19 MiB, 2 iteraciones). Mínimo 12 caracteres, máximo 128.
- Refresh tokens: en la BD solo se guarda su hash. Si llega uno ya usado se cierra
  toda la sesión (señal de que lo han copiado).
- Límite de intentos de login: 5 fallos por usuario y 20 por IP cada 15 minutos; el
  siguiente da 429 con `Retry-After`. Está en memoria, así que se reinicia con la app.
  Detrás de un proxy la IP será la del proxy hasta configurar `forward-headers-strategy`
  (paso 12).
- Un usuario desactivado pierde sus sesiones al momento y `/api/users/me` ya le da
  401; con los demás endpoints puede seguir hasta que caduque su token de acceso
  (15 minutos como máximo).
- Perfiles: sin perfil = config segura; `dev` solo sube el nivel de log;
  `prod` saca los logs en JSON. Se activa con `SPRING_PROFILES_ACTIVE=dev`.
