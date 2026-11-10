# ADR 0001: decisiones iniciales

Fecha: 2026-11-09

## Decisiones
- **Monorepo**: un solo repo para back, front, IA y BD. Somos dos y los cambios
  suelen cruzar capas; así hay un PR y una CI.
- **PostgreSQL + pgvector** en vez de una base vectorial aparte: una pieza menos
  que desplegar y los embeddings viven junto a los datos.
- **Dos usuarios de BD**: owner (solo Flyway) y app (solo CRUD). Si hay una
  inyección SQL en la app, no puede alterar ni borrar tablas.
- **Migraciones con Flyway**, el esquema se crea igual en cualquier entorno.
- **Seed de datos solo en dev**, en una ruta de Flyway aparte.
