# Matriz de compatibilidad

Esta matriz separa lo que está implementado de lo que necesita hardware real.
No se marca como validado un comportamiento que solo se haya compilado.

| Área | API 29 | API 37 / HyperOS 4 | Pixel/AOSP | Samsung/Xiaomi/Oppo | Estado |
| --- | --- | --- | --- | --- | --- |
| UI móvil y permisos | Pendiente | Validado en Poco X8 Pro (HyperOS 4): instalación, permiso Shizuku «Permitir siempre» y sesión remota | Pendiente | Pendiente | Validado en Poco (API 37) |
| Shizuku + helper shell | Pendiente | Validado en Poco con `DexSessionService` en primer plano; helper estable | Pendiente | Pendiente | Validado en Poco (API 37) |
| Display virtual extendido | Pendiente | Validado en Poco (display 8 y 9, 1920×1080, 240 dpi) | Pendiente | Pendiente | Validado en Poco y emulador |
| Escritorio Compose remoto | Pendiente | Validado en Poco: shell, 5 fijadas, cajón con 146 apps, búsqueda y tareas | Pendiente | Pendiente | Validado en Poco y emulador |
| Apps a pantalla completa | Pendiente | Chrome, Ajustes y Calculadora validados en el display virtual del Poco; resto pendiente | Pendiente | Pendiente | Parcial |
| Freeform real | Pendiente | Requiere reinicio y prueba | Pendiente | Pendiente | Bloqueado |
| Tareas/cerrar/redimensionar | Pendiente | Listado, etiquetas y cierre con «×» validados en Poco; redimensionar pendiente | Pendiente | Pendiente | Parcial |
| WebSocket + WebCodecs | Pendiente | Validado en Poco con Edge headless (vídeo H.264); intento de soak de 1 h cortado a ~17 min por HyperOS (memoria) | Pendiente | Pendiente | Funcional |
| Calidad adaptativa/RTT | Pendiente | Medida en el soak: RTT mediana ~0,8 s, picos de 10 s; bitrate adaptativo 0,1–11,4 Mbps | Pendiente | Pendiente | Implementado y medido |
| Emparejamiento (URL, QR, PIN automático) | Pendiente | URL/PIN y QR decodificado con jsQR validados en Poco; restauración con el mismo PIN tras `install -r` | Pendiente | Pendiente | Validado en Poco |
| Selección de IP de Wi-Fi | Pendiente | Validado en Poco: muestra `wlan0` y descarta datos móviles | Pendiente | Pendiente | Validado en Poco |
| Refresco de IP tras DHCP | Pendiente | Validado en Poco: Wi-Fi off/on `.142` → `.133`; URL y QR se actualizan cada 5 s | Pendiente | Pendiente | Validado en Poco (`1953a47`) |
| Portapapeles remoto (uid shell) | Pendiente | `Ctrl+V` / Pegar en el móvil y Copiar del móvil verificados en ambos sentidos con UHID; smoke automático del soak falló al arrancar (`stored=True data=False`) | Pendiente | Pendiente | Validado en Poco, revisar smoke |
| Teclado UHID en apps de terceros | Pendiente (usa `KeyEvent` de respaldo) | Barrido de 114 apps: 8 `ok`, 89 sin campo, 8 fallos, 1 parcial, 8 otra ventana; escritura manual OK en WhatsApp, Ajustes, Calculadora, shell y Telegram | Pendiente | Pendiente | Validado parcialmente en API 37 |
| Soak de 1 hora | Pendiente | Intento del 2026-12-19: 196 ticks (~17 min), 0–81 fps, RTT mediana 782 ms; HyperOS mató la app por memoria (`umms1_normal_mem_pressure`); no completado | Pendiente | Pendiente | Pendiente |
| MediaProjection sin Shizuku | Pendiente | Pendiente | Pendiente | Pendiente | Implementado, validar |
| Display físico/cableado | Pendiente | El Poco no tiene DP Alt Mode | Pendiente | Pendiente | UI implementada |

