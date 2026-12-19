# Estado y fases de Android-Dex

> **Documento vivo.** Última actualización: **2026-12-19**.
> Base: `a305bdd` (teclado UHID, portapapeles PC→móvil, atajos Ctrl, fix de
> WebSocket y barrido de apps de terceros) y releases `v0.1.0-alpha03`
> (intermedia) y `v0.1.0-alpha04` (recomendada), ambas con APK de depuración;
> `v0.1.0-alpha02` incluía el refresco dinámico de IP (`1953a47`) y
> `v0.1.0-alpha01` quedó como histórica sin el fix de IP.
> Este documento es el punto de entrada para retomar el proyecto: qué está
> hecho, qué falta, qué está bloqueado y cuál es el siguiente paso.
>
> Documentos relacionados:
> [`README.md`](../README.md) (visión, arquitectura y roadmap),
> [`docs/fase-0-informe.md`](fase-0-informe.md) (resultados del laboratorio) y
> [`receiver/web/README.md`](../receiver/web/README.md) (notas del receptor).

---

## Enfoque vigente (2026-12-15)

La prioridad cambia del receptor web a un escritorio Android ejecutado directamente en un display secundario. El prototipo de streaming queda como herramienta de laboratorio, no como interfaz del producto. En el Poco X8 Pro la salida cableada USB-C/HDMI no está disponible; la prueba requiere una pantalla inalámbrica compatible, Shizuku activo y un display secundario que Android exponga a la app. El shell directo está en implementación y aún no se ha validado en un TV.
## 1. Resumen ejecutivo

Android-Dex ya demuestra el circuito técnico completo de la Fase 0: la app
arranca un helper con identidad `shell` mediante Shizuku, crea un display
virtual de 1920×1080, lanza apps de terceros, codifica la pantalla en H.264 y
la sirve por HTTPS/WSS a un navegador, que la decodifica con WebCodecs y
devuelve ratón, rueda, teclado y texto. El PIN de sesión protege el WebSocket y
el display sobrevive a la desconexión del receptor.

M1 está implementado, compila y **se ha validado en el Poco X8 Pro**
(HyperOS 4 / Android 17): servicio en primer plano, singleton, restauración
con el mismo PIN, shell Compose dentro del display virtual (barra, apps
fijadas, cajón con 146 apps y buscador), lanzamiento de Ajustes y Calculadora
en el display virtual, cierre de tareas con la «×», y URL/QR que siguen a la
IP de Wi-Fi tras un cambio DHCP (fix `1953a47`). El 2026-12-19 se añadió el
**teclado virtual UHID** en el helper (Android 15+), se arregló el **pegado
PC→móvil** con `Ctrl+V` físico y se corrigió el bloqueo del slot del receptor
WebSocket; `Ctrl+C`/`Ctrl+V` y el resto de atajos con `Ctrl` se comportan como
se espera. El **soak de 1 hora de M3 sigue pendiente**: el intento del
2026-12-19 se cortó a los ~17 minutos porque HyperOS mató la app y el helper por
presión de memoria (`umms1_normal_mem_pressure`); no fue un fallo del stream.
Se barrió el teclado en 114 apps de terceros (`docs/barrido-apps-terceros.md`).
El soak formal de 30 minutos de la Fase 0 sigue pendiente de repetirse, aunque
el soak de 1 hora de M3 lo cubre si termina completo.

| Pregunta | Respuesta corta |
| --- | --- |
| ¿Funciona sin root? | Sí, con Shizuku/wireless ADB. |
| ¿Funciona sin tocar el móvil una vez arrancado? | Sí en el Poco: la sesión y el escritorio siguen vivos con la app en segundo plano; el helper lo mantiene el servicio en primer plano, aunque HyperOS puede matarlo por memoria en sesiones largas. |
| ¿Hay streaming estable? | Validado en emulador, en sesiones cortas y en ~17 min continuos del soak; el cierre de M3 depende de completar 1 hora. |
| ¿Hay ventanas reales? | Hay controlador y fallback; freeform está pendiente de reinicio y validación. |
| ¿Cuál es el siguiente hito? | Completar el soak de 1 h con el móvil despejado, validar freeform tras reiniciar y revisar el smoke de portapapeles del soak. |
| ¿Qué bloquea ahora? | HyperOS matando la app por memoria en el soak; freeform necesita reinicio. |

---

## 2. Leyenda de estado

| Símbolo | Significado |
| --- | --- |
| ✅ | Hecho y validado en el dispositivo de referencia. |
| 🟡 | Implementado, pero pendiente de validación o de pulir. |
| ⬜ | Pendiente, sin implementar. |
| ⛔ | Bloqueado por el entorno o por una decisión externa. |
| ❌ | Descartado para el alcance actual. |

---

## 3. Estado actual del repositorio

### 3.1 Tabla de estado

| Área | Estado | Notas |
| --- | --- | --- |
| Esqueleto Gradle multi-módulo | ✅ | 8 módulos; AGP 9.5.3, Gradle 9.9.4, JDK 21. |
| Compilación e instalación | ✅ | `:app:assembleDebug` genera el APK; instalado en el Poco. |
| Pantalla de diagnóstico Fase 0 | ✅ | Tabs **Escritorio** y **Ajustes**; estado de Shizuku, displays y apps. |
| Helper con identidad shell | ✅ | `Shizuku.newProcess` + `app_process`, sin `UserService`. |
| Display virtual 1080p | ✅ | Crear, redimensionar, capturar y liberar. |
| Lanzar apps en el display | ✅ | `am start --display <id>` desde el helper. |
| Entrada remota | ✅ | TAP, SWIPE, KEY y TEXT; validado navegando en Chrome. |
| Streaming HTTPS/WSS + WebCodecs | ✅ | H.264, 1080p; en el Poco el soak mide ~83–84 fps y ~1–2 Mbps con una app animada en el display virtual. |
| PIN de sesión | ✅ | 6 dígitos aleatorios; sin PIN o PIN erróneo → 401; persistido entre reinicios. |
| Reconexión con GOP cacheado | ✅ | El display y el encoder siguen vivos; el receptor repinta al conectar. |
| Soak formal de 30 min | 🟡 | Sustituido por el soak de M3 de 60 min con el servicio en primer plano; intento del 2026-12-19 cortado a ~17 min por HyperOS (memoria). |
| Freeform real | ⛔ | Flags escritos, pero requieren reinicio; `am task resize` aún no funciona. |
| Matriz completa de apps | 🟡 | Barrido de teclado en 114 apps de terceros (`docs/barrido-apps-terceros.md`): 8 `ok`, 89 sin campo, 8 fallos, 1 parcial, 8 otra ventana; faltan reintentos con capturas válidas. |
| Servicio de sesión (M1.0) | ✅ | Validado en el Poco: servicio en primer plano, helper `shell`, restauración tras `install -r` con el mismo PIN y display 9, y supervivencia al bloqueo de pantalla. |
| Shell de escritorio (M1.1) | ✅ | Validado en el Poco: shell, 5 fijadas, cajón con 146 apps, búsqueda `calc` → Calculadora, Ajustes, cierre de tarea e **Inicio**. |
| Integración del receptor (M1.2) | 🟡 | Inicio/Apps, atajos Alt+Inicio / Alt+A y chips de tareas validados en Edge headless contra el Poco; pegado `Ctrl+V` corregido con UHID y atajos Ctrl reenviados. |
| Ajustes de resolución y puerto | 🟡 | Presets 1920×1080, 1600×900 y 1280×720 + puerto editable en la pestaña Escritorio. |
| Ventanas (M2) | 🟡 | Controlador shell y fallback implementados; freeform real pendiente de reinicio/ROM. |
| Streaming endurecido (M3) | 🟡 | RTT, estadísticas, bitrate adaptativo, QR, portapapeles con UHID, teclado UHID y script de soak adaptativo; soak de 1 h pendiente (intento de ~17 min cortado por HyperOS). |
| Portapapeles remoto | ✅ | `Ctrl+V` / **Pegar en el móvil** inyecta texto con UHID y **Copiar del móvil** vuelve al PC; verificado en ambos sentidos en el Poco (`clip-03-pegado.png`, `clip-04-copiado.png`). El smoke automático del soak falló en el arranque del 2026-12-19 (`stored=True data=False`); revisar. |
| Teclado UHID | ✅ | Teclado HID virtual en `/dev/uhid` asociado al display en API 35+; `KeyEvent` como respaldo en API < 35. |
| Espejo con MediaProjection (M4) | 🟡 | Servicio FGS y consentimiento nativo implementados; falta validar en dispositivos. |
| Displays físicos (M5) | 🟡 | Detección y lanzamiento en display externo implementados; matriz física pendiente. |
| Release pública (M6) | 🟡 | `v0.1.0-alpha04` publicada (y `v0.1.0-alpha03` intermedia) con APK de depuración; falta marca, firma y F-Droid. |
| Selección de IP de emparejamiento | ✅ | `DexNetwork` prioriza Wi-Fi/Ethernet/USB y deja los datos móviles al final; 5 tests y commit `bcc206b`. |
| Refresco dinámico de IP | ✅ | `DesktopScreen` recarga las IPv4 al actualizar y cada 5 s con la sesión activa; validado con Wi-Fi off/on (`192.168.1.142` → `.133`) y QR decodificado; commit `1953a47`. |

