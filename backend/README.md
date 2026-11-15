# Backend (Spring Boot)

Java 21 + Spring Boot 4.1. Estado: paso 3A (usuarios, login y roles).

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
| `POST /api/auth/login` | público | `{username, password}` → `{accessToken, tokenType, expiresIn}` |
| `GET /api/users/me` | cualquier usuario con token | datos del usuario del token |
| `POST /api/users` | solo ADMIN | crea un usuario (`username`, `displayName`, `password`, `role`) |

El token va en la cabecera `Authorization: Bearer <token>` y caduca a los 15 minutos.
Los errores salen en formato ProblemDetail (RFC 9457).

## Notas
- La app entra con `DB_APP_USER` (sin permisos DDL). Flyway NO corre dentro de la
  app: lo hace el servicio `flyway` del compose con el owner.
- Contraseñas con Argon2id (19 MiB, 2 iteraciones). Mínimo 12 caracteres, máximo 128.
- Un usuario desactivado deja de poder entrar y `/api/users/me` ya le da 401; los
  demás endpoints lo notarán cuando caduque su token (paso 3B: refresh tokens).
- Perfiles: sin perfil = config segura; `dev` solo sube el nivel de log;
  `prod` saca los logs en JSON. Se activa con `SPRING_PROFILES_ACTIVE=dev`.
