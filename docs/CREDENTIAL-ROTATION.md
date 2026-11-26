# 12.6B.8 — Revocación y rotación de credenciales
V14 revoca las sesiones anteriores al cambio. Los JWT nuevos contienen sid (familia de refresh tokens). Cada petición exige una sesión activa, usuario habilitado, rol actual y, si aplica, versión MFA. Logout/reutilización revoca la familia y los JWT asociados; una revocación de todas las sesiones corta todos los dispositivos. Los tokens siguen almacenándose únicamente como hashes. Login/refresh/revoke serializan operaciones por cuenta mediante bloqueo de fila. Una petición ya autorizada antes de una revocación puede terminar; no se garantiza cancelación de trabajos en vuelo.

## API
Bearer JWT válido:
- POST /api/auth/password con currentPassword, newPassword, otp (obligatorio si MFA aplica). Requiere contraseña actual; cambia con Argon2id y revoca todas las sesiones. Devuelve 204, volver a iniciar sesión.
- POST /api/auth/revoke-all: cerrar todas las sesiones propias.
- POST /api/users/{id}/revoke-sessions: solo ADMIN, revocación de todas las sesiones del usuario objetivo. No cambia contraseña ni desactiva cuenta.
No se han añadido todavía pantallas para estas operaciones; API y pruebas de integración. El log de auditoría no guarda valores de contraseña/OTP/token.

## Rotación de secretos de infraestructura: mantenimiento con servicios detenidos
No pegar secretos en chat, Git, argumentos de comandos ni logs. Generar y guardar en gestor de secretos, actualizar solo los servicios consumidores. No reutilizar claves.
- JWT_SECRET: detener todos los backends, ejecutar bash scripts/revoke-all-sessions.sh --backend-stopped, generar nueva clave con openssl rand -base64 48 y actualizar todos los backends antes de arrancar. No permitir clave anterior ni conservar refresh sessions.
- AI_INTERNAL_TOKEN: detener backend y FastAPI, generar valor independiente con openssl rand -hex 32, actualizar ambos y reiniciar. Verificar que clave anterior recibe 401 y nueva funciona. No se admite doble clave ni rotación sin parada.
- AI_DB_PASSWORD y ETL_DB_PASSWORD: detener consumidores, generar contraseñas distintas con openssl rand -hex 32, actualizar .env y ejecutar scripts/configure-db-roles.sh tras migraciones. Comprobar que las antiguas no autentican por TCP. Cerrar conexiones abiertas previas (cambio de password no mata conexiones existentes). No exponer el entorno compartido a procesos de producción.
- DB_APP_PASSWORD y DB_OWNER_PASSWORD: ventana de mantenimiento, operador DBA usa \password con psql interactivo (no ALTER ROLE con contraseña visible), actualizar configuración privada de Compose y consumidores, recrear contenedores sin eliminar volúmenes y comprobar conexión TCP. Verificar que contraseñas antiguas fallan; terminar sesiones previas. El usuario owner sigue siendo superusuario: separación pendiente.
- APP_MFA_ENCRYPTION_KEY: no regenerar rutinariamente sin procedimiento. Si se compromete, detener backend, revocar todas las sesiones y generar clave independiente de 32 bytes; reenrolar cada administrador con scripts/provision-admin-mfa.sh USER --reset y comprobar login antes de volver a abrir. Secretos antiguos cifrados no serán utilizables. No desactivar MFA como recuperación.
- DW_DB_PASSWORD: aplicar procedimiento DBA en servidor de warehouse independiente, actualizar ETL/dbt, cerrar conexiones antiguas. No se ha automatizado.
No se rotan secretos reales desde CI ni se modifica .env del usuario. Procedimientos operativos pendientes de probar en Mac; no hay rotación automática en caliente.
