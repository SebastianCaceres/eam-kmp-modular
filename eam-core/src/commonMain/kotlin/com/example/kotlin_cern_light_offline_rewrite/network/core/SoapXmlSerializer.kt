package com.example.kotlin_cern_light_offline_rewrite.network.core

import com.example.kotlin_cern_light_offline_rewrite.model.CustomFieldValue

/**
 * Multiplatform structured XML AST node for SOAP serialization and deserialization.
 * Replaces raw string-template XML concatenation and regex scraping across KMP targets.
 */
data class XmlNode(
    val name: String,
    val attributes: Map<String, String> = emptyMap(),
    val children: List<XmlNode> = emptyList(),
    val text: String? = null
) {
    val localName: String
        get() = name.substringAfter(':')

    fun attr(attrName: String): String? =
        attributes.entries.firstOrNull { it.key.equals(attrName, ignoreCase = true) }?.value

    fun child(vararg tagNames: String): XmlNode? {
        for (tag in tagNames) {
            val match = children.firstOrNull { it.localName.equals(tag, ignoreCase = true) }
            if (match != null) return match
        }
        return null
    }

    fun findFirst(vararg tagNames: String): XmlNode? {
        for (tag in tagNames) {
            val match = findFirstBySingleTag(tag)
            if (match != null) return match
        }
        return null
    }

    private fun findFirstBySingleTag(tagName: String): XmlNode? {
        if (localName.equals(tagName, ignoreCase = true)) return this
        for (child in children) {
            val found = child.findFirstBySingleTag(tagName)
            if (found != null) return found
        }
        return null
    }

    fun findAll(vararg tagNames: String): List<XmlNode> {
        val result = mutableListOf<XmlNode>()
        collectAll(tagNames, result)
        return result
    }

    private fun collectAll(tagNames: Array<out String>, out: MutableList<XmlNode>) {
        if (tagNames.any { localName.equals(it, ignoreCase = true) }) {
            out.add(this)
        }
        for (child in children) {
            child.collectAll(tagNames, out)
        }
    }

    fun findText(vararg tagNames: String): String? {
        for (tag in tagNames) {
            val match = findFirstNonBlankText(tag)
            if (match != null) return match
        }
        return null
    }

    private fun findFirstNonBlankText(tagName: String): String? {
        if (localName.equals(tagName, ignoreCase = true) && children.isEmpty()) {
            val trimmed = text?.trim()
            if (!trimmed.isNullOrEmpty()) return trimmed
        }
        for (child in children) {
            val found = child.findFirstNonBlankText(tagName)
            if (found != null) return found
        }
        return null
    }

    fun toXmlString(indent: String = ""): String {
        val attrStr = if (attributes.isEmpty()) {
            ""
        } else {
            attributes.entries.joinToString("") { (k, v) ->
                " $k=\"${escapeXml(v)}\""
            }
        }
        if (children.isEmpty() && text == null) {
            return "$indent<$name$attrStr/>"
        }
        if (children.isEmpty()) {
            return "$indent<$name$attrStr>${escapeXml(text.orEmpty())}</$name>"
        }
        val childIndent = "$indent   "
        val body = children.joinToString("\n") { it.toXmlString(childIndent) }
        return "$indent<$name$attrStr>\n$body\n$indent</$name>"
    }

    companion object {
        fun escapeXml(value: String): String =
            value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;")

        fun unescapeXml(value: String): String {
            if (!value.contains('&')) return value
            val sb = StringBuilder(value.length)
            var i = 0
            while (i < value.length) {
                val ch = value[i]
                if (ch == '&') {
                    val semi = value.indexOf(';', i + 1)
                    if (semi > i + 1 && semi - i <= 12) {
                        val entity = value.substring(i + 1, semi)
                        val decoded = when {
                            entity == "amp" -> "&"
                            entity == "lt" -> "<"
                            entity == "gt" -> ">"
                            entity == "quot" -> "\""
                            entity == "apos" -> "'"
                            entity.startsWith("#x") || entity.startsWith("#X") ->
                                entity.substring(2).toIntOrNull(16)?.toChar()?.toString()
                            entity.startsWith("#") ->
                                entity.substring(1).toIntOrNull()?.toChar()?.toString()
                            else -> null
                        }
                        if (decoded != null) {
                            sb.append(decoded)
                            i = semi + 1
                            continue
                        }
                    }
                }
                sb.append(ch)
                i++
            }
            return sb.toString()
        }

        fun parse(xml: String): XmlNode? = parseAll(xml).firstOrNull()

        fun parseAll(xml: String): List<XmlNode> {
            val parser = SimpleXmlParser(xml)
            return parser.parseNodes()
        }

        fun parseNamespaces(namespacesAttrString: String): Map<String, String> {
            val map = linkedMapOf<String, String>()
            val parser = SimpleXmlParser("<root $namespacesAttrString/>")
            parser.parseNodes().firstOrNull()?.attributes?.forEach { (k, v) ->
                if (k == "xmlns" || k.startsWith("xmlns:")) {
                    map[k] = v
                }
            }
            return map
        }
    }
}

