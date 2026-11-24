# Técnico Experto — Paso 8D: embeddings locales y PostgreSQL/pgvector

## Objetivo

Convertir los fragmentos del 8C en **embeddings reales de 384 dimensiones**, usando el modelo multilingüe `sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2` mediante FastEmbed/ONNX en la CPU del Mac. Se guardan en la tabla preexistente `knowledge_chunks` con referencia a `knowledge_document_chunks.id`, al documento, a la página y al nombre del modelo. **No genera respuestas ni diagnósticos**.

Fuentes del modelo: <https://qdrant.github.io/fastembed/examples/Supported_Models/> y <https://qdrant.tech/documentation/embeddings/fastembed/>. Modelo de aprox. 220 MB; la primera ejecución requiere Internet y puede tardar más. Se reutiliza la caché en usos posteriores.

**La actualización no necesita manuales reales**: reutiliza el PDF ficticio de desarrollo guardado anteriormente. En producción se empleará una base nueva, sin documentos ni vectores ficticios.

## 1. Instalar la actualización (misma rama)

```bash
cd ~/Desktop/tecnico-experto
unzip -o ~/Downloads/tecnico-experto-paso8d.zip -d ~/Desktop/tecnico-experto
```

Archivos de esta entrega: migración `V5`, módulo `embeddings.py`, cambios en `main.py` y `requirements.txt`, tests nuevos y esta guía. No sobrescribe el código del paso 8C excepto `main.py` y `requirements.txt` para añadir endpoints/dependencia.

## 2. Aplicar Flyway (sin borrar volúmenes)

```bash
cd ~/Desktop/tecnico-experto
docker compose up -d postgres
docker compose run --rm flyway
```

Debe validar 5 migraciones y aplicar `5 - knowledge embeddings link`. No volver a editar `V1` ni `V4`. El callback `afterMigrate - dev seed` es solo para desarrollo; excluirlo en producción.

## 3. Instalar dependencia y ejecutar pruebas

```bash
cd ~/Desktop/tecnico-experto/ai-service
source .venv/bin/activate
python -m pip install -r requirements-dev.txt
python -m pytest -q
```

Esperado: **32 passed**, salvo diferencias futuras de dependencias; el aviso de Starlette ya observado puede persistir. Los tests sustituyen el modelo por dobles: **no descargan el modelo real ni insertan datos**.

## 4. Arrancar FastAPI

En una primera terminal:

```bash
cd ~/Desktop/tecnico-experto/ai-service
source .venv/bin/activate
set -a
source ../.env
set +a
export AI_INTERNAL_TOKEN="$(cat "$HOME/Desktop/tecnico-experto-token-local.txt")"
python -m uvicorn ai_service.main:app --host 127.0.0.1 --port 8000 --reload
```

Mantén el servidor en esa terminal. No publiques el token ni expongas este servicio al navegador/frontend.

## 5. Generar embeddings del PDF de desarrollo

Desde otra terminal (el documento ya existe en la base):

```bash
TOKEN="$(cat "$HOME/Desktop/tecnico-experto-token-local.txt")"
DOC_ID='1ca6da98-3875-4df0-8dbe-d0462b1e72d3'

curl -i -X POST \
  "http://127.0.0.1:8000/internal/documents/$DOC_ID/embeddings" \
  -H "X-Internal-Token: $TOKEN"
```

La primera ejecución descargará el modelo multilingüe de FastEmbed (~220 MB). Debe devolver `200 OK`, `dimensions: 384`, `vectors_added: 2`, `total_chunks: 2` y `created: true` si aún no se había indexado. Son valores esperados **solo si siguen los dos fragmentos de tu PDF de prueba**.

Para comprobar los resultados:

```bash
curl -sS \
  "http://127.0.0.1:8000/internal/documents/$DOC_ID/embeddings" \
  -H "X-Internal-Token: $TOKEN" | python3 -m json.tool
```

Esperado: `embedded_chunks: 2`, `pending_chunks: 0`, `model_mismatch: false`. Repite el POST: deberá devolver `created: false` y `vectors_added: 0`, sin duplicaciones.

Opcionalmente, inspecciona las referencias en PostgreSQL (no se muestran los 384 números):

```bash
cd ~/Desktop/tecnico-experto
docker compose exec postgres sh -lc 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT k.page, k.embedding_model, vector_dims(k.embedding) AS dimensiones FROM knowledge_chunks k JOIN knowledge_document_chunks c ON c.id = k.source_chunk_id JOIN knowledge_documents d ON d.id = c.document_id WHERE d.id = '\''1ca6da98-3875-4df0-8dbe-d0462b1e72d3'\'' ORDER BY k.page;"'
```

## Seguridad y límites

- POST/GET protegidos por `X-Internal-Token`. Arranque privado en `127.0.0.1`.
- Los modelos se descargan solo la primera vez: no se carga nada al iniciar FastAPI ni al ejecutar unit tests.
- El contenido documental y el texto vectorizado no se muestran en los nuevos endpoints; solo devuelven metadatos.
- El modelo genera representaciones numéricas, **no realiza diagnósticos industriales**.
- Los vectores están asociados a su fragmento de origen, modelo, documento, máquina y página.
- El índice HNSW ya existe en `knowledge_chunks` desde V1.
- Si un documento fue indexado con otro modelo, se detiene la operación con HTTP 409: no mezcla vectores incompatibles ni cambia silenciosamente el modelo.
- No elimina ni modifica los datos de desarrollo. Antes de producción se desplegará una base independiente sin datos ficticios y se revisará el script `afterMigrate` de desarrollo.
- No hacer commit ni PR hasta comprobar `pytest`, migración, POST y GET en el Mac.

## Siguiente: 8E

Buscar por similitud coseno usando el **mismo modelo** para convertir una pregunta en vector, filtrar por máquina/documento y devolver contenido con fuentes. Los ejemplos de prueba no se considerarán hechos técnicos reales.
