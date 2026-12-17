package com.smartype.skinlab.render

import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.AccessibilityComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.ui.foundation.content.setAccessibilityActions
import com.smartype.skinlab.domain.model.KeySlot
import com.smartype.skinlab.domain.model.Mapping

private fun spokenLabel(key:KeySlot,mapping:Mapping) = when (key.code) {
        "F2" -> mapping.functionName
        "Power" -> "电源"
        "ArrowUp" -> "向上"
        "ArrowDown" -> "向下"
        "ArrowRight" -> "向右"
        "ArrowLeft" -> "向左"
        "ShiftLeft","ControlLeft","AltLeft" -> "左侧 " + mapping.label(key)
        "ShiftRight","ControlRight","AltRight" -> "右侧 " + mapping.label(key)
        else -> mapping.label(key)
    }

internal fun updateKeyLabel(entity:Entity,key:KeySlot,mapping:Mapping) {
    entity.components[AccessibilityComponent::class.java]?.label=spokenLabel(key,mapping)
}

/** Stable ID for each physical key, spoken name from the active semantic layout. */
internal fun bindKey(
    content: SpatialViewContent,
    entity: Entity,
    key: KeySlot,
    mapping: Mapping,
    press: (String) -> Boolean,
) {
    val keyLabel=spokenLabel(key,mapping)
    entity.components.set(
        AccessibilityComponent(label = keyLabel, value = key.code).apply {
            isAccessibilityElement = true
        }
    )
    // BEGIN generated bindings — tools/key-bindings.py. Stable owner IDs are literal for SDK indexing.
    when (key.code) {
        "Escape" -> content.setAccessibilityActions(entity, "smartype.key.Escape") { onClick(label = "试按") { press(key.code) } }
        "F1" -> content.setAccessibilityActions(entity, "smartype.key.F1") { onClick(label = "试按") { press(key.code) } }
        "F2" -> content.setAccessibilityActions(entity, "smartype.key.F2") { onClick(label = "试按") { press(key.code) } }
        "F3" -> content.setAccessibilityActions(entity, "smartype.key.F3") { onClick(label = "试按") { press(key.code) } }
        "F4" -> content.setAccessibilityActions(entity, "smartype.key.F4") { onClick(label = "试按") { press(key.code) } }
        "F5" -> content.setAccessibilityActions(entity, "smartype.key.F5") { onClick(label = "试按") { press(key.code) } }
        "F6" -> content.setAccessibilityActions(entity, "smartype.key.F6") { onClick(label = "试按") { press(key.code) } }
        "F7" -> content.setAccessibilityActions(entity, "smartype.key.F7") { onClick(label = "试按") { press(key.code) } }
        "F8" -> content.setAccessibilityActions(entity, "smartype.key.F8") { onClick(label = "试按") { press(key.code) } }
        "F9" -> content.setAccessibilityActions(entity, "smartype.key.F9") { onClick(label = "试按") { press(key.code) } }
        "F10" -> content.setAccessibilityActions(entity, "smartype.key.F10") { onClick(label = "试按") { press(key.code) } }
        "F11" -> content.setAccessibilityActions(entity, "smartype.key.F11") { onClick(label = "试按") { press(key.code) } }
        "F12" -> content.setAccessibilityActions(entity, "smartype.key.F12") { onClick(label = "试按") { press(key.code) } }
        "Power" -> content.setAccessibilityActions(entity, "smartype.key.Power") { onClick(label = "试按") { press(key.code) } }
        "Backquote" -> content.setAccessibilityActions(entity, "smartype.key.Backquote") { onClick(label = "试按") { press(key.code) } }
        "Digit1" -> content.setAccessibilityActions(entity, "smartype.key.Digit1") { onClick(label = "试按") { press(key.code) } }
        "Digit2" -> content.setAccessibilityActions(entity, "smartype.key.Digit2") { onClick(label = "试按") { press(key.code) } }
        "Digit3" -> content.setAccessibilityActions(entity, "smartype.key.Digit3") { onClick(label = "试按") { press(key.code) } }
        "Digit4" -> content.setAccessibilityActions(entity, "smartype.key.Digit4") { onClick(label = "试按") { press(key.code) } }
        "Digit5" -> content.setAccessibilityActions(entity, "smartype.key.Digit5") { onClick(label = "试按") { press(key.code) } }
        "Digit6" -> content.setAccessibilityActions(entity, "smartype.key.Digit6") { onClick(label = "试按") { press(key.code) } }
        "Digit7" -> content.setAccessibilityActions(entity, "smartype.key.Digit7") { onClick(label = "试按") { press(key.code) } }
        "Digit8" -> content.setAccessibilityActions(entity, "smartype.key.Digit8") { onClick(label = "试按") { press(key.code) } }
        "Digit9" -> content.setAccessibilityActions(entity, "smartype.key.Digit9") { onClick(label = "试按") { press(key.code) } }
        "Digit0" -> content.setAccessibilityActions(entity, "smartype.key.Digit0") { onClick(label = "试按") { press(key.code) } }
        "Minus" -> content.setAccessibilityActions(entity, "smartype.key.Minus") { onClick(label = "试按") { press(key.code) } }
        "Equal" -> content.setAccessibilityActions(entity, "smartype.key.Equal") { onClick(label = "试按") { press(key.code) } }
        "Backspace" -> content.setAccessibilityActions(entity, "smartype.key.Backspace") { onClick(label = "试按") { press(key.code) } }
        "Tab" -> content.setAccessibilityActions(entity, "smartype.key.Tab") { onClick(label = "试按") { press(key.code) } }
        "KeyQ" -> content.setAccessibilityActions(entity, "smartype.key.KeyQ") { onClick(label = "试按") { press(key.code) } }
        "KeyW" -> content.setAccessibilityActions(entity, "smartype.key.KeyW") { onClick(label = "试按") { press(key.code) } }
        "KeyE" -> content.setAccessibilityActions(entity, "smartype.key.KeyE") { onClick(label = "试按") { press(key.code) } }
        "KeyR" -> content.setAccessibilityActions(entity, "smartype.key.KeyR") { onClick(label = "试按") { press(key.code) } }
        "KeyT" -> content.setAccessibilityActions(entity, "smartype.key.KeyT") { onClick(label = "试按") { press(key.code) } }
        "KeyY" -> content.setAccessibilityActions(entity, "smartype.key.KeyY") { onClick(label = "试按") { press(key.code) } }
        "KeyU" -> content.setAccessibilityActions(entity, "smartype.key.KeyU") { onClick(label = "试按") { press(key.code) } }
        "KeyI" -> content.setAccessibilityActions(entity, "smartype.key.KeyI") { onClick(label = "试按") { press(key.code) } }
        "KeyO" -> content.setAccessibilityActions(entity, "smartype.key.KeyO") { onClick(label = "试按") { press(key.code) } }
        "KeyP" -> content.setAccessibilityActions(entity, "smartype.key.KeyP") { onClick(label = "试按") { press(key.code) } }
        "BracketLeft" -> content.setAccessibilityActions(entity, "smartype.key.BracketLeft") { onClick(label = "试按") { press(key.code) } }
        "BracketRight" -> content.setAccessibilityActions(entity, "smartype.key.BracketRight") { onClick(label = "试按") { press(key.code) } }
        "Backslash" -> content.setAccessibilityActions(entity, "smartype.key.Backslash") { onClick(label = "试按") { press(key.code) } }
        "CapsLock" -> content.setAccessibilityActions(entity, "smartype.key.CapsLock") { onClick(label = "试按") { press(key.code) } }
        "KeyA" -> content.setAccessibilityActions(entity, "smartype.key.KeyA") { onClick(label = "试按") { press(key.code) } }
        "KeyS" -> content.setAccessibilityActions(entity, "smartype.key.KeyS") { onClick(label = "试按") { press(key.code) } }
        "KeyD" -> content.setAccessibilityActions(entity, "smartype.key.KeyD") { onClick(label = "试按") { press(key.code) } }
        "KeyF" -> content.setAccessibilityActions(entity, "smartype.key.KeyF") { onClick(label = "试按") { press(key.code) } }
        "KeyG" -> content.setAccessibilityActions(entity, "smartype.key.KeyG") { onClick(label = "试按") { press(key.code) } }
        "KeyH" -> content.setAccessibilityActions(entity, "smartype.key.KeyH") { onClick(label = "试按") { press(key.code) } }
        "KeyJ" -> content.setAccessibilityActions(entity, "smartype.key.KeyJ") { onClick(label = "试按") { press(key.code) } }
        "KeyK" -> content.setAccessibilityActions(entity, "smartype.key.KeyK") { onClick(label = "试按") { press(key.code) } }
        "KeyL" -> content.setAccessibilityActions(entity, "smartype.key.KeyL") { onClick(label = "试按") { press(key.code) } }
        "Semicolon" -> content.setAccessibilityActions(entity, "smartype.key.Semicolon") { onClick(label = "试按") { press(key.code) } }
        "Quote" -> content.setAccessibilityActions(entity, "smartype.key.Quote") { onClick(label = "试按") { press(key.code) } }
        "Enter" -> content.setAccessibilityActions(entity, "smartype.key.Enter") { onClick(label = "试按") { press(key.code) } }
        "ShiftLeft" -> content.setAccessibilityActions(entity, "smartype.key.ShiftLeft") { onClick(label = "试按") { press(key.code) } }
        "KeyZ" -> content.setAccessibilityActions(entity, "smartype.key.KeyZ") { onClick(label = "试按") { press(key.code) } }
        "KeyX" -> content.setAccessibilityActions(entity, "smartype.key.KeyX") { onClick(label = "试按") { press(key.code) } }
        "KeyC" -> content.setAccessibilityActions(entity, "smartype.key.KeyC") { onClick(label = "试按") { press(key.code) } }
        "KeyV" -> content.setAccessibilityActions(entity, "smartype.key.KeyV") { onClick(label = "试按") { press(key.code) } }
        "KeyB" -> content.setAccessibilityActions(entity, "smartype.key.KeyB") { onClick(label = "试按") { press(key.code) } }
        "KeyN" -> content.setAccessibilityActions(entity, "smartype.key.KeyN") { onClick(label = "试按") { press(key.code) } }
        "KeyM" -> content.setAccessibilityActions(entity, "smartype.key.KeyM") { onClick(label = "试按") { press(key.code) } }
        "Comma" -> content.setAccessibilityActions(entity, "smartype.key.Comma") { onClick(label = "试按") { press(key.code) } }
        "Period" -> content.setAccessibilityActions(entity, "smartype.key.Period") { onClick(label = "试按") { press(key.code) } }
        "Slash" -> content.setAccessibilityActions(entity, "smartype.key.Slash") { onClick(label = "试按") { press(key.code) } }
        "ShiftRight" -> content.setAccessibilityActions(entity, "smartype.key.ShiftRight") { onClick(label = "试按") { press(key.code) } }
        "ArrowUp" -> content.setAccessibilityActions(entity, "smartype.key.ArrowUp") { onClick(label = "试按") { press(key.code) } }
        "ControlLeft" -> content.setAccessibilityActions(entity, "smartype.key.ControlLeft") { onClick(label = "试按") { press(key.code) } }
        "Fn" -> content.setAccessibilityActions(entity, "smartype.key.Fn") { onClick(label = "试按") { press(key.code) } }
        "MetaLeft" -> content.setAccessibilityActions(entity, "smartype.key.MetaLeft") { onClick(label = "试按") { press(key.code) } }
        "AltLeft" -> content.setAccessibilityActions(entity, "smartype.key.AltLeft") { onClick(label = "试按") { press(key.code) } }
        "Space" -> content.setAccessibilityActions(entity, "smartype.key.Space") { onClick(label = "试按") { press(key.code) } }
        "AltRight" -> content.setAccessibilityActions(entity, "smartype.key.AltRight") { onClick(label = "试按") { press(key.code) } }
        "ControlRight" -> content.setAccessibilityActions(entity, "smartype.key.ControlRight") { onClick(label = "试按") { press(key.code) } }
        "ArrowLeft" -> content.setAccessibilityActions(entity, "smartype.key.ArrowLeft") { onClick(label = "试按") { press(key.code) } }
        "ArrowRight" -> content.setAccessibilityActions(entity, "smartype.key.ArrowRight") { onClick(label = "试按") { press(key.code) } }
        "ArrowDown" -> content.setAccessibilityActions(entity, "smartype.key.ArrowDown") { onClick(label = "试按") { press(key.code) } }
        else -> error("Missing keyboard accessibility binding")
    }
}
