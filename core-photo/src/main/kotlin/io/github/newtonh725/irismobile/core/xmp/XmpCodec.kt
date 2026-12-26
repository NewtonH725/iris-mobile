package io.github.newtonh725.irismobile.core.xmp

import io.github.newtonh725.irismobile.core.model.CullingMetadata
import io.github.newtonh725.irismobile.core.model.PickFlag

/**
 * Non-destructive XMP sidecar codec compatible with Adobe Lightroom, Camera Raw, and digiKam.
 * Reads and updates `xmp:Rating` and `digiKam:PickLabel` while preserving all existing tags
 * (`crs:*`, `darktable:*`, etc.) verbatim.
 */
public object XmpCodec {
    public const val NS_X: String = "adobe:ns:meta/"
    public const val NS_RDF: String = "http://www.w3.org/1999/02/22-rdf-syntax-ns#"
    public const val NS_XMP: String = "http://ns.adobe.com/xap/1.0/"
    public const val NS_DIGIKAM: String = "http://www.digikam.org/ns/1.0/"

    private const val MAX_XMP_CHARS = 2 * 1024 * 1024

    private val RATING_ELEMENT_REGEX = Regex("""<xmp:Rating(?:\s[^>]*)?>([^<]*)</xmp:Rating>""")
    private val RATING_SELF_CLOSING_REGEX = Regex("""<xmp:Rating\s*/>""")
    private val RATING_ATTR_REGEX = Regex("""\bxmp:Rating\s*=\s*(?:"([^"]*)"|'([^']*)')""")

    private val PICK_ELEMENT_REGEX = Regex("""<digiKam:PickLabel(?:\s[^>]*)?>([^<]*)</digiKam:PickLabel>""")
    private val PICK_SELF_CLOSING_REGEX = Regex("""<digiKam:PickLabel\s*/>""")
    private val PICK_ATTR_REGEX = Regex("""\bdigiKam:PickLabel\s*=\s*(?:"([^"]*)"|'([^']*)')""")

    public fun parse(xml: String): CullingMetadata = runCatching {
        if (xml.isBlank() || xml.length > MAX_XMP_CHARS) return@runCatching CullingMetadata()
        val stripped = stripXmlComments(xml)

        val ratingRaw = extractTagOrAttr(stripped, RATING_ELEMENT_REGEX, RATING_ATTR_REGEX)
        val rating = ratingRaw?.trim()?.toIntOrNull()?.coerceIn(0, 5) ?: 0

        val pickRaw = extractTagOrAttr(stripped, PICK_ELEMENT_REGEX, PICK_ATTR_REGEX)
        val pick = PickFlag.fromXmpValue(pickRaw?.trim()?.toIntOrNull())

        CullingMetadata(rating = rating, pick = pick)
    }.getOrDefault(CullingMetadata())

    public fun updateOrCreate(existingXml: String?, metadata: CullingMetadata): String {
        if (existingXml.isNullOrBlank() || findDescriptionTagRange(existingXml) == null) {
            return createMinimalPacket(metadata)
        }

        var updated = existingXml
        updated = ensureNamespaceDeclaration(updated, "xmlns:xmp", NS_XMP)
        updated = ensureNamespaceDeclaration(updated, "xmlns:digiKam", NS_DIGIKAM)

        updated = upsertTagOrAttribute(
            xml = updated,
            tagName = "xmp:Rating",
            value = metadata.rating.toString(),
            elementRegex = RATING_ELEMENT_REGEX,
            selfClosingRegex = RATING_SELF_CLOSING_REGEX,
            attrRegex = RATING_ATTR_REGEX,
        )

        updated = upsertTagOrAttribute(
            xml = updated,
            tagName = "digiKam:PickLabel",
            value = metadata.pick.xmpValue.toString(),
            elementRegex = PICK_ELEMENT_REGEX,
            selfClosingRegex = PICK_SELF_CLOSING_REGEX,
            attrRegex = PICK_ATTR_REGEX,
        )

        return updated
    }

    private fun stripXmlComments(xml: String): String {
        val firstStart = xml.indexOf("<!--")
        if (firstStart < 0) return xml
        val sb = StringBuilder(xml.length)
        var cursor = 0
        var start = firstStart
        while (start >= 0) {
            sb.append(xml, cursor, start)
            val end = xml.indexOf("-->", start + 4)
            if (end < 0) {
                sb.append(xml, start, xml.length)
                return sb.toString()
            }
            cursor = end + 3
            start = xml.indexOf("<!--", cursor)
        }
        if (cursor < xml.length) {
            sb.append(xml, cursor, xml.length)
        }
        return sb.toString()
    }

