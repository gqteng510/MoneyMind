package com.moneymind.app.ui.components

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.moneymind.app.data.model.FinancialReport
import com.moneymind.app.notifications.NotificationHelper
import com.moneymind.app.ui.theme.*
import com.moneymind.app.utils.CurrencyManager
import com.moneymind.app.utils.CurrencyUnit
import com.moneymind.app.utils.ReportPdfExporter
import kotlinx.coroutines.launch
import java.util.Locale

private fun formatCentDigits(digits: String): String {
    val clean = digits.filter { it.isDigit() }.trimStart('0')
    return when (clean.length) {
        0 -> "0.00"
        1 -> "0.0$clean"
        2 -> "0.$clean"
        else -> {
            val splitAt = clean.length - 2
            "${clean.substring(0, splitAt)}.${clean.substring(splitAt)}"
        }
    }
}

private class CentAmountVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        val formatted = formatCentDigits(digits)
        val len = digits.length
        val outLen = formatted.length

        val offsetMapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                return when (len) {
                    0 -> outLen
                    1 -> if (offset <= 0) 3 else 4
                    2 -> (offset + 2).coerceIn(2, 4)
                    else -> {
                        val dotIdx = len - 2
                        if (offset <= dotIdx) offset else (offset + 1).coerceIn(0, outLen)
                    }
                }
            }

            override fun transformedToOriginal(offset: Int): Int {
                return when (len) {
                    0 -> 0
                    1 -> (offset - 3).coerceIn(0, 1)
                    2 -> (offset - 2).coerceIn(0, 2)
                    else -> {
                        val dotIdx = len - 2
                        if (offset <= dotIdx) offset else (offset - 1).coerceIn(0, len)
                    }
                }
            }
        }
        return TransformedText(AnnotatedString(formatted), offsetMapping)
    }
}

@Composable
private fun CentAmountTextField(
    digits: String,
    onDigitsChange: (String) -> Unit,
    labelText: String
) {
    val visualTransformation = remember { CentAmountVisualTransformation() }
    val fieldValue = TextFieldValue(
        text = digits,
        selection = TextRange(digits.length)
    )

    OutlinedTextField(
        value = fieldValue,
        onValueChange = { updated ->
            val nextDigits = updated.text
                .filter { it.isDigit() }
                .trimStart('0')
                .take(10)
            onDigitsChange(nextDigits)
        },
        label = { Text(labelText) },
        prefix = {
            Text(
                text = "${CurrencyManager.symbol} ",
                color = GoldLight,
                fontWeight = FontWeight.Bold
            )
        },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary
        )
    )
}

