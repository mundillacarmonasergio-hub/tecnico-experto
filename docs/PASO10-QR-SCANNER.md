# Paso 10 — Escáner QR integrado

## Alcance

La aplicación **ya tenía** generación, descarga e impresión de etiquetas QR en `MachineQr.tsx`. Este cambio añade lectura de etiquetas desde la aplicación React sin modificar Spring Boot, los permisos JWT o el formato de los QR existentes.

Ruta protegida: `/scan` (acceso desde el panel). El usuario puede:
- Activar/desactivar la cámara y escanear un QR generado por la propia aplicación.
- Seleccionar una imagen de un QR y leerla localmente.
- Seguir utilizando la introducción manual del identificador desde el panel.

Los QR contienen rutas `/machines/<uid>` del mismo origen. Se valida el UID y se rechazan esquemas no HTTP(S), redirecciones externas, URLs con credenciales o parámetros. El contenido del QR no se envía a terceros. La API de máquinas sigue requiriendo sesión autenticada.

## Pruebas en Mac

1. `cd ~/Desktop/tecnico-experto`
2. `git fetch origin && git switch feat/10-qr-scanner && git pull --ff-only origin feat/10-qr-scanner`
3. `cd frontend && npm install` (esto actualiza `package-lock.json`; **no uses npm ci** hasta que se comitee el lock actualizado).
4. `npm run test:qr`
5. `npm run build`
6. `npm run lint`
7. Con backend iniciado, `npm run dev`. Accede a `http://localhost:5173`, autentícate y elige «Escanear QR con la cámara o desde una imagen».
8. Comprueba con un QR de una máquina real que lleva a su ficha, y con otro QR que apunte a una URL externa que no navega fuera del sitio.

**No dar por validado hasta ejecutar el flujo en navegador real.**

## Cámara en un iPhone

La cámara web necesita un **contexto seguro**: HTTPS, o `localhost` en el mismo dispositivo. El acceso desde el iPhone mediante `http://IP-LAN:5173` no es un contexto seguro y no sirve para validar la cámara. Para pruebas reales en iPhone usa un despliegue HTTPS accesible desde el teléfono, con backend accesible a través del mismo origen/proxy. El QR creado en localhost tampoco es accesible desde otro dispositivo. No incluyas credenciales en un enlace o un QR.

No publicamos automáticamente el servidor de desarrollo ni abrimos puertos hacia Internet.

## Antes del merge

- Confirmar `npm run test:qr`, `npm run build` y `npm run lint`.
- Confirmar cámara y/o lectura desde imagen en navegador.
- Añadir y subir `frontend/package-lock.json` actualizado tras `npm install`, evitando incluir archivos `.env`, `dist/` o secretos.
