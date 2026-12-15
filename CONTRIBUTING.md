# Contribuir

Android-Dex usa Kotlin, Gradle Kotlin DSL, Compose y módulos por capacidad.
Los cambios deben ser pequeños y explicitar API level, fabricante y condición
que motiva cualquier workaround.

## Antes de abrir un PR

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
./gradlew :app:assembleDebug :app:lintDebug test
```

No subas `local.properties`, keystores, `build/`, `.gradle/`, capturas de
prueba ni datos de sesiones. Añade una regresión para cada bug corregido y
describe la validación manual que no pueda automatizarse.

Los commits son imperativos, concisos y en español. Un PR debe incluir
propósito, efecto visible, APIs/OEM probados, riesgos y pasos de reproducción.
