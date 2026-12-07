package com.example.kotlin_cern_light_offline_rewrite.storage

import com.example.kotlin_cern_light_offline_rewrite.model.CachedLookupOption
import com.example.kotlin_cern_light_offline_rewrite.network.EamApiClient
import com.example.kotlin_cern_light_offline_rewrite.model.LookupOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Provides reactive lookup values and catalog options backed by live OfflineStorage entities
 * and server-synced Infor REST LOV grids. Zero hardcoded fallback options.
 */
object LookupProvider {

    fun getEquipmentOptions(storage: OfflineStorage): List<LookupOption> {
        return storage.equipmentMap.value.values.map { eq ->
            val deptStr = eq.department?.let { "Dept: $it • " } ?: ""
            val locStr = eq.location?.let { "Loc: $it" } ?: "Loc: N/A"
            LookupOption(
                code = eq.code,
                description = eq.description,
                extra = "$deptStr$locStr"
            )
        }
    }

    fun getPositionOptions(storage: OfflineStorage): List<LookupOption> {
        return storage.positions.value.values.map { pos ->
            val sysStr = pos.systemCode?.let { "Sys: $it • " } ?: ""
            val locStr = pos.location?.let { "Loc: $it" } ?: "Loc: N/A"
            LookupOption(
                code = pos.code,
                description = pos.description,
                extra = "$sysStr$locStr"
            )
        }
    }

    fun getSystemOptions(storage: OfflineStorage): List<LookupOption> {
        return storage.systems.value.values.map { sys ->
            val locStr = sys.location?.let { "Loc: $it • " } ?: ""
            val deptStr = sys.department?.let { "Dept: $it" } ?: ""
            LookupOption(
                code = sys.code,
                description = sys.description,
                extra = "$locStr$deptStr".trimEnd(' ', '•')
            )
        }
    }

    fun getLocationOptions(storage: OfflineStorage): List<LookupOption> {
        return storage.locations.value.values.map { loc ->
            val deptStr = loc.department?.let { "Dept: $it" } ?: ""
            LookupOption(
                code = loc.code,
                description = loc.description,
                extra = deptStr
            )
        }
    }

    fun getPartOptions(storage: OfflineStorage): List<LookupOption> {
        return storage.parts.value.values.map { part ->
            LookupOption(
                code = part.code,
                description = part.description,
                extra = "On hand: ${part.onHandQty} ${part.uom}"
            )
        }
    }

    fun getLotOptions(storage: OfflineStorage, partCode: String? = null): List<LookupOption> {
        val list = if (partCode.isNullOrBlank()) {
            storage.partLots.value.values.toList()
        } else {
            storage.partLots.value.values.filter { it.partCode == partCode }
        }
        return list.map { lot ->
            LookupOption(
                code = lot.lotCode,
                description = lot.description,
                extra = "Part: ${lot.partCode} • Qty: ${lot.quantity}"
            )
        }
    }

    /**
     * Filters LVIRLOT lots with availableqty > 0 when issuing,
     * while returning all matching lots (LVLOT / UDS lots) when returning parts.
     */
    fun getPartUsageLotOptions(
        storage: OfflineStorage,
        partCode: String?,
        transactionType: String,
        requireAvailableQty: Boolean = true
    ): List<LookupOption> {
        val byPart = if (partCode.isNullOrBlank()) {
            storage.partLots.value.values.toList()
        } else {
            storage.partLots.value.values.filter { it.partCode.equals(partCode.trim(), ignoreCase = true) }
        }
        val filtered = if (transactionType.equals("ISSUE", ignoreCase = true) && requireAvailableQty) {
            byPart.filter { it.quantity > 0.0 }
        } else {
            byPart
        }
        return filtered.map { lot ->
            LookupOption(
                code = lot.lotCode,
                description = lot.description,
                extra = "Part: ${lot.partCode} • Qty: ${lot.quantity}"
            )
        }
    }

    // Reactive StateFlows populated from Infor EAM SOAP LOV grids (LVMRCS, LVCLAS, LVTRADE, etc.)
    private val _departments = MutableStateFlow<List<LookupOption>>(emptyList())
    val departments: StateFlow<List<LookupOption>> = _departments.asStateFlow()

    private val _classes = MutableStateFlow<List<LookupOption>>(emptyList())
    val classes: StateFlow<List<LookupOption>> = _classes.asStateFlow()

