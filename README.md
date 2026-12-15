# Android-Dex

**Modo escritorio universal para Android — README del proyecto**

| Campo | Valor |
| --- | --- |
| Estado | Fase 0 validada; M1 endurecido; M2/M3/M4/M5 con código completo; validación física y soak de 1 h pendientes |
| Dispositivo de referencia | Poco X8 Pro (8/256), HyperOS 4 / Android 17 (API 37) |
| Equipo de desarrollo | 2 portátiles (desarrollo + receptor), red 5 GHz / Ethernet |
| Licencia | Apache-2.0 |
| Modo principal | Escritorio local en una pantalla externa inalámbrica; streaming web queda como prototipo. |
| Base de permisos | Shizuku (ADB inalámbrico, sin root) |
| Nombre | `Android-Dex` como nombre de trabajo; marca pública pendiente |

> "Android" y "DeX" son marcas registradas de Google y Samsung. El nombre se mantiene como identificador interno del proyecto; antes de publicar en F-Droid/Play se elegirá una marca propia.

---

## Estado del repositorio

> Estado detallado, fases completadas, pendientes y bloqueos:
> [`docs/estado-y-fases.md`](docs/estado-y-fases.md).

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
- [ ] Soak de 1 hora de M3, soak de 30 minutos de Fase 0 y freeform tras reinicio.
- [ ] Primera release pública.

## Inicio rápido

Requisitos: JDK 21, Android SDK Platform 37.1, Build-Tools 36.0.0 y un dispositivo o emulador.

```bash
./gradlew :app:assembleDebug
./gradlew :app:installDebug
```

El SDK se localiza con `local.properties` (`sdk.dir=...`) o con `ANDROID_HOME`.

### Usar el escritorio en una pantalla externa

1. Conecta el televisor desde los ajustes rápidos del Poco: **Emitir/Cast/Proyección inalámbrica**. La TV debe admitir Miracast/Screen Mirroring y Android debe mostrar un display secundario.
2. En Android-Dex concede el permiso de Shizuku y actualiza la lista de pantallas.
3. Pulsa **Abrir escritorio aquí** en el display del televisor. El shell y el lanzamiento de apps van directamente a esa pantalla; no se inicia el servidor web.
4. Empareja un teclado y un ratón Bluetooth con el móvil para manejar las apps.

El POCO X8 Pro no admite DisplayPort Alt Mode; USB-C a HDMI no puede sacar vídeo en este modelo. Las apps se abren en el display externo. Las ventanas flotantes dependen de que HyperOS permita el modo freeform.
### Probar el prototipo remoto (legacy)

1. Instala el APK, concede el permiso de Shizuku y elige resolución y puerto en
   la pestaña **Escritorio**.
2. Pulsa **Iniciar escritorio remoto**; aparece una notificación con la sesión
   activa y la acción **Detener**.
3. Abre en Chrome o Edge del PC la URL `https://<ip-del-móvil>:<puerto>/#<pin>`
   que muestra la app.
4. Acepta el aviso del certificado autofirmado (se genera en el móvil).
5. Verás el escritorio de Android-Dex dentro del display virtual: fondo, reloj,
   barra de tareas y apps fijadas.
6. Usa **Inicio** y **Apps** en la barra del receptor, o los atajos
   **Alt+Inicio** y **Alt+A**. Un clic en una app la abre en el display virtual.

La sesión sobrevive a cambiar de pestaña, poner la app en segundo plano o
recrear la Activity. El móvil solo hace falta para arrancar el escritorio; para
pararlo, usa **Detener** en la app o en la notificación.

El PIN se genera al arrancar el servidor y viaja en el fragmento (`#`) de la
URL, que no se envía al servidor; el receptor lo mueve a `sessionStorage` y lo
usa para autenticar el WebSocket. Si el handshake falla dos veces, la página
abre un diálogo de PIN en vez de reintentar en bucle.

La app permite copiar la URL y generar un QR para emparejar sin teclear. Con la
sesión abierta, `Ctrl+C` trae al PC lo copiado en el móvil y `Ctrl+V` envía lo
copiado en el PC y lo pega en Android; los botones **Copiar del móvil** y
**Pegar en el móvil** hacen lo mismo si el navegador bloquea el acceso directo
al portapapeles.

El receptor necesita WebCodecs (Chrome/Edge actuales). La conexión es
LAN-only, sin telemetría ni nube.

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

## 5. Requisitos

### Desarrollo

- Este portátil con la última **Android Studio**, SDK Platform 37, Platform-Tools y JDK incluido (JBR 21). El JDK 8 actual no sirve para AGP moderno.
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
| **M1 — Shell** | Escritorio Compose, wallpaper, dock, app drawer, búsqueda, ajustes, lanzamiento en display | **Implementado (M1.0–M1.2); pendiente validar en dispositivo** |
| **M2 — Ventanas** | Controlador shell, cierre/listado de tareas, resize best-effort y fallback a pantalla completa | Freeform estable o fallback documentado |
| **M3 — Streaming** | WebSocket/WebCodecs validado, pairing PIN + QR, reconexión, RTT, estadísticas, portapapeles y calidad adaptativa | Sesión de 1 hora estable en LAN |
| **M4 — Espejo** | MediaProjection, consentimiento nativo, FGS y receptor compartido | Funciona en un móvil sin Shizuku para visualizar |
| **M5 — Cableado** | Detección de display físico y lanzamiento del shell en pantalla externa | Un dispositivo externo validado por la comunidad |
| **M6 — Release** | CI, onboarding, matriz, plantillas y revisión de licencias | Marca, firma y primera versión pública instalable |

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

1. Recuperar el entorno: desbloquear el Poco, arrancar Shizuku y reconectar adb.
2. Instalar el APK de M1 y validar el circuito completo desde el navegador:
   escritorio visible, apps fijadas, cajón con buscador, Inicio/Apps y atajos.
3. Repetir el soak de 30 minutos con el servicio en primer plano y sin adb.
4. Ejecutar el soak de 1 hora de M3 con `tools/soak-stream.ps1` y
   `-ClipboardSmoke`; validar también el portapapeles a mano en Chrome y Edge.
5. Reiniciar el móvil con los flags de freeform ya escritos y validar ventanas.
6. Medir latencia con el móvil desbloqueado y completar la matriz de apps.
7. Con esos datos, decidir el alcance de M2: freeform real o fallback de apps a
   pantalla completa con selector de tareas.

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
