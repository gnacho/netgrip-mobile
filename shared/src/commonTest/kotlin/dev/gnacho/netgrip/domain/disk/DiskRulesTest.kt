package dev.gnacho.netgrip.domain.disk

import dev.gnacho.netgrip.data.dto.DiskConsumerDto
import dev.gnacho.netgrip.data.dto.DiskProbeDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Que se ensena del reparto del overlay y que se puede liberar. */
class DiskRulesTest {

    private fun probe(vararg consumers: DiskConsumerDto) = DiskProbeDto(consumers = consumers.toList())

    @Test
    fun sinConsumidoresNoHayTarjeta() {
        assertFalse(DiskRules.hasData(null))
        assertFalse(DiskRules.hasData(DiskProbeDto()))
        assertTrue(DiskRules.visible(null).isEmpty())
        assertEquals(0L, DiskRules.total(null))
    }

    @Test
    fun seOrdenanDelQueMasOcupaAlQueMenos() {
        val p = probe(
            DiskConsumerDto(id = "netgrip_snapshots", sizeBytes = 2_000),
            DiskConsumerDto(id = "adguard_querylog", sizeBytes = 9_000),
            DiskConsumerDto(id = "netgrip_preupdate", sizeBytes = 5_000),
        )
        assertEquals(
            listOf("adguard_querylog", "netgrip_preupdate", "netgrip_snapshots"),
            DiskRules.visible(p).map { it.id },
        )
        assertEquals(16_000L, DiskRules.total(p))
    }

    @Test
    fun unConsumidorAceroQueNoSeLimpiaNoDiceNada() {
        val p = probe(
            DiskConsumerDto(id = "netgrip_snapshots", sizeBytes = 0, cleanable = false),
            DiskConsumerDto(id = "netgrip_preupdate", sizeBytes = 0, cleanable = true),
            DiskConsumerDto(id = "adguard_querylog", sizeBytes = 10),
        )
        assertEquals(listOf("adguard_querylog", "netgrip_preupdate"), DiskRules.visible(p).map { it.id })
    }

    @Test
    fun unConsumidorSinIdentificadorSeDescarta() {
        val p = probe(DiskConsumerDto(id = "", sizeBytes = 9_999, cleanable = true))
        assertTrue(DiskRules.visible(p).isEmpty())
    }

    @Test
    fun elBotonLoDecideElRouter() {
        assertTrue(DiskRules.canClean(DiskConsumerDto(id = "netgrip_snapshots", cleanable = true)))
        assertFalse(DiskRules.canClean(DiskConsumerDto(id = "netgrip_snapshots", cleanable = false)))
        assertFalse(DiskRules.canClean(DiskConsumerDto(id = "", cleanable = true)))
    }

    @Test
    fun soloCreceLoQueElRouterMarcaComoTal() {
        assertTrue(DiskRules.grows(DiskConsumerDto(id = "adguard_querylog", detail = "grows")))
        assertFalse(DiskRules.grows(DiskConsumerDto(id = "adguard_querylog", detail = "")))
        assertFalse(DiskRules.grows(DiskConsumerDto(id = "adguard_querylog", detail = "capped")))
    }
}
