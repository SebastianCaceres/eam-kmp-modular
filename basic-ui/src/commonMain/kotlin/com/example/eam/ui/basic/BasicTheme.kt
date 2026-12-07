package com.example.eam.ui.basic

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.kotlin_cern_light_offline_rewrite.model.LookupOption

object BasicColors {
    val Chassis = Color(0xFF0E1216)
    val Panel = Color(0xFF171D23)
    val PanelRaised = Color(0xFF1E262E)
    val Bezel = Color(0xFF2E3944)
    val Amber = Color(0xFFFFB000)
    val Green = Color(0xFF2EE56B)
    val Red = Color(0xFFFF4D4D)
    val Cyan = Color(0xFF38BDF8)
    val TextPrimary = Color(0xFFF3F6F9)
    val TextMuted = Color(0xFF9AA7B4)
}

private val BasicColorScheme = darkColorScheme(
    primary = BasicColors.Amber,
    onPrimary = Color.Black,
    secondary = BasicColors.Green,
    onSecondary = Color.Black,
    background = BasicColors.Chassis,
    onBackground = BasicColors.TextPrimary,
    surface = BasicColors.Panel,
    onSurface = BasicColors.TextPrimary,
    error = BasicColors.Red,
    onError = Color.White,
    outline = BasicColors.Bezel
)

@Composable
fun BasicTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BasicColorScheme,
        content = content
    )
}

@Composable
fun BasicTopBar(
    title: String,
    subtitle: String? = null,
    isOnline: Boolean,
    onBack: (() -> Unit)? = null,
    onLogout: (() -> Unit)? = null
) {
    Surface(
        color = BasicColors.Panel,
        border = BorderStroke(2.dp, BasicColors.Bezel),
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (onBack != null) {
                    OutlinedButton(
                        onClick = onBack,
                        border = BorderStroke(1.5.dp, BasicColors.Bezel),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = "< BACK",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = BasicColors.TextPrimary
                        )
                    }
                }
                Column {
                    Text(
                        text = title,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = BasicColors.Amber
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = BasicColors.TextMuted
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(BasicColors.Chassis)
                        .border(1.dp, BasicColors.Bezel, RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (isOnline) BasicColors.Green else BasicColors.Amber)
                    )
                    Text(
                        text = if (isOnline) "LINK OK" else "OFFLINE",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = if (isOnline) BasicColors.Green else BasicColors.Amber
                    )
                }
                if (onLogout != null) {
                    OutlinedButton(
                        onClick = onLogout,
                        border = BorderStroke(1.5.dp, BasicColors.Red),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = "EXIT",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = BasicColors.Red
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BasicActionButton(
    code: String,
    label: String,
    description: String? = null,
    accentColor: Color = BasicColors.Amber,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        color = BasicColors.PanelRaised,
        border = BorderStroke(2.dp, if (enabled) accentColor else BasicColors.Bezel),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = code,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = accentColor
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = label,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = BasicColors.TextPrimary
                )
                if (!description.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = description,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = BasicColors.TextMuted
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = "[OK]",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = accentColor
            )
        }
    }
}

@Composable
fun BasicPrimaryButton(
    text: String,
    accentColor: Color = BasicColors.Amber,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = accentColor,
            contentColor = Color.Black,
            disabledContainerColor = BasicColors.Bezel,
            disabledContentColor = BasicColors.TextMuted
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
    ) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
        )
    }
}

@Composable
fun BasicField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = BasicColors.Amber
        )
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = {
                if (placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = BasicColors.TextMuted
                    )
                }
            },
            singleLine = singleLine,
            minLines = minLines,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            textStyle = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                color = BasicColors.TextPrimary
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = BasicColors.Amber,
                unfocusedBorderColor = BasicColors.Bezel,
                focusedContainerColor = BasicColors.Chassis,
                unfocusedContainerColor = BasicColors.Chassis,
                cursorColor = BasicColors.Amber
            ),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun BasicStatusBanner(
    message: String,
    isError: Boolean = false,
    isSuccess: Boolean = false
) {
    val borderColor = when {
        isError -> BasicColors.Red
        isSuccess -> BasicColors.Green
        else -> BasicColors.Cyan
    }
    Surface(
        color = BasicColors.Panel,
        border = BorderStroke(1.5.dp, borderColor),
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            color = borderColor,
            modifier = Modifier.padding(12.dp)
        )
    }
}

fun isLovValueValid(value: String, options: List<LookupOption>): Boolean {
    val trimmed = value.trim()
    if (trimmed.isEmpty() || options.isEmpty()) return true
    return options.any { it.code.equals(trimmed, ignoreCase = true) }
}

