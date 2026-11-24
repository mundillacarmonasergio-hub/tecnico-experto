# Paso 8B — Ingesta PDF (desarrollo)

## Contenido

- Nueva migración Flyway `V3__knowledge_documents.sql`: documentos y páginas extraídas.
- `POST /internal/machines/{uid}/documents`: admite PDF (máximo 5 MiB, 100 páginas) con texto extraíble.
- Token interno en cabecera `X-Internal-Token`. Fallo seguro cuando no está configurado.
- Guarda texto por páginas y SHA-256 para evitar duplicados de la misma máquina. **No guarda el PDF binario**; conserva el original bajo tu control hasta el despliegue definitivo.
- No genera embeddings ni diagnostica averías (se hará en los pasos siguientes).
- No hace OCR; PDFs escaneados se rechazan si no tienen texto seleccionable.

## Instalación

En la rama `feat/08-fastapi-rag`, descomprimir ZIP en la raíz del repositorio, sin sobrescribir un código que hayas editado manualmente.

Actualizar dependencias:

```bash
cd ~/Desktop/tecnico-experto/ai-service
source .venv/bin/activate
python -m pip install -r requirements-dev.txt
python -m pytest -q
```

La migración se aplicará cuando arranque Spring Boot con Flyway, o al ejecutar el servicio Flyway del proyecto. **No hace falta resetear el volumen de Postgres**. Verificar que `V3` está aplicada antes de subir archivos.

## Prueba manual segura

Arrancar Uvicorn en una terminal con las credenciales de BD del entorno (sin compartirlas). Usar un token aleatorio local:

```bash
cd ~/Desktop/tecnico-experto/ai-service
source .venv/bin/activate
set -a; source ../.env; set +a
openssl rand -hex 32 > "$HOME/Desktop/tecnico-experto-token-local.txt"
chmod 600 "$HOME/Desktop/tecnico-experto-token-local.txt"
export AI_INTERNAL_TOKEN="$(cat "$HOME/Desktop/tecnico-experto-token-local.txt")"
python -m uvicorn ai_service.main:app --host 127.0.0.1 --port 8000 --reload
```

En **otra terminal**, envía un PDF con texto seleccionable (no lo envíes al chat si es confidencial):

```bash
TOKEN="$(cat "$HOME/Desktop/tecnico-experto-token-local.txt")"
curl -sS -X POST 'http://127.0.0.1:8000/internal/machines/PRENSA-03/documents' \
  -H "X-Internal-Token: $TOKEN" \
  -F 'file=@/RUTA/A/TU/MANUAL.pdf;type=application/pdf'
```

No subas documentación industrial sin autorización. El token permanece fuera del proyecto;
elimínalo al acabar las pruebas. El servicio solo debe escuchar en 127.0.0.1.

## Pruebas y entrega

- Mantener las pruebas pytest en el repositorio, pero no cargar sus datos en producción.
- La creación de nuevas tablas no incluye datos de ejemplo.
- En el paso 8C/8D se generarán embeddings y se vincularán a `knowledge_chunks`.
- De cara a producción se revisará el aislamiento, autorización por máquina, almacenamiento de los PDF originales, eliminación y reindexación, análisis de archivos y límites de recursos.
