# Android-Dex

**Modo escritorio universal para Android — README del proyecto**

| Campo | Valor |
| --- | --- |
| Estado | **0.1.0-alpha04** (APK de depuración); teclado UHID y portapapeles PC→móvil validados en el Poco; barrido de 114 apps de terceros; soak de 1 h pendiente (intento de ~17 min cortado por HyperOS) |
| Release | [GitHub Releases · v0.1.0-alpha04](https://github.com/Hugo-053/Proyecto-Dex/releases/tag/v0.1.0-alpha04) (intermedia: [v0.1.0-alpha03](https://github.com/Hugo-053/Proyecto-Dex/releases/tag/v0.1.0-alpha03)) |
| Dispositivo de referencia | Poco X8 Pro (8/256), HyperOS 4 / Android 17 (API 37) |
| Equipo de desarrollo | 2 portátiles (desarrollo + receptor), red 5 GHz / Ethernet |
| Licencia | Apache-2.0 |
| Modo principal | Escritorio remoto por Wi-Fi en el navegador; pantalla externa y espejo como alternativas |
| Base de permisos | Shizuku (ADB, sin root) |
| Nombre | `Android-Dex` como nombre de trabajo; marca pública pendiente |

> "Android" y "DeX" son marcas registradas de Google y Samsung. El nombre se mantiene como identificador interno del proyecto; antes de publicar en F-Droid/Play se elegirá una marca propia.

---

## Estado del repositorio

> Estado detallado, fases completadas, pendientes y bloqueos:
> [`docs/estado-y-fases.md`](docs/estado-y-fases.md).
> Guía de Shizuku: [`docs/onboarding-shizuku.md`](docs/onboarding-shizuku.md).

- [x] Documento de plan y decisiones iniciales.
- [x] Esqueleto Gradle multi-módulo.
- [x] Pantalla de diagnóstico con displays, apps lanzables y estado de Shizuku.
- [x] Spike de display virtual + streaming (Fase 0).
- [x] M1: servicio de sesión persistente, restauración y shell de escritorio.
- [x] M2: controlador de tareas shell con fallback a pantalla completa.
- [x] M3: estadísticas, RTT, bitrate adaptativo, emparejamiento con QR y portapapeles remoto.
- [x] M4: fallback MediaProjection con consentimiento nativo y FGS.
- [x] M5: detección de displays físicos y lanzamiento en display externo.
- [x] M6: CI, onboarding, matriz de compatibilidad y plantillas de comunidad.
- [x] Primera release pública: `v0.1.0-alpha01` con APK de depuración.
- [x] Validación física de M1 en el Poco X8 Pro (HyperOS 4): shell, cajón,
      apps, cierre de tareas, URL/QR, restauración y IP dinámica (`1953a47`).
- [x] Segunda alpha pública: `v0.1.0-alpha02` con el fix de IP dinámica en la
      APK y el script de soak corregido.
- [x] Tercera alpha pública (intermedia): `v0.1.0-alpha03` con el teclado UHID,
      el pegado PC→móvil con `Ctrl+V` físico y el barrido de apps de terceros.
- [x] Cuarta alpha pública: `v0.1.0-alpha04` con el relevo de conexiones
      WebSocket inactivas y el soak adaptativo.
- [ ] Soak de 1 hora de M3 (el intento del 2026-12-19 se cortó a los ~17 min
      porque HyperOS mató la app por memoria) y freeform tras reinicio.

## Descarga

La última alpha está en **[GitHub Releases · v0.1.0-alpha04](https://github.com/Hugo-053/Proyecto-Dex/releases/tag/v0.1.0-alpha04)**.

- `Android-Dex-0.1.0-alpha04-debug.apk` — APK de **depuración** firmada con la clave de debug. Sirve para probar; no es una build de producción.
- Tamaño: 37.655.636 bytes; `versionCode` 4.
- SHA-256: `F1426ED8B47E5E590D93A627C91B5150875FA308ED6B100261164F5133E77753`.
- Incluye teclado virtual UHID, pegado PC→móvil con `Ctrl+V` físico, atajos con `Ctrl`, fix del slot del receptor WebSocket y soak adaptativo.
- Release intermedia: `v0.1.0-alpha03` (`Android-Dex-0.1.0-alpha03-debug.apk`, 37.645.195 bytes, SHA-256 `1F4DECD3CFEE694B047D34C791BA5AA648C5492799EF14E6C6D6B68778D15812`) con el teclado UHID y el barrido de apps; sin el fix de slot ni el soak adaptativo.
- `v0.1.0-alpha02` y `v0.1.0-alpha01` siguen disponibles como histórico.
- Shizuku **no** se incluye en el release: instálalo desde su [fuente oficial](https://github.com/RikkaApps/Shizuku/releases).

## Requisitos

### Móvil

- Android 10 o superior (`minSdk 29`); el proyecto compila contra API 37.1 y apunta a API 37.
- **Shizuku 13.x en ejecución** (probado con 13.6.0); no requiere root.
- Opciones de desarrollador y depuración USB o inalámbrica para arrancar Shizuku.
- HyperOS/MIUI, One UI, ColorOS, OriginOS o EMUI: permite **inicio automático** y quita restricciones de batería a Shizuku y Android-Dex.
- Para el modo extendido, una pantalla externa Miracast/Cast o el display virtual del modo remoto.

### Receptor

- PC, tablet o TV con **Chrome o Edge actuales** y soporte de **WebCodecs H.264**.
- Misma red local que el móvil, sin aislamiento de clientes; se recomienda Wi-Fi 5 GHz o Ethernet.
- Puerto **8765** accesible (se puede cambiar en la app).

### Desarrollo

- JDK 21 (JBR de Android Studio), Android SDK Platform 37.1, Platform-Tools y Build-Tools 36.0.0.
- AGP 9.5.3, Kotlin 2.5.0 y el Gradle Wrapper incluido.
- El SDK se localiza con `local.properties` (`sdk.dir=...`) o con `ANDROID_HOME`.

## Instalar Shizuku y arrancarlo

Shizuku es la base de permisos: ejecuta el helper de Android-Dex con identidad `shell` (equivalente a ADB) sin root. Concede permisos equivalentes a ADB (display virtual, tareas e inyección de entrada); instálalo solo desde su fuente oficial.

1. Instala Shizuku desde [su release oficial](https://github.com/RikkaApps/Shizuku/releases) o desde Play Store.
2. Activa **Opciones de desarrollador → Depuración USB** (o **Depuración inalámbrica**).
3. Conecta el móvil al PC por USB o por ADB inalámbrico y ejecuta desde el PC:

```bash
adb shell 'pm_path=$(pm path moe.shizuku.privileged.api) && apk_path=${pm_path#package:} && $(dirname $apk_path)/lib/*/libshizuku.so'
```

   En PowerShell usa comillas simples, como arriba, para que `$` no se expanda. En versiones antiguas de Shizuku el comando era `adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh`; con 13.6.0 funciona el anterior.

4. Comprueba que el servidor está vivo:

```bash
adb shell ps -A | grep shizuku_server
```

5. Abre Shizuku y verifica que aparece en ejecución. Tras reiniciar el móvil hay que arrancarlo otra vez (o configurar el autoarranque en Wi-Fi de confianza de Shizuku 13.6+).

## Manual de funcionamiento

### 1. Arrancar el escritorio remoto

1. Instala `Android-Dex-0.1.0-alpha04-debug.apk` en el móvil.
2. Abre **Android-Dex** y pulsa **Conceder permiso** en la tarjeta **Shizuku**; acepta el diálogo. La tarjeta debe quedar en **Listo**.
3. En **Escritorio remoto** elige la resolución (1920×1080 por defecto) y el puerto (8765). Pulsa **Iniciar escritorio**.
4. Espera a que la tarjeta pase a **Activo**. Muestra la URL de emparejamiento, el PIN, el display virtual y el estado del receptor.
5. Pulsa **Copiar URL** o **Mostrar QR** para llevar la URL al receptor.

### 2. Conectar el receptor

1. En el PC/tablet abre la URL `https://<ip-wifi-del-movil>:8765/#<PIN>`.
2. Acepta el aviso de certificado autofirmado: **Avanzado → Continuar a <ip> (no seguro)**. Es normal; el certificado se genera en el móvil.
3. La página muestra el escritorio. El HUD indica resolución, fps, bitrate, RTT, sesión y reconexiones.

### 3. Manejar el escritorio

- **Apps fijadas:** un clic abre la app en el display virtual (no en la pantalla del móvil).
- **Cajón:** `Alt+A` o el botón **Apps**; escribe para filtrar y pulsa una app para abrirla.
- **Inicio:** botón **Inicio** o `Alt+Inicio` para volver al shell.
- **Tareas:** el chip de la barra devuelve a la tarea; la **×** la cierra (`am stack remove`).
- **Portapapeles:** `Ctrl+C` o **Copiar del móvil** trae lo copiado en Android; `Ctrl+V` o **Pegar en el móvil** envía el texto del PC y lo pega en Android (pegar usa el teclado UHID, Android 15+). El resto de combinaciones con `Ctrl` (`Ctrl+A`, `Ctrl+Z`, `Ctrl+X`, flechas...) se reenvían a Android; `Ctrl+C` y `Ctrl+V` quedan para el puente de portapapeles.
- **Teclado:** en Android 15+ el helper crea un teclado HID virtual (UHID) asociado al display virtual; en Android 10–14 se usa la inyección `KeyEvent` como respaldo. Al perder el foco o cerrar la pestaña se sueltan las teclas pulsadas para no dejar modificadores atascados.
- **Detener:** **Detener** en la app o en la notificación de la sesión.

La sesión está pensada para sobrevivir a cambiar de pestaña, poner la app en segundo plano o recrear la Activity. HyperOS puede matarla si restringe la batería; revisa el autostart y las optimizaciones.

### 4. Detalles del receptor

- El PIN se genera por sesión. Viaja en el fragmento (`#`) de la URL, que no se envía al servidor; el receptor lo guarda en `sessionStorage` y lo usa para autenticar el WebSocket.
- Si el handshake falla dos veces, el receptor muestra el diálogo de PIN. Un `401` es PIN incorrecto; un `409` significa que ya hay otro receptor conectado (solo se admite uno).
- Si el servidor se cae, el receptor consulta `GET /health` y reintenta con backoff en lugar de pedir el PIN; si el helper vuelve, reconecta solo.
- El receptor usa WebCodecs; la conexión es **solo LAN**, sin telemetría ni nube.

## Solución de problemas

| Síntoma | Qué comprobar |
| --- | --- |
| El navegador no carga la URL | Usa la IP de **Wi-Fi** del móvil, no la de datos móviles; comprueba que ambos están en la misma red y que no hay aislamiento de clientes. Prueba `https://<ip>:8765/health` (debe responder `ok`). |
| La URL o el QR no coinciden con la IP actual | Si cambió la IP por DHCP, la app refresca la URL y el QR al pulsar **Actualizar** y cada 5 s mientras la sesión está activa. Si aun así falla, comprueba que el móvil sigue en la misma Wi-Fi y abre la URL nueva. |
| El portapapeles no pega en el móvil | En Android 15+ comprueba que el helper haya creado el teclado UHID (`/dev/uhid`) y que el campo tenga el foco; en Android 10–14 se usa la inyección `KeyEvent` de respaldo. Si **Copiar del móvil** devuelve vacío, espera a que la app haya copiado o vuelve a pulsar. |
| Aviso de certificado | Es esperado: certificado autofirmado. Avanzado → Continuar. |
| `401` / diálogo de PIN | PIN incorrecto o sesión reiniciada; copia la URL actual desde la app. |
| `409` | Hay otro receptor vivo; cierra la otra pestaña. Una conexión inactiva más allá del timeout de lectura se releva sola. |
| El teclado no escribe en una app concreta | En Android 15+ el teclado es un HID virtual; si la app usa vistas propias (Compose/Flutter/WebView) puede no reflejar el texto en `uiautomator`, pero suele recibirlo. Revisa [`docs/barrido-apps-terceros.md`](docs/barrido-apps-terceros.md). |
| Shizuku «No está en marcha» | Vuelve a arrancarlo por ADB y pulsa **Actualizar** en Android-Dex. |
| Shizuku «Falta conceder permiso» | Pulsa **Conceder permiso** y acepta; si no aparece el diálogo, abre Shizuku una vez. |
| La entrada remota no responde en HyperOS/MIUI | Revisa **Depuración USB (Ajustes de seguridad)** en Opciones de desarrollador; algunas ROM limitan la inyección sin ese ajuste. |
| 0 fps en reposo o primer frame antiguo | Limitación del códec software del emulador; al interactuar se refresca. En el Poco se usa el códec hardware. |
| La sesión muere en segundo plano | Quita restricciones de batería y activa autostart para Android-Dex y Shizuku. |

## Compilar y probar

```bash
# Windows: .\gradlew.bat ...
./gradlew :app:assembleDebug
./gradlew :app:lintDebug
./gradlew :core:system:test
```

Instalar el APK de debug:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

La release pública usa un APK de depuración; la firma de producción queda pendiente.

## Usar una pantalla externa (modo extendido)

1. Conecta el televisor desde los ajustes rápidos: **Emitir/Cast/Proyección inalámbrica**. La TV debe admitir Miracast/Screen Mirroring y Android debe mostrar un display secundario.
2. En Android-Dex concede el permiso de Shizuku y actualiza la lista de pantallas.
3. Pulsa **Abrir escritorio aquí** en el display del televisor. El shell y las apps van a esa pantalla; no se inicia el servidor web.
4. Empareja teclado y ratón Bluetooth con el móvil para manejarlo.

El Poco X8 Pro no admite DisplayPort Alt Mode; USB-C a HDMI no puede sacar vídeo en este modelo. Las ventanas flotantes dependen de que HyperOS permita freeform.

---

## 1. Visión

Que cualquier móvil Android pueda tener un escritorio tipo Samsung DeX, **sin root**, con o sin monitor:

- **Inalámbrico primero**: funcionar en móviles sin salida de vídeo, que son la mayoría.
- **Cableado cuando el hardware lo permita**: misma experiencia sobre una pantalla física.
- **Extensible**: tablets y plegables pueden usar el mismo shell sin monitor.
- **Open source**: comunidad, transparencia y compatibilidad mantenida entre todos.

No es un emulador de Linux ni ejecuta aplicaciones de escritorio: es un entorno de escritorio para **apps Android**.

### No objetivos iniciales

- Root como requisito.
- Bypass de DRM o apps que bloquean pantallas externas.
- Nube, cuentas o telemetría.
- Streaming de juegos competitivos (la latencia no es el foco del MVP).
- Cliente nativo Windows/macOS; el receptor inicial será web.

---

## 2. Decisiones tomadas

| Decisión | Elección | Motivo |
| --- | --- | --- |
| Permisos | **Shizuku / ADB inalámbrico** | Da shell sin root; desbloquea displays virtuales, ventanas e input. |
| Prioridad | **Inalámbrico** | El Poco X8 Pro es USB 2.0 y no figura salida de vídeo; además amplía el público a cualquier móvil. |
| Cableado | Soporte para dispositivos compatibles | Mismo shell; se validará con emulador y testers. |
| Licencia | **Apache-2.0** | Adopción máxima, compatible con F-Droid y con scrcpy/Shizuku. |
| API objetivo | **Android 17 / API 37** | Base real del dispositivo de referencia. |
| API mínima | **API 29 (Android 10)** | Equilibrio entre cobertura y APIs modernas. |
| Distribución | GitHub Releases + F-Droid | Coherente con el proyecto comunitario; Play Store más adelante. |
| Marca | Nombre público pendiente | Evitar problemas de marca antes de publicar. |

---

## 3. Modos de uso

### 3.1 Inalámbrico extendido (modo principal)

1. El móvil crea una **pantalla virtual** de 1920×1080 (o 1600×900) con permisos de shell.
2. Nuestro shell de escritorio se muestra en esa pantalla y lanza apps allí.
3. La pantalla se codifica con `MediaCodec` (H.264/H.265) y se envía al receptor.
4. El receptor (navegador del portátil) devuelve ratón, teclado y touch por WebSocket.
5. El móvil inyecta esos eventos con Shizuku.

En Fase 0 el transporte es un servidor HTTPS/WSS propio en el móvil y el
receptor usa WebCodecs. WebRTC queda aparcado: no hay datos de congestión, NAT
ni un requisito de audio que justifiquen la reescritura (decisión registrada en
`docs/estado-y-fases.md`).

M1 añade el shell que faltaba: un escritorio Compose con fondo, reloj, barra de
tareas, apps fijadas y cajón con buscador. El helper lo lanza en el display
virtual al arrancar `SERVE`, y el receptor puede traerlo al frente con
`STREAM_HOME` o abrir el cajón con `STREAM_APPS`.

Ventajas:

- No depende de DisplayPort Alt Mode.
- No usa `MediaProjection` en este modo: no aparece el aviso de grabación de pantalla.
- La pantalla física del móvil queda libre para controles, estado o trackpad (fase posterior).

### 3.2 Inalámbrico espejo (modo universal de respaldo)

- Usa `MediaProjection` para capturar la pantalla del móvil, que muestra el shell en horizontal.
- Funciona en cualquier Android, incluso sin Shizuku para visualizar.
- El control remoto requiere Shizuku (o usar ratón/teclado Bluetooth emparejados al móvil).
- Es el plan B si Android 17/HyperOS bloquea la pantalla virtual.

### 3.3 Cableado (dispositivos compatibles)

- Detección de display físico con `DisplayManager`.
- Lanzamiento del shell con `ActivityOptions.setLaunchDisplayId`.
- Taskbar en overlay sobre el display externo.
- No validable en el Poco X8 Pro; se probará en emulador y con la comunidad.

### 3.4 Local (tablet/plegable)

- El mismo shell en la pantalla del dispositivo, con ventanas freeform.
- Interesante para tablets y plegables con pantallas grandes; no es el foco inicial.

---

## 4. Arquitectura propuesta

```
┌────────────────────────────── Móvil Android ──────────────────────────────┐
│                                                                           │
│  :app                                                                     │
│   ├── :feature:desktop   shell Compose: fondo, dock, drawer, ventanas     │
│   ├── :feature:settings  ajustes, onboarding Shizuku, compatibilidad      │
│   └── :feature:stream    encoder, WebRTC, signaling, pairing              │
│                                                                           │
│  :core:display   detección de displays físicos y virtuales                │
│  :core:apps      catálogo de apps, iconos, preferencias por app           │
│  :core:window    TaskController: LocalStrategy | ShizukuStrategy          │
│  :core:system    puente privilegiado + adaptadores por versión de Android │
│                                                                           │
│  :core:system ── Shizuku ── helper con UID shell                          │
│        ├── createVirtualDisplay                                           │
│        ├── task / window management                                       │
│        └── input injection                                                │
│                                                                           │
└──────────────────────────────────┬────────────────────────────────────────┘
                                   │ Wi-Fi 5 GHz / Ethernet
                     ┌─────────────▼──────────────┐
                     │ Receptor web (PWA)          │
                     │ portátil / TV / tablet      │
                     └─────────────────────────────┘
```

### 4.1 Capa privilegiada

Dos opciones a validar en el spike:

- **Binder directo vía Shizuku**: `IActivityTaskManager`, `IDisplayManager`, `IInputManager`, con `HiddenApiBypass` cuando haga falta.
- **Helper en proceso shell**: dex propio lanzado con `app_process` a través de Shizuku, similar al servidor de scrcpy. Más robusto frente a límites de APIs ocultas y más fácil de aislar.

Recomendación: helper para display virtual e input; binder directo para consultas de tareas. Toda la fragilidad queda en `:core:system`, con adaptadores por versión (API 34, 35, 36, 37).

### 4.2 Streaming

- Captura directa de la superficie del display virtual con `MediaCodec`.
- H.264 en formato AVCC, directamente consumible por WebCodecs; H.265 opcional más adelante.
- Servidor HTTPS/WSS local con TLS autofirmado generado en el móvil.
- Canal de texto JSON para entrada; frames binarios con cabecera mínima.
- Caché del último GOP para que el receptor vea el estado actual al conectar.
- Resolución inicial 1080p; 54–56 fps en ráfagas, 1–8 fps con pantalla estática.
- Bitrate adaptativo, estadísticas de sesión (uptime, bitrate medido, fps,
  reconexiones y RTT) y portapapeles remoto. WebRTC queda fuera del alcance
  actual hasta que las métricas lo justifiquen.

### 4.3 Entrada

- Ratón relativo (movimiento) y absoluto (touch).
- Teclado con mapeo de teclas y atajos.
- Inyección con `InputManager.injectInputEvent` desde el helper shell.
- Fallback para el spike: comando `input` de shell.
- La entrada solo se acepta desde una sesión emparejada.

### 4.4 Seguridad y privacidad

- Sin telemetría ni nube; solo LAN.
- TLS local con certificado autofirmado (necesario para WebCodecs).
- PIN aleatorio de 6 dígitos por sesión para el WebSocket; el servidor rechaza
  conexiones sin PIN y aplica una espera a los intentos fallidos.
- Shizuku se explica claramente en el onboarding: concede permisos equivalentes a ADB.
- Código abierto y reproducible; sin dependencias propietarias en el camino crítico.

---

## 5. Entorno de laboratorio

### Desarrollo

- Este portátil con la última **Android Studio**, SDK Platform 37.1, Platform-Tools y JDK incluido (JBR 21). El JDK 8 actual no sirve para AGP moderno.
- Emulador API 37 (o 36 como respaldo) con pantalla secundaria.
- **scrcpy** reciente para las pruebas de concepto.
- Segundo portátil como receptor del stream.

### Móvil

- Poco X8 Pro, HyperOS 4 / Android 17.
- Depuración inalámbrica y Shizuku activados.
- Autostart y batería sin restricciones para Shizuku y para la app.
- No comprar adaptador HDMI: el modo cableado no es viable en este móvil.

### Red

- Router con 5 GHz (confirmado).
- Portátiles preferiblemente por Ethernet; móvil en 5 GHz.
- Misma subred, sin aislamiento de clientes; firewall permitiendo los puertos de señalización.

---

## 6. Fase 0: laboratorio y validación

Objetivo: decidir con evidencia si el modo extendido es viable en Android 17/HyperOS 4 antes de invertir en el producto.

### 6.1 Entorno

- [x] Instalar SDK 37.1, Build-Tools 36.0.0 y Platform-Tools por CLI; comprobar `adb version`.
- [x] Instalar scrcpy 5.0.1.
- [ ] Crear AVD API 37 y añadir un display secundario.
- [x] Verificar que el proyecto compila (`./gradlew :app:assembleDebug`).

### 6.2 Preparar el Poco

- [x] Activar opciones de desarrollador y depuración inalámbrica.
- [x] Instalar la última Shizuku y activarla.
- [x] Rish: no fue necesario; se usa un helper propio con `app_process`.
- [ ] Configurar autostart y batería sin restricciones.
- [x] Confirmar versión:

```bash
adb shell getprop ro.build.version.release   # 17
adb shell getprop ro.build.version.sdk       # 37
```

### 6.3 Prueba scrcpy

```bash
adb pair <ip>:<puerto>
adb connect <ip>:<puerto>
scrcpy --new-display=1920x1080/240
```

> La sintaxis puede variar entre versiones; comprobar `scrcpy --help`. En el
> laboratorio se validó el equivalente con el helper propio (`Shizuku.newProcess`
> + `app_process`), que replica el enfoque de scrcpy.

- [x] ¿Aparece una pantalla virtual 1080p?
- [x] ¿Se pueden lanzar apps de terceros en ella?
- [x] ¿Funcionan ratón y teclado con latencia aceptable?
- [ ] Probar Chrome, Ajustes, YouTube, WhatsApp, un juego y una app no redimensionable.
- [ ] Medir FPS, latencia percibida, temperatura y consumo durante 30 minutos.

### 6.4 Freeform y Shizuku

Con Rish:

```bash
settings put global enable_freeform_support 1
settings put global force_resizable_activities 1
dumpsys display
am start --display <id> -n com.android.settings/.Settings
```

- [x] ¿HyperOS 4 permite freeform de terceros? La feature existe; falta revalidar tras reiniciar.
- [x] ¿Se pueden abrir apps en el display virtual?
- [ ] ¿Se pueden redimensionar y cerrar tareas freeform? El display sí se redimensiona; la tarea queda pendiente del reinicio.
- [x] Documentar cualquier capa específica de HyperOS.

### 6.5 Spike de la app

App mínima, sin UI definitiva, que demuestre el circuito completo:

1. Pedir permiso a Shizuku.
2. Crear un display virtual 1080p desde el helper shell.
3. Lanzar 3 apps ahí, incluida una no resizable.
4. Codificar la pantalla y mostrarla en el segundo portátil (WSS + WebCodecs; WebRTC después).
5. Inyectar clic y teclas desde el receptor.
6. Mantener 30 minutos estables.

### 6.6 Criterios go/no-go

| # | Criterio | Si falla |
| --- | --- | --- |
| 1 | La app crea un display virtual con Shizuku en Android 17 | Pivotar a modo espejo |
| 2 | Se lanzan apps de terceros en el display virtual | Evaluar fallback a pantalla completa en display físico |
| 3 | Freeform funcional en HyperOS 4 | Escritorio con apps a pantalla completa |
| 4 | 30 fps estables y latencia percibida <200 ms en LAN | Ajustar codec/resolución; si no mejora, replantear |
| 5 | Entrada remota funcional | Empezar con ratón/teclado Bluetooth emparejados al móvil |
| 6 | Estabilidad 30 minutos sin que HyperOS mate el proceso | Foreground service + whitelisting + ajustes de ROM |

El proyecto no se cancela si falla 2, 3, 4 o 5: cambia el alcance del MVP. El único fallo realmente crítico es no poder ofrecer ni extendido ni espejo.

### 6.7 Entregables

- Informe breve con versión de ROM, comandos, resultados, latencia y matriz de apps.
- Repositorio esqueleto con licencia, CI y módulos.
- Spike funcionando o decisión razonada de pivotar.
- README del proyecto actualizado con el estado real.

---

## 7. Roadmap posterior

| Hito | Contenido | Criterio de salida |
| --- | --- | --- |
| **M1 — Shell** | Escritorio Compose, wallpaper, dock, app drawer, búsqueda, ajustes, lanzamiento en display | **Validado en Poco X8 Pro y emulador API 37** |
| **M2 — Ventanas** | Controlador shell, cierre/listado de tareas, resize best-effort y fallback a pantalla completa | Freeform estable o fallback documentado |
| **M3 — Streaming** | WebSocket/WebCodecs validado, pairing PIN + QR, reconexión, RTT, estadísticas, portapapeles y calidad adaptativa | Sesión de 1 hora estable en LAN |
| **M4 — Espejo** | MediaProjection, consentimiento nativo, FGS y receptor compartido | Funciona en un móvil sin Shizuku para visualizar |
| **M5 — Cableado** | Detección de display físico y lanzamiento del shell en pantalla externa | Un dispositivo externo validado por la comunidad |
| **M6 — Release** | CI, onboarding, matriz, plantillas y revisión de licencias | `v0.1.0-alpha04` publicada (APK debug; `alpha03` intermedia); marca, firma y F-Droid pendientes |

---

## 8. Riesgos y mitigaciones

| Riesgo | Impacto | Mitigación |
| --- | --- | --- |
| Android 17/HyperOS 4 bloquea displays virtuales | Alto | Spike temprano; pivotar a espejo; probar en más dispositivos |
| Shizuku muere por gestión de batería de HyperOS | Alto | Foreground service, whitelisting, onboarding y diagnóstico |
| Freeform capado por la ROM | Medio | Fallback a apps a pantalla completa; documentar por dispositivo |
| Latencia/jitter en Wi-Fi | Medio | 5 GHz, Ethernet en receptores, bitrate adaptativo, aim <150 ms |
| Calor y throttling | Medio | 1080p30, codificación hardware, límites térmicos y avisos |
| Apps no redimensionables o con DRM | Alto | Flags por app, matriz de compatibilidad, comunicación clara |
| APIs ocultas cambian entre versiones | Alto | Adaptadores por API, helper aislado, tests en matriz de dispositivos |
| Marcas registradas | Medio | Nombre público propio antes de publicar |
| Desconfianza por pedir Shizuku | Medio | Código abierto, sin nube, onboarding transparente |

---

## 9. Open source y comunidad

- **Licencia**: Apache-2.0; aviso de atribución para cualquier código derivado de scrcpy/Shizuku.
- **Gobernanza**: DCO, sin CLA; issues y PRs abiertos.
- **CI**: build, lint, detekt/ktlint, tests unitarios y artefactos de release.
- **Distribución**: GitHub Releases y F-Droid; Play Store opcional más adelante.
- **Documentación**: arquitectura, onboarding de Shizuku, matriz de dispositivos/apps y guía de contribución.
- **Privacidad**: sin telemetría; red local; PIN; auditoría posible.
- **Sostenibilidad**: donaciones opcionales; sin funciones de pago que dividan a la comunidad.

---

## 10. Próximos pasos

1. Completar el soak de 1 hora de M3 (`tools/soak-stream.ps1 -ClipboardSmoke
   -Serial ...`) con el móvil despejado y permisos de batería/autostart, y
   revisar el log: fps, bitrate, RTT, memoria y reconexiones. El intento del
   2026-12-19 se cortó a los ~17 min porque HyperOS mató la app por memoria.
2. Revisar por qué el smoke de portapapeles del soak falló al arrancar aunque
   el pegado PC→móvil y la copia móvil→PC pasaron en la prueba manual; repetir
   la prueba en Chrome y Edge.
3. Matar el helper con la sesión activa y comprobar que el watchdog lo relanza
   con el mismo PIN/display y que el receptor reconecta sin pedir PIN.
4. Reiniciar el Poco con los flags de freeform ya escritos, volver a arrancar
   Shizuku y validar M2 (ventanas, mover, redimensionar, cerrar).
5. Completar la matriz de apps (reintentos de las 17 apps pendientes del barrido)
   y medir consumo con la pantalla apagada; cubrir M4 (MediaProjection sin
   Shizuku) y M5 (display físico) en hardware real.
6. Planificar firma de producción y marca pública para salir del APK de
   depuración.

---

## Apéndice A — Comandos útiles

```bash
# Conexión inalámbrica
adb pair <ip>:<puerto>
adb connect <ip>:<puerto>
adb devices

# scrcpy con display virtual
scrcpy --new-display=1920x1080/240

# Comprobar versión
adb shell getprop ro.build.version.release
adb shell getprop ro.build.version.sdk

# Freeform (con Rish)
settings put global enable_freeform_support 1
settings put global force_resizable_activities 1
dumpsys display
am start --display <id> -n <paquete>/<actividad>
```

> Si se prueba el truco de `wm size`/`wm density`, restaurar siempre con `wm size reset` y `wm density reset`.

## Apéndice B — Glosario

- **DeX**: modo escritorio de Samsung para sus móviles compatibles.
- **Freeform**: ventanas flotantes y redimensionables del sistema Android.
- **Shizuku**: puente que ejecuta llamadas con permisos de shell (ADB) sin root.
- **Display virtual**: pantalla creada por software, sin monitor físico.
- **DP Alt Mode**: capacidad de enviar vídeo por USB-C.
- **WebRTC**: protocolo de vídeo/audio/datos en tiempo real de baja latencia.
- **PWA**: aplicación web instalable; candidata a receptor inicial.
