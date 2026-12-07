package com.example.eam.ui.obd

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.kotlin_cern_light_offline_rewrite.repository.WorkOrderRepository

private enum class ObdScreen {
    LOGIN,
    HOME,
    CREATE_DEFECT,
    CREATE_WORK_ORDER,
    RETRIEVE_WORK_ORDERS,
    WORK_ORDER_DETAIL,
    NCR_DETAIL
}

@Composable
fun ObdScannerApp() {
    val repository = remember { WorkOrderRepository() }
    var currentScreen by remember { mutableStateOf(ObdScreen.LOGIN) }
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

    ObdTheme {
        when (currentScreen) {
            ObdScreen.LOGIN -> ObdLoginScreen(
                repository = repository,
                onLoginSuccess = { user, pass, org, ten, online ->
                    username = user
                    password = pass
                    organization = org
                    tenant = ten
                    isOnline = online
                    currentScreen = ObdScreen.HOME
                }
            )
            ObdScreen.HOME -> ObdHomeScreen(
                username = username,
                isOnline = isOnline,
                localWorkOrderCount = localWorkOrders.size,
                onCreateDefect = { currentScreen = ObdScreen.CREATE_DEFECT },
                onCreateWorkOrder = { currentScreen = ObdScreen.CREATE_WORK_ORDER },
                onRetrieveWorkOrders = { currentScreen = ObdScreen.RETRIEVE_WORK_ORDERS },
                onLogout = {
                    username = ""
                    password = ""
                    isOnline = false
                    currentScreen = ObdScreen.LOGIN
                }
            )
            ObdScreen.CREATE_DEFECT -> ObdCreateDefectScreen(
                repository = repository,
                username = username,
                isOnline = isOnline,
                onSelectNcr = { code ->
                    selectedNcrCode = code
                    currentScreen = ObdScreen.NCR_DETAIL
                },
                onBack = { currentScreen = ObdScreen.HOME }
            )
            ObdScreen.CREATE_WORK_ORDER -> ObdCreateWorkOrderScreen(
                repository = repository,
                username = username,
                organization = organization,
                isOnline = isOnline,
                onBack = { currentScreen = ObdScreen.HOME }
            )
            ObdScreen.RETRIEVE_WORK_ORDERS -> ObdRetrieveWorkOrdersScreen(
                repository = repository,
                username = username,
                password = password,
                organization = organization,
                tenant = tenant,
                isOnline = isOnline,
                onSelectWorkOrder = { code ->
                    selectedWorkOrderCode = code
                    currentScreen = ObdScreen.WORK_ORDER_DETAIL
                },
                onBack = { currentScreen = ObdScreen.HOME }
            )
            ObdScreen.WORK_ORDER_DETAIL -> ObdWorkOrderDetailScreen(
                repository = repository,
                workOrderCode = selectedWorkOrderCode,
                currentUser = username,
                isOnline = isOnline,
                onOpenWorkOrder = { code ->
                    selectedWorkOrderCode = code
                    currentScreen = ObdScreen.WORK_ORDER_DETAIL
                },
                onOpenNcr = { code ->
                    selectedNcrCode = code
                    currentScreen = ObdScreen.NCR_DETAIL
                },
                onBack = { currentScreen = ObdScreen.RETRIEVE_WORK_ORDERS }
            )
            ObdScreen.NCR_DETAIL -> ObdNcrDetailScreen(
                repository = repository,
                ncrCode = selectedNcrCode,
                currentUser = username,
                isOnline = isOnline,
                onOpenWorkOrder = { code ->
                    selectedWorkOrderCode = code
                    currentScreen = ObdScreen.WORK_ORDER_DETAIL
                },
                onBack = { currentScreen = ObdScreen.CREATE_DEFECT }
            )
        }
    }
}
