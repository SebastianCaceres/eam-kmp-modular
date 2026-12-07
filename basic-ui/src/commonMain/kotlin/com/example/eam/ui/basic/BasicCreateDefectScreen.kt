package com.example.eam.ui.basic

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kotlin_cern_light_offline_rewrite.model.LookupOption
import com.example.kotlin_cern_light_offline_rewrite.model.NcrObservation
import com.example.kotlin_cern_light_offline_rewrite.model.NonConformity
import com.example.kotlin_cern_light_offline_rewrite.repository.WorkOrderRepository
import com.example.kotlin_cern_light_offline_rewrite.storage.LookupProvider
import kotlinx.coroutines.launch

@Composable
fun BasicCreateDefectScreen(
    repository: WorkOrderRepository,
    username: String,
    isOnline: Boolean,
    onSelectNcr: (String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val ncrsMap by repository.storage.ncrs.collectAsState()
    val equipmentMap by repository.equipmentMap.collectAsState()
    val locationsMap by repository.locations.collectAsState()
    val equipmentOptions = remember(equipmentMap) { LookupProvider.getEquipmentOptions(repository.storage) }
    val locationOptions = remember(locationsMap) { LookupProvider.getLocationOptions(repository.storage) }
    val departments by LookupProvider.departments.collectAsState()
    val ncrSeverities by LookupProvider.ncrSeverities.collectAsState()
    val ncrImportances by LookupProvider.ncrImportances.collectAsState()
    val refreshLovs: (() -> Unit)? = if (isOnline) {
        { scope.launch { runCatching { LookupProvider.refreshAllFromServer(repository.apiClient) } } }
    } else null

    LaunchedEffect(isOnline) {
        if (isOnline && departments.isEmpty()) {
            runCatching { LookupProvider.refreshAllFromServer(repository.apiClient) }
        }
    }

    var showList by remember { mutableStateOf(false) }
    var description by remember { mutableStateOf("") }
    var equipmentCode by remember { mutableStateOf("") }
    var locationCode by remember { mutableStateOf("") }
    var departmentCode by remember { mutableStateOf("") }
    var severity by remember { mutableStateOf("LOW") }
    var importance by remember { mutableStateOf("LOW") }
    var note by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BasicColors.Chassis)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BasicTopBar(
            title = "NON-CONFORMITIES",
            subtitle = "DEFECT / NCR (${ncrsMap.size})",
            isOnline = isOnline,
            onBack = onBack
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { showList = false },
                border = BorderStroke(1.5.dp, if (!showList) BasicColors.Amber else BasicColors.Bezel),
                modifier = Modifier.weight(1f)
            ) {
                Text("NEW DEFECT", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = if (!showList) BasicColors.Amber else BasicColors.TextMuted)
            }
            OutlinedButton(
                onClick = { showList = true },
                border = BorderStroke(1.5.dp, if (showList) BasicColors.Cyan else BasicColors.Bezel),
                modifier = Modifier.weight(1f)
            ) {
                Text("SAVED NCRS (${ncrsMap.size})", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = if (showList) BasicColors.Cyan else BasicColors.TextMuted)
            }
        }

        if (showList) {
            val ncrs = remember(ncrsMap) { ncrsMap.values.sortedByDescending { it.code } }
            if (ncrs.isEmpty()) {
                BasicStatusBanner(message = "No NCRs cached locally.")
            } else {
                ncrs.forEach { ncr ->
                    Surface(
                        onClick = { onSelectNcr(ncr.code) },
                        color = BasicColors.Panel,
                        border = BorderStroke(1.5.dp, BasicColors.Bezel),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(ncr.code.ifBlank { "(LOCAL)" }, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = BasicColors.Amber)
                                Text("${ncr.status} | SEV: ${ncr.severity}", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = BasicColors.Green)
                            }
                            Text(ncr.description, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = BasicColors.TextPrimary)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("EQP: ${ncr.equipmentCode.ifBlank { "-" }} | OBS: ${ncr.observations.size}", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = BasicColors.TextMuted)
                                Text("[OPEN >]", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = BasicColors.Cyan)
                            }
                        }
                    }
                }
            }
            return@Column
        }

        Surface(
            color = BasicColors.Panel,
            border = BorderStroke(2.dp, BasicColors.Bezel),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BasicField(
                    label = "DESCRIPTION *",
                    value = description,
                    onValueChange = { description = it; statusMessage = null },
                    placeholder = "Describe the defect"
                )
                BasicLookupField("EQUIPMENT CODE", equipmentCode, { equipmentCode = it }, equipmentOptions, "e.g. EQ-1001", refreshLovs)
                BasicLookupField("LOCATION CODE", locationCode, { locationCode = it }, locationOptions, "e.g. LOC-01", refreshLovs)
                BasicLookupField("DEPARTMENT", departmentCode, { departmentCode = it }, departments, "e.g. MAINT", refreshLovs)
                BasicLookupField("SEVERITY", severity, { severity = it }, ncrSeverities, "LOW / MED / HIGH", refreshLovs)
                BasicLookupField("IMPORTANCE", importance, { importance = it }, ncrImportances, "LOW / MED / HIGH", refreshLovs)
                BasicField("NOTES", note, { note = it }, "Additional observations", singleLine = false, minLines = 3)

                if (statusMessage != null) {
                    BasicStatusBanner(message = statusMessage!!, isError = isError, isSuccess = !isError)
                }

                BasicPrimaryButton(
                    text = if (isSaving) "SAVING DEFECT..." else "SAVE DEFECT",
                    accentColor = BasicColors.Red,
                    enabled = !isSaving && description.isNotBlank(),
                    onClick = {
                        val invalidFields = buildList {
                            if (!isLovValueValid(equipmentCode, equipmentOptions)) add("EQUIPMENT CODE")
                            if (!isLovValueValid(locationCode, locationOptions)) add("LOCATION CODE")
                            if (!isLovValueValid(departmentCode, departments)) add("DEPARTMENT")
                            if (!isLovValueValid(severity, ncrSeverities)) add("SEVERITY")
                            if (!isLovValueValid(importance, ncrImportances)) add("IMPORTANCE")
                        }
                        if (invalidFields.isNotEmpty()) {
                            isError = true
                            statusMessage = "INVALID LOV VALUE(S): ${invalidFields.joinToString(", ")}"
                            return@BasicPrimaryButton
                        }
                        isSaving = true
                        statusMessage = null
                        isError = false
                        val ncr = NonConformity(
                            code = "",
                            description = description.trim(),
                            equipmentCode = equipmentCode.trim(),
                            locationCode = locationCode.trim().ifBlank { null },
                            departmentCode = departmentCode.trim(),
                            severity = severity.trim(),
                            importance = importance.trim(),
                            note = note.trim().ifBlank { null },
                            reportedBy = username.uppercase(),
                            status = "O"
                        )
                        scope.launch {
                            runCatching { repository.saveNcr(ncr) }.onSuccess {
                                isSaving = false
                                isError = false
                                statusMessage = "DEFECT SAVED LOCALLY${if (isOnline) " & QUEUED FOR SYNC" else " (OFFLINE)"}"
                                description = ""
                                note = ""
                            }.onFailure { e ->
                                isSaving = false
                                isError = true
                                statusMessage = "SAVE FAILED: ${e.message ?: "Unknown error"}"
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun BasicNcrDetailScreen(
    repository: WorkOrderRepository,
    ncrCode: String,
    currentUser: String,
    isOnline: Boolean,
    onOpenWorkOrder: (String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val ncrsMap by repository.storage.ncrs.collectAsState()
    val woMap by repository.storage.workOrders.collectAsState()
    val entityComments by repository.storage.entityComments.collectAsState()
    val ncr = ncrsMap[ncrCode]

    val equipmentMap by repository.equipmentMap.collectAsState()
    val equipmentOptions = remember(equipmentMap) { LookupProvider.getEquipmentOptions(repository.storage) }
    val woOptions = remember(woMap) { woMap.values.map { LookupOption(it.code, it.description, it.status) } }
    val departments by LookupProvider.departments.collectAsState()
    val ncrStatuses by LookupProvider.ncrStatuses.collectAsState()
    val ncrSeverities by LookupProvider.ncrSeverities.collectAsState()
    val ncrImportances by LookupProvider.ncrImportances.collectAsState()
    val refreshLovs: (() -> Unit)? = if (isOnline) {
        { scope.launch { runCatching { LookupProvider.refreshAllFromServer(repository.apiClient) } } }
    } else null

    var description by remember(ncrCode, ncr?.description) { mutableStateOf(ncr?.description.orEmpty()) }
    var status by remember(ncrCode, ncr?.status) { mutableStateOf(ncr?.status.orEmpty()) }
    var severity by remember(ncrCode, ncr?.severity) { mutableStateOf(ncr?.severity.orEmpty()) }
    var importance by remember(ncrCode, ncr?.importance) { mutableStateOf(ncr?.importance.orEmpty()) }
    var department by remember(ncrCode, ncr?.departmentCode) { mutableStateOf(ncr?.departmentCode.orEmpty()) }
    var equipmentCode by remember(ncrCode, ncr?.equipmentCode) { mutableStateOf(ncr?.equipmentCode.orEmpty()) }
    var workOrderCode by remember(ncrCode, ncr?.workOrderCode) { mutableStateOf(ncr?.workOrderCode.orEmpty()) }
    var note by remember(ncrCode, ncr?.note) { mutableStateOf(ncr?.note.orEmpty()) }

    var obsObserver by remember { mutableStateOf(currentUser.ifBlank { "ADMIN" }) }
    var obsSeverity by remember { mutableStateOf("MED") }
    var obsImportance by remember { mutableStateOf("M") }
    var obsStatus by remember { mutableStateOf("U") }
    var obsNote by remember { mutableStateOf("") }
    var commentText by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BasicColors.Chassis)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BasicTopBar(title = "NCR $ncrCode", subtitle = "NON-CONFORMITY DETAIL", isOnline = isOnline, onBack = onBack)

        if (ncr == null) {
            BasicStatusBanner(message = "NCR '$ncrCode' not found.", isError = true)
            return@Column
        }
        if (statusMessage != null) {
            BasicStatusBanner(message = statusMessage!!, isError = isError, isSuccess = !isError)
        }

        Surface(color = BasicColors.Panel, border = BorderStroke(2.dp, BasicColors.Bezel), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicField("DESCRIPTION *", description, { description = it })
                BasicLookupField("STATUS", status, { status = it }, ncrStatuses, "O / C", refreshLovs)
                BasicLookupField("SEVERITY", severity, { severity = it }, ncrSeverities, "LOW / MED / HIGH", refreshLovs)
                BasicLookupField("IMPORTANCE", importance, { importance = it }, ncrImportances, "LOW / MED / HIGH", refreshLovs)
                BasicLookupField("DEPARTMENT", department, { department = it }, departments, "MAINT", refreshLovs)
                BasicLookupField("EQUIPMENT", equipmentCode, { equipmentCode = it }, equipmentOptions, "EQ-1001", refreshLovs)
                BasicLookupField("LINKED WORK ORDER", workOrderCode, { workOrderCode = it }, woOptions, "WO code", refreshLovs)
                BasicField("ROOT CAUSE / NOTES", note, { note = it }, "Notes", singleLine = false, minLines = 2)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (workOrderCode.isNotBlank()) {
                        OutlinedButton(onClick = { onOpenWorkOrder(workOrderCode.trim()) }, modifier = Modifier.weight(1f)) {
                            Text("OPEN WO >", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = BasicColors.Cyan)
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                val wo = repository.createNewWorkOrder("Corrective WO for $ncrCode", equipmentCode.ifBlank { null }, department.ifBlank { null })
                                workOrderCode = wo.code
                                repository.saveNcr(ncr.copy(workOrderCode = wo.code))
                                onOpenWorkOrder(wo.code)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("+ CREATE CORRECTIVE WO", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = BasicColors.Amber)
                        }
                    }
                }

                BasicPrimaryButton(
                    text = if (isOnline) "SAVE & SYNC NCR" else "SAVE OFFLINE",
                    accentColor = BasicColors.Green,
                    onClick = {
                        repository.saveNcr(
                            ncr.copy(
                                description = description.trim().ifBlank { ncr.description },
                                status = status.trim().ifBlank { ncr.status },
                                severity = severity.trim().ifBlank { ncr.severity },
                                importance = importance.trim().ifBlank { null },
                                departmentCode = department.trim().ifBlank { null },
                                equipmentCode = equipmentCode.trim(),
                                workOrderCode = workOrderCode.trim().ifBlank { null },
                                note = note.trim().ifBlank { null }
                            )
                        )
                        if (isOnline) repository.syncNow()
                        isError = false
                        statusMessage = "NCR SAVED"
                    }
                )
            }
        }

        Surface(color = BasicColors.Panel, border = BorderStroke(2.dp, BasicColors.Bezel), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("OBSERVATIONS (${ncr.observations.size})", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = BasicColors.Amber)
                ncr.observations.forEach { obs ->
                    Text("${obs.id} [${obs.observerCode}]: ${obs.note}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = BasicColors.TextPrimary)
                }
                BasicField("OBSERVER", obsObserver, { obsObserver = it })
                BasicLookupField("OBS SEVERITY", obsSeverity, { obsSeverity = it }, ncrSeverities, "MED", refreshLovs)
                BasicLookupField("OBS IMPORTANCE", obsImportance, { obsImportance = it }, ncrImportances, "M", refreshLovs)
                BasicField("OBS STATUS (U/F)", obsStatus, { obsStatus = it.uppercase() })
                BasicField("OBSERVATION NOTE *", obsNote, { obsNote = it }, "Inspection note...")
                BasicPrimaryButton(
                    text = "+ ADD OBSERVATION",
                    accentColor = BasicColors.Amber,
                    enabled = obsNote.isNotBlank(),
                    onClick = {
                        repository.addNcrObservation(
                            ncr.code,
                            NcrObservation(
                                id = "OBS-${ncr.observations.size + 1}-${(100..999).random()}",
                                ncrCode = ncr.code,
                                observerCode = obsObserver.trim().ifBlank { "ADMIN" },
                                note = obsNote.trim(),
                                importance = obsImportance.trim().ifBlank { "M" },
                                severity = obsSeverity.trim().ifBlank { "MED" },
                                status = obsStatus.trim().ifBlank { "U" },
                                workOrderNum = workOrderCode.trim().ifBlank { null }
                            )
                        )
                        if (isOnline) repository.syncNow()
                        obsNote = ""
                        isError = false
                        statusMessage = "OBSERVATION ADDED"
                    }
                )
            }
        }

        val nocfComments = remember(entityComments, ncr.code) {
            entityComments.filter { it.entityType == "NOCF" && it.entityCode == ncr.code }
        }
        Surface(color = BasicColors.Panel, border = BorderStroke(2.dp, BasicColors.Bezel), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("COMMENTS (${nocfComments.size})", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = BasicColors.Amber)
                nocfComments.forEach { c ->
                    Text("[${c.user}] ${c.text}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = BasicColors.TextPrimary)
                }
                BasicField("POST COMMENT", commentText, { commentText = it }, "Comment...")
                BasicPrimaryButton(
                    text = "POST",
                    accentColor = BasicColors.Cyan,
                    enabled = commentText.isNotBlank(),
                    onClick = {
                        repository.addEntityComment("NOCF", ncr.code, commentText.trim())
                        if (isOnline) repository.syncNow()
                        commentText = ""
                        isError = false
                        statusMessage = "COMMENT POSTED"
                    }
                )
            }
        }
    }
}
