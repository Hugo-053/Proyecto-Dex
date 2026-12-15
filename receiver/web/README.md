# Receptor web

La implementación real vive en
[`core/system/src/main/assets/receiver.html`](../../core/system/src/main/assets/receiver.html)
y el móvil la sirve en `https://<ip>:8765/`.

- WebCodecs (H.264) sobre WebSocket seguro; no WebRTC por ahora.
- Ratón, rueda, teclado y texto vuelven al móvil como JSON.
- Vista previa con caché del último GOP: al conectar se pinta el estado actual
  aunque la pantalla esté quieta.
- El PIN de sesión viaja en el fragmento de la URL (`#<pin>`) y se guarda en
  `sessionStorage`; el botón **PIN** permite reintroducirlo.

Esta carpeta queda para el futuro receptor nativo o para separar el cliente
web del APK si crece.
