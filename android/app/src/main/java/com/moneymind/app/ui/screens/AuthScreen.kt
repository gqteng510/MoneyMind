package com.moneymind.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneymind.app.R
import com.moneymind.app.data.model.User
import com.moneymind.app.ui.theme.*
import com.moneymind.app.utils.EmailValidationUtils
import kotlinx.coroutines.delay

@Composable
fun AuthScreen(
    onAuthSuccess: (User) -> Unit,
    onLoginClick: (email: String, pass: String, (User?, String?, Boolean) -> Unit) -> Unit,
    onRegisterClick: (name: String, email: String, pass: String, (User?, String?) -> Unit) -> Unit,
    onResendVerificationClick: ((Boolean, String) -> Unit) -> Unit = { cb -> cb(false, "Resend unavailable") },
    onCheckVerifiedClick: ((User?, String?) -> Unit) -> Unit = { cb -> cb(null, "Verification check unavailable") },
    onForgotPasswordClick: (email: String, (Boolean, String) -> Unit) -> Unit = { _, cb -> cb(false, "Reset unavailable") }
) {
    var isRegisterMode by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var pendingVerificationEmail by remember { mutableStateOf<String?>(null) }
    var resendCooldownSeconds by remember { mutableStateOf(0) }
    var isVerificationBusy by remember { mutableStateOf(false) }
    var showForgotPasswordDialog by remember { mutableStateOf(false) }
    var resetCooldownSeconds by remember { mutableStateOf(0) }

    LaunchedEffect(resendCooldownSeconds) {
        if (resendCooldownSeconds > 0) {
            delay(1000L)
            resendCooldownSeconds -= 1
        }
    }

    LaunchedEffect(resetCooldownSeconds) {
        if (resetCooldownSeconds > 0) {
            delay(1000L)
            resetCooldownSeconds -= 1
        }
    }

    val keyboardController = LocalSoftwareKeyboardController.current

    val performSubmit: () -> Unit = {
        keyboardController?.hide()
        val cleanEmail = email.replace("\n", "").replace("\r", "").trim()
        val cleanPass = password.replace("\n", "").replace("\r", "")
        val cleanConfirmPass = confirmPassword.replace("\n", "").replace("\r", "")
        val cleanName = name.replace("\n", "").replace("\r", "").trim()

        errorMessage = null
        successMessage = null
        isLoading = true
        if (isRegisterMode) {
            val emailCheck = EmailValidationUtils.validate(cleanEmail)
            if (cleanName.length < 2) {
                errorMessage = "Please enter your full name (at least 2 characters)"
                isLoading = false
            } else if (!emailCheck.isValid) {
                errorMessage = emailCheck.errorMessage
                isLoading = false
            } else if (cleanPass.length < 6) {
                errorMessage = "Password must be at least 6 characters"
                isLoading = false
            } else if (cleanPass != cleanConfirmPass) {
                errorMessage = "Passwords do not match. Please re-enter to confirm."
                isLoading = false
            } else {
                onRegisterClick(cleanName, emailCheck.normalizedEmail, cleanPass) { user, err ->
                    isLoading = false
                    if (user != null) {
                        isRegisterMode = false
                        confirmPassword = ""
                        pendingVerificationEmail = emailCheck.normalizedEmail
                        resendCooldownSeconds = 60
                        successMessage = "Your account has been created successfully. Please check your email and click the verification link before logging in."
                    } else {
                        errorMessage = err ?: "Registration failed"
                    }
                }
            }
        } else {
            val emailCheck = EmailValidationUtils.validate(cleanEmail)
            if (!emailCheck.isValid) {
                errorMessage = emailCheck.errorMessage
                isLoading = false
            } else if (cleanPass.length < 6) {
                errorMessage = "Password must be at least 6 characters"
                isLoading = false
            } else {
                onLoginClick(emailCheck.normalizedEmail, cleanPass) { user, err, needsVerification ->
                    isLoading = false
                    if (user != null) {
                        pendingVerificationEmail = null
                        onAuthSuccess(user)
                    } else {
                        if (needsVerification) {
                            pendingVerificationEmail = emailCheck.normalizedEmail
                        }
                        errorMessage = err ?: "Account not found in Firebase. Please register a new account first."
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepNavy)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // App Logo & Branding
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(CardDark)
                    .border(1.dp, CardBorder, RoundedCornerShape(26.dp))
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.app_logo_emblem),
                    contentDescription = "MoneyMind Logo",
                    modifier = Modifier.size(78.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "MoneyMind",
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary
            )
            Text(
                text = "AI-Powered Financial Analytics",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.5.sp,
                color = Color(0xFFD4AF37)
            )

            Spacer(modifier = Modifier.height(32.dp))

            // Auth Card
            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = CardDark),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, CardBorder, RoundedCornerShape(28.dp))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Mode Selector Pill
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(DeepNavy)
                            .padding(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (!isRegisterMode) AccentGold else Color.Transparent)
                                .clickable {
                                    isRegisterMode = false
                                    errorMessage = null
                                    successMessage = null
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Login",
                                color = if (!isRegisterMode) DeepNavy else TextSecondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isRegisterMode) AccentGold else Color.Transparent)
                                .clickable {
                                    isRegisterMode = true
                                    errorMessage = null
                                    successMessage = null
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Register",
                                color = if (isRegisterMode) DeepNavy else TextSecondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    if (isRegisterMode) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.replace("\n", "").replace("\r", "") },
                            label = { Text("Full Name") },
                            supportingText = {
                                Text(
                                    "Format: At least 2 characters (e.g. Ali Ahmad)",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = AccentTeal) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Next
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it.replace("\n", "").replace("\r", "").trim() },
                        label = { Text("Email Address") },
                        supportingText = {
                            Text(
                                "Format: name@domain (e.g. @gmail.com, @yahoo.com.my, @edu.my)",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Email, contentDescription = null, tint = AccentTeal) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it.replace("\n", "").replace("\r", "") },
                        label = { Text("Password") },
                        supportingText = {
                            Text(
                                "Format: Minimum 6 characters",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = AccentTeal) },
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                    tint = TextSecondary
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = if (isRegisterMode) ImeAction.Next else ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { if (!isRegisterMode) performSubmit() }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    if (isRegisterMode) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val passwordMismatch = confirmPassword.isNotEmpty() && confirmPassword != password
                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = { confirmPassword = it.replace("\n", "").replace("\r", "") },
                            label = { Text("Confirm Password") },
                            isError = passwordMismatch,
                            supportingText = {
                                Text(
                                    text = if (passwordMismatch) "Passwords do not match" else "Re-enter your password to confirm",
                                    color = if (passwordMismatch) DangerRed else TextSecondary,
                                    fontSize = 11.sp
                                )
                            },
                            visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = AccentTeal) },
                            trailingIcon = {
                                IconButton(onClick = { confirmPasswordVisible = !confirmPasswordVisible }) {
                                    Icon(
                                        imageVector = if (confirmPasswordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (confirmPasswordVisible) "Hide confirm password" else "Show confirm password",
                                        tint = TextSecondary
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { performSubmit() }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )
                    }

                    if (!isRegisterMode) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                text = "Forgot Password?",
                                color = GoldLight,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable {
                                    errorMessage = null
                                    successMessage = null
                                    showForgotPasswordDialog = true
                                }
                            )
                        }
                    }

                    // Success Message Banner (e.g. after registering)
                    if (successMessage != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF132B1F)),
                            border = BorderStroke(1.dp, Color(0xFF10B981)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "✓ " + successMessage!!,
                                    color = Color(0xFF6EE7B7),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    // Error & Reminder Message Card
                    if (errorMessage != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        val isReminder = errorMessage!!.contains("register", ignoreCase = true) ||
                                         errorMessage!!.contains("not found", ignoreCase = true)
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isReminder) Color(0xFF2E2211) else Color(0xFF2E1417)
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (isReminder) Color(0xFFF59E0B) else DangerRed
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = (if (isReminder) "⚠️ " else "✕ ") + (errorMessage ?: ""),
                                    color = if (isReminder) Color(0xFFFDE68A) else DangerRed,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                if (!isRegisterMode && isReminder) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "👉 Don't have an account? Tap here to Register",
                                        color = AccentTeal,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable {
                                            isRegisterMode = true
                                            errorMessage = null
                                            successMessage = null
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Verification Actions Card (when awaiting email verification)
                    if (pendingVerificationEmail != null && !isRegisterMode) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A2538)),
                            border = BorderStroke(1.dp, AccentGold.copy(alpha = 0.55f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Email Verification Required (${pendingVerificationEmail})",
                                    color = GoldLight,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Button(
                                    onClick = {
                                        isVerificationBusy = true
                                        errorMessage = null
                                        successMessage = null
                                        onCheckVerifiedClick { verifiedUser, err ->
                                            isVerificationBusy = false
                                            if (verifiedUser != null) {
                                                pendingVerificationEmail = null
                                                onAuthSuccess(verifiedUser)
                                            } else {
                                                errorMessage = err ?: "Your email is not verified yet. Please check your inbox."
                                            }
                                        }
                                    },
                                    enabled = !isVerificationBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentGold),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (isVerificationBusy) {
                                        CircularProgressIndicator(color = DeepNavy, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = "I've Verified My Email",
                                        color = DeepNavy,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        isVerificationBusy = true
                                        errorMessage = null
                                        successMessage = null
                                        onResendVerificationClick { ok, msg ->
                                            isVerificationBusy = false
                                            if (ok) {
                                                resendCooldownSeconds = 60
                                                successMessage = msg
                                            } else {
                                                errorMessage = msg
                                            }
                                        }
                                    },
                                    enabled = resendCooldownSeconds == 0 && !isVerificationBusy,
                                    border = BorderStroke(
                                        1.dp,
                                        if (resendCooldownSeconds == 0) AccentGold else TextMuted
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (resendCooldownSeconds > 0) {
                                            "Resend Verification Email (${resendCooldownSeconds}s)"
                                        } else {
                                            "Resend Verification Email"
                                        },
                                        color = if (resendCooldownSeconds == 0) GoldLight else TextMuted,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Button(
                        onClick = { performSubmit() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGold),
                        enabled = !isLoading
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(color = DeepNavy, modifier = Modifier.size(24.dp))
                        } else {
                            Text(
                                text = if (isRegisterMode) "Create Account" else "Sign In to MoneyMind",
                                color = DeepNavy,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = "Protected by Firebase Security & ML Anomaly Shield",
                color = TextMuted,
                fontSize = 12.sp
            )
        }
    }

    if (showForgotPasswordDialog) {
        ForgotPasswordDialog(
            initialEmail = email,
            cooldownSeconds = resetCooldownSeconds,
            onDismiss = { showForgotPasswordDialog = false },
            onSendReset = { resetEmail, onResult ->
                onForgotPasswordClick(resetEmail) { ok, msg ->
                    if (ok) {
                        resetCooldownSeconds = 60
                    }
                    onResult(ok, msg)
                }
            }
        )
    }
}

@Composable
private fun ForgotPasswordDialog(
    initialEmail: String,
    cooldownSeconds: Int,
    onDismiss: () -> Unit,
    onSendReset: (String, (Boolean, String) -> Unit) -> Unit
) {
    var resetEmail by remember { mutableStateOf(initialEmail) }
    var isSending by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var isSuccess by remember { mutableStateOf(false) }

    androidx.compose.ui.window.Dialog(onDismissRequest = { if (!isSending) onDismiss() }) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark),
            modifier = Modifier.border(1.dp, CardBorder, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text(
                    text = "Reset Password",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Enter your registered email address and we will send you a password reset link.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = resetEmail,
                    onValueChange = { resetEmail = it.replace("\n", "").replace("\r", "").trim() },
                    label = { Text("Email Address") },
                    supportingText = {
                        Text(
                            "Format: name@domain (e.g. @gmail.com, @yahoo.com.my, @edu.my)",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null, tint = AccentTeal) },
                    singleLine = true,
                    enabled = !isSending,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )

                if (feedbackMessage != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = feedbackMessage!!,
                        color = if (isSuccess) Color(0xFF6EE7B7) else DangerRed,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !isSending
                    ) {
                        Text(if (isSuccess) "Back to Login" else "Cancel", color = TextMuted)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val check = EmailValidationUtils.validate(resetEmail)
                            if (!check.isValid) {
                                isSuccess = false
                                feedbackMessage = check.errorMessage
                            } else {
                                isSending = true
                                feedbackMessage = null
                                onSendReset(check.normalizedEmail) { ok, msg ->
                                    isSending = false
                                    isSuccess = ok
                                    feedbackMessage = msg
                                }
                            }
                        },
                        enabled = !isSending && cooldownSeconds == 0,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGold),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isSending) {
                            CircularProgressIndicator(color = DeepNavy, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = if (cooldownSeconds > 0) "Send Reset Link (${cooldownSeconds}s)" else "Send Reset Link",
                            color = DeepNavy,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}
