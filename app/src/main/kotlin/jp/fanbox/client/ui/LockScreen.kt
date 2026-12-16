package jp.fanbox.client.ui

import androidx.compose.ui.res.stringResource
import jp.fanbox.client.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import jp.fanbox.client.AppLock
import jp.fanbox.client.LockEntry
import jp.fanbox.client.PinLength
import jp.fanbox.client.isAppPin
import kotlinx.coroutines.launch

@Composable
internal fun LockScreen(lock: AppLock) {
    val entry by lock.entry.collectAsStateWithLifecycle()
    val input = remember(entry) { TextFieldState() }
    val confirmation = remember(entry) { TextFieldState() }
    var error by remember(entry) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ready = if (entry == LockEntry.Legacy) input.text.isNotEmpty()
        else input.text.isAppPin() && (entry != LockEntry.EnrollPin || confirmation.text.isAppPin())

    fun submit() {
        if (!ready || busy) return
        val value = input.text.toString()
        if (entry == LockEntry.EnrollPin && value != confirmation.text.toString()) {
            error = "新しいPINが一致しません。"
            confirmation.clearText()
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                error = if (entry == LockEntry.EnrollPin) lock.enroll(value) else lock.unlock(value)
                input.clearText()
                confirmation.clearText()
            } finally {
                busy = false
            }
        }
    }

    Screen(stringResource(R.string.app_name)) { modifier ->
        ScreenList(modifier, scrollbar = false) {
            item {
                Box(Modifier.fillMaxWidth().padding(top = 32.dp), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Icon(Icons.Rounded.Lock, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(if (entry == LockEntry.EnrollPin) "新しいPINを設定" else "アプリのロック解除",
                            style = MaterialTheme.typography.headlineSmall)
                        when (entry) {
                            LockEntry.Legacy -> OutlinedSecureTextField(
                                input, modifier = Modifier.fillMaxWidth(), enabled = !busy,
                                label = { Text("以前のパスワード") }, textObfuscationMode = TextObfuscationMode.Hidden,
                                onKeyboardAction = { submit() },
                            )
                            LockEntry.Pin -> PinInput(input, "数字6桁のPIN", !busy, done = ::submit)
                            LockEntry.EnrollPin -> {
                                PinInput(input, "新しいPIN", !busy)
                                PinInput(confirmation, "新しいPINを確認", !busy, done = ::submit)
                            }
                        }
                        PinError(error)
                        Button(onClick = ::submit, enabled = ready && !busy, modifier = Modifier.fillMaxWidth()) {
                            Text(if (entry == LockEntry.EnrollPin) "PINを設定" else "ロック解除")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PinSettings(lock: AppLock, enabled: Boolean, remove: Boolean, dismiss: () -> Unit) {
    val current = remember { TextFieldState() }
    val pin = remember { TextFieldState() }
    val confirmation = remember { TextFieldState() }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ready = (!enabled || current.text.isAppPin()) && (remove || (pin.text.isAppPin() && confirmation.text.isAppPin()))

    fun save() {
        if (!ready || busy) return
        val replacement = if (remove) null else pin.text.toString()
        if (replacement != null && replacement != confirmation.text.toString()) {
            error = "新しいPINが一致しません。"
            confirmation.clearText()
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                error = lock.change(current.text.toString(), replacement)
                if (error == null) dismiss() else current.clearText()
            } finally {
                busy = false
            }
        }
    }

    ModalBottomSheet(onDismissRequest = { if (!busy) dismiss() }) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 22.dp, end = 22.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(if (remove) "起動時ロックを解除" else if (enabled) "PINを変更" else "起動時PINを設定",
                style = MaterialTheme.typography.headlineSmall)
            if (enabled) PinInput(current, "現在のPIN", !busy, done = if (remove) ::save else null)
            if (!remove) {
                PinInput(pin, "新しいPIN（数字6桁）", !busy)
                PinInput(confirmation, "新しいPINを確認", !busy, done = ::save)
            }
            PinError(error)
            Button(onClick = ::save, enabled = ready && !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (remove) "ロックを解除" else "PINを保存")
            }
        }
    }
}

@Composable
private fun PinInput(state: TextFieldState, label: String, enabled: Boolean, done: (() -> Unit)? = null) {
    var focused by remember { mutableStateOf(false) }
    val length = state.text.length
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clearAndSetSemantics {})
        BasicSecureTextField(
            state = state, enabled = enabled,
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.semantics {
                contentDescription = label
                stateDescription = "6桁中${length}桁入力済み"
            },
            inputTransformation = InputTransformation {
                if (this.length > PinLength || asCharSequence().any { it !in '0'..'9' }) revertAllChanges()
            },
            textObfuscationMode = TextObfuscationMode.Hidden,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword,
                imeAction = if (done == null) ImeAction.Next else ImeAction.Done),
            onKeyboardAction = { default -> if (done == null) default() else done() },
            decorator = { inner ->
                Box {
                    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(PinLength) { index ->
                            val active = focused && index == length.coerceAtMost(PinLength - 1)
                            Surface(
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(if (active) 2.dp else 1.dp,
                                    if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (index < length) Text("●", color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                    Box(Modifier.matchParentSize().alpha(0f), contentAlignment = Alignment.CenterStart) { inner() }
                }
            },
        )
    }
}

@Composable
private fun PinError(message: String?) {
    message?.let {
        Text(it, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

