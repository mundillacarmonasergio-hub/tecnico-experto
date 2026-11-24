# Técnico Experto — Paso 8E: recuperación semántica por máquina y documento

## Objetivo

**Buscar fragmentos de manuales ya indexados** con el mismo modelo de 384 dimensiones de 8D y PostgreSQL/pgvector (distancia coseno). El servicio **no genera diagnósticos ni respuestas de chatbot**: devuelve fragmentos de texto, página y archivo, para que 8F/9 pueda utilizarlos como evidencia.

El endpoint es **interno** y se protege mediante `X-Internal-Token`. No debe invocarse directamente desde el navegador del técnico: la integración de Spring Boot añadirá autenticación y autorización del usuario en una fase posterior.

La búsqueda restringe los resultados a la **máquina activa** indicada en la ruta, al modelo `sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2` y, si se incluye, a un documento que debe pertenecer a esa máquina. El código **no cambia tablas, migraciones, embeddings ni datos existentes**, y no añade máquinas de ejemplo.

## 1. Instalar (misma rama de desarrollo)

```bash
cd ~/Desktop/tecnico-experto
unzip -o ~/Downloads/tecnico-experto-paso8e.zip -d ~/Desktop/tecnico-experto
```

El ZIP añade/modifica estos archivos:

- `ai-service/ai_service/search.py`: búsqueda vectorial por máquina/documento y fuente/página.
- `ai-service/ai_service/main.py`: nuevo endpoint, validación de entrada y protección interna.
- `ai-service/tests/test_search.py`: pruebas aisladas de permisos, filtros, errores y contenido.
- `docs/PASO8E-INSTRUCCIONES.md`: esta guía.

**No requiere nueva migración Flyway**: `V1` ya creó `knowledge_chunks` y su índice HNSW; `V3`–`V5` añadieron documento, fragmento y vínculo al vector.

## 2. Ejecutar todas las pruebas

```bash
cd ~/Desktop/tecnico-experto/ai-service
source .venv/bin/activate
python -m pytest -q
```

Resultado esperado para este conjunto de archivos: **51 passed**, aunque tu entorno puede mostrar la advertencia conocida de Starlette. Estas pruebas usan conexiones simuladas y NO constituyen todavía una prueba real de búsqueda PostgreSQL.

## 3. Arrancar FastAPI

En una terminal (detén el Uvicorn anterior con Ctrl+C si sigue abierto):

```bash
cd ~/Desktop/tecnico-experto/ai-service
source .venv/bin/activate
set -a
source ../.env
set +a
export AI_INTERNAL_TOKEN="$(cat "$HOME/Desktop/tecnico-experto-token-local.txt")"
python -m uvicorn ai_service.main:app --host 127.0.0.1 --port 8000 --reload
```

Mantén esta terminal abierta y comprueba que no hay errores de importación.

## 4. Preguntar por el PDF ficticio de desarrollo

Desde **otra terminal**:

```bash
TOKEN="$(cat "$HOME/Desktop/tecnico-experto-token-local.txt")"

curl -sS -X POST \
  "http://127.0.0.1:8000/internal/machines/PRENSA-03/search" \
  -H "X-Internal-Token: $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"query":"¿Qué identificador ficticio aparece en la segunda página?","top_k":5}' \
  | python3 -m json.tool
```

Si siguen existiendo los dos embeddings confirmados en 8D, esperamos `status: "ok"`, `total: 2`, y dos registros referenciados a las páginas 1 y 2. Uno debe contener `MOTOR-BETA-002`, el marcador ficticio de la segunda página. El orden exacto y la puntuación dependen del modelo, por lo que no se garantizan sin ejecutar la búsqueda real.

Para restringir a un documento concreto:

```bash
DOC_ID='1ca6da98-3875-4df0-8dbe-d0462b1e72d3'

curl -sS -X POST \
  "http://127.0.0.1:8000/internal/machines/PRENSA-03/search" \
  -H "X-Internal-Token: $TOKEN" \
  -H "Content-Type: application/json" \
  -d "{\"query\":\"Identificador ficticio del sensor\",\"top_k\":2,\"document_id\":\"$DOC_ID\"}" \
  | python3 -m json.tool
```

## 5. Interpretar la respuesta

```json
{
  "machine_uid": "PRENSA-03",
  "query": "¿Qué identificador ficticio aparece en la segunda página?",
  "model": "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2",
  "document_id": null,
  "status": "ok",
  "total": 2,
  "results": [
    {
      "document_id": "1ca6da98-3875-4df0-8dbe-d0462b1e72d3",
      "filename": "tecnico-experto-documento-prueba-8b.pdf",
      "page_number": 2,
      "chunk_index": 0,
      "content": "... MOTOR-BETA-002 ...",
      "similarity": 0.0
    }
  ]
}
```

**Ejemplo de forma, NO de valores reales**: la similitud `0.0`, los puntos suspensivos y el orden son ilustrativos. Debes leer la puntuación obtenida en tu Mac. El campo `total` expresa el número **devuelto** (hasta `top_k`), no todos los fragmentos posibles de la base.

`similarity` se calcula como `1 - distancia_coseno`. Es una medida de cercanía entre vectores, **no** una probabilidad de que el fragmento sea correcto ni una indicación de que el sistema puede reparar la máquina. No interpretaremos contenido de prueba como instrucciones industriales.

Si no hay vectores disponibles para ese ámbito/modelo, devuelve `status: "no_indexed_chunks"` con `results: []` y evita cargar el modelo. La búsqueda no escribe nada en PostgreSQL.

## 6. Seguridad y validaciones

- Cabecera interna obligatoria; sin cabecera o token incorrecto: HTTP 401.
- Preguntas de 3 a 400 caracteres; `top_k` de 1 a 10; `document_id` UUID opcional.
- Se valida que la máquina esté activa y que el documento opcional pertenezca a ella.
- PostgreSQL consulta con parámetros: **no interpolamos texto de la pregunta ni UID en SQL**.
- Los errores internos responden con mensajes neutros; no exponen credenciales.
- Mismo modelo de 8D para consultas, para evitar mezclar espacios vectoriales incompatibles.
- `127.0.0.1` únicamente: no conectar a Internet públicamente ni pasar el token al frontend.
- Se mantienen los datos ficticios únicamente en desarrollo; antes de producción se usará una base vacía y un mecanismo seguro para los manuales reales.

## Siguiente paso: 8F

Conectar Spring Boot al servicio interno de búsqueda, autorizando al técnico para acceder a la máquina y devolviendo evidencias trazables. El chatbot con generación de texto real es un paso posterior y **no debe inventar instrucciones industriales**.

Tras cerrar el bloque RAG, implementar el **lector de QR estático dentro de la app**: el técnico inicia sesión, escanea la etiqueta de la máquina, y entra directamente en su ficha/chat. La etiqueta no contiene credenciales y no cambia por actualizar los documentos.
