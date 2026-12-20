# RendiMax PRO ⚡ (v2.0.0)

**Game Space & Optimizador Avanzado con Shizuku para Android 14+**, inspirado en herramientas como *Zayon* y diseñado para exprimir al máximo celulares de gama baja, media y alta en juegos como **Free Fire**, COD Mobile, PUBG, Mobile Legends y Roblox, **sin necesidad de Root** y sin tocar archivos del juego (100% seguro contra baneos).

## Novedades v2.0.0

1. **Detección Exacta de Hardware (`SocDatabase` + `DeviceInfoReader`)**:
   - Traduce códigos internos (`QTI SM6475`, `MT6789`, `s5e8845`, etc.) al procesador comercial real (**Qualcomm Snapdragon**, **MediaTek Dimensity/Helio**, **Samsung Exynos**, **Unisoc**, **Tensor**, **Kirin**), núcleos y GHz máximos.
   - Detecta la **RAM física comercial exacta** (`4 GB`, `6 GB`, `8 GB`, `12 GB`, `16 GB`) compensando particiones reservadas del SoC, leyendo propiedades DDR/bootloader, `ram_expand_size_list` en Samsung One UI y ZRAM / RAM Virtual aparte.
   - Reconocimiento ampliado de modelos comerciales Samsung, Xiaomi, Redmi, POCO, Honor, Motorola, Realme, Oppo, Vivo, Infinix y más.

2. **Monitoreo en Tiempo Real + HUD Flotante en Juego**:
   - Medidores en vivo de **RAM (%)**, **CPU (% y MHz)**, **Almacenamiento (% y GB libres)** y **Temperatura (°C)**.
   - **Monitor Flotante (HUD Overlay)** arrastrable y compactable encima del juego mostrando **FPS en vivo, CPU %, RAM % y °C** (auto-concede el permiso de superposición mediante Shizuku).

3. **Nuevo Apartado de Gráficos y Pantalla**:
   - **Tasa de Refresco inteligente**: muestra únicamente las frecuencias reales que soporta la pantalla del celular (ej. tope 60 Hz, 90 Hz o 120 Hz según el panel real).
   - **Resolución del Juego (Downscaling GPU)** por juego (`device_config game_overlay` / `cmd game downscale` de 60% a 100%) o global (`wm size` con DPI compensado) y **Límites de FPS** ajustados al máximo real del dispositivo.
   - **Saturación de Color** (`1.0x` a `2.0x` vía `SurfaceFlinger`) y **Modo de Color** (Natural / Mejorado / Vívido).
   - **Antialiasing 4x MSAA** y selector de **Controlador de Gráficos** (Predeterminado / Game Driver / Sistema).

4. **Perfiles de Rendimiento y Regedit Anti-Tirones**:
   - Selector de **Modo de Juego**: `Estándar`, `Rendimiento` y `Ahorro`.
   - Switch persistente de **Modo de Rendimiento Fijo** (`Fixed Performance Mode`).
   - **Animaciones del Sistema** (`0x`, `0.25x`, `0.5x`, `1x`).
   - **Regedit Anti-Tirones & Ping Boost**: activa Wi-Fi de baja latencia, apaga telemetría de CPU y optimiza buffers GPU, además de compilación AOT (`speed-profile`) por juego.

5. **Calibrador Real de Sensibilidad X / Y + Laboratorio Táctil**:
   - Calibración independiente de **Eje X (Horizontal - giro 360°)** y **Eje Y (Vertical - levantamiento de mira)** aplicada al sistema (`pointer_speed`, sensibilidad de panel OEM, `long_press_timeout`, `multi_press_timeout`) y **escalado seguro de DPI (`wm density`)** para cambiar de verdad la sensibilidad dentro del juego.
   - **Touch Lab en vivo** para probar velocidad X/Y (px/s) y tasa de muestreo táctil (Hz).
   - **Restauración total en 1 toque** de todos los ajustes a valores de fábrica.

## Compilar

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat test assembleRelease
```
