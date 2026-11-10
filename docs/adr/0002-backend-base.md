# ADR 0002: base del backend

Fecha: 2026-11-10

## Decisiones
- **Spring Boot 4.1 y Java 21.** La 3.5 dejó de tener soporte gratuito en junio
  de 2026 y la 4.0 lo pierde en diciembre, así que empezamos directamente en 4.1.
- **Flyway fuera de la app.** La app entra con un usuario sin permisos DDL, así
  que no puede migrar. Las migraciones las aplica el servicio `flyway` del
  compose con el owner. En los tests sí se ejecutan, contra un contenedor
  desechable, para comprobar que el esquema encaja.
- **Cerrado por defecto.** Todo exige autenticación salvo `/actuator/health`. Se
  abre endpoint a endpoint, no al revés.
- **Errores sin detalles internos.** El cliente recibe un ProblemDetail con una
  referencia; la traza solo va al log del servidor.
- **`ddl-auto: validate`.** Hibernate comprueba que las entidades casan con las
  tablas pero nunca modifica el esquema.
- **Sin valores por defecto en credenciales.** Si falta una variable la app no
  arranca.
