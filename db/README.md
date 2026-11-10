# Base de datos (paso 1)

```bash
docker compose up -d postgres
docker compose run --rm flyway
```

Para comprobar que ha ido bien:

```bash
docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT uid, name FROM machines;"'
```

Si se tocan los scripts de `db/init` o los usuarios hay que recrear el volumen
(`docker compose down -v`), que borra los datos de dev.

Ojo:
- el `.env` no se sube a git
- la app usa `DB_APP_USER`, que no puede modificar el esquema
- `db/init/01-roles-and-extensions.sh` tiene que ser ejecutable (`chmod +x`), si no
  Postgres no lo corre y falla Flyway con `type "vector" does not exist`
- en prod el owner no debería ser superusuario y hay que quitar `db/dev-seed` de `FLYWAY_LOCATIONS`