@Composable
fun BasicLookupField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    options: List<LookupOption>,
    placeholder: String = "",
    onRefresh: (() -> Unit)? = null
) {
    var showPicker by remember { mutableStateOf(false) }
    var showDropdown by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }

    val matchedOption = remember(value, options) {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) null else options.firstOrNull { it.code.equals(trimmed, ignoreCase = true) }
    }
    val isInvalid = options.isNotEmpty() && value.isNotBlank() && matchedOption == null
    val borderColor = when {
        isInvalid -> BasicColors.Red
        matchedOption != null -> BasicColors.Green
        else -> BasicColors.Bezel
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = if (isInvalid) BasicColors.Red else BasicColors.Amber
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = {
                    onValueChange(it)
                    showDropdown = options.isNotEmpty()
                },
                singleLine = true,
                isError = isInvalid,
                placeholder = {
                    if (placeholder.isNotBlank()) {
                        Text(
                            text = placeholder,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            color = BasicColors.TextMuted.copy(alpha = 0.6f)
                        )
                    }
                },
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    color = BasicColors.TextPrimary
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = if (isInvalid) BasicColors.Red else BasicColors.Amber,
                    unfocusedBorderColor = borderColor,
                    errorBorderColor = BasicColors.Red,
                    focusedContainerColor = BasicColors.Chassis,
                    unfocusedContainerColor = BasicColors.Chassis,
                    cursorColor = BasicColors.Amber
                ),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.weight(1f)
            )
            if (options.isNotEmpty()) {
                OutlinedButton(
                    onClick = { showDropdown = !showDropdown },
                    border = BorderStroke(1.5.dp, BasicColors.Amber),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = if (showDropdown) "^" else "v",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = BasicColors.Amber
                    )
                }
            }
            OutlinedButton(
                onClick = { search = ""; showDropdown = false; showPicker = true },
                border = BorderStroke(1.5.dp, BasicColors.Cyan),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text(
                    text = if (options.isNotEmpty()) "LOV (${options.size})" else "LOV",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = BasicColors.Cyan
                )
            }
        }

        if (isInvalid) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = "INVALID CODE — NOT IN $label LOV",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = BasicColors.Red
            )
        } else if (matchedOption != null && matchedOption.description.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = "OK: ${matchedOption.description}",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = BasicColors.Green
            )
        }

        if (showDropdown && options.isNotEmpty()) {
            val inlineMatches = remember(value, options) {
                val q = value.trim()
                val list = if (q.isEmpty()) options
                else options.filter {
                    it.code.contains(q, ignoreCase = true) ||
                        it.description.contains(q, ignoreCase = true)
                }
                list.take(5)
            }
            if (inlineMatches.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Surface(
                    color = BasicColors.PanelRaised,
                    border = BorderStroke(1.dp, BasicColors.Bezel),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        inlineMatches.forEach { opt ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onValueChange(opt.code)
                                        showDropdown = false
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = opt.code,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = BasicColors.Amber
                                )
                                Text(
                                    text = opt.description.take(32),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = BasicColors.TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPicker) {
        val filtered = remember(options, search) {
            val q = search.trim()
            if (q.isEmpty()) options
            else options.filter {
                it.code.contains(q, ignoreCase = true) ||
                    it.description.contains(q, ignoreCase = true) ||
                    (it.extra?.contains(q, ignoreCase = true) == true)
            }
        }
        Dialog(onDismissRequest = { showPicker = false }) {
            Surface(
                color = BasicColors.Panel,
                border = BorderStroke(2.dp, BasicColors.Bezel),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SELECT $label",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = BasicColors.Amber
                        )
                        OutlinedButton(
                            onClick = { showPicker = false },
                            border = BorderStroke(1.dp, BasicColors.Bezel),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "CLOSE",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = BasicColors.TextPrimary
                            )
                        }
                    }

                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = "Filter...",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = BasicColors.TextMuted
                            )
                        },
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            color = BasicColors.TextPrimary
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BasicColors.Amber,
                            unfocusedBorderColor = BasicColors.Bezel,
                            focusedContainerColor = BasicColors.Chassis,
                            unfocusedContainerColor = BasicColors.Chassis
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (filtered.isEmpty()) {
                        Text(
                            text = if (options.isEmpty()) "No synced LOV options loaded." else "No matching options.",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = BasicColors.TextMuted
                        )
                        if (options.isEmpty() && onRefresh != null) {
                            BasicPrimaryButton(
                                text = "REFRESH LOVS",
                                accentColor = BasicColors.Cyan,
                                onClick = onRefresh
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 340.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filtered, key = { "${it.code}|${it.description}" }) { opt ->
                                Surface(
                                    color = BasicColors.Chassis,
                                    border = BorderStroke(1.dp, BasicColors.Bezel),
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onValueChange(opt.code)
                                            showPicker = false
                                        }
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = opt.code,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = BasicColors.Amber
                                        )
                                        if (opt.description.isNotBlank()) {
                                            Text(
                                                text = opt.description,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.sp,
                                                color = BasicColors.TextPrimary
                                            )
                                        }
                                        val extraText = opt.extra
                                        if (!extraText.isNullOrBlank()) {
                                            Text(
                                                text = extraText,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                color = BasicColors.TextMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
