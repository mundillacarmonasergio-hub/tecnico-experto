# ADR 0004: sesiones con refresh token y límite de intentos

Fecha: 2026-11-16

## Decisiones
- **Refresh token opaco y rotatorio.** No es un JWT: son 256 bits aleatorios.
  Cada uno se usa una sola vez y al usarlo se entrega otro. Así el token de acceso
  puede durar solo 15 minutos sin obligar a escribir la contraseña de nuevo.
- **Solo se guarda el hash (SHA-256).** Si se filtrara la tabla, nadie puede usar
  las sesiones. SHA-256 basta porque el token ya es aleatorio de 256 bits; un hash
  lento (Argon2) solo tiene sentido con contraseñas.
- **Detección de reutilización.** Si llega un refresh token ya gastado, alguien lo
  ha copiado: se revoca toda la sesión (la "familia"), incluido el token nuevo.
  También ocurre si dos peticiones lo usan a la vez. A cambio, un cliente que
  reintente por un fallo de red tendrá que volver a entrar.
- **Doble caducidad.** El refresh token vale 12 h, pero la sesión tiene un tope de
  7 días aunque se vaya renovando. Una tablet de planta no se queda abierta para
  siempre.
- **Desactivar un usuario cierra sus sesiones** (evento `UserDisabledEvent`) y
  `/api/users/me` lo comprueba contra la BD. El token de acceso ya emitido puede
  seguir valiendo hasta 15 minutos en otros endpoints; comprobar la BD en cada
  petición no compensa por ahora.
- **Límite de intentos en memoria.** 5 fallos por usuario y 20 por IP en 15 minutos,
  y el siguiente da 429. Cuenta por el texto del usuario, exista o no, para no
  revelar qué usuarios hay. Limitaciones: se reinicia con la app, no sirve con
  varias instancias, y permite que alguien bloquee a un usuario durante la ventana.
  Para un único servidor es suficiente; si se escala, pasa a la base de datos o a
  Redis.
- **La IP es la de la conexión.** No se fía de `X-Forwarded-For`, que cualquiera
  puede falsear. Al poner un proxy (paso 12) se configurará para confiar solo en él.
- **El seed de desarrollo es idempotente y va en `afterMigrate`.** Con una `V100`
  aplicada, Flyway rechaza cualquier migración nueva con número menor.
