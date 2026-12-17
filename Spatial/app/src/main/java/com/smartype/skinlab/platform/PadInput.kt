package com.smartype.skinlab.platform

import android.app.Activity
import android.content.pm.PackageManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.runtime.*
import com.smartype.skinlab.domain.model.*
import java.lang.ref.WeakReference

private const val HAND_PERMISSION="com.picovr.permission.HAND_TRACKING"

/** Foreground-only, optional input. Capturing the pointer is a separate, explicit drawing
 * mode. It never runs as a side effect of importing or selecting a skin. */
internal class PadInput {
    private var activity=WeakReference<Activity>(null)
    private var capture:View?=null
    private var idleUntil=0L
    private var startedAt=0L
    private var contact:Contact?=null
    private var primary=-1
    private var gotPosition=false
    private var askTime:Long?=null
    var hands by mutableStateOf(false)
        private set
    var capturing by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var demoSerial=0
        private set
    var handReady by mutableStateOf(false)

    fun resume(a:Activity) {
        activity=WeakReference(a)
        if(askTime!=null) checkGrant(a)
        if(hands && !permitted(a)) hands=false
    }
    fun paused(a:Activity) {
        if(activity.get()===a) {
            release()
            activity.clear()
        }
    }
    private fun permitted(a:Activity)=a.checkSelfPermission(HAND_PERMISSION)==PackageManager.PERMISSION_GRANTED
    private fun checkGrant(a:Activity) {
        if(permitted(a)) {
            hands=true
            message=null
            askTime=null
        } else if(SystemClock.uptimeMillis()-(askTime ?: 0L)>800L) {
            hands=false
            message="未授权手部追踪，可用试画或触控绘制"
            askTime=null
        }
    }
    fun toggleHands() {
        if(hands) { hands=false;message=null;askTime=null;return }
        release()
        val host=activity.get() ?: run { message="请先在当前窗口中操作";return }
        askTime=SystemClock.uptimeMillis()
        if(permitted(host)) { checkGrant(host);return }
        message="请在系统提示中允许手部追踪"
        try { host.requestPermissions(arrayOf(HAND_PERMISSION),7401) }
        catch(e:Exception) { askTime=null;message="手部权限不可用，可用试画或触控绘制" }
    }
    fun demo() {
        release()
        message=null
        demoSerial++
    }

    fun toggleCapture(panel:View) {
        if(capturing) { release();return }
        val decor=activity.get()?.window?.decorView
        val root=if(panel.hasWindowFocus()) panel.rootView else decor
        if(root==null || !root.hasWindowFocus()) {
            message="当前窗口无焦点，可改用手指跟随"
            return
        }
        val target=root.findFocus() ?: root
        if(target.hasPointerCapture()) { message="当前指针已被使用";return }
        capture=target
        capturing=true
        gotPosition=false
        startedAt=SystemClock.uptimeMillis()
        idleUntil=startedAt+8000
        message="绘制时暂停光标，Esc 退出"
        try {
            target.setOnCapturedPointerListener { _,event -> accept(event) }
            target.requestPointerCapture()
        } catch(e:Exception) { release("无法捕获触控板，可改用手指跟随") }
    }

    // Ignore mouse coordinates. Android normally reports the desktop cursor in that mode.
    private fun accept(event:MotionEvent):Boolean {
        if(!capturing || !event.isFromSource(InputDevice.SOURCE_TOUCHPAD)) return false
        val device=event.device ?: return false
        if(!(device.vendorId==0x2d40 && device.productId==0x00b5) &&
            !device.name.contains("Smartype Touchpad",ignoreCase=true)) return false
        val action=event.actionMasked
        if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL ||
            (action==MotionEvent.ACTION_POINTER_UP && event.getPointerId(event.actionIndex)==primary)) {
            primary=-1
            contact=null
            return true
        }
        if(action!=MotionEvent.ACTION_DOWN && action!=MotionEvent.ACTION_MOVE &&
            action!=MotionEvent.ACTION_POINTER_DOWN) return false
        if(event.pointerCount==0) return false
        if(action==MotionEvent.ACTION_DOWN || primary<0) primary=event.getPointerId(0)
        val i=event.findPointerIndex(primary)
        if(i<0 || event.getToolType(i)==MotionEvent.TOOL_TYPE_MOUSE) return false
        fun unit(axis:Int,v:Float,max:Float):Float {
            // B3110's Smartype controller advertises raw maxima 5998 and 4198. A range
            // specifically published for SOURCE_TOUCHPAD takes precedence during capture.
            val range=device.getMotionRange(axis,InputDevice.SOURCE_TOUCHPAD)
            if(range!=null && range.range>0f) return (v-range.min)/range.range
            return if(device.vendorId==0x2d40 && device.productId==0x00b5) v/max else Float.NaN
        }
        val hit=PadArea.fromTouch(unit(MotionEvent.AXIS_X,event.getX(i),5998f),
            unit(MotionEvent.AXIS_Y,event.getY(i),4198f),100+primary) ?: return false
        contact=hit
        idleUntil=SystemClock.uptimeMillis()+20000
        gotPosition=true
        message="触控绘制中 · Esc 恢复光标"
        return true
    }

    fun tick(now:Long):Contact? {
        if(askTime!=null) activity.get()?.let(::checkGrant)
        val v=capture ?: return null
        if(now-startedAt>1000L && (!v.isAttachedToWindow || !v.hasPointerCapture())) {
            release("系统未提供绝对触点，可改用手指跟随")
        } else if(now>idleUntil) {
            release(if(gotPosition) "绘制已暂停，光标已恢复" else "未收到触点，可改用手指跟随")
        }
        return contact
    }
    fun release(note:String?=null) {
        val v=capture
        if(v!=null) {
            runCatching { v.setOnCapturedPointerListener(null);v.releasePointerCapture() }
            capture=null
            message=note
        }
        contact=null
        primary=-1
        capturing=false
    }
    fun leaveSpace() {
        release()
        hands=false
        handReady=false
        askTime=null
        message=null
    }
}
