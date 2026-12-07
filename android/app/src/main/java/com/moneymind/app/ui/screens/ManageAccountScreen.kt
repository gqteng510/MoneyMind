package com.moneymind.app.ui.screens

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.moneymind.app.data.model.User
import com.moneymind.app.data.remote.RetrofitClient
import com.moneymind.app.notifications.NotificationHelper
import com.moneymind.app.ui.components.CurrencyPickerDialog
import com.moneymind.app.ui.components.ProfileAvatar
import com.moneymind.app.ui.theme.*
import com.moneymind.app.utils.CurrencyManager
import java.io.ByteArrayOutputStream

// ─────────────────────────────────────────────────────────────
//  Main Manage Account Screen
// ─────────────────────────────────────────────────────────────
@Composable
fun ManageAccountScreen(
    user: User,
    profilePictureBase64: String?,
    onBack: () -> Unit,
    onChangeName: (newName: String, (Boolean, String?) -> Unit) -> Unit,
    onChangePassword: (currentPass: String, newPass: String, (Boolean, String?) -> Unit) -> Unit,
    onDeleteAccount: (password: String, (Boolean, String?) -> Unit) -> Unit,
    onAccountDeleted: () -> Unit,
    onProfilePictureChanged: (base64: String) -> Unit,
    onCurrencyChanged: (currencyCode: String) -> Unit = {}
) {
    val context = LocalContext.current

    var showChangeNameDialog     by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var showDeleteDialog         by remember { mutableStateOf(false) }
    var showCurrencyDialog       by remember { mutableStateOf(false) }
    var showBackendUrlDialog     by remember { mutableStateOf(false) }
    var snackMessage             by remember { mutableStateOf<String?>(null) }
    var displayName              by remember { mutableStateOf(user.name) }
    var backendUrl               by remember { mutableStateOf(RetrofitClient.getBaseUrl()) }
    var notificationsAllowed     by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsAllowed = granted
        if (granted) {
            NotificationHelper.showNotification(
                context = context,
                title = "MoneyMind Alerts Enabled",
                body = "You will receive real-time budget warnings and spending alerts.",
                channelId = NotificationHelper.CHANNEL_SPENDING_ALERTS
            )
            snackMessage = "Notifications enabled! Test alert sent."
        } else {
            snackMessage = "Notification permission denied. Enable it in Phone Settings."
        }
    }

    // Derive avatar initials
    val initials = displayName
        .trim()
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifBlank { user.email.take(1).uppercase() }

    // ── Image picker launcher (gallery) ──────────────────────
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val base64 = uriToBase64(context, uri)
            if (base64 != null) {
                onProfilePictureChanged(base64)
                snackMessage = "Profile picture updated!"
            } else {
                snackMessage = "Failed to process image. Try a smaller photo."
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(DeepNavy)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            // ── Top Bar ──────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(CardDark)
                        .border(1.dp, CardBorder, CircleShape)
                ) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    "Manage Account",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary
                )
            }

            // ── Profile Picture Section ──────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Avatar with camera overlay
                Box(
                    contentAlignment = Alignment.BottomEnd
                ) {
                    ProfileAvatar(
                        profilePictureBase64 = profilePictureBase64,
                        initials = initials,
                        size = 104,
                        borderWidth = 3
                    )

                    // Camera badge button
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(AccentTeal)
                            .border(2.dp, DeepNavy, CircleShape)
                            .clickable { imagePicker.launch("image/*") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = "Change Profile Picture",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Tap 📷 to change photo",
                    fontSize = 12.sp,
                    color = TextMuted
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = displayName.ifBlank { "User" },
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = user.email,
                    fontSize = 13.sp,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(8.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentTeal.copy(alpha = 0.12f))
                        .padding(horizontal = 14.dp, vertical = 5.dp)
                ) {
                    Text("MoneyMind Member", fontSize = 11.sp, color = AccentTeal, fontWeight = FontWeight.Bold)
                }
            }

            // ── Account Settings Cards ───────────────────────────────
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {

                SectionHeader("Profile Settings")
                Spacer(modifier = Modifier.height(10.dp))

                AccountOptionCard(
                    icon = Icons.Default.Person,
                    iconColor = AccentTeal,
                    title = "Change Name",
                    subtitle = "Current: ${displayName.ifBlank { "Not set" }}",
                    onClick = { showChangeNameDialog = true }
                )
                Spacer(modifier = Modifier.height(10.dp))

                AccountOptionCard(
                    icon = Icons.Default.Photo,
                    iconColor = AccentPurple,
                    title = "Change Profile Picture",
                    subtitle = "Pick a photo from your gallery",
                    onClick = { imagePicker.launch("image/*") }
                )
                Spacer(modifier = Modifier.height(10.dp))

                AccountOptionCard(
                    icon = Icons.Default.Email,
                    iconColor = AccentGreen,
                    title = "Email Address",
                    subtitle = user.email,
                    trailingLabel = "Verified",
                    trailingColor = AccentGreen,
                    onClick = {}
                )
                Spacer(modifier = Modifier.height(10.dp))

                AccountOptionCard(
                    icon = Icons.Default.CurrencyExchange,
                    iconColor = GoldLight,
                    title = "Currency Unit",
                    subtitle = "${CurrencyManager.currentCurrency.name} (${CurrencyManager.symbol})",
                    trailingLabel = CurrencyManager.code,
                    trailingColor = GoldLight,
                    onClick = { showCurrencyDialog = true }
                )

                Spacer(modifier = Modifier.height(20.dp))
                SectionHeader("Security")
                Spacer(modifier = Modifier.height(10.dp))

                AccountOptionCard(
                    icon = Icons.Default.Lock,
                    iconColor = AccentAmber,
                    title = "Change Password",
                    subtitle = "Update your account password",
                    onClick = { showChangePasswordDialog = true }
                )

                Spacer(modifier = Modifier.height(20.dp))
                SectionHeader("Notifications (Phone & Email)")
                Spacer(modifier = Modifier.height(10.dp))

                AccountOptionCard(
                    icon = Icons.Default.NotificationsActive,
                    iconColor = AccentTeal,
                    title = "Spending & Email Alerts",
                    subtitle = when {
                        !notificationsAllowed -> "Permission required • Tap to enable"
                        else -> "Phone + ${user.email} • Tap for test alert"
                    },
                    trailingLabel = if (notificationsAllowed) "Active" else "Off",
                    trailingColor = if (notificationsAllowed) AccentGreen else AccentAmber,
                    onClick = {
                        if (!notificationsAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            NotificationHelper.showNotification(
                                context = context,
                                title = "MoneyMind Spending Alert",
                                body = "Sample alert: Your Food & Dining spending has reached 85% of your monthly budget.",
                                channelId = NotificationHelper.CHANNEL_SPENDING_ALERTS
                            )
                            snackMessage = "Test spending alert sent!"
                        }
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))

                AccountOptionCard(
                    icon = Icons.Default.CloudQueue,
                    iconColor = GoldLight,
                    title = "Backend Server URL",
                    subtitle = backendUrl,
                    trailingLabel = if (backendUrl.startsWith("https://")) "Cloud" else "USB",
                    trailingColor = if (backendUrl.startsWith("https://")) AccentGreen else GoldLight,
                    onClick = { showBackendUrlDialog = true }
                )

                Spacer(modifier = Modifier.height(20.dp))
                SectionHeader("Danger Zone")
                Spacer(modifier = Modifier.height(10.dp))

                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = DangerRed.copy(alpha = 0.08f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, DangerRed.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        .clickable { showDeleteDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(DangerRed.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null, tint = DangerRed, modifier = Modifier.size(24.dp))
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Delete Account", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = DangerRed)
                            Text("Permanently remove your account & all data", fontSize = 12.sp, color = DangerRed.copy(alpha = 0.7f))
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = DangerRed.copy(alpha = 0.6f))
                    }
                }

                Spacer(modifier = Modifier.height(40.dp))
            }
        }

        // ── Snackbar ────────────────────────────────────────────
        snackMessage?.let { msg ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 32.dp, start = 24.dp, end = 24.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CardDark),
                    modifier = Modifier.border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(msg, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = TextMuted,
                            modifier = Modifier.size(16.dp).clickable { snackMessage = null })
                    }
                }
            }
        }
    }

    // ── Dialogs ──────────────────────────────────────────────────

    if (showChangeNameDialog) {
        ChangeNameDialog(
            currentName = displayName,
            onDismiss = { showChangeNameDialog = false },
            onConfirm = { newName ->
                showChangeNameDialog = false
                onChangeName(newName) { ok, err ->
                    if (ok) {
                        displayName = newName
                        snackMessage = "Name updated successfully!"
                    } else {
                        snackMessage = err ?: "Failed to update name."
                    }
                }
            }
        )
    }

    if (showChangePasswordDialog) {
        ChangePasswordDialog(
            onDismiss = { showChangePasswordDialog = false },
            onConfirm = { currentPass, newPass ->
                showChangePasswordDialog = false
                onChangePassword(currentPass, newPass) { ok, err ->
                    snackMessage = if (ok) "Password changed successfully!" else (err ?: "Failed to change password.")
                }
            }
        )
    }

    if (showDeleteDialog) {
        DeleteAccountDialog(
            userEmail = user.email,
            onDismiss = { showDeleteDialog = false },
            onConfirm = { password ->
                showDeleteDialog = false
                onDeleteAccount(password) { ok, err ->
                    if (ok) onAccountDeleted()
                    else snackMessage = err ?: "Failed to delete account."
                }
            }
        )
    }

    if (showCurrencyDialog) {
        CurrencyPickerDialog(
            currentCode = CurrencyManager.code,
            onDismiss = { showCurrencyDialog = false },
            onSelect = { selected ->
                showCurrencyDialog = false
                onCurrencyChanged(selected.code)
                snackMessage = "Currency unit updated to ${selected.code} (${selected.symbol})"
            }
        )
    }

    if (showBackendUrlDialog) {
        BackendUrlDialog(
            currentUrl = backendUrl,
            onDismiss = { showBackendUrlDialog = false },
            onSave = { rawUrl ->
                showBackendUrlDialog = false
                val saved = RetrofitClient.setBaseUrl(context, rawUrl)
                backendUrl = saved
                snackMessage = "Backend URL updated: $saved"
            }
        )
    }
}

