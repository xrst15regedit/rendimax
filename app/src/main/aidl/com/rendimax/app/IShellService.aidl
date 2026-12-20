package com.rendimax.app;

// Servicio que corre en el proceso "shell" (uid 2000) gracias a Shizuku.
interface IShellService {
    // Código reservado por Shizuku para destruir el servicio.
    void destroy() = 16777114;

    // Ejecuta un comando con "sh -c". Devuelve "<codigoSalida>\n<salida>".
    String exec(String command) = 1;
}
