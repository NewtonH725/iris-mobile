package io.github.newtonh725.irismobile.core.xmp

import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.PickFlag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class XmpCodecTest {
    @Test
    fun createsValidXmpPacketAndRoundTrips() {
        val xml = XmpCodec.updateOrCreate(null, CullingMetadata(rating = 4, pick = PickFlag.PICKED))
        assertTrue(xml.contains("""x:xmptk="Iris""""))
        assertTrue(xml.contains("""xmp:Rating="4""""))
        assertTrue(xml.contains("""digiKam:PickLabel="3""""))

        val parsed = XmpCodec.parse(xml)
        assertEquals(CullingMetadata(rating = 4, pick = PickFlag.PICKED), parsed)
    }

    @Test
    fun preservesCrsAndDarktableTagsVerbatimAndHandlesSelfClosingTags() {
        val existing = """
            <?xpacket begin="" id="W5M0MpCehiHzreSzNTczkc9d"?>
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
             <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
              <rdf:Description rdf:about=""
                xmlns:crs="http://ns.adobe.com/camera-raw-settings/1.0/"
                xmlns:darktable="http://darktable.sf.net/"
                crs:Exposure2012="+0.75"
                darktable:xmp_version="5">
               <xmp:Rating/>
               <crs:ToneCurvePV2012><rdf:Seq><rdf:li>0, 0</rdf:li></rdf:Seq></crs:ToneCurvePV2012>
              </rdf:Description>
             </rdf:RDF>
            </x:xmpmeta>
            <?xpacket end="w"?>
        """.trimIndent()

        assertEquals(CullingMetadata(0, PickFlag.NONE), XmpCodec.parse(existing))

        val updated = XmpCodec.updateOrCreate(existing, CullingMetadata(rating = 5, pick = PickFlag.REJECTED))
        assertTrue(updated.contains("""crs:Exposure2012="+0.75""""))
        assertTrue(updated.contains("""darktable:xmp_version="5""""))
        assertTrue(updated.contains("""<crs:ToneCurvePV2012><rdf:Seq><rdf:li>0, 0</rdf:li></rdf:Seq></crs:ToneCurvePV2012>"""))
        assertTrue(updated.contains("""<xmp:Rating>5</xmp:Rating>"""))
        assertTrue(updated.contains("""digiKam:PickLabel="1""""))
        assertTrue(updated.contains("""xmlns:digiKam="http://www.digikam.org/ns/1.0/""""))

        assertEquals(CullingMetadata(5, PickFlag.REJECTED), XmpCodec.parse(updated))
    }

    @Test
    fun corruptXmlNeverThrowsOnParse() {
        assertEquals(CullingMetadata(), XmpCodec.parse("<<<not xml at all"))
        assertEquals(CullingMetadata(), XmpCodec.parse(""))
    }

    @Test
    fun ignoresXmlCommentsWhenParsing() {
        val xml = """
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
             <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
              <!-- <xmp:Rating>5</xmp:Rating> digiKam:PickLabel="3" -->
              <rdf:Description rdf:about="" xmp:Rating="2" digiKam:PickLabel="1"/>
             </rdf:RDF>
            </x:xmpmeta>
        """.trimIndent()
        assertEquals(CullingMetadata(rating = 2, pick = PickFlag.REJECTED), XmpCodec.parse(xml))
    }

    @Test
    fun unclosedCommentsDoNotCauseReDoSAndOversizedInputIsRejected() {
        val unclosedBombs = "<!-- ".repeat(50_000)
        val startNs = System.nanoTime()
        val res = XmpCodec.parse(unclosedBombs)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        assertEquals(CullingMetadata(), res)
        assertTrue(elapsedMs < 1_000L, "XMP parse took too long: ${elapsedMs}ms")

        val oversized = "<rdf:Description xmp:Rating=\"5\"/>" + " ".repeat(2 * 1024 * 1024 + 64)
        assertEquals(CullingMetadata(), XmpCodec.parse(oversized))
    }
}