## Casos obligatorios antes de una release

- Pixel de referencia y Poco X8 Pro: pantalla bloqueada/desbloqueada, app en
  segundo plano, cambio de configuración y proceso terminado.
- Samsung y Xiaomi: batería sin restricciones, autostart, notificaciones y
  reconexión después de dormir la pantalla.
- Android 10 (API 29) y Android 17 (API 37): permisos, WebSocket, MediaProjection
  y navegación atrás.
- Light/dark, RTL, fuente al 200 %, TalkBack, multi-window y red lenta.
- Sesión remota de 30 minutos para Fase 0 y de 60 minutos para M3, registrando
  fps, bitrate, RTT, reconexiones, temperatura y consumo.

## Reinstalación limpia en el Poco (2026-12-16)

- **Estado:** Android-Dex build local de `1953a47` (alpha02 publicada pendiente
  de instalar al terminar el soak) y Shizuku `13.6.0` instalados de cero a la
  01:30 (`firstInstallTime` de ambos paquetes); `shizuku_server` activo y
  permiso de Android-Dex concedido con «Permitir siempre».
- **Sesión:** display virtual 9 (1920×1080), `DexSessionService` en primer
  plano y `/health` 200 en `https://192.168.1.133:8765/health`.
- **Red:** DHCP cambió durante la prueba (`192.168.1.146` → `.142` → `.133`);
  los datos móviles (`10.18.179.135`, `ccmni1`) se descartan. Tras apagar y
  encender Wi-Fi, la URL y el QR se actualizaron solos y el QR decodificó como
  `https://192.168.1.133:8765/#…`.

## Validación física en el Poco (2026-12-16)

- **Probado con Edge headless vía CDP contra la sesión real:** vídeo WebCodecs
  renderizando, cajón con 146 apps, Ajustes abierto en el display virtual,
  búsqueda remota (`calc` → Calculadora), Calculadora abierta en el display
  virtual (display 8) y cerrada con la «×» del chip (desaparece de `dumpsys`),
  botón **Inicio** y shell al frente.
- **M1:** shell Compose, cinco apps fijadas, barra de tareas, cajón y buscador
  en el Poco; restauración de la sesión con el mismo PIN en display 9 tras
  `adb install -r` de la build `1953a47`; la sesión sobrevivió al bloqueo de
  pantalla con procesos y `/health` vivos.
- **IP dinámica:** fix `1953a47`; validado con Wi-Fi off/on y QR decodificado
  con jsQR.
- **Portapapeles:** el smoke del soak (`set` + `get`, 29 caracteres) pasó. El
  pegado con `paste=true` desde Edge mostró «Pegado en el móvil» pero no insertó
  el texto en el buscador, y «Copiar del móvil» devolvió vacío ~2 s después;
  corregido el 2026-12-19 con teclado UHID (ver abajo).
- **Soak de 1 hora (2026-12-16):** no llegó a completarse; se retomó el
  2026-12-19.
