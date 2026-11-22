@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package ru.nnk.tabletcatalog.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import ru.nnk.tabletcatalog.BuildConfig
import ru.nnk.tabletcatalog.content.ContentSource
import ru.nnk.tabletcatalog.kiosk.KioskController
import ru.nnk.tabletcatalog.kiosk.KioskRules
import ru.nnk.tabletcatalog.kiosk.PinGate

@Composable
private fun DialogCard(onDismiss: () -> Unit, maxWidth: Int, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .widthIn(max = maxWidth.dp)
                .reportTouches(LocalLastTouch.current)
                .semantics { testTagsAsResourceId = true },
        ) { content() }
    }
}

@Composable
fun PinDialog(gate: PinGate, expected: String, onDismiss: () -> Unit, onAccepted: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun submit() {
        when (val r = gate.check(pin, expected)) {
            PinGate.Outcome.Accepted -> onAccepted()
            is PinGate.Outcome.Wrong -> message = "Неверный PIN. Осталось попыток: ${r.attemptsLeft}"
            is PinGate.Outcome.Locked -> message = "Слишком много попыток. Подождите ${r.secondsLeft} с"
        }
        pin = ""
    }

    val shown = message
    DialogCard(onDismiss, 420) {
        Column(Modifier.padding(24.dp)) {
            Text("Служебный вход", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Введите PIN администратора",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
            OutlinedTextField(
                value = pin,
                onValueChange = { v -> pin = v.filter { it.isDigit() }.take(8) },
                singleLine = true,
                label = { Text("PIN") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                isError = message != null,
                supportingText = if (shown != null) ({ Text(shown) }) else null,
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("pin"),
            )
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Отмена") }
                Spacer(Modifier.padding(4.dp))
                Button(onClick = { submit() }, enabled = pin.length >= 4, modifier = Modifier.testTag("pin-ok")) { Text("Войти") }
            }
        }
    }
}

@Composable
fun ServiceMenu(
    state: ContentSource.State,
    source: ContentSource,
    kiosk: KioskController,
    idleSeconds: Int,
    onReload: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Lock task state is not observable: poll it while the menu is open.
    var locked by remember { mutableStateOf(kiosk.isLocked) }
    LaunchedEffect(Unit) {
        while (true) {
            locked = kiosk.isLocked
            delay(500)
        }
    }
    var newPin by remember { mutableStateOf("") }
    var pinSaved by remember { mutableStateOf(false) }

    DialogCard(onDismiss, 640) {
        Column(
            Modifier
                .heightIn(max = 760.dp)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
        ) {
            Text("Служебное меню", style = MaterialTheme.typography.headlineSmall)

            SectionTitle("Режим киоска")
            Text(
                when {
                    !kiosk.enabled -> "Выключен. Каталог работает как обычное приложение."
                    kiosk.isDeviceOwner -> "Включён: полная блокировка планшета, каталог открывается после перезагрузки."
                    locked -> "Включён: приложение закреплено на экране."
                    else -> "Включён, но экран не закреплён: подтвердите закрепление в системном окне."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!kiosk.isDeviceOwner) {
                Text(
                    "Для полной блокировки планшет настраивается один раз по инструкции из README (device owner).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Row(Modifier.padding(top = 12.dp)) {
                if (kiosk.enabled) {
                    OutlinedButton(onClick = { kiosk.disable(); onDismiss() }, modifier = Modifier.testTag("kiosk-off")) {
                        Text("Выключить режим киоска")
                    }
                } else {
                    Button(onClick = { kiosk.enable(); onDismiss() }, modifier = Modifier.testTag("kiosk-on")) {
                        Text("Включить режим киоска")
                    }
                }
            }

            SectionTitle("Возврат на главную без касаний")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (KioskRules.IDLE_CHOICES + idleSeconds).distinct().sorted().forEach { s ->
                    FilterChip(
                        selected = s == idleSeconds,
                        onClick = { kiosk.setIdle(s) },
                        label = { Text(KioskRules.idleLabel(s)) },
                    )
                }
            }

            SectionTitle("Новый PIN")
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { v -> newPin = v.filter { it.isDigit() }.take(8); pinSaved = false },
                    singleLine = true,
                    label = { Text("4–8 цифр") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.padding(6.dp))
                Button(
                    onClick = { kiosk.setPin(newPin); newPin = ""; pinSaved = true },
                    enabled = KioskRules.isValidPin(newPin),
                ) { Text("Сохранить") }
            }
            if (pinSaved) Text("PIN изменён", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))

            SectionTitle("Контент")
            when (state) {
                is ContentSource.State.Ready -> {
                    val c = state.catalog
                    val items = c.sections.sumOf { s -> s.subsections.sumOf { it.items.size } }
                    Text(
                        (if (state.origin == ContentSource.Origin.Device) "Загружен с планшета" else "Встроенный в приложение") +
                            ": разделов ${c.sections.size}, позиций $items",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (state.deviceErrors.isNotEmpty()) {
                        Text(
                            "Файл на планшете не принят, показан встроенный каталог:",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        state.deviceErrors.take(20).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                    }
                    if (state.warnings.isNotEmpty()) {
                        Text("Замечания:", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                        state.warnings.take(20).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                    }
                }
                is ContentSource.State.Broken -> state.errors.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                ContentSource.State.Loading -> Text("Загрузка…")
            }
            Text(
                "Папка для обновления по USB: " + (source.deviceDir?.absolutePath ?: "недоступна"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            OutlinedButton(onClick = onReload, modifier = Modifier.padding(top = 8.dp)) { Text("Перечитать контент") }

            HorizontalDivider(Modifier.padding(top = 20.dp), color = MaterialTheme.colorScheme.outline)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Версия ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss, modifier = Modifier.testTag("service-close")) { Text("Закрыть") }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp, bottom = 6.dp))
}
