package com.smartype.skinlab.platform

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalView
import com.smartype.skinlab.ui.lab.LabViewModel

internal fun physicalCode(code: Int): String? = when (code) {
    in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> "Key" + ('A'+(code-KeyEvent.KEYCODE_A))
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> "Digit" + (code-KeyEvent.KEYCODE_0)
    in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> "F" + (code-KeyEvent.KEYCODE_F1+1)
    KeyEvent.KEYCODE_ESCAPE -> "Escape"
    KeyEvent.KEYCODE_GRAVE -> "Backquote"
    KeyEvent.KEYCODE_MINUS -> "Minus"
    KeyEvent.KEYCODE_EQUALS -> "Equal"
    KeyEvent.KEYCODE_DEL -> "Backspace"
    KeyEvent.KEYCODE_TAB -> "Tab"
    KeyEvent.KEYCODE_LEFT_BRACKET -> "BracketLeft"
    KeyEvent.KEYCODE_RIGHT_BRACKET -> "BracketRight"
    KeyEvent.KEYCODE_BACKSLASH -> "Backslash"
    KeyEvent.KEYCODE_CAPS_LOCK -> "CapsLock"
    KeyEvent.KEYCODE_SEMICOLON -> "Semicolon"
    KeyEvent.KEYCODE_APOSTROPHE -> "Quote"
    KeyEvent.KEYCODE_ENTER -> "Enter"
    KeyEvent.KEYCODE_SHIFT_LEFT -> "ShiftLeft"
    KeyEvent.KEYCODE_SHIFT_RIGHT -> "ShiftRight"
    KeyEvent.KEYCODE_COMMA -> "Comma"
    KeyEvent.KEYCODE_PERIOD -> "Period"
    KeyEvent.KEYCODE_SLASH -> "Slash"
    KeyEvent.KEYCODE_CTRL_LEFT -> "ControlLeft"
    KeyEvent.KEYCODE_CTRL_RIGHT -> "ControlRight"
    KeyEvent.KEYCODE_META_LEFT -> "MetaLeft"
    KeyEvent.KEYCODE_ALT_LEFT -> "AltLeft"
    KeyEvent.KEYCODE_ALT_RIGHT -> "AltRight"
    KeyEvent.KEYCODE_SPACE -> "Space"
    KeyEvent.KEYCODE_DPAD_LEFT -> "ArrowLeft"
    KeyEvent.KEYCODE_DPAD_UP -> "ArrowUp"
    KeyEvent.KEYCODE_DPAD_DOWN -> "ArrowDown"
    KeyEvent.KEYCODE_DPAD_RIGHT -> "ArrowRight"
    KeyEvent.KEYCODE_FUNCTION -> "Fn"
    else -> null // Power and system-only shortcuts stay with the OS.
}

/** Activity and attachment may both deliver an event. Presses.down() filters duplicate edges. */
internal fun LabViewModel.observeHardware(event: KeyEvent): Boolean {
    if(event.keyCode==KeyEvent.KEYCODE_ESCAPE && event.action==KeyEvent.ACTION_DOWN && padInput.capturing) {
        padInput.release("光标已恢复")
        return true
    }
    if (event.isFromSource(InputDevice.SOURCE_KEYBOARD) && event.repeatCount==0 &&
        (event.action==KeyEvent.ACTION_DOWN || event.action==KeyEvent.ACTION_UP)) {
        physicalCode(event.keyCode)?.let {
            physical(it,!event.isCanceled && event.action==KeyEvent.ACTION_DOWN,event.eventTime,event.device?.isExternal==true)
        }
    }
    return false
}

/** An attachment owns a separate view on some runtimes. Listen without taking focus or consuming input. */
@Composable
internal fun Modifier.observeKeyboard(lab: LabViewModel): Modifier {
    val view=LocalView.current
    DisposableEffect(view,lab) {
        val listener=View.OnUnhandledKeyEventListener { _,event -> lab.observeHardware(event) }
        val focus=ViewTreeObserver.OnWindowFocusChangeListener { if(!it) lab.clearInput() }
        val tree=view.viewTreeObserver
        view.addOnUnhandledKeyEventListener(listener)
        tree.addOnWindowFocusChangeListener(focus)
        onDispose {
            view.removeOnUnhandledKeyEventListener(listener)
            if(tree.isAlive) tree.removeOnWindowFocusChangeListener(focus)
            else view.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
        }
    }
    return onPreviewKeyEvent { lab.observeHardware(it.nativeKeyEvent) }
}

/** Observe only the app's focused window, forward events unchanged and never collect text. */
internal class Hardware(private val lab: () -> LabViewModel) : Application.ActivityLifecycleCallbacks {
    private inner class Observer(val next: Window.Callback) : Window.Callback by next {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if(lab().observeHardware(event)) return true
            return next.dispatchKeyEvent(event)
        }
        override fun onWindowFocusChanged(hasFocus: Boolean) {
            if (!hasFocus) lab().clearInput()
            next.onWindowFocusChanged(hasFocus)
        }
    }
    override fun onActivityResumed(activity: Activity) {
        if (activity is DocumentActivity || activity is PermissionActivity) return
        lab().padInput.resume(activity)
        val existing=activity.window.callback ?: return
        if (existing !is Observer) activity.window.callback=Observer(existing)
    }
    override fun onActivityPaused(activity: Activity) {
        lab().padInput.paused(activity)
        val observer=activity.window.callback as? Observer ?: return
        activity.window.callback=observer.next
        lab().clearInput()
    }
    override fun onActivityDestroyed(activity: Activity) = onActivityPaused(activity)
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
}
