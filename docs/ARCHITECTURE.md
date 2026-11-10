# Arquitectura

```
móvil/tablet (React, escáner QR)
        │ HTTPS
        ▼
Spring Boot (usuarios, roles, máquinas, incidencias, chat)
   ├── PostgreSQL + pgvector
   └── HTTP ──► ai-service (FastAPI): RAG, clasificador, Ollama
```

- Todo se ejecuta en el servidor de la empresa; el móvil es solo cliente.
- El LLM es local (Ollama), los datos no salen de la red.
- Cada máquina tiene su propio conocimiento: el RAG filtra por `machine_id`.
- Los avisos de seguridad (bloqueo, EPIs) son reglas fijas, no los decide el LLM.
