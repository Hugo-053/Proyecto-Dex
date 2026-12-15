# Matriz de compatibilidad

Esta matriz separa lo que está implementado de lo que necesita hardware real.
No se marca como validado un comportamiento que solo se haya compilado.

| Área | API 29 | API 37 / HyperOS 4 | Pixel/AOSP | Samsung/Xiaomi/Oppo | Estado |
| --- | --- | --- | --- | --- | --- |
| UI móvil y permisos | Pendiente | Arranque básico validado en emulador API 37; Poco pendiente | Pendiente | Pendiente | Compilado |
| Shizuku + helper shell | Pendiente | Validado en el spike | Pendiente | Pendiente | Funcional, repetir M1 |
| Display virtual extendido | Pendiente | Validado en Fase 0 | Pendiente | Pendiente | Funcional |
| Escritorio Compose remoto | Pendiente | Pendiente visual | Pendiente | Pendiente | Implementado |
| Apps a pantalla completa | Pendiente | Chrome/Ajustes validados | Pendiente | Pendiente | Parcial |
| Freeform real | Pendiente | Requiere reinicio y prueba | Pendiente | Pendiente | Bloqueado |
| Tareas/cerrar/redimensionar | Pendiente | Pendiente de dispositivo | Pendiente | Pendiente | Implementado con fallback |
| WebSocket + WebCodecs | Pendiente | Validado en sesiones cortas | Pendiente | Pendiente | Funcional |
| Calidad adaptativa/RTT | Pendiente | Pendiente soak | Pendiente | Pendiente | Implementado |
| Emparejamiento (URL, QR, PIN automático) | Pendiente | Compilado; falta probar el QR en pantalla | Pendiente | Pendiente | Implementado |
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
