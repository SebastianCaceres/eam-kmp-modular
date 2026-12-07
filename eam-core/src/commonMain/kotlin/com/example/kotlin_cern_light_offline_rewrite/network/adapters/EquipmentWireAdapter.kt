package com.example.kotlin_cern_light_offline_rewrite.network.adapters

import com.example.kotlin_cern_light_offline_rewrite.model.CustomFieldValue
import com.example.kotlin_cern_light_offline_rewrite.model.Equipment
import com.example.kotlin_cern_light_offline_rewrite.model.EquipmentRevision
import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.Location
import com.example.kotlin_cern_light_offline_rewrite.model.Position
import com.example.kotlin_cern_light_offline_rewrite.model.SystemEntity
import com.example.kotlin_cern_light_offline_rewrite.network.core.XmlNode
import com.example.kotlin_cern_light_offline_rewrite.network.services.GridEngineClient
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamOrganizationId
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamQuantity
import net.datastream.schemas.mp_entities.assetequipment_001.kt.AssetEquipment
import net.datastream.schemas.mp_entities.assetequipment_001.kt.AssetParentHierarchy
import net.datastream.schemas.mp_entities.assetequipment_001.kt.ManufacturerInfo
import net.datastream.schemas.mp_entities.assetequipment_001.kt.UserDefinedFields as AssetUserDefinedFields
import net.datastream.schemas.mp_entities.equipmentstructure_001.kt.EquipmentStructure as EquipmentStructureEntity
import net.datastream.schemas.mp_entities.location_001.kt.Location as LocationEntity
import net.datastream.schemas.mp_entities.positionequipment_001.kt.PositionEquipment
import net.datastream.schemas.mp_entities.positionequipment_001.kt.UserDefinedFields as PositionUserDefinedFields
import net.datastream.schemas.mp_entities.positionhierarchy_002.kt.PositionParentHierarchy
import net.datastream.schemas.mp_entities.systemequipment_001.kt.SystemEquipment
import net.datastream.schemas.mp_entities.systemequipment_001.kt.SystemParentHierarchy
import net.datastream.schemas.mp_entities.systemequipment_001.kt.UserDefinedFields as SystemUserDefinedFields
import net.datastream.schemas.mp_fields.kt.CATEGORYID
import net.datastream.schemas.mp_fields.kt.CLASSIDType
import net.datastream.schemas.mp_fields.kt.DEPARTMENTIDType
import net.datastream.schemas.mp_fields.kt.EQUIPMENTIDType
import net.datastream.schemas.mp_fields.kt.EQUIPMENTSTRUCTUREIDType
import net.datastream.schemas.mp_fields.kt.LOCATIONIDType
import net.datastream.schemas.mp_fields.kt.STATUSType
import net.datastream.schemas.mp_fields.kt.TYPEType
import net.datastream.schemas.mp_functions.mp0302_001.kt.MP0302GetAssetEquipment001
import net.datastream.schemas.mp_functions.mp0303_001.kt.MP0303SyncAssetEquipment001
import net.datastream.schemas.mp_functions.mp0307_001.kt.MP0307GetPositionEquipment001
import net.datastream.schemas.mp_functions.mp0308_001.kt.MP0308SyncPositionEquipment001
import net.datastream.schemas.mp_functions.mp0312_001.kt.MP0312GetSystemEquipment001
import net.datastream.schemas.mp_functions.mp0313_001.kt.MP0313SyncSystemEquipment001
import net.datastream.schemas.mp_functions.mp0318_001.kt.MP0318GetLocation001
import net.datastream.schemas.mp_functions.mp0319_001.kt.MP0319SyncLocation001
import net.datastream.schemas.mp_functions.mp0324_001.kt.MP0324GetEquipmentCategory001
import net.datastream.schemas.mp_functions.mp0356_001.kt.MP0356RemoveEquipmentFromStructure001
import net.datastream.schemas.mp_functions.mp0356_001.kt.ParentEquipment
import net.datastream.schemas.mp_functions.mp3057_001.kt.MP3057AddEquipmentStructure001