@Composable
private fun BackendUrlDialog(
    currentUrl: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var urlInput by remember { mutableStateOf(currentUrl) }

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
                    text = "Backend Server URL",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = GoldLight
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Paste your deployed cloud URL (e.g. https://moneymind-production-51efb14b.up.railway.app) to send emails & AI chat without a USB cable.",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    lineHeight = 17.sp
                )
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it.replace("\n", "").replace("\r", "") },
                    label = { Text("Server URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = GoldLight,
                        unfocusedBorderColor = CardBorder
                    )
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = { urlInput = RetrofitClient.DEFAULT_CLOUD_URL },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Use Cloud (Railway)", color = GoldLight, fontSize = 12.sp)
                    }
                    TextButton(
                        onClick = { urlInput = RetrofitClient.DEFAULT_LOCAL_URL },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("USB Local (127.0.0.1)", color = AccentTeal, fontSize = 12.sp)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder)
                    ) { Text("Cancel", color = TextSecondary) }
                    Button(
                        onClick = { onSave(urlInput) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGold)
                    ) { Text("Save", color = DeepNavy, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Helper: Compress & encode image URI → Base64
// ─────────────────────────────────────────────────────────────
private fun uriToBase64(context: Context, uri: Uri): String? {
    return try {
        val inputStream = context.contentResolver.openInputStream(uri) ?: return null
        val originalBitmap = BitmapFactory.decodeStream(inputStream)
        inputStream.close()

        // Resize to max 400x400 to keep Firestore doc small
        val maxDim = 400
        val scaled = if (originalBitmap.width > maxDim || originalBitmap.height > maxDim) {
            val ratio = minOf(maxDim.toFloat() / originalBitmap.width, maxDim.toFloat() / originalBitmap.height)
            val matrix = Matrix()
            matrix.postScale(ratio, ratio)
            Bitmap.createBitmap(originalBitmap, 0, 0, originalBitmap.width, originalBitmap.height, matrix, true)
        } else originalBitmap

        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 75, out)
        Base64.encodeToString(out.toByteArray(), Base64.DEFAULT)
    } catch (_: Exception) {
        null
    }
}

// ─────────────────────────────────────────────────────────────
//  Section Header
// ─────────────────────────────────────────────────────────────
@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = TextMuted,
        letterSpacing = 1.2.sp
    )
}