    private val _woClasses = MutableStateFlow<List<LookupOption>>(emptyList())
    val woClasses: StateFlow<List<LookupOption>> = _woClasses.asStateFlow()

    private val _equipmentClasses = MutableStateFlow<List<LookupOption>>(emptyList())
    val equipmentClasses: StateFlow<List<LookupOption>> = _equipmentClasses.asStateFlow()

    private val _partClasses = MutableStateFlow<List<LookupOption>>(emptyList())
    val partClasses: StateFlow<List<LookupOption>> = _partClasses.asStateFlow()

    private val _ncrClasses = MutableStateFlow<List<LookupOption>>(emptyList())
    val ncrClasses: StateFlow<List<LookupOption>> = _ncrClasses.asStateFlow()

    private val _categories = MutableStateFlow<List<LookupOption>>(emptyList())
    val categories: StateFlow<List<LookupOption>> = _categories.asStateFlow()

    private val _trades = MutableStateFlow<List<LookupOption>>(emptyList())
    val trades: StateFlow<List<LookupOption>> = _trades.asStateFlow()

    private val _workOrderStatuses = MutableStateFlow<List<LookupOption>>(emptyList())
    val workOrderStatuses: StateFlow<List<LookupOption>> = _workOrderStatuses.asStateFlow()

    private val _workOrderTypes = MutableStateFlow<List<LookupOption>>(emptyList())
    val workOrderTypes: StateFlow<List<LookupOption>> = _workOrderTypes.asStateFlow()

    private val _equipmentStatuses = MutableStateFlow<List<LookupOption>>(emptyList())
    val equipmentStatuses: StateFlow<List<LookupOption>> = _equipmentStatuses.asStateFlow()

    private val _priorities = MutableStateFlow<List<LookupOption>>(emptyList())
    val priorities: StateFlow<List<LookupOption>> = _priorities.asStateFlow()

    private val _uoms = MutableStateFlow<List<LookupOption>>(emptyList())
    val uoms: StateFlow<List<LookupOption>> = _uoms.asStateFlow()

    private val _standardWos = MutableStateFlow<List<LookupOption>>(emptyList())
    val standardWos: StateFlow<List<LookupOption>> = _standardWos.asStateFlow()

    private val _employees = MutableStateFlow<List<LookupOption>>(emptyList())
    val employees: StateFlow<List<LookupOption>> = _employees.asStateFlow()

    private val _stores = MutableStateFlow<List<LookupOption>>(emptyList())
    val stores: StateFlow<List<LookupOption>> = _stores.asStateFlow()

    private val _manufacturers = MutableStateFlow<List<LookupOption>>(emptyList())
    val manufacturers: StateFlow<List<LookupOption>> = _manufacturers.asStateFlow()

    private val _criticalities = MutableStateFlow<List<LookupOption>>(emptyList())
    val criticalities: StateFlow<List<LookupOption>> = _criticalities.asStateFlow()

    private val _ncrStatuses = MutableStateFlow<List<LookupOption>>(emptyList())
    val ncrStatuses: StateFlow<List<LookupOption>> = _ncrStatuses.asStateFlow()

    private val _ncrSeverities = MutableStateFlow<List<LookupOption>>(emptyList())
    val ncrSeverities: StateFlow<List<LookupOption>> = _ncrSeverities.asStateFlow()

    private val _ncrImportances = MutableStateFlow<List<LookupOption>>(emptyList())
    val ncrImportances: StateFlow<List<LookupOption>> = _ncrImportances.asStateFlow()

    private val _trackingTypes = MutableStateFlow<List<LookupOption>>(emptyList())
    val trackingTypes: StateFlow<List<LookupOption>> = _trackingTypes.asStateFlow()

    private val _commodities = MutableStateFlow<List<LookupOption>>(emptyList())
    val commodities: StateFlow<List<LookupOption>> = _commodities.asStateFlow()

    private val _costCodes = MutableStateFlow<List<LookupOption>>(emptyList())
    val costCodes: StateFlow<List<LookupOption>> = _costCodes.asStateFlow()

    private val _tasks = MutableStateFlow<List<LookupOption>>(emptyList())
    val tasks: StateFlow<List<LookupOption>> = _tasks.asStateFlow()

    private val _findings = MutableStateFlow<List<LookupOption>>(emptyList())
    val findings: StateFlow<List<LookupOption>> = _findings.asStateFlow()

