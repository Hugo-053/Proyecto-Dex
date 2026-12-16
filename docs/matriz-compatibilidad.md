# Matriz de compatibilidad

Esta matriz separa lo que está implementado de lo que necesita hardware real.
No se marca como validado un comportamiento que solo se haya compilado.

| Área | API 29 | API 37 / HyperOS 4 | Pixel/AOSP | Samsung/Xiaomi/Oppo | Estado |
| --- | --- | --- | --- | --- | --- |
| UI móvil y permisos | Pendiente | Arranque básico validado en emulador API 37; Poco pendiente | Pendiente | Pendiente | Compilado |
| Shizuku + helper shell | Pendiente | Validado en el spike y en M1 (helper estable, sin relanzamientos) | Pendiente | Pendiente | Funcional, repetir en Poco |
| Display virtual extendido | Pendiente | Validado en Fase 0 y M1 (display 57, 1920×1080) | Pendiente | Pendiente | Funcional |
| Escritorio Compose remoto | Pendiente | Validado en emulador API 37 (shell, cinco fijadas, cajón y tareas); Poco pendiente | Pendiente | Pendiente | Funcional en emulador |
| Apps a pantalla completa | Pendiente | Chrome, Ajustes y Calendar validados en displays virtuales (54/57) | Pendiente | Pendiente | Parcial |
| Freeform real | Pendiente | Requiere reinicio y prueba | Pendiente | Pendiente | Bloqueado |
| Tareas/cerrar/redimensionar | Pendiente | Listado, etiquetas y cierre con «×» validados; redimensionar pendiente | Pendiente | Pendiente | Funcional en emulador |
| WebSocket + WebCodecs | Pendiente | Validado en sesiones cortas | Pendiente | Pendiente | Funcional |
| Calidad adaptativa/RTT | Pendiente | Pendiente soak | Pendiente | Pendiente | Implementado |
| Emparejamiento (URL, QR, PIN automático) | Pendiente | URL/PIN, reconexión automática y restauración del PIN validadas en emulador; QR pendiente en pantalla | Pendiente | Pendiente | Implementado |
| Selección de IP de Wi-Fi | Pendiente | Fix `bcc206b` con 5 tests; URL/QR pendientes de confirmar en pantalla | Pendiente | Pendiente | Implementado |
| Portapapeles remoto (uid shell) | Pendiente | Mecanismo set/get verificado en emulador API 37 | Pendiente | Pendiente | Implementado, validar en HyperOS |
| Soak de 1 hora | Pendiente | Script `tools/soak-stream.ps1` listo | Pendiente | Pendiente | Pendiente de dispositivo |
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

- **Estado:** Android-Dex `0.1.0-alpha01` y Shizuku `13.6.0` instalados de cero
  a las 01:30 (`firstInstallTime` de ambos paquetes); `shizuku_server` activo.
- **APK:** `Android-Dex-0.1.0-alpha01-debug.apk`, SHA-256
  `4F11CE7FF5EC8E6BB7ABA1939D70A4F91BC5062BECF60E7096A2C883931ECCD2`.
- **Red:** Wi-Fi del Poco `192.168.1.133` (`wlan0`); datos móviles
  `10.18.179.135` (`ccmni1`) descartados por el fix de `DexNetwork`.
- **Pendiente:** conceder el permiso de Shizuku, iniciar el escritorio y
  confirmar la URL/QR y la conexión desde el PC. Evidencia:
  `87-poco-reinstalado.png`.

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