private class SimpleXmlParser(private val input: String) {
    private var pos = 0

    fun parseNodes(): List<XmlNode> {
        val nodes = mutableListOf<XmlNode>()
        while (pos < input.length) {
            skipWhitespaceAndMisc()
            if (pos >= input.length || input[pos] != '<') break
            if (input.startsWith("</", pos)) break
            val node = parseElement() ?: break
            nodes.add(node)
        }
        return nodes
    }

    private fun skipWhitespaceAndMisc() {
        while (pos < input.length) {
            when {
                input[pos] == '\uFEFF' || input[pos].isWhitespace() -> pos++
                input.startsWith("<?", pos) -> {
                    val end = input.indexOf("?>", pos + 2)
                    pos = if (end >= 0) end + 2 else input.length
                }
                input.startsWith("<!--", pos) -> {
                    val end = input.indexOf("-->", pos + 4)
                    pos = if (end >= 0) end + 3 else input.length
                }
                input.startsWith("<!DOCTYPE", pos, ignoreCase = true) -> {
                    val end = input.indexOf('>', pos + 9)
                    pos = if (end >= 0) end + 1 else input.length
                }
                else -> return
            }
        }
    }

    private fun parseElement(): XmlNode? {
        if (pos >= input.length || input[pos] != '<') return null
        pos++ // skip '<'
        val nameStart = pos
        while (pos < input.length && !input[pos].isWhitespace() && input[pos] != '>' && input[pos] != '/') {
            pos++
        }
        val tagName = input.substring(nameStart, pos).trim()
        if (tagName.isEmpty()) return null

        val attrs = linkedMapOf<String, String>()
        var selfClosing = false

        while (pos < input.length) {
            while (pos < input.length && input[pos].isWhitespace()) pos++
            if (pos >= input.length) break
            if (input.startsWith("/>", pos)) {
                pos += 2
                selfClosing = true
                break
            }
            if (input[pos] == '>') {
                pos++
                break
            }
            val attrNameStart = pos
            while (pos < input.length && input[pos] != '=' && !input[pos].isWhitespace() && input[pos] != '>' && input[pos] != '/') {
                pos++
            }
            val attrName = input.substring(attrNameStart, pos).trim()
            while (pos < input.length && input[pos].isWhitespace()) pos++
            var attrValue = ""
            if (pos < input.length && input[pos] == '=') {
                pos++
                while (pos < input.length && input[pos].isWhitespace()) pos++
                if (pos < input.length && (input[pos] == '"' || input[pos] == '\'')) {
                    val quote = input[pos]
                    pos++
                    val valStart = pos
                    while (pos < input.length && input[pos] != quote) pos++
                    attrValue = XmlNode.unescapeXml(input.substring(valStart, pos))
                    if (pos < input.length && input[pos] == quote) pos++
                } else {
                    val valStart = pos
                    while (pos < input.length && !input[pos].isWhitespace() && input[pos] != '>' && input[pos] != '/') pos++
                    attrValue = XmlNode.unescapeXml(input.substring(valStart, pos))
                }
            }
            if (attrName.isNotEmpty()) {
                attrs[attrName] = attrValue
            }
        }

        if (selfClosing) {
            return XmlNode(name = tagName, attributes = attrs)
        }

        val children = mutableListOf<XmlNode>()
        val textBuffer = StringBuilder()

        while (pos < input.length) {
            if (input.startsWith("</", pos)) {
                val closeEnd = input.indexOf('>', pos + 2)
                pos = if (closeEnd >= 0) closeEnd + 1 else input.length
                break
            }
            if (input.startsWith("<![CDATA[", pos)) {
                val cdataEnd = input.indexOf("]]>", pos + 9)
                if (cdataEnd >= 0) {
                    textBuffer.append(input.substring(pos + 9, cdataEnd))
                    pos = cdataEnd + 3
                } else {
                    textBuffer.append(input.substring(pos + 9))
                    pos = input.length
                }
                continue
            }
            if (input.startsWith("<!--", pos)) {
                val commentEnd = input.indexOf("-->", pos + 4)
                pos = if (commentEnd >= 0) commentEnd + 3 else input.length
                continue
            }
            if (input.startsWith("<?", pos)) {
                val piEnd = input.indexOf("?>", pos + 2)
                pos = if (piEnd >= 0) piEnd + 2 else input.length
                continue
            }
            if (input[pos] == '<') {
                val child = parseElement()
                if (child != null) children.add(child) else pos++
            } else {
                val textStart = pos
                while (pos < input.length && input[pos] != '<') pos++
                textBuffer.append(input.substring(textStart, pos))
            }
        }

        val textValue = if (children.isEmpty()) {
            val decoded = XmlNode.unescapeXml(textBuffer.toString()).trim()
            decoded.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        return XmlNode(name = tagName, attributes = attrs, children = children, text = textValue)
    }
}

class XmlNodeBuilder(
    private val name: String
) {
    private val attributes = linkedMapOf<String, String>()
    private val children = mutableListOf<XmlNode>()
    private var text: String? = null

    fun attr(key: String, value: String?) {
        if (value != null) attributes[key] = value
    }

    fun attrs(vararg pairs: Pair<String, String>) {
        pairs.forEach { (k, v) -> attributes[k] = v }
    }

    fun attrs(map: Map<String, String>) {
        attributes.putAll(map)
    }

    fun text(value: String?) {
        text = value
    }

    fun child(name: String, value: String?) {
        if (value != null) {
            children.add(XmlNode(name = name, text = value))
        }
    }

    fun child(name: String, value: String?, vararg attrs: Pair<String, String>) {
        if (value != null) {
            children.add(XmlNode(name = name, attributes = attrs.toMap(), text = value))
        }
    }

    fun element(name: String, vararg attrs: Pair<String, String>, block: XmlNodeBuilder.() -> Unit = {}) {
        children.add(xmlNode(name, *attrs, block = block))
    }

    fun add(node: XmlNode?) {
        if (node != null) children.add(node)
    }

    fun addAll(nodes: List<XmlNode>) {
        children.addAll(nodes)
    }

    fun build(): XmlNode = XmlNode(name = name, attributes = attributes, children = children, text = text)
}

fun xmlNode(
    name: String,
    vararg attrs: Pair<String, String>,
    block: XmlNodeBuilder.() -> Unit = {}
): XmlNode {
    val builder = XmlNodeBuilder(name)
    builder.attrs(*attrs)
    builder.block()
    return builder.build()
}

data class SoapSecurityTokenDto(
    val username: String,
    val password: String
)

data class SoapHeaderDto(
    val sessionId: String? = null,
    val security: SoapSecurityTokenDto? = null,
    val organization: String = "",
    val tenant: String = "",
    val sessionScenario: String = "terminate",
    val messageConfigItems: Map<String, String> = mapOf("return_localized_result" to "false")
) {
    fun toHeaderChildren(): List<XmlNode> {
        val nodes = mutableListOf<XmlNode>()
        sessionId?.takeIf { it.isNotBlank() }?.let { sid ->
            nodes.add(xmlNode("hdr:Session") {
                // headers.xsd has unqualified elementFormDefault for sessionId
                child("sessionId", sid)
            })
        }
        security?.takeIf { it.password.isNotBlank() }?.let { sec ->
            nodes.add(xmlNode("wsse:Security") {
                element("wsse:UsernameToken") {
                    child("wsse:Username", sec.username)
                    child("wsse:Password", sec.password)
                }
            })
        }
        organization.takeIf { it.isNotBlank() }?.let { org ->
            nodes.add(xmlNode("hdr:Organization") { text(org) })
        }
        tenant.takeIf { it.isNotBlank() }?.let { t ->
            nodes.add(xmlNode("hdr:Tenant") { text(t) })
        }
        nodes.add(xmlNode("hdr:SessionScenario") { text(sessionScenario) })
        if (messageConfigItems.isNotEmpty()) {
            nodes.add(xmlNode("hdr:MessageConfig") {
                messageConfigItems.forEach { (k, v) ->
                    element("hdr:configItem", "name" to k) { text(v) }
                }
            })
        }
        return nodes
    }
}

data class GridFilterParamDto(
    val aliasName: String,
    val value: String,
    val operator: String = "CONTAINS",
    val seqNum: Int = 0,
    val joiner: String = "AND"
)

data class GridLovParamDto(
    val aliasName: String,
    val value: String,
    val type: String = "VARCHAR"
)

object SoapXmlSerializer {
    fun buildSoapEnvelope(
        namespaces: Map<String, String>,
        bodyNodes: List<XmlNode>,
        header: SoapHeaderDto
    ): String {
        val canonicalBodyNodes = bodyNodes
        val envelope = xmlNode("soapenv:Envelope") {
            attr("xmlns:soapenv", "http://schemas.xmlsoap.org/soap/envelope/")
            attr("xmlns:wsse", "http://schemas.xmlsoap.org/ws/2002/04/secext")
            attr("xmlns:hdr", "http://schemas.datastream.net/MP_functions")
            attrs(namespaces)
            element("soapenv:Header") {
                addAll(header.toHeaderChildren())
            }
            element("soapenv:Body") {
                addAll(canonicalBodyNodes)
            }
        }
        return envelope.toXmlString()
    }

