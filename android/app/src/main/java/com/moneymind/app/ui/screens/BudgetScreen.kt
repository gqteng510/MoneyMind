package com.moneymind.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneymind.app.data.model.BudgetItem
import com.moneymind.app.data.model.RecurringTransaction
import com.moneymind.app.data.model.SavingsRecord
import com.moneymind.app.ui.theme.*
import com.moneymind.app.utils.CurrencyManager
import java.util.Locale

@Composable
fun BudgetScreen(
    budgets: List<BudgetItem>,
    onAddBudgetClick: () -> Unit,
    onDeleteBudget: (String) -> Unit = {},
    savingsRecords: List<SavingsRecord> = emptyList(),
    actualMonthlySavings: Double = 0.0,
    totalAccumulatedSavings: Double = 0.0,
    monthlySavingsGoal: Double = 0.0,
    goalProgressPct: Double = 0.0,
    selectedSection: Int = 0,
    onSectionChange: (Int) -> Unit = {},
    onAddSavingsClick: () -> Unit = {},
    onEditSavingsClick: (SavingsRecord) -> Unit = {},
    onDeleteSavings: (String) -> Unit = {},
    onSetSavingsGoalClick: () -> Unit = {},
    recurringTransactions: List<RecurringTransaction> = emptyList(),
    onAddRecurringClick: () -> Unit = {},
    onEditRecurringClick: (RecurringTransaction) -> Unit = {},
    onToggleRecurringActive: (RecurringTransaction) -> Unit = {},
    onDeleteRecurring: (String) -> Unit = {}
) {
    var budgetPendingDelete by remember { mutableStateOf<BudgetItem?>(null) }
    var savingsPendingDelete by remember { mutableStateOf<SavingsRecord?>(null) }
    var recurringPendingDelete by remember { mutableStateOf<RecurringTransaction?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepNavy)
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 20.dp, bottom = 100.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (selectedSection) {
                            0 -> "Budget Manager"
                            1 -> "Savings Manager"
                            else -> "Recurring Manager"
                        },
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    Text(
                        text = when (selectedSection) {
                            0 -> "Set and track spending boundaries"
                            1 -> "Track intentional savings & monthly goals"
                            else -> "Automate repeating bills, rent & income"
                        },
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                }

                Button(
                    onClick = when (selectedSection) {
                        0 -> onAddBudgetClick
                        1 -> onAddSavingsClick
                        else -> onAddRecurringClick
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = when (selectedSection) {
                            0 -> AccentPurple
                            1 -> AccentGold
                            else -> AccentTeal
                        }
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = null,
                        tint = if (selectedSection == 1) DeepNavy else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Add",
                        color = if (selectedSection == 1) DeepNavy else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CardDark)
                    .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(0 to "Budgets", 1 to "Savings", 2 to "Recurring").forEach { (idx, label) ->
                    val isSelected = selectedSection == idx
                    val activeBg = when (idx) {
                        0 -> AccentPurple
                        1 -> AccentGold
                        else -> AccentTeal
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) activeBg else Color.Transparent)
                            .clickable { onSectionChange(idx) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) (if (idx == 1) DeepNavy else Color.White) else TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        if (selectedSection == 0) {
            if (budgets.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No budgets configured. Tap '+ Add' to establish limits.", color = TextMuted)
                    }
                }
            } else {
                items(budgets) { budget ->
                    val ratio = if (budget.limit > 0) (budget.spent / budget.limit).toFloat() else 0f
                    val isOver = budget.spent > budget.limit

                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = CardDark),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .border(1.dp, if (isOver) DangerRed.copy(alpha = 0.5f) else CardBorder, RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = budget.category,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (isOver) {
                                        Icon(Icons.Default.Warning, contentDescription = null, tint = DangerRed, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Over Budget", color = DangerRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    } else {
                                        Text("${(ratio * 100).toInt()}% Used", color = TextSecondary, fontSize = 12.sp)
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    IconButton(
                                        onClick = { budgetPendingDelete = budget },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Delete Budget",
                                            tint = DangerRed,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            LinearProgressIndicator(
                                progress = ratio.coerceIn(0f, 1f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(5.dp)),
                                color = if (isOver) DangerRed else (if (ratio > 0.8f) AccentAmber else AccentPurple),
                                trackColor = ChipBackground
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Spent: ${CurrencyManager.format(budget.spent)}", fontSize = 12.sp, color = TextSecondary)
                                Text("Cap: ${CurrencyManager.format(budget.limit)}", fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        } else if (selectedSection == 1) {
            // ── Savings Dashboard ──────────────────────────────────────
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = CardDark),
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("THIS MONTH", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = GoldLight)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = CurrencyManager.format(actualMonthlySavings),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text("Actual savings", fontSize = 11.sp, color = TextSecondary)
                        }
                    }
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = CardDark),
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("ACCUMULATED", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = AccentTeal)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = CurrencyManager.format(totalAccumulatedSavings),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text("${savingsRecords.size} records", fontSize = 11.sp, color = TextSecondary)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                // Monthly Savings Goal Card
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = CardDark),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, AccentGold.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Flag, contentDescription = null, tint = GoldLight, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Monthly Savings Goal", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                            }
                            TextButton(onClick = onSetSavingsGoalClick) {
                                Text(
                                    text = if (monthlySavingsGoal > 0) "Update Goal" else "Set Goal",
                                    color = GoldLight,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (monthlySavingsGoal > 0) {
                            val ratio = (actualMonthlySavings / monthlySavingsGoal).toFloat().coerceIn(0f, 1f)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${CurrencyManager.format(actualMonthlySavings)} / ${CurrencyManager.format(monthlySavingsGoal)}",
                                    fontSize = 13.sp,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = String.format(Locale.US, "%.1f%%", goalProgressPct),
                                    fontSize = 13.sp,
                                    color = if (goalProgressPct >= 100.0) AccentGreen else GoldLight,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = ratio,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(5.dp)),
                                color = if (goalProgressPct >= 100.0) AccentGreen else AccentGold,
                                trackColor = ChipBackground
                            )
                        } else if (selectedSection == 1) {
                            Text(
                                text = "No monthly goal set yet. Tap 'Set Goal' to track your monthly progress.",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
                Text("Savings History", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (savingsRecords.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = CardDark),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Default.Savings, contentDescription = null, tint = GoldLight, modifier = Modifier.size(28.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "No savings recorded yet. Tap '+ Add' above to log your intentional savings.",
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            } else if (selectedSection == 1) {
                items(savingsRecords) { rec ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = CardDark),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp)
                            .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rec.title,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = rec.date,
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Text(
                                text = CurrencyManager.format(rec.amount),
                                color = AccentGreen,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            IconButton(
                                onClick = { onEditSavingsClick(rec) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit Savings",
                                    tint = AccentTeal,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(
                                onClick = { savingsPendingDelete = rec },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Delete Savings",
                                    tint = DangerRed,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            if (recurringTransactions.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(CardDark)
                            .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
                            .padding(22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No recurring schedules yet.\nTap '+ Add' to automate monthly rent, bills, salary, or allowance.",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                items(recurringTransactions, key = { it.id }) { rec ->
                    val isExpense = rec.type.equals("expense", ignoreCase = true)
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = CardDark),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                if (rec.isActive) AccentTeal.copy(alpha = 0.4f) else CardBorder,
                                RoundedCornerShape(18.dp)
                            )
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(
                                        Icons.Default.Autorenew,
                                        contentDescription = null,
                                        tint = if (rec.isActive) AccentTeal else TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = rec.title,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${rec.category} • ${rec.frequency.replaceFirstChar { it.uppercase() }}",
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                                Text(
                                    text = CurrencyManager.formatSigned(rec.amount, isExpense = isExpense),
                                    color = if (isExpense) DangerRed else AccentGreen,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (rec.isActive) "Next due: ${rec.nextDueDate}" else "Paused (next: ${rec.nextDueDate})",
                                    color = if (rec.isActive) GoldLight else TextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { onToggleRecurringActive(rec) }, modifier = Modifier.size(30.dp)) {
                                        Icon(
                                            imageVector = if (rec.isActive) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = if (rec.isActive) "Pause" else "Resume",
                                            tint = if (rec.isActive) AccentAmber else AccentGreen,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(onClick = { onEditRecurringClick(rec) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit", tint = AccentTeal, modifier = Modifier.size(17.dp))
                                    }
                                    IconButton(onClick = { recurringPendingDelete = rec }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = DangerRed, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }

    recurringPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { recurringPendingDelete = null },
            containerColor = CardDark,
            title = { Text("Delete Recurring Schedule", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Stop and remove '${target.title}' (${target.frequency})? Previously generated transactions will remain.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = target.id
                        recurringPendingDelete = null
                        onDeleteRecurring(id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Delete", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { recurringPendingDelete = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    budgetPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { budgetPendingDelete = null },
            containerColor = CardDark,
            title = {
                Text("Delete Budget", color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    text = "Remove the ${target.category} budget limit (${CurrencyManager.format(target.limit)})?",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = target.id
                        budgetPendingDelete = null
                        onDeleteBudget(id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Delete", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { budgetPendingDelete = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    savingsPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { savingsPendingDelete = null },
            containerColor = CardDark,
            title = {
                Text("Delete Savings Record", color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    text = "Remove '${target.title}' (${CurrencyManager.format(target.amount)} on ${target.date})?",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = target.id
                        savingsPendingDelete = null
                        onDeleteSavings(id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Delete", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { savingsPendingDelete = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}