    fun setDepartments(list: List<LookupOption>) { _departments.value = list }
    fun setClasses(list: List<LookupOption>) { _classes.value = list }
    fun setWoClasses(list: List<LookupOption>) { _woClasses.value = list }
    fun setEquipmentClasses(list: List<LookupOption>) { _equipmentClasses.value = list }
    fun setPartClasses(list: List<LookupOption>) { _partClasses.value = list }
    fun setNcrClasses(list: List<LookupOption>) { _ncrClasses.value = list }
    fun setCategories(list: List<LookupOption>) { _categories.value = list }
    fun setTrades(list: List<LookupOption>) { _trades.value = list }
    fun setWorkOrderStatuses(list: List<LookupOption>) { _workOrderStatuses.value = list }
    fun setWorkOrderTypes(list: List<LookupOption>) { _workOrderTypes.value = list }
    fun setEquipmentStatuses(list: List<LookupOption>) { _equipmentStatuses.value = list }
    fun setPriorities(list: List<LookupOption>) { _priorities.value = list }
    fun setUoms(list: List<LookupOption>) { _uoms.value = list }
    fun setStandardWos(list: List<LookupOption>) { _standardWos.value = list }
    fun setEmployees(list: List<LookupOption>) { _employees.value = list }
    fun setStores(list: List<LookupOption>) { _stores.value = list }
    fun setManufacturers(list: List<LookupOption>) { _manufacturers.value = list }
    fun setCriticalities(list: List<LookupOption>) { _criticalities.value = list }
    fun setNcrStatuses(list: List<LookupOption>) { _ncrStatuses.value = list }
    fun setNcrSeverities(list: List<LookupOption>) { _ncrSeverities.value = list }
    fun setNcrImportances(list: List<LookupOption>) { _ncrImportances.value = list }
    fun setTrackingTypes(list: List<LookupOption>) { _trackingTypes.value = list }
    fun setCommodities(list: List<LookupOption>) { _commodities.value = list }
    fun setCostCodes(list: List<LookupOption>) { _costCodes.value = list }
    fun setTasks(list: List<LookupOption>) { _tasks.value = list }
    fun setFindings(list: List<LookupOption>) { _findings.value = list }

    fun getDepartmentOptions(): List<LookupOption> = _departments.value
    fun getEquipmentStatusOptions(): List<LookupOption> = _equipmentStatuses.value
    fun getWorkOrderStatusOptions(): List<LookupOption> = _workOrderStatuses.value
    fun getWorkOrderTypeOptions(): List<LookupOption> = _workOrderTypes.value
    fun getClassOptions(): List<LookupOption> = _classes.value
    fun getWoClassOptions(): List<LookupOption> = _woClasses.value
    fun getEquipmentClassOptions(): List<LookupOption> = _equipmentClasses.value
    fun getPartClassOptions(): List<LookupOption> = _partClasses.value
    fun getNcrClassOptions(): List<LookupOption> = _ncrClasses.value
    fun getCategoryOptions(): List<LookupOption> = _categories.value
    fun getPriorityOptions(): List<LookupOption> = _priorities.value
    fun getTradeOptions(): List<LookupOption> = _trades.value
    fun getUomOptions(): List<LookupOption> = _uoms.value
    fun getStandardWoOptions(): List<LookupOption> = _standardWos.value
    fun getEmployeeOptions(): List<LookupOption> = _employees.value
    fun getStoreOptions(): List<LookupOption> = _stores.value
    fun getManufacturerOptions(): List<LookupOption> = _manufacturers.value
    fun getCriticalityOptions(): List<LookupOption> = _criticalities.value
    fun getNcrStatusOptions(): List<LookupOption> = _ncrStatuses.value
    fun getNcrSeverityOptions(): List<LookupOption> = _ncrSeverities.value
    fun getNcrImportanceOptions(): List<LookupOption> = _ncrImportances.value
    fun getTrackingTypeOptions(): List<LookupOption> = _trackingTypes.value
    fun getCommodityOptions(): List<LookupOption> = _commodities.value
    fun getCostCodeOptions(): List<LookupOption> = _costCodes.value
    fun getTaskOptions(): List<LookupOption> = _tasks.value
    fun getFindingOptions(): List<LookupOption> = _findings.value

