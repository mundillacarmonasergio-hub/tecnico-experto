# 12.6B.9 — Copias de seguridad cifradas y prueba de restauración

## Preparación (Mac/Linux)
Requiere Docker, age y openssl; en Mac se puede instalar age con Homebrew. Crear una identidad age una sola vez en una ubicación privada fuera del proyecto (age-keygen -o RUTA_PRIVADA), custodiar una copia protegida fuera del equipo y obtener su destinatario público con age-keygen -y RUTA_PRIVADA. La identidad privada nunca se añade al .env, repositorio, CI ni al mismo soporte que las copias. En producción el proceso de backup solo necesita la clave pública.

## Copia
Con las bases arrancadas y después de aplicar V14 y los roles:
```bash
export BACKUP_RECIPIENT='DESTINATARIO_PUBLICO_AGE'
bash scripts/backup-databases.sh --all
```
Usar --operational solo si no se desea el warehouse. No se inicia una base vacía si falta el contenedor. Cada pg_dump es un snapshot consistente de una base, pero no hay snapshot coordinado entre las dos; detener escritores y pipeline si se necesita coherencia conjunta. El script cifra directamente el flujo pg_dump con age; no escribe dumps en claro. Manifiesto y SHA256SUMS describen los archivos cifrados. La carpeta se publica solo tras terminar todos los dumps. No se exportan roles globales ni sus contraseñas ni .env. Los permisos/propietarios del archivo se conservan en el dump, pero se omiten en la prueba de recuperación. Los manifiestos no son firmas de autenticidad del origen: cualquiera con la clave pública puede cifrar datos. Usar repositorio de backups protegido contra escritura/borrado.

## Prueba de restauración
```bash
bash scripts/verify-db-backup.sh RUTA_BACKUP RUTA_IDENTIDAD_PRIVADA
```
Comprueba SHA256, descifra y restaura cada dump con pg_restore --single-transaction --exit-on-error en contenedor aislado sin red ni puertos, con volumen anónimo propio. La prueba no arranca ni cambia las bases originales. Verifica estructura operacional, V14, pgvector y que la restauración sea exitosa; revoca sesiones recuperadas. CI añade un registro sintético conocido en cada base y comprueba que sobrevive, además de rechazar una copia manipulada. El drill usa PostgreSQL reforzado 16 para ambas bases; comprobar compatibilidad de collations/locale si el DW original es Debian. No se prueban aún todos los objetos de un DW real ni igualdad criptográfica de todas las filas. La identidad incorrecta o un archivo corrupto debe fallar; los detalles de datos se suprimen.

## Recuperación real
No usar el drill como sustituto automático de producción. Detener escritores, conservar volúmenes y evidencia, verificar origen de la copia y restaurar primero en servidor/volumen nuevo bajo cuenta de administración. Crear roles operacionales y DW desde configuración privada, restaurar con --no-owner --no-acl bajo propietario previsto, aplicar scripts/configure-db-roles.sh y comprobar permisos efectivos; validar Flyway, datos y aplicación; revocar TODAS las sesiones de backup y rotar JWT_SECRET antes de exponer la aplicación. Recuperar APP_MFA_ENCRYPTION_KEY desde gestor de secretos separado o reenrolar administradores. No copiar .env automáticamente ni reusar credenciales comprometidas. Los roles/privilegios no gestionados por el repo deben reconstruirse explícitamente. Revisar estado del pipeline y volver a ejecutar dbt si procede. No borrar volumen original. El corte definitivo requiere aprobación operativa y procedimiento probado con datos reales.

## Política propuesta (no activada)
Una copia diaria con retención 7 diarias, 4 semanales y 12 mensuales, copia cifrada externa independiente y prueba mensual. RPO objetivo 24 h, RTO objetivo 4 h: son metas sin medir. Automatización, retención, destino externo/inmutable, monitorización y recuperación a un instante mediante WAL/PITR quedan pendientes de configuración en infraestructura real. No se borran copias automáticamente. La pérdida de la clave privada impide recuperar los datos.
