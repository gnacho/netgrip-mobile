package dev.gnacho.netgrip.ui.common

import dev.gnacho.netgrip.domain.fleet.FleetPairRules
import dev.gnacho.netgrip.i18n.tr

/**
 * Por que ese router, y solo ese, va a pedir la contrasena. El gateway lo
 * cuenta nodo a nodo al emparejar la flota y antes se tiraba: el usuario veia
 * el sintoma sin la causa.
 */
fun pairIssueText(issue: FleetPairRules.Issue): String = when (issue.kind) {
    FleetPairRules.Failure.NO_PASSWORD ->
        tr("El gateway no guarda la contraseña de este router")
    FleetPairRules.Failure.UNREACHABLE ->
        tr("El gateway no pudo conectarse a este router")
    FleetPairRules.Failure.REJECTED ->
        tr("Este router rechazó las credenciales del gateway")
    FleetPairRules.Failure.NAME_TAKEN ->
        tr("Este router ya tiene demasiados accesos con el nombre de este móvil")
    FleetPairRules.Failure.NOT_IN_FLEET ->
        tr("El gateway ya no tiene este router en su flota")
    FleetPairRules.Failure.NO_PERMISSION ->
        tr("Entraste como solo lectura: empareja el gateway como propietario")
    FleetPairRules.Failure.HOME_ONLY ->
        tr("El emparejamiento solo se puede hacer desde la red de casa del gateway")
    FleetPairRules.Failure.UNSUPPORTED ->
        tr("Este panel es anterior al emparejamiento de la flota")
    FleetPairRules.Failure.UNKNOWN ->
        if (issue.detail.isNotBlank()) {
            tr("El gateway no pudo emparejarlo: {0}", issue.detail)
        } else {
            tr("El gateway no pudo emparejar este router")
        }
}
