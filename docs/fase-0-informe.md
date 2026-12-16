# Informe de Fase 0

Resultados del laboratorio en el dispositivo de referencia y en el portátil
receptor. Fecha: 2026-12-11.

## Dispositivo

- Modelo: Poco X8 Pro (`2511FPC34G`, `klee_eea`), 8 GB RAM / 256 GB.
- ROM / HyperOS: `OS4.0.8.0.XPJEUXM`.
- Android / API: 17 / 37 (`arm64-v8a`).
- Root: no.
- Shizuku: 13.6.0, servicio activo como `shell` (uid 2000), permiso concedido.
- Rish: no se usa. Se lanzó un helper propio con `Shizuku.newProcess` +
  `app_process` y se habla con él por stdin/stdout.
- Nota: `Shizuku.UserService` está roto en Android 17
  (RikkaApps/Shizuku#2800); el helper evita ese camino.

## Red

- Router: red doméstica con Wi-Fi 7 / MLO (`DIGIFIBRA-MLO-...`).
- Banda del móvil: Wi-Fi 5/6 GHz (misma subred que el portátil).
- Portátiles por Wi-Fi: 1 (receptor) + el equipo de desarrollo.
- Subred: `192.168.1.0/24`.
- Móvil: `192.168.1.139` (`wlan0`, IP de la sesión de laboratorio; la Wi-Fi
  actual del Poco es `192.168.1.133`); portátil: `192.168.1.135`.
- ICMP al móvil filtrado; TCP al puerto 8765 funciona.

## Display virtual y apps

| Prueba | Resultado | Notas |
| --- | --- | --- |
| Display virtual 1080p | OK | `VirtualDisplay` desde contexto `com.android.shell`, flags de scrcpy; id 10–27 en las pruebas. |
| Captura del display | OK | `ImageReader` RGBA_8888; PNG 1920×1080 de ~80–215 KB. |
| Apps de terceros en el display | OK | Chrome y Ajustes lanzados con `am start --display <id>`. |
| Ratón / teclado | OK | `InputManagerGlobal.injectInputEvent` (MotionEvent/KeyEvent) y `input text` como fallback. |
| Redimensionar display | OK | `VirtualDisplay.resize()` + nueva Surface de `ImageReader`; Ajustes pasa de 1920×1080 a 1280×800 y recompone el layout. |
| 30 min estable | Parcial (~11 min) | ~660 s de vídeo a ~39 fps y ~3,5 Mbps con 0 reconexiones; el helper lanzado por adb murió al perderse la conexión USB/adb. Repetir con servicio en primer plano. |

## Freeform y Shizuku

| Prueba | Resultado | Notas |
| --- | --- | --- |
| `enable_freeform_support` | Configurado | `settings put global enable_freeform_support 1` y `force_resizable_activities 1`. La feature `android.software.freeform_window_management` existe. |
| Lanzar app en display virtual | OK | También con `--windowingMode 5` y `--display <id>`. |
| Freeform real | Pendiente de reinicio | HyperOS ignoró `--windowingMode 5` en caliente; el flag de WMS suele leerse al arrancar. Revalidar tras reiniciar el móvil. |
| Redimensionar / cerrar tarea | Pendiente | `am task resize` requiere que la tarea esté en modo freeform; bloqueado por el punto anterior. |
| App no redimensionable | Pendiente | Probar con una app con `resizeableActivity=false`. |

## Spike propio

| Prueba | Resultado | Notas |
| --- | --- | --- |
| Permiso Shizuku | OK | `API_V23: granted=true`; helper `READY uid=2000 pid=... sdk=37`. |
| Crear display virtual | OK | Desde el helper, con `ShellDisplays` y flags de scrcpy. |
| Encoder H.264 | OK | `MediaCodec` con Surface de entrada; `avc1.64002A` (High 4.2), Annex B → AVCC, `avcC` generado. |
| Servidor del receptor | OK | HTTP+WSS propio en `0.0.0.0:8765`, página `receiver.html` desde assets del APK. |
| TLS local | OK | Certificado X.509 autofirmado efímero generado en el móvil (RSA 2048, SAN con las IPv4 locales). Necesario porque WebCodecs exige contexto seguro. |
| Stream al portátil | OK | Edge/Chrome con WebCodecs; 1920×1080, picos de 54–56 fps y ~6,1 Mbps con vídeo activo. Pantalla estática: 1–8 fps por composición bajo demanda. |
| Caché de GOP | OK | Al conectar se envían config + último keyframe y deltas; el receptor pinta el estado actual aunque el display esté quieto. |
| PIN de sesión | OK | PIN aleatorio de 6 dígitos por sesión; sin PIN o con PIN incorrecto el WebSocket responde 401. Los fallos añaden 400 ms de espera. |
| Inyección de entrada remota | OK | Clic, arrastre, rueda, teclas y texto desde el navegador; Chrome navegó a `example.net` en el display virtual. |
| Latencia de red | ~27–46 ms HTTPS keep-alive; ~53–82 ms ping WS | Medido con el móvil bloqueado/en reposo; empeora por el ahorro de energía Wi-Fi. |
| Latencia extremo a extremo | 91 / 173 / 469 ms (3 clics) | Clic → primer píxel distinto en el canvas, incluye animación del menú de Chrome y GOP. Mediana ~173 ms; el primer clic fue el peor caso. |
| FPS estables | Parcial | ~39 fps y 0 reconexiones durante ~660 s; el intento de 30 min se cortó por pérdida de adb, no por el stream. |

## Matriz de apps

| App | Display virtual | Freeform | Notas |
| --- | --- | --- | --- |
| Chrome | OK | Pendiente reinicio | Renderiza, recibe texto/teclas y navega. |
| Ajustes | OK | Pendiente reinicio | Recompone correctamente al redimensionar el display. |
| YouTube | Pendiente | — | — |
| WhatsApp | Pendiente | — | — |
| Juego | Pendiente | — | — |

## Decisiones de la fase

- El modo extendido es viable en Android 17/HyperOS 4 sin root usando
  Shizuku + helper `app_process`.
- Para el spike se descartó WebRTC: HTTP/WebSocket propio + `MediaCodec` +
  WebCodecs es suficiente, no añade dependencias al helper y permite validar
  latencia y entrada. WebRTC sigue siendo candidato para M3 si hace falta
  control de congestión o audio.
- HTTPS con certificado autofirmado es obligatorio para WebCodecs en LAN; el
  receptor debe aceptar el aviso una vez por sesión.
- El display y el encoder sobreviven a la desconexión del receptor, de modo
  que las apps no pierden estado al reconectar.

## Decisión

- [x] Continuar con modo extendido.
- [ ] Pivotar a modo espejo.
- [ ] Replantear alcance.

Pendiente antes de cerrar la fase: repetir el soak de 30 minutos con el helper
en un servicio en primer plano, freeform tras reinicio, matriz completa de apps
y medición de latencia con el móvil desbloqueado.