object EquipmentWireAdapter {

    private fun resolveOrg(context: InforContext): String =
        context.organizationCode?.takeIf { it.isNotBlank() }
            ?: context.tenant?.takeIf { it.isNotBlank() }
            ?: ""

    private fun resolveTenant(context: InforContext): String =
        context.tenant?.takeIf { it.isNotBlank() }
            ?: context.organizationCode?.takeIf { it.isNotBlank() }
            ?: ""

    fun toGetAssetRequest(context: InforContext, code: String): MP0302GetAssetEquipment001 {
        val org = resolveOrg(context)
        return MP0302GetAssetEquipment001(
            assetid = EQUIPMENTIDType(
                equipmentcode = code,
                organizationid = org.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) }
            )
        )
    }

    fun toGetPositionRequest(context: InforContext, code: String): MP0307GetPositionEquipment001 {
        val org = resolveOrg(context)
        return MP0307GetPositionEquipment001(
            positionid = EQUIPMENTIDType(
                equipmentcode = code,
                organizationid = org.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) }
            )
        )
    }

    fun toGetSystemRequest(context: InforContext, code: String): MP0312GetSystemEquipment001 {
        val org = resolveOrg(context)
        return MP0312GetSystemEquipment001(
            systemid = EQUIPMENTIDType(
                equipmentcode = code,
                organizationid = org.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) }
            )
        )
    }

    fun toGetLocationRequest(context: InforContext, code: String): MP0318GetLocation001 {
        val org = resolveOrg(context)
        return MP0318GetLocation001(
            locationid = LOCATIONIDType(
                locationcode = code,
                organizationid = org.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) }
            )
        )
    }

    fun toGetEquipmentCategoryRequest(
        context: InforContext,
        categoryCode: String = "*"
    ): MP0324GetEquipmentCategory001 = MP0324GetEquipmentCategory001(
        categoryid = CATEGORYID(categorycode = categoryCode)
    )

    fun Equipment.toSyncAssetRequest(
        context: InforContext,
        existing: Equipment? = null
    ): MP0303SyncAssetEquipment001 {
        val org = organization.ifBlank { resolveTenant(context) }
        val dept = department?.takeIf { it.isNotBlank() } ?: existing?.department?.takeIf { it.isNotBlank() }
        val resolvedRecordId = recordId ?: existing?.recordId
        val resolvedCustomFields = customFields.ifEmpty { existing?.customFields.orEmpty() }
        val resolvedUdfs = userDefinedFields.ifEmpty { existing?.userDefinedFields.orEmpty() }

        // Canonical AssetEquipment_001 requires TYPE and DEPARTMENTID.
        val assetXml = AssetEquipment(
            recordid = resolvedRecordId,
            assetid = EQUIPMENTIDType(
                equipmentcode = code,
                organizationid = org.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) },
                description = description
            ),
            type = TYPEType(typecode = "A"),
            classid = equipmentClass?.takeIf { it.isNotBlank() }?.let { CLASSIDType(classcode = it) },
            status = STATUSType(statuscode = status.ifBlank { "I" }),
            departmentid = DEPARTMENTIDType(departmentcode = dept ?: "MAINT"),
            categoryid = category?.takeIf { it.isNotBlank() }?.let { CATEGORYID(categorycode = it) },
            manufacturerInfo = serialNumber?.takeIf { it.isNotBlank() }?.let {
                ManufacturerInfo(serialnumber = it)
            },
            assetParentHierarchy = location?.takeIf { it.isNotBlank() }?.let {
                AssetParentHierarchy(locationid = LOCATIONIDType(locationcode = it))
            },
            userdefinedarea = resolvedCustomFields.toWireUserDefinedArea("OBJ", equipmentClass),
            userDefinedFields = if (resolvedUdfs.isNotEmpty()) {
                fun value(key: String): String? = resolvedUdfs[key] ?: resolvedUdfs[key.uppercase()]
                AssetUserDefinedFields(
                    udfchar01 = value("udfchar01"),
                    udfchar02 = value("udfchar02"),
                    udfchar03 = value("udfchar03"),
                    udfchar04 = value("udfchar04"),
                    udfchar05 = value("udfchar05"),
                    udfnum01 = value("udfnum01")?.let { eamQuantity(it) },
                    udfchkbox01 = value("udfchkbox01")
                )
            } else null
        )
        return MP0303SyncAssetEquipment001(assetEquipment = assetXml)
    }

    fun Position.toSyncPositionRequest(
        context: InforContext,
        existing: Position? = null,
        customFields: List<CustomFieldValue> = emptyList(),
        udfs: Map<String, String> = emptyMap()
    ): MP0308SyncPositionEquipment001 {
        val org = organization.ifBlank { resolveTenant(context) }
        val dept = department?.takeIf { it.isNotBlank() } ?: existing?.department?.takeIf { it.isNotBlank() }
        val resolvedRecordId = recordId ?: existing?.recordId

        // Canonical PositionEquipment_001 requires TYPE, STATUS and DEPARTMENTID.
        val posXml = PositionEquipment(
            recordid = resolvedRecordId,
            positionid = EQUIPMENTIDType(
                equipmentcode = code,
                organizationid = org.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) },
                description = description
            ),
            type = TYPEType(typecode = "P"),
            classid = classCode?.takeIf { it.isNotBlank() }?.let { CLASSIDType(classcode = it) },
            categoryid = categoryCode?.takeIf { it.isNotBlank() }?.let { CATEGORYID(categorycode = it) },
            status = STATUSType(statuscode = status.ifBlank { "I" }),
            departmentid = DEPARTMENTIDType(departmentcode = dept ?: "MAINT"),
            positionParentHierarchy = location?.takeIf { it.isNotBlank() }?.let {
                PositionParentHierarchy(locationid = LOCATIONIDType(locationcode = it))
            },
            userdefinedarea = customFields.toWireUserDefinedArea("OBJ", classCode),
            userDefinedFields = if (udfs.isNotEmpty()) {
                fun value(key: String): String? = udfs[key] ?: udfs[key.uppercase()]
                PositionUserDefinedFields(
                    udfchar01 = value("udfchar01"),
                    udfchar02 = value("udfchar02"),
                    udfchar03 = value("udfchar03"),
                    udfchar04 = value("udfchar04"),
                    udfchar05 = value("udfchar05")
                )
            } else null
        )
        return MP0308SyncPositionEquipment001(positionEquipment = posXml)
    }

    fun SystemEntity.toSyncSystemRequest(
        context: InforContext,
        existing: SystemEntity? = null,
        customFields: List<CustomFieldValue> = emptyList(),
        udfs: Map<String, String> = emptyMap()
    ): MP0313SyncSystemEquipment001 {
        val org = organization.ifBlank { resolveTenant(context) }
        val dept = department?.takeIf { it.isNotBlank() } ?: existing?.department?.takeIf { it.isNotBlank() }
        val resolvedRecordId = recordId ?: existing?.recordId

        // Canonical SystemEquipment_001 requires TYPE, STATUS and DEPARTMENTID.
        val sysXml = SystemEquipment(
            recordid = resolvedRecordId,
            systemid = EQUIPMENTIDType(
                equipmentcode = code,
                organizationid = org.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) },
                description = description
            ),
            type = TYPEType(typecode = "S"),
            classid = classCode?.takeIf { it.isNotBlank() }?.let { CLASSIDType(classcode = it) },
            categoryid = categoryCode?.takeIf { it.isNotBlank() }?.let { CATEGORYID(categorycode = it) },
            status = STATUSType(statuscode = status.ifBlank { "I" }),
            departmentid = DEPARTMENTIDType(departmentcode = dept ?: "MAINT"),
            systemParentHierarchy = location?.takeIf { it.isNotBlank() }?.let {
                SystemParentHierarchy(locationid = LOCATIONIDType(locationcode = it))
            },
            userdefinedarea = customFields.toWireUserDefinedArea("OBJ", classCode),
            userDefinedFields = if (udfs.isNotEmpty()) {
                fun value(key: String): String? = udfs[key] ?: udfs[key.uppercase()]
                SystemUserDefinedFields(
                    udfchar01 = value("udfchar01"),
                    udfchar02 = value("udfchar02"),
                    udfchar03 = value("udfchar03")
                )
            } else null
        )
        return MP0313SyncSystemEquipment001(systemEquipment = sysXml)
    }

    fun Location.toSyncLocationRequest(
        context: InforContext,
        existing: Location? = null
    ): MP0319SyncLocation001 {
        val org = organization.ifBlank { resolveTenant(context) }
        val dept = department?.takeIf { it.isNotBlank() } ?: existing?.department?.takeIf { it.isNotBlank() }
        val resolvedRecordId = recordId ?: existing?.recordId

        // Canonical Location_001 requires DEPARTMENTID.
        val locXml = LocationEntity(
            recordid = resolvedRecordId,
            locationid = LOCATIONIDType(
                locationcode = code,
                organizationid = org.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) },
                description = description
            ),
            departmentid = DEPARTMENTIDType(departmentcode = dept ?: "MAINT")
        )
        return MP0319SyncLocation001(location = locXml)
    }

    fun toAddEquipmentStructureRequest(
        context: InforContext,
        parentCode: String,
        childCode: String
    ): MP3057AddEquipmentStructure001 = MP3057AddEquipmentStructure001(
        equipmentStructure = EquipmentStructureEntity(
            equipmentstructureid = EQUIPMENTSTRUCTUREIDType(
                equipmentid = EQUIPMENTIDType(equipmentcode = childCode),
                parentequipmentid = EQUIPMENTIDType(equipmentcode = parentCode)
            )
        )
    )

    fun toRemoveEquipmentFromStructureRequest(
        context: InforContext,
        parentCode: String,
        childCode: String
    ): MP0356RemoveEquipmentFromStructure001 = if (parentCode.isBlank()) {
        MP0356RemoveEquipmentFromStructure001(
            equipmentid = EQUIPMENTIDType(equipmentcode = childCode),
            fromAllParents = "+"
        )
    } else {
        MP0356RemoveEquipmentFromStructure001(
            equipmentid = EQUIPMENTIDType(equipmentcode = childCode),
            parentEquipment = ParentEquipment(
                equipmentid = EQUIPMENTIDType(equipmentcode = parentCode)
            )
        )
    }

    fun Map<String, String>.toEquipmentDomain(defaultOrg: String): Equipment {
        val code = this["equipmentno"] ?: this["equipmentcode"] ?: this["equipment"] ?: this["obj_code"] ?: "UNKNOWN"
        val desc = this["equipmentdesc"] ?: this["equipmentdescription"] ?: this["description"] ?: this["obj_desc"] ?: ""
        val org = this["organization"] ?: this["obj_org"] ?: defaultOrg
        val status = this["status"] ?: this["equipmentstatus"] ?: this["obj_status"] ?: "I"
        val type = this["equipmenttype"] ?: this["type"] ?: this["obj_obtype"] ?: "A"
        val cls = this["class"] ?: this["equipmentclass"] ?: this["obj_class"]
        val cat = this["category"] ?: this["obj_category"]
        val dept = this["department"] ?: this["obj_mrc"]
        val loc = this["location"] ?: this["obj_location"]
        val serial = this["serialnumber"] ?: this["obj_serialno"]
        val mfg = this["manufacturer"] ?: this["obj_manufacturer"]

        return Equipment(
            code = code,
            description = desc,
            organization = org,
            status = status,
            type = type,
            equipmentClass = cls,
            category = cat,
            department = dept,
            location = loc,
            serialNumber = serial,
            manufacturer = mfg,
            healthStatus = null
        )
    }

    fun Map<String, String>.toPositionDomain(defaultOrg: String): Position = Position(
        code = this["equipmentno"] ?: this["equipmentcode"] ?: this["obj_code"] ?: "UNKNOWN",
        description = this["equipmentdesc"] ?: this["description"] ?: this["obj_desc"] ?: "",
        location = this["location"] ?: this["obj_location"],
        department = this["department"] ?: this["obj_mrc"],
        status = this["status"] ?: this["obj_status"] ?: "I",
        organization = this["organization"] ?: this["obj_org"] ?: defaultOrg
    )

    fun Map<String, String>.toSystemDomain(defaultOrg: String): SystemEntity = SystemEntity(
        code = this["equipmentno"] ?: this["equipmentcode"] ?: this["obj_code"] ?: "UNKNOWN",
        description = this["equipmentdesc"] ?: this["description"] ?: this["obj_desc"] ?: "",
        location = this["location"] ?: this["obj_location"],
        department = this["department"] ?: this["obj_mrc"],
        status = this["status"] ?: this["obj_status"] ?: "I",
        organization = this["organization"] ?: this["obj_org"] ?: defaultOrg
    )

    fun Map<String, String>.toLocationDomain(defaultOrg: String): Location = Location(
        code = this["equipmentno"] ?: this["equipmentcode"] ?: this["obj_code"] ?: "UNKNOWN",
        description = this["equipmentdesc"] ?: this["description"] ?: this["obj_desc"] ?: "",
        department = this["department"] ?: this["obj_mrc"],
        organization = this["organization"] ?: this["obj_org"] ?: defaultOrg
    )

    fun Map<String, String>.toEquipmentRevisionDomain(
        defaultOrg: String,
        fallbackEquipmentCode: String = ""
    ): EquipmentRevision = EquipmentRevision(
        revisionCode = this["equipmentrevisioncode"] ?: this["revisioncode"] ?: "REV-01",
        equipmentCode = this["equipment"] ?: this["equipmentcode"] ?: fallbackEquipmentCode,
        description = this["description"] ?: "",
        statusCode = this["equipmentrevisionrstatus"] ?: this["status"] ?: "U",
        revisionDate = this["revisiondate"]
    )

    fun parseEquipmentSoapXml(
        context: InforContext,
        xml: String,
        fallbackCode: String,
        defaultType: String = "A",
        gridEngine: GridEngineClient
    ): Equipment {
        val roots = XmlNode.parseAll(xml)
        val root = roots.firstOrNull()
        val code = root?.findText("EQUIPMENTCODE") ?: fallbackCode
        val desc = root?.findText("DESCRIPTION") ?: ""
        val org = root?.findText("ORGANIZATIONCODE", "ORGANIZATIONID") ?: resolveTenant(context)
        val status = root?.findText("STATUS", "STATUSCODE") ?: "I"
        val type = root?.findText("TYPECODE") ?: defaultType
        val cls = root?.findText("CLASSCODE")
        val cat = root?.findText("CATEGORYCODE")
        val dept = root?.findText("DEPARTMENTCODE")
        val loc = root?.findText("LOCATIONCODE")
        val serial = root?.findText("SERIALNUMBER")
        val recordId = gridEngine.extractRootRecordIdFromNodes(roots, "AssetEquipment", "PositionEquipment", "SystemEquipment")
        val customFields = gridEngine.parseCustomFieldsFromNodes(roots)
        val userDefinedFields = gridEngine.parseUserDefinedFieldsFromNodes(roots)

        return Equipment(
            code = code,
            description = desc,
            organization = org,
            status = status,
            type = type,
            equipmentClass = cls,
            category = cat,
            department = dept,
            location = loc,
            serialNumber = serial,
            recordId = recordId,
            customFields = customFields,
            userDefinedFields = userDefinedFields
        )
    }
}