    fun buildCustomFieldsNode(
        customFields: List<CustomFieldValue>,
        entity: String,
        classCode: String
    ): XmlNode? {
        if (customFields.isEmpty()) return null
        return xmlNode("dsf:USERDEFINEDAREA") {
            customFields.forEachIndexed { idx, cf ->
                val type = cf.type.uppercase().ifBlank { "CHAR" }
                element(
                    "dsf:CUSTOMFIELD",
                    "index" to (idx + 1).toString(),
                    "entity" to entity,
                    "type" to type,
                    "changed" to "true"
                ) {
                    child("dsf:PROPERTYCODE", cf.code)
                    child("dsf:PROPERTYLABEL", cf.label.ifBlank { cf.code })
                    element("dsf:CLASSID") {
                        child("dsf:CLASSCODE", classCode)
                        element("dsf:ORGANIZATIONID") {
                            child("dsf:ORGANIZATIONCODE", "*")
                        }
                    }
                    when (type) {
                        "NUM" -> element("dsf:NUMBERFIELD", "qualifier" to "OTHER") {
                            child("of:VALUE", cf.value.trim().ifBlank { "0" })
                            child("of:NUMOFDEC", "0")
                            child("of:SIGN", "+")
                            child("of:UOM", cf.uom ?: "default")
                        }
                        "CODE" -> element("dsf:CODEDESCFIELD") {
                            child("dsf:CODEVALUE", cf.value)
                        }
                        else -> child("dsf:TEXTFIELD", cf.value)
                    }
                }
            }
        }
    }

