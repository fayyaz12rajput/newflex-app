package com.newflex.app.ui

import android.util.Patterns
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newflex.app.data.AuthResult
import com.newflex.app.data.FlexUser
import com.newflex.app.data.SupabaseAuth
import com.newflex.app.ui.theme.NewFlexCyan
import com.newflex.app.ui.theme.NewFlexMuted
import com.newflex.app.ui.theme.NewFlexNavyLight
import com.newflex.app.ui.theme.NewFlexRed
import com.newflex.app.ui.theme.NewFlexViolet
import com.newflex.app.ui.theme.NewFlexWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

private enum class AuthMode { LOGIN, SIGNUP, FORGOT }

private fun isValidEmail(email: String): Boolean =
    email.isNotBlank() && Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()

/**
 * Login / Sign Up / Forgot Password for New Flex (Supabase Auth).
 * Login is the first/default screen; Sign Up is a secondary link
 * ("Don't have an account? Sign up") for users without an account.
 * Sign Up: email, password, confirm password, country, and a simple in-app
 * human check ("I'm not a robot" + an addition question). This is a basic
 * in-app check, not Google reCAPTCHA.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthScreen(
    onAuthSuccess: (FlexUser, String, String) -> Unit,
    onContinueAsGuest: () -> Unit
) {
    var mode by remember { mutableStateOf(AuthMode.LOGIN) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("") }
    var countryExpanded by remember { mutableStateOf(false) }
    var humanChecked by remember { mutableStateOf(false) }
    var captchaAnswer by remember { mutableStateOf("") }
    var captchaSeed by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    // Simple addition question, regenerated when the seed changes.
    val (captchaA, captchaB) = remember(captchaSeed) {
        val r = Random(1234L + captchaSeed * 7919L)
        r.nextInt(2, 10) to r.nextInt(2, 10)
    }

    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = NewFlexWhite,
        unfocusedTextColor = NewFlexWhite,
        focusedBorderColor = NewFlexCyan,
        unfocusedBorderColor = NewFlexMuted,
        cursorColor = NewFlexCyan,
        focusedLabelColor = NewFlexCyan,
        unfocusedLabelColor = NewFlexMuted
    )

    fun doLogin() {
        error = null
        info = null
        if (!isValidEmail(email)) {
            error = "Enter a valid email address."
            return
        }
        if (password.isBlank()) {
            error = "Enter your password."
            return
        }
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { SupabaseAuth.signIn(email, password) }
            busy = false
            when (result) {
                is AuthResult.Success -> onAuthSuccess(result.user, result.accessToken, result.refreshToken)
                is AuthResult.Error -> error = result.message
            }
        }
    }

    fun doSignUp() {
        error = null
        info = null
        if (!isValidEmail(email)) {
            error = "Enter a valid email address."
            return
        }
        if (password.length < 6) {
            error = "Password must be at least 6 characters."
            return
        }
        if (password != confirmPassword) {
            error = "Passwords do not match."
            return
        }
        if (country.isBlank()) {
            error = "Please select your country."
            return
        }
        if (!humanChecked) {
            error = "Please confirm you are not a robot."
            return
        }
        if (captchaAnswer.trim().toIntOrNull() != captchaA + captchaB) {
            error = "Wrong answer. Please try the human check again."
            captchaSeed += 1
            captchaAnswer = ""
            return
        }
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { SupabaseAuth.signUp(email, password, country, name) }
            busy = false
            when (result) {
                is AuthResult.Success -> onAuthSuccess(result.user, result.accessToken, result.refreshToken)
                is AuthResult.Error -> error = result.message
            }
        }
    }

    fun doForgot() {
        error = null
        info = null
        if (!isValidEmail(email)) {
            error = "Enter the email address of your account."
            return
        }
        busy = true
        scope.launch {
            val resetError = withContext(Dispatchers.IO) { SupabaseAuth.sendPasswordReset(email) }
            busy = false
            if (resetError != null) {
                error = resetError
            } else {
                info = "We sent a password reset link to ${email.trim()}. " +
                    "Open the link from your Gmail, choose a new password, then log in here with it."
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "New Flex",
            color = NewFlexRed,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = when (mode) {
                AuthMode.LOGIN -> "Log in to your account"
                AuthMode.SIGNUP -> "Create your free account"
                AuthMode.FORGOT -> "Reset your password"
            },
            color = NewFlexMuted,
            fontSize = 14.sp
        )
        Spacer(modifier = Modifier.height(28.dp))

        OutlinedTextField(
            value = email,
            onValueChange = { email = it; error = null; info = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = "Email") },
            placeholder = { Text(text = "you@example.com", color = NewFlexMuted) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            colors = fieldColors
        )
        Spacer(modifier = Modifier.height(12.dp))

        if (mode != AuthMode.FORGOT) {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it; error = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = "Password") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (mode == AuthMode.SIGNUP) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; error = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = "Your name (optional)") },
                placeholder = { Text(text = "Your name", color = NewFlexMuted) },
                singleLine = true,
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it; error = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = "Confirm password") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
                colors = fieldColors
            )
            Spacer(modifier = Modifier.height(12.dp))

            ExposedDropdownMenuBox(
                expanded = countryExpanded,
                onExpandedChange = { countryExpanded = it }
            ) {
                OutlinedTextField(
                    value = country,
                    onValueChange = {},
                    modifier = Modifier
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        .fillMaxWidth(),
                    readOnly = true,
                    label = { Text(text = "Country") },
                    placeholder = { Text(text = "Select your country", color = NewFlexMuted) },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = countryExpanded)
                    },
                    colors = fieldColors
                )
                ExposedDropdownMenu(
                    expanded = countryExpanded,
                    onDismissRequest = { countryExpanded = false }
                ) {
                    COUNTRIES.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(text = item, color = NewFlexWhite) },
                            onClick = {
                                country = item
                                countryExpanded = false
                                error = null
                            }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            // Human check: checkbox + a simple addition question.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = humanChecked,
                    onCheckedChange = { humanChecked = it; error = null }
                )
                Text(
                    text = "I'm not a robot",
                    color = NewFlexWhite,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = "Prove you are human: what is $captchaA + $captchaB?",
                color = NewFlexMuted,
                fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = captchaAnswer,
                    onValueChange = { captchaAnswer = it.filter { ch -> ch.isDigit() }; error = null },
                    modifier = Modifier.weight(1f),
                    label = { Text(text = "Your answer") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = fieldColors
                )
                TextButton(onClick = {
                    captchaSeed += 1
                    captchaAnswer = ""
                }) {
                    Text(text = "New question", color = NewFlexCyan, fontSize = 13.sp)
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "This is a simple in-app check to stop bots.",
                color = NewFlexMuted,
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (mode == AuthMode.FORGOT) {
            Text(
                text = "Enter the Gmail you signed up with. We will email you a link " +
                    "to set a new password, then you can log in with it.",
                color = NewFlexMuted,
                fontSize = 13.sp
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        if (error != null) {
            Text(
                text = error ?: "",
                color = Color(0xFFF87171),
                fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        if (info != null) {
            Text(
                text = info ?: "",
                color = NewFlexCyan,
                fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        Button(
            onClick = {
                when (mode) {
                    AuthMode.LOGIN -> doLogin()
                    AuthMode.SIGNUP -> doSignUp()
                    AuthMode.FORGOT -> doForgot()
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
        ) {
            if (busy) {
                CircularProgressIndicator(color = NewFlexWhite)
            } else {
                Text(
                    text = when (mode) {
                        AuthMode.LOGIN -> "Log In"
                        AuthMode.SIGNUP -> "Sign Up"
                        AuthMode.FORGOT -> "Send Reset Link"
                    },
                    color = NewFlexWhite,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        when (mode) {
            AuthMode.LOGIN -> {
                TextButton(onClick = { mode = AuthMode.FORGOT; error = null; info = null }) {
                    Text(text = "Forgot password?", color = NewFlexCyan)
                }
                TextButton(onClick = { mode = AuthMode.SIGNUP; error = null; info = null }) {
                    Text(text = "Don't have an account? Sign up", color = NewFlexCyan)
                }
            }
            AuthMode.SIGNUP -> {
                TextButton(onClick = { mode = AuthMode.LOGIN; error = null; info = null }) {
                    Text(text = "Already have an account? Log in", color = NewFlexCyan)
                }
            }
            AuthMode.FORGOT -> {
                TextButton(onClick = { mode = AuthMode.LOGIN; error = null; info = null }) {
                    Text(text = "Back to login", color = NewFlexCyan)
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        OutlinedButton(
            onClick = onContinueAsGuest,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = "Continue as Guest", color = NewFlexCyan, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Browse without an account. You can log in or sign up any time from the Account icon.",
            color = NewFlexMuted,
            fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
