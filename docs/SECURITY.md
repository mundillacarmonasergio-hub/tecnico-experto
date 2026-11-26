# Endurecimiento de seguridad — lista del vídeo (25 medidas)

Estado: cambios de código preparados, **no certificados ni desplegados**. No utilizar datos industriales reales hasta completar los controles de producción y las pruebas. Ninguna aplicación es invulnerable.

| Medida del vídeo | Control y estado |
|---|---|
| 1. Autenticación sólida | JWT HS256 con expiración, emisor, cuenta activa y rol actual; refresh rotatorio. MFA TOTP obligatorio en prod; enrolamiento real pendiente. |
| 2. Claves API fuera del navegador | JWT firmado en backend; token interno solo servidor; futuras claves LLM únicamente servidor. |
| 3. Base de datos protegida | Puerto PostgreSQL local, usuario app sin DDL, owner para Flyway. Roles de IA/ETL separados en CI; pendiente validar Mac, separar DBA/Flyway y DW, red y TLS. |
| 4. HTTPS forzado | Plantilla Nginx redirige HTTP, TLS 1.2/1.3, HSTS; pendiente dominio, certificado y despliegue. No imponer HTTPS en localhost. |
| 5. Contraseñas con hash | Argon2id; nunca guardar contraseñas en claro. |
| 6. Validar en servidor | DTO Java/Jakarta, Pydantic, comprobaciones de negocio y permisos; ampliar casos límite. |
| 7. Protección XSS | React texto escapado, CSP de producción sin script inline, no HTML de usuario; probar QR y worker. |
| 8. Vigilar actividad rara | Logs de login y 429, logs Nginx. Pendiente alertas, retención y monitorización operativa. |
| 9. Blindar rutas admin | Spring Security y validación de cuenta/rol en cada JWT; autorización por objeto en incidencias. |
| 10. Consultas parametrizadas | JPA, parámetros JDBC y psycopg; revisar todos los SQL nuevos. |
| 11. Variables de entorno | Configuración externa, .env ignorado, secretos distintos por entorno. |
| 12. Límite de peticiones | Límites IP en backend, límites adicionales Nginx, login throttle existente; ajustar según carga y usar almacenamiento compartido si hay varias instancias. |
| 13. CORS restringido | API y web en el mismo origen; sin CORS permisivo; Vite local. |
| 14. Cabeceras de seguridad | CSP, no-sniff, frame DENY, referrer, HSTS y permissions policy en plantilla Nginx; probar cabeceras de respuestas reales. |
| 15. Cookies seguras | HttpOnly, SameSite Strict, Secure por defecto y obligatorio con perfil prod. |
| 16. Protección CSRF | Token CSRF obligatorio en operaciones browser con cookie; API de negocio Bearer sin cookies. |
| 17. Enlaces que caducan | Los QR identifican máquinas, no autorizan; autenticación y rol obligatorios. Si se añaden enlaces privados de descarga/restablecimiento deben ser firmados, de corta duración y de un solo uso cuando proceda. |
| 18. Límite de archivos | 5 MiB PDF, 100 páginas y 100000 caracteres por página; middleware cuenta bytes antes de multipart, incluido chunked. Proceso parser separado y cuotas; aislamiento obligatorio y antivirus/CDR pendientes. |
| 19. Precios en servidor | No hay pagos ni precios en la aplicación; no aplica. |
| 20. Sin depuración | FastAPI debug false, docs deshabilitadas; perfil prod sin asistente simulado y sin detalle de errores. |
| 21. Dependencias al día | Dependabot npm, Maven, pip, Compose, Actions; CI npm audit, pip-audit y OSV. OWASP manual con NVD_API_KEY. Actualizar y validar PRs; no asumir ausencia de CVEs. |
| 22. Fuera paquetes inútiles | CI genera árbol Maven y revisión de dependencias usadas; advertencias se revisan manualmente (Spring usa reflexión). No borrar dependencias a ciegas. |
| 23. Archivos expuestos | Nginx sirve solo dist y bloquea archivos sensibles y rutas internas; .gitignore ampliado. |
| 24. Secretos en Git | Guard de nombres de archivos en historial; Gitleaks ejecutado con excepciones exactas de fixtures históricas. |
| 25. Revocar claves | Pendiente actuación del propietario si existe exposición; rotar JWT, DB, token interno y futuras claves externas de forma coordinada; no cambiar a ciegas ni publicar secretos. |

## Despliegue y validación (requisito previo a producción)

