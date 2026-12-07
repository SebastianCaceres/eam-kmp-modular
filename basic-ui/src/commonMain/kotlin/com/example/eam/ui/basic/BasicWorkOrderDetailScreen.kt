package com.example.eam.ui.basic

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kotlin_cern_light_offline_rewrite.model.Activity
import com.example.kotlin_cern_light_offline_rewrite.model.AdditionalCost
import com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem
import com.example.kotlin_cern_light_offline_rewrite.model.LaborBooking
import com.example.kotlin_cern_light_offline_rewrite.model.MeterReading
import com.example.kotlin_cern_light_offline_rewrite.model.PartUsageEntry
import com.example.kotlin_cern_light_offline_rewrite.model.SyncStatus
import com.example.kotlin_cern_light_offline_rewrite.model.Watcher
import com.example.kotlin_cern_light_offline_rewrite.repository.WorkOrderRepository
import com.example.kotlin_cern_light_offline_rewrite.storage.LookupProvider
import kotlinx.coroutines.launch

private enum class BasicWoSection(val label: String) {
    ALL("ALL"),
    GENERAL("GENERAL"),
    CHECKLISTS("CHECKLISTS"),
    LABOR("LABOR"),
    PARTS("PARTS"),
    COSTS("COSTS"),
    METERS("METERS"),
    WATCH("WATCH"),
    NCRS("NCRS"),
    COMMENTS("COMMENTS"),
    CUSTOM("CUSTOM")
}

