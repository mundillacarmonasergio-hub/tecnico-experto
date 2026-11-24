# Paso 8F — Spring Boot ↔ FastAPI (consulta documental autenticada)

## Objetivo

Conectar la búsqueda vectorial de 8E con el backend existente. El navegador **no conoce** `AI_INTERNAL_TOKEN` ni se conecta directamente a FastAPI. Solo Spring Boot realiza esa llamada interna, tras comprobar JWT, usuario habilitado y máquina activa.

Este paso **no** sustituye el chat simulado ni genera diagnósticos. El posterior chatbot utilizará las evidencias que aquí recuperamos. No hay migración de BD ni se insertan datos permanentes de prueba.

## Archivos

- `backend/src/main/java/com/tecnicoexperto/knowledge/` — controlador, validaciones, servicio y cliente HTTP.
- `backend/src/main/java/com/tecnicoexperto/config/SecurityConfig.java` — nueva ruta POST para usuarios autenticados.
- `backend/src/main/java/com/tecnicoexperto/common/error/ApiExceptionHandler.java` — error seguro 503.
- `backend/src/main/resources/application.yml` — configuración del cliente interno.
- `backend/src/test/java/com/tecnicoexperto/knowledge/` — pruebas unitarias e integración de seguridad.
- `scripts/verify-8f.sh` — prueba manual de punta a punta, solicita credenciales sin almacenarlas.

## 1. Antes de instalar

Desde la raíz `~/Desktop/tecnico-experto`, comprobar `git branch --show-current` (esperado `feat/08-fastapi-rag`) y `git status --short`. Mantener 8A–8E; el ZIP **solo** contiene archivos del 8F.

## 2. Instalar

```bash
cd ~/Desktop/tecnico-experto
unzip -o ~/Downloads/tecnico-experto-paso8f.zip -d .
```

No se ejecuta `docker compose down -v`, ni se modifica Flyway.

## 3. Pruebas

Con Docker Desktop en funcionamiento:

```bash
cd ~/Desktop/tecnico-experto/backend
mvn test
```

Las pruebas nuevas comprueban: cabecera de autorización entre servidores, transformación de la respuesta Python, rechazo sin token, conversión segura de errores de FastAPI, usuario deshabilitado, pregunta inválida, JWT obligatorio y máquina inexistente. No necesitan descargar modelos. **No se han ejecutado en el entorno donde se generó el ZIP porque no había Maven disponible.** Deben validarse en el Mac.

## 4. Arrancar ambos servidores (dos terminales)

### Terminal A — FastAPI

```bash
cd ~/Desktop/tecnico-experto/ai-service
source .venv/bin/activate
set -a
source ../.env
set +a
export AI_INTERNAL_TOKEN="$(cat "$HOME/Desktop/tecnico-experto-token-local.txt")"
python -m uvicorn ai_service.main:app --host 127.0.0.1 --port 8000 --reload
```

### Terminal B — Spring Boot

```bash
cd ~/Desktop/tecnico-experto
set -a
source .env
set +a
export AI_INTERNAL_TOKEN="$(cat "$HOME/Desktop/tecnico-experto-token-local.txt")"
export AI_SERVICE_BASE_URL="http://127.0.0.1:8000"
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

Si ya hay un backend ejecutándose en el puerto 8080, detenerlo antes de arrancar uno nuevo. PostgreSQL debe seguir levantado.

### Terminal C — Verificar desde Spring Boot

```bash
cd ~/Desktop/tecnico-experto
bash scripts/verify-8f.sh PRENSA-03
```

Introducir el **usuario y contraseña de desarrollo ya existentes**. No escribirlos en el código ni enviarlos por el chat. El script inicia sesión, obtiene un JWT y hace la consulta **a Spring Boot, puerto 8080**, en lugar de ir directamente a FastAPI. Devolverá un JSON con `machineUid`, `query`, `status`, `total` y `results`, con los campos `filename`, `pageNumber`, `content`, `similarity`, etc.

La búsqueda de prueba hace referencia al PDF ficticio del 8B, por lo que el resultado correcto, si `PRENSA-03` y sus embeddings siguen presentes, deberá incluir `MOTOR-BETA-002` en la página 2; la puntuación exacta no está garantizada.

## Reglas de seguridad

- El token interno se lee en el entorno del **backend** y del **ai-service**: ambos deben tener el mismo valor. No incluirlo en React, en una petición del navegador ni en Git.
- Solo se permite preguntar por máquinas **activas**, y se valida el JWT y que el usuario siga habilitado.
- La petición limita `query` a 3–400 caracteres y `topK` de 1 a 10 (por defecto 5).
- Si falta FastAPI o su token, se devuelve un 503 sin divulgar el secreto.
- No se permite enviar desde el navegador la dirección del servidor Python.
- Esta etapa recupera texto documental y **no** lo convierte en instrucciones de reparación.

## Pendientes para producción

Retirar los datos y usuarios de prueba, aislar completamente la base de producción y eliminar el *seed* de desarrollo de Flyway en dicho entorno. Más adelante, limitar la frecuencia de consultas para evitar saturar el modelo local, y añadir el chatbot real con citas. Tras completar el bloque 8, desarrollar el lector de QR estático **dentro de React** sin mostrar un QR grande en la ficha del operario; las etiquetas impresas quedarán en administración.