1. En entorno de pruebas con Docker: backend `mvn clean test`; frontend `npm ci && npm run build && npm run lint && npm run test:qr && npm audit --audit-level=high`; Python instalar requirements y dev, ejecutar `python -m pytest` y `pip-audit`. Revisar CI. El análisis Maven puede requerir acceso a NVD/API key y tardar; configurar la clave como secreto CI si es necesaria.
2. Ejecutar `python3 scripts/check-tracked-secrets.py` y escaneo de contenido con Gitleaks (`gitleaks git --redact`); investigar cualquier hallazgo sin compartir el valor. No basta con .gitignore si algo estuvo comprometido.
3. Usar BD de producción nueva y credenciales independientes: `docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d postgres`, luego `docker compose -f docker-compose.yml -f docker-compose.prod.yml run --rm flyway`. No usar datos seed de desarrollo ni reutilizar su volumen.
4. Compilar frontend y copiar **solo dist**. Preparar Nginx con dominio/certificados válidos y archivo include; `nginx -t`. Servidor Java con perfil prod, cookies Secure y variables secretas; FastAPI exclusivamente loopback y concurrencia limitada (p. ej. uvicorn --host 127.0.0.1 --limit-concurrency 8). No publicar puertos 8000/8080/5432. Restringir firewall/red y limitar acceso de mantenimiento.
5. Probar desde navegador real: HTTPS y QR, permisos de cámara, login/refresh/logout, CSRF, XSS, acceso de operario a rutas admin (403), token de cuenta desactivada (401), límites (429/413), permisos sobre incidencias ajenas, acceso directo a servicios internos bloqueado. Verificar CSP sin excepciones de scripts.
6. Habilitar protección de rama y checks obligatorios desde GitHub, escaneo de secretos, alertas de dependencias y rotación ante incidente. Configurar alertas de 401/403/429, acceso admin, errores anómalos, copias cifradas y restauración probada. Logs privados sin credenciales. Evaluar vulnerabilidades antes de exposición.
7. Para revocar una clave comprometida: revocar en proveedor, crear nueva, actualizar almacén de secretos y todos los consumidores, reiniciar coordinadamente y verificar. JWT anterior queda inválido al rotar la firma; revocar sesiones de refresh por separado si procede. No reescribir historial ni borrar volúmenes automáticamente.

## Referencias
- OWASP REST Security Cheat Sheet: https://cheatsheetseries.owasp.org/cheatsheets/REST_Security_Cheat_Sheet.html
- Nginx: https://nginx.org/en/docs/http/ngx_http_core_module.html
- Dependabot: https://docs.github.com/en/code-security/reference/supply-chain-security/supported-ecosystems-and-repositories

## Auditoría de dependencias — 12.6B.2

