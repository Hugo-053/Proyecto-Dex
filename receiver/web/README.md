# Receptor web

La implementación real vive en
[`core/system/src/main/assets/receiver.html`](../../core/system/src/main/assets/receiver.html)
y el móvil la sirve en `https://<ip>:8765/`.

- WebCodecs (H.264) sobre WebSocket seguro; no WebRTC por ahora.
- Ratón, rueda, teclado y texto vuelven al móvil como JSON.
- Vista previa con caché del último GOP: al conectar se pinta el estado actual
  aunque la pantalla esté quieta.
- El PIN de sesión viaja en el fragmento de la URL (`#<pin>`) y se guarda en
  `sessionStorage`; si el handshake falla dos veces, la página abre un diálogo
  para introducirlo y el botón **PIN** permite cambiarlo.
- Portapapeles remoto: `Ctrl+C` trae el texto del móvil, `Ctrl+V` lo envía y lo
  pega; los botones de la barra cubren los bloqueos del navegador.
- El HUD muestra resolución, fps, bitrate medido, RTT, uptime y reconexiones.

Esta carpeta queda para el futuro receptor nativo o para separar el cliente
web del APK si crece.
