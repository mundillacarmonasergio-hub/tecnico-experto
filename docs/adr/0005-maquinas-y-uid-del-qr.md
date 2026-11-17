# ADR 0005: máquinas y el uid del QR

Fecha: 2026-11-16

## Decisiones
- **El QR lleva solo el `uid`**, nunca datos de la máquina. El `uid` no cambia
  jamás (ya está impreso y pegado en la máquina), y por eso la ficha no lo deja
  editar. Si hay que cambiarlo, se da de alta una máquina nueva.
- **Formato estricto**: mayúsculas, números y guiones, de 3 a 32 caracteres. Lo
  exige la tabla (CHECK), la API al dar de alta y el servicio al buscar. Un `uid`
  raro ni siquiera llega a la consulta SQL.
- **Un solo 404 para tres casos**: `uid` mal formado, inexistente y máquina
  desactivada (para quien no es admin). Así un operario no puede averiguar qué
  máquinas hay retiradas. Un ADMIN sí las ve, marcadas como inactivas.
- **La búsqueda no distingue mayúsculas**: un QR mal impreso o escrito a mano
  sigue funcionando.
- **Solo ADMIN da de alta, modifica y desactiva.** Consultar es para cualquier
  usuario con sesión. Si los técnicos tienen que editar fichas, se abre después.
- **Desactivar, no borrar.** Las incidencias y el histórico dependen de la
  máquina; borrarla rompería el historial que usa el modelo.
- **La API no expone el id interno** (UUID), solo el `uid`. Los listados van
  paginados con un tope de 50 por página.
- **Cada consulta de ficha se escribe en el log** con la máquina y el usuario. En
  el paso 7 pasará a una tabla de auditoría junto a las incidencias.
