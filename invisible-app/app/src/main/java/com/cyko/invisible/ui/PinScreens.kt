package com.cyko.invisible.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Code entry with an on-screen keypad (never the system keyboard, which may learn digits). */
@Composable
fun PinPad(
    title: String,
    subtitle: String,
    error: String?,
    busy: Boolean,
    onSubmit: (String) -> Unit,
    onChange: () -> Unit = {},
) {
    var pin by remember { mutableStateOf("") } // never saved to the instance-state bundle
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Outlined.VisibilityOff, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(maxOf(4, pin.length)) { i ->
                Surface(
                    Modifier.size(14.dp), shape = CircleShape,
                    color = if (i < pin.length) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                ) {}
            }
        }
        Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
            when {
                busy -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                error != null -> Text(error, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }
        }
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "OK"))
        Column(Modifier.widthIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { key ->
                        val m = Modifier.weight(1f).height(64.dp)
                        when (key) {
                            "⌫" -> IconButton(onClick = { pin = pin.dropLast(1); onChange() }, modifier = m) {
                                Icon(Icons.AutoMirrored.Outlined.Backspace, "Effacer")
                            }
                            "OK" -> TextButton(
                                onClick = { if (!busy) { onSubmit(pin); pin = "" } },
                                enabled = pin.length >= 4 && !busy, modifier = m,
                            ) { Text("OK", fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
                            else -> FilledTonalButton(
                                onClick = { if (pin.length < 12) { pin += key; onChange() } }, modifier = m,
                            ) { Text(key, fontSize = 22.sp) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SetupPinScreen(vm: VaultViewModel) {
    var first by rememberSaveable { mutableStateOf<String?>(null) }
    if (first == null) {
        PinPad(
            title = "Créez votre code secret",
            subtitle = "4 à 12 chiffres. Il protège l'accès à vos applications privées.",
            error = vm.pinError, busy = vm.busy,
            onSubmit = { if (com.cyko.invisible.core.PinHasher.isValidPin(it)) first = it else vm.createPin(it, it) },
            onChange = vm::clearPinError,
        )
    } else {
        PinPad(
            title = "Confirmez le code",
            subtitle = "Saisissez-le une seconde fois.",
            error = vm.pinError, busy = vm.busy,
            onSubmit = { vm.createPin(first!!, it); if (vm.pinError != null) first = null },
            onChange = vm::clearPinError,
        )
    }
}

@Composable
fun UnlockScreen(vm: VaultViewModel) = PinPad(
    title = "Invisible",
    subtitle = "Saisissez votre code secret.",
    error = vm.pinError, busy = vm.busy,
    onSubmit = vm::unlock,
    onChange = vm::clearPinError,
)
