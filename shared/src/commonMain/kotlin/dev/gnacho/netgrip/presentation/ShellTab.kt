package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.i18n.tr

/** Pestanas del shell de solo lectura. */
enum class ShellTab {
    PANEL,
    CLIENTS,
    TRAFFIC,
    SQM,
    WIFI,
    REMOTE,
    FLEET,
    SNAPSHOTS,
    STORAGE,
    PORTS,
    DIAGNOSTICS,
    SETTINGS,
    ;

    val label: String
        get() = when (this) {
            PANEL -> tr("Panel")
            CLIENTS -> tr("Clientes")
            TRAFFIC -> tr("Tráfico")
            SQM -> tr("SQM")
            WIFI -> tr("WiFi")
            REMOTE -> tr("Acceso remoto")
            FLEET -> tr("Flota")
            SNAPSHOTS -> tr("Copias")
            STORAGE -> tr("Almacenamiento")
            PORTS -> tr("Puertos")
            DIAGNOSTICS -> tr("Diagnóstico")
            SETTINGS -> tr("Ajustes")
        }
}
