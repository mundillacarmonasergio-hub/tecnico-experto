# Endurecimiento de seguridad — lista del vídeo (25 medidas)

Estado: cambios de código preparados, **no certificados ni desplegados**. No utilizar datos industriales reales hasta completar los controles de producción y las pruebas. Ninguna aplicación es invulnerable.

| Medida del vídeo | Control y estado |
|---|---|
| 1. Autenticación sólida | JWT HS256 con expiración, emisor, cuenta activa y rol actual; refresh rotatorio. Pendiente MFA para administradores si se expone fuera de la red industrial. |
| 2. Claves API fuera del navegador | JWT firmado en backend; token interno solo servidor; futuras claves LLM únicamente servidor. |
| 3. Base de datos protegida | Puerto PostgreSQL local, usuario app sin DDL, owner para Flyway. Pendiente separar privilegios de IA/ETL y validar reglas de red, TLS remoto y backups. |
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
| 18. Límite de archivos | 5 MiB PDF, 100 páginas y 100000 caracteres por página; middleware cuenta bytes antes de multipart, incluido chunked. Pendiente aislamiento del parser, antivirus y cuotas de concurrencia. |
| 19. Precios en servidor | No hay pagos ni precios en la aplicación; no aplica. |
| 20. Sin depuración | FastAPI debug false, docs deshabilitadas; perfil prod sin asistente simulado y sin detalle de errores. |
| 21. Dependencias al día | Dependabot npm, Maven, pip, Compose, Actions; CI npm audit, pip-audit y OSV. OWASP manual con NVD_API_KEY. Actualizar y validar PRs; no asumir ausencia de CVEs. |
| 22. Fuera paquetes inútiles | CI genera árbol Maven y revisión de dependencias usadas; advertencias se revisan manualmente (Spring usa reflexión). No borrar dependencias a ciegas. |
| 23. Archivos expuestos | Nginx sirve solo dist y bloquea archivos sensibles y rutas internas; .gitignore ampliado. |
| 24. Secretos en Git | Guard de nombres de archivos en historial; pendiente escaneo de contenido completo con Gitleaks y revisión de resultados sin publicar secretos. |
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
- CI ahora audita Maven mediante OSV-Scanner v2.7.1 (incluidas dependencias transitivas según su soporte para pom.xml), sin clave NVD, además de npm y pip. En pull requests y pushes de main/feat/** se ejecutan los controles; la programación semanal se ejecutará desde la rama por defecto una vez fusionada. Los resultados de esta configuración nueva deben verificarse antes de declarar la fase terminada.
- Ejecutar localmente desde la raíz con Docker iniciado:
  `docker run --rm --mount "type=bind,source=$PWD/backend,target=/src,readonly" ghcr.io/google/osv-scanner:v2.7.1 scan source --lockfile=/src/pom.xml`.
- OWASP se mantiene como auditoría adicional manual sobre main. Solicitar clave NVD en https://nvd.nist.gov/developers/request-an-api-key y guardarla como secreto de Actions llamado NVD_API_KEY, nunca en el repositorio ni en argumentos de línea de comandos con el valor visible. En local, una vez exportada de forma segura al entorno: `mvn -B org.owasp:dependency-check-maven:13.0.0:check -DnvdApiKeyEnvironmentVariable=NVD_API_KEY -DfailBuildOnCVSS=7`.
- No se eliminan dependencias funcionales ni se aplican actualizaciones forzadas. Pydantic se declara directamente porque el servicio lo importa; se utiliza la interfaz de respuestas de FastAPI. La reproducibilidad completa de Python requiere lockfiles por plataforma/entorno, que no se han generado en esta fase. Un resultado limpio solo cubre vulnerabilidades conocidas por los escáneres en la fecha y versiones analizadas.
- Contenedores y análisis de código/secretos: se abordarán con escáneres específicos en 12.6B.3.

Referencias: https://google.github.io/osv-scanner/supported-languages-and-lockfiles/ y https://dependency-check.github.io/DependencyCheck/dependency-check-maven/check-mojo.html