    private fun catalogFlows(): Map<String, MutableStateFlow<List<LookupOption>>> = mapOf(
        "departments" to _departments,
        "classes" to _classes,
        "woClasses" to _woClasses,
        "equipmentClasses" to _equipmentClasses,
        "partClasses" to _partClasses,
        "ncrClasses" to _ncrClasses,
        "categories" to _categories,
        "trades" to _trades,
        "workOrderStatuses" to _workOrderStatuses,
        "workOrderTypes" to _workOrderTypes,
        "equipmentStatuses" to _equipmentStatuses,
        "priorities" to _priorities,
        "uoms" to _uoms,
        "standardWos" to _standardWos,
        "employees" to _employees,
        "stores" to _stores,
        "manufacturers" to _manufacturers,
        "criticalities" to _criticalities,
        "ncrStatuses" to _ncrStatuses,
        "ncrSeverities" to _ncrSeverities,
        "ncrImportances" to _ncrImportances,
        "trackingTypes" to _trackingTypes,
        "commodities" to _commodities,
        "costCodes" to _costCodes,
        "tasks" to _tasks,
        "findings" to _findings
    )

    fun exportCatalog(): Map<String, List<CachedLookupOption>> {
        return catalogFlows().mapValues { (_, flow) ->
            flow.value.map { CachedLookupOption(code = it.code, description = it.description, extra = it.extra) }
        }.filterValues { it.isNotEmpty() }
    }

    fun importCatalog(catalog: Map<String, List<CachedLookupOption>>) {
        val flows = catalogFlows()
        catalog.forEach { (key, items) ->
            flows[key]?.value = items.map { LookupOption(code = it.code, description = it.description, extra = it.extra) }
        }
    }

    private data class LovFetchSpec(
        val gridName: String,
        val userFunctionName: String,
        val extraParams: Map<String, String> = emptyMap(),
        val codeField: String? = null,
        val descField: String? = null,
        val extraField: String? = null,
        val apply: (List<LookupOption>) -> Unit
    )

