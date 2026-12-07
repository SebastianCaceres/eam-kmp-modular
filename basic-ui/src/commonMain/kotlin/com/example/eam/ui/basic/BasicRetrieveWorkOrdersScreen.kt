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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.InforCredentials
import com.example.kotlin_cern_light_offline_rewrite.repository.WorkOrderRepository
import kotlinx.coroutines.launch

@Composable
fun BasicRetrieveWorkOrdersScreen(
    repository: WorkOrderRepository,
    username: String,
    password: String,
    organization: String,
    tenant: String,
    isOnline: Boolean,
    onSelectWorkOrder: (String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val workOrderMap by repository.storage.workOrders.collectAsState()
    val workOrders = remember(workOrderMap) {
        workOrderMap.values.sortedByDescending { it.code }
    }
    var isFetching by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BasicColors.Chassis)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BasicTopBar(
            title = "RETRIEVE WORK ORDERS",
            subtitle = "FILTER: EVT_PERSON = ${username.uppercase()}",
            isOnline = isOnline,
            onBack = onBack
        )

        BasicPrimaryButton(
            text = if (isFetching) "DOWNLOADING..." else "FETCH & SAVE LOCALLY",
            accentColor = BasicColors.Green,
            enabled = !isFetching,
            onClick = {
                isFetching = true
                statusMessage = null
                isError = false
                val ctx = InforContext(
                    credentials = InforCredentials(username = username, password = password),
                    organizationCode = organization.ifBlank { "*" },
                    tenant = tenant.ifBlank { "DS_MP_1" }
                )
                scope.launch {
                    runCatching<Int> {
                        val fetched = repository.apiClient.workOrders.fetchWorkOrders(
                            context = ctx,
                            cursorPosition = 1,
                            rowCount = 100,
                            filters = mapOf("evt_person" to username.uppercase())
                        )
                        repository.storage.putWorkOrders(fetched)
                        fetched.size
                    }.onSuccess { count ->
                        isFetching = false
                        isError = false
                        statusMessage = "DOWNLOADED $count WORK ORDER(S) FOR ${username.uppercase()} TO LOCAL STORAGE"
                    }.onFailure { e ->
                        isFetching = false
                        isError = true
                        statusMessage = "FETCH FAILED: ${e.message ?: "Offline or server unreachable"}"
                    }
                }
            }
        )

        if (statusMessage != null) {
            BasicStatusBanner(
                message = statusMessage!!,
                isError = isError,
                isSuccess = !isError
            )
        }

        Text(
            text = "LOCAL CACHE (${workOrders.size})",
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = BasicColors.TextMuted
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(workOrders, key = { it.code }) { wo ->
                Surface(
                    onClick = { onSelectWorkOrder(wo.code) },
                    color = BasicColors.Panel,
                    border = BorderStroke(1.5.dp, BasicColors.Bezel),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = wo.code.ifBlank { "(LOCAL)" },
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = BasicColors.Amber
                            )
                            Text(
                                text = "STS: ${wo.status ?: "-"}",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = BasicColors.Green
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = wo.description.ifBlank { "(No description)" },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            color = BasicColors.TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "EQP: ${wo.equipmentCode ?: "-"} | PERSON: ${wo.assignedTo ?: "-"}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = BasicColors.TextMuted
                            )
                            Text(
                                text = "[OPEN >]",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = BasicColors.Cyan
                            )
                        }
                    }
                }
            }
        }
    }
}
