# Cómo trabajamos

## Ramas y PRs
- `main` solo tiene código que funciona. Nadie hace push directo.
- Una rama por paso o tarea: `feat/02-backend-base`, `fix/login-refresh`.
- Todo entra por pull request y lo revisa la otra persona.

## Commits
Formato `tipo(ámbito): descripción`, en minúsculas y en presente.
Tipos: `feat`, `fix`, `test`, `docs`, `chore`, `refactor`.
Ejemplo: `feat(auth): login con JWT`.

## Un paso está "hecho" cuando
1. Arranca desde cero con `docker compose`.
2. Tiene tests y pasan.
3. Pasó la revisión de seguridad (checklist del PR).
4. No hay secretos ni datos de la empresa en el repo.
5. README / docs actualizados.

## Reglas que no se rompen
- Nada de contraseñas, tokens ni manuales reales en git. Mira `git status` antes de cada `git add`.
- La app se conecta a la BD con `DB_APP_USER`, nunca con el owner.
- Todo cambio de esquema es una migración nueva en `backend/.../db/migration`. No se edita una migración ya aplicada.