    fun buildUserDefinedFieldsNode(
        udfs: Map<String, String>,
        entityNamespacePrefix: String = "dse"
    ): XmlNode? {
        val fieldNodes = udfs.entries.mapNotNull { (rawName, rawVal) ->
            val cleanName = rawName.trim().uppercase()
            if (!cleanName.startsWith("UDF") || rawVal.isBlank()) return@mapNotNull null
            when {
                cleanName.startsWith("UDFNUM") -> xmlNode("dsf:$cleanName", "qualifier" to "OTHER") {
                    child("of:VALUE", rawVal)
                    child("of:NUMOFDEC", "0")
                    child("of:SIGN", "+")
                    child("of:UOM", "default")
                }
                cleanName.startsWith("UDFDATE") -> {
                    val parts = rawVal.take(10).split("-")
                    if (parts.size == 3) {
                        xmlNode("dsf:$cleanName", "qualifier" to "OTHER") {
                            child("of:YEAR", parts[0])
                            child("of:MONTH", parts[1])
                            child("of:DAY", parts[2])
                            child("of:HOUR", "0")
                            child("of:MINUTE", "0")
                            child("of:SECOND", "0")
                        }
                    } else null
                }
                else -> xmlNode("dsf:$cleanName") { text(rawVal) }
            }
        }
        if (fieldNodes.isEmpty()) return null
        return xmlNode("$entityNamespacePrefix:UserDefinedFields") {
            addAll(fieldNodes)
        }
    }
}
