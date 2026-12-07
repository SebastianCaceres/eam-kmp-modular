package com.example.eam.ui.basic

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.kotlin_cern_light_offline_rewrite.repository.WorkOrderRepository

private enum class BasicScreen {
    LOGIN,
    HOME,
    CREATE_DEFECT,
    CREATE_WORK_ORDER,
    RETRIEVE_WORK_ORDERS,
    WORK_ORDER_DETAIL,
    NCR_DETAIL
}

@Composable
fun BasicEamApp() {
    val repository = remember { WorkOrderRepository() }
    var currentScreen by remember { mutableStateOf(BasicScreen.LOGIN) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var organization by remember { mutableStateOf("*") }
    var tenant by remember { mutableStateOf("DS_MP_1") }
    var isOnline by remember { mutableStateOf(false) }
    var selectedWorkOrderCode by remember { mutableStateOf("") }
    var selectedNcrCode by remember { mutableStateOf("") }

    androidx.compose.runtime.LaunchedEffect(isOnline) {
        if (isOnline) {
            runCatching {
                com.example.kotlin_cern_light_offline_rewrite.storage.LookupProvider.refreshAllFromServer(repository.apiClient)
            }
        }
    }

    val localWorkOrders by repository.storage.workOrders.collectAsState()

    BasicTheme {
        when (currentScreen) {
            BasicScreen.LOGIN -> BasicLoginScreen(
                repository = repository,
                onLoginSuccess = { user, pass, org, ten, online ->
                    username = user
                    password = pass
                    organization = org
                    tenant = ten
                    isOnline = online
                    currentScreen = BasicScreen.HOME
                }
            )
            BasicScreen.HOME -> BasicHomeScreen(
                username = username,
                isOnline = isOnline,
                localWorkOrderCount = localWorkOrders.size,
                onCreateDefect = { currentScreen = BasicScreen.CREATE_DEFECT },
                onCreateWorkOrder = { currentScreen = BasicScreen.CREATE_WORK_ORDER },
                onRetrieveWorkOrders = { currentScreen = BasicScreen.RETRIEVE_WORK_ORDERS },
                onLogout = {
                    username = ""
                    password = ""
                    isOnline = false
                    currentScreen = BasicScreen.LOGIN
                }
            )
            BasicScreen.CREATE_DEFECT -> BasicCreateDefectScreen(
                repository = repository,
                username = username,
                isOnline = isOnline,
                onSelectNcr = { code ->
                    selectedNcrCode = code
                    currentScreen = BasicScreen.NCR_DETAIL
                },
                onBack = { currentScreen = BasicScreen.HOME }
            )
            BasicScreen.CREATE_WORK_ORDER -> BasicCreateWorkOrderScreen(
                repository = repository,
                username = username,
                organization = organization,
                isOnline = isOnline,
                onBack = { currentScreen = BasicScreen.HOME }
            )
            BasicScreen.RETRIEVE_WORK_ORDERS -> BasicRetrieveWorkOrdersScreen(
                repository = repository,
                username = username,
                password = password,
                organization = organization,
                tenant = tenant,
                isOnline = isOnline,
                onSelectWorkOrder = { code ->
                    selectedWorkOrderCode = code
                    currentScreen = BasicScreen.WORK_ORDER_DETAIL
                },
                onBack = { currentScreen = BasicScreen.HOME }
            )
            BasicScreen.WORK_ORDER_DETAIL -> BasicWorkOrderDetailScreen(
                repository = repository,
                workOrderCode = selectedWorkOrderCode,
                currentUser = username,
                isOnline = isOnline,
                onOpenWorkOrder = { code ->
                    selectedWorkOrderCode = code
                    currentScreen = BasicScreen.WORK_ORDER_DETAIL
                },
                onOpenNcr = { code ->
                    selectedNcrCode = code
                    currentScreen = BasicScreen.NCR_DETAIL
                },
                onBack = { currentScreen = BasicScreen.RETRIEVE_WORK_ORDERS }
            )
            BasicScreen.NCR_DETAIL -> BasicNcrDetailScreen(
                repository = repository,
                ncrCode = selectedNcrCode,
                currentUser = username,
                isOnline = isOnline,
                onOpenWorkOrder = { code ->
                    selectedWorkOrderCode = code
                    currentScreen = BasicScreen.WORK_ORDER_DETAIL
                },
                onBack = { currentScreen = BasicScreen.CREATE_DEFECT }
            )
        }
    }
}
