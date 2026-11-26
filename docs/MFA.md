# 12.6B.6 — Segundo factor de administradores
TOTP según RFC 6238 (6 dígitos, SHA1, intervalo 30 s, tolerancia ±1 intervalo). El último intervalo consumido se actualiza de forma atómica; no se puede reutilizar. Las claves individuales de 20 bytes se cifran AES-256-GCM con nonce aleatorio y AAD de usuario y versión. APP_MFA_ENCRYPTION_KEY es una clave de 32 bytes independiente del JWT; obligatorio disponer de ella en perfil prod. El backend no puede cambiar el secreto ni crear un enrollment por SQL con sus permisos normales.
 
## Activación
Después de migrar V13 y aplicar scripts/configure-db-roles.sh, mantener backend detenido. Generar una sola vez una clave con openssl rand -base64 32 y guardarla privadamente como APP_MFA_ENCRYPTION_KEY en .env. Conservar copia protegida separada de la BD. No regenerar al reiniciar. Ejecutar en una consola privada:
 
```bash
bash scripts/provision-admin-mfa.sh NOMBRE_ADMIN
```
 
Requiere JDK y acceso DBA local. Introducir la clave Base32 mostrada una vez en un autenticador, comprobar código. No copiarlo a chat ni GitHub. El código de confirmación queda consumido. La herramienta guarda únicamente el secreto cifrado, revoca refresh tokens y cambia la versión que se exige también a JWT ya emitidos. Para restablecer tras verificar identidad del administrador, operador autorizado usa --reset (revoca sesiones). No existe bypass web ni recuperación autónoma. La auditoría del operador local identifica recurso y acción, no persona; el acceso a la consola debe estar controlado.
 
Activar APP_MFA_REQUIRED=true en desarrollo cuando todos los administradores hayan sido enrolados; en prod es obligatorio incluso si la variable se intenta poner a false. Los administradores no enrolados no pueden iniciar sesión en prod. Los operarios/técnicos no necesitan OTP; admin enrolado siempre necesita OTP incluso si el flag dev está desactivado. El formulario tiene campo opcional para ellos. El refresh conserva el segundo factor de la sesión, no exige OTP cada 15 minutos, y deja de funcionar al cambiar la versión. Los códigos incorrectos cuentan para el límite de intentos.
 
TOTP no es resistente al phishing; TLS, control de consola, custodia de claves, revocación y monitorización siguen siendo necesarios. No se implementan todavía WebAuthn, códigos de recuperación, autogestión de enrolamiento ni interfaz de QR. El script se debe validar en el Mac; CI prueba criptografía, login, replay y sesiones en base desechable. Referencia https://www.rfc-editor.org/rfc/rfc6238.html
