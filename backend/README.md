# Backend (Spring Boot)

Java 21 + Spring Boot 4.1. Estado: paso 2 (proyecto base).

## Requisitos
- JDK 21 y Maven 3.9+
- Docker en marcha (los tests levantan un PostgreSQL desechable)

## Tests

```bash
cd backend
mvn test
```

## Arrancar la app contra la BD del compose

Con la BD levantada y migrada (ver `db/README.md`), desde `backend/`:

```bash
set -a; source ../.env; set +a
mvn spring-boot:run
```

Comprobar:

```bash
curl -i http://localhost:8080/actuator/health        # 200 {"status":"UP"}
curl -i http://localhost:8080/api/lo-que-sea         # 401
```

## Notas
- La app entra con `DB_APP_USER` (sin permisos DDL). Flyway NO corre dentro de la
  app: lo hace el servicio `flyway` del compose con el owner. Si falta alguna
  variable de BD, la app no arranca a propósito.
- Perfiles: sin perfil = config segura; `dev` solo sube el nivel de log;
  `prod` saca los logs en JSON. Se activa con `SPRING_PROFILES_ACTIVE=dev`.
- Todo requiere autenticación salvo `/actuator/health`. El login llega en el paso 3.