@Composable
private fun CategoryGridSelector(
    categories: List<String>,
    selectedCategory: String,
    accentColor: Color,
    onSelect: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 148.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(DeepNavy)
            .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
            .verticalScroll(rememberScrollState())
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        categories.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { cat ->
                    val isSel = cat == selectedCategory
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) accentColor.copy(alpha = 0.2f) else ChipBackground)
                            .border(1.dp, if (isSel) accentColor else CardBorder, RoundedCornerShape(10.dp))
                            .clickable { onSelect(cat) }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = cat,
                            color = if (isSel) accentColor else TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSel) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun AddTransactionDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, amount: Double, type: String, category: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("expense") }
    var selectedCategory by remember { mutableStateOf("Food & Dining") }

    val categories = listOf("Food & Dining", "Housing", "Bills & Utilities", "Transportation", "Entertainment", "Shopping", "Salary", "Investment")

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark),
            modifier = Modifier.border(1.dp, CardBorder, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .fillMaxWidth()
            ) {
                Text(
                    text = "Add Transaction",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(16.dp))

                // Type Toggle (Expense / Income)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(DeepNavy)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf("expense" to "Expense", "income" to "Income").forEach { (typeVal, label) ->
                        val isSelected = selectedType == typeVal
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) (if (typeVal == "income") AccentGreen else DangerRed) else Color.Transparent)
                                .clickable { selectedType = typeVal }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) Color.White else TextSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.replace("\n", "").replace("\r", "") },
                    label = { Text("Title (e.g. Grocery Store)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                CentAmountTextField(
                    digits = amountText,
                    onDigitsChange = { amountText = it },
                    labelText = "Amount (${CurrencyManager.code})"
                )

                Spacer(modifier = Modifier.height(14.dp))
                Text("Category (Scroll down for more)", color = TextSecondary, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(6.dp))

                CategoryGridSelector(
                    categories = categories,
                    selectedCategory = selectedCategory,
                    accentColor = AccentTeal,
                    onSelect = { selectedCategory = it }
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextMuted)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val amt = (amountText.toLongOrNull() ?: 0L) / 100.0
                            if (title.isNotBlank() && amt > 0) {
                                onConfirm(title, amt, selectedType, selectedCategory)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentTeal)
                    ) {
                        Text("Save", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun ManageBudgetDialog(
    onDismiss: () -> Unit,
    onSave: (category: String, limit: Double) -> Unit
) {
    var category by remember { mutableStateOf("Food & Dining") }
    var limitText by remember { mutableStateOf("") }
    val categories = listOf("Food & Dining", "Housing", "Bills & Utilities", "Transportation", "Entertainment", "Shopping")

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark),
            modifier = Modifier.border(1.dp, CardBorder, RoundedCornerShape(24.dp))
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Manage Budget Limit",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(14.dp))

                Text("Select Category", color = TextSecondary, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(6.dp))

                CategoryGridSelector(
                    categories = categories,
                    selectedCategory = category,
                    accentColor = AccentPurple,
                    onSelect = { category = it }
                )

                Spacer(modifier = Modifier.height(16.dp))

                CentAmountTextField(
                    digits = limitText,
                    onDigitsChange = { limitText = it },
                    labelText = "Monthly Limit (${CurrencyManager.code})"
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextMuted)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val limit = (limitText.toLongOrNull() ?: 0L) / 100.0
                            if (limit > 0) {
                                onSave(category, limit)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentPurple)
                    ) {
                        Text("Set Budget", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun ReportSummaryDialog(
    report: FinancialReport?,
    onDismiss: () -> Unit
) {
    if (report == null) return

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isExporting by remember(report.reportId) { mutableStateOf(false) }
    var savedPathMessage by remember(report.reportId) { mutableStateOf<String?>(null) }
    var exportError by remember(report.reportId) { mutableStateOf<String?>(null) }
    var pendingNotificationResult by remember(report.reportId) { mutableStateOf<ReportPdfExporter.ExportResult?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingNotificationResult
        pendingNotificationResult = null
        if (granted && pending != null) {
            NotificationHelper.showPdfSavedNotification(
                context = context,
                fileName = pending.fileName,
                displayLocation = pending.displayLocation,
                contentUri = pending.contentUri,
                pdfBytes = pending.pdfBytes
            )
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark),
            modifier = Modifier
                .border(1.dp, CardBorder, RoundedCornerShape(24.dp))
                .fillMaxHeight(0.85f)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Executive Financial Report",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentTeal
                )
                Text(
                    text = "Period: ${report.period} • ID: ${report.reportId}",
                    fontSize = 11.sp,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Executive KPIs
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(DeepNavy)
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Total Income", color = TextSecondary, fontSize = 13.sp)
                        Text(
                            CurrencyManager.format(report.executiveSummary.totalIncome),
                            color = AccentGreen,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Total Expenses", color = TextSecondary, fontSize = 13.sp)
                        Text(
                            CurrencyManager.format(report.executiveSummary.totalExpenses),
                            color = DangerRed,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Net Savings Rate", color = TextSecondary, fontSize = 13.sp)
                        Text(
                            String.format(Locale.US, "%.1f%%", report.executiveSummary.savingsRatePercent),
                            color = AccentTeal,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Financial Health", color = TextSecondary, fontSize = 13.sp)
                        Text(
                            "${report.executiveSummary.healthScore}/100 (${report.executiveSummary.healthRating})",
                            color = AccentAmber,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("AI Verdict & Advice", fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = report.aiVerdict,
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )

                savedPathMessage?.let { path ->
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AccentGreen.copy(alpha = 0.14f))
                            .border(1.dp, AccentGreen.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = AccentGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "PDF saved automatically to $path",
                            color = AccentGreen,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }

                exportError?.let { err ->
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(text = err, color = DangerRed, fontSize = 12.sp)
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = {
                        if (!isExporting) {
                            isExporting = true
                            exportError = null
                            coroutineScope.launch {
                                val res = ReportPdfExporter.exportAndSaveReport(context, report)
                                isExporting = false
                                res.onSuccess { exported ->
                                    savedPathMessage = exported.displayLocation
                                    NotificationHelper.showPdfSavedNotification(
                                        context = context,
                                        fileName = exported.fileName,
                                        displayLocation = exported.displayLocation,
                                        contentUri = exported.contentUri,
                                        pdfBytes = exported.pdfBytes
                                    )
                                    if (!NotificationHelper.hasNotificationPermission(context) &&
                                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                    ) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }.onFailure { err ->
                                    exportError = err.message ?: "Failed to export PDF."
                                }
                            }
                        }
                    },
                    enabled = !isExporting,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentPurple)
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Saving PDF...", color = Color.White, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(
                            imageVector = Icons.Default.PictureAsPdf,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Export & Save PDF", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder)
                ) {
                    Text("Close Report", color = TextSecondary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun CurrencyPickerDialog(
    currentCode: String,
    onDismiss: () -> Unit,
    onSelect: (CurrencyUnit) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, CardBorder, RoundedCornerShape(24.dp))
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Select Currency Unit",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = GoldLight
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Choose your preferred display currency",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CurrencyManager.supportedCurrencies.forEach { currency ->
                        val isSelected = currency.code.equals(currentCode, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isSelected) AccentGold.copy(alpha = 0.16f) else DeepNavy)
                                .border(
                                    1.dp,
                                    if (isSelected) GoldLight else CardBorder,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { onSelect(currency) }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .width(42.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected) GoldLight else CardDark)
                                        .padding(vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = currency.symbol,
                                        color = if (isSelected) DeepNavy else GoldLight,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = currency.code,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = currency.name,
                                        color = TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = GoldLight,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder)
                ) {
                    Text("Close", color = TextSecondary)
                }
            }
        }
    }
}
