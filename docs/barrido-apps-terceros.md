# Barrido de teclado UHID en apps de terceros

> Fecha: 2026-12-19. Dispositivo: Poco X8 Pro (HyperOS 4 / Android 17, API 37).
> Build: Android-Dex `0.1.0-alpha04` (APK de depuración), sesión con Shizuku
> sobre display virtual (id 5 durante el barrido).

## Objetivo

Comprobar que el **teclado HID virtual (UHID)** introducido en el helper llega a
las apps de terceros: se lanzan en el display virtual, se busca un campo de
texto editable, se pulsa y se teclea `dexq7` con eventos HID físicos
(`keydown`/`keyup` con `KeyboardEvent.code`). El resultado se lee de un
`uiautomator dump` posterior.

Scripts usados (en `%TEMP%\opencode\`, no forman parte del APK):
`sweep-thirdparty.mjs` (barrido resumible), `sweep-search.mjs` (segunda pasada
buscando controles de búsqueda) y `retest-fail.mjs` (reintento asistido).

## Resultado global

- **114 apps lanzables** de terceros encontradas (123 paquetes de terceros
  instalados; se excluye `dev.androiddex.app`).
- **`ok` = 8**: el texto `dexq7` aparece en el campo tras teclear por UHID.
- **`sin-campo` = 89**: la pantalla inicial no expone ningún `EditText`/
  `AutoCompleteTextView` habilitado y no contraseña (la mayoría piden login,
  permisos o navegación previa; no son un fallo de teclado).
- **`fallo` = 8**: había un campo candidato pero el texto leído no contenía
  `dexq7` (campos que no son `EditText` real, sugerencias superpuestas, etc.).
- **`parcial` = 1** (`com.deepseek.chat`): entró `de` pero no el resto.
- **`otra-ventana` = 8**: al lanzar la app apareció otra ventana por encima
  (diálogo de Play Store, permisos, GMS, otra app) o una tarea que no se
  cerró; no se pudo probar el campo de la app objetivo.

## Apps con escritura confirmada (`ok`)

| # | App | Campo | Texto leído |
| --- | --- | --- | --- |
| 1 | `ai.perplexity.app.android` | `input-search` | `dexq7` |
| 13 | `com.brave.browser` | `com.brave.browser:id/url_bar` | `dexq7` |
| 29 | `com.google.android.apps.docs.editors.docs` | barra «Buscar en Documentos» | `dexq7` |
| 30 | `com.google.android.apps.docs.editors.sheets` | barra «Buscar en Hojas de cálculo» | `dexq7` |
| 32 | `com.google.android.apps.labs.reuben` | campo sin id | `dexq7` |
| 39 | `com.huawei.appmarket` | `fixed_search_view` | `dexq7` |
| 59 | `com.miui.calculator` | `com.miui.calculator:id/expression` | `dexq7` (+ cursors) |
| 66 | `com.openai.chatgpt` | `android.widget.EditText` | `dexq7` |

Además, en las pruebas manuales de esta misma build se verificó escritura con
UHID en **WhatsApp**, **Ajustes**, **Calculadora** (MIUI), el **buscador del
shell** de Android-Dex y **Telegram** (búsqueda de chats).

## Apps con `fallo`, `parcial` u `otra-ventana`

| # | App | Estado | Detalle |
| --- | --- | --- | --- |
| 11 | `com.anthropic.claude` | fallo | Sin `EditText` accesible en el árbol: la entrada es un nodo Compose; el texto no se puede confirmar con `uiautomator`. |
| 17 | `com.deepseek.chat` | parcial | Entró `de` y se perdió el resto; el campo es una vista personalizada que el dump no expone como `EditText`. |
| 19 | `com.discord` | fallo | `chat_input_edit_text` con hint «Enviar mensaje a #general»; el texto leído era el hint (campo vacío o no enfocado). |
| 25 | `com.github.android` | otra-ventana | Se abrió la ficha de Play Store (`com.android.vending`). |
| 28 | `com.google.android.apps.credentialmanager` | otra-ventana | Se abrió `com.google.android.gms` (Credential Manager). |
| 35 | `com.google.android.apps.translate` | fallo | `pad_area_container` muestra «Traduce texto» (hint); el campo real es una vista propia que no refleja el texto en el dump. |
| 37 | `com.google.android.keep` | fallo | `toolbar` con hint «Buscar en Keep»; el texto leído es el hint. |
| 55 | `com.mcentric.mcclient.MyAtleticoMadrid` | otra-ventana | Quedó al frente el escritorio de Android-Dex (la app no se abrió en el display, probablemente por launcher/redirect). |
| 70 | `com.reddit.frontpage` | otra-ventana | Igual: escritorio de Android-Dex al frente. |
| 79 | `com.ticketmaster.mobile.android.na` | fallo | `home:search_bar` sin texto tras teclear; barra de búsqueda tipo Compose. |
| 83 | `com.ubnt.usurvey` | otra-ventana | Quedó al frente el escritorio de Android-Dex. |
| 84 | `com.valvesoftware.android.steam.community` | fallo | `android.widget.EditText` sin texto tras teclear; probablemente login/WebView con foco distinto. |
| 101 | `es.digimobil.micuenta` | otra-ventana | Diálogo de permiso de notificaciones de `com.google.android.permissioncontroller` encima. |
| 105 | `es.tacobell.app` | fallo | `etSearch` mantiene el hint «Buscar productos…». |
| 106 | `flar2.devcheck` | otra-ventana | Quedó al frente la tarea de Taco Bell sin cerrar. |
| 111 | `org.localsend.localsend_app` | otra-ventana | Quedó al frente la tarea de `notion.id` sin cerrar. |
| 112 | `org.telegram.messenger` | fallo | Campo «Buscar chats»; tras pulsar y teclear el dump sigue mostrando el hint. |

**Reintento manual (`retest-fail.mjs`):** se relanzaron las 9 apps con
`fallo`/`parcial`. El reintento no aportó evidencia concluyente: en varias el
árbol de accesibilidad no expone un `EditText` (Compose, Flutter o WebView) y en
esa pasada las capturas del receptor salieron en negro (fallo del script de
captura al reconectar, no del tecleo). Quedan como **no verificadas por
automatización**; las que sí se probaron a mano (WhatsApp, Ajustes, shell,
Telegram) reciben el texto correctamente. Conviene repetir el reintento con
capturas válidas y un `uiautomator` que soporte vistas Compose (o
`dumpsys accessibility`).

## Clasificación `sin-campo` (89 apps)

No es un fallo del teclado: son apps cuya primera pantalla no tiene un campo de
texto editable visible. Motivos frecuentes observados en los volcados:
onboarding/permisos («Permitir notificaciones», «Aceptar y continuar»), pantalla
de login (bancos, PayPal, Spotify, Netflix, Uber…), juegos o visores sin
entrada de texto, o pantallas de solo lectura. Para probar teclado en ellas hay
que navegar primero (y muchas requieren cuenta).

## Tabla completa (114 apps)

| # | App | Estado | Campo / pista | Texto leído |
| --- | --- | --- | --- | --- |
| 1 | ai.perplexity.app.android | ok | input-search | dexq7 |
| 2 | ch.protonvpn.android | sin-campo |  |  |
| 3 | com.acb.www | sin-campo |  |  |
| 4 | com.aircondition.smart | sin-campo |  |  |
| 5 | com.algoriddim.djay_free | sin-campo |  |  |
| 6 | com.alibaba.aliexpresshd | sin-campo |  |  |
| 7 | com.amazon.dee.app | sin-campo |  |  |
| 8 | com.amazon.mShop.android.shopping | sin-campo |  |  |
| 9 | com.android.deskclock | sin-campo |  |  |
| 10 | com.android.soundrecorder | sin-campo |  |  |
| 11 | com.anthropic.claude | fallo |  |  |
| 12 | com.bandainamcoent.dblegends_ww | sin-campo |  |  |
| 13 | com.brave.browser | ok | com.brave.browser:id/url_bar Busca en Brave o escribe una URL | dexq7 |
| 14 | com.busuu.android.enc | sin-campo |  |  |
| 15 | com.cabify.rider | sin-campo |  |  |
| 16 | com.casio.wac_app | sin-campo |  |  |
| 17 | com.deepseek.chat | parcial |  | de |
| 18 | com.dgt.midgt | sin-campo |  |  |
| 19 | com.discord | fallo | com.discord:id/chat_input_edit_text Enviar mensaje a #general | Enviar mensaje a #general |
| 20 | com.dubox.drive | sin-campo |  |  |
| 21 | com.duokan.phone.remotecontroller | sin-campo |  |  |
| 22 | com.duolingo | sin-campo |  |  |
| 23 | com.elcorteingles.app | sin-campo |  |  |
| 24 | com.firsttouchgames.dls7 | sin-campo |  |  |
| 25 | com.github.android | otra-ventana:com.android.vending |  |  |
| 26 | com.google.android.apps.authenticator2 | sin-campo |  |  |
| 27 | com.google.android.apps.classroom | sin-campo |  |  |
| 28 | com.google.android.apps.credentialmanager | otra-ventana:com.google.android.gms |  |  |
| 29 | com.google.android.apps.docs.editors.docs | ok | com.google.android.apps.docs.editors.docs:id/top_app_bar Buscar en Documentos | dexq7 |
| 30 | com.google.android.apps.docs.editors.sheets | ok | com.google.android.apps.docs.editors.sheets:id/top_app_bar Buscar en Hojas de cálculo | dexq7 |
| 31 | com.google.android.apps.labs.language.tailwind | sin-campo |  |  |
| 32 | com.google.android.apps.labs.reuben | ok |  | dexq7 |
| 33 | com.google.android.apps.labs.whisk | sin-campo |  |  |
| 34 | com.google.android.apps.tasks | sin-campo |  |  |
| 35 | com.google.android.apps.translate | fallo | com.google.android.apps.translate:id/pad_area_container | Traduce texto |
| 36 | com.google.android.apps.walletnfcrel | sin-campo |  |  |
| 37 | com.google.android.keep | fallo | com.google.android.keep:id/toolbar Buscar en Keep | Buscar en Keep |
| 38 | com.hp.printercontrol | sin-campo |  |  |
| 39 | com.huawei.appmarket | ok | com.huawei.appmarket:id/fixed_search_view | dexq7 |
| 40 | com.huawei.health | sin-campo |  |  |
| 41 | com.ilovepdf.www | sin-campo |  |  |
| 42 | com.imaginbank.app | sin-campo |  |  |
| 43 | com.indalweb.actadigital.digitalscoresheet | sin-campo |  |  |
| 44 | com.indalweb.aficionFBRM | sin-campo |  |  |
| 45 | com.innersloth.spacemafia | sin-campo |  |  |
| 46 | com.instagram.android | sin-campo |  |  |
| 47 | com.instagram.barcelona | sin-campo |  |  |
| 48 | com.iphonedroid.marca | sin-campo |  |  |
| 49 | com.joaolopes.shotclock | sin-campo |  |  |
| 50 | com.jpfans.uniapp | sin-campo |  |  |
| 51 | com.justeat.app.es | sin-campo |  |  |
| 52 | com.lge.media.lgxboom | sin-campo |  |  |
| 53 | com.lgeha.nuts | sin-campo |  |  |
| 54 | com.linkedin.android | sin-campo |  |  |
| 55 | com.mcentric.mcclient.MyAtleticoMadrid | otra-ventana:dev.androiddex.app |  |  |
| 56 | com.mi.earphone | sin-campo |  |  |
| 57 | com.mi.global.bbs | sin-campo |  |  |
| 58 | com.mi.global.shop | sin-campo |  |  |
| 59 | com.miui.calculator | ok | com.miui.calculator:id/expression | dexq7‭0 |
| 60 | com.miui.compass | sin-campo |  |  |
| 61 | com.miui.notes | sin-campo |  |  |
| 62 | com.miui.weather2 | sin-campo |  |  |
| 63 | com.moodle.moodlemobile | sin-campo |  |  |
| 64 | com.mymind.access | sin-campo |  |  |
| 65 | com.netflix.mediaclient | sin-campo |  |  |
| 66 | com.openai.chatgpt | ok |  | dexq7 |
| 67 | com.paypal.android.p2pmobile | sin-campo |  |  |
| 68 | com.peterhohsy.ftpclient | sin-campo |  |  |
| 69 | com.pinterest | sin-campo |  |  |
| 70 | com.reddit.frontpage | otra-ventana:dev.androiddex.app |  |  |
| 71 | com.renfeviajeros.ticket | sin-campo |  |  |
| 72 | com.retroarch | sin-campo |  |  |
| 73 | com.snowcorp.stickerly.android | sin-campo |  |  |
| 74 | com.sofascore.results | sin-campo |  |  |
| 75 | com.soundcloud.android | sin-campo |  |  |
| 76 | com.spotify.music | sin-campo |  |  |
| 77 | com.strava | sin-campo |  |  |
| 78 | com.supercell.clashroyale | sin-campo |  |  |
| 79 | com.ticketmaster.mobile.android.na | fallo | home:search_bar |  |
| 80 | com.tranzmate | sin-campo |  |  |
| 81 | com.twitter.android | sin-campo |  |  |
| 82 | com.ubercab | sin-campo |  |  |
| 83 | com.ubnt.usurvey | otra-ventana:dev.androiddex.app |  |  |
| 84 | com.valvesoftware.android.steam.community | fallo |  |  |
| 85 | com.vidibond.pccomponentes2 | sin-campo |  |  |
| 86 | com.wallapop | sin-campo |  |  |
| 87 | com.whatsapp | sin-campo |  |  |
| 88 | com.xiaomi.calendar | sin-campo |  |  |
| 89 | com.xiaomi.midrop | sin-campo |  |  |
| 90 | com.xiaomi.scanner | sin-campo |  |  |
| 91 | com.zhenxiang.superimage | sin-campo |  |  |
| 92 | de.komoot.android | sin-campo |  |  |
| 93 | de.traderepublic.app | sin-campo |  |  |
| 94 | en.hyperosdownloader | sin-campo |  |  |
| 95 | es.aeat.pin24h | sin-campo |  |  |
| 96 | es.burgerking.android | sin-campo |  |  |
| 97 | es.carm.sef.sefapps | sin-campo |  |  |
| 98 | es.carm.sms.citamedicaapp | sin-campo |  |  |
| 99 | es.carm.sms.portaldelpacienteapp | sin-campo |  |  |
| 100 | es.correos.app | sin-campo |  |  |
| 101 | es.digimobil.micuenta | otra-ventana:com.google.android.permissioncontroller |  |  |
| 102 | es.druni.druni_app | sin-campo |  |  |
| 103 | es.gob.interior.policia.midni | sin-campo |  |  |
| 104 | es.kfc.spain | sin-campo |  |  |
| 105 | es.tacobell.app | fallo | es.tacobell.app:id/etSearch Buscar productos… | Buscar productos… |
| 106 | flar2.devcheck | otra-ventana:es.tacobell.app |  |  |
| 107 | me.inakitajes.calisteniapp | sin-campo |  |  |
| 108 | moe.shizuku.privileged.api | sin-campo |  |  |
| 109 | net.infojobs.mobile.android | sin-campo |  |  |
| 110 | notion.id | sin-campo |  |  |
| 111 | org.localsend.localsend_app | otra-ventana:notion.id |  |  |
| 112 | org.telegram.messenger | fallo | Buscar chats | Buscar chats |
| 113 | org.torproject.torbrowser | sin-campo |  |  |
| 114 | screen.mirroring.screenmirroring | sin-campo |  |  |

> Nota: `ok` exige que el texto `dexq7` aparezca en el volcado tras teclear. En `sin-campo` no se encontró campo editable en la pantalla inicial.

