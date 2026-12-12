package dev.mtzapplier.editor

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** XML parsing shared by the theme files; refuses external entities. */
object Xml {
    class Invalid(message: String) : Exception(message)

    fun parse(xml: String): Element {
        val factory = DocumentBuilderFactory.newInstance()
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.isExpandEntityReferences = false }
        factory.isNamespaceAware = false
        val builder = factory.newDocumentBuilder()
        builder.setErrorHandler(null)
        return try {
            builder.parse(ByteArrayInputStream(xml.trim().toByteArray(Charsets.UTF_8))).documentElement
        } catch (e: Exception) {
            throw Invalid(e.message ?: "not well-formed XML")
        }
    }

    /** Null if [xml] is well-formed, else what's wrong with it. */
    fun problem(xml: String): String? = try {
        parse(xml); null
    } catch (e: Invalid) {
        e.message
    }

    fun children(e: Element): List<Element> {
        val out = ArrayList<Element>()
        val nodes = e.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.nodeType == Node.ELEMENT_NODE) out += n as Element
        }
        return out
    }

    fun attrs(e: Element): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val a = e.attributes
        for (i in 0 until a.length) out[a.item(i).nodeName] = a.item(i).nodeValue
        return out
    }

    fun escape(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    fun escapeAttr(s: String): String = escape(s).replace("\"", "&quot;")
}

/** One entry of a `theme_values.xml`: `<color name="status_bar_textColor">#ffffffff</color>`. */
data class ThemeValue(val type: String, val name: String, val value: String, val attrs: Map<String, String> = emptyMap())

/**
 * A component's `theme_values.xml`, which overrides the app's colors, sizes and flags. Dark
 * mode values live in the component's `nightmode/` folder.
 */
class ThemeValues(val items: MutableList<ThemeValue> = ArrayList(), private val rootName: String = ROOT) {
    operator fun get(type: String, name: String): String? = items.firstOrNull { it.type == type && it.name == name }?.value

    fun set(type: String, name: String, value: String?) {
        val i = items.indexOfFirst { it.type == type && it.name == name }
        when {
            value == null -> if (i >= 0) items.removeAt(i)
            i >= 0 -> items[i] = items[i].copy(value = value)
            else -> items += ThemeValue(type, name, value)
        }
    }

    fun toXml(): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<").append(rootName).append(">\n")
        for (v in items) {
            append("    <").append(v.type).append(" name=\"").append(Xml.escapeAttr(v.name)).append('"')
            for ((k, a) in v.attrs) append(' ').append(k).append("=\"").append(Xml.escapeAttr(a)).append('"')
            append('>').append(Xml.escape(v.value)).append("</").append(v.type).append(">\n")
        }
        append("</").append(rootName).append(">\n")
    }

    companion object {
        const val ROOT = "MIUI_Theme_Values"
        const val FILE = "theme_values.xml"

        fun path(component: String, dark: Boolean = false) =
            if (dark) "$component/nightmode/$FILE" else "$component/$FILE"

        /** Parses [xml]; null or broken XML gives empty values. */
        fun parse(xml: String?): ThemeValues {
            if (xml.isNullOrBlank()) return ThemeValues()
            val root = runCatching { Xml.parse(xml) }.getOrNull() ?: return ThemeValues()
            val items = Xml.children(root).mapNotNull { e ->
                val attrs = Xml.attrs(e)
                val name = attrs["name"] ?: return@mapNotNull null
                ThemeValue(e.tagName, name, e.textContent.trim(), attrs - "name")
            }
            return ThemeValues(items.toMutableList(), root.tagName)
        }
    }
}

/**
 * A theme's `description.xml`: title, designer, author, version, `uiVersion`, description and
 * their translations (`title_es_ES`…). Unknown fields are kept as they were.
 */
class ThemeDescription(val fields: MutableList<Pair<String, String>> = ArrayList()) {
    operator fun get(tag: String): String? = fields.firstOrNull { it.first == tag }?.second?.takeIf { it.isNotBlank() }

    operator fun set(tag: String, value: String?) {
        val i = fields.indexOfFirst { it.first == tag }
        val v = value?.trim()
        when {
            v.isNullOrEmpty() -> if (i >= 0) fields.removeAt(i)
            i >= 0 -> fields[i] = tag to v
            else -> fields += tag to v
        }
    }

    /** Translations: tags like `title_es_ES` and `description_fr_FR`, by locale. */
    fun translations(): Map<String, Pair<String?, String?>> {
        val locales = fields.mapNotNull { LOCALIZED.matchEntire(it.first)?.groupValues?.get(2) }.distinct()
        return locales.associateWith { get("title_$it") to get("description_$it") }
    }

    fun toXml(): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<MIUI-Theme>\n")
        for ((tag, value) in fields) append("    <").append(tag).append('>').append(Xml.escape(value)).append("</").append(tag).append(">\n")
        append("</MIUI-Theme>\n")
    }

    companion object {
        const val FILE = "description.xml"
        val LOCALIZED = Regex("^(title|description)_([a-z]{2}(?:_[A-Za-z]{2,4})?)$")

        fun parse(xml: String?): ThemeDescription {
            if (xml.isNullOrBlank()) return ThemeDescription()
            val root = runCatching { Xml.parse(xml) }.getOrNull() ?: return ThemeDescription()
            return ThemeDescription(Xml.children(root).map { it.tagName to it.textContent.trim() }.toMutableList())
        }

        fun new(title: String, author: String, uiVersion: String) = ThemeDescription().apply {
            this["title"] = title
            this["designer"] = author
            this["author"] = author
            this["version"] = "1.0"
            this["uiVersion"] = uiVersion
        }
    }
}
