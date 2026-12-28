/* Copyright (C) 2026 SFG545. Licensed under the GNU AGPL v3 or later. */

package dev.sfg.orchard.mobile.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeOfflineBannerTest {
    @Test
    fun `a failed Home load while online names the error instead of claiming no connection`() {
        assertEquals("Inicio no pudo cargar" to "Inicia sesión otra vez para cargar Inicio.", offlineBannerText(0, "Inicia sesión otra vez para cargar Inicio."))
        assertEquals("Inicio no pudo cargar", offlineBannerText(3, " ").first)
    }

    @Test
    fun `a real offline state keeps the offline wording`() {
        assertEquals("Modo sin conexión" to "Sin conexión a internet", offlineBannerText(0, null))
        assertEquals("Modo sin conexión" to "Mostrando música descargada (1 canción)", offlineBannerText(1, null))
    }
}