@Composable
fun BasicWorkOrderDetailScreen(
    repository: WorkOrderRepository,
    workOrderCode: String,
    currentUser: String,
    isOnline: Boolean,
    onOpenWorkOrder: (String) -> Unit,
    onOpenNcr: (String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val workOrderMap by repository.storage.workOrders.collectAsState()
    val ncrsMap by repository.storage.ncrs.collectAsState()
    val entityCommentsList by repository.storage.entityComments.collectAsState()
    val wo = workOrderMap[workOrderCode]

    val equipmentMap by repository.equipmentMap.collectAsState()
    val partsMap by repository.parts.collectAsState()
    val lotsMap by repository.partLots.collectAsState()
    val equipmentOptions = remember(equipmentMap) { LookupProvider.getEquipmentOptions(repository.storage) }
    val partOptions = remember(partsMap) { LookupProvider.getPartOptions(repository.storage) }
    val departments by LookupProvider.departments.collectAsState()
    val woStatuses by LookupProvider.workOrderStatuses.collectAsState()
    val woTypes by LookupProvider.workOrderTypes.collectAsState()
    val priorities by LookupProvider.priorities.collectAsState()
    val standardWos by LookupProvider.standardWos.collectAsState()
    val employees by LookupProvider.employees.collectAsState()
    val trades by LookupProvider.trades.collectAsState()
    val stores by LookupProvider.stores.collectAsState()

    val refreshLovs: (() -> Unit)? = if (isOnline) {
        { scope.launch { runCatching { LookupProvider.refreshAllFromServer(repository.apiClient) } } }
    } else null

    var activeSection by remember { mutableStateOf(BasicWoSection.ALL) }
    var description by remember(workOrderCode, wo?.description) { mutableStateOf(wo?.description.orEmpty()) }
    var equipmentCode by remember(workOrderCode, wo?.equipmentCode) { mutableStateOf(wo?.equipmentCode.orEmpty()) }
    var department by remember(workOrderCode, wo?.department) { mutableStateOf(wo?.department.orEmpty()) }
    var status by remember(workOrderCode, wo?.status) { mutableStateOf(wo?.status.orEmpty()) }
    var priority by remember(workOrderCode, wo?.priority) { mutableStateOf(wo?.priority.orEmpty()) }
    var woType by remember(workOrderCode, wo?.type) { mutableStateOf(wo?.type.orEmpty()) }
    var standardWo by remember(workOrderCode, wo?.standardWo) { mutableStateOf(wo?.standardWo.orEmpty()) }
    var schedStart by remember(workOrderCode, wo?.scheduledStart) { mutableStateOf(wo?.scheduledStart.orEmpty()) }
    var schedEnd by remember(workOrderCode, wo?.scheduledEnd) { mutableStateOf(wo?.scheduledEnd.orEmpty()) }
    var assignedTo by remember(workOrderCode, wo?.assignedTo) { mutableStateOf(wo?.assignedTo.orEmpty()) }
    var customFields by remember(workOrderCode, wo?.customFields) { mutableStateOf(wo?.customFields.orEmpty()) }

    // Labor
    var laborPerson by remember { mutableStateOf(currentUser.ifBlank { "ADMIN" }) }
    var laborHours by remember { mutableStateOf("1.0") }
    var laborTrade by remember { mutableStateOf("") }

    // Part Usage
    var usageTxType by remember { mutableStateOf("ISSUE") }
    var usagePartCode by remember { mutableStateOf("") }
    var usageLotCode by remember { mutableStateOf("") }
    var usageStore by remember { mutableStateOf("MAIN") }
    var usageBin by remember { mutableStateOf("") }
    var usageQty by remember { mutableStateOf("1") }

    // Additional Cost
    var costDesc by remember { mutableStateOf("") }
    var costType by remember { mutableStateOf("MISC") }
    var costQty by remember { mutableStateOf("1") }
    var costAmount by remember { mutableStateOf("") }

    // Meter Reading
    var meterName by remember { mutableStateOf("") }
    var meterVal by remember { mutableStateOf("") }
    var meterUom by remember { mutableStateOf("") }

    // Watchlist & Comments
    var watcherUser by remember { mutableStateOf("") }
    var commentText by remember { mutableStateOf("") }

    var isLoading by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    LaunchedEffect(workOrderCode, isOnline) {
        if (isOnline && workOrderCode.isNotBlank()) {
            isLoading = true
            runCatching { repository.fetchWorkOrderDetails(workOrderCode) }.onSuccess { full ->
                if (full != null) repository.storage.putWorkOrder(full, recordMutation = false)
            }
            if (departments.isEmpty()) {
                runCatching { LookupProvider.refreshAllFromServer(repository.apiClient) }
            }
            isLoading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BasicColors.Chassis)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BasicTopBar(
            title = "WORK ORDER ${workOrderCode.ifBlank { "(LOCAL)" }}",
            subtitle = if (isLoading) "SYNCING DETAILS..." else "WORK ORDER DETAIL",
            isOnline = isOnline,
            onBack = onBack
        )

        if (wo == null) {
            BasicStatusBanner(message = "Work order '$workOrderCode' not found in local cache.", isError = true)
            return@Column
        }

        // Section Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BasicWoSection.entries.forEach { sec ->
                val selected = activeSection == sec
                OutlinedButton(
                    onClick = { activeSection = sec },
                    border = BorderStroke(1.5.dp, if (selected) BasicColors.Amber else BasicColors.Bezel),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = sec.label,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = if (selected) BasicColors.Amber else BasicColors.TextMuted
                    )
                }
            }
        }

        if (statusMessage != null) {
            BasicStatusBanner(message = statusMessage!!, isError = isError, isSuccess = !isError)
        }

        fun show(sec: BasicWoSection): Boolean = activeSection == BasicWoSection.ALL || activeSection == sec

        if (show(BasicWoSection.GENERAL)) {
            BasicPanel(title = "GENERAL / DETAILS / SCHEDULING") {
                DetailRow("CODE", wo.code)
                DetailRow("ORG", wo.organization.ifBlank { "*" })
                BasicField(
                    label = "DESCRIPTION *",
                    value = description,
                    onValueChange = { description = it; statusMessage = null },
                    placeholder = "Work order description"
                )
                BasicLookupField("EQUIPMENT", equipmentCode, { equipmentCode = it }, equipmentOptions, "e.g. EQ-1001", refreshLovs)
                BasicLookupField("DEPARTMENT", department, { department = it }, departments, "e.g. MAINT", refreshLovs)
                BasicLookupField("STATUS", status, { status = it; statusMessage = null }, woStatuses, "R / IP / C", refreshLovs)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("R", "IP", "C").forEach { code ->
                        OutlinedButton(
                            onClick = { status = code; statusMessage = null },
                            border = BorderStroke(1.dp, if (status == code) BasicColors.Amber else BasicColors.Bezel),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = code,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = if (status == code) BasicColors.Amber else BasicColors.TextPrimary
                            )
                        }
                    }
                }
                BasicLookupField("PRIORITY", priority, { priority = it }, priorities, "HIGH / MED / LOW", refreshLovs)
                BasicLookupField("TYPE", woType, { woType = it }, woTypes, "PM / CM / BR", refreshLovs)
                BasicLookupField("STANDARD WO", standardWo, { standardWo = it }, standardWos, "Standard WO", refreshLovs)
                BasicField("SCHEDULED START", schedStart, { schedStart = it }, "YYYY-MM-DD")
                BasicField("SCHEDULED END", schedEnd, { schedEnd = it }, "YYYY-MM-DD")
                BasicLookupField("ASSIGNED TO", assignedTo, { assignedTo = it }, employees, currentUser.uppercase(), refreshLovs)

                BasicPrimaryButton(
                    text = if (isOnline) "SAVE & SYNC" else "SAVE OFFLINE",
                    accentColor = BasicColors.Green,
                    onClick = {
                        val invalid = buildList {
                            if (!isLovValueValid(equipmentCode, equipmentOptions)) add("EQUIPMENT")
                            if (!isLovValueValid(department, departments)) add("DEPARTMENT")
                            if (!isLovValueValid(status, woStatuses)) add("STATUS")
                            if (!isLovValueValid(priority, priorities)) add("PRIORITY")
                            if (!isLovValueValid(woType, woTypes)) add("TYPE")
                            if (!isLovValueValid(standardWo, standardWos)) add("STANDARD WO")
                            if (!isLovValueValid(assignedTo, employees)) add("ASSIGNED TO")
                        }
                        if (invalid.isNotEmpty()) {
                            isError = true
                            statusMessage = "INVALID LOV VALUE(S): ${invalid.joinToString(", ")}"
                            return@BasicPrimaryButton
                        }
                        val updated = wo.copy(
                            description = description.trim().ifBlank { wo.description },
                            equipmentCode = equipmentCode.trim().ifBlank { null },
                            department = department.trim().ifBlank { null },
                            status = status.trim().ifBlank { wo.status },
                            priority = priority.trim().ifBlank { null },
                            type = woType.trim().ifBlank { wo.type },
                            standardWo = standardWo.trim().ifBlank { null },
                            scheduledStart = schedStart.trim().ifBlank { null },
                            scheduledEnd = schedEnd.trim().ifBlank { null },
                            assignedTo = assignedTo.trim().ifBlank { null },
                            customFields = customFields
                        )
                        repository.saveWorkOrder(updated)
                        if (isOnline) repository.syncNow()
                        isError = false
                        statusMessage = if (isOnline) "SAVED & QUEUED FOR SYNC" else "SAVED TO LOCAL OUTBOX"
                    }
                )
            }
        }

        if (show(BasicWoSection.CHECKLISTS)) {
            val totalChk = wo.activities.sumOf { it.checklists.size }
            val doneChk = wo.activities.sumOf { it.checklists.count { c -> c.completed } }
            BasicPanel(title = "ACTIVITIES & CHECKLISTS ($doneChk/$totalChk)") {
                if (wo.activities.isEmpty()) {
                    Text("No activities or checklist items.", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = BasicColors.TextMuted)
                    BasicPrimaryButton(
                        text = "+ ADD DEFAULT ACTIVITY & CHECKLISTS",
                        accentColor = BasicColors.Cyan,
                        onClick = {
                            val defaultAct = Activity(
                                activityCode = "10",
                                description = "General Inspection & Maintenance",
                                trade = wo.woClass ?: "MECH",
                                estimatedHours = 2.0,
                                checklists = listOf(
                                    ChecklistItem(10, "Initial visual inspection & safety check", "01", true, false, equipmentCode = wo.equipmentCode),
                                    ChecklistItem(20, "Operating parameters within nominal tolerance", "02", true, false, equipmentCode = wo.equipmentCode)
                                )
                            )
                            repository.saveWorkOrder(wo.copy(activities = listOf(defaultAct)))
                            isError = false
                            statusMessage = "DEFAULT ACTIVITY ADDED"
                        }
                    )
                } else {
                    wo.activities.forEach { act ->
                        Text(
                            text = "ACT ${act.activityCode}: ${act.description} (${act.trade ?: "-"})",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = BasicColors.Cyan
                        )
                        act.checklists.forEach { chk ->
                            BasicChecklistRow(
                                chk = chk,
                                onUpdate = { completed, yesNo, num, finding ->
                                    repository.saveChecklistResult(wo.code, act.activityCode, chk.sequence, completed, yesNo, num, finding, currentUser)
                                },
                                onCreateFollowUp = {
                                    val followUp = repository.createFollowUpWorkOrder(wo.code, act.activityCode, chk.sequence)
                                    isError = false
                                    statusMessage = "FOLLOW-UP WO CREATED: ${followUp.code}"
                                },
                                onOpenFollowUp = onOpenWorkOrder
                            )
                        }
                    }
                }
            }
        }

        if (show(BasicWoSection.LABOR)) {
            BasicPanel(title = "BOOK LABOR") {
                BasicLookupField("PERSON", laborPerson, { laborPerson = it }, employees, currentUser.uppercase(), refreshLovs)
                BasicField("HOURS", laborHours, { laborHours = it }, "1.0", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                BasicLookupField("TRADE", laborTrade, { laborTrade = it }, trades, "MECH", refreshLovs)
                BasicPrimaryButton(
                    text = "BOOK LABOR HOURS",
                    accentColor = BasicColors.Amber,
                    onClick = {
                        val h = laborHours.toDoubleOrNull() ?: 1.0
                        repository.bookLabor(
                            LaborBooking(
                                workOrderCode = wo.code,
                                activityCode = wo.activities.firstOrNull()?.activityCode ?: "10",
                                person = laborPerson.trim().ifBlank { currentUser },
                                hours = h,
                                trade = laborTrade.trim().ifBlank { null },
                                date = schedStart.ifBlank { "2026-11-18" }
                            )
                        )
                        if (isOnline) repository.syncNow()
                        isError = false
                        statusMessage = "LABOR BOOKED (${h}h)"
                    }
                )
            }
        }

        if (show(BasicWoSection.PARTS)) {
            val defaultAct = if (wo.activities.size == 1) wo.activities.first().activityCode else "10"
            val lotOptions = remember(usagePartCode, usageTxType, lotsMap) {
                LookupProvider.getPartUsageLotOptions(repository.storage, usagePartCode.trim().ifBlank { null }, usageTxType)
            }
            BasicPanel(title = "PART USAGE (${wo.partUsages.size})") {
                wo.partUsages.forEach { u ->
                    Text(
                        text = "${u.transactionType}: ${u.partCode} x${u.quantity} (Store: ${u.storeCode.ifBlank { "-" }})",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = BasicColors.TextPrimary
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("ISSUE", "RETURN").forEach { mode ->
                        val active = usageTxType == mode
                        OutlinedButton(
                            onClick = { usageTxType = mode },
                            border = BorderStroke(1.5.dp, if (active) BasicColors.Amber else BasicColors.Bezel),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(mode, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = if (active) BasicColors.Amber else BasicColors.TextMuted)
                        }
                    }
                }
                BasicLookupField("PART CODE", usagePartCode, { usagePartCode = it }, partOptions, "e.g. PART-01", refreshLovs)
                BasicLookupField("LOT", usageLotCode, { usageLotCode = it }, lotOptions, "Lot code", refreshLovs)
                BasicLookupField("STORE", usageStore, { usageStore = it }, stores, "MAIN", refreshLovs)
                BasicField("BIN", usageBin, { usageBin = it }, "Bin")
                BasicField("QTY", usageQty, { usageQty = it }, "1", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                BasicPrimaryButton(
                    text = "SUBMIT PART TRANSACTION",
                    accentColor = BasicColors.Cyan,
                    enabled = usagePartCode.isNotBlank(),
                    onClick = {
                        val qty = usageQty.toDoubleOrNull() ?: 1.0
                        repository.addPartUsage(
                            wo.code,
                            PartUsageEntry(
                                id = "PU-${(1000..9999).random()}",
                                workOrderCode = wo.code,
                                activityCode = defaultAct,
                                transactionType = usageTxType,
                                storeCode = usageStore.trim(),
                                bin = usageBin.trim(),
                                partCode = usagePartCode.trim(),
                                lotCode = usageLotCode.trim().ifBlank { null },
                                assetCode = wo.equipmentCode,
                                quantity = qty
                            )
                        )
                        if (isOnline) repository.syncNow()
                        usagePartCode = ""
                        usageLotCode = ""
                        isError = false
                        statusMessage = "PART TRANSACTION RECORDED"
                    }
                )
            }
        }

        if (show(BasicWoSection.COSTS)) {
            BasicPanel(title = "ADDITIONAL COSTS (${wo.additionalCosts.size})") {
                wo.additionalCosts.forEach { ac ->
                    Text(
                        text = "${ac.costDescription}: ${ac.quantity} x ${ac.cost} (${ac.costType})",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = BasicColors.TextPrimary
                    )
                }
                BasicField("COST DESCRIPTION *", costDesc, { costDesc = it }, "Tooling / service")
                BasicField("COST TYPE", costType, { costType = it }, "MISC")
                BasicField("QTY", costQty, { costQty = it }, "1", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                BasicField("AMOUNT", costAmount, { costAmount = it }, "0.00", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                BasicPrimaryButton(
                    text = "ADD ADDITIONAL COST",
                    accentColor = BasicColors.Amber,
                    enabled = costDesc.isNotBlank() && costAmount.toDoubleOrNull() != null,
                    onClick = {
                        val amt = costAmount.toDoubleOrNull() ?: return@BasicPrimaryButton
                        repository.addAdditionalCost(
                            wo.code,
                            AdditionalCost(
                                id = "ACO-${(1000..9999).random()}",
                                workOrderCode = wo.code,
                                activityCode = wo.activities.firstOrNull()?.activityCode ?: "10",
                                costDescription = costDesc.trim(),
                                costType = costType.trim().ifBlank { "MISC" },
                                costTypeDisplay = costType.trim().ifBlank { "MISC" },
                                quantity = costQty.toDoubleOrNull() ?: 1.0,
                                cost = amt
                            )
                        )
                        if (isOnline) repository.syncNow()
                        costDesc = ""
                        costAmount = ""
                        isError = false
                        statusMessage = "ADDITIONAL COST ADDED"
                    }
                )
            }
        }

        if (show(BasicWoSection.METERS)) {
            BasicPanel(title = "METER READINGS") {
                BasicField("METER NAME", meterName, { meterName = it }, "MTR-01")
                BasicField("READING VALUE", meterVal, { meterVal = it }, "0.0", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                BasicField("UOM", meterUom, { meterUom = it }, "HRS / KM")
                BasicPrimaryButton(
                    text = "RECORD READING",
                    accentColor = BasicColors.Cyan,
                    enabled = meterVal.toDoubleOrNull() != null && !wo.equipmentCode.isNullOrBlank(),
                    onClick = {
                        val r = meterVal.toDoubleOrNull() ?: return@BasicPrimaryButton
                        val eq = wo.equipmentCode ?: return@BasicPrimaryButton
                        repository.addMeterReading(
                            MeterReading(
                                equipmentCode = eq,
                                meter = meterName.trim().ifBlank { "MTR-01" },
                                reading = r,
                                uom = meterUom.trim().ifBlank { "EA" },
                                date = "2026-11-18",
                                workOrderCode = wo.code
                            )
                        )
                        if (isOnline) repository.syncNow()
                        meterVal = ""
                        isError = false
                        statusMessage = "METER READING RECORDED"
                    }
                )
            }
        }

        if (show(BasicWoSection.WATCH)) {
            BasicPanel(title = "WATCHLIST (${wo.watchers.size})") {
                wo.watchers.forEach { w ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${w.userCode} (${w.userDesc})", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = BasicColors.TextPrimary)
                        Text(
                            text = "[REMOVE]",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = BasicColors.Red,
                            modifier = Modifier.clickable { repository.removeWatcher(wo.code, w.userCode) }
                        )
                    }
                }
                BasicLookupField("ADD WATCHER", watcherUser, { watcherUser = it }, employees, currentUser.uppercase(), refreshLovs)
                BasicPrimaryButton(
                    text = "SUBSCRIBE WATCHER",
                    accentColor = BasicColors.Cyan,
                    enabled = watcherUser.isNotBlank(),
                    onClick = {
                        val code = watcherUser.trim().uppercase()
                        repository.addWatcher(wo.code, Watcher(code, code))
                        watcherUser = ""
                        isError = false
                        statusMessage = "WATCHER ADDED: $code"
                    }
                )
            }
        }

        if (show(BasicWoSection.NCRS)) {
            val relatedNcrs = remember(ncrsMap, wo.code, wo.equipmentCode) {
                ncrsMap.values.filter {
                    it.workOrderCode == wo.code || (!wo.equipmentCode.isNullOrBlank() && it.equipmentCode == wo.equipmentCode)
                }
            }
            BasicPanel(title = "NON-CONFORMITIES (${relatedNcrs.size})") {
                if (relatedNcrs.isEmpty()) {
                    Text("No NCRs linked to this Work Order or Equipment.", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = BasicColors.TextMuted)
                } else {
                    relatedNcrs.forEach { ncr ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenNcr(ncr.code) }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${ncr.code}: ${ncr.description}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = BasicColors.Amber)
                            Text("[OPEN >]", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = BasicColors.Cyan)
                        }
                    }
                }
            }
        }

        if (show(BasicWoSection.COMMENTS)) {
            val evntComments = remember(entityCommentsList, wo.code) {
                entityCommentsList.filter { it.entityType == "EVNT" && it.entityCode == wo.code }
            }
            BasicPanel(title = "COMMENTS (${maxOf(wo.comments.size, evntComments.size)})") {
                if (evntComments.isNotEmpty()) {
                    evntComments.forEach { c ->
                        Text("[${c.user.ifBlank { "-" }}] ${c.text}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = BasicColors.TextPrimary)
                    }
                } else {
                    wo.comments.forEach { c ->
                        Text("[${c.user.ifBlank { "-" }}] ${c.text}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = BasicColors.TextPrimary)
                    }
                }
                BasicField("ADD COMMENT", commentText, { commentText = it }, "Enter note...")
                BasicPrimaryButton(
                    text = "POST COMMENT",
                    accentColor = BasicColors.Cyan,
                    enabled = commentText.isNotBlank(),
                    onClick = {
                        repository.addComment(wo.code, commentText.trim())
                        if (isOnline) repository.syncNow()
                        commentText = ""
                        isError = false
                        statusMessage = "COMMENT ADDED"
                    }
                )
            }
        }

        if (show(BasicWoSection.CUSTOM) && customFields.isNotEmpty()) {
            BasicPanel(title = "CUSTOM FIELDS (${customFields.size})") {
                customFields.forEachIndexed { idx, cf ->
                    BasicField(
                        label = cf.label,
                        value = cf.value,
                        onValueChange = { newVal ->
                            customFields = customFields.toMutableList().apply { set(idx, cf.copy(value = newVal)) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BasicPanel(title: String, content: @Composable () -> Unit) {
    Surface(
        color = BasicColors.Panel,
        border = BorderStroke(2.dp, BasicColors.Bezel),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = BasicColors.Amber
            )
            content()
        }
    }
}

@Composable
private fun BasicChecklistRow(
    chk: ChecklistItem,
    onUpdate: (completed: Boolean, yesNo: String?, num: Double?, finding: String?) -> Unit,
    onCreateFollowUp: () -> Unit,
    onOpenFollowUp: (String) -> Unit
) {
    var numInput by remember(chk.numericValue) { mutableStateOf(chk.numericValue?.toString() ?: "") }
    var findingInput by remember(chk.finding) { mutableStateOf(chk.finding ?: "") }

    Surface(
        color = BasicColors.Chassis,
        border = BorderStroke(1.dp, BasicColors.Bezel),
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = "${chk.sequence}. ${chk.description}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = BasicColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (chk.completed) {
                    Text(
                        text = if (chk.syncStatus == SyncStatus.SYNCED) "SYNCED" else "OUTBOX",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = if (chk.syncStatus == SyncStatus.SYNCED) BasicColors.Green else BasicColors.Amber
                    )
                }
            }
            when {
                chk.type == "01" || (chk.type == "02" && chk.uom.isNullOrBlank()) -> {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onUpdate(true, "Y", null, chk.finding) },
                            border = BorderStroke(1.dp, if (chk.yesNo == "Y") BasicColors.Green else BasicColors.Bezel),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("YES/PASS", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = if (chk.yesNo == "Y") BasicColors.Green else BasicColors.TextMuted)
                        }
                        OutlinedButton(
                            onClick = { onUpdate(true, "N", null, chk.finding) },
                            border = BorderStroke(1.dp, if (chk.yesNo == "N") BasicColors.Red else BasicColors.Bezel),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("NO/FAIL", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = if (chk.yesNo == "N") BasicColors.Red else BasicColors.TextMuted)
                        }
                    }
                }
                chk.type == "02" || chk.type == "04" -> {
                    BasicField(
                        label = "MEASUREMENT ${chk.uom?.let { "($it)" } ?: ""}",
                        value = numInput,
                        onValueChange = {
                            numInput = it
                            it.toDoubleOrNull()?.let { n -> onUpdate(true, null, n, chk.finding) }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
                else -> {
                    BasicField("FINDING", findingInput, { findingInput = it }, "Notes")
                    OutlinedButton(onClick = { onUpdate(findingInput.isNotBlank(), null, null, findingInput) }) {
                        Text("SAVE FINDING", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = BasicColors.Cyan)
                    }
                }
            }
            if (!chk.followUpWoCode.isNullOrBlank()) {
                Text(
                    text = "FOLLOW-UP WO: #${chk.followUpWoCode} >",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = BasicColors.Cyan,
                    modifier = Modifier.clickable { onOpenFollowUp(chk.followUpWoCode!!) }
                )
            } else {
                OutlinedButton(onClick = onCreateFollowUp) {
                    Text("+ FOLLOW-UP WO", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = BasicColors.Amber)
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = BasicColors.TextMuted
        )
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = BasicColors.TextPrimary
        )
    }
}
