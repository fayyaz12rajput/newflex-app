package com.newflex.app.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

/**
 * My Account — shows the logged-in user's email, lets them edit their
 * profile (name and country), change their password, and log out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    user: FlexUser,
    accessToken: String,
    onBack: () -> Unit,
    onLogout: () -> Unit,
    onProfileUpdated: (FlexUser) -> Unit
) {
    var name by remember { mutableStateOf(user.name) }
    var country by remember { mutableStateOf(user.country) }
    var countryExpanded by remember { mutableStateOf(false) }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = NewFlexWhite,
        unfocusedTextColor = NewFlexWhite,
        focusedBorderColor = NewFlexCyan,
        unfocusedBorderColor = NewFlexMuted,
        cursorColor = NewFlexCyan,
        focusedLabelColor = NewFlexCyan,
        unfocusedLabelColor = NewFlexMuted
    )

    fun doSaveProfile() {
        error = null
        info = null
        if (country.isBlank()) {
            error = "Please select your country."
            return
        }
        busy = true
        scope.launch {
            val saveError = withContext(Dispatchers.IO) {
                SupabaseAuth.updateProfile(accessToken, name, country)
            }
            busy = false
            if (saveError != null) {
                error = saveError
            } else {
                val updated = user.copy(name = name.trim(), country = country)
                onProfileUpdated(updated)
                info = "Your profile has been updated."
            }
        }
    }

    fun doChangePassword() {
        error = null
        info = null
        if (newPassword.length < 6) {
            error = "New password must be at least 6 characters."
            return
        }
        if (newPassword != confirmPassword) {
            error = "Passwords do not match."
            return
        }
        busy = true
        scope.launch {
            val changeError = withContext(Dispatchers.IO) {
                SupabaseAuth.changePassword(accessToken, newPassword)
            }
            busy = false
            if (changeError != null) {
                error = changeError
            } else {
                info = "Your password has been changed."
                newPassword = ""
                confirmPassword = ""
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = NewFlexWhite
                )
            }
            Text(
                text = "My Account",
                color = NewFlexWhite,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(12.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = NewFlexNavyLight)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(text = "Email", color = NewFlexMuted, fontSize = 13.sp)
                Text(text = user.email, color = NewFlexWhite, fontSize = 16.sp)
                Spacer(modifier = Modifier.height(12.dp))
                Text(text = "Name", color = NewFlexMuted, fontSize = 13.sp)
                Text(
                    text = user.name.ifBlank { "Not set" },
                    color = NewFlexWhite,
                    fontSize = 16.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(text = "Country", color = NewFlexMuted, fontSize = 13.sp)
                Text(
                    text = user.country.ifBlank { "Not set" },
                    color = NewFlexWhite,
                    fontSize = 16.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Edit Profile",
            color = NewFlexWhite,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Change your name or country any time.",
            color = NewFlexMuted,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it; error = null; info = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = "Your name") },
            singleLine = true,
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
        Spacer(modifier = Modifier.height(12.dp))
        if (error != null) {
            Text(text = error ?: "", color = Color(0xFFF87171), fontSize = 14.sp)
            Spacer(modifier = Modifier.height(8.dp))
        }
        if (info != null) {
            Text(text = info ?: "", color = NewFlexCyan, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(8.dp))
        }
        Button(
            onClick = { doSaveProfile() },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
        ) {
            if (busy) {
                CircularProgressIndicator(color = NewFlexWhite)
            } else {
                Text(text = "Save Profile", color = NewFlexWhite, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Change Password",
            color = NewFlexWhite,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Set a new password for your account.",
            color = NewFlexMuted,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = newPassword,
            onValueChange = { newPassword = it; error = null; info = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = "New password") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
            colors = fieldColors
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = confirmPassword,
            onValueChange = { confirmPassword = it; error = null; info = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = "Confirm new password") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
            colors = fieldColors
        )
        Spacer(modifier = Modifier.height(12.dp))
        if (error != null) {
            Text(text = error ?: "", color = Color(0xFFF87171), fontSize = 14.sp)
            Spacer(modifier = Modifier.height(8.dp))
        }
        if (info != null) {
            Text(text = info ?: "", color = NewFlexCyan, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(8.dp))
        }
        Button(
            onClick = { doChangePassword() },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = NewFlexViolet)
        ) {
            if (busy) {
                CircularProgressIndicator(color = NewFlexWhite)
            } else {
                Text(text = "Change Password", color = NewFlexWhite, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        OutlinedButton(
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = "Log Out", color = NewFlexRed, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}
