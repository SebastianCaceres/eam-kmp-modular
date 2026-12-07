package com.example.kotlin_cern_light_offline_rewrite.network.services

import com.example.kotlin_cern_light_offline_rewrite.model.CustomFieldValue
import com.example.kotlin_cern_light_offline_rewrite.model.EntityComment
import com.example.kotlin_cern_light_offline_rewrite.model.GlobalSearchResult
import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.ScreenPermission
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toAddCommentRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toGetCommentsRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toGetCustomFieldsRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toGridHeaderDataRequest
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamSoapTransport
import com.example.kotlin_cern_light_offline_rewrite.network.core.XmlNode
import com.example.kotlin_cern_light_offline_rewrite.model.LookupOption

/**
 * Client for Infor EAM Grid Engine (MP0118_GetGridHeaderData_001), Custom Fields (MP9501),
 * Comments (MP0108/MP0109), Lists of Values (LOVs), and Screen Security Permissions.
 */
class GridEngineClient(
    val transport: EamSoapTransport
) {
    fun buildGridRequestSoapEnvelope(
        context: InforContext,
        gridName: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap(),
        gridType: String = "LIST",
        userFunctionName: String? = null
    ): String {
        val function = toGridHeaderDataRequest(
            context = context,
            gridName = gridName,
            cursorPosition = cursorPosition,
            rowCount = rowCount,
            filters = filters,
            gridType = gridType,
            userFunctionName = userFunctionName
        )
        return transport.buildSoapEnvelope(function)
    }

    fun buildGridRequestSoapEnvelope(
        gridName: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap(),
        gridType: String = "LIST",
        userFunctionName: String? = null
    ): String = buildGridRequestSoapEnvelope(
        transport.currentContext(),
        gridName,
        cursorPosition,
        rowCount,
        filters,
        gridType,
        userFunctionName
    )

    suspend fun fetchGenericGrid(
        context: InforContext,
        gridName: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap(),
        gridType: String = "LIST",
        userFunctionName: String? = null
    ): List<Map<String, String>> {
        return try {
            val envelope = buildGridRequestSoapEnvelope(
                context = context,
                gridName = gridName,
                cursorPosition = cursorPosition,
                rowCount = rowCount,
                filters = filters,
                gridType = gridType,
                userFunctionName = userFunctionName
            )
            val xml = transport.postSoap(soapAction = "MP0118_GetGridHeaderData_001", xmlBody = envelope) ?: return emptyList()
            parseSoapGridXml(xml)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchGenericGrid(
        gridName: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap(),
        gridType: String = "LIST",
        userFunctionName: String? = null
    ): List<Map<String, String>> = fetchGenericGrid(
        transport.currentContext(),
        gridName,
        cursorPosition,
        rowCount,
        filters,
        gridType,
        userFunctionName
    )

    suspend fun fetchGenericGridWithHeaders(
        context: InforContext,
        gridName: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap(),
        gridType: String = "LIST",
        userFunctionName: String? = null
    ): Pair<List<Map<String, String>>, List<String>> {
        return try {
            val envelope = buildGridRequestSoapEnvelope(
                context = context,
                gridName = gridName,
                cursorPosition = cursorPosition,
                rowCount = rowCount,
                filters = filters,
                gridType = gridType,
                userFunctionName = userFunctionName
            )
            val xml = transport.postSoap(soapAction = "MP0118_GetGridHeaderData_001", xmlBody = envelope)
                ?: return emptyList<Map<String, String>>() to emptyList()
            val roots = XmlNode.parseAll(xml)
            val headers = mutableListOf<String>()
            for (root in roots) {
                for (fieldNode in root.findAll("FIELD")) {
                    val name = fieldNode.attr("name")?.lowercase()?.takeIf { it.isNotBlank() }
                        ?: fieldNode.attr("label")?.lowercase()?.takeIf { it.isNotBlank() }
                    if (name != null && name !in headers) {
                        headers.add(name)
                    }
                }
            }
            parseSoapGridXml(xml) to headers
        } catch (_: Exception) {
            emptyList<Map<String, String>>() to emptyList()
        }
    }

    suspend fun fetchGenericGridWithHeaders(
        gridName: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap(),
        gridType: String = "LIST",
        userFunctionName: String? = null
    ): Pair<List<Map<String, String>>, List<String>> = fetchGenericGridWithHeaders(
        transport.currentContext(),
        gridName,
        cursorPosition,
        rowCount,
        filters,
        gridType,
        userFunctionName
    )

    /**
     * Multiplatform XML parser for MP0118_GetGridHeaderData_001_Result payloads.
     * Extracts FIELD alias definitions and maps each ROW/R <D n="..."> cell to a lowercase field map.
     */
    fun parseSoapGridXml(xml: String): List<Map<String, String>> {
        val roots = XmlNode.parseAll(xml)
        val colByAlias = mutableMapOf<String, String>()
        var sequentialAlias = 1
        for (root in roots) {
            for (fieldNode in root.findAll("FIELD")) {
                val name = fieldNode.attr("name")?.lowercase()?.takeIf { it.isNotBlank() }
                    ?: fieldNode.attr("label")?.lowercase()?.takeIf { it.isNotBlank() }
                    ?: continue
                val alias = fieldNode.attr("aliasnum")?.takeIf { it.isNotBlank() }
                    ?: sequentialAlias.toString()
                colByAlias[alias] = name
                sequentialAlias++
            }
        }

        val rows = mutableListOf<Map<String, String>>()
        for (root in roots) {
            for (rowNode in root.findAll("ROW", "R")) {
                val rowMap = mutableMapOf<String, String>()
                var cellSeq = 1
                for (cellNode in rowNode.findAll("D")) {
                    val nAttr = cellNode.attr("n")?.takeIf { it.isNotBlank() } ?: cellSeq.toString()
                    val colName = colByAlias[nAttr] ?: "col_$nAttr"
                    rowMap[colName] = cellNode.text?.trim().orEmpty()
                    cellSeq++
                }
                if (rowMap.isNotEmpty()) {
                    rows.add(rowMap)
                }
            }
        }
        return rows
    }

    private fun firstNonBlank(map: Map<String, String>, explicitKey: String?, vararg keys: String): String? {
        explicitKey?.trim()?.takeIf { it.isNotEmpty() }?.lowercase()?.let { key ->
            map[key]?.takeIf { it.isNotBlank() }?.let { return it }
        }
        for (key in keys) {
            map[key]?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    suspend fun fetchLookupOptions(
        context: InforContext,
        gridName: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap(),
        gridType: String = "LOV",
        userFunctionName: String? = null,
        codeField: String? = null,
        descField: String? = null,
        extraField: String? = null
    ): List<LookupOption> {
        val rows = fetchGenericGrid(
            context = context,
            gridName = gridName,
            cursorPosition = cursorPosition,
            rowCount = rowCount,
            filters = filters,
            gridType = gridType,
            userFunctionName = userFunctionName
        )
        return rows.mapNotNull { map ->
            val code = firstNonBlank(
                map,
                codeField,
                "code",
                "standardwo",
                "category",
                "class",
                "trade",
                "priority",
                "typecode",
                "uomcode",
                "personcode",
                "storecode",
                "manufacturercode",
                "costcode",
                "commoditycode",
                "trackingtype",
                "findingcode",
                "task",
                "equipmentcode",
                "parentwo",
                "location",
                "responsibility",
                "workordernum",
                "equipmentno",
                "partcode",
                "usercode",
                "tostatus",
                "bincode",
                "lotcode",
                "department",
                "status",
                "type",
                "uom",
                "uom_code"
            ) ?: map.values.firstOrNull { it.isNotBlank() } ?: ""
            if (code.isBlank()) return@mapNotNull null

            val desc = firstNonBlank(
                map,
                descField,
                "des_text",
                "description",
                "categorydesc",
                "standardwodesc",
                "codedescription",
                "usercodedescription",
                "partdescription",
                "costcodedescription",
                "findingdesc",
                "tostatusdesc",
                "description_obj",
                "equipmentdesc",
                "mrc_desc",
                "cls_desc",
                "trd_desc",
                "uom_desc",
                "bindesc",
                "lotdesc"
            ) ?: code

            val extra = firstNonBlank(
                map,
                extraField,
                "extra",
                "categoryclass",
                "bis_store"
            ) ?: map["class"]?.takeIf { it.isNotBlank() && it != code }
                ?: map["department"]?.takeIf { it.isNotBlank() && it != code }
                ?: ""

            LookupOption(code = code, description = desc, extra = extra)
        }
    }

    suspend fun fetchLookupOptions(
        gridName: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap(),
        gridType: String = "LOV",
        userFunctionName: String? = null,
        codeField: String? = null,
        descField: String? = null,
        extraField: String? = null
    ): List<LookupOption> = fetchLookupOptions(
        transport.currentContext(),
        gridName,
        cursorPosition,
        rowCount,
        filters,
        gridType,
        userFunctionName,
        codeField,
        descField,
        extraField
    )

    suspend fun fetchLov(
        context: InforContext,
        lovGridName: String,
        extraParams: Map<String, String> = emptyMap(),
        userFunctionName: String? = null,
        codeField: String? = null,
        descField: String? = null,
        extraField: String? = null
    ): List<LookupOption> = fetchLookupOptions(
        context = context,
        gridName = lovGridName,
        filters = extraParams,
        gridType = "LOV",
        userFunctionName = userFunctionName,
        codeField = codeField,
        descField = descField,
        extraField = extraField
    )

    suspend fun fetchLov(
        lovGridName: String,
        extraParams: Map<String, String> = emptyMap(),
        userFunctionName: String? = null,
        codeField: String? = null,
        descField: String? = null,
        extraField: String? = null
    ): List<LookupOption> = fetchLov(
        transport.currentContext(),
        lovGridName,
        extraParams,
        userFunctionName,
        codeField,
        descField,
        extraField
    )

    suspend fun fetchCustomFields(context: InforContext, entity: String, classCode: String): List<CustomFieldValue> {
        val req = toGetCustomFieldsRequest(context, entity, classCode)
        val envelope = transport.buildSoapEnvelope(req)
        val xml = transport.postSoap(
            soapAction = "MP9501_GetCustomFields_001",
            xmlBody = envelope
        ) ?: return emptyList()
        return parseCustomFieldsXml(xml)
    }

    suspend fun fetchCustomFields(entity: String, classCode: String): List<CustomFieldValue> =
        fetchCustomFields(transport.currentContext(), entity, classCode)

    /**
     * Resolves @PREFIX into next zero-padded code using server grids.
     */
    suspend fun getNextAvailableCodeFromGrid(
        context: InforContext,
        prefixCode: String,
        gridName: String,
        codeField: String
    ): String? {
        if (!prefixCode.startsWith("@")) return prefixCode
        val prefix = prefixCode.substring(1)
        if (prefix.isBlank()) return null

        val rows = fetchGenericGrid(context, gridName, 1, 100, mapOf(codeField to prefix))
        val numericSuffixes = rows.mapNotNull { row ->
            val candidate = row[codeField.lowercase()] ?: row.values.firstOrNull { it.startsWith(prefix) }
            if (candidate != null && candidate.startsWith(prefix)) {
                val suffix = candidate.substring(prefix.length)
                if (suffix.isNotEmpty() && suffix.all { it.isDigit() }) {
                    suffix.toIntOrNull()?.let { it to suffix.length }
                } else null
            } else null
        }
        val highest = numericSuffixes.maxByOrNull { it.first } ?: return "${prefix}0001"
        val nextNum = highest.first + 1
        return prefix + nextNum.toString().padStart(highest.second, '0')
    }

    suspend fun getNextAvailableCodeFromGrid(
        prefixCode: String,
        gridName: String,
        codeField: String
    ): String? = getNextAvailableCodeFromGrid(transport.currentContext(), prefixCode, gridName, codeField)

    suspend fun searchMultiGridOnline(
        context: InforContext,
        keyword: String,
        entityTypes: List<String> = listOf("JOB", "A", "P", "S", "L", "PART"),
        rowCount: Int = 10
    ): List<GlobalSearchResult> {
        val results = mutableListOf<GlobalSearchResult>()
        if ("JOB" in entityTypes) {
            fetchGenericGrid(context, "WSJOBS", 1, rowCount, mapOf("workordernum" to keyword)).forEach { row ->
                row["workordernum"]?.let { code ->
                    results.add(GlobalSearchResult(code, row["description"].orEmpty(), "WORKORDER", row["status"]))
                }
            }
        }
        val equipGrids = listOf(
            Triple("A", "OSOBJA", "ASSET"),
            Triple("P", "OSOBJP", "POSITION"),
            Triple("S", "OSOBJS", "SYSTEM"),
            Triple("L", "OSOBJL", "LOCATION")
        )
        for ((flag, grid, targetType) in equipGrids) {
            if (flag in entityTypes && results.size < rowCount) {
                fetchGenericGrid(context, grid, 1, rowCount - results.size, mapOf("equipmentno" to keyword)).forEach { row ->
                    row["equipmentno"]?.let { code ->
                        results.add(GlobalSearchResult(code, row["equipmentdesc"].orEmpty(), targetType, row["status"]))
                    }
                }
            }
        }
        if ("PART" in entityTypes && results.size < rowCount) {
            fetchGenericGrid(context, "SSPART", 1, rowCount - results.size, mapOf("partcode" to keyword)).forEach { row ->
                row["partcode"]?.let { code ->
                    results.add(GlobalSearchResult(code, row["description"].orEmpty(), "PART", row["trackingtype"]))
                }
            }
        }
        return results
    }

    suspend fun searchMultiGridOnline(
        keyword: String,
        entityTypes: List<String> = listOf("JOB", "A", "P", "S", "L", "PART"),
        rowCount: Int = 10
    ): List<GlobalSearchResult> = searchMultiGridOnline(transport.currentContext(), keyword, entityTypes, rowCount)

    suspend fun searchSingleResultOnline(context: InforContext, keyword: String): GlobalSearchResult? {
        val q = keyword.trim()
        if (q.isBlank()) return null
        return searchMultiGridOnline(context, q, rowCount = 20)
            .firstOrNull { it.code.equals(q, ignoreCase = true) }
    }

    suspend fun searchSingleResultOnline(keyword: String): GlobalSearchResult? =
        searchSingleResultOnline(transport.currentContext(), keyword)

    suspend fun fetchUserScreenPermissions(context: InforContext, userGroup: String): Map<String, ScreenPermission> {
        val funcRows = fetchGenericGrid(context, "BSFUNC", 1, 1000)
        val functionsByCode = funcRows.mapNotNull { row ->
            val code = row["screencode"] ?: return@mapNotNull null
            code to row
        }.toMap()

        val faquRows = fetchGenericGrid(context, "BSUCOD_HDR", 1, 300, mapOf("entitycode" to "FAQU"))
        val startUpMap = faquRows.mapNotNull { row ->
            val desc = row["usercodedescription"] ?: return@mapNotNull null
            val sys = row["systemcode"] ?: return@mapNotNull null
            desc to sys
        }.toMap()

        val layoutRows = fetchGenericGrid(context, "BSMESP_HDR", 1, 2000, mapOf("usergroup" to userGroup))
        val permissions = linkedMapOf<String, ScreenPermission>()
        for (row in layoutRows) {
            val fnCode = row["functionname"] ?: continue
            val fnMeta = functionsByCode[fnCode]
            val parent = fnMeta?.get("parentscreencode") ?: fnCode
            val startupDesc = fnMeta?.get("startupmode_display")
            permissions[fnCode] = ScreenPermission(
                screenCode = fnCode,
                parentScreen = parent,
                screenDesc = row["screenname"] ?: fnMeta?.get("screendescription") ?: fnCode,
                readAllowed = row["queryallowed"].isTrueFlag(),
                creationAllowed = row["insertallowed"].isTrueFlag(),
                updateAllowed = row["updateallowed"].isTrueFlag(),
                deleteAllowed = row["deleteallowed"].isTrueFlag(),
                startupAction = startupDesc?.let { startUpMap[it] },
                entity = fnMeta?.get("systementity")
            )
        }
        return permissions
    }

    suspend fun fetchUserScreenPermissions(userGroup: String): Map<String, ScreenPermission> =
        fetchUserScreenPermissions(transport.currentContext(), userGroup)

    fun normalizeEamXpath(xpath: String?): String? {
        if (xpath != null && xpath.startsWith("EAMID_")) {
            val parts = xpath.split("_", limit = 3)
            if (parts.size == 3) {
                return parts[2].replace("_", ".").replace("ACTIVITYCODE.Content", "ACTIVITYCODE.value")
            }
        }
        return xpath
    }

    suspend fun addCommentSoap(context: InforContext, comment: EntityComment): Boolean {
        val req = comment.toAddCommentRequest(context)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoapSuccess(
            soapAction = "MP0109_AddComments_001",
            xmlBody = envelope
        )
    }

    suspend fun addCommentSoap(comment: EntityComment): Boolean =
        addCommentSoap(transport.currentContext(), comment)

    suspend fun fetchCommentsSoap(context: InforContext, entityType: String, entityCode: String): String? {
        val req = toGetCommentsRequest(context, entityType, entityCode)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoap(
            soapAction = "MP0108_GetComments_001",
            xmlBody = envelope
        )
    }

    suspend fun fetchCommentsSoap(entityType: String, entityCode: String): String? =
        fetchCommentsSoap(transport.currentContext(), entityType, entityCode)

    fun extractRootRecordId(xml: String, vararg elementNames: String): Long? =
        extractRootRecordIdFromNodes(XmlNode.parseAll(xml), *elementNames)

    fun extractRootRecordIdFromNodes(roots: List<XmlNode>, vararg elementNames: String): Long? {
        for (tag in elementNames) {
            for (root in roots) {
                val node = root.findFirst(tag) ?: continue
                val parsed = node.attr("recordid")?.trim()?.toLongOrNull()
                if (parsed != null) return parsed
            }
        }
        return null
    }

    fun parseCustomFieldsXml(xml: String): List<CustomFieldValue> =
        parseCustomFieldsFromNodes(XmlNode.parseAll(xml))

    fun parseCustomFieldsFromNodes(roots: List<XmlNode>): List<CustomFieldValue> {
        val result = mutableListOf<CustomFieldValue>()
        for (root in roots) {
            for (cfNode in root.findAll("CUSTOMFIELD")) {
                val propCode = cfNode.findText("PROPERTYCODE") ?: continue
                val propLabel = cfNode.findText("PROPERTYLABEL") ?: propCode
                val type = cfNode.attr("type")?.uppercase()?.takeIf { it.isNotBlank() } ?: "CHAR"
                val uom = cfNode.findText("UOM")
                val value = when (type) {
                    "NUM" -> cfNode.findFirst("NUMBERFIELD")?.findText("VALUE")
                        ?: cfNode.findText("TEXTFIELD") ?: ""
                    "CODE" -> cfNode.findText("CODEVALUE") ?: cfNode.findText("TEXTFIELD") ?: ""
                    "DATE", "DATI" -> {
                        val y = cfNode.findText("YEAR")
                        val m = cfNode.findText("MONTH")?.padStart(2, '0')
                        val d = cfNode.findText("DAY")?.padStart(2, '0')
                        if (y != null && m != null && d != null) "$y-$m-$d" else cfNode.findText("TEXTFIELD") ?: ""
                    }
                    else -> cfNode.findText("TEXTFIELD") ?: cfNode.findText("CODEVALUE") ?: ""
                }
                result.add(
                    CustomFieldValue(
                        code = propCode,
                        label = propLabel,
                        type = type,
                        value = value,
                        uom = uom
                    )
                )
            }
        }
        return result
    }

    fun parseUserDefinedFieldsXml(xml: String): Map<String, String> =
        parseUserDefinedFieldsFromNodes(XmlNode.parseAll(xml))

    fun parseUserDefinedFieldsFromNodes(roots: List<XmlNode>): Map<String, String> {
        val result = linkedMapOf<String, String>()
        for (root in roots) {
            for (container in root.findAll("UserDefinedFields")) {
                for (child in container.children) {
                    val tagLower = child.localName.lowercase()
                    if (!tagLower.startsWith("udf")) continue
                    val value = when {
                        tagLower.startsWith("udfnum") -> child.findText("VALUE") ?: child.text?.trim().orEmpty()
                        tagLower.startsWith("udfdate") -> {
                            val y = child.findText("YEAR")
                            val m = child.findText("MONTH")?.padStart(2, '0')
                            val d = child.findText("DAY")?.padStart(2, '0')
                            if (y != null && m != null && d != null) "$y-$m-$d" else child.text?.trim().orEmpty()
                        }
                        else -> child.text?.trim().orEmpty()
                    }
                    if (value.isNotBlank()) {
                        result[tagLower] = value
                    }
                }
            }
        }
        return result
    }

    private fun String?.isTrueFlag(): Boolean = when (this?.trim()?.lowercase()) {
        "+", "true", "yes", "y", "1" -> true
        else -> false
    }
}
