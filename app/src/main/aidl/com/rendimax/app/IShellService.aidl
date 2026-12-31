package com.rendimax.app;

// Servicio que corre en el proceso "shell" (uid 2000) gracias a Shizuku.
interface IShellService {
    // Codigo reservado por Shizuku para destruir el servicio.
    void destroy() = 16777114;

    // Ejecuta un comando con "sh -c". Devuelve "<codigoSalida>\n<salida>".
    String exec(String command) = 1;

    // Amplificador tactil X/Y (area: 0 izq, 1 todo, 2 der, 3 enfoque circular; curveMode: 0 lineal, 1 progresiva).
    void configureTouchAmplifier(boolean enabled, int areaMode, float sensX, float sensY, boolean accel,
            boolean antiJitter, int curveMode, int focusCx, int focusCy, int focusR, int screenW, int screenH) = 2;

    void setTouchAmplifierPaused(boolean paused) = 3;
}
