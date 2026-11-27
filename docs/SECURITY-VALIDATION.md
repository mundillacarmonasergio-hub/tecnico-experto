# 12.6B.10 — Validación integral y condiciones de puesta en producción

## Evidencia comprobada hasta el commit 13265f8
| Control | Evidencia |
|---|---|
| Dependencias, backend, frontend y Python | [45906909839](https://github.com/mundillacarmonasergio-hub/tecnico-experto/actions/runs/45906909839) |
| Gitleaks, Semgrep, PostgreSQL/Flyway y permisos en AMD64/ARM64 | [45906909868](https://github.com/mundillacarmonasergio-hub/tecnico-experto/actions/runs/45906909868) |
| MFA y revocación de JWT | Pruebas Java de las mismas ejecuciones |
| PDF, rechazo de contenido activo y límites | Pruebas Python de las mismas ejecuciones |
| Backup cifrado y recuperación de ambas bases | [45907381713](https://github.com/mundillacarmonasergio-hub/tecnico-experto/actions/runs/45907381713), superado en ambas arquitecturas |

## Nueva prueba integrada
El job restricted-integration construye las imágenes reforzadas y crea dos bases efímeras. Aplica Flyway y la política de roles. Arranca la aplicación Java empaquetada con DB_APP_USER (no el propietario), prueba login, creación de usuario, permisos, una incidencia con parada, retorno a producción, historial y revocación. Comprueba que se escriben registros de auditoría. FastAPI ejecuta su API con tecnico_ai contra esa misma base y carga un PDF sintético, prueba idempotencia, fragmentación y denegación de operaciones ajenas. Analytics extrae con tecnico_etl y ejecuta el dbt build real en el DW, verificando filas y denegación de lectura de contraseñas. Sin descarga de modelos/embeddings reales; sin secretos de producción. El test usa configuración de desarrollo sin MFA obligatorio; las pruebas MFA específicas están en Security checks. No equivale a pruebas de red empresarial ni navegador real. Estado: superada en el commit ba2a2a3 ([Security deep scans](https://github.com/mundillacarmonasergio-hub/tecnico-experto/actions/runs/45908355754)); Security checks también superado.

## Bloqueos antes de desplegar datos industriales
- Migración real del volumen local, aplicación de los roles y verificación del Mac pendientes. No borrar el volumen original.
- Flyway todavía usa el superusuario inicial de PostgreSQL; separar propietario, migrador y DBA. El DW usa un propietario para ETL/dbt: dividir roles y auditar su imagen postgres:16 (no incluida en el Trivy de las dos imágenes reforzadas).
- Certificado y dominio reales, Nginx, firewall, HTTPS, cookies, cámara/QR y pruebas en navegador; confirmar ausencia de exposición de puertos internos.
- Custodia de secretos separada por proceso, alta MFA de administradores, procedimientos de recuperación y rotación real. Controles frontend para cambio de contraseña/revocación aún pendientes.
- Aislamiento obligatorio del parser PDF, política de malware/CDR, validar documentos antiguos, carga concurrente.
- Backups externos con retención, planificación, restauración con datos reales y objetivos RPO/RTO medidos; monitorización y alertas.
- Auditoría de tareas internas, exportación inmutable a destino separado y política de retención.
- CodeQL y OWASP/NVD adicionales no ejecutados cuando se omiten por configuración/licencia. Protección de rama y controles de despliegue a cargo del propietario.
- Reproducibilidad completa de dependencias Python e imágenes actualizadas; pruebas con datos sintéticos no constituyen certificación ni pentest.
- Verificar autorización y negocio al desactivar una máquina con parada activa y recuperación de paradas sin incidencia; pendiente antes de producción.

El desarrollo puede avanzar tras la validación CI sin autorizar producción. No declarar seguridad absoluta ni activar despliegue automáticamente. El paso 12.7 está implementado y validado en CI; la validación local del paso 12.8 se recoge en [STEP-12-LOCAL-VALIDATION.md](STEP-12-LOCAL-VALIDATION.md).