// ─────────────────────────────────────────────────────────────
//  Account Option Row Card
// ─────────────────────────────────────────────────────────────
@Composable
private fun AccountOptionCard(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    subtitle: String,
    trailingLabel: String? = null,
    trailingColor: Color = AccentGreen,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CardDark),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(iconColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = TextPrimary)
                Text(subtitle, fontSize = 12.sp, color = TextSecondary, maxLines = 1)
            }
            if (trailingLabel != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(trailingColor.copy(alpha = 0.15f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(trailingLabel, fontSize = 11.sp, color = trailingColor, fontWeight = FontWeight.Bold)
                }
            } else {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TextMuted)
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Change Name Dialog
// ─────────────────────────────────────────────────────────────
@Composable
private fun ChangeNameDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var newName by remember { mutableStateOf(currentName) }
    var error   by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark),
            modifier = Modifier.fillMaxWidth().border(1.dp, CardBorder, RoundedCornerShape(24.dp))
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(AccentTeal.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Person, contentDescription = null, tint = AccentTeal, modifier = Modifier.size(22.dp))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Change Name", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TextPrimary)
                }
                Spacer(modifier = Modifier.height(20.dp))
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it; error = null },
                    label = { Text("New Display Name") },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = AccentTeal) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary,
                        focusedBorderColor = AccentTeal, unfocusedBorderColor = CardBorder
                    ),
                    singleLine = true
                )
                error?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(it, color = DangerRed, fontSize = 12.sp)
                }
                Spacer(modifier = Modifier.height(24.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onDismiss, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder)
                    ) { Text("Cancel", color = TextSecondary) }
                    Button(
                        onClick = {
                            if (newName.trim().length < 2) error = "Name must be at least 2 characters"
                            else onConfirm(newName.trim())
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentTeal)
                    ) { Text("Save", color = Color.White, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Change Password Dialog
// ─────────────────────────────────────────────────────────────
@Composable
private fun ChangePasswordDialog(
    onDismiss: () -> Unit,
    onConfirm: (currentPass: String, newPass: String) -> Unit
) {
    var currentPass by remember { mutableStateOf("") }
    var newPass     by remember { mutableStateOf("") }
    var confirmPass by remember { mutableStateOf("") }
    var error       by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark),
            modifier = Modifier.fillMaxWidth().border(1.dp, CardBorder, RoundedCornerShape(24.dp))
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(AccentAmber.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(22.dp))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Change Password", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TextPrimary)
                }
                val performUpdate = {
                    val cleanCurrent = currentPass.replace("\n", "").replace("\r", "")
                    val cleanNew = newPass.replace("\n", "").replace("\r", "")
                    val cleanConfirm = confirmPass.replace("\n", "").replace("\r", "")
                    when {
                        cleanCurrent.isBlank() -> error = "Enter your current password"
                        cleanNew.length < 6    -> error = "New password must be at least 6 characters"
                        cleanNew != cleanConfirm -> error = "Passwords do not match"
                        else -> onConfirm(cleanCurrent, cleanNew)
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                OutlinedTextField(
                    value = currentPass, 
                    onValueChange = { currentPass = it.replace("\n", "").replace("\r", ""); error = null },
                    label = { Text("Current Password") },
                    leadingIcon = { Icon(Icons.Default.LockOpen, contentDescription = null, tint = AccentAmber) },
                    visualTransformation = PasswordVisualTransformation(), 
                    modifier = Modifier.fillMaxWidth(), 
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary, focusedBorderColor = AccentAmber, unfocusedBorderColor = CardBorder)
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = newPass, 
                    onValueChange = { newPass = it.replace("\n", "").replace("\r", ""); error = null },
                    label = { Text("New Password") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = AccentAmber) },
                    visualTransformation = PasswordVisualTransformation(), 
                    modifier = Modifier.fillMaxWidth(), 
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary, focusedBorderColor = AccentAmber, unfocusedBorderColor = CardBorder)
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = confirmPass, 
                    onValueChange = { confirmPass = it.replace("\n", "").replace("\r", ""); error = null },
                    label = { Text("Confirm New Password") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = AccentAmber) },
                    visualTransformation = PasswordVisualTransformation(), 
                    modifier = Modifier.fillMaxWidth(), 
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { performUpdate() }),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary, focusedBorderColor = AccentAmber, unfocusedBorderColor = CardBorder)
                )
                error?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(it, color = DangerRed, fontSize = 12.sp)
                }
                Spacer(modifier = Modifier.height(24.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder)
                    ) { Text("Cancel", color = TextSecondary) }
                    Button(
                        onClick = { performUpdate() },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentAmber)
                    ) { Text("Update", color = Color.White, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────
//  Delete Account Confirmation Dialog
// ─────────────────────────────────────────────────────────────
@Composable
private fun DeleteAccountDialog(
    userEmail: String,
    onDismiss: () -> Unit,
    onConfirm: (password: String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var error    by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark),
            modifier = Modifier.fillMaxWidth().border(1.dp, DangerRed.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
        ) {
            Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier.size(56.dp).clip(CircleShape).background(DangerRed.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null, tint = DangerRed, modifier = Modifier.size(30.dp))
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text("Delete Account", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = DangerRed, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "This will permanently delete your account and all data (transactions, budgets, reports). This action cannot be undone.",
                    fontSize = 13.sp, color = TextSecondary, textAlign = TextAlign.Center, lineHeight = 19.sp
                )
                val performDelete = {
                    val cleanPass = password.replace("\n", "").replace("\r", "")
                    if (cleanPass.isBlank()) error = "Password is required" 
                    else onConfirm(cleanPass)
                }

                Spacer(modifier = Modifier.height(20.dp))
                OutlinedTextField(
                    value = password, 
                    onValueChange = { password = it.replace("\n", "").replace("\r", ""); error = null },
                    label = { Text("Enter your password to confirm") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = DangerRed) },
                    visualTransformation = PasswordVisualTransformation(), 
                    modifier = Modifier.fillMaxWidth(), 
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { performDelete() }),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary, focusedBorderColor = DangerRed, unfocusedBorderColor = CardBorder)
                )
                error?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(it, color = DangerRed, fontSize = 12.sp)
                }
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = { performDelete() },
                    modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Delete My Account", color = Color.White, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(10.dp))
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel, keep my account", color = TextSecondary)
                }
            }
        }
    }
}
