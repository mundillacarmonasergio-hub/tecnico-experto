# Técnico Experto

Plataforma de asistencia técnica industrial orientada a **medir y reducir los tiempos de parada de maquinaria** mediante inteligencia artificial, colaboración y análisis de datos.

> Proyecto en desarrollo. Complementa al GMAO existente; no pretende sustituirlo. Diseñado para un escenario inicial de aproximadamente 20 usuarios, pendiente de validación de carga y despliegue.

## Objetivos

- Facilitar el acceso a documentación técnica mediante el QR de cada máquina.
- Reducir el tiempo de diagnóstico recuperando información relevante de manuales, planos y soluciones verificadas.
- Permitir que varios operarios colaboren en una misma incidencia.
- Medir por separado la parada de maquinaria, las fases de resolución y las intervenciones individuales.
- Identificar cuellos de botella y evaluar las mejoras con indicadores reproducibles.

## Estado del proyecto

| Funcionalidad | Estado |
|---|---|
| PostgreSQL, pgvector, Docker y migraciones Flyway | Integrado |
| Backend Spring Boot, JWT, refresh tokens y roles | Integrado |
| Frontend React + TypeScript y gestión de máquinas | Integrado |
| Incidencias y chat persistente | Integrado; asistencia simulada en desarrollo |
| Ingesta documental, embeddings y búsqueda semántica RAG | Integrado |
| Pipeline ELT y Data Warehouse con dbt | Integrado |
| Escáner QR y acceso manual | Desarrollado en `feat/10-qr-scanner`; 11 pruebas QR superadas localmente; integración pendiente de verificar |
| Incidencias colaborativas y autoría de mensajes | Planificado |
| Medición de paradas y fases de resolución | Planificado |
| Recordatorios individuales y cierre por inactividad | Planificado |
| Asistente generativo conectado al RAG | Planificado |
| Interpretación multimodal de planos | Planificado; pendiente de planos reales |
| Reutilización de soluciones verificadas | Planificado |
| Dashboard de optimización | Planificado; base analítica existente |
| Integración con GMAO | Sujeta a viabilidad |
| Despliegue empresarial y pruebas de carga | Pendiente |

## Arquitectura

```mermaid
flowchart TD
    UI[React + TypeScript] --> API[Spring Boot]
    API --> DB[(PostgreSQL + pgvector)]
    API -. Integración prevista .-> AI[Python + FastAPI / RAG]
    AI --> DB
    DB --> ETL[Pipeline ELT Python]
    ETL --> DW[(Data Warehouse)]
    DW --> DBT[Transformaciones dbt]
    DBT -. Dashboard previsto .-> UI
```

La arquitectura objetivo contempla ejecución en infraestructura de la empresa y evaluación de un LLM local. La conexión generativa, el procesamiento visual y el despliegue definitivo todavía requieren validación.

| Capa | Tecnologías |
|---|---|
| Frontend | React, TypeScript, Vite |
| Backend | Java, Spring Boot, Spring Security, JPA |
| Persistencia | PostgreSQL, pgvector, Flyway |
| IA | Python, FastAPI, embeddings, RAG |
| Analítica | Python, SQL, dbt, Data Warehouse |
| Infraestructura | Docker, Docker Compose, GitHub |

## Diseño empresarial previsto

### Incidencias colaborativas

La incidencia pertenece a la máquina y conserva su usuario creador para trazabilidad. Los usuarios autorizados podrán descubrir incidencias activas, incorporarse a una existente, compartir contexto y finalizar su propia participación sin cerrar la de otros. Las operaciones concurrentes deberán protegerse con transacciones y restricciones de base de datos.

### Control de tiempos

Se distinguirán tres registros: parada real de máquina, incidencia de diagnóstico y participación individual. Si tres técnicos trabajan durante una parada de 60 minutos, esa parada se contabiliza una sola vez; el tiempo de intervención acumulado se calcula por separado.

Se propone enviar un recordatorio individual tras 30 minutos y finalizar la participación si no se responde en otros 30 minutos. Una respuesta afirmativa reinicia el seguimiento. La falta de respuesta no acredita que la máquina haya vuelto a producir: la parada requiere confirmación explícita o una señal industrial validada.

### Inteligencia artificial

El RAG documental ya dispone de ingesta, embeddings y recuperación semántica. Se ampliará con generación de respuestas con referencias, procesamiento multimodal de planos y recuperación de soluciones verificadas. No se presupone que el modelo haya sido entrenado con planos reales ni que las respuestas sean automáticamente correctas. Las recomendaciones deben respetar los procedimientos de seguridad autorizados.

### Analítica

El pipeline ELT y dbt existentes servirán de base para medir tiempos de parada, diagnóstico, reparación y espera; tiempo medio de reparación con intervalo definido; causas recurrentes y evolución de los indicadores. Los cierres no verificados se distinguirán de las paradas confirmadas. No se atribuirán mejoras a la IA sin evidencia suficiente.

## Estructura

| Carpeta | Contenido |
|---|---|
| `db/` | PostgreSQL y datos de desarrollo |
| `backend/` | API Spring Boot y migraciones Flyway |
| `frontend/` | Interfaz React + TypeScript |
| `ai-service/` | Servicio FastAPI y RAG |
| `analytics/` | Pipeline ELT, modelos dbt y pruebas |
| `scripts/` | Utilidades |
| `docs/` | Arquitectura, documentación y decisiones |

## Hoja de ruta

- [x] Bloques 1–6: infraestructura, seguridad y máquinas.
- [x] Bloque 7: incidencias y chat inicial.
- [x] Bloque 8: RAG documental.
- [x] Bloque 9: pipeline analítico.
- [ ] Bloque 10: cerrar integración del escáner QR.
- [ ] Bloque 11: incidencias colaborativas, permisos, concurrencia y chat compartido.
- [ ] Bloque 12: tiempos de parada, fases y cierre confirmado.
- [ ] Bloque 13: recordatorios y seguimiento individual.
- [ ] Bloque 14: conexión generativa al RAG y procesamiento multimodal.
- [ ] Bloque 15: conocimiento de soluciones verificadas.
- [ ] Bloque 16: dashboard empresarial.
- [ ] Bloque 17: evaluar integración con GMAO.
- [ ] Bloque 18: seguridad, auditoría, pruebas multiusuario y despliegue.

La numeración anterior refleja la nueva planificación; [docs/ROADMAP.md](docs/ROADMAP.md) contiene la planificación histórica y deberá reconciliarse con ella.

## Arranque rápido de la base de datos

Requisitos: Docker y Docker Compose. Desde la raíz, configura `.env` según `.env.example`, con credenciales propias. No sobrescribas una configuración existente ni subas secretos al repositorio.

Para una instalación existente, sigue [la migración segura](docs/HARDENED-DATABASE.md). No reutilices el volumen Debian en Alpine.

Solo para una instalación nueva sin datos anteriores:

```bash
bash scripts/build-hardened-images.sh
docker volume create tecnico-experto_pgdata_hardened
docker compose up -d postgres
docker compose run --rm flyway
```

Consulta [db/README.md](db/README.md) para detalles de base de datos y [analytics/README.md](analytics/README.md) para la parte analítica. Estos comandos inicializan la base de datos; no arrancan toda la aplicación. Para actualizar una instalación existente y levantar todos los servicios, consultar [validación local del paso 12](docs/STEP-12-LOCAL-VALIDATION.md).

## Desarrollo y seguridad

Consulta [CONTRIBUTING.md](CONTRIBUTING.md). Los cambios deben revisarse y probarse antes de integrarse. La documentación industrial real, las credenciales y los datos de producción no deben publicarse en GitHub.