    suspend fun refreshAllFromServer(apiClient: EamApiClient): Int {
        var loadedCount = 0
        val specs = listOf(
            LovFetchSpec(
                gridName = "LVMRCS",
                userFunctionName = "WSJOBS",
                extraParams = mapOf("param.showstardepartment" to "false", "param.bypassdeptsecurity" to "false"),
                codeField = "department",
                descField = "des_text",
                apply = ::setDepartments
            ),
            LovFetchSpec(
                gridName = "LVCLAS",
                userFunctionName = "WSJOBS",
                extraParams = mapOf("parameter.rentity" to "EVNT"),
                codeField = "class",
                descField = "des_text",
                apply = ::setWoClasses
            ),
            LovFetchSpec(
                gridName = "LVCLAS",
                userFunctionName = "OSOBJA",
                extraParams = mapOf("parameter.rentity" to "OBJ"),
                codeField = "class",
                descField = "des_text",
                apply = ::setEquipmentClasses
            ),
            LovFetchSpec(
                gridName = "LVCLAS",
                userFunctionName = "SSPART",
                extraParams = mapOf("parameter.rentity" to "PART"),
                codeField = "class",
                descField = "des_text",
                apply = ::setPartClasses
            ),
            LovFetchSpec(
                gridName = "LVCLAS",
                userFunctionName = "OSNCHD",
                extraParams = mapOf("parameter.rentity" to "NCO"),
                codeField = "class",
                descField = "des_text",
                apply = ::setNcrClasses
            ),
            LovFetchSpec(
                gridName = "LVTRADE",
                userFunctionName = "WSJOBS",
                codeField = "trade",
                descField = "description",
                apply = ::setTrades
            ),
            LovFetchSpec(
                gridName = "LVWRSTDRP",
                userFunctionName = "WSJOBS",
                extraParams = mapOf("param.pfunrentity" to "EVNT"),
                codeField = "code",
                descField = "description",
                apply = ::setWorkOrderStatuses
            ),
            LovFetchSpec(
                gridName = "LVGROUPWOTYPE",
                userFunctionName = "WSJOBS",
                codeField = "typecode",
                descField = "codedescription",
                apply = ::setWorkOrderTypes
            ),
            LovFetchSpec(
                gridName = "LVJBPR",
                userFunctionName = "WSJOBS",
                codeField = "priority",
                descField = "description",
                apply = ::setPriorities
            ),
            LovFetchSpec(
                gridName = "LVSTWO",
                userFunctionName = "WSJOBS",
                codeField = "standardwo",
                descField = "standardwodesc",
                apply = ::setStandardWos
            ),
            LovFetchSpec(
                gridName = "LVPERS",
                userFunctionName = "WSJOBS",
                codeField = "personcode",
                descField = "description",
                apply = ::setEmployees
            ),
            LovFetchSpec(
                gridName = "LVCAT",
                userFunctionName = "OSOBJA",
                codeField = "category",
                descField = "categorydesc",
                extraField = "categoryclass",
                apply = ::setCategories
            ),
            LovFetchSpec(
                gridName = "BSAUTH_HDR",
                userFunctionName = "OSOBJA",
                extraParams = mapOf("entity" to "OBJ", "param.fromstatus" to "-"),
                codeField = "tostatus",
                descField = "tostatusdesc",
                apply = ::setEquipmentStatuses
            ),
            LovFetchSpec(
                gridName = "LVMFG",
                userFunctionName = "OSOBJA",
                codeField = "manufacturercode",
                descField = "description",
                apply = ::setManufacturers
            ),
            LovFetchSpec(
                gridName = "BSUCOD_HDR",
                userFunctionName = "BSUCOD",
                extraParams = mapOf("param.entitycode" to "OBCR"),
                codeField = "usercode",
                descField = "usercodedescription",
                apply = ::setCriticalities
            ),
            LovFetchSpec(
                gridName = "LVUOM",
                userFunctionName = "SSPART",
                codeField = "uomcode",
                descField = "description",
                apply = ::setUoms
            ),
            LovFetchSpec(
                gridName = "LVIRSTOR",
                userFunctionName = "SSISSU",
                extraParams = mapOf("param.storefield" to "IR"),
                codeField = "storecode",
                descField = "des_text",
                apply = ::setStores
            ),
            LovFetchSpec(
                gridName = "LVTRACK",
                userFunctionName = "SSPART",
                codeField = "trackingtype",
                descField = "description",
                apply = ::setTrackingTypes
            ),
            LovFetchSpec(
                gridName = "LVCOMM",
                userFunctionName = "SSPART",
                codeField = "commoditycode",
                descField = "description",
                apply = ::setCommodities
            ),
            LovFetchSpec(
                gridName = "BSAUTH_HDR",
                userFunctionName = "OSNCHD",
                extraParams = mapOf("entity" to "NOCF", "param.fromstatus" to "-"),
                codeField = "tostatus",
                descField = "tostatusdesc",
                apply = ::setNcrStatuses
            ),
            LovFetchSpec(
                gridName = "LVALLCODES",
                userFunctionName = "OSNCHD",
                extraParams = mapOf("parameter.rtype" to "SEVE"),
                codeField = "code",
                descField = "description",
                apply = ::setNcrSeverities
            ),
            LovFetchSpec(
                gridName = "LVALLCODES",
                userFunctionName = "OSNCHD",
                extraParams = mapOf("parameter.rtype" to "IMPT"),
                codeField = "code",
                descField = "description",
                apply = ::setNcrImportances
            ),
            LovFetchSpec(
                gridName = "LVCSTC",
                userFunctionName = "WSJOBS",
                codeField = "costcode",
                descField = "costcodedescription",
                apply = ::setCostCodes
            ),
            LovFetchSpec(
                gridName = "LVTASK",
                userFunctionName = "WSJOBS",
                codeField = "task",
                descField = "description",
                apply = ::setTasks
            ),
            LovFetchSpec(
                gridName = "ISFIND",
                userFunctionName = "WSJOBS",
                codeField = "findingcode",
                descField = "findingdesc",
                apply = ::setFindings
            )
        )

        specs.forEach { spec ->
            runCatching {
                val options = apiClient.fetchLov(
                    lovGridName = spec.gridName,
                    extraParams = spec.extraParams,
                    userFunctionName = spec.userFunctionName,
                    codeField = spec.codeField,
                    descField = spec.descField,
                    extraField = spec.extraField
                )
                if (options.isNotEmpty()) {
                    spec.apply(options)
                    loadedCount += options.size
                }
            }
        }

        val combinedClasses = (_woClasses.value + _equipmentClasses.value + _partClasses.value + _ncrClasses.value)
            .distinctBy { "${it.code}:${it.description}" }
        if (combinedClasses.isNotEmpty()) {
            setClasses(combinedClasses)
        } else {
            runCatching {
                apiClient.fetchLov("LVCLAS", userFunctionName = "WSJOBS", codeField = "class", descField = "des_text")
                    .takeIf { it.isNotEmpty() }
                    ?.let { setClasses(it) }
            }
        }

        return loadedCount
    }

    fun clearAll() {
        catalogFlows().values.forEach { it.value = emptyList() }
    }
}
