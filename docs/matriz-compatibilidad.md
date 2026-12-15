# Matriz de compatibilidad

Esta matriz separa lo que está implementado de lo que necesita hardware real.
No se marca como validado un comportamiento que solo se haya compilado.

| Área | API 29 | API 37 / HyperOS 4 | Pixel/AOSP | Samsung/Xiaomi/Oppo | Estado |
| --- | --- | --- | --- | --- | --- |
| UI móvil y permisos | Pendiente | Arranque básico validado en emulador API 37; Poco pendiente | Pendiente | Pendiente | Compilado |
| Shizuku + helper shell | Pendiente | Validado en el spike y en M1 (helper estable, sin relanzamientos) | Pendiente | Pendiente | Funcional, repetir en Poco |
| Display virtual extendido | Pendiente | Validado en Fase 0 y M1 (display 53, 1920×1080) | Pendiente | Pendiente | Funcional |
| Escritorio Compose remoto | Pendiente | Validado en emulador API 37 (shell, cinco fijadas, cajón y tareas); Poco pendiente | Pendiente | Pendiente | Funcional en emulador |
| Apps a pantalla completa | Pendiente | Chrome/Ajustes validados; Settings abierto en el display 53 desde el escritorio | Pendiente | Pendiente | Parcial |
| Freeform real | Pendiente | Requiere reinicio y prueba | Pendiente | Pendiente | Bloqueado |
| Tareas/cerrar/redimensionar | Pendiente | Listado y etiquetas validados en emulador; cerrar/redimensionar pendiente | Pendiente | Pendiente | Implementado con fallback |
| WebSocket + WebCodecs | Pendiente | Validado en sesiones cortas | Pendiente | Pendiente | Funcional |
| Calidad adaptativa/RTT | Pendiente | Pendiente soak | Pendiente | Pendiente | Implementado |
| Emparejamiento (URL, QR, PIN automático) | Pendiente | URL/PIN y restauración del PIN validadas en emulador; QR pendiente en pantalla | Pendiente | Pendiente | Implementado |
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

## Última validación en emulador

- **Fecha:** 2026-12-16.
- **Entorno:** emulador `emulator-5554`, API 37 x86_64, Shizuku 13.6.0 como
  `shell`, APK debug.
- **Probado:** display virtual 1920×1080, shell Compose con cinco apps
  fijadas, apertura del cajón con 22 apps, Settings lanzado en el display
  virtual desde el escritorio, botones **Inicio**/**Apps**, tareas etiquetadas
  por paquete (sin el chip fantasma del shell) y reconexión tras reiniciar app
  y helper conservando el PIN.
- **Evidencia:** capturas en
  `C:\Users\hugog\AppData\Local\Temp\opencode\androiddex-demo\`
  (`51-escritorio-display-53.png`, `52-settings-display-53.png`,
  `54-escritorio-fresco.png`).
- **Limitación del emulador:** el códec software `c2.android.avc.encoder`
  compone bajo demanda; sin interacción el HUD puede marcar 0 fps aunque el
  display siga vivo y el primer frame tras conectar puede ser anterior a que
  terminen de cargar los iconos. Con entrada, el stream sube a 16–27 fps y se
  refresca. Repetir la medición con el códec hardware del Poco.
