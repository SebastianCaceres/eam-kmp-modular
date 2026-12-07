package com.example.kotlin_cern_light_offline_rewrite.model

import kotlinx.serialization.Serializable

/**
 * Represents the hierarchy level of an element in EAM Kotlin Multiplatform,
 * drilling down from top-level application modules to containers,
 * individual form fields, LOV queries, and document attachments.
 */
@Serializable
enum class ElementLevel {
    ROOT,
    MODULE,
    SCREEN,
    CONTAINER,
    FIELD,
    CHILD_ENTITY,
    LOV_LOOKUP,
    DOCUMENT_ATTACHMENT
}

/**
 * Identifies the exact query or protocol required to fetch the element's data when online.
 */
@Serializable
enum class ElementQueryType {
    LOV_GRID,
    ENTITY_GRID,
    REST_CHECKLIST,
    REST_DOCUMENT,
    SOAP_OPERATION,
    DOCUMENT_BINARY
}

/**
 * Parent-child relationship entry for an element or field in the system,
 * including its data dictionary mapping, XPath, and the corresponding query
 * used to fetch its data and LOV choices when online.
 */
@Serializable
data class ElementHierarchyNode(
    val id: String,
    val parentId: String?,
    val level: ElementLevel,
    val elementName: String,
    val ddFieldName: String? = null,
    val xpath: String? = null,
    val queryKey: String? = null,
    val queryType: ElementQueryType? = null,
    val endpointOrGrid: String? = null,
    val childElementIds: List<String> = emptyList(),
    val cachedItemsCount: Int = 0
)

/**
 * Canonical registry containing the complete parent-child drill-down hierarchy
 * of all EAM Kotlin Multiplatform screens, sections, and fields with their associated offline queries.
 */
object ElementHierarchyRegistry {

