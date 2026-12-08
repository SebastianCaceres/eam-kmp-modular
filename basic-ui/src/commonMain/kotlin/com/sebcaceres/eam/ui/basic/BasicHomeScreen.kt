package com.sebcaceres.eam.ui.basic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun BasicHomeScreen(
    username: String,
    isOnline: Boolean,
    localWorkOrderCount: Int,
    onCreateDefect: () -> Unit,
    onCreateWorkOrder: () -> Unit,
    onRetrieveWorkOrders: () -> Unit,
    onLogout: () -> Unit
) {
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
            subtitle = "OP: ${username.uppercase()} | LOCAL WOs: $localWorkOrderCount",
            isOnline = isOnline,
            onLogout = onLogout
        )

        Spacer(Modifier.height(4.dp))

        Text(
            text = "SELECT FUNCTION",
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            color = BasicColors.TextMuted
        )

        BasicActionButton(
            code = "CMD 01 // NCR",
            label = "Create defects",
            description = "Record a new defect / non-conformity",
            accentColor = BasicColors.Red,
            onClick = onCreateDefect
        )

        BasicActionButton(
            code = "CMD 02 // WORK ORDER",
            label = "Create work order",
            description = "Record a new maintenance work order",
            accentColor = BasicColors.Amber,
            onClick = onCreateWorkOrder
        )

        BasicActionButton(
            code = "CMD 03 // SYNC EVT_PERSON",
            label = "Retrieve work orders",
            description = "Find WOs for ${username.uppercase()} & save locally",
            accentColor = BasicColors.Green,
            onClick = onRetrieveWorkOrders
        )
    }
}
