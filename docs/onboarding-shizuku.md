# Onboarding de Shizuku

Android-Dex usa Shizuku para ejecutar su helper con identidad `shell`. No
requiere root, pero Android no concede esa identidad a una aplicación normal.

## Primer arranque

1. Instala Shizuku desde su fuente oficial.
2. Activa las opciones de desarrollador y la depuración inalámbrica.
3. Inicia Shizuku mediante depuración inalámbrica (o USB durante desarrollo).
4. Abre Android-Dex y concede el permiso de Shizuku cuando lo solicite.
5. Para escritorio remoto, selecciona una resolución/puerto y pulsa **Iniciar
   escritorio**.
6. Abre en Chrome o Edge la URL mostrada, incluido el fragmento `#PIN`.

El PIN se genera por sesión. Solo debe compartirse dentro de la LAN de
confianza. El servidor escucha en todas las interfaces del móvil, usa TLS
autofirmado y no envía datos a una nube.

## HyperOS y otros fabricantes

El servicio en primer plano reduce la probabilidad de que la ROM mate la
sesión, pero no puede anular las políticas del fabricante. En HyperOS/MIUI,
One UI, ColorOS, OriginOS y EMUI puede ser necesario permitir **Inicio
automático**, actividad en segundo plano y uso de batería sin restricciones.
Los nombres exactos cambian por versión; se deben confirmar en el dispositivo.

Si Shizuku deja de estar disponible, vuelve a iniciarlo y pulsa **Actualizar**
en Android-Dex. No reinstales ni borres datos para resolver una caída normal
del servicio.

## Modo espejo

Cuando no sea viable Shizuku o el display virtual, **Iniciar espejo** solicita
el consentimiento nativo de MediaProjection. Este modo puede mostrar la
pantalla, pero la entrada remota queda limitada por Android si no hay una capa
privilegiada.

## Diagnóstico mínimo

- Android: API 29 o superior; target y compile actuales del proyecto: API 37.
- Navegador receptor: Chrome o Edge con WebCodecs H.264.
- Red: móvil y receptor en la misma LAN; se recomienda Wi‑Fi 5 GHz o Ethernet.
- Si no aparece una pantalla externa, conecta Miracast desde los ajustes del
  sistema y vuelve a actualizar la lista.
- Si el navegador muestra `401`, introduce el PIN de la sesión actual.
- Si muestra `409`, ya hay otro receptor conectado; cierra esa pestaña.
