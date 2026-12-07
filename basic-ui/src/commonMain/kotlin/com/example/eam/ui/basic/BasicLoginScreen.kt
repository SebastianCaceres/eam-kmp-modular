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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kotlin_cern_light_offline_rewrite.network.ApiResult
import com.example.kotlin_cern_light_offline_rewrite.repository.WorkOrderRepository
import kotlinx.coroutines.launch

@Composable
fun BasicLoginScreen(
    repository: WorkOrderRepository,
    onLoginSuccess: (username: String, password: String, organization: String, tenant: String, online: Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showServerConfig by remember { mutableStateOf(false) }
    var serverUrl by remember { mutableStateOf(repository.apiClient.baseUrl) }
    var organization by remember { mutableStateOf("*") }
    var tenant by remember { mutableStateOf("DS_MP_1") }
    var isBusy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BasicColors.Chassis)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BasicTopBar(
            title = "EAM CLIENT",
            subtitle = "OPERATOR AUTHENTICATION",
            isOnline = false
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
                Text(
                    text = "ENTER CREDENTIALS",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = BasicColors.TextPrimary
                )

                BasicField(
                    label = "USERNAME",
                    value = username,
                    onValueChange = { username = it; errorMessage = null },
                    placeholder = "EAM_USER"
                )

                BasicField(
                    label = "PASSWORD",
                    value = password,
                    onValueChange = { password = it; errorMessage = null },
                    placeholder = "********",
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showServerConfig = !showServerConfig }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (showServerConfig) "[-] SERVER / ORG CONFIG" else "[+] SERVER / ORG CONFIG",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = BasicColors.Cyan
                    )
                }

                if (showServerConfig) {
                    BasicField(
                        label = "SERVER URL",
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        placeholder = "https://..."
                    )
                    BasicField(
                        label = "ORGANIZATION",
                        value = organization,
                        onValueChange = { organization = it },
                        placeholder = "*"
                    )
                    BasicField(
                        label = "TENANT",
                        value = tenant,
                        onValueChange = { tenant = it },
                        placeholder = "DS_MP_1"
                    )
                }

                if (errorMessage != null) {
                    BasicStatusBanner(message = errorMessage!!, isError = true)
                }

                Spacer(Modifier.height(4.dp))

                BasicPrimaryButton(
                    text = if (isBusy) "CONNECTING..." else "CONNECT / LOGIN",
                    accentColor = BasicColors.Green,
                    enabled = !isBusy && username.isNotBlank() && password.isNotBlank(),
                    onClick = {
                        val userTrim = username.trim()
                        val orgTrim = organization.trim().ifBlank { "*" }
                        val tenantTrim = tenant.trim().ifBlank { "DS_MP_1" }
                        val urlTrim = serverUrl.trim()
                        if (urlTrim.isNotBlank()) {
                            repository.apiClient.baseUrl = urlTrim
                        }
                        isBusy = true
                        errorMessage = null
                        scope.launch {
                            val res = repository.apiClient.login(
                                username = userTrim,
                                passwordInput = password,
                                organizationInput = orgTrim,
                                tenantInput = tenantTrim,
                                reuseCredentials = false
                            )
                            if (res.isSuccess) {
                                repository.applyCredentials(
                                    username = userTrim,
                                    password = password,
                                    organization = orgTrim,
                                    tenant = tenantTrim,
                                    sessionId = res.data,
                                    serverUrl = urlTrim,
                                    goOnline = true
                                )
                                isBusy = false
                                onLoginSuccess(userTrim, password, orgTrim, tenantTrim, true)
                            } else {
                                isBusy = false
                                val errText = res.rawError
                                    ?: res.errors.firstOrNull()?.message
                                    ?: "Unknown error"
                                errorMessage = "LOGIN FAILED: $errText"
                            }
                        }
                    }
                )

                BasicPrimaryButton(
                    text = "CONTINUE OFFLINE",
                    accentColor = BasicColors.Amber,
                    enabled = !isBusy && username.isNotBlank(),
                    onClick = {
                        val userTrim = username.trim()
                        val orgTrim = organization.trim().ifBlank { "*" }
                        val tenantTrim = tenant.trim().ifBlank { "DS_MP_1" }
                        repository.applyCredentials(
                            username = userTrim,
                            password = password,
                            organization = orgTrim,
                            tenant = tenantTrim,
                            sessionId = null,
                            serverUrl = serverUrl.trim(),
                            goOnline = false
                        )
                        onLoginSuccess(userTrim, password, orgTrim, tenantTrim, false)
                    }
                )
            }
        }
    }
}