### 3.2 Estado de Git

- Rama: `master`; último commit funcional `a305bdd` (teclado UHID, pegado
  PC→móvil, atajos Ctrl, fix de WebSocket y barrido de apps de terceros),
  subido a `origin` junto con la documentación.
- Base: `c2634ab` (`Creamos la primera version de Android-Dex,`); el historial
  anterior se compactó en ese commit.
- Remoto: `origin` → https://github.com/Hugo-053/Proyecto-Dex.git.
- Tags: `v0.1.0-alpha01` (histórica), `v0.1.0-alpha02` (`85121f8`),
  `v0.1.0-alpha03` (tag `41792bd`, build intermedia sobre `a305bdd` sin el
  relevo de conexiones inactivas ni el soak adaptativo) y `v0.1.0-alpha04`
  (`a305bdd` + documentación, build recomendada).
- `:app:assembleDebug`, `:app:lintDebug` y `test` verificados el 2026-12-19
  (incluye `DexWebServerTest`, `HidKeyMapTest` y `HidKeyboardReportTest`).
- APK de `v0.1.0-alpha04`: `Android-Dex-0.1.0-alpha04-debug.apk`, 37.655.636
  bytes, `versionCode` 4, SHA-256
  `F1426ED8B47E5E590D93A627C91B5150875FA308ED6B100261164F5133E77753`.
  Incluye el relevo de conexiones WebSocket inactivas, el soak adaptativo y la
  corrección de `releaseAllKeys` al copiar del móvil. Instalada en el Poco.
- APK de `v0.1.0-alpha03` (intermedia): `Android-Dex-0.1.0-alpha03-debug.apk`,
  37.645.195 bytes, `versionCode` 3, SHA-256
  `1F4DECD3CFEE694B047D34C791BA5AA648C5492799EF14E6C6D6B68778D15812`.
  Incluye teclado UHID, pegado PC→móvil, atajos Ctrl y barrido de apps; no
  incluye el fix de slot del WebSocket ni el soak adaptativo.
- APK de `v0.1.0-alpha02`: `Android-Dex-0.1.0-alpha02-debug.apk`,
  37.611.843 bytes, `versionCode` 2, SHA-256
  `DDED6FE51AA3D0EDB96D675FBA31D50F9E1AC966066B8D784D831BA3B020A3FE`.
- APK histórica de `v0.1.0-alpha01`: `Android-Dex-0.1.0-alpha01-debug.apk`,
  50.593.415 bytes, SHA-256
  `4F11CE7FF5EC8E6BB7ABA1939D70A4F91BC5062BECF60E7096A2C883931ECCD2`.

### 3.3 Dispositivo y red

| Campo | Valor |
| --- | --- |
| Modelo | Poco X8 Pro (`2511FPC34G`, `klee_eea`), 8/256 GB |
| ROM | HyperOS `OS4.0.8.0.XPJEUXM`, Android 17 / API 37, `arm64-v8a` |
| Root | No |
| Shizuku | 13.6.0, `shizuku_server` activo (PID 30944 en la sesión del 2026-12-19); permiso de Android-Dex concedido con «Permitir siempre». |
| IP del móvil | `192.168.1.133` (`wlan0`, 2,4 GHz, RSSI ~-70 dBm); DHCP cambió antes durante la prueba: `.146` → `.142` → `.133`; la app refresca URL y QR sola. Los datos móviles (`ccmni1`, `10.18.179.135`) se descartan para el emparejamiento. |
| IP del portátil | `192.168.1.135` |
| Red | PC conectado a `DIGIFIBRA-MLO-rAy7` (MLO 2,4 GHz canal 8 + 5 GHz canal 44) tras dejar `TP-Link_Extender` (2,4 GHz; perfil guardado para revertir). Enlace PC↔móvil con jitter (ping medio ~100 ms, picos de 3–10 s); ICMP al móvil filtrado, TCP 8765 OK. |
| adb | ✅ Poco `JZBIHAAQRWMFAMMJ` (`device`) conectado durante la validación. |
| Apps instaladas | Android-Dex `0.1.0-alpha04` (`versionCode` 4) y Shizuku `13.6.0`. |
| Sesión remota | Display virtual (id 5 en la sesión del 2026-12-19, 1920×1080), `DexSessionService` en primer plano; tras `install -r` se restauró sola con el mismo PIN. |

### 3.4 Corrección de la IP de emparejamiento

La app mostraba `10.18.179.135` (`ccmni1`, datos móviles) porque `DexNetwork`
ordenaba las IPv4 por nombre. El 2026-12-16 se cambió la prioridad a
Wi-Fi/Ethernet/USB y se dejaron los datos móviles al final (`bcc206b`), con 5
tests en `:core:system:test`. En el Poco, la tarjeta muestra la IP de Wi-Fi
(`wlan0`), no la de datos móviles.

### 3.5 Corrección de la IP obsoleta tras DHCP

`DesktopScreen` cacheaba `localAddresses` con `remember { ... }`, así que la
URL y el QR quedaban fijados a la IP inicial aunque cambiase por DHCP. En
`1953a47` pasa a estado mutable: se recarga al pulsar **Actualizar** y cada 5 s
mientras hay sesión activa (`ADDRESS_POLL_MS = 5_000L`), sin añadir permisos.
Validado en el Poco apagando y encendiendo Wi-Fi (`192.168.1.142` →
`192.168.1.133`): la URL y el QR se actualizaron solos con la sesión y el PIN
intactos; el QR nuevo se decodificó con jsQR como
`https://192.168.1.133:8765/#…`.

---

## 4. Fases completadas

### 4.1 Fase -1 — Planificación y decisiones

**Estado: ✅ completada.**

- Visión, no objetivos, modos de uso (inalámbrico, cableado, local) y
  arquitectura por módulos en el `README.md`.
- Decisiones de producto: Shizuku, sin root, LAN-only, sin telemetría,
  Apache-2.0, distribución por GitHub Releases + F-Droid.
- Criterios go/no-go de la Fase 0 y roadmap M1–M6.
- Nombre `Android-Dex` solo como identificador interno; la marca pública se
  elegirá antes de publicar.

**Entregables:** `README.md`, esqueleto de módulos y licencia.

### 4.2 Fase 0 — Validación técnica del modo extendido

**Estado: ✅ validada funcionalmente; 🟡 cierre formal pendiente.**

**Objetivo:** demostrar que un móvil sin root puede crear un display virtual,
lanzar apps, capturar la pantalla, codificarla y mostrarla en otro equipo,
devolviendo la entrada del usuario.

**Resultados principales:**