    private fun extractTagOrAttr(
        xml: String,
        elementRegex: Regex,
        attrRegex: Regex,
    ): String? {
        elementRegex.find(xml)?.let { match ->
            return match.groupValues[1]
        }
        attrRegex.find(xml)?.let { match ->
            return match.groupValues[1].ifEmpty { match.groupValues[2] }
        }
        return null
    }

    private fun upsertTagOrAttribute(
        xml: String,
        tagName: String,
        value: String,
        elementRegex: Regex,
        selfClosingRegex: Regex,
        attrRegex: Regex,
    ): String {
        elementRegex.find(xml)?.let { match ->
            val group = match.groups[1] ?: return xml.replaceRange(match.range, "<$tagName>$value</$tagName>")
            return xml.replaceRange(group.range, value)
        }

        selfClosingRegex.find(xml)?.let { match ->
            return xml.replaceRange(match.range, "<$tagName>$value</$tagName>")
        }

        attrRegex.find(xml)?.let { match ->
            val full = match.value
            val eqIdx = full.indexOf('=')
            val quoteChar = if (full.substring(eqIdx + 1).trimStart().startsWith('\'')) '\'' else '"'
            val replacement = "$tagName=$quoteChar$value$quoteChar"
            return xml.replaceRange(match.range, replacement)
        }

        val descRange = findDescriptionTagRange(xml) ?: return xml
        val insertPos = if (xml[descRange.last - 1] == '/') descRange.last - 1 else descRange.last
        val prefix = if (insertPos > 0 && !xml[insertPos - 1].isWhitespace()) " " else ""
        return xml.substring(0, insertPos) +
            "$prefix$tagName=\"$value\"" +
            xml.substring(insertPos)
    }

    private fun ensureNamespaceDeclaration(
        xml: String,
        attrName: String,
        namespaceUri: String,
    ): String {
        val declRegex = Regex("""\b${Regex.escape(attrName)}\s*=""")
        if (declRegex.containsMatchIn(xml)) return xml

        val descRange = findDescriptionTagRange(xml) ?: return xml
        val insertPos = if (xml[descRange.last - 1] == '/') descRange.last - 1 else descRange.last
        val prefix = if (insertPos > 0 && !xml[insertPos - 1].isWhitespace()) " " else ""
        return xml.substring(0, insertPos) +
            "$prefix$attrName=\"$namespaceUri\"" +
            xml.substring(insertPos)
    }

    /**
     * Finds the `[start..end]` inclusive character range of the first `<rdf:Description ...>` opening tag,
     * respecting quoted attribute values so `/` or `>` inside quotes are ignored.
     */
    private fun findDescriptionTagRange(xml: String): IntRange? {
        val start = xml.indexOf("<rdf:Description")
        if (start < 0) return null
        val afterName = start + "<rdf:Description".length
        if (afterName < xml.length) {
            val next = xml[afterName]
            if (!next.isWhitespace() && next != '>' && next != '/') return null
        }

        var quote: Char? = null
        var i = afterName
        while (i < xml.length) {
            val ch = xml[i]
            if (quote != null) {
                if (ch == quote) quote = null
            } else {
                when (ch) {
                    '"', '\'' -> quote = ch
                    '>' -> return start..i
                }
            }
            i++
        }
        return null
    }

    private fun createMinimalPacket(metadata: CullingMetadata): String = buildString {
        append("<?xpacket begin=\"\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n")
        append("<x:xmpmeta xmlns:x=\"").append(NS_X).append("\" x:xmptk=\"Iris\">\n")
        append("  <rdf:RDF xmlns:rdf=\"").append(NS_RDF).append("\">\n")
        append("    <rdf:Description rdf:about=\"\"\n")
        append("      xmlns:xmp=\"").append(NS_XMP).append("\"\n")
        append("      xmlns:digiKam=\"").append(NS_DIGIKAM).append("\"\n")
        append("      xmp:Rating=\"").append(metadata.rating).append("\"\n")
        append("      digiKam:PickLabel=\"").append(metadata.pick.xmpValue).append("\"/>\n")
        append("  </rdf:RDF>\n")
        append("</x:xmpmeta>\n")
        append("<?xpacket end=\"w\"?>\n")
    }
}
