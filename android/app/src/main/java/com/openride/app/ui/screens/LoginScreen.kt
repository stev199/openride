package com.openride.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.openride.app.AppViewModel
import com.openride.app.ui.components.PrimaryButton
import com.openride.app.ui.components.SecondaryButton
import com.openride.app.ui.theme.Manrope
import com.openride.app.ui.theme.MonoType
import com.openride.app.ui.theme.Muted

/** Screen 1: Ride anywhere. Even offline. Phone + OTP login. */
@Composable
fun LoginScreen(vm: AppViewModel, onLoggedIn: () -> Unit) {
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var stage by remember { mutableStateOf("phone") } // phone -> otp
    var pendingOtp by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }

    val loggedIn = vm.token != null
    LaunchedEffect(loggedIn) { if (loggedIn) onLoggedIn() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Spacer(Modifier.height(48.dp))
        Text("Ride anywhere.", fontFamily = Manrope, style = MonoType.display, modifier = Modifier.testTag("hero"))
        Text("Even offline.", fontFamily = Manrope, style = MonoType.display, color = Muted)
        Spacer(Modifier.height(12.dp))
        Text(
            "Book in seconds, with or without internet.",
            fontFamily = Manrope,
            style = MonoType.body,
            color = Muted,
        )
        Spacer(Modifier.height(36.dp))

        if (stage == "phone") {
            Text("Phone number", fontFamily = Manrope, style = MonoType.caption, color = Muted)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "+213",
                    fontFamily = Manrope,
                    style = MonoType.bodyStrong,
                    modifier = Modifier.padding(end = 10.dp),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.filter { c -> c.isDigit() }.take(9) },
                    placeholder = { Text("555 010 101", fontFamily = Manrope) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier.fillMaxWidth().testTag("phoneField"),
                )
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                text = "Continue",
                onClick = {
                    vm.requestOtp("+213${phone.filter { it.isDigit() }}") { otp -> pendingOtp = otp }
                    stage = "otp"
                },
                enabled = phone.filter { it.isDigit() }.length >= 8,
                loading = vm.loading,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "or continue with",
                fontFamily = Manrope,
                style = MonoType.caption,
                color = Muted,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton("Telegram code", onClick = { /* demo: same OTP flow */ }, modifier = Modifier.weight(1f))
                SecondaryButton("Email", onClick = { /* demo: same OTP flow */ }, modifier = Modifier.weight(1f))
            }
        } else {
            Text("Enter the 6-digit code", fontFamily = Manrope, style = MonoType.title)
            Spacer(Modifier.height(6.dp))
            Text(
                "Sent to +213 ${phone.take(3)} ${phone.drop(3)}",
                fontFamily = Manrope,
                style = MonoType.caption,
                color = Muted,
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.filter { it.isDigit() }.take(6) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().testTag("otpField"),
            )
            // Demo mode: auto-fill the OTP the backend returned
            LaunchedEffect(pendingOtp) {
                pendingOtp?.let { code = it }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                placeholder = { Text("Your name (new users)", fontFamily = Manrope) },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                text = "Verify",
                onClick = { vm.verifyOtp("+213${phone.filter { it.isDigit() }}", code, name.ifBlank { null }) },
                enabled = code.length == 6,
                loading = vm.loading,
            )
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { stage = "phone" }) {
                Text("Change number", fontFamily = Manrope, style = MonoType.body)
            }
        }

        Spacer(Modifier.height(16.dp))
        vm.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, style = MonoType.caption)
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "By continuing you accept the Terms and Privacy Policy.",
            fontFamily = Manrope,
            style = MonoType.caption,
            color = Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(32.dp))
    }
}