| Prueba | Resultado | Detalle |
| --- | --- | --- |
| Permiso de Shizuku | ✅ | `granted=true`; helper `READY uid=2000 sdk=37`. |
| Helper sin `UserService` | ✅ | Evita el fallo de `LoadedApk.makeApplication` de Shizuku 13.6.0 en Android 17 (RikkaApps/Shizuku#2800). |
| Display virtual | ✅ | `VirtualDisplay` 1920×1080 a 240 dpi; ids 10–29 en las pruebas. |
| Captura | ✅ | `ImageReader` RGBA_8888; PNG de ~80–215 KB. |
| Apps de terceros | ✅ | Chrome y Ajustes lanzados con `am start --display`. |
| Entrada | ✅ | `InputManagerGlobal.injectInputEvent`; texto con `KeyCharacterMap` y fallback `input -d`. |
| Redimensionar display | ✅ | `VirtualDisplay.resize()` + nueva Surface; Ajustes recomponen a 1280×800. |
| Encoder H.264 | ✅ | `MediaCodec` con Surface; `avc1.64002A`, Annex B → AVCC, `avcC` propio. |
| Servidor | ✅ | HTTP/HTTPS + WebSocket en `0.0.0.0:8765`; página desde assets del APK. |
| TLS local | ✅ | X.509 autofirmado efímero (RSA 2048, SAN con IPv4 locales); WebCodecs exige contexto seguro. |
| WebCodecs | ✅ | Edge/Chrome; 1920×1080, picos de 54–56 fps y ~6,1 Mbps con vídeo activo. |
| PIN | ✅ | PIN aleatorio de 6 dígitos por sesión; el fragmento `#pin` no se envía en la petición HTTP. |
| Anti-fuerza bruta | ✅ | PIN ausente/incorrecto → 401 tras 400 ms de espera. |
| GOP cache | ✅ | Al conectar se envían config + último keyframe + deltas; funciona con pantalla estática. |
| Latencia | 🟡 | HTTPS keep-alive ~27–46 ms; WS ~53–82 ms; extremo a extremo 91/173/469 ms (mediana ~173 ms) en pruebas cortas. |

**Pipeline validado:**

```text
App en display virtual
        ↓
VirtualDisplay + ImageReader (Surface)
        ↓
MediaCodec H.264 (Surface de entrada, salida AVCC)
        ↓
DexStreamServer (HTTPS + WSS, PIN, GOP cache)
        ↓
Navegador: WebCodecs + canvas
        ↓
JSON de entrada → DexInputInjector → InputManagerGlobal
```

**Lo que quedó pendiente al cerrar la fase:**

1. **Soak formal de 30 minutos.** El intento actual no vale: el helper lanzado
   por adb murió al perderse la conexión USB/adb. Los frames se congelaron a
   los ~660 s, aunque el cliente siguió 30 min y acumuló 178 reconexiones
   fallidas. Mientras hubo vídeo: ~39 fps, ~3,5 Mbps, 0 reconexiones y RTT
   normalmente 4–34 ms (picos aislados de 349–1076 ms). **Conclusión: no fue un
   fallo del stream, sino de la dependencia de adb; hay que repetirlo con el
   helper dentro de un servicio en primer plano (M1.0).**
2. **Freeform real.** Los flags `enable_freeform_support` y
   `force_resizable_activities` están escritos, pero HyperOS los lee al
   arrancar. Hace falta reiniciar el móvil y repetir la prueba.
3. **Matriz completa de apps.** Solo Chrome y Ajustes están validados.
4. **Latencia con el móvil desbloqueado**, para separar el ahorro de energía
   Wi-Fi del rendimiento real.
5. Actualizar el informe de Fase 0 con los resultados definitivos.

**Entregables:** APK de debug, `docs/fase-0-informe.md`, receptor web,
helper y scripts de prueba.

### 4.3 M1 — Shell de escritorio (validado en emulador y Poco)

**Estado: ✅ M1.0–M1.2 implementados y validados en emulador API 37 y en el
Poco X8 Pro (HyperOS 4).** Quedan pendientes el pegado `Ctrl+V` del
portapapeles (M3) y el cierre del soak de 1 h.

**Objetivo de usuario:** abrir la URL en el PC y ver un escritorio con fondo,
barra de tareas, botón Inicio y todas las apps instaladas; lanzarlas desde ahí
sin tocar el móvil.

**Implementado:**

- **M1.0 — sesión persistente.**
  - `DexSessionManager`: singleton de proceso con `StateFlow` de sesión, error
    y estado del helper; arranque/parada y watchdog de reconexión cada 5 s.
  - `DexSessionService`: servicio en primer plano con notificación, acción
    **Detener**, canal propio y tipo `specialUse`.
  - `DesktopScreen` ya no para el helper en `onDispose`; solo inicia o detiene
    la sesión mediante el gestor y el servicio.
- **M1.1 — shell dentro del display virtual.**
  - `DesktopShellActivity` Compose, sin launcher propio, lanzada por el helper
    con `am start --display <id>`.
  - Fondo con degradados, reloj/fecha, barra de tareas, apps fijadas, cajón con
    buscador y cuadrícula de todas las apps.
  - Iconos rasterizados a 96×96 en `InstalledAppsRepository`; fijadas
    persistidas con DataStore (`PinnedAppsStore`).
  - Lanzamiento de apps con `STREAM_LAUNCH` desde el shell; `SERVE` lanza el
    shell automáticamente y `STREAM_HOME` / `STREAM_APPS` lo traen al frente.
- **M1.2 — integración y ajustes.**
  - Botones **Inicio** y **Apps** en el receptor y atajos `Alt+Inicio` / `Alt+A`.
  - Presets de resolución (1920×1080, 1600×900, 1280×720) y puerto editable en
    la app; se guardan con `DexSettings`.
  - `SERVE` usa argumentos con nombre (`port`, `width`, `height`, `dpi`,
    `shell_pkg`, `shell_cls`) para no confundir el PIN opcional con el shell.

**Decisión que se desvía del plan original:** `DesktopShellActivity` es
`exported="true"`. El helper corre con uid `shell` y necesita poder arrancar la
Activity con `am start`; una Activity no exportada no se puede lanzar desde
adb/shell. No tiene intent-filter de launcher, así que no aparece en el cajón
de apps del sistema.

**Validado en emulador API 37 (2026-12-16):**

- Shell Compose visible en un display virtual nuevo (id 57 en la última
  sesión): fondo, reloj, cinco apps fijadas y barra de tareas.
- **Settings** abierto desde el escritorio y mostrado en el display virtual,
  no en el móvil; **Calendar** abierto desde la barra de tareas; el cajón
  lista 22 apps y **Inicio**/**Apps** responden.
- El PIN persistido se conserva al reiniciar app y helper; el receptor
  reconecta solo tras 8 s de caída, sin volver a pedir credenciales.
- La barra de tareas etiqueta las tareas por paquete; ya no muestra el uid
  (`10236`) de la afinidad. El chip devuelve a la tarea y la «×» la cierra.

**Correcciones de esta sesión de validación:**

- `TaskDumpParser` escapaba mal el `}` final ante ICU: en Android lanzaba
  `PatternSyntaxException` y el shell moría a los 0,7 s. Los tests JVM no lo
  detectaban porque OpenJDK tolera el patrón.
- El watchdog usaba `Process.isAlive`, que a través de Binder devolvía `false`
  con el helper vivo y lo relanzaba cada 5 s. Ahora usa
  `IRemoteProcess.alive()`.
- `DesktopShellActivity` resolvía el display en `onCreate` con
  `Activity.display`, todavía nulo; caía en el display 0 y las apps se abrían
  en el móvil. `WindowManager.defaultDisplay` tampoco es fiable en un proceso
  con actividad en display secundario: puede devolver 0. El helper pasa ahora
  el id como extra (`am start --ei`) y la Activity lo prefiere; el resto es
  solo fallback.
- La restauración no persistía el PIN nuevo ni se lo pasaba al helper. Ahora
  lo conserva entre reinicios y actualiza las prefs con la sesión real.
- El parser de tareas interpretaba `A=10236:pkg` como paquete `10236`. Ahora
  prioriza `realActivity`/`mActivityComponent` y elimina el uid de la afinidad.
- El mismo `Task` aparece varias veces en `dumpsys activity` (resumen y lista
  Z-order) y las copias no repiten `displayId`; la segunda heredaba el
  `mDisplayId=0` de la sección siguiente y colaba el shell como tarea del
  móvil. El parser acota cada bloque con la cabecera `Display #N` y la usa
  como fuente del display.
- `TASK_CLOSE` ejecutaba `am task remove`, que no existe en API 29–37. Ahora
  usa `am stack remove <id>`; verificado cerrando la tarea de Settings con la
  «×» del chip.
- El receptor contaba como fallos de PIN los cortes de red mientras el helper
  se reiniciaba: a los dos intentos pedía el PIN aunque la sesión siguiera
  siendo válida. Ahora consulta `GET /health` antes de culpar al PIN y
  reintenta con backoff mientras el servidor no está. Verificado con 8 s de
  caída y reinicio completo de app y helper: reconectó solo al display 57 sin
  volver a pedir credenciales. Un PIN realmente incorrecto sigue mostrando el
  diálogo tras dos intentos.

**Limitación conocida del emulador:** tras un arranque en frío, el flujo de
vídeo puede quedarse en el GOP anterior a que el shell cargue las apps. El
contenido está en el display (aparece al abrir una app o el cajón), pero no se
emite un frame nuevo hasta que cambia la UI. Pendiente de forzar un refresco al
conectar; no bloquea el uso.

**Validado en el Poco X8 Pro (HyperOS 4, 2026-12-16):**

- APK de depuración instalada; permiso de Shizuku concedido con «Permitir
  siempre»; helper con uid shell; `DexSessionService` en primer plano.
- Sesión remota en display 9 (1920×1080), `/health` 200 en
  `https://192.168.1.133:8765/health`; URL y QR coinciden y el QR se decodificó
  con jsQR.
- Shell Compose con fondo, reloj, 5 fijadas y barra de tareas; cajón con 146
  apps; búsqueda con teclado remoto (`calc` → Calculadora) y **Ajustes** abierto
  en el display virtual (no en el móvil).
- Chip de tarea: Calculadora abierta en el display virtual y cerrada con la
  «×» (desaparece de `dumpsys`); **Inicio** devuelve el shell al frente.
- Al apagar y encender Wi-Fi la IP DHCP pasó de `.142` a `.133`: la URL y el QR
  se refrescaron solos sin reiniciar la sesión; QR nuevo decodificado.
- Restauración: tras `adb install -r` de la build con el fix de IP el proceso
  se reinició y la sesión se restauró sola con el mismo PIN en display 9;
  `/health` 200. La sesión sobrevivió al bloqueo de pantalla (keyguard) con los
  procesos vivos y el servidor respondiendo.
- Portapapeles: `set` + `get` por WebSocket OK (smoke del soak, ida y vuelta de
  29 caracteres). El pegado con `paste=true` desde Edge no insertó el texto en
  el buscador y `get` respondió vacío ~2 s después; corregido el 2026-12-19
  (ver §4.5).

**Pendiente en dispositivo físico (M1.3):**

- Probar el comportamiento tras matar el helper (watchdog de 5 s) y recrear la
  Activity; el reinicio por `install -r` ya restauró la sesión.
- Medir consumo de batería y comportamiento prolongado con la pantalla apagada.

### 4.5 Validación del 2026-12-19 (Poco X8 Pro, `0.1.0-alpha04`)

- **Teclado UHID:** el helper crea un teclado HID virtual en `/dev/uhid` y lo
  asocia al display virtual con `InputManager.addUniqueIdAssociationByPort`
  (API 35+). Verificado escribiendo en WhatsApp, Ajustes, Calculadora, el
  buscador del shell y Telegram; el barrido automático de 114 apps de terceros
  está en [`barrido-apps-terceros.md`](barrido-apps-terceros.md) (8 `ok`,
  89 `sin-campo`, 8 `fallo`, 1 `parcial`, 8 `otra-ventana`). En API < 35 se
  mantiene la inyección `KeyEvent` como respaldo, sin probar en dispositivo.
- **Portapapeles PC→móvil:** resuelto. `Ctrl+V` / **Pegar en el móvil** inyecta
  `KEYCODE_PASTE` con el teclado UHID y el texto entra en el campo activo;
  **Copiar del móvil** devuelve el texto al portapapeles del PC. Validado en
  ambos sentidos (`verify-ctrl-clip.mjs`, capturas `clip-03-pegado.png` y
  `clip-04-copiado.png`). `Ctrl+C`/`Ctrl+V` siguen siendo del puente; el resto
  de combinaciones con `Ctrl` se reenvían como teclas físicas. Al perder el
  foco, ocultar la pestaña o cerrar el WebSocket se sueltan todas las teclas.
- **WebSocket sin zombies:** una conexión muerta podía dejar el slot del receptor
  ocupado para siempre y devolver 409 «Ya hay un receptor conectado» (causa
  observada: TCP obsoleto desde la IP anterior `.142`). El heartbeat libera
  ahora siempre el slot y una conexión autenticada nueva releva a otra inactiva
  ≥ `clientReadTimeoutMs`; `stop()` fuerza el cierre. 3 tests en
  `DexWebServerTest`, en verde.
- **Red y soak:** PC movido a `DIGIFIBRA-MLO-rAy7`; el enlace tiene jitter
  (RTT mediana ~0,8 s, picos de hasta 10 s). El script de soak envía `quality`
  adaptativo (16/8/0 según RTT) y espera hasta 12 s por tick.
- **Intento de soak de 1 h:** iniciado a las 21:10 con
  `tools/soak-stream.ps1 -Url "https://192.168.1.133:8765/#314803" -Minutes 60
  -Serial JZBIHAAQRWMFAMMJ -ClipboardSmoke` y animación a 60 fps en el display
  virtual. Resultado de los ~17 min continuos (196 ticks): fps 0–81 (media
  55,2), bitrate 0,1–11,4 Mbps (media 4,8), RTT mín. 16 ms / mediana 782 ms /
  máx. 10.029 ms, 57.636 frames y ~646 MB enviados, 29 desconexiones por
  timeouts/picos de RTT. El smoke de portapapeles del arranque falló
  (`stored=True data=False coincide=False`). **El soak no es válido como prueba
  de 1 hora:** a las 21:27:44 HyperOS mató el proceso `dev.androiddex.app` y el
  helper por presión de memoria (`umms1_normal_mem_pressure`, sin crash ni ANR);
  el resto de la ejecución quedó en bucles de reconexión y se detuvo. Queda
  pendiente repetir el soak de 1 h con el móvil despejado.

### 4.4 Commits y trabajo local

| Commit | Contenido |
| --- | --- |
| `edbf919` | Esqueleto inicial de Android-Dex. |
| `117d401` | Herramientas y compilación de Fase 0 verificadas. |
| `95ec97d` | Fase 0: escritorio remoto por WSS con WebCodecs y PIN. |
| `668a370` | Fase 0: cierre de concurrencia (`sendLock`, snapshot del GOP) y documentación. |
| `f51b278` | M1: sesión persistente y shell de escritorio. |
| `bcc206b` | Elegir la IP de Wi-Fi al emparejar (`DexNetwork`, 5 tests). |
| `1953a47` | Refrescar la IP/QR cada 5 s con la sesión activa y corregir el `VoidTaskResult` de `tools/soak-stream.ps1`. |
| `85121f8` | Publicar la alpha 02 con la validación física y el fix de IP. |
| `a305bdd` | Teclado UHID, pegado PC→móvil con Ctrl+V, atajos Ctrl, liberación de teclas, fix del slot WebSocket, soak adaptativo y barrido de apps de terceros. |
| `41792bd` | Tag `v0.1.0-alpha03`: build intermedia (sin relevo de conexiones inactivas ni soak adaptativo). |

**Cambios principales de M1:**

- `sendLock` serializa config, replay del GOP y frames en vivo; antes podían
  entrelazarse y romper el decoder al reconectar.
- `sendSnapshotTo()` y `cachedConfig` `@Volatile` para reenviar el estado
  actual a un cliente nuevo sin carreras.
- El receptor pide `{"type":"keyframe"}` si `decoder.decodeQueueSize > 12`.
- El helper acepta `SERVE` con argumentos con nombre, `STREAM_HOME`,
  `STREAM_APPS` y `STREAM_LAUNCH_COMPONENT`.
- El shell Compose, los iconos y las fijadas viven en `feature:desktop`; el
  servicio y el gestor, en `:app` y `:core:system` respectivamente.

---

## 5. Fases pendientes

### 5.1 M1 — Shell de escritorio (validado en emulador y Poco)

**Estado: ✅ M1.0–M1.2 implementados y validados en emulador API 37 y en el
Poco X8 Pro (HyperOS 4). M1.3: validación física completada; el soak de 1 h de
M3 sigue pendiente y el pegado del portapapeles quedó corregido con UHID.**

**Objetivo de usuario:** abrir la URL en el PC y ver un escritorio con fondo,
barra de tareas, botón Inicio y todas las apps instaladas; lanzarlas desde ahí
sin tocar el móvil.

**Lo que verá el usuario al terminar M1:**

- Escritorio 1920×1080 con fondo, reloj y fecha.
- Barra de tareas inferior con **Inicio** y apps fijadas.
- Menú de inicio con buscador y cajón con todas las apps instaladas.
- Clic en una app → se abre en el display virtual a pantalla completa.
- Botón **Inicio** en el receptor y atajo de teclado para volver al escritorio.
- El móvil solo se usa para arrancar la sesión.
- La sesión sobrevive a cambiar de pestaña o poner la app en segundo plano.

**Subfases y tareas:**

#### M1.0 — Servicio de sesión y singleton

- [x] Crear un `ForegroundService` (`DexSessionService`) con notificación
      persistente y acción **Detener**.
- [x] Mover `ShizukuHelperClient` a un singleton de proceso
      (`DexSessionManager`) que sobreviva a la recreación de la Activity.
- [x] Quitar `dexClient.stop()` del `DisposableEffect` de `DesktopScreen`.
- [x] Arrancar el helper al conceder permiso y reconectar si el proceso muere.
- [x] Evitar que la app mate el helper al cambiar de pestaña o al recrearse.
- [x] Declarar el tipo de servicio y los permisos de Android 14+.
- [x] Persistir y restaurar la sesión activa tras matar el proceso: se guardan
      PIN, esquema, shell y ajustes; `DexSessionService` reconstruye el helper
      y el display cuando Android recrea el servicio.

**Criterio de salida:** cambiar de pestaña, bloquear/desbloquear la app o
recrear la Activity no detiene el display ni el stream. **Implementado y
validado en el Poco:** la sesión sobrevivió al bloqueo de pantalla y se
restauró sola tras `install -r` con el mismo PIN; el watchdog tras matar el
helper se probará al cerrar el soak.

#### M1.1 — UI del escritorio dentro del display virtual

- [x] Crear `DesktopShellActivity` en `feature:desktop`. **Nota:** exportada,
      porque el helper la lanza con `am start` desde uid `shell`; no tiene
      launcher propio.
- [x] Fondo (degradado), reloj/fecha y barra de tareas Compose.
- [x] Botón **Inicio**, menú con buscador y cuadrícula de todas las apps.
- [x] Iconos de apps: `AppInfo` incluye un bitmap de 96×96 cargado en segundo
      plano y cacheado en memoria.
- [x] Apps fijadas en el escritorio y en la barra de tareas (DataStore).
- [x] Lanzar apps desde el shell con el helper (`STREAM_LAUNCH`).
- [x] Comandos `STREAM_HOME`/`STREAM_APPS` en el helper para volver al shell.
- [x] Al conectar el receptor, `SERVE` lanza el shell automáticamente.
- [x] Manejo de errores visible (app no instalada, display no disponible).

**Criterio de salida:** desde el navegador se puede abrir una app y volver al
escritorio sin tocar el móvil. **Implementado; validado en emulador API 37 y
en el Poco.**

#### M1.2 — Integración con el receptor

- [x] Botones **Inicio** y **Apps** en el receptor.
- [x] Atajos `Alt+Inicio` (escritorio) y `Alt+A` (cajón de apps).
- [x] Ajustes de resolución y puerto en la app; apps fijadas con pulsación
      larga en el cajón del shell.
- [ ] Indicador de sesión y PIN en el receptor (hoy el PIN se introduce a mano
      y no hay panel de estado de sesión).
- [x] Reconexión sin perder el escritorio (GOP cache + servidor persistente).

#### M1.3 — Validación y soak

- [x] Instalar el APK y validar el shell, los iconos, el cajón y las fijadas en
      emulador API 37.
- [x] Verificar que **Inicio** devuelve el shell al frente y que **Apps** abre
      el cajón en emulador.
- [x] Verificar que una app lanzada desde el escritorio aparece en el display
      virtual y no en el móvil.
- [x] Reiniciar app y helper y comprobar que el PIN persistido se conserva.
- [x] Repetir M1 de punta a punta en el Poco X8 Pro con HyperOS 4: shell,
      cajón con 146 apps, Ajustes, Calculadora, búsqueda remota, cierre con
      «×», **Inicio**, URL/QR y refresco tras cambio DHCP.
- [ ] Repetir el soak de 30 min con el servicio en primer plano y sin adb
      (lo cubre el soak de M3 de 60 min, pendiente de completar).
- [ ] Medir fps, bitrate, RTT, reconexiones y consumo (métricas de red en el
      log del soak; consumo de batería pendiente).
- [x] Probar con el móvil bloqueado y con la app en segundo plano: la sesión
      siguió viva (`/health` 200 y procesos activos); falta medir consumo
      prolongado con la pantalla apagada.

**Riesgos de M1:**

- El shell es una Activity más; HyperOS puede matarla si la app entra en
  segundo plano sin servicio. Mitigación: M1.0.
- `DesktopShellActivity` debe ser exportada para que el helper la arranque con
  `am start`; el riesgo se acepta porque no expone datos y no tiene launcher.
- Los iconos de apps pueden aumentar el consumo de memoria y el tiempo de
  carga. Mitigación: rasterizar a 96×96 y cargar en segundo plano.
- La restauración tras process death está implementada, pero falta verificar
  `START_STICKY`, límites de batería y reconstrucción del display en HyperOS.

### 5.2 M2 — Ventanas reales

**Estado: 🟡 controlador y fallback implementados; freeform real bloqueado hasta reinicio y validación en ROM.**

- [ ] Reiniciar el móvil con los flags ya escritos.
- [ ] Verificar `dumpsys` con `mode=freeform` y `am task resize`.
- [x] Implementar `TaskController` real en `:core:system` (listar, lanzar,
      cerrar y redimensionar tareas).
- [x] Taskbar con tareas abiertas y cierre; el foco usa relanzamiento por paquete.
- [ ] Tamaños por app y restauración de ventanas.
- [x] Fallback si HyperOS capa freeform: una app a pantalla completa +
      selector de tareas.

**Criterio de salida:** varias apps abiertas, movibles y redimensionables sin
reiniciar la sesión.

### 5.3 M3 — Streaming endurecido

**Estado: 🟡 métricas, RTT, reconexión, bitrate adaptativo, emparejamiento,
portapapeles con UHID y teclado UHID implementados; el pegado PC→móvil está
validado en el Poco y el soak de 1 h sigue pendiente (el intento del
2026-12-19 se cortó a los ~17 min por presión de memoria de HyperOS; ver
§4.5).**

- [x] Decidir WebRTC: se mantiene WebSocket/WebCodecs en M3. No hay datos de
      congestión, NAT ni requisito de audio que justifiquen la reescritura.
- [x] Bitrate adaptativo y control de calidad según la cola de WebCodecs.
- [ ] Audio: fuera del alcance de M3; se reevalúa cuando el vídeo esté validado
      en el Poco.
- [x] Emparejamiento cómodo: URL con `#pin`, botón **Copiar URL**, QR generado
      en el móvil (ZXing) y diálogo de PIN automático al fallar el handshake.
- [x] Reconexión robusta y recuperación tras dormir el móvil en el receptor.
- [x] Estadísticas de sesión, fps, bitrate medido, RTT, uptime y reconexiones en
      el receptor y en la tarjeta de la app (comando `STREAM_STATS`).
- [x] Teclado virtual UHID en el helper (`/dev/uhid`) asociado al display virtual
      en API 35+; `KeyEvent` como respaldo en API < 35 (sin probar).
- [x] Portapapeles remoto: `Ctrl+C` trae el texto del móvil, `Ctrl+V` lo envía y
      lo pega con `KEYCODE_PASTE` por UHID; botones explícitos como alternativas.
      Verificado en ambos sentidos en el Poco; el resto de combinaciones con
      `Ctrl` se reenvían como teclas físicas.
- [x] Liberar teclas pulsadas al perder el foco, ocultar la pestaña, abrir un
      diálogo o cerrar el WebSocket.
- [x] Corregir el slot del receptor WebSocket (heartbeat, relevo de conexiones
      inactivas, `stop()` con cierre forzado) con tests.
- [ ] Sesión de 1 hora estable en LAN con `tools/soak-stream.ps1`; intento del
      2026-12-19 cortado a ~17 min por HyperOS (memoria), sin completar.
- [ ] Revisar el fallo del smoke de portapapeles del arranque del soak
      (`stored=True data=False`), aunque la verificación manual PC→móvil pasó.

**Criterio de salida:** sesión de 1 hora estable, con reconexión y calidad
adaptativa.

### 5.4 M4 — Espejo universal con MediaProjection

**Estado: 🟡 servicio MediaProjection y fallback visual implementados; validación física pendiente.**

- [x] Captura con `MediaProjection` como fallback cuando no hay Shizuku o el
      display virtual no es viable.
- [x] Entrada remota reutilizando la misma capa; sin Shizuku queda limitada por Android.
- [x] Indicador claro de modo espejo vs. extendido.
- [ ] Probar en un móvil sin Shizuku (solo visualización si no hay entrada).

**Criterio de salida:** un móvil sin Shizuku puede mostrar su pantalla en el
navegador; con Shizuku, además se controla.

### 5.5 M5 — Displays físicos y cableado

**Estado: 🟡 detección y lanzamiento implementados; el Poco X8 Pro no tiene salida DisplayPort (USB 2.0).**

- [x] Detección de displays físicos.
- [x] Lanzar el shell en el display externo.
- [ ] Taskbar en overlay si la ROM lo permite.
- [ ] Probar con emulador y con testers de la comunidad.
- [ ] Documentar la matriz de dispositivos compatibles.

**Criterio de salida:** un dispositivo externo validado por la comunidad.

### 5.6 M6 — Release pública

**Estado: 🟡 `v0.1.0-alpha04` publicada (y `v0.1.0-alpha03` intermedia) con APK de depuración; firma de producción, marca y F-Droid pendientes.**

- [ ] Elegir marca pública (evitar “Android” y “DeX”).
- [x] CI: build, lint, tests y artefactos.
- [x] Primera release en GitHub: `v0.1.0-alpha01` con
      `Android-Dex-0.1.0-alpha01-debug.apk` (SHA-256
      `4F11CE7FF5EC8E6BB7ABA1939D70A4F91BC5062BECF60E7096A2C883931ECCD2`).
- [x] Segunda release en GitHub: `v0.1.0-alpha02` con
      `Android-Dex-0.1.0-alpha02-debug.apk` (`versionCode` 2, fix de IP
      dinámica `1953a47`; SHA-256
      `DDED6FE51AA3D0EDB96D675FBA31D50F9E1AC966066B8D784D831BA3B020A3FE`).
- [x] Tercera release en GitHub: `v0.1.0-alpha03` intermedia con
      `Android-Dex-0.1.0-alpha03-debug.apk` (`versionCode` 3, teclado UHID,
      pegado PC→móvil y barrido de apps; SHA-256
      `1F4DECD3CFEE694B047D34C791BA5AA648C5492799EF14E6C6D6B68778D15812`).
- [x] Cuarta release en GitHub: `v0.1.0-alpha04` con
      `Android-Dex-0.1.0-alpha04-debug.apk` (`versionCode` 4, relevo de
      conexiones inactivas, soak adaptativo; SHA-256
      `F1426ED8B47E5E590D93A627C91B5150875FA308ED6B100261164F5133E77753`).
- [ ] Firma de releases y publicación en F-Droid.
- [x] Documentación de onboarding de Shizuku y solución de problemas.
- [x] Matriz de dispositivos y apps.
- [x] Plantillas de issues/PR y guía de contribución.
- [ ] Revisión de licencias de terceros (scrcpy/Shizuku) y aviso de atribución.

**Criterio de salida:** primera versión pública instalable y documentada.

---

## 6. Deuda técnica y problemas conocidos

| # | Problema | Impacto | Plan |
| --- | --- | --- | --- |
| 1 | Restauración tras `install -r` validada en el Poco; falta process death bajo presión de HyperOS | El servicio reconstruyó la sesión con el mismo PIN (display 9), pero HyperOS puede limitar reinicios en segundo plano | Validar `START_STICKY`, matar proceso y límites de batería; medir consumo |
| 2 | El helper lanzado por adb muere al perderse adb | Soak inválido y sesión frágil en desarrollo | Usar siempre la app o un servicio en primer plano |
| 3 | `SettingsScreen` es informativa y aún no está integrada en la navegación principal | Resolución/puerto están en la pantalla Escritorio; las fijadas se gestionan en el shell | Integrar navegación de ajustes cuando haya preferencias adicionales |
| 4 | Iconos rasterizados a 96×96 en memoria | ~36 KB por app; con muchas apps puede crecer | Aceptable; valorar caché en disco o carga perezosa |
| 5 | Un solo receptor a la vez | No hay multitarea real entre PCs | M3 |
| 6 | Sin audio | El escritorio es visual | M3, si entra en alcance |
| 7 | Pantalla estática a 1–8 fps | El encoder compone bajo demanda | GOP cache + keyframe request; valorar `KEY_REPEAT_PREVIOUS_FRAME_AFTER` |
| 8 | `screencap -d <id>` no funciona en el display virtual | No se puede capturar con la herramienta estándar | Usar `CAPTURE` del helper o el receptor |
| 9 | Certificado autofirmado nuevo en cada arranque | Aviso del navegador cada sesión | Valorar certificado persistente + huella |
| 10 | Sin onboarding de Shizuku | El usuario debe saber arrancarlo y conceder permiso | docs/onboarding-shizuku.md añadido; validar texto por OEM |
| 11 | Shizuku se cae tras reiniciar o por ahorro de energía | La app no puede crear displays | Servicio, whitelisting y guía |
| 12 | Cobertura aún pequeña | Riesgo de regresiones | CI y parser unitario añadidos; ampliar UI/instrumentados |
| 13 | Freeform sin validar | M2 no puede empezar | Reinicio + prueba |
| 14 | `StreamController` sigue siendo un contrato de WebRTC futuro | No se necesita WebRTC para el transporte LAN actual | Mantener WebSocket hasta que las métricas justifiquen migrar |
| 15 | Portapapeles remoto: el smoke automático del soak falló en el arranque del 2026-12-19 (`stored=True data=False`) | La verificación manual PC→móvil y móvil→PC con UHID sí pasó; el smoke del script parece ejecutarse antes de que el campo tenga foco | Revisar el orden del smoke en `tools/soak-stream.ps1` y repetir con el campo enfocado |
| 16 | Sin control de apagado/suspensión del display | La pantalla puede quedarse apagada | Backlog |
| 17 | Sesión viva con la app en segundo plano y pantalla bloqueada, sin consumo medido | Riesgo de batería/temperatura en sesiones largas | Medir consumo y temperatura en el soak y con pantalla apagada |
| 18 | HyperOS mata la app y el helper por presión de memoria (`umms1_normal_mem_pressure`) en sesiones largas | El intento de soak de 1 h del 2026-12-19 murió a los ~17 min sin crash ni ANR | Reintentar con el móvil despejado y permisos de batería/autostart; valorar reducir memoria (PSS llegó a ~212 MB) y evitar apps pesadas en el display |
| 19 | Apps de terceros con `fallo`/`parcial`/`otra-ventana` no verificables por `uiautomator` | 17 de 114 apps quedaron sin confirmación automática (vistas Compose/Flutter/WebView, permisos o tareas encima) | Repetir reintento con capturas válidas o `dumpsys accessibility`; WhatsApp, Ajustes, Telegram y shell sí se validaron a mano |
| 20 | Enlace PC↔móvil con jitter (RTT mediana ~0,8 s, picos de 10 s) en `DIGIFIBRA-MLO-rAy7` | Reconexiones por timeout en el soak aunque el stream se recupera | Mantener bitrate adaptativo; repetir soak con el móvil más cerca del AP o por 5 GHz si mejora el RSSI |

---

## 7. Decisiones técnicas registradas

1. **Shizuku sin `UserService`.** En Android 17, Shizuku 13.6.0 falla en
   `LoadedApk.makeApplicationInner` (issue #2800). Se lanza `DexHelperMain` con
   `Shizuku.newProcess` + `app_process` y se habla por stdin/stdout, al estilo
   de scrcpy. Es el camino validado.
2. **Lanzar apps con `am start --display`.** `Context.startActivity` desde el
   helper falla con `SecurityException: package=android does not belong to
   uid=2000`. La identidad shell sí puede usar `am`.
3. **Entrada por binder directo.** `InputManagerGlobal.injectInputEvent`
   funciona con MotionEvent/KeyEvent; el texto usa `KeyCharacterMap` y
   `input -d` como fallback.
4. **Transporte propio antes que WebRTC.** HTTP/HTTPS + WebSocket +
   `MediaCodec` + WebCodecs es suficiente para validar latencia y entrada, no
   añade dependencias al helper y es más fácil de depurar. WebRTC queda para
   M3 si los datos lo justifican.
5. **HTTPS obligatorio.** WebCodecs exige contexto seguro; en LAN no hay
   certificado de confianza, así que se genera un X.509 autofirmado efímero en
   el móvil. El usuario acepta el aviso una vez por sesión.
6. **PIN en el fragmento.** El PIN viaja en `#pin`, no se envía en la petición
   HTTP; el receptor lo guarda en `sessionStorage` y lo usa como query param
   del WebSocket. Sin PIN o con PIN erróneo: 401 con 400 ms de espera.
7. **El display y el encoder sobreviven al receptor.** Al desconectar no se
   destruye nada; al reconectar se reenvía config + último GOP + deltas.
8. **Freeform se difiere.** Los flags se escriben, pero HyperOS los lee al
   arrancar. M1 usará apps a pantalla completa; M2 validará ventanas.
9. **Build moderno.** AGP 9.5.3, Gradle 9.9.4, JDK 21, compileSdk 37.1,
   targetSdk 37, minSdk 29, Compose BOM 2026.12.00.
10. **Servicio `specialUse`.** `DexSessionService` usa
    `FOREGROUND_SERVICE_TYPE_SPECIAL_USE` con subtipo declarado; mantiene vivo
    el proceso que aloja el helper y el servidor de streaming. La notificación
    ofrece **Detener**.
11. **Shell exportado.** `DesktopShellActivity` es `exported` porque el helper
    corre como `shell` y la arranca con `am start --display`; no tiene
    intent-filter de launcher ni expone datos.
12. **`SERVE` con argumentos con nombre.** `port`, `width`, `height`, `dpi`,
    `shell_pkg` y `shell_cls`; el PIN opcional ya no se confunde con el paquete
    del shell. Se mantiene compatibilidad con la forma posicional antigua.
13. **Resolución y puerto por sesión.** `DexSettings` guarda los presets de
    resolución y el puerto en SharedPreferences local; `DexSessionManager` los
    pasa al helper al crear el display y los reutiliza el watchdog.
14. **Portapapeles con identidad shell.** `Context.getSystemService` devuelve un
    `ClipboardManager` atribuido al paquete `android`, y AppOps rechaza la
    escritura con uid 2000 (`Package android does not belong to 2000`). El
    helper lo construye con reflexión sobre un `ContextWrapper` que declara
    `com.android.shell`; ese paquete tiene `READ_CLIPBOARD_IN_BACKGROUND`.
    Verificado en emulador API 37: lectura y escritura funcionan. Los mensajes
    `clipboard` solo se aceptan del receptor autenticado por PIN y el texto no
    se escribe en el log.
15. **QR local con ZXing.** `com.google.zxing:core` 3.5.4 (Apache-2.0) genera el
    QR en el móvil; ni la URL ni el PIN salen de la LAN.
16. **WebRTC y audio fuera de M3.** Se mantiene WebSocket/WebCodecs: no hay
    métricas que justifiquen el cambio y el audio no está en el alcance. La
    decisión se revisa cuando exista la sesión de 1 h validada en el Poco.
17. **Refresco de IP sin permisos nuevos.** `DesktopScreen` recarga las IPv4
    locales al actualizar y cada 5 s mientras hay sesión activa, en lugar de
    registrar un `NetworkCallback` que exigiría `ACCESS_NETWORK_STATE`. El
    coste es mínimo (lectura de interfaces) y la app ya sondea el estado cada
    2 s; validado con un cambio DHCP real en el Poco (`1953a47`).
18. **Teclado HID virtual con UHID (API 35+).** El helper abre `/dev/uhid` con
    identidad shell, registra un teclado HID con descriptor derivado de scrcpy
    (Apache-2.0) y lo asocia al display virtual con
    `InputManager.addUniqueIdAssociationByPort` usando el puerto
    `androiddex:<pid>` como `phys`. Es la única vía fiable para `KEYCODE_PASTE`
    y teclas en apps que ignoran `KeyEvent` inyectados; en API < 35 se mantiene
    la inyección `KeyEvent` como respaldo.
19. **Slot del receptores WebSocket con relevo.** El heartbeat notifica siempre
    el cierre (`notifyClosed`, idempotente) para que una lectura bloqueada tras
    `abort()` no retenga el slot; una conexión autenticada nueva releva a otra
    inactiva ≥ `clientReadTimeoutMs` y, si está viva, responde 409. Evita el
    «Ya hay un receptor conectado» permanente por un TCP obsoleto.
20. **Soak adaptativo.** `tools/soak-stream.ps1` envía `quality` según el RTT
    (cola 16 si > 1200 ms, 8 si > 500 ms, 0 si no), igual que el receptor web,
    y espera hasta 12 s la respuesta de estadísticas por tick.

---

## 8. Entorno de desarrollo y comandos

### 8.1 Build e instalación

```powershell
# El JBR de Android Studio de este equipo trae JDK 25; Gradle exige 17+.
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:assembleDebug
```

APK resultante:

```text
app\build\outputs\apk\debug\app-debug.apk
```

Instalación (cuando adb vuelva a detectar el móvil):

```powershell
$adb="$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb install -r app\build\outputs\apk\debug\app-debug.apk
```

### 8.2 Flujo normal desde la app

1. Desbloquear el Poco y abrir **Android-Dex**.
2. Confirmar que Shizuku está activo y con permiso.
3. Pestaña **Escritorio** → elegir resolución y puerto → **Iniciar escritorio
   remoto**.
4. Copiar la URL `https://192.168.1.133:<puerto>/#<pin>` (la app elige la IP
   de Wi-Fi; no uses la de datos móviles).
5. Abrirla en Chrome/Edge del PC y aceptar el certificado.
6. Usar el escritorio: **Inicio**, **Apps**, apps fijadas o el buscador. Los
   atajos del receptor son `Alt+Inicio` y `Alt+A`.
7. Para parar: **Detener** en la app o en la notificación; cerrar el navegador
   solo desconecta al receptor.

### 8.3 Helper de desarrollo por adb

Útil para probar sin desbloquear la interfaz, pero **no sirve para soak**:
el proceso muere cuando se pierde la conexión adb.

```powershell
$adb="$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$apk=(& $adb shell pm path dev.androiddex.app | Select-Object -First 1) -replace 'package:',''
& $adb shell "CLASSPATH='$apk' app_process /system/bin --nice-name=androiddex-helper dev.androiddex.core.system.DexHelperMain --app='dev.androiddex.app'"
```

Comandos del helper (`DexHelperMain`):

| Comando | Uso |
| --- | --- |
| `CREATE <w> <h> <dpi>` | Crea el display virtual y devuelve su id. |
| `RESIZE <w> <h> <dpi>` | Redimensiona el display. |
| `RELEASE` | Libera el display. |
| `LAUNCH <displayId> <paquete>` | Lanza una app en el display. |
| `LAUNCH_COMPONENT <displayId> <paquete> <clase> [clave=valor]` | Lanza un componente concreto; admite extras booleanos. |
| `CAPTURE` | Devuelve un PNG en base64. |
| `TAP <displayId> <x> <y>` | Inyecta un toque. |
| `SWIPE <displayId> <x1> <y1> <x2> <y2> [ms]` | Inyecta un deslizamiento. |
| `KEY <displayId> <keycode>` | Inyecta una tecla. |
| `TEXT <displayId> <texto>` | Inyecta texto. |
| `SET_GLOBAL` / `GET_GLOBAL` / `GET_PROP` | Ajustes y propiedades del sistema. |
| `SERVE [port=..] [width=..] [height=..] [dpi=..] [pin=..] [shell_pkg=..] [shell_cls=..]` | Arranca HTTPS/WSS, crea el display y lanza el shell; también acepta la forma posicional antigua (`SERVE <puerto> [pin] [pkg] [clase]`). |
| `STREAM_INFO` | `display`, `port`, `scheme` y `pin`. |
| `STREAM_STATS` | `connected`, `uptime`, `connections`, `frames`, `bytes`, `fps`, `bitrate` y `measured`; lo usa el sondeo de la app. |
| `STREAM_LAUNCH <paquete>` | Lanza una app en el display del stream y pide keyframe. |
| `STREAM_LAUNCH_COMPONENT <paquete> <clase> [clave=valor]` | Lanza un componente en el display del stream. |
| `STREAM_HOME` | Trae el shell de escritorio al frente. |
| `STREAM_APPS` | Trae el shell y abre el cajón de apps. |
| `TASKS` | Devuelve el volcado de tareas para listar ventanas por display. |
| `TASK_CLOSE <taskId>` | Cierra una tarea abierta. |
| `TASK_RESIZE <taskId> <left>,<top>,<right>,<bottom>` | Intenta redimensionar una tarea freeform. |
| `SERVE_STOP` | Para el servidor. |
| `INFO` | UID, PID, display, tamaño y disponibilidad de entrada. |
| `QUIT` | Cierra el helper. |

### 8.4 Receptor y pruebas

- Página del receptor: `core/system/src/main/assets/receiver.html`.
- El servidor la sirve en `https://<ip>:<puerto>/`.
- La app muestra la URL, permite **Copiar URL** y generar un QR. El receptor
  guarda el PIN del fragmento en `sessionStorage` y solo lo pide si el handshake
  falla dos veces (PIN antiguo, sesión reiniciada u otro receptor conectado).
- Botones **Inicio** y **Apps** en la barra; atajos `Alt+Inicio` y `Alt+A`.
- Portapapeles: `Ctrl+C` sobre el vídeo pide el portapapeles del móvil; `Ctrl+V`
  lee el del PC, lo escribe en Android e inyecta el pegado. Los botones
  **Copiar del móvil** y **Pegar en el móvil** cubren los bloqueos del navegador.
- Soak de 1 hora (un solo receptor; cierra la pestaña del navegador antes):

  ```powershell
  pwsh -File tools/soak-stream.ps1 `
    -Url "https://192.168.1.133:8765/#123456" `
    -Minutes 60 -Serial <serial-adb> -ClipboardSmoke
  ```

  El script mide RTT, fps, bitrate, reconexiones y la memoria de la app/helper
  con `adb` cada minuto. Sin `-Serial` omite las comprobaciones de proceso.
  Envía `quality` adaptativo según el RTT (cola 16 si >1200 ms, 8 si >500 ms,
  0 si no) y espera hasta 12 s por tick; el log incluye `q=<nivel>`. El smoke
  de portapapeles (`-ClipboardSmoke`) falló al arrancar el 2026-12-19 aunque el
  pegado manual PC→móvil funcionó; revisar orden/foco al repetir.
- Teclado: el helper crea un teclado HID virtual (UHID, `/dev/uhid`) asociado al
  display virtual en Android 15+; el receptor envía `keydown`/`keyup` físicos
  (`event.code`) y en Android 10–14 el helper recurre a `KeyEvent`. Al perder
  el foco o cerrar el WebSocket se sueltan las teclas pulsadas.
- WebCodecs solo en Chrome/Edge actuales; Firefox y Safari no decodifican H.264
  por WebCodecs.
- Para pruebas WSS directas: `wss://<ip>:<puerto>/ws?pin=<pin>` con
  `rejectUnauthorized: false`.
- Scripts de laboratorio en `%TEMP%` (se pueden perder; mover a `tools/` en
  M1 si se quieren conservar):
  - `dex-serve-pin.ps1`: helper + `SERVE 8767 123456`.
  - `soak.js`: cliente de soak con STATS/FINAL y reconexiones.
  - `dex-soak-swipes.ps1`: swipes continuos con `input -d`.
  - `dex-app-matrix.ps1`: captura headless de apps en el display.
  - `reconnect-test.js`: prueba de reconexión con Puppeteer.
  - `dex-browser-test/`: pruebas de canvas y WebCodecs.

### 8.5 Shizuku

- Shizuku 13.6.0; el servicio debe estar activo como `shell`.
- Tras reiniciar el móvil hay que volver a arrancarlo (depuración inalámbrica o
  USB) y conceder permiso a Android-Dex.
- No reintentar `Shizuku.UserService` en Android 17: está roto.

---

## 9. Bloqueos y decisiones que necesitan al usuario

| Bloqueo | Qué se necesita | Para qué |
| --- | --- | --- |
| Soak de 1 h | Móvil despejado, permisos de batería/autostart y repetir `tools/soak-stream.ps1 -ClipboardSmoke` | Cerrar M3 (el 2026-12-19 HyperOS mató la app por memoria a los ~17 min) |
| Freeform | Reiniciar el Poco (los flags se leen al arrancar) y volver a arrancar Shizuku | M2 y validación de ventanas |
| Smoke de portapapeles del soak | Revisar orden/foco del smoke en el script | Alinear la prueba automática con la validación manual (ya validada con UHID) |
| Matriz de apps | Reintentos con capturas válidas de las 17 apps pendientes del barrido | Completar el barrido de terceros |
| Consumo y temperatura | Medición prolongada con pantalla apagada | Cerrar M1.3 y planificar sesiones largas |
| Marca pública | Decisión de nombre | Publicar en F-Droid/Play |
| Firma de producción | Clave y política de firma | Salir del APK de depuración |
| Estética | Windows vs. DeX | Pulir el shell |
| Displays físicos (M5) | Hardware con DisplayPort o testers | Validar pantalla externa cableada |

---

## 10. Próxima sesión: plan concreto

### Hecho el 2026-12-19

1. Corrección del slot WebSocket (heartbeat + relevo de conexiones inactivas)
   con 3 tests en `DexWebServerTest`; build `0.1.0-alpha04` (y `alpha03`
   intermedia) publicadas con APK de depuración.
2. Teclado UHID validado en dispositivo y pegado PC→móvil/móvil→PC verificado
   en ambos sentidos; atajos con `Ctrl` reenviados; teclas liberadas al perder
   el foco.
3. Barrido de teclado en 114 apps de terceros documentado en
   `docs/barrido-apps-terceros.md`.
4. Soak de 1 h intentado con `tools/soak-stream.ps1 -ClipboardSmoke`: ~17 min
   continuos y luego HyperOS mató la app por memoria; no válido como 1 hora.

### Siguiente sesión

1. Repetir el soak de 1 h con el móvil despejado (cerrar apps pesadas, conceder
   autostart y batería sin restricciones, móvil cerca del AP), idealmente con
   el RSSI mejor que -70 dBm; revisar fps, bitrate, RTT, memoria y si HyperOS
   vuelve a matar el proceso (`am_kill`/`umms1_normal_mem_pressure`).
2. Revisar por qué el smoke de portapapeles del soak falló al arrancar aunque
   la verificación manual PC→móvil pasó; ajustar el script si es orden/foco.
3. Matar el helper con la sesión activa y verificar que el watchdog lo relanza
   en ~5 s con el mismo PIN/display y que el receptor reconecta sin pedir PIN.
4. Reiniciar el Poco con los flags de freeform ya escritos, volver a arrancar
   Shizuku y validar M2 (ventanas, mover, redimensionar, cerrar).
5. Completar la matriz de apps con reintentos y capturas válidas para las 17
   apps pendientes; probar Chrome y Edge manualmente y medir consumo con la
   pantalla apagada.
6. Evaluar M4 (MediaProjection sin Shizuku) y M5 (display físico) en hardware
   real y actualizar la matriz de compatibilidad.
7. Antes de publicar la siguiente alpha: revisar licencias de terceros y
   preparar firma de producción.

---

## 11. Criterios de cierre por fase

| Fase | Criterio de salida | Estado |
| --- | --- | --- |
| Fase 0 | Display virtual + apps + stream + entrada validados; soak 30 min; freeform y matriz documentados | 🟡 Funcional; soak de 1 h de M3 pendiente; freeform pendiente |
| M1 | Escritorio usable desde el navegador; apps lanzables sin tocar el móvil; sesión persistente | ✅ Validado en Poco X8 Pro y emulador API 37 |
| M2 | Multiventana estable con mover/redimensionar/cerrar, o fallback documentado | 🟡 Código y fallback; freeform pendiente de reinicio |
| M3 | Sesión de 1 hora estable en LAN con reconexión y calidad adaptativa | 🟡 Portapapeles y teclado UHID validados; soak de 1 h pendiente (intento de ~17 min cortado por HyperOS) |
| M4 | Espejo universal en un móvil sin Shizuku | 🟡 Código; validación pendiente |
| M5 | Display físico validado por la comunidad | 🟡 Código; hardware pendiente |
| M6 | Primera release pública instalable | 🟡 `v0.1.0-alpha04` publicada (y `alpha03` intermedia); marca, firma y F-Droid pendientes |

---

## 12. Historial de este documento

| Fecha | Cambio |
| --- | --- |
| 2026-12-11 | Creación. Se registra el estado tras la Fase 0, el soak invalidado por pérdida de adb, los cambios locales de stream y el plan de M1. |
| 2026-12-13 | Cierre de Fase 0 (`668a370`) y M1 implementado (`f51b278`): servicio en primer plano, singleton, shell Compose, iconos, fijadas, resolución/puerto y receptor con Inicio/Apps. Validación en dispositivo pendiente. |
| 2026-12-15 | Continuación autónoma: restauración tras process death, controlador de tareas con fallback, métricas/RTT/bitrate adaptativo, MediaProjection, onboarding, matriz y CI ampliada. Compilación Kotlin y tests locales verificados; APK instalado y arrancado en emulador API 37 sin crash; validación HyperOS pendiente. |
| 2026-12-15 | Cierre de código de M3: emparejamiento con QR/copiar URL/PIN automático, portapapeles remoto (uid shell verificado en emulador API 37), `STREAM_STATS` con uptime/bitrate medido/reconexiones, estadísticas del receptor y `tools/soak-stream.ps1`. `:app:assembleDebug` y `test` en verde; soak de 1 h pendiente del Poco. |
| 2026-12-16 | Validación física en Poco X8 Pro (HyperOS 4): instalación, permiso Shizuku, display 9, shell, cajón (146 apps), Ajustes, Calculadora, búsqueda, cierre de tarea, Inicio, restauración con el mismo PIN tras `install -r` y supervivencia al bloqueo. Fix de IP obsoleta (`1953a47`) validado con Wi-Fi off/on (`.142` → `.133`) y QR decodificado. Soak de 1 h de M3 en curso; smoke de portapapeles `set`/`get` OK; pegado `paste=true` falla en HyperOS y queda en diagnóstico. |
| 2026-12-16 | Publicada `v0.1.0-alpha02` (APK de depuración, `versionCode` 2) con `1953a47`, fix del soak y documentación de la validación física; README actualizado. |
| 2026-12-19 | Teclado UHID, pegado PC→móvil con `Ctrl+V` físico, atajos Ctrl, liberación de teclas, fix del slot WebSocket (heartbeat + relevo de inactivos) y soak adaptativo (`a305bdd`). Barrido de teclado en 114 apps de terceros (`docs/barrido-apps-terceros.md`). Publicadas `v0.1.0-alpha03` (intermedia) y `v0.1.0-alpha04` (APK de depuración). Intento de soak de 1 h cortado a ~17 min por presión de memoria de HyperOS; M3 sigue pendiente del soak. |

> **Cómo mantenerlo:** al terminar cada subfase, mover las casillas
> correspondientes, anotar el commit y actualizar la tabla de estado y el
> historial. Si una decisión cambia, añadirla a la sección 7 en lugar de
> borrar la anterior.
