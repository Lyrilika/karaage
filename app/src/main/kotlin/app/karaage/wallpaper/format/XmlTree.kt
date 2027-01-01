package app.karaage.wallpaper.format

import java.io.InputStream
import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

class XmlNode(val name: String, val attributes: Map<String, String>) {
    val children = ArrayList<XmlNode>()
    private val textBuilder = StringBuilder()
    val text: String get() = textBuilder.toString()

    fun attr(key: String): String? = attributes[key]
    fun child(name: String): XmlNode? = children.firstOrNull { it.name == name }
    internal fun appendText(chars: CharArray, start: Int, length: Int) {
        textBuilder.append(chars, start, length)
    }
}

object XmlTree {
    private const val MAX_NODES = 400_000
    private const val MAX_DEPTH = 256
    private const val MAX_TEXT = 64L * 1024 * 1024

    fun parse(stream: InputStream): XmlNode {
        val handler = Handler()
        val parser = SAXParserFactory.newInstance().newSAXParser()
        parser.xmlReader.apply {
            contentHandler = handler
            errorHandler = handler
            entityResolver = handler
            parse(InputSource(stream))
        }
        return handler.root ?: throw SAXException("Empty document")
    }

    private class Handler : DefaultHandler() {
        var root: XmlNode? = null
        private val stack = ArrayList<XmlNode>()
        private var nodes = 0
        private var text = 0L

        private fun count(length: Int) {
            text += length
            if (text > MAX_TEXT) throw SAXException("Document has too much text")
        }

        override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
            InputSource(StringReader(""))

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
            if (++nodes > MAX_NODES) throw SAXException("Document has too many elements")
            if (stack.size >= MAX_DEPTH) throw SAXException("Document is nested too deeply")
            val raw = qName?.takeIf { it.isNotEmpty() } ?: localName.orEmpty()
            val map = LinkedHashMap<String, String>(attributes.length)
            for (i in 0 until attributes.length) {
                val key = attributes.getQName(i).ifEmpty { attributes.getLocalName(i) }
                val value = attributes.getValue(i)
                count(value.length)
                map[key] = value
            }
            val node = XmlNode(raw.substringAfter(':'), map)
            stack.lastOrNull()?.children?.add(node) ?: run { root = node }
            stack.add(node)
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            count(length)
            stack.lastOrNull()?.appendText(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            stack.removeAt(stack.size - 1)
        }
    }
}

fun parseNumber(raw: String?): Double? {
    val text = raw?.trim()?.lowercase() ?: return null
    return when (text) {
        "inf", "+inf", "infinity", "+infinity" -> Double.POSITIVE_INFINITY
        "-inf", "-infinity" -> Double.NEGATIVE_INFINITY
        "true", "yes" -> 1.0
        "false", "no" -> 0.0
        else -> text.toDoubleOrNull()?.takeUnless { it.isNaN() }
    }
}