- **Evidencia:** capturas en
  `C:\Users\hugog\AppData\Local\Temp\opencode\androiddex-demo\`
  (`109-poco-main-nueva.png`, `110-poco-ip-refrescada.png`,
  `111-poco-qr-133.png`) y logs en
  `C:\Users\hugog\AppData\Local\Temp\opencode\androiddex-soak\`.

## Validación física en el Poco (2026-12-19, `0.1.0-alpha04`)

- **Estado:** Android-Dex `0.1.0-alpha04` (`versionCode` 4) instalado; sesión
  restaurada con el mismo PIN, display virtual 5, `/health` 200.
- **Teclado UHID:** teclado HID virtual en `/dev/uhid` asociado al display en
  API 35+; escritura verificada en WhatsApp, Ajustes, Calculadora, buscador del
  shell y Telegram. Barrido de 114 apps de terceros en
  [`barrido-apps-terceros.md`](barrido-apps-terceros.md): 8 `ok`, 89
  `sin-campo`, 8 `fallo`, 1 `parcial`, 8 `otra-ventana`.
- **Portapapeles:** `Ctrl+V` / **Pegar en el móvil** y **Copiar del móvil**
  validados en ambos sentidos con UHID (`clip-03-pegado.png`,
  `clip-04-copiado.png`); `Ctrl+C`/`Ctrl+V` y el resto de atajos con `Ctrl` se
  comportan como se espera.
- **WebSocket:** slot del receptor liberado por heartbeat y relevo de conexiones
  inactivas; 3 tests en `DexWebServerTest` (409 con cliente vivo, liberación de
  zombie, relevo por inactividad).
- **Soak de 1 hora:** intento del 2026-12-19 con `tools/soak-stream.ps1
  -ClipboardSmoke -Serial JZBIHAAQRWMFAMMJ`; ~17 min continuos (196 ticks,
  fps 0–81 media 55,2, bitrate 0,1–11,4 Mbps, RTT mediana 782 ms máx. 10 s,
  57.636 frames). A las 21:27:44 HyperOS mató app y helper por presión de
  memoria (`umms1_normal_mem_pressure`); el smoke de portapapeles del arranque
  falló (`stored=True data=False`). **Soak no válido como 1 hora, pendiente de
  repetir.**
- **Red:** PC en `DIGIFIBRA-MLO-rAy7` (MLO 2,4 GHz + 5 GHz); móvil en la misma
  SSID a 2,4 GHz (RSSI ~-70 dBm); enlace con jitter y picos de RTT de 3–10 s.
- **Evidencia:** barrido y capturas en
  `C:\Users\hugog\AppData\Local\Temp\opencode\androiddex-demo\sweep\`; log del
  soak en `C:\Users\hugog\AppData\Local\Temp\opencode\androiddex-soak\soak-20261219-211019.log`.

## Última validación en emulador

- **Fecha:** 2026-12-16.
- **Entorno:** emulador `emulator-5554`, API 37 x86_64, Shizuku 13.6.0 como
  `shell`, APK debug.
- **Probado:** displays virtuales 1920×1080 (54 y 57 en dos tandas), shell
  Compose con cinco apps fijadas, cajón con 22 apps, búsqueda «set», Settings
  abierto desde las fijadas en el 54 y Calendar desde la barra de tareas en el
  57, botones **Inicio**/**Apps**,
  chip de tarea que devuelve a Settings, cierre con la «×» (tarea eliminada),
  portapapeles remoto en ambos sentidos, PIN incorrecto (diálogo tras dos
  intentos) y PIN correcto, y reconexión automática tras 8 s con app y helper
  caídos, sin volver a pedir el PIN.
- **Evidencia:** capturas en
  `C:\Users\hugog\AppData\Local\Temp\opencode\androiddex-demo\`
  (`61-cajon-alt-a.png`, `63-settings-desde-busqueda.png`,
  `67-portapapeles-pegado.png`, `74-reconectado-54.png`,
  `75-settings-en-54.png`, `77-tarea-cerrada-54.png`,
  `79-servidor-caido.png`, `80-reconectado-solo-56.png` con display 57,
  `82-cajon-57.png`).
- **Limitación del emulador:** el códec software `c2.android.avc.encoder`
  compone bajo demanda; sin interacción el HUD puede marcar 0 fps aunque el
  display siga vivo. Tras un arranque en frío, el primer GOP puede ser anterior
  a que el shell termine de cargar las apps: los iconos existen y aparecen al
  primer cambio real de UI (abrir una app o el cajón), pero el stream no emite
  ese frame hasta entonces. Está pendiente forzar un refresco al conectar; no
  bloquea el uso. Con entrada, el stream sube a 16–27 fps. Repetir la medición
  con el códec hardware del Poco.
