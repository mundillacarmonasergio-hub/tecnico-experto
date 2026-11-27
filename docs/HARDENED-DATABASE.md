# Activación de imágenes reforzadas (12.6B.3)
El commit 86c5e28 superó construcción, inicio, reinicio, 11 migraciones y Trivy HIGH/CRITICAL en AMD64 y ARM64 ([ejecución](https://github.com/mundillacarmonasergio-hub/tecnico-experto/actions/runs/45902964638)).
Compose principal utiliza las imágenes locales reforzadas, con volumen externo independiente. Se conserva el Compose antiguo en docker-compose.legacy.yml. El warehouse conserva su proyecto y volumen anteriores; su imagen de docker-compose.analytics.yml está pendiente de auditoría separada.

## Migración existente
Detén Spring Boot, FastAPI, Analytics y cualquier otro escritor; conserva PostgreSQL antiguo en ejecución. Desde la raíz:
```bash
bash scripts/build-hardened-images.sh
bash scripts/migrate-hardened-db.sh --writers-stopped
```
Se hace pg_dump lógico, restauración transaccional en volumen distinto (puerto 15432), comparación de recuentos antes de migrar, actualización del volumen restaurado con Flyway y validación de Flyway/pgvector (incluida V14). No se exportan roles globales; roles adicionales deben existir en destino, si faltan la restauración falla sin cambiar origen. Los recuentos no acreditan igualdad de todos los valores. Copias privadas en data/db-backups (contienen datos sensibles).
Solo después de RESTORE VERIFIED y su fichero de confirmación en el directorio de backup, con escritores todavía parados:
```bash
docker compose -f docker-compose.legacy.yml stop postgres
docker compose -f docker-compose.legacy.yml rm -f postgres
docker compose up -d --wait postgres
docker compose run --rm flyway validate
```
No usar down -v. El volumen antiguo permanece. Comprobar aplicación y datos antes de reanudar escrituras. Para revertir antes de nuevas escrituras: parar/retirar el contenedor nuevo sin -v y arrancar con docker-compose.legacy.yml. Si ya hubo escrituras, reconciliar datos antes de revertir.
La instalación nueva sin datos previos requiere crear explícitamente tecnico-experto_pgdata_hardened. No crear un volumen vacío si ya existe base antigua.
CI utiliza los mismos Dockerfiles y Compose para las dos arquitecturas. Se amplía la prueba de restauración de datos ficticios para partir de V11 y migrar la copia a V14; esta ampliación está pendiente de validación. No se cambia la base antigua. El dump transitorio de esta migración es privado pero no está cifrado; protegerlo con almacenamiento local cifrado y aplicar posteriormente la política de backups age.