- Evidencia previa (commit aac5719d8e74942a19445418110ef76c41c53968): [GitHub Actions, ejecución 45886108849](https://github.com/mundillacarmonasergio-hub/tecnico-experto/actions/runs/45886108849). 108 pruebas Java, 55 FastAPI, 8 analytics, frontend build/lint/QR correctos; npm audit 0 vulnerabilidades; ambos pip-audit sin vulnerabilidades conocidas. OWASP no pudo descargar datos NVD por clave API vacía. No equivale a una auditoría Java aprobada.
- CI audita Maven mediante OSV-Scanner v2.7.1 sobre un SBOM CycloneDX de dependencias resueltas (incluyendo tests), sin clave NVD, además de npm y pip. En pull requests y pushes de main/feat/** se ejecutan los controles; la programación semanal se ejecutará desde la rama por defecto una vez fusionada. Los resultados de esta configuración nueva deben verificarse antes de declarar la fase terminada.
- Ejecutar localmente desde la raíz con Docker iniciado:
  Desde `backend`: generar el SBOM con `mvn org.cyclonedx:cyclonedx-maven-plugin:2.9.1:makeBom -DincludeTestScope=true -DoutputFormat=json -DoutputName=dependencies.cdx` y ejecutar `docker run --rm --mount "type=bind,source=$PWD/target,target=/src,readonly" ghcr.io/google/osv-scanner:v2.7.1 scan source --lockfile=/src/dependencies.cdx.json`.
- OWASP se mantiene como auditoría adicional manual sobre main. Solicitar clave NVD en https://nvd.nist.gov/developers/request-an-api-key y guardarla como secreto de Actions llamado NVD_API_KEY, nunca en el repositorio ni en argumentos de línea de comandos con el valor visible. En local, una vez exportada de forma segura al entorno: `mvn -B org.owasp:dependency-check-maven:13.0.0:check -DnvdApiKeyEnvironmentVariable=NVD_API_KEY -DfailBuildOnCVSS=7`.
- No se eliminan dependencias funcionales ni se aplican actualizaciones forzadas. Pydantic se declara directamente porque el servicio lo importa; se utiliza la interfaz de respuestas de FastAPI. La reproducibilidad completa de Python requiere lockfiles por plataforma/entorno, que no se han generado en esta fase. Un resultado limpio solo cubre vulnerabilidades conocidas por los escáneres en la fecha y versiones analizadas.
- Contenedores y análisis de código/secretos: se abordarán con escáneres específicos en 12.6B.3.

Referencias: https://google.github.io/osv-scanner/supported-languages-and-lockfiles/ y https://dependency-check.github.io/DependencyCheck/dependency-check-maven/check-mojo.html

### Resultado de validación del 26/11/2026

- Bouncy Castle 1.84 presentaba GHSA-9pwp-9qqc-pr26 y GHSA-qp49-qgx5-5m26. Se actualizó a 1.85.
- En el equipo de desarrollo, con commit 61e7b93: 108 pruebas Java superadas, 139 componentes CycloneDX analizados por OSV, resultado No issues found. [CI correspondiente](https://github.com/mundillacarmonasergio-hub/tecnico-experto/actions/runs/45900247517) terminó correctamente. OWASP/NVD continúa como comprobación adicional pendiente de credencial.

## 12.6B.3 — Escaneo de secretos, código e imágenes

Workflow `.github/workflows/security-deep.yml`:
- Gitleaks 8.30.1, imagen fijada por digest, sin red durante el análisis, solo .git montado en lectura, historial alcanzable completo y hallazgos redactados al 100 %. No cubre commits irrecuperables ni archivos locales no versionados.
- Semgrep Community Edition 1.187.0, reglas p/default, ejecución sin cuenta y métricas desactivadas, Java/Python/TS. Se usa como análisis estático disponible sin contratar Code Security. Reglas obtenidas del registro; no equivale a cobertura completa de CodeQL.
- Trivy 0.72.0, analiza las imágenes reforzadas construidas desde los Dockerfiles del proyecto para linux/amd64 y linux/arm64, sin montar el socket Docker, informa y falla por vulnerabilidades HIGH o CRITICAL (incluidas las que no tienen fix). No cubre imágenes futuras no declaradas ni el host. Se revisará cada resultado sin suprimir indiscriminadamente alertas.
- CodeQL para Java, JS/TS, Python, preparado pero desactivado por defecto: repositorio privado, licencia no confirmada. Solo habilitar tras verificar disponibilidad en Settings > Advanced Security y definir variable de Actions ENABLE_CODEQL=true. No contratar ni cambiar visibilidad por este motivo.
- No publicar credenciales ni logs con secretos; revocar cualquier credencial real encontrada antes de considerar limpieza de historial. No modificar historial automáticamente.
- Estado: configuración subida, ejecución y revisión de hallazgos pendientes. Las herramientas no certifican seguridad absoluta.

Referencias: https://github.com/gitleaks/gitleaks ; https://semgrep.dev/products/community-edition ; https://trivy.dev/docs/v0.72/ ; https://docs.github.com/en/code-security/how-tos/find-and-fix-code-vulnerabilities/configure-code-scanning/configuring-advanced-setup-for-code-scanning

### Integración de imágenes reforzadas
- Gitleaks y Semgrep superados en la ejecución 45901338863; se documentaron cuatro coincidencias históricas exactas de fixtures de pruebas.
- Imágenes reforzadas verificadas en AMD64 y ARM64: [45902964638](https://github.com/mundillacarmonasergio-hub/tecnico-experto/actions/runs/45902964638), 0 hallazgos HIGH/CRITICAL. El Compose principal pasa a usar esos Dockerfiles; ver [migración lógica](HARDENED-DATABASE.md). Nueva validación de integración y migración local pendientes. No se ha auditado todavía el warehouse del compose adicional.

### 12.6B.5 — Auditoría HTTP inicial
V12 y permisos de solo inserción, pruebas de acceso y de rechazo de mutaciones. Ver [AUDIT.md](AUDIT.md) para cobertura, limitaciones y activación. Pendiente CI/local.

### 12.6B.6 — MFA de administradores
Implementación TOTP, cifrado de secretos, versionado de sesiones, alta/reset local y pruebas de integración. Ver [MFA.md](MFA.md); validación pendiente. Producción exige MFA, los administradores necesitan enrolamiento previo.

### 12.6B.7 — Protección documental
Analizador PDF separado y acotado, rechazo de contenido activo, controles de concurrencia y pruebas. Ver [PDF-SECURITY.md](PDF-SECURITY.md), incluyendo límites y requisitos antes de producción. CI pendiente.

### 12.6B.8 — Revocación y rotación
V14 vincula JWT con sesión activa; cambio de contraseña y revocación propia/administrativa, script de emergencia y procedimiento de rotación. Ver [CREDENTIAL-ROTATION.md](CREDENTIAL-ROTATION.md). Validación pendiente.

### 12.6B.9 — Copias de seguridad
Scripts para cifrado age en streaming, restore drill aislado, verificación de integridad y ronda CI con datos sintéticos. Ver [BACKUPS.md](BACKUPS.md). No se han ejecutado copias del equipo del usuario; planificación, destino externo y recuperación operativa pendientes.

### 12.6B.10 — Validación integral
Se añade una prueba real de integración con credenciales restringidas y se consolida la evidencia CI y los bloqueos de puesta en producción en [SECURITY-VALIDATION.md](SECURITY-VALIDATION.md). Nueva prueba pendiente. No confundir validación de desarrollo con autorización de despliegue.
