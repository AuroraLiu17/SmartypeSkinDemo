package com.smartype.skinlab.render

import android.graphics.*
import com.smartype.skinlab.domain.model.*

/** Silk screen of the open CN folio, in cap-local coordinates. No baked key glow or artwork. */
internal object FactoryPrint {
    private val pairs = mapOf(
        "Backquote" to ("~" to "\u0060"), "Minus" to ("_" to "–"), "Equal" to ("+" to "="),
        "BracketLeft" to ("「  {" to "【  ["), "BracketRight" to ("」  }" to "】  ]"),
        "Backslash" to ("|" to "、  \\"), "Semicolon" to (":" to ";"),
        "Quote" to ("\"" to "'"), "Comma" to ("<" to ","), "Period" to (">" to "."),
        "Slash" to ("?" to "/")
    )
    private val mods = mapOf("MetaLeft" to ("start" to "opt"), "AltLeft" to ("alt" to "cmd"),
        "AltRight" to ("alt" to "cmd"), "ControlRight" to ("ctrl" to "opt"))
    private val corners = mapOf("ControlLeft" to "ctrl", "Fn" to "fn", "ShiftLeft" to "shift",
        "ShiftRight" to "shift", "Backspace" to "back", "Enter" to "enter",
        "CapsLock" to "caps", "Tab" to "tab")

    fun legend(c: Canvas, key: KeySlot, mapping: Mapping, w: Float, h: Float, color: Int) {
        val code = key.code
        val x = w/2
        val y = h/2
        val stroke = ink(color).stroke(2.6f)
        val paint = ink(color).apply { typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
        fun label(text: String, cy: Float, size: Float = 27f, cx: Float = x, align: Paint.Align = Paint.Align.CENTER) {
            paint.textAlign = align
            paint.textSize = size
            if (paint.measureText(text) > w*.86f) paint.textSize *= w*.86f/paint.measureText(text)
            c.drawText(text,cx,cy-(paint.ascent()+paint.descent())*.5f,paint)
        }
        val side = corners[code]
        val pair = pairs[code]
        val mod = mods[code]
        when {
            code == "Space" -> Unit
            code == "Power" -> c.drawCircle(x,y,10.4f,stroke)
            code == "F2" && mapping.f2 != "Screenshot" -> label(mapping.functionName, h*.67f, 23f)
            code == "Escape" || code.matches(Regex("F[0-9]+")) -> {
                label(if (code == "Escape") "esc" else code, h*.728f,24f)
                if (code == "F1") {
                    c.drawRoundRect(x-14f,h*.19f,x+14f,h*.36f,6f,6f,stroke)
                    c.drawLine(x-3,h*.36f,x,h*.31f,stroke)
                    c.drawLine(x,h*.31f,x+3,h*.36f,stroke)
                    c.drawCircle(w*.86f,h*.27f,2.9f,paint)
                }
            }
            code.startsWith("Digit") -> {
                label(")!@#\$%^&*("[code.last()-'0'].toString(),h*.31f)
                label(key.label,h*.71f,29f)
            }
            pair != null -> {
                label(pair.first,h*.28f,27f)
                label(pair.second,h*.69f,27f)
            }
            mapping.mac && code in setOf("ControlLeft","AltLeft","AltRight","MetaLeft") ->
                label(when (code) { "ControlLeft" -> "cmd"; "MetaLeft" -> "ctrl"; else -> "opt" }, h*.74f, 24f)
            mod != null -> {
                val cy = h*.64f
                label(mod.first, h*.49f, 23f)
                c.drawLine(w*.28f,cy,w*.72f,cy,stroke.apply { strokeWidth=1.5f })
                label(mod.second, h*.77f, 23f)
            }
            side != null -> {
                val right = code=="Backspace" || code=="Enter" || code=="ShiftRight"
                if(code=="CapsLock") c.drawCircle(26f,25f,3f,paint)
                label(side,h*.755f,24f,if(right) w-22f else 22f,if(right) Paint.Align.RIGHT else Paint.Align.LEFT)
            }
            code.startsWith("Arrow") -> {
                c.save()
                c.translate(x,if (code=="ArrowUp" || code=="ArrowDown") y else h*.75f)
                c.rotate(when(code) { "ArrowUp"->0f;"ArrowDown"->180f;"ArrowLeft"->-90f;else->90f })
                c.poly(paint,0f,-8f,-7.8f,6f,7.8f,6f)
                c.restore()
            }
            else -> {
                label(key.label,h*.51f,30f)
                if (code=="KeyF" || code=="KeyJ") {
                    stroke.alpha=128
                    c.drawLine(x-10f,h*.824f,x+10f,h*.824f,stroke)
                }
            }
        }
    }

    fun palm(c: Canvas, bg: Int) {
        c.drawColor(argb(bg))
        val frame = RectF(-65f,-45f,65f,45f)
        val fill = ink(bg).apply {
            shader = LinearGradient(0f, frame.top, 0f, frame.bottom,
                blend(bg, Color.WHITE,.091f),blend(bg, Color.BLACK,.5f),Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(frame,5.2f,5.2f,fill)
        c.drawRoundRect(frame,5.2f,5.2f, ink(blend(bg,Color.BLACK,.55f)).stroke(.42f))
    }
}
