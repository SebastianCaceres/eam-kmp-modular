package com.example.kotlin_cern_light_offline_rewrite.network.services

import com.example.kotlin_cern_light_offline_rewrite.model.CustomFieldValue
import com.example.kotlin_cern_light_offline_rewrite.model.Equipment
import com.example.kotlin_cern_light_offline_rewrite.model.EquipmentRevision
import com.example.kotlin_cern_light_offline_rewrite.model.EquipmentStructure
import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.Location
import com.example.kotlin_cern_light_offline_rewrite.model.PartUsageEntry
import com.example.kotlin_cern_light_offline_rewrite.model.Position
import com.example.kotlin_cern_light_offline_rewrite.model.SystemEntity
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.EquipmentWireAdapter
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.EquipmentWireAdapter.toEquipmentDomain
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.EquipmentWireAdapter.toEquipmentRevisionDomain
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.EquipmentWireAdapter.toLocationDomain
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.EquipmentWireAdapter.toPositionDomain
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.EquipmentWireAdapter.toSyncAssetRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.EquipmentWireAdapter.toSyncLocationRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.EquipmentWireAdapter.toSyncPositionRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.EquipmentWireAdapter.toSyncSystemRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.EquipmentWireAdapter.toSystemDomain
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamSoapTransport
import com.example.kotlin_cern_light_offline_rewrite.network.core.XmlNode

/**
 * Client for Infor EAM Equipment, Positions, Systems, Locations, and Hierarchy:
 * - Asset Equipment (MP0301-MP0303)
 * - Position Equipment (MP0306-MP0308)
 * - System Equipment (MP0311-MP0313)
 * - Locations (MP0317-MP0320)
 * - Hierarchy Structure (MP3057 / MP0356 / OCSTRU)
 * - Equipment Revisions (MP6218 / OSEQRV)
 * - Standard & Swapping Equipment Replacement Workflows
 */
