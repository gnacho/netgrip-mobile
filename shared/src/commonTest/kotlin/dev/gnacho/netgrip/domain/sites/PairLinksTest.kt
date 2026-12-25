package dev.gnacho.netgrip.domain.sites

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** El enlace que imprime `netgrip pair`: que se lea bien y que no se trague basura. */
class PairLinksTest {

    @Test
    fun leeUrlTokenYNombreDecodificados() {
        val target = PairLinks.parse(
            "netgrip://pair?u=http%3A%2F%2F192.168.1.1%3A8090&t=ngt_abc123&n=Casa+de+Nacho",
        )
        assertEquals("http://192.168.1.1:8090", target?.url)
        assertEquals("ngt_abc123", target?.token)
        assertEquals("Casa de Nacho", target?.name)
    }

    @Test
    fun toleraEspaciosSaltosYOrdenDistinto() {
        val target = PairLinks.parse(
            "  netgrip://pair?n=casa&t=ngt_x&u=https%3A%2F%2Frouter.local%2F  \n",
        )
        assertEquals("https://router.local", target?.url)
        assertEquals("ngt_x", target?.token)
        assertEquals("casa", target?.name)
    }

    @Test
    fun rechazaLoQueNoEsUnEnlaceDeEmparejamiento() {
        listOf(
            "",
            "hola",
            "http://192.168.1.1:8090",
            "netgrip://otra?u=http%3A%2F%2Fx&t=ngt",
            "netgrip://pair?t=ngt",                       // sin URL
            "netgrip://pair?u=ftp%3A%2F%2Fx&t=ngt",       // esquema no http
            "netgrip://pair?u=http%3A%2F%2Fx",            // sin token
            "netgrip://pair?u=http%3A%2F%2Fx&t=",         // token vacío
        ).forEach { raw ->
            assertNull(PairLinks.parse(raw), "no debería aceptar: $raw")
        }
    }

    @Test
    fun aceptaLaBarraQueAnadeAndroidAntesDeLaQuery() {
        // Intent.data.toString() de un enlace sin ruta sale asi; si no se
        // tolera, el enlace del router no empareja nunca.
        val target = PairLinks.parse("netgrip://pair/?u=http%3A%2F%2F192.168.1.1%3A8090&t=ngt_abc&n=casa")
        assertEquals("http://192.168.1.1:8090", target?.url)
        assertEquals("ngt_abc", target?.token)
    }

    @Test
    fun elNombreEsOpcional() {
        val target = PairLinks.parse("netgrip://pair?u=http%3A%2F%2Frouter&t=ngt")
        assertEquals("", target?.name)
    }

    @Test
    fun leeLaDireccionExternaCuandoElRouterLaManda() {
        val target = PairLinks.parse(
            "netgrip://pair?u=http%3A%2F%2F192.168.1.1%3A8090&t=ngt_abc&n=casa" +
                "&e=https%3A%2F%2Fmandor.cloudless.club%2F",
        )
        assertEquals("https://mandor.cloudless.club", target?.externalUrl)
    }

    @Test
    fun unEnlaceAntiguoSinExternaSigueValiendo() {
        val target = PairLinks.parse("netgrip://pair?u=http%3A%2F%2F192.168.1.1%3A8090&t=ngt_abc")
        assertEquals("", target?.externalUrl)
    }

    @Test
    fun ignoraUnaExternaQueNoEsHttp() {
        val target = PairLinks.parse(
            "netgrip://pair?u=http%3A%2F%2F192.168.1.1&t=ngt&e=mandor.cloudless.club",
        )
        assertEquals("", target?.externalUrl)
    }

    @Test
    fun elNombreConAcentosSeLeeComoUtf8() {
        // El router escapa el nombre con url.QueryEscape: UTF-8 en %XX.
        val target = PairLinks.parse("netgrip://pair?u=http%3A%2F%2Frouter&t=ngt&n=Sal%C3%B3n+de+Pe%C3%B1a")
        assertEquals("Salón de Peña", target?.name)
    }

    @Test
    fun unPorcentajeSueltoSeQuedaTalCual() {
        val target = PairLinks.parse("netgrip://pair?u=http%3A%2F%2Frouter&t=ngt&n=100%25+wifi+%ZZ")
        assertEquals("100% wifi %ZZ", target?.name)
    }

    @Test
    fun leeLaHuellaSoloEnHttpsYSiEsValida() {
        val huella = "ab".repeat(32)
        fun leida(url: String, f: String) = PairLinks.parse("netgrip://pair?u=$url&t=ngt&f=$f")?.fingerprint
        assertEquals(huella, leida("https%3A%2F%2Frouter", huella.uppercase()))
        assertEquals("", leida("http%3A%2F%2Frouter", huella))
        assertEquals("", leida("https%3A%2F%2Frouter", "abcd"))
        assertEquals("", PairLinks.parse("netgrip://pair?u=https%3A%2F%2Frouter&t=ngt")?.fingerprint)
    }
}
