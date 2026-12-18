package dev.gnacho.netgrip.domain.advisories

import dev.gnacho.netgrip.data.dto.KernelCveDto
import dev.gnacho.netgrip.data.dto.KernelCveFindingDto
import dev.gnacho.netgrip.data.dto.ReleaseSupportDto

/** Lo que se puede afirmar del kernel que corre el router. */
enum class KernelVerdict {
    /** Sin fallos conocidos para esta version en la tabla del panel. */
    CLEAN,

    /** Hay fallo y hay version con el arreglo: actualizar sirve de algo. */
    FIXABLE,

    /**
     * Hay fallo pero la rama no se mantiene en la tabla: actualizar dentro de
     * la serie no lo arregla y el panel no puede prometer que este a salvo.
     */
    NO_FIX,

    /** El router no dijo que kernel corre. */
    UNKNOWN,
}

/** Si la serie de OpenWrt del equipo sigue viva aguas arriba. */
enum class ReleaseVerdict { SUPPORTED, EOL, UNKNOWN }

/**
 * Criterio de los dos avisos del panel. Puro: decide que se puede afirmar, y
 * la UI pone el texto.
 */
object AdvisoryRules {

    fun kernelVerdict(probe: KernelCveDto?): KernelVerdict {
        if (probe == null || probe.kernel.isBlank()) return KernelVerdict.UNKNOWN
        if (probe.findings.isEmpty()) return KernelVerdict.CLEAN
        return if (probe.findings.any { it.updatable }) KernelVerdict.FIXABLE else KernelVerdict.NO_FIX
    }

    /** Los fallos con arreglo primero: son los que justifican actualizar hoy. */
    fun sortedFindings(probe: KernelCveDto?): List<KernelCveFindingDto> =
        probe?.findings.orEmpty().sortedWith(
            compareByDescending<KernelCveFindingDto> { it.updatable }.thenBy { it.id },
        )

    fun releaseVerdict(probe: ReleaseSupportDto?): ReleaseVerdict = when (probe?.state) {
        "supported" -> ReleaseVerdict.SUPPORTED
        "eol" -> ReleaseVerdict.EOL
        else -> ReleaseVerdict.UNKNOWN
    }

    /**
     * Si merece la pena enseñar el aviso de serie. Una serie mantenida no es
     * noticia y no gasta sitio en la pantalla del movil.
     */
    fun showsReleaseWarning(probe: ReleaseSupportDto?): Boolean =
        releaseVerdict(probe) == ReleaseVerdict.EOL ||
            (releaseVerdict(probe) == ReleaseVerdict.UNKNOWN && !probe?.series.isNullOrBlank())
}
