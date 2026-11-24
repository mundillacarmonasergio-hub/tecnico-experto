# Paso 8A — FastAPI y PostgreSQL

Este paso pone en marcha un servicio **interno de desarrollo**; todavía no procesa PDFs ni genera embeddings.

## Instalación (Mac)

1. Trabaja sobre una rama nueva, con `main` actualizada:

   ```bash
   cd ~/Desktop/tecnico-experto
   git switch main
   git pull origin main
   git switch -c feat/08-fastapi-rag
   ```

2. Descomprime el ZIP desde Descargas sobre la raíz del repositorio (verifica antes que el árbol Git esté limpio):

   ```bash
   unzip -o ~/Downloads/tecnico-experto-paso8a.zip -d ~/Desktop/tecnico-experto
   ```

3. Comprueba que Docker Desktop esté abierto, y arranca PostgreSQL:

   ```bash
   cd ~/Desktop/tecnico-experto
   docker compose up -d postgres
   ```

4. Crea un entorno Python local (no lo subas a Git):

   ```bash
   cd ~/Desktop/tecnico-experto/ai-service
   python3 -m venv .venv
   source .venv/bin/activate
   python -m pip install -r requirements-dev.txt
   ```

5. Carga las variables del `.env` existente en la raíz (sin mostrar su contenido):

   ```bash
   set -a
   source ../.env
   set +a
   ```

   El usuario de BD es `DB_APP_USER`, **no** el propietario de migraciones.

6. Arranca FastAPI **solo en localhost**, desde la carpeta `ai-service`:

   ```bash
   python -m uvicorn ai_service.main:app --host 127.0.0.1 --port 8000 --reload
   ```

7. En otra terminal prueba:

   ```bash
   curl -i http://127.0.0.1:8000/health
   curl -i http://127.0.0.1:8000/ready
   ```

   `/health` debe dar HTTP 200. `/ready` dará HTTP 200 si la BD está disponible y las credenciales funcionan; si no, HTTP 503 con un error genérico.

8. Ejecuta tests en otra terminal:

   ```bash
   cd ~/Desktop/tecnico-experto/ai-service
   source .venv/bin/activate
   python -m pytest -q
   ```

## Seguridad y siguiente trabajo

- No expongas el puerto 8000 públicamente ni por Tailscale en esta fase.
- No añadas claves, tokens ni contraseñas a Git.
- No se introducen máquinas, incidencias ni documentos ficticios.
- La BD está definida en Flyway; **no** hay migraciones nuevas en 8A.
- Los próximos subpasos implementarán subida controlada de documentos, extracción de texto y búsqueda vectorial; para ello revisaremos los permisos de escritura de `knowledge_chunks`.
- Esta configuración sirve para desarrollo local, no es un despliegue de producción.