    fun buildCanonicalHierarchy(): List<ElementHierarchyNode> {
        val nodes = mutableListOf<ElementHierarchyNode>()

        // Root
        nodes.add(
            ElementHierarchyNode(
                id = "ROOT",
                parentId = null,
                level = ElementLevel.ROOT,
                elementName = "EAM Kotlin Multiplatform Root",
                childElementIds = listOf("MOD_WORKORDER", "MOD_EQUIPMENT", "MOD_LOCATION", "MOD_PART", "MOD_NCR")
            )
        )

        // =========================================================================
        // 1. Work Orders Module & Screen Drill-Down
        // =========================================================================
        nodes.add(
            ElementHierarchyNode(
                id = "MOD_WORKORDER",
                parentId = "ROOT",
                level = ElementLevel.MODULE,
                elementName = "Work Management Module",
                xpath = "WorkOrder",
                queryKey = "WSJOBS",
                queryType = ElementQueryType.ENTITY_GRID,
                endpointOrGrid = "WSJOBS",
                childElementIds = listOf(
                    "WO_TAB_HEADER",
                    "WO_TAB_ACTIVITIES",
                    "WO_TAB_CHECKLISTS",
                    "WO_TAB_LABOR",
                    "WO_TAB_PARTS",
                    "WO_TAB_CUSTOM_FIELDS",
                    "WO_TAB_DOCUMENTS"
                )
            )
        )

        // Work Order Header Container & Fields
        nodes.add(
            ElementHierarchyNode(
                id = "WO_TAB_HEADER",
                parentId = "MOD_WORKORDER",
                level = ElementLevel.CONTAINER,
                elementName = "Work Order Header",
                xpath = "WorkOrder/Header",
                childElementIds = listOf(
                    "WO_FLD_CODE",
                    "WO_FLD_DESC",
                    "WO_FLD_STATUS",
                    "WO_FLD_TYPE",
                    "WO_FLD_DEPT",
                    "WO_FLD_CLASS",
                    "WO_FLD_EQUIPMENT",
                    "WO_FLD_LOCATION",
                    "WO_FLD_PRIORITY",
                    "WO_FLD_STDWO",
                    "WO_FLD_PERSON"
                )
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_FLD_CODE",
                parentId = "WO_TAB_HEADER",
                level = ElementLevel.FIELD,
                elementName = "Work Order Number",
                ddFieldName = "EVT_CODE",
                xpath = "WorkOrder/WorkOrderID/JobNum"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_FLD_DESC",
                parentId = "WO_TAB_HEADER",
                level = ElementLevel.FIELD,
                elementName = "Description",
                ddFieldName = "EVT_DESC",
                xpath = "WorkOrder/Description"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_FLD_STATUS",
                parentId = "WO_TAB_HEADER",
                level = ElementLevel.FIELD,
                elementName = "Status",
                ddFieldName = "EVT_STATUS",
                xpath = "WorkOrder/Status",
                queryKey = "LVWRSTDRP",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "LVWRSTDRP"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_FLD_TYPE",
                parentId = "WO_TAB_HEADER",
                level = ElementLevel.FIELD,
                elementName = "Type",
                ddFieldName = "EVT_TYPE",
                xpath = "WorkOrder/Type",
                queryKey = "LVGROUPWOTYPE",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "LVGROUPWOTYPE"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_FLD_DEPT",
                parentId = "WO_TAB_HEADER",
                level = ElementLevel.FIELD,
                elementName = "Department",
                ddFieldName = "EVT_MRC",
                xpath = "WorkOrder/Department",
                queryKey = "LVMRCS",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "LVMRCS"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_FLD_CLASS",
                parentId = "WO_TAB_HEADER",
                level = ElementLevel.FIELD,
                elementName = "Class",
                ddFieldName = "EVT_CLASS",
                xpath = "WorkOrder/Class",
                queryKey = "LVCLAS_EVNT",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "LVCLAS"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_FLD_EQUIPMENT",
                parentId = "WO_TAB_HEADER",
                level = ElementLevel.FIELD,
                elementName = "Equipment",
                ddFieldName = "EVT_OBJECT",
                xpath = "WorkOrder/Equipment",
                queryKey = "OSOBJA",
                queryType = ElementQueryType.ENTITY_GRID,
                endpointOrGrid = "OSOBJA"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_FLD_LOCATION",
                parentId = "WO_TAB_HEADER",
                level = ElementLevel.FIELD,
                elementName = "Location",
                ddFieldName = "EVT_LOCATION",
                xpath = "WorkOrder/Location",
                queryKey = "OSOBJL",
                queryType = ElementQueryType.ENTITY_GRID,
                endpointOrGrid = "OSOBJL"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_FLD_PRIORITY",
                parentId = "WO_TAB_HEADER",
                level = ElementLevel.FIELD,
                elementName = "Priority",
                ddFieldName = "EVT_PRIORITY",
                xpath = "WorkOrder/Priority",
                queryKey = "LVJBPR",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "LVJBPR"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_FLD_STDWO",
                parentId = "WO_TAB_HEADER",
                level = ElementLevel.FIELD,
                elementName = "Standard Work Order",
                ddFieldName = "EVT_STANDWO",
                xpath = "WorkOrder/StandardWO",
                queryKey = "LVSTWO",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "LVSTWO"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_FLD_PERSON",
                parentId = "WO_TAB_HEADER",
                level = ElementLevel.FIELD,
                elementName = "Assigned To",
                ddFieldName = "EVT_PERSON",
                xpath = "WorkOrder/AssignedTo",
                queryKey = "LVPERS",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "LVPERS"
            )
        )

        // Work Order Activities & Checklists
        nodes.add(
            ElementHierarchyNode(
                id = "WO_TAB_ACTIVITIES",
                parentId = "MOD_WORKORDER",
                level = ElementLevel.CONTAINER,
                elementName = "Activities",
                xpath = "WorkOrder/Activities",
                childElementIds = listOf("WO_ACT_TRADE", "WO_ACT_TASK")
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_ACT_TRADE",
                parentId = "WO_TAB_ACTIVITIES",
                level = ElementLevel.FIELD,
                elementName = "Trade",
                ddFieldName = "ACT_TRADE",
                xpath = "WorkOrder/Activities/Activity/Trade",
                queryKey = "LVTRADE",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "LVTRADE"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_ACT_TASK",
                parentId = "WO_TAB_ACTIVITIES",
                level = ElementLevel.FIELD,
                elementName = "Task Plan",
                ddFieldName = "ACT_TASK",
                xpath = "WorkOrder/Activities/Activity/Task",
                queryKey = "LVTASK",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "LVTASK"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_TAB_CHECKLISTS",
                parentId = "MOD_WORKORDER",
                level = ElementLevel.CONTAINER,
                elementName = "Activity Checklists",
                xpath = "WorkOrderActivityCheckList",
                queryKey = "REST_CHECKLIST",
                queryType = ElementQueryType.REST_CHECKLIST,
                endpointOrGrid = "/api/v1/checklists/{woCode}",
                childElementIds = listOf("WO_CHK_FINDING", "WO_CHK_YESNO")
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_CHK_FINDING",
                parentId = "WO_TAB_CHECKLISTS",
                level = ElementLevel.FIELD,
                elementName = "Checklist Finding",
                ddFieldName = "ACK_FINDING",
                xpath = "WorkOrderActivityCheckList/Finding",
                queryKey = "ISFIND",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "ISFIND"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_CHK_YESNO",
                parentId = "WO_TAB_CHECKLISTS",
                level = ElementLevel.FIELD,
                elementName = "Checklist Yes/No/Result",
                ddFieldName = "ACK_YESNO",
                xpath = "WorkOrderActivityCheckList/YesNo"
            )
        )

        // Work Order Documents
        nodes.add(
            ElementHierarchyNode(
                id = "WO_TAB_DOCUMENTS",
                parentId = "MOD_WORKORDER",
                level = ElementLevel.CONTAINER,
                elementName = "Attached Documents & Manuals",
                xpath = "WorkOrder/Documents",
                queryKey = "REST_WO_DOCUMENTS",
                queryType = ElementQueryType.REST_DOCUMENT,
                endpointOrGrid = "/axis/restservices/workorders/{woCode}/documents",
                childElementIds = listOf("WO_DOC_ATTACHMENT_BINARY")
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "WO_DOC_ATTACHMENT_BINARY",
                parentId = "WO_TAB_DOCUMENTS",
                level = ElementLevel.DOCUMENT_ATTACHMENT,
                elementName = "Document Binary Attachment",
                ddFieldName = "DOC_ATTACHMENT",
                xpath = "WorkOrder/Documents/Attachment",
                queryKey = "REST_DOC_ATTACHMENT",
                queryType = ElementQueryType.DOCUMENT_BINARY,
                endpointOrGrid = "/axis/restservices/documentattachments"
            )
        )

        // =========================================================================
        // 2. Equipment Module Drill-Down (Systems -> Positions -> Assets)
        // =========================================================================
        nodes.add(
            ElementHierarchyNode(
                id = "MOD_EQUIPMENT",
                parentId = "ROOT",
                level = ElementLevel.MODULE,
                elementName = "Equipment & Asset Hierarchy Module",
                xpath = "Equipment",
                childElementIds = listOf("EQ_SYSTEMS", "EQ_POSITIONS", "EQ_ASSETS")
            )
        )

        // Systems
        nodes.add(
            ElementHierarchyNode(
                id = "EQ_SYSTEMS",
                parentId = "MOD_EQUIPMENT",
                level = ElementLevel.CONTAINER,
                elementName = "Systems (OSOBJS)",
                xpath = "Equipment/System",
                queryKey = "OSOBJS",
                queryType = ElementQueryType.ENTITY_GRID,
                endpointOrGrid = "OSOBJS"
            )
        )

        // Positions
        nodes.add(
            ElementHierarchyNode(
                id = "EQ_POSITIONS",
                parentId = "MOD_EQUIPMENT",
                level = ElementLevel.CONTAINER,
                elementName = "Positions (OSOBJP)",
                xpath = "Equipment/Position",
                queryKey = "OSOBJP",
                queryType = ElementQueryType.ENTITY_GRID,
                endpointOrGrid = "OSOBJP"
            )
        )

        // Assets
        nodes.add(
            ElementHierarchyNode(
                id = "EQ_ASSETS",
                parentId = "MOD_EQUIPMENT",
                level = ElementLevel.CONTAINER,
                elementName = "Asset Equipment (OSOBJA)",
                xpath = "Equipment/Asset",
                queryKey = "OSOBJA",
                queryType = ElementQueryType.ENTITY_GRID,
                endpointOrGrid = "OSOBJA",
                childElementIds = listOf("EQ_FLD_CATEGORY", "EQ_FLD_UOM", "EQ_FLD_STATUS", "EQ_FLD_MFG", "EQ_FLD_CRIT", "EQ_DOCUMENTS")
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "EQ_FLD_CATEGORY",
                parentId = "EQ_ASSETS",
                level = ElementLevel.FIELD,
                elementName = "Category",
                ddFieldName = "OBJ_CATEGORY",
                xpath = "Equipment/Category",
                queryKey = "LVCAT",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "LVCAT"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "EQ_FLD_UOM",
                parentId = "EQ_ASSETS",
                level = ElementLevel.FIELD,
                elementName = "Unit of Measure",
                ddFieldName = "OBJ_PRIMARYUOM",
                xpath = "Equipment/UOM",
                queryKey = "LVUOM",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "LVUOM"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "EQ_FLD_STATUS",
                parentId = "EQ_ASSETS",
                level = ElementLevel.FIELD,
                elementName = "Status",
                ddFieldName = "OBJ_STATUS",
                xpath = "Equipment/Status",
                queryKey = "BSAUTH_HDR_OBJ",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "BSAUTH_HDR"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "EQ_FLD_MFG",
                parentId = "EQ_ASSETS",
                level = ElementLevel.FIELD,
                elementName = "Manufacturer",
                ddFieldName = "OBJ_MANUFACTURER",
                xpath = "Equipment/Manufacturer",
                queryKey = "LVMFG",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "LVMFG"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "EQ_FLD_CRIT",
                parentId = "EQ_ASSETS",
                level = ElementLevel.FIELD,
                elementName = "Criticality",
                ddFieldName = "OBJ_CRITICALITY",
                xpath = "Equipment/Criticality",
                queryKey = "BSUCOD_OBCR",
                queryType = ElementQueryType.LOV_GRID,
                endpointOrGrid = "BSUCOD_HDR"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "EQ_DOCUMENTS",
                parentId = "EQ_ASSETS",
                level = ElementLevel.CONTAINER,
                elementName = "Equipment Safety Manuals & Drawings",
                xpath = "Equipment/Documents",
                queryKey = "REST_EQ_DOCUMENTS",
                queryType = ElementQueryType.REST_DOCUMENT,
                endpointOrGrid = "/axis/restservices/equipment/{code}/documents"
            )
        )

        // =========================================================================
        // 3. Locations, Materials & NCR Modules
        // =========================================================================
        nodes.add(
            ElementHierarchyNode(
                id = "MOD_LOCATION",
                parentId = "ROOT",
                level = ElementLevel.MODULE,
                elementName = "Physical Locations (OSOBJL)",
                xpath = "Location",
                queryKey = "OSOBJL",
                queryType = ElementQueryType.ENTITY_GRID,
                endpointOrGrid = "OSOBJL"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "MOD_PART",
                parentId = "ROOT",
                level = ElementLevel.MODULE,
                elementName = "Parts & Stock Lots",
                xpath = "Part",
                queryKey = "SSPART",
                queryType = ElementQueryType.ENTITY_GRID,
                endpointOrGrid = "SSPART",
                childElementIds = listOf("PART_LOTS")
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "PART_LOTS",
                parentId = "MOD_PART",
                level = ElementLevel.CONTAINER,
                elementName = "Part Lots (SSLOT)",
                xpath = "Part/Lot",
                queryKey = "SSLOT",
                queryType = ElementQueryType.ENTITY_GRID,
                endpointOrGrid = "SSLOT"
            )
        )
        nodes.add(
            ElementHierarchyNode(
                id = "MOD_NCR",
                parentId = "ROOT",
                level = ElementLevel.MODULE,
                elementName = "Non-Conformities & Observations",
                xpath = "NonConformity",
                queryKey = "OSNCHD",
                queryType = ElementQueryType.ENTITY_GRID,
                endpointOrGrid = "OSNCHD"
            )
        )

        return nodes
    }
}
