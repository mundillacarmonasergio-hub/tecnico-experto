# 12.6B.7 — Protección documental

- Autenticación interna antes de leer cuerpo, máximo de 5 MiB de PDF y 64 KiB de sobre multipart. Máximo dos cargas concurrentes por proceso y 20 s de recepción.
- Analizador separado de FastAPI, intérprete aislado, directorio temporal privado, entorno mínimo sin credenciales de BD ni token interno; entrada por stdin y salida acotada. Sin dependencia nueva. El servidor delega trabajo bloqueante al threadpool.
- Límite de CPU de 8 s (hard 9 s), tiempo de pared de 15 s, salida de 8 MiB, sin core dumps. Linux limita espacio virtual a 512 MiB; macOS no tiene ese límite en esta implementación. Máximo dos analizadores por proceso.
- Rechazo de cifrado, acciones activas, JavaScript, adjuntos, formularios, multimedia y referencias externas detectadas en objetos alcanzables; profundidad y cantidad de objetos acotadas. Algunos PDF benignos con formularios/enlaces/acciones de navegación se rechazan deliberadamente. Cabecera, nombre y estructura estrictos; 100 páginas, 100000 caracteres/página, máximo 1000000 caracteres/documento.
- Solo texto y metadatos se guardan en PostgreSQL, con SHA-256 e idempotencia por máquina; no se almacena el binario. Mensajes de error fijos y sin salida diagnóstica del parser. La BD no se toca si falla el análisis.
- Pruebas con PDF textual real, JavaScript, adjunto, cifrado, nombre inválido, timeout, ausencia de credenciales y saturación.

## Límites
El proceso auxiliar no es un sandbox de seguridad del sistema operativo: ejecuta con el mismo UID y no tiene aislamiento obligatorio de red/archivos. Las comprobaciones de estructura no sustituyen antivirus ni CDR, ni detectan todo contenido malicioso. Antes de aceptar documentos no confiables en producción se requiere aislamiento adicional de contenedor/UID, sistema de archivos de solo lectura y red deshabilitada, revisión de antivirus según política de empresa, y validación de carga. El límite concurrente es por proceso; para múltiples workers debe dimensionarse globalmente. El texto recuperado sigue siendo entrada no confiable para el futuro LLM; no debe ejecutar instrucciones de documentos. No se han revalidado documentos almacenados antes de este cambio.
