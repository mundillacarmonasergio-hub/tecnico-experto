# ADR 0003: autenticación y roles

Fecha: 2026-11-12

## Decisiones
- **JWT firmado con HS256 (clave compartida).** Solo el backend Spring emite y
  valida tokens; el servicio de IA lo llama el propio backend y no necesita
  validarlos. Si algún día otro servicio tiene que validar tokens, se pasa a
  clave asimétrica.
- **Token de acceso de 15 minutos.** Si se filtra, dura poco. El refresh token
  llega en el paso 3B.
- **Argon2id** (19 MiB, 2 iteraciones, 1 hilo): parámetros mínimos de OWASP.
  Contraseñas de 12 a 128 caracteres, sin reglas de composición (recomendación
  NIST). El tope evita que un texto enorme gaste la memoria del servidor.
- **Mismo error y mismo coste para usuario inexistente y contraseña incorrecta.**
  No se puede averiguar qué usuarios existen por el mensaje ni por el tiempo.
- **Roles OPERARIO, TECNICO y ADMIN en el claim `role`.** Los endpoints de
  administración se protegen por URL y además con `@PreAuthorize`.
- **Primer administrador por variables de entorno**, solo si la tabla está vacía,
  y se pueden quitar después. Sin contraseñas por defecto en ningún sitio.
- **Los usuarios nunca se devuelven con su hash.** Las respuestas usan un DTO.
- **Límite de intentos de login: paso 3B.** Hasta entonces el login no está
  protegido contra fuerza bruta.
