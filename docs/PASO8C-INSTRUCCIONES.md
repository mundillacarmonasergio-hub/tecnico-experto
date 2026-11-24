# Técnico Experto — Paso 8C: fragmentación de texto de manuales

## Qué hace

Transforma las páginas **ya extraídas en el 8B** en fragmentos reutilizables para el futuro RAG. Conserva el documento de origen, el número de página, el orden y el intervalo de caracteres `[start_offset, end_offset)` dentro del texto guardado en `knowledge_document_pages`.

- Tamaño máximo: **700 caracteres por fragmento**; solapamiento objetivo de **100 caracteres** (el corte en palabras puede variar el solapamiento ligeramente).
- Nunca mezcla páginas de documentos distintos ni genera contenido nuevo.
- Las llamadas repetidas para un mismo documento devuelven `created: false`, sin duplicar fragmentos.
- La inserción es transaccional y bloquea la fila del documento para evitar duplicados concurrentes.
- Máximo **5000 fragmentos por documento**; si se supera, devuelve HTTP 422 sin crear fragmentos.
- **Todavía no genera embeddings ni escribe en `knowledge_chunks`**: esa tabla de V1 obliga a rellenar un vector de 384 dimensiones. En 8D se vincularán ambos sistemas.

## Instalación (en la rama feat/08-fastapi-rag)

Descomprime `tecnico-experto-paso8c.zip` en la raíz del repositorio del Mac. Solo contiene archivos nuevos o modificados de este paso; no elimina archivos anteriores.

```bash
cd ~/Desktop/tecnico-experto
unzip -o ~/Downloads/tecnico-experto-paso8c.zip -d ~/Desktop/tecnico-experto
```

Con Docker Desktop funcionando, aplica la migración **V4** (sin borrar volúmenes):

```bash
cd ~/Desktop/tecnico-experto
docker compose up -d postgres
docker compose run --rm flyway
```

Debería indicar que migra `public` desde la versión 3 a `4 - knowledge document chunks`. Si `afterMigrate - dev seed` aparece, es la configuración actual de desarrollo, no una carga que deba habilitarse en producción.

Pruebas:

```bash
cd ~/Desktop/tecnico-experto/ai-service
source .venv/bin/activate
python -m pytest -q
```

Esperado: **20 passed**; puede quedar la advertencia de Starlette/httpx vista en pasos previos.

## Probar con tu documento ficticio del 8B

El documento que registraste con `PRENSA-03` tenía identificador:

`1ca6da98-3875-4df0-8dbe-d0462b1e72d3`

Comprueba que sigue existiendo en tu base de datos local. En una primera terminal, inicia FastAPI con el mismo token de la prueba del 8B; no lo compartas ni lo metas en Git:

```bash
cd ~/Desktop/tecnico-experto/ai-service
source .venv/bin/activate
set -a
source ../.env
set +a
export AI_INTERNAL_TOKEN="$(cat "$HOME/Desktop/tecnico-experto-token-local.txt")"
python -m uvicorn ai_service.main:app --host 127.0.0.1 --port 8000 --reload
```

En otra terminal:

```bash
TOKEN="$(cat "$HOME/Desktop/tecnico-experto-token-local.txt")"
DOC_ID='1ca6da98-3875-4df0-8dbe-d0462b1e72d3'

curl -sS -i -X POST \
  "http://127.0.0.1:8000/internal/documents/$DOC_ID/chunks" \
  -H "X-Internal-Token: $TOKEN"
```

Resultado orientativo: `created: true`, `chunk_count: 2`, `pages_with_text: 2`, `chunk_size_chars: 700`, `overlap_chars: 100`. El conteo exacto depende del texto de páginas guardado. Una segunda llamada debe devolver `created: false`.

Consulta los fragmentos (autorización por token obligatoria):

```bash
curl -sS \
  "http://127.0.0.1:8000/internal/documents/$DOC_ID/chunks?limit=20&offset=0" \
  -H "X-Internal-Token: $TOKEN" | python3 -m json.tool
```

Cada fragmento contiene `page_number`, `chunk_index`, `start_offset`, `end_offset` y `content`.

### Control opcional directamente en PostgreSQL

```bash
cd ~/Desktop/tecnico-experto
# El contenedor recupera las credenciales que ya tiene configuradas:
docker compose exec postgres sh -lc 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT page_number, chunk_index, length(content) AS caracteres FROM knowledge_document_chunks ORDER BY page_number, chunk_index LIMIT 20;"'
```

## Seguridad, límites y entrega final

- `POST` y `GET` requieren `X-Internal-Token`; FastAPI debe escuchar en `127.0.0.1` durante desarrollo.
- El token no debe publicarse en GitHub, ni exponerse al navegador React.
- Los tests trabajan con dobles de BD y no insertan datos ficticios permanentes.
- El documento de prueba del 8B y los fragmentos de este paso solo deben estar en desarrollo. **Producción se desplegará con BD independiente y sin seed de pruebas**.
- Los PDF originales no se guardan aún, ni hay OCR, ni embeddings, ni respuestas de IA.
- Si cambian las reglas de fragmentación, habrá que implementar reindexación controlada (no borrar datos a mano).
- No ejecutar `docker compose down -v` para limpiar pruebas: destruiría volúmenes y datos locales.

**No hagas commit/PR hasta validar `pytest`, la migración V4, la creación y la lectura de fragmentos en tu Mac.**