class EquipmentClient(
    val transport: EamSoapTransport,
    val gridEngine: GridEngineClient = GridEngineClient(transport),
    val materialClient: MaterialClient = MaterialClient(transport, gridEngine)
) {
    private fun defaultOrg(context: InforContext): String =
        context.tenant?.takeIf { it.isNotBlank() }
            ?: context.organizationCode?.takeIf { it.isNotBlank() }
            ?: transport.tenant

    suspend fun fetchAssetDefaults(): Equipment? =
        fetchAssetDefaults(transport.currentContext())

    suspend fun fetchAssetDefaults(context: InforContext): Equipment? {
        val req = EquipmentWireAdapter.toGetEquipmentCategoryRequest(context)
        val envelope = transport.buildSoapEnvelope(req)
        val xml = transport.postSoap("MP0324_GetEquipmentCategory_001", envelope) ?: return null
        val root = XmlNode.parse(xml)
        return Equipment(
            code = "",
            description = "",
            organization = defaultOrg(context),
            status = "I",
            type = "A",
            equipmentClass = root?.findText("CLASSCODE"),
            category = root?.findText("CATEGORYCODE")
        )
    }

    suspend fun saveEquipment(eq: Equipment): Boolean =
        saveEquipment(transport.currentContext(), eq)

    suspend fun saveEquipment(context: InforContext, eq: Equipment): Boolean {
        return when (eq.type.uppercase()) {
            "P" -> savePositionInternal(
                context,
                Position(
                    code = eq.code,
                    description = eq.description,
                    location = eq.location,
                    department = eq.department,
                    status = eq.status,
                    organization = eq.organization,
                    classCode = eq.equipmentClass,
                    categoryCode = eq.category,
                    criticality = eq.criticality,
                    commissionDate = eq.commissionDate,
                    costRollUp = eq.costRollUp,
                    recordId = eq.recordId
                ),
                eq.customFields,
                eq.userDefinedFields
            )
            "S" -> saveSystemInternal(
                context,
                SystemEntity(
                    code = eq.code,
                    description = eq.description,
                    location = eq.location,
                    department = eq.department,
                    status = eq.status,
                    organization = eq.organization,
                    classCode = eq.equipmentClass,
                    categoryCode = eq.category,
                    criticality = eq.criticality,
                    commissionDate = eq.commissionDate,
                    recordId = eq.recordId
                ),
                eq.customFields,
                eq.userDefinedFields
            )
            "L" -> saveLocation(
                context,
                Location(
                    code = eq.code,
                    description = eq.description,
                    department = eq.department,
                    organization = eq.organization,
                    recordId = eq.recordId
                )
            )
            else -> saveAsset(context, eq)
        }
    }

    suspend fun saveAsset(eq: Equipment): Boolean =
        saveAsset(transport.currentContext(), eq)

    suspend fun saveAsset(context: InforContext, eq: Equipment): Boolean {
        val existing = if (eq.recordId == null) fetchAssetOnly(context, eq.code) else null
        val req = eq.toSyncAssetRequest(context, existing)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoap("MP0303_SyncAssetEquipment_001", envelope) != null
    }

    suspend fun savePosition(pos: Position): Boolean =
        savePosition(transport.currentContext(), pos)

    suspend fun savePosition(context: InforContext, pos: Position): Boolean =
        savePositionInternal(context, pos, emptyList(), emptyMap())

    private suspend fun savePositionInternal(
        context: InforContext,
        pos: Position,
        customFields: List<CustomFieldValue>,
        udfs: Map<String, String>
    ): Boolean {
        val existing = if (pos.recordId == null) fetchPosition(context, pos.code) else null
        val req = pos.toSyncPositionRequest(context, existing, customFields, udfs)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoap("MP0308_SyncPositionEquipment_001", envelope) != null
    }

    suspend fun saveSystem(sys: SystemEntity): Boolean =
        saveSystem(transport.currentContext(), sys)

    suspend fun saveSystem(context: InforContext, sys: SystemEntity): Boolean =
        saveSystemInternal(context, sys, emptyList(), emptyMap())

    private suspend fun saveSystemInternal(
        context: InforContext,
        sys: SystemEntity,
        customFields: List<CustomFieldValue>,
        udfs: Map<String, String>
    ): Boolean {
        val existing = if (sys.recordId == null) fetchSystem(context, sys.code) else null
        val req = sys.toSyncSystemRequest(context, existing, customFields, udfs)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoap("MP0313_SyncSystemEquipment_001", envelope) != null
    }

    suspend fun saveLocation(loc: Location): Boolean =
        saveLocation(transport.currentContext(), loc)

    suspend fun saveLocation(context: InforContext, loc: Location): Boolean {
        val existing = if (loc.recordId == null) fetchLocation(context, loc.code) else null
        val req = loc.toSyncLocationRequest(context, existing)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoap("MP0319_SyncLocation_001", envelope) != null
    }

    suspend fun saveEquipmentRevision(revision: EquipmentRevision): Boolean =
        saveEquipmentRevision(transport.currentContext(), revision)

    suspend fun saveEquipmentRevision(context: InforContext, revision: EquipmentRevision): Boolean {
        // BLOCKER (generated-sources gap): canonical MP6218_ImportEntityData_001 carries a
        // dse-EntityData:EntityData payload. The generated
        // net.datastream.schemas.mp_entities.entitydata_001.kt.EntityData only models the
        // EXPORT flavour (HeaderData + EntityDataAllType with Exim* containers) and has no
        // EQUIPMENTREVISIONS container, so the import payload cannot be built from
        // generated types. Loud failure instead of a hidden workaround.
        error(
            "BLOCKER: MP6218 import payload for EQUIPMENTREVISIONS '${revision.revisionCode}' " +
                "cannot be expressed with generated types: EntityData has no EQUIPMENTREVISIONS container."
        )
    }

    suspend fun attachEquipmentStructure(parentCode: String, childCode: String): Boolean =
        attachEquipmentStructure(transport.currentContext(), parentCode, childCode)

    suspend fun attachEquipmentStructure(
        context: InforContext,
        parentCode: String,
        childCode: String
    ): Boolean {
        val req = EquipmentWireAdapter.toAddEquipmentStructureRequest(context, parentCode, childCode)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoap("MP3057_AddEquipmentStructure_001", envelope) != null
    }

    suspend fun detachEquipmentStructure(parentCode: String, childCode: String): Boolean =
        detachEquipmentStructure(transport.currentContext(), parentCode, childCode)

    suspend fun detachEquipmentStructure(
        context: InforContext,
        parentCode: String,
        childCode: String
    ): Boolean {
        val req = EquipmentWireAdapter.toRemoveEquipmentFromStructureRequest(context, parentCode, childCode)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoap("MP0356_RemoveEquipmentFromStructure_001", envelope) != null
    }

    suspend fun fetchEquipmentStructureLinks(
        equipmentCode: String,
        asParent: Boolean = true
    ): List<EquipmentStructure> =
        fetchEquipmentStructureLinks(transport.currentContext(), equipmentCode, asParent)

    suspend fun fetchEquipmentStructureLinks(
        context: InforContext,
        equipmentCode: String,
        asParent: Boolean = true
    ): List<EquipmentStructure> {
        val filterField = if (asParent) "stc_parent" else "stc_child"
        return gridEngine.fetchGenericGrid("OCSTRU", 1, 200, mapOf(filterField to equipmentCode)).mapNotNull { row ->
            val parent = row["stc_parent"] ?: return@mapNotNull null
            val child = row["stc_child"] ?: return@mapNotNull null
            EquipmentStructure(
                parentCode = parent,
                childCode = child,
                childDescription = row["child_desc"] ?: child,
                childType = row["stc_childtype"] ?: "A",
                rollUpCost = (row["stc_rollup"] ?: "+").equals("+", ignoreCase = true) ||
                    row["stc_rollup"].equals("true", ignoreCase = true),
                dependent = (row["stc_rolldown"] ?: "-").equals("+", ignoreCase = true) ||
                    row["stc_rolldown"].equals("true", ignoreCase = true)
            )
        }
    }

    suspend fun replaceEquipmentStructure(
        oldEquipment: String,
        newEquipment: String,
        mode: String = "Standard",
        oldStatus: String = "D",
        newStatus: String = "I"
    ): Boolean = replaceEquipmentStructure(
        transport.currentContext(),
        oldEquipment,
        newEquipment,
        mode,
        oldStatus,
        newStatus
    )

    suspend fun replaceEquipmentStructure(
        context: InforContext,
        oldEquipment: String,
        newEquipment: String,
        mode: String = "Standard",
        oldStatus: String = "D",
        newStatus: String = "I"
    ): Boolean {
        val resolvedMode = mode.ifBlank { "Standard" }
        if (resolvedMode != "Standard" && resolvedMode != "Swapping") return false

        val org = defaultOrg(context)
        val oldEq = fetchEquipment(context, oldEquipment) ?: Equipment(code = oldEquipment, description = oldEquipment, organization = org)
        val newEq = fetchEquipment(context, newEquipment) ?: Equipment(code = newEquipment, description = newEquipment, organization = org)

        return if (resolvedMode == "Swapping") {
            val newChildren = fetchEquipmentStructureLinks(context, newEquipment, asParent = true)
            if (newChildren.isNotEmpty()) return false

            if (newEq.status != newStatus) {
                saveEquipment(context, newEq.copy(status = newStatus))
            }

            val oldChildren = fetchEquipmentStructureLinks(context, oldEquipment, asParent = true)
            val oldParents = fetchEquipmentStructureLinks(context, oldEquipment, asParent = false)
            val newParents = fetchEquipmentStructureLinks(context, newEquipment, asParent = false)

            oldChildren.forEach { detachEquipmentStructure(context, oldEquipment, it.childCode) }
            oldChildren.forEach { attachEquipmentStructure(context, newEquipment, it.childCode) }
            oldParents.forEach { detachEquipmentStructure(context, it.parentCode, oldEquipment) }
            newParents.forEach { detachEquipmentStructure(context, it.parentCode, newEquipment) }
            oldParents.forEach { attachEquipmentStructure(context, it.parentCode, newEquipment) }

            if (oldEq.status != oldStatus) {
                saveEquipment(context, oldEq.copy(status = oldStatus))
            }
            true
        } else {
            val oldParents = fetchEquipmentStructureLinks(context, oldEquipment, asParent = false)
            if (oldParents.isEmpty()) {
                val detached = detachEquipmentStructure(context, "", oldEquipment)
                if (!detached) return false
                return saveEquipment(context, newEq.copy(status = newStatus))
            }

            val newInStore = newEq.status == "C"
            if (!newInStore && newEq.status != newStatus) {
                saveEquipment(context, newEq.copy(status = newStatus))
            }

            oldParents.forEach { detachEquipmentStructure(context, it.parentCode, oldEquipment) }

            if (newInStore) {
                val issued = materialClient.submitPartUsage(
                    PartUsageEntry(
                        id = "REP-${oldEquipment}-${newEquipment}",
                        workOrderCode = "",
                        transactionType = "ISSUE",
                        partCode = newEq.code,
                        assetCode = newEq.code,
                        quantity = 1.0
                    )
                )
                if (!issued) {
                    oldParents.forEach { attachEquipmentStructure(context, it.parentCode, oldEquipment) }
                    return false
                }
            } else {
                val newParents = fetchEquipmentStructureLinks(context, newEquipment, asParent = false)
                newParents.forEach { detachEquipmentStructure(context, it.parentCode, newEquipment) }
                oldParents.forEach { attachEquipmentStructure(context, it.parentCode, newEquipment) }
            }

            if (oldEq.status != oldStatus) {
                saveEquipment(context, oldEq.copy(status = oldStatus))
            }
            true
        }
    }

    suspend fun fetchEquipmentGrid(
        gridName: String = "OSOBJA",
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<Equipment> =
        fetchEquipmentGrid(transport.currentContext(), gridName, cursorPosition, rowCount, filters)

    suspend fun fetchEquipmentGrid(
        context: InforContext,
        gridName: String = "OSOBJA",
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<Equipment> {
        val org = defaultOrg(context)
        return gridEngine.fetchGenericGrid(gridName, cursorPosition, rowCount, filters).map { it.toEquipmentDomain(org) }
    }

    suspend fun fetchAssetOnly(code: String): Equipment? =
        fetchAssetOnly(transport.currentContext(), code)

    suspend fun fetchAssetOnly(context: InforContext, code: String): Equipment? {
        val req = EquipmentWireAdapter.toGetAssetRequest(context, code)
        val envelope = transport.buildSoapEnvelope(req)
        val xml = transport.postSoap("MP0302_GetAssetEquipment_001", envelope) ?: return null
        return mapSoapXmlToEquipment(context, xml, fallbackCode = code, defaultType = "A")
    }

    suspend fun fetchPosition(code: String): Position? =
        fetchPosition(transport.currentContext(), code)

    suspend fun fetchPosition(context: InforContext, code: String): Position? {
        val req = EquipmentWireAdapter.toGetPositionRequest(context, code)
        val envelope = transport.buildSoapEnvelope(req)
        val xml = transport.postSoap("MP0307_GetPositionEquipment_001", envelope) ?: return null
        val root = XmlNode.parse(xml)
        return Position(
            code = root?.findText("EQUIPMENTCODE") ?: code,
            description = root?.findText("DESCRIPTION") ?: "",
            location = root?.findText("LOCATIONCODE"),
            department = root?.findText("DEPARTMENTCODE"),
            status = root?.findText("STATUS", "STATUSCODE") ?: "I",
            organization = root?.findText("ORGANIZATIONCODE", "ORGANIZATIONID") ?: defaultOrg(context),
            classCode = root?.findText("CLASSCODE"),
            categoryCode = root?.findText("CATEGORYCODE"),
            recordId = gridEngine.extractRootRecordId(xml, "PositionEquipment")
        )
    }

    suspend fun fetchSystem(code: String): SystemEntity? =
        fetchSystem(transport.currentContext(), code)

    suspend fun fetchSystem(context: InforContext, code: String): SystemEntity? {
        val req = EquipmentWireAdapter.toGetSystemRequest(context, code)
        val envelope = transport.buildSoapEnvelope(req)
        val xml = transport.postSoap("MP0312_GetSystemEquipment_001", envelope) ?: return null
        val root = XmlNode.parse(xml)
        return SystemEntity(
            code = root?.findText("EQUIPMENTCODE") ?: code,
            description = root?.findText("DESCRIPTION") ?: "",
            location = root?.findText("LOCATIONCODE"),
            department = root?.findText("DEPARTMENTCODE"),
            status = root?.findText("STATUS", "STATUSCODE") ?: "I",
            organization = root?.findText("ORGANIZATIONCODE", "ORGANIZATIONID") ?: defaultOrg(context),
            classCode = root?.findText("CLASSCODE"),
            categoryCode = root?.findText("CATEGORYCODE"),
            recordId = gridEngine.extractRootRecordId(xml, "SystemEquipment")
        )
    }

    suspend fun fetchLocation(code: String): Location? =
        fetchLocation(transport.currentContext(), code)

    suspend fun fetchLocation(context: InforContext, code: String): Location? {
        val req = EquipmentWireAdapter.toGetLocationRequest(context, code)
        val envelope = transport.buildSoapEnvelope(req)
        val xml = transport.postSoap("MP0318_GetLocation_001", envelope) ?: return null
        val root = XmlNode.parse(xml)
        val parentCode = root?.findFirst("ParentLocationID")?.findText("LOCATIONCODE")
        return Location(
            code = root?.findText("LOCATIONCODE") ?: code,
            description = root?.findText("DESCRIPTION") ?: "",
            parentLocation = parentCode,
            department = root?.findText("DEPARTMENTCODE"),
            organization = root?.findText("ORGANIZATIONCODE", "ORGANIZATIONID") ?: defaultOrg(context),
            recordId = gridEngine.extractRootRecordId(xml, "Location")
        )
    }

    suspend fun fetchEquipment(code: String, typeHint: String? = null): Equipment? =
        fetchEquipment(transport.currentContext(), code, typeHint)

    suspend fun fetchEquipment(context: InforContext, code: String, typeHint: String? = null): Equipment? {
        return when (typeHint?.uppercase()) {
            "A" -> fetchAssetOnly(context, code)
            "P" -> fetchPosition(context, code)?.toEquipment()
            "S" -> fetchSystem(context, code)?.toEquipment()
            "L" -> fetchLocation(context, code)?.toEquipment()
            else -> fetchAssetOnly(context, code)
                ?: fetchPosition(context, code)?.toEquipment()
                ?: fetchSystem(context, code)?.toEquipment()
                ?: fetchLocation(context, code)?.toEquipment()
        }
    }

    private fun Position.toEquipment(): Equipment = Equipment(
        code = code,
        description = description,
        organization = organization,
        status = status,
        type = "P",
        equipmentClass = classCode,
        category = categoryCode,
        department = department,
        location = location,
        recordId = recordId
    )

    private fun SystemEntity.toEquipment(): Equipment = Equipment(
        code = code,
        description = description,
        organization = organization,
        status = status,
        type = "S",
        equipmentClass = classCode,
        category = categoryCode,
        department = department,
        location = location,
        recordId = recordId
    )

    private fun Location.toEquipment(): Equipment = Equipment(
        code = code,
        description = description,
        organization = organization,
        status = "I",
        type = "L",
        department = department,
        location = parentLocation,
        recordId = recordId
    )

    suspend fun fetchPositions(cursorPosition: Int = 1, rowCount: Int = 100, filters: Map<String, String> = emptyMap()): List<Position> =
        fetchPositions(transport.currentContext(), cursorPosition, rowCount, filters)

    suspend fun fetchPositions(
        context: InforContext,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<Position> {
        val org = defaultOrg(context)
        return gridEngine.fetchGenericGrid("OSOBJP", cursorPosition, rowCount, filters).map { it.toPositionDomain(org) }
    }

    suspend fun fetchSystems(cursorPosition: Int = 1, rowCount: Int = 100, filters: Map<String, String> = emptyMap()): List<SystemEntity> =
        fetchSystems(transport.currentContext(), cursorPosition, rowCount, filters)

    suspend fun fetchSystems(
        context: InforContext,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<SystemEntity> {
        val org = defaultOrg(context)
        return gridEngine.fetchGenericGrid("OSOBJS", cursorPosition, rowCount, filters).map { it.toSystemDomain(org) }
    }

    suspend fun fetchLocations(cursorPosition: Int = 1, rowCount: Int = 100, filters: Map<String, String> = emptyMap()): List<Location> =
        fetchLocations(transport.currentContext(), cursorPosition, rowCount, filters)

    suspend fun fetchLocations(
        context: InforContext,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<Location> {
        val org = defaultOrg(context)
        return gridEngine.fetchGenericGrid("OSOBJL", cursorPosition, rowCount, filters).map { it.toLocationDomain(org) }
    }

    suspend fun fetchEquipmentRevisions(equipmentCode: String? = null): List<EquipmentRevision> =
        fetchEquipmentRevisions(transport.currentContext(), equipmentCode)

    suspend fun fetchEquipmentRevisions(
        context: InforContext,
        equipmentCode: String? = null
    ): List<EquipmentRevision> {
        val filters = if (!equipmentCode.isNullOrBlank()) mapOf("equipment" to equipmentCode) else emptyMap()
        val org = defaultOrg(context)
        return gridEngine.fetchGenericGrid("OSEQRV", 1, 100, filters).map {
            it.toEquipmentRevisionDomain(org, fallbackEquipmentCode = equipmentCode ?: "")
        }
    }

    fun mapGridFieldMapToEquipment(map: Map<String, String>): Equipment =
        mapGridFieldMapToEquipment(transport.currentContext(), map)

    fun mapGridFieldMapToEquipment(context: InforContext, map: Map<String, String>): Equipment =
        map.toEquipmentDomain(defaultOrg(context))

    fun mapSoapXmlToEquipment(xml: String, fallbackCode: String, defaultType: String = "A"): Equipment =
        mapSoapXmlToEquipment(transport.currentContext(), xml, fallbackCode, defaultType)

    fun mapSoapXmlToEquipment(
        context: InforContext,
        xml: String,
        fallbackCode: String,
        defaultType: String = "A"
    ): Equipment = EquipmentWireAdapter.parseEquipmentSoapXml(
        context = context,
        xml = xml,
        fallbackCode = fallbackCode,
        defaultType = defaultType,
        gridEngine = gridEngine
    )

    suspend fun getNextEquipmentCode(prefixCode: String, type: String = "A"): String? =
        getNextEquipmentCode(transport.currentContext(), prefixCode, type)

    suspend fun getNextEquipmentCode(
        context: InforContext,
        prefixCode: String,
        type: String = "A"
    ): String? = gridEngine.getNextAvailableCodeFromGrid(prefixCode, "OSOBJ$type", "equipmentno")
}
