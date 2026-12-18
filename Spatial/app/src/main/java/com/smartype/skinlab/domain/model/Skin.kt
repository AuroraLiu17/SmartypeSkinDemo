package com.smartype.skinlab.domain.model

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow

data class KeySlot(
    val code: String, val label: String, val x: Float, val y: Float, val z: Float,
    val width: Float, val depth: Float,
) {
    val dynamic = code.matches(Regex("F\\d+|(?:Control|Shift|Meta|Alt).*"))
}

data class Mapping(val mac: Boolean = false, val f2: String = "Screenshot") {
    fun label(key: KeySlot): String = when (key.code) {
        "F2" -> f2
        "ControlLeft" -> if (mac) "Command" else "Ctrl"
        "MetaLeft" -> if (mac) "Control" else "Win"
        "AltLeft", "AltRight" -> if (mac) "Option" else "Alt"
        else -> key.label
    }
    fun nextFunction() = copy(f2 = when (f2) { "Screenshot" -> "AI"; "AI" -> "Volume"; else -> "Screenshot" })
    val functionName get() = when (f2) { "Screenshot" -> "截图"; "Volume" -> "音量"; else -> "AI" }
}

enum class Mode(val title: String) {
    OFF("关闭"), STEADY("常亮"), BREATHE("呼吸"), REACTIVE("按键");
    fun next() = entries[(ordinal + 1) % entries.size]
}

enum class TrailKind(val title:String) {
    STARS("星尘"), SILK("流光"), OFF("关闭");
    fun next()=entries[(ordinal+1)%entries.size]
}

/** The skin describes an effect only. It never authorizes hand tracking or pointer capture. */
data class PadEffect(val kind:TrailKind=TrailKind.STARS,val color:Int?=null,val fadeMs:Int=720)

data class Backlight(
    val mode: Mode = Mode.OFF, val color: Int = 0x82EFFF, val brightness: Float = .8f,
    val periodMs: Int = 3200, val decayMs: Int = 400, val zone: String = "both",
    val trail: PadEffect = PadEffect(),
) {
    // Monotonic time; a held key stays lit. A cancelled input has no tail.
    fun level(now: Long, held: Boolean, release: Long?): Float {
        if (brightness == 0f || mode == Mode.OFF) return 0f
        val gain = when (mode) {
            Mode.OFF -> 0f
            Mode.STEADY -> 1f
            Mode.BREATHE -> .58f - .42f * cos(2 * PI * (now % periodMs) / periodMs).toFloat()
            Mode.REACTIVE -> when {
                held -> 1f
                release == null || now < release || now - release >= decayMs -> 0f
                else -> (1f - (now - release).toFloat() / decayMs).pow(2)
            }
        }
        return brightness * gain
    }
}

data class PaintStyle(
    val ink: Int = 0xFAFBFC, val size: Int = 16, val rim: Int? = null,
    val font: String = "sans", val mark: String = "none",
)

data class Decoration(
    val color: Int? = null, val background: ByteArray? = null, val full: ByteArray? = null,
    val variants: Map<String, ByteArray> = emptyMap(), val corner: Boolean = false,
)

data class Face(
    val semantic: String, val color: Int, val background: ByteArray?,
    val exact: ByteArray?, val icon: ByteArray?, val source: String, val custom: Boolean,
)

/** Neutral CN hardware. The top row uses the lighter moulding visible on the reference unit. */
object FactoryFinish {
    const val BODY = 0x393F49
    const val PALM = 0x3D444F
    const val INK = 0xD4D9DF
    fun face(key: KeySlot): Int = when {
        key.z < -.102f -> 0x858C96
        key.z < -.084f -> 0x595F69
        key.z < -.05f -> 0x535A64
        else -> 0x49515C
    }
    fun defaultSkin() = Skin(type="3D", profile="factory", style=PaintStyle(ink=INK),
        backlight=Backlight(color=INK,trail=PadEffect(TrailKind.OFF)))
}

data class Skin(
    val id: String = "stock", val name: String = "官方默认", val version: String = "1.0",
    val sku: String = "CN", val type: String = "2D", val body: Int = FactoryFinish.BODY, val pad: Int = FactoryFinish.PALM,
    val leftArt: ByteArray? = null, val rightArt: ByteArray? = null,
    val padArt: ByteArray? = null, val profile: String = "soft",
    val keys: Map<String, Decoration> = emptyMap(), val semantic: Map<String, ByteArray> = emptyMap(),
    val style: PaintStyle = PaintStyle(), val backlight: Backlight = Backlight(),
    val soundOverride: KeySound? = null, val customSounds: CustomSounds? = null,
) {
    val keySound = soundOverride ?: KeySound.defaultFor(id,style.mark,profile)
    val compatible get() = sku == "CN"
    val threeD get() = type == "3D"
    val hardwareShape get() = !threeD || profile=="factory"

    fun resolve(key: KeySlot, mapping: Mapping): Face {
        val rule = keys[key.code]
        val label = mapping.label(key)
        // A static full image on a modifier must never cover a changed semantic.
        val exact = if (key.dynamic) rule?.variants?.get(label) else rule?.full
        val glyph = if (key.dynamic && exact == null) semantic[label] else null
        val source = when {
            exact != null && key.dynamic -> "按语义匹配完整贴图"
            exact != null -> "完整贴图"
            glyph != null -> "自定义语义图"
            rule?.background != null -> "底图与默认字符"
            rule?.color != null -> "底色与默认字符"
            else -> "系统默认"
        }
        return Face(label, rule?.color ?: if (hardwareShape) FactoryFinish.face(key) else 0x292523,
            rule?.background, exact, glyph, source, source != "系统默认" || !hardwareShape)
    }
}
