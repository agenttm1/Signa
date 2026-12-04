package com.tmmedia.watermark.data

import com.tmmedia.watermark.model.ColorMode
import com.tmmedia.watermark.model.OutputFormat
import com.tmmedia.watermark.model.Preset
import com.tmmedia.watermark.model.WatermarkPosition
import com.tmmedia.watermark.model.WatermarkSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PresetCodecTest {

    @Test
    fun `pocetni preseti imaju trazene vrijednosti`() {
        val (instagram, fullRes) = PresetCodec.defaultPresets()

        assertEquals("Instagram", instagram.name)
        assertEquals(OutputFormat.JPEG, instagram.settings.outputFormat)
        assertEquals(95, instagram.settings.jpegQuality)
        assertEquals(20f, instagram.settings.sizePercent)
        assertEquals(3f, instagram.settings.marginPercent)
        assertEquals(WatermarkPosition.BOTTOM_RIGHT, instagram.settings.position)

        assertEquals("Puna rezolucija", fullRes.name)
        assertEquals(100, fullRes.settings.jpegQuality)
        assertEquals(15f, fullRes.settings.sizePercent)
        assertEquals(2f, fullRes.settings.marginPercent)
    }

    @Test
    fun `kodiranje i dekodiranje cuva sve podatke`() {
        val presets = listOf(
            Preset(
                id = "a",
                name = "Vjenčanja",
                settings = WatermarkSettings(
                    position = WatermarkPosition.TOP_LEFT,
                    sizePercent = 12.5f,
                    colorMode = ColorMode.BLACK,
                    outlineEnabled = true,
                    outputFormat = OutputFormat.PNG,
                    stripGps = false,
                    customWatermarkPath = "/data/custom_watermark.png",
                ),
            ),
            Preset(id = "b", name = "Drugi", settings = WatermarkSettings()),
        )

        assertEquals(presets, PresetCodec.decode(PresetCodec.encode(presets)))
    }

    @Test
    fun `prazan ili nepostojeci podatak vraca pocetne presete`() {
        assertEquals(PresetCodec.defaultPresets(), PresetCodec.decode(null))
        assertEquals(PresetCodec.defaultPresets(), PresetCodec.decode(""))
        assertEquals(PresetCodec.defaultPresets(), PresetCodec.decode("[]"))
    }

    @Test
    fun `osteceni JSON vraca pocetne presete`() {
        assertEquals(PresetCodec.defaultPresets(), PresetCodec.decode("{nije json"))
        assertEquals(PresetCodec.defaultPresets(), PresetCodec.decode("""{"id":"x"}"""))
        assertEquals(PresetCodec.defaultPresets(), PresetCodec.decode("""[{"name":"bez id-a"}]"""))
    }

    @Test
    fun `nepoznata polja i nepoznate enum vrijednosti se toleriraju`() {
        val raw = """[{"id":"a","name":"A","novo":1,"settings":{"position":"NEKA_NOVA","sizePercent":30.0}}]"""

        val decoded = PresetCodec.decode(raw).single()

        assertEquals(30f, decoded.settings.sizePercent)
        assertEquals(WatermarkPosition.BOTTOM_RIGHT, decoded.settings.position)
    }

    @Test
    fun `duplikati ID-eva se uklanjaju`() {
        val presets = listOf(
            Preset("a", "Prvi", WatermarkSettings()),
            Preset("a", "Duplikat", WatermarkSettings()),
        )

        assertEquals(listOf("Prvi"), PresetCodec.decode(PresetCodec.encode(presets)).map { it.name })
    }

    @Test
    fun `aktivni ID pada na prvi preset ako ne postoji`() {
        val presets = PresetCodec.defaultPresets()

        assertEquals(PresetCodec.FULL_RES_ID, PresetCodec.resolveActiveId(presets, PresetCodec.FULL_RES_ID))
        assertEquals(PresetCodec.INSTAGRAM_ID, PresetCodec.resolveActiveId(presets, "obrisan"))
        assertEquals(PresetCodec.INSTAGRAM_ID, PresetCodec.resolveActiveId(presets, null))
    }

    @Test
    fun `zadnji preset se ne moze obrisati`() {
        val single = listOf(Preset("a", "Jedini", WatermarkSettings()))

        val (remaining, active) = PresetCodec.delete(single, "a", "a")

        assertEquals(single, remaining)
        assertEquals("a", active)
    }

    @Test
    fun `brisanje aktivnog preseta aktivira prvi preostali`() {
        val presets = PresetCodec.defaultPresets()

        val (remaining, active) = PresetCodec.delete(presets, PresetCodec.INSTAGRAM_ID, PresetCodec.INSTAGRAM_ID)

        assertEquals(listOf(PresetCodec.FULL_RES_ID), remaining.map { it.id })
        assertEquals(PresetCodec.FULL_RES_ID, active)
    }

    @Test
    fun `brisanje neaktivnog preseta zadrzava aktivni`() {
        val presets = PresetCodec.defaultPresets()

        val (_, active) = PresetCodec.delete(presets, PresetCodec.INSTAGRAM_ID, PresetCodec.FULL_RES_ID)

        assertEquals(PresetCodec.INSTAGRAM_ID, active)
    }

    @Test
    fun `izmjena postavki utjece samo na odabrani preset`() {
        val presets = PresetCodec.defaultPresets()

        val updated = PresetCodec.updateSettings(presets, PresetCodec.INSTAGRAM_ID) { it.copy(opacityPercent = 40f) }

        assertEquals(40f, updated[0].settings.opacityPercent)
        assertEquals(presets[1], updated[1])
    }

    @Test
    fun `novi preset ima jedinstven ID i ocisceno ime`() {
        val a = PresetCodec.newPreset("  Portret  ", WatermarkSettings())
        val b = PresetCodec.newPreset("   ", WatermarkSettings())

        assertEquals("Portret", a.name)
        assertEquals("Novi preset", b.name)
        assertNotEquals(a.id, b.id)
        assertEquals("Novo ime", PresetCodec.rename(listOf(a), a.id, " Novo ime ").single().name)
    }
}
