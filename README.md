# Safe Home

Aplicación Android para supervisar un hogar desde una interfaz móvil. El código incluye panel, perfiles, historial y hogares compartidos; la comunicación y sincronización se implementan con MQTT, y hay componentes para notificaciones y un servicio de monitorización.

## Tecnologías

- Kotlin, Android Jetpack Compose y Material 3.
- Gradle Kotlin DSL y wrapper incluido.
- Cliente MQTT Eclipse Paho y configuración del complemento Google Services.
- `minSdk 26`; el proyecto configura `compileSdk` 37.

## Requisitos y ejecución

Se necesita Android Studio con JDK y Android SDK compatibles con la configuración del proyecto. Abre el repositorio en Android Studio y confirma que la configuración de Google Services/Firebase corresponda al entorno que se va a utilizar; no publiques credenciales ni datos de proyecto en documentación.

Desde la raíz, para compilar la aplicación:

```bash
./gradlew :app:assembleDebug
```

Para instalarla en un emulador o dispositivo conectado:

```bash
./gradlew :app:installDebug
```

## Estructura

- `app/src/main/java/com/rafaggt/safehome/`: actividades, estado del hogar, perfiles, MQTT, monitorización y notificaciones.
- `app/src/main/AndroidManifest.xml`: manifiesto de Android.
- `app/src/androidTest/`: pruebas instrumentadas de ejemplo.
