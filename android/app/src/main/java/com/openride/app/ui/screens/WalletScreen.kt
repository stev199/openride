package com.openride.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.openride.app.AppViewModel
import com.openride.app.ui.components.MonoCard
import com.openride.app.ui.components.PrimaryButton
import com.openride.app.ui.theme.Manrope
import com.openride.app.ui.theme.MonoType
import com.openride.app.ui.theme.Muted

/** Screen 7: Wallet — points balance, top up/send/request/QR, recent activity with PIN. */
@Composable
fun WalletScreen(vm: AppViewModel, onBack: () -> Unit) {
    var dialog by remember { mutableStateOf<String?>(null) }
    var voucher by remember { mutableStateOf("") }
    var sendPhone by remember { mutableStateOf("") }
    var sendPoints by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { vm.refreshWallet() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Back", fontFamily = Manrope) }
            Text("Wallet", fontFamily = Manrope, style = MonoType.title)
        }
        Spacer(Modifier.height(8.dp))

        MonoCard {
            Text("Balance", fontFamily = Manrope, style = MonoType.caption, color = Muted)
            Text(
                "%,d pts".format(vm.walletPoints),
                fontFamily = Manrope,
                style = MonoType.display,
                modifier = Modifier.testTag("walletPoints"),
            )
            Text(
                "≈ $${"%.2f".format(vm.walletUsd)} · Daily send limit 500 pts",
                fontFamily = Manrope,
                style = MonoType.caption,
                color = Muted,
            )
        }
        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Top up") { dialog = "topup" }
            ActionButton("Send") { dialog = "send" }
            ActionButton("Request") { dialog = "request" }
            ActionButton("Scan QR") { dialog = "qr" }
        }
        Spacer(Modifier.height(16.dp))

        Text("Recent activity", fontFamily = Manrope, style = MonoType.bodyStrong)
        Spacer(Modifier.height(8.dp))
        vm.walletTx.take(12).forEach { tx ->
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row {
                    Column(Modifier.weight(1f)) {
                        Text(tx.note, fontFamily = Manrope, style = MonoType.body)
                        Text("${formatDate(tx.createdAt)} · ${if (tx.type == "send") "PIN confirmed" else tx.type.replaceFirstChar { it.uppercase() }}", fontFamily = Manrope, style = MonoType.caption, color = Muted)
                    }
                    Text(
                        (if (tx.points >= 0) "+" else "") + "%,d pts".format(tx.pointsInt),
                        fontFamily = Manrope,
                        style = MonoType.bodyStrong,
                        color = if (tx.points >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 6.dp))
            }
        }

        when (dialog) {
            "topup" -> {
                Spacer(Modifier.height(16.dp))
                MonoCard {
                    Text("Top up with voucher", fontFamily = Manrope, style = MonoType.bodyStrong)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = voucher,
                        onValueChange = { voucher = it.uppercase().take(12) },
                        placeholder = { Text("e.g. WELCOME", fontFamily = Manrope) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("voucherField"),
                    )
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton("Redeem", onClick = {
                        vm.topUp(voucher)
                        dialog = null
                        voucher = ""
                    })
                }
            }
            "send" -> {
                Spacer(Modifier.height(16.dp))
                MonoCard {
                    Text("Send points", fontFamily = Manrope, style = MonoType.bodyStrong)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = sendPhone, onValueChange = { sendPhone = it.take(16) }, placeholder = { Text("Phone e.g. +213555020202", fontFamily = Manrope) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = sendPoints, onValueChange = { sendPoints = it.filter { c -> c.isDigit() }.take(4) }, placeholder = { Text("Points", fontFamily = Manrope) }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pin, onValueChange = { pin = it.filter { c -> c.isDigit() }.take(4) }, placeholder = { Text("Wallet PIN", fontFamily = Manrope) }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton("Send", onClick = {
                        vm.sendPoints(sendPhone, sendPoints.toIntOrNull() ?: 0, pin)
                        dialog = null
                    })
                }
            }
            "request" -> {
                Spacer(Modifier.height(16.dp))
                MonoCard { Text("Request flow: share your number with a friend — they can send you points instantly.", fontFamily = Manrope, style = MonoType.body, color = Muted) }
            }
            "qr" -> {
                Spacer(Modifier.height(16.dp))
                MonoCard { Text("Scan QR: point the camera at another rider's wallet QR to send points.", fontFamily = Manrope, style = MonoType.body, color = Muted) }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun RowScope.ActionButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = Modifier.weight(1f),
    ) {
        Text(label, fontFamily = Manrope, style = MonoType.caption)
    }
}
