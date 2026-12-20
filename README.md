# RendiMax ⚡

App **Android** (APK nativo, Kotlin + Jetpack Compose) para mejorar el rendimiento de celulares,
pensada sobre todo para **gama baja** que juegan Free Fire y otros juegos pesados.

- **Android 14 o superior** (`minSdk 34`), cualquier marca: Samsung, Xiaomi/Redmi/POCO, Honor, Motorola, Oppo, vivo, etc.
- **Sin root**: usa [Shizuku](https://shizuku.rikka.app/) para ejecutar comandos con permisos de shell (como `adb shell`).

## Funciones

| Pestaña | Qué hace |
|---|---|
| **Inicio** | Reconoce el dispositivo (ej. *Samsung Galaxy A06*), estado de Shizuku, RAM en vivo y el botón **MÁXIMO RENDIMIENTO** (1 toque). |
| **Máximo rendimiento** | Fija la pantalla a los Hz máximos (FPS), animaciones 0.5x, modo de rendimiento sostenido, desactiva ahorro de batería, **Game Mode = Performance** para tus juegos, cierra apps en segundo plano y limpia caché. |
| **Juegos** | Detecta juegos instalados (Free Fire, FF MAX, COD, PUBG, MLBB…). "Jugar con boost", "Optimizar" (compila el juego con `cmd package compile`), **calibración táctil** y **sensibilidad sugerida** para Free Fire. |
| **Memoria** | Lista las apps que están corriendo ocultas y permite cerrarlas; liberar RAM; limpiar caché. |
| **Batería** | Modos Rendimiento / Ahorro / Ahorro extremo (ahorro del sistema, 60 Hz, apps dormidas, brillo, timeout). Temperatura y estado térmico. |
| **Ajustes** | Guía para vincular Shizuku (con tips por marca), **Restaurar ajustes originales** y registro de comandos. |

Todo cambio guarda el valor original, así que **“Restaurar”** devuelve el teléfono a como estaba.

## Límites reales (importante)

- Una app no puede superar los Hz ni la potencia real del hardware: "máximo FPS" fija la pantalla a su refresco máximo y evita que el sistema lo baje; los FPS dentro del juego dependen del juego y del equipo.
- `Game Mode` y algunos comandos dependen del fabricante; si un paso no se soporta se marca ✗ y el resto se aplica.
- Shizuku debe reiniciarse (depuración inalámbrica) después de cada reinicio del teléfono.
- La sensibilidad es una **sugerencia**; no modifica archivos del juego (hacerlo podría causar baneo).

## Compilar

Requisitos: Android Studio (JDK 17+) y Android SDK 35.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat assembleRelease      # APK en app\build\outputs\apk\release\
.\gradlew.bat assembleDebug        # APK en app\build\outputs\apk\debug\
```

El APK release está firmado con la clave *debug* para poder instalarlo directo. Para Play Store usa tu propia keystore.

## Estructura

```
app/src/main/
├─ aidl/…/IShellService.aidl        # interfaz del servicio privilegiado
└─ java/com/rendimax/app/
   ├─ shizuku/   ShizukuManager, ShellService (corre como shell uid 2000)
   ├─ core/      Optimizer (comandos), DeviceInfo, GameDetector, RestoreStore, SensitivityGenerator
   ├─ ui/        Pantallas Compose (Inicio, Juegos, Memoria, Batería, Ajustes)
   └─ MainViewModel.kt, MainActivity.kt
```
