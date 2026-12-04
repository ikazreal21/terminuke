package com.terminuke.app.terminal

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.termux.terminal.KeyHandler
import com.termux.view.TerminalView
import com.terminuke.app.ArchivePalette

class TerminalModifierState {
    var control by mutableStateOf(false)
        private set
    var alt by mutableStateOf(false)
        private set

    fun toggleControl() { control = !control }
    fun toggleAlt() { alt = !alt }
    fun arm(control: Boolean, alt: Boolean) {
        this.control = control
        this.alt = alt
    }
    fun clear() {
        control = false
        alt = false
    }
    fun keyHandlerFlags(): Int = (if (control) KeyHandler.KEYMOD_CTRL else 0) or
        (if (alt) KeyHandler.KEYMOD_ALT else 0)
}

private sealed interface TerminalKeyAction {
    data class KeyCode(val code: Int) : TerminalKeyAction
    data class Character(val value: Char) : TerminalKeyAction
    data class Chord(val value: Char, val control: Boolean = false, val alt: Boolean = false) : TerminalKeyAction
    data object ToggleControl : TerminalKeyAction
    data object ToggleAlt : TerminalKeyAction
}

private data class TerminalKeySpec(val label: String, val action: TerminalKeyAction)

private val navigationKeys = listOf(
    TerminalKeySpec("ESC", TerminalKeyAction.KeyCode(KeyEvent.KEYCODE_ESCAPE)),
    TerminalKeySpec("TAB", TerminalKeyAction.KeyCode(KeyEvent.KEYCODE_TAB)),
    TerminalKeySpec("CTRL", TerminalKeyAction.ToggleControl),
    TerminalKeySpec("ALT", TerminalKeyAction.ToggleAlt),
    TerminalKeySpec("HOME", TerminalKeyAction.KeyCode(KeyEvent.KEYCODE_MOVE_HOME)),
    TerminalKeySpec("END", TerminalKeyAction.KeyCode(KeyEvent.KEYCODE_MOVE_END)),
    TerminalKeySpec("PGUP", TerminalKeyAction.KeyCode(KeyEvent.KEYCODE_PAGE_UP)),
    TerminalKeySpec("PGDN", TerminalKeyAction.KeyCode(KeyEvent.KEYCODE_PAGE_DOWN)),
    TerminalKeySpec("↑", TerminalKeyAction.KeyCode(KeyEvent.KEYCODE_DPAD_UP)),
    TerminalKeySpec("↓", TerminalKeyAction.KeyCode(KeyEvent.KEYCODE_DPAD_DOWN)),
    TerminalKeySpec("←", TerminalKeyAction.KeyCode(KeyEvent.KEYCODE_DPAD_LEFT)),
    TerminalKeySpec("→", TerminalKeyAction.KeyCode(KeyEvent.KEYCODE_DPAD_RIGHT)),
    TerminalKeySpec("DEL", TerminalKeyAction.KeyCode(KeyEvent.KEYCODE_FORWARD_DEL)),
    TerminalKeySpec("BKSP", TerminalKeyAction.KeyCode(KeyEvent.KEYCODE_DEL)),
)

private val shellKeys = listOf(
    TerminalKeySpec("^C", TerminalKeyAction.Chord('c', control = true)),
    TerminalKeySpec("^D", TerminalKeyAction.Chord('d', control = true)),
    TerminalKeySpec("^Z", TerminalKeyAction.Chord('z', control = true)),
    TerminalKeySpec("^L", TerminalKeyAction.Chord('l', control = true)),
    TerminalKeySpec("^A", TerminalKeyAction.Chord('a', control = true)),
    TerminalKeySpec("^E", TerminalKeyAction.Chord('e', control = true)),
    TerminalKeySpec("^R", TerminalKeyAction.Chord('r', control = true)),
    TerminalKeySpec("^U", TerminalKeyAction.Chord('u', control = true)),
    TerminalKeySpec("^W", TerminalKeyAction.Chord('w', control = true)),
    TerminalKeySpec("SPACE", TerminalKeyAction.Character(' ')),
    TerminalKeySpec("/", TerminalKeyAction.Character('/')),
    TerminalKeySpec("\\", TerminalKeyAction.Character('\\')),
    TerminalKeySpec("-", TerminalKeyAction.Character('-')),
    TerminalKeySpec("_", TerminalKeyAction.Character('_')),
    TerminalKeySpec("|", TerminalKeyAction.Character('|')),
    TerminalKeySpec("~", TerminalKeyAction.Character('~')),
    TerminalKeySpec("$", TerminalKeyAction.Character('$')),
    TerminalKeySpec("`", TerminalKeyAction.Character('`')),
)

@Composable
fun TerminalKeyBar(view: TerminalView, modifiers: TerminalModifierState) {
    Column(Modifier.fillMaxWidth().background(ArchivePalette.graphite).padding(vertical = 5.dp)) {
        KeyRow(view, modifiers, navigationKeys)
        KeyRow(view, modifiers, shellKeys)
    }
}

@Composable
private fun KeyRow(view: TerminalView, modifiers: TerminalModifierState, keys: List<TerminalKeySpec>) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 7.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        keys.forEach { key ->
            val isActiveModifier = (key.action == TerminalKeyAction.ToggleControl && modifiers.control) ||
                (key.action == TerminalKeyAction.ToggleAlt && modifiers.alt)
            if (isActiveModifier) {
                Button(
                    onClick = { pressKey(view, modifiers, key.action) },
                    modifier = Modifier.semantics { contentDescription = "${key.label} modifier active" },
                    shape = RectangleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = ArchivePalette.copper, contentColor = ArchivePalette.white),
                ) { KeyLabel(key.label) }
            } else {
                OutlinedButton(
                    onClick = { pressKey(view, modifiers, key.action) },
                    modifier = Modifier.semantics { contentDescription = key.label },
                    shape = RectangleShape,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ArchivePalette.paper),
                ) { KeyLabel(key.label) }
            }
        }
    }
}

@Composable
private fun KeyLabel(label: String) {
    Text(label, color = Color.Unspecified, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 10.sp, maxLines = 1)
}

private fun pressKey(view: TerminalView, modifiers: TerminalModifierState, action: TerminalKeyAction) {
    when (action) {
        TerminalKeyAction.ToggleControl -> modifiers.toggleControl()
        TerminalKeyAction.ToggleAlt -> modifiers.toggleAlt()
        is TerminalKeyAction.KeyCode -> {
            view.handleKeyCode(action.code, modifiers.keyHandlerFlags())
            modifiers.clear()
        }
        is TerminalKeyAction.Character -> view.inputCodePoint(
            TerminalView.KEY_EVENT_SOURCE_SOFT_KEYBOARD,
            action.value.code,
            false,
            false,
        )
        is TerminalKeyAction.Chord -> {
            modifiers.arm(control = action.control || modifiers.control, alt = action.alt || modifiers.alt)
            view.inputCodePoint(
                TerminalView.KEY_EVENT_SOURCE_SOFT_KEYBOARD,
                action.value.code,
                false,
                false,
            )
            modifiers.clear()
        }
    }
}
