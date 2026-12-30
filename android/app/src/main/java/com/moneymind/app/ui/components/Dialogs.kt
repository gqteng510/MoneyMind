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
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.UploadFile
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
import com.moneymind.app.data.model.RecurringTransaction
import com.moneymind.app.data.model.SavingsRecord
import com.moneymind.app.data.model.TransactionItem
import com.moneymind.app.notifications.NotificationHelper
import com.moneymind.app.ui.theme.*
import com.moneymind.app.utils.CategorySuggestionUtils
import com.moneymind.app.utils.CurrencyManager
import com.moneymind.app.utils.CurrencyUnit
import com.moneymind.app.utils.RecurringUtils
import com.moneymind.app.utils.ReportPdfExporter
import com.moneymind.app.utils.TransactionImportPreview
import com.moneymind.app.utils.TransactionImportUtils
import com.moneymind.app.utils.ValidImportedTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePickerField(
    value: String,
    label: String,
    onDateSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholderText: String = "Select date",
    enabled: Boolean = true,
    allowClear: Boolean = false
) {
    var showPicker by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            placeholder = { Text(placeholderText) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.CalendarToday,
                    contentDescription = "Select date",
                    tint = AccentTeal,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = if (allowClear && value.isNotBlank() && enabled) {
                {
                    IconButton(onClick = { onDateSelected("") }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear date",
                            tint = TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            } else null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                disabledTextColor = TextSecondary
            )
        )
        // Transparent click overlay so tapping anywhere on the field opens the calendar
        if (enabled) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .padding(end = if (allowClear && value.isNotBlank()) 44.dp else 0.dp)
                    .clickable { showPicker = true }
            )
        }
    }

    if (showPicker) {
        val utcFmt = remember {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }
        }
        val initialMillis = remember(value) {
            try {
                if (value.isNotBlank()) utcFmt.parse(value.trim())?.time else null
            } catch (_: Exception) {
                null
            } ?: run {
                val todayMy = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("Asia/Kuala_Lumpur")
                }.format(Date())
                utcFmt.parse(todayMy)?.time
            }
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            colors = DatePickerDefaults.colors(containerColor = CardDark),
            confirmButton = {
                Button(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            onDateSelected(utcFmt.format(Date(millis)))
                        }
                        showPicker = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentTeal)
                ) {
                    Text("OK", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text("Cancel", color = TextMuted)
                }
            }
        ) {
            DatePicker(
                state = datePickerState,
                colors = DatePickerDefaults.colors(
                    containerColor = CardDark,
                    titleContentColor = TextPrimary,
                    headlineContentColor = GoldLight,
                    weekdayContentColor = TextSecondary,
                    subheadContentColor = TextSecondary,
                    yearContentColor = TextPrimary,
                    currentYearContentColor = AccentTeal,
                    selectedYearContainerColor = AccentTeal,
                    selectedYearContentColor = Color.White,
                    dayContentColor = TextPrimary,
                    selectedDayContainerColor = AccentTeal,
                    selectedDayContentColor = Color.White,
                    todayContentColor = GoldLight,
                    todayDateBorderColor = GoldLight
                )
            )
        }
    }
}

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
    onConfirm: (title: String, amount: Double, type: String, category: String) -> Unit,
    onImportClick: (() -> Unit)? = null
) {
    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("expense") }
    var selectedCategory by remember { mutableStateOf("Food & Dining") }
    var customCategory by remember { mutableStateOf("") }
    var hasManualCategoryOverride by remember { mutableStateOf(false) }

    val expenseCategories = listOf(
        "Food & Dining",
        "Housing",
        "Bills & Utilities",
        "Transportation",
        "Education",
        "Healthcare",
        "Entertainment",
        "Shopping",
        "Other"
    )
    val incomeCategories = listOf(
        "Salary",
        "Allowance",
        "Scholarship",
        "Freelance",
        "Investment",
        "Bonus",
        "Other"
    )
    val categories = if (selectedType == "income") incomeCategories else expenseCategories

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
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Add Transaction",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    if (onImportClick != null) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onImportClick()
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, AccentGold.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.UploadFile,
                                contentDescription = "Import Transactions",
                                tint = GoldLight,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Import CSV/Excel",
                                color = GoldLight,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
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
                                .clickable {
                                    if (selectedType != typeVal) {
                                        selectedType = typeVal
                                        val nextCategories = if (typeVal == "income") incomeCategories else expenseCategories
                                        if (selectedCategory !in nextCategories) {
                                            selectedCategory = nextCategories.first()
                                            customCategory = ""
                                        }
                                        if (!hasManualCategoryOverride) {
                                            val suggested = CategorySuggestionUtils.suggestCategory(title, typeVal)
                                            if (suggested != null && suggested in nextCategories) {
                                                selectedCategory = suggested
                                            }
                                        }
                                    }
                                }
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
                    onValueChange = { newTitle ->
                        val cleaned = newTitle.replace("\n", "").replace("\r", "")
                        title = cleaned
                        if (!hasManualCategoryOverride) {
                            val suggested = CategorySuggestionUtils.suggestCategory(cleaned, selectedType)
                            if (suggested != null && suggested in categories) {
                                selectedCategory = suggested
                            }
                        }
                    },
                    label = { Text(if (selectedType == "income") "Title (e.g. Monthly Salary)" else "Title (e.g. Grocery Store)") },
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
                    onSelect = {
                        selectedCategory = it
                        hasManualCategoryOverride = true
                        if (it != "Other") {
                            customCategory = ""
                        }
                    }
                )

                if (selectedCategory == "Other") {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = customCategory,
                        onValueChange = { customCategory = it.replace("\n", "").replace("\r", "") },
                        label = {
                            Text(
                                if (selectedType == "income")
                                    "Custom Income Category (optional)"
                                else
                                    "Custom Expense Category (optional)"
                            )
                        },
                        placeholder = { Text("e.g. ${if (selectedType == "income") "Gift" else "Medical"}") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )
                }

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
                            val finalCategory = if (selectedCategory == "Other") {
                                customCategory.trim().ifBlank { "Other" }
                            } else {
                                selectedCategory
                            }
                            if (title.isNotBlank() && amt > 0) {
                                onConfirm(title, amt, selectedType, finalCategory)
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
fun EditTransactionDialog(
    transaction: TransactionItem,
    isSaving: Boolean = false,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (title: String, amount: Double, type: String, category: String, date: String) -> Unit
) {
    val expenseCategories = listOf(
        "Food & Dining",
        "Housing",
        "Bills & Utilities",
        "Transportation",
        "Education",
        "Healthcare",
        "Entertainment",
        "Shopping",
        "Other"
    )
    val incomeCategories = listOf(
        "Salary",
        "Allowance",
        "Scholarship",
        "Freelance",
        "Investment",
        "Bonus",
        "Other"
    )

    val initialType = if (transaction.type.equals("income", ignoreCase = true)) "income" else "expense"
    val initialCategories = if (initialType == "income") incomeCategories else expenseCategories
    val isKnownInitialCat = transaction.category in initialCategories && transaction.category != "Other"

    var title by remember(transaction.id) { mutableStateOf(transaction.title) }
    var amountText by remember(transaction.id) {
        mutableStateOf(kotlin.math.round(transaction.amount * 100.0).toLong().coerceAtLeast(0L).toString())
    }
    var selectedType by remember(transaction.id) { mutableStateOf(initialType) }
    var selectedCategory by remember(transaction.id) {
        mutableStateOf(if (isKnownInitialCat) transaction.category else "Other")
    }
    var customCategory by remember(transaction.id) {
        mutableStateOf(if (isKnownInitialCat || transaction.category == "Other") "" else transaction.category)
    }
    var dateText by remember(transaction.id) { mutableStateOf(transaction.date) }
    var localError by remember(transaction.id) { mutableStateOf<String?>(null) }

    val categories = if (selectedType == "income") incomeCategories else expenseCategories

    Dialog(onDismissRequest = { if (!isSaving) onDismiss() }) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark),
            modifier = Modifier.border(1.dp, CardBorder, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Edit Transaction",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(14.dp))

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
                                .clickable(enabled = !isSaving) {
                                    if (selectedType != typeVal) {
                                        selectedType = typeVal
                                        val nextCategories = if (typeVal == "income") incomeCategories else expenseCategories
                                        if (selectedCategory !in nextCategories) {
                                            selectedCategory = nextCategories.first()
                                            customCategory = ""
                                        }
                                    }
                                }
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
                    label = { Text("Title") },
                    enabled = !isSaving,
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

                Spacer(modifier = Modifier.height(12.dp))

                DatePickerField(
                    value = dateText,
                    label = "Date",
                    onDateSelected = { dateText = it },
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(14.dp))
                Text("Category (Scroll down for more)", color = TextSecondary, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(6.dp))

                CategoryGridSelector(
                    categories = categories,
                    selectedCategory = selectedCategory,
                    accentColor = AccentTeal,
                    onSelect = {
                        selectedCategory = it
                        if (it != "Other") {
                            customCategory = ""
                        }
                    }
                )

                if (selectedCategory == "Other") {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = customCategory,
                        onValueChange = { customCategory = it.replace("\n", "").replace("\r", "") },
                        label = { Text("Custom Category (optional)") },
                        enabled = !isSaving,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )
                }

                val shownError = localError ?: errorMessage
                if (!shownError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(shownError, color = DangerRed, fontSize = 12.sp)
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss, enabled = !isSaving) {
                        Text("Cancel", color = TextMuted)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val cleanTitle = title.trim()
                            val amt = (amountText.toLongOrNull() ?: 0L) / 100.0
                            val cleanDate = dateText.trim()
                            val validDate = try {
                                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                sdf.isLenient = false
                                sdf.parse(cleanDate) != null && cleanDate.length == 10
                            } catch (_: Exception) {
                                false
                            }
                            when {
                                cleanTitle.isBlank() -> localError = "Please enter a transaction title."
                                amt <= 0.0 -> localError = "Amount must be greater than 0."
                                !validDate -> localError = "Please enter a valid date (YYYY-MM-DD)."
                                else -> {
                                    localError = null
                                    val finalCategory = if (selectedCategory == "Other") {
                                        customCategory.trim().ifBlank { "Other" }
                                    } else {
                                        selectedCategory
                                    }
                                    onConfirm(cleanTitle, amt, selectedType, finalCategory, cleanDate)
                                }
                            }
                        },
                        enabled = !isSaving,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentTeal)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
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
    val categories = listOf("Food & Dining", "Housing", "Bills & Utilities", "Transportation", "Education", "Healthcare", "Entertainment", "Shopping")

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
                        Text("Remaining Balance", color = TextSecondary, fontSize = 13.sp)
                        Text(
                            CurrencyManager.format(report.executiveSummary.netSavings),
                            color = GoldLight,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Actual Savings (Month)", color = TextSecondary, fontSize = 13.sp)
                        Text(
                            if (report.executiveSummary.savingsBehaviourStatus == "Available") {
                                "${CurrencyManager.format(report.executiveSummary.actualMonthlySavings)} (${String.format(Locale.US, "%.1f%%", report.executiveSummary.savingsRatePercent)})"
                            } else {
                                "Unavailable"
                            },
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

@Composable
fun ImportTransactionsDialog(
    onDismiss: () -> Unit,
    onConfirmImport: (List<ValidImportedTransaction>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var preview by remember { mutableStateOf<TransactionImportPreview?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isErrorStatus by remember { mutableStateOf(false) }
    var isParsing by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isParsing = true
        statusMessage = null
        isErrorStatus = false
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                TransactionImportUtils.parseFromUri(context, uri)
            }
            isParsing = false
            result.onSuccess { parsed ->
                preview = parsed
                if (parsed.validRows.isEmpty() && parsed.invalidRows.isEmpty()) {
                    statusMessage = "The selected file contains no transaction rows."
                    isErrorStatus = true
                }
            }.onFailure { err ->
                preview = null
                statusMessage = err.message ?: "Unable to read the selected file."
                isErrorStatus = true
            }
        }
    }

    Dialog(onDismissRequest = { if (!isImporting) onDismiss() }) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, CardBorder, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .fillMaxWidth()
                    .heightIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Import Transactions",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = GoldLight
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Upload a .csv or .xlsx file with columns: Title, Amount, Category, Date",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    lineHeight = 16.sp
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            filePickerLauncher.launch(
                                arrayOf(
                                    "text/csv",
                                    "text/comma-separated-values",
                                    "application/csv",
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "application/vnd.ms-excel",
                                    "text/plain",
                                    "*/*"
                                )
                            )
                        },
                        enabled = !isParsing && !isImporting,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGold)
                    ) {
                        Icon(
                            imageVector = Icons.Default.UploadFile,
                            contentDescription = null,
                            tint = DeepNavy,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isParsing) "Reading..." else "Select File",
                            color = DeepNavy,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    TransactionImportUtils.saveSampleCsvTemplate(context)
                                }
                                res.onSuccess { location ->
                                    statusMessage = "Sample CSV saved to $location"
                                    isErrorStatus = false
                                }.onFailure { err ->
                                    statusMessage = err.message ?: "Failed to save sample CSV."
                                    isErrorStatus = true
                                }
                            }
                        },
                        enabled = !isParsing && !isImporting,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, AccentTeal.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            tint = AccentTeal,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Sample CSV",
                            color = AccentTeal,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = statusMessage!!,
                        fontSize = 12.sp,
                        color = if (isErrorStatus) DangerRed else AccentGreen,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background((if (isErrorStatus) DangerRed else AccentGreen).copy(alpha = 0.12f))
                            .padding(10.dp)
                    )
                }

                val currentPreview = preview
                if (currentPreview != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Preview: ${currentPreview.fileName}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(AccentGreen.copy(alpha = 0.15f))
                                .border(1.dp, AccentGreen.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Valid: ${currentPreview.validRows.size}",
                                color = AccentGreen,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (currentPreview.invalidRows.isNotEmpty()) DangerRed.copy(alpha = 0.15f)
                                    else ChipBackground
                                )
                                .border(
                                    1.dp,
                                    if (currentPreview.invalidRows.isNotEmpty()) DangerRed.copy(alpha = 0.4f)
                                    else CardBorder,
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Invalid: ${currentPreview.invalidRows.size}",
                                color = if (currentPreview.invalidRows.isNotEmpty()) DangerRed else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    if (currentPreview.validRows.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Valid Transactions (${currentPreview.validRows.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentGreen
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 170.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DeepNavy)
                                .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
                                .verticalScroll(rememberScrollState())
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            currentPreview.validRows.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(CardDark)
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${item.category} • ${item.date}",
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = CurrencyManager.formatSigned(
                                            item.amount,
                                            isExpense = item.type != "income"
                                        ),
                                        color = if (item.type == "income") AccentGreen else GoldLight,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                    if (currentPreview.invalidRows.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Rows Needing Correction (${currentPreview.invalidRows.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = DangerRed
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 140.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DeepNavy)
                                .border(1.dp, DangerRed.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                .verticalScroll(rememberScrollState())
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            currentPreview.invalidRows.forEach { bad ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(DangerRed.copy(alpha = 0.1f))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = DangerRed,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Row ${bad.rowNumber}: ${bad.rawTitle.ifBlank { "(No Title)" }} • ${bad.rawAmount.ifBlank { "-" }} • ${bad.rawCategory.ifBlank { "-" }} • ${bad.rawDate.ifBlank { "-" }}",
                                            color = TextPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = bad.reason,
                                            color = DangerRed,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isImporting,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder)
                    ) {
                        Text("Cancel Import", color = TextSecondary, fontSize = 12.sp)
                    }
                    Button(
                        onClick = {
                            val valid = currentPreview?.validRows ?: emptyList()
                            if (valid.isNotEmpty() && !isImporting) {
                                isImporting = true
                                onConfirmImport(valid)
                            }
                        },
                        enabled = (currentPreview?.validRows?.isNotEmpty() == true) && !isImporting && !isParsing,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentTeal)
                    ) {
                        Text(
                            text = if (isImporting) "Importing..." else "Confirm Import",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AddEditSavingsDialog(
    existing: SavingsRecord? = null,
    onDismiss: () -> Unit,
    onConfirm: (title: String, amount: Double, date: String) -> Unit
) {
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var amountDigits by remember {
        mutableStateOf(
            if (existing != null && existing.amount > 0) {
                kotlin.math.round(existing.amount * 100.0).toLong().toString()
            } else {
                ""
            }
        )
    }
    var dateText by remember { mutableStateOf(existing?.date?.ifBlank { today } ?: today) }
    var errorText by remember { mutableStateOf<String?>(null) }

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
                    text = if (existing == null) "Add Savings" else "Edit Savings",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = GoldLight
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Record intentional savings separately from expenses.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it.replace("\n", "").replace("\r", "")
                        errorText = null
                    },
                    label = { Text("Title (e.g. Emergency Fund)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                CentAmountTextField(
                    digits = amountDigits,
                    onDigitsChange = {
                        amountDigits = it
                        errorText = null
                    },
                    labelText = "Savings Amount (${CurrencyManager.code})"
                )

                Spacer(modifier = Modifier.height(12.dp))

                DatePickerField(
                    value = dateText,
                    label = "Date",
                    onDateSelected = {
                        dateText = it
                        errorText = null
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (!errorText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = errorText!!, color = DangerRed, fontSize = 12.sp)
                }

                Spacer(modifier = Modifier.height(18.dp))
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
                            val amt = (amountDigits.toLongOrNull() ?: 0L) / 100.0
                            val validDate = try {
                                val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
                                fmt.parse(dateText) != null && dateText.length == 10
                            } catch (_: Exception) {
                                false
                            }
                            when {
                                title.isBlank() -> errorText = "Please enter a savings title."
                                amt <= 0.0 -> errorText = "Please enter a positive savings amount."
                                !validDate -> errorText = "Use YYYY-MM-DD date format (e.g. $today)."
                                else -> onConfirm(title.trim(), amt, dateText)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGold)
                    ) {
                        Text(
                            text = if (existing == null) "Save" else "Update",
                            color = DeepNavy,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SavingsGoalDialog(
    currentGoal: Double,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit
) {
    var goalDigits by remember {
        mutableStateOf(
            if (currentGoal > 0) kotlin.math.round(currentGoal * 100.0).toLong().toString() else ""
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark),
            modifier = Modifier.border(1.dp, CardBorder, RoundedCornerShape(24.dp))
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Monthly Savings Goal",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = GoldLight
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Set your target savings amount for each month.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(14.dp))

                CentAmountTextField(
                    digits = goalDigits,
                    onDigitsChange = { goalDigits = it },
                    labelText = "Monthly Goal (${CurrencyManager.code})"
                )

                Spacer(modifier = Modifier.height(18.dp))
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
                            val goal = (goalDigits.toLongOrNull() ?: 0L) / 100.0
                            if (goal >= 0.0) {
                                onSave(goal)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGold)
                    ) {
                        Text("Save Goal", color = DeepNavy, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun AddEditRecurringDialog(
    existing: RecurringTransaction? = null,
    isSaving: Boolean = false,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (
        title: String,
        amount: Double,
        type: String,
        category: String,
        frequency: String,
        startDate: String,
        endDate: String?,
        isActive: Boolean
    ) -> Unit
) {
    val expenseCategories = listOf(
        "Food & Dining", "Housing", "Bills & Utilities", "Transportation",
        "Education", "Healthcare", "Entertainment", "Shopping", "Other"
    )
    val incomeCategories = listOf(
        "Salary", "Allowance", "Scholarship", "Freelance", "Investment", "Bonus", "Other"
    )

    val initType = if (existing?.type?.equals("income", ignoreCase = true) == true) "income" else "expense"
    val initCats = if (initType == "income") incomeCategories else expenseCategories
    val knownInitCat = existing != null && existing.category in initCats && existing.category != "Other"

    var title by remember(existing?.id) { mutableStateOf(existing?.title ?: "") }
    var amountDigits by remember(existing?.id) {
        mutableStateOf(
            if (existing != null) kotlin.math.round(existing.amount * 100.0).toLong().coerceAtLeast(0L).toString()
            else ""
        )
    }
    var selectedType by remember(existing?.id) { mutableStateOf(initType) }
    var selectedCategory by remember(existing?.id) {
        mutableStateOf(
            when {
                existing == null -> "Bills & Utilities"
                knownInitCat -> existing.category
                else -> "Other"
            }
        )
    }
    var customCategory by remember(existing?.id) {
        mutableStateOf(if (existing != null && !knownInitCat && existing.category != "Other") existing.category else "")
    }
    var hasManualOverride by remember(existing?.id) { mutableStateOf(existing != null) }
    var frequency by remember(existing?.id) { mutableStateOf(existing?.frequency ?: "monthly") }
    var startDate by remember(existing?.id) { mutableStateOf(existing?.startDate ?: RecurringUtils.todayDate()) }
    var endDate by remember(existing?.id) { mutableStateOf(existing?.endDate ?: "") }
    var isActive by remember(existing?.id) { mutableStateOf(existing?.isActive ?: true) }
    var localError by remember(existing?.id) { mutableStateOf<String?>(null) }

    val categories = if (selectedType == "income") incomeCategories else expenseCategories

    Dialog(onDismissRequest = { if (!isSaving) onDismiss() }) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark),
            modifier = Modifier.border(1.dp, CardBorder, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = if (existing == null) "Add Recurring Schedule" else "Edit Recurring Schedule",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(12.dp))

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
                                .clickable(enabled = !isSaving) {
                                    if (selectedType != typeVal) {
                                        selectedType = typeVal
                                        val nextCats = if (typeVal == "income") incomeCategories else expenseCategories
                                        if (selectedCategory !in nextCats) {
                                            selectedCategory = nextCats.first()
                                            customCategory = ""
                                        }
                                    }
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, color = if (isSelected) Color.White else TextSecondary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = title,
                    onValueChange = { newTitle ->
                        val clean = newTitle.replace("\n", "").replace("\r", "")
                        title = clean
                        if (!hasManualOverride) {
                            val sug = CategorySuggestionUtils.suggestCategory(clean, selectedType)
                            if (sug != null && sug in categories) selectedCategory = sug
                        }
                    },
                    label = { Text("Title (e.g. Monthly Rent, Unifi, Salary)") },
                    enabled = !isSaving,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
                )

                Spacer(modifier = Modifier.height(10.dp))

                CentAmountTextField(
                    digits = amountDigits,
                    onDigitsChange = { amountDigits = it },
                    labelText = "Amount (${CurrencyManager.code})"
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text("Frequency", color = TextSecondary, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("daily" to "Daily", "weekly" to "Weekly", "monthly" to "Monthly", "yearly" to "Yearly").forEach { (freqKey, label) ->
                        val selected = frequency == freqKey
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) AccentTeal.copy(alpha = 0.22f) else DeepNavy)
                                .border(1.dp, if (selected) AccentTeal else CardBorder, RoundedCornerShape(10.dp))
                                .clickable(enabled = !isSaving) { frequency = freqKey }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, color = if (selected) AccentTeal else TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DatePickerField(
                        value = startDate,
                        label = "Start Date",
                        onDateSelected = { startDate = it },
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f)
                    )
                    DatePickerField(
                        value = endDate,
                        label = "End (Optional)",
                        placeholderText = "None",
                        onDateSelected = { endDate = it },
                        enabled = !isSaving,
                        allowClear = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Category", color = TextSecondary, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(6.dp))
                CategoryGridSelector(
                    categories = categories,
                    selectedCategory = selectedCategory,
                    accentColor = AccentTeal,
                    onSelect = {
                        selectedCategory = it
                        hasManualOverride = true
                        if (it != "Other") customCategory = ""
                    }
                )

                if (selectedCategory == "Other") {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customCategory,
                        onValueChange = { customCategory = it.replace("\n", "").replace("\r", "") },
                        label = { Text("Custom Category (optional)") },
                        enabled = !isSaving,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Schedule Active", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Switch(checked = isActive, onCheckedChange = { if (!isSaving) isActive = it })
                }

                val shownError = localError ?: errorMessage
                if (!shownError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(shownError, color = DangerRed, fontSize = 12.sp)
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss, enabled = !isSaving) {
                        Text("Cancel", color = TextMuted)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val cleanTitle = title.trim()
                            val amt = (amountDigits.toLongOrNull() ?: 0L) / 100.0
                            val cleanStart = startDate.trim()
                            val cleanEnd = endDate.trim().takeIf { it.isNotBlank() }
                            when {
                                cleanTitle.isBlank() -> localError = "Please enter a title."
                                amt <= 0.0 -> localError = "Amount must be greater than 0."
                                !RecurringUtils.isValidDate(cleanStart) -> localError = "Start date must be YYYY-MM-DD."
                                cleanEnd != null && !RecurringUtils.isValidDate(cleanEnd) -> localError = "End date must be YYYY-MM-DD."
                                cleanEnd != null && cleanEnd < cleanStart -> localError = "End date cannot be before start date."
                                else -> {
                                    localError = null
                                    val finalCat = if (selectedCategory == "Other") {
                                        customCategory.trim().ifBlank { "Other" }
                                    } else {
                                        selectedCategory
                                    }
                                    onConfirm(cleanTitle, amt, selectedType, finalCat, frequency, cleanStart, cleanEnd, isActive)
                                }
                            }
                        },
                        enabled = !isSaving,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentTeal)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("Save", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
