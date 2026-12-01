package dev.gnacho.netgrip.presentation

/** Pestanas del shell de solo lectura. */
enum class ShellTab(val label: String) {
    PANEL("Panel"),
    CLIENTS("Clientes"),
    TRAFFIC("Tráfico"),
    SQM("SQM"),
    WIFI("WiFi"),
    REMOTE("Acceso remoto"),
    FLEET("Flota"),
    SNAPSHOTS("Copias"),
    STORAGE("Almacenamiento"),
    PORTS("Puertos"),
    DIAGNOSTICS("Diagnóstico"),
    SETTINGS("Ajustes"),
}
