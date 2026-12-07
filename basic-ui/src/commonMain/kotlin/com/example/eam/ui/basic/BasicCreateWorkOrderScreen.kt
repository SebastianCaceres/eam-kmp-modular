package com.example.eam.ui.basic

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrder
import com.example.kotlin_cern_light_offline_rewrite.repository.WorkOrderRepository
import com.example.kotlin_cern_light_offline_rewrite.storage.LookupProvider
import kotlinx.coroutines.launch

@Composable
fun BasicCreateWorkOrderScreen(
    repository: WorkOrderRepository,
    username: String,
    organization: String,
    isOnline: Boolean,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val equipmentMap by repository.equipmentMap.collectAsState()
    val locationsMap by repository.locations.collectAsState()
    val equipmentOptions = remember(equipmentMap) { LookupProvider.getEquipmentOptions(repository.storage) }
    val locationOptions = remember(locationsMap) { LookupProvider.getLocationOptions(repository.storage) }
    val departments by LookupProvider.departments.collectAsState()
    val woTypes by LookupProvider.workOrderTypes.collectAsState()
    val woStatuses by LookupProvider.workOrderStatuses.collectAsState()
    val priorities by LookupProvider.priorities.collectAsState()
    val employees by LookupProvider.employees.collectAsState()
    val refreshLovs: (() -> Unit)? = if (isOnline) {
        { scope.launch { runCatching { LookupProvider.refreshAllFromServer(repository.apiClient) } } }
    } else null

    LaunchedEffect(isOnline) {
        if (isOnline && departments.isEmpty()) {
            runCatching { LookupProvider.refreshAllFromServer(repository.apiClient) }
        }
    }
    var description by remember { mutableStateOf("") }
    var equipmentCode by remember { mutableStateOf("") }
    var department by remember { mutableStateOf("") }
    var locationCode by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("PM") }
    var status by remember { mutableStateOf("R") }
    var priority by remember { mutableStateOf("") }
    var assignedTo by remember { mutableStateOf(username.uppercase()) }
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
            title = "CREATE WORK ORDER",
            subtitle = "WORK ORDER RECORD",
            isOnline = isOnline,
            onBack = onBack
        )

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
                    placeholder = "Work order description"
                )
                BasicLookupField(
                    label = "EQUIPMENT CODE",
                    value = equipmentCode,
                    onValueChange = { equipmentCode = it },
                    options = equipmentOptions,
                    placeholder = "e.g. PUMP-01",
                    onRefresh = refreshLovs
                )
                BasicLookupField(
                    label = "DEPARTMENT",
                    value = department,
                    onValueChange = { department = it },
                    options = departments,
                    placeholder = "e.g. MAINT",
                    onRefresh = refreshLovs
                )
                BasicLookupField(
                    label = "LOCATION CODE",
                    value = locationCode,
                    onValueChange = { locationCode = it },
                    options = locationOptions,
                    placeholder = "e.g. BLDG-100",
                    onRefresh = refreshLovs
                )
                BasicLookupField(
                    label = "TYPE",
                    value = type,
                    onValueChange = { type = it },
                    options = woTypes,
                    placeholder = "PM / CM / BR",
                    onRefresh = refreshLovs
                )
                BasicLookupField(
                    label = "STATUS",
                    value = status,
                    onValueChange = { status = it },
                    options = woStatuses,
                    placeholder = "R",
                    onRefresh = refreshLovs
                )
                BasicLookupField(
                    label = "PRIORITY",
                    value = priority,
                    onValueChange = { priority = it },
                    options = priorities,
                    placeholder = "HIGH / MED / LOW",
                    onRefresh = refreshLovs
                )
                BasicLookupField(
                    label = "ASSIGNED TO (EVT_PERSON)",
                    value = assignedTo,
                    onValueChange = { assignedTo = it },
                    options = employees,
                    placeholder = username.uppercase(),
                    onRefresh = refreshLovs
                )

                if (statusMessage != null) {
                    BasicStatusBanner(
                        message = statusMessage!!,
                        isError = isError,
                        isSuccess = !isError
                    )
                }

                BasicPrimaryButton(
                    text = if (isSaving) "SAVING WORK ORDER..." else "SAVE WORK ORDER",
                    accentColor = BasicColors.Amber,
                    enabled = !isSaving && description.isNotBlank(),
                    onClick = {
                        val invalidFields = buildList {
                            if (!isLovValueValid(equipmentCode, equipmentOptions)) add("EQUIPMENT CODE")
                            if (!isLovValueValid(department, departments)) add("DEPARTMENT")
                            if (!isLovValueValid(locationCode, locationOptions)) add("LOCATION CODE")
                            if (!isLovValueValid(type, woTypes)) add("TYPE")
                            if (!isLovValueValid(status, woStatuses)) add("STATUS")
                            if (!isLovValueValid(priority, priorities)) add("PRIORITY")
                            if (!isLovValueValid(assignedTo, employees)) add("ASSIGNED TO")
                        }
                        if (invalidFields.isNotEmpty()) {
                            isError = true
                            statusMessage = "INVALID LOV VALUE(S): ${invalidFields.joinToString(", ")}"
                            return@BasicPrimaryButton
                        }
                        isSaving = true
                        statusMessage = null
                        isError = false
                        val wo = WorkOrder(
                            code = "",
                            description = description.trim(),
                            equipmentCode = equipmentCode.trim().ifBlank { null },
                            department = department.trim().ifBlank { null },
                            locationCode = locationCode.trim().ifBlank { null },
                            type = type.trim().ifBlank { "PM" },
                            status = status.trim().ifBlank { "R" },
                            priority = priority.trim().ifBlank { null },
                            organization = organization.ifBlank { "*" },
                            assignedTo = assignedTo.trim().ifBlank { null }
                        )
                        scope.launch {
                            runCatching {
                                repository.saveWorkOrder(wo)
                            }.onSuccess {
                                isSaving = false
                                isError = false
                                statusMessage = "WORK ORDER SAVED LOCALLY${if (isOnline) " & QUEUED FOR SYNC" else " (OFFLINE)"}"
                                description = ""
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
