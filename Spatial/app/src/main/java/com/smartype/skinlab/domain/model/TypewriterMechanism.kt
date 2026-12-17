package com.smartype.skinlab.domain.model

import com.smartype.skinlab.domain.model.Articulation.*
import kotlin.random.Random

/**
 * Sound-only port of Swan 1.10.18 MechanicalAudio and the default 44-cell sheet.
 * Keep a carriage position, never the text. A printable physical key advances one cell.
 * Unlike the writer app, the skin has no document or function-key command routing.
 */
internal class TypewriterMechanism(private val random:Random=Random.Default) {
    private val strikes=arrayOf(TW_DESIGNER_KEY_A,TW_DESIGNER_KEY_B,TW_DESIGNER_KEY_C,TW_DESIGNER_KEY_D)
    private var lastKey=-1
    private var secondDetent=false
    private var column=0
    private var nextTypeAt=0L

    fun reset() {
        column=0
        lastKey=-1
        nextTypeAt=0L
        secondDetent=false
    }

    private fun strike():Articulation {
        val advance=random.nextInt(1,strikes.size)
        lastKey=if(lastKey<0) strikes.indices.random(random) else (lastKey+advance)%strikes.size
        return strikes[lastKey]
    }

    private fun writes(code:String)=code.startsWith("Key") || code.startsWith("Digit") || when(code) {
        "Space","Backquote","Minus","Equal","BracketLeft","BracketRight","Backslash","Semicolon",
        "Quote","Comma","Period","Slash" -> true
        else -> false
    }

    // As on the original, the key top rising never triggers another hit.
    fun event(code:String,down:Boolean,nowMs:Long):List<KeyCue> {
        if(!down || code=="Power" || code=="F1")return emptyList()
        val cues=ArrayList<KeyCue>(2)
        fun play(part:Articulation,gain:Float,delay:Long=0L,rate:Float=1f,cut:Long=0L) {
            cues.add(KeyCue(KeySound.TYPEWRITER,part,gain,gain,rate,delay,cut))
        }
        val printable=writes(code)
        if(!printable)play(TW_KEYCAP_SNAP,.28f)
        var offset=(nextTypeAt-nowMs).coerceAtLeast(0L)

        if(code=="Enter" || printable && column==44) {
            val duration=if(column==0)150L else 160L+277L*column/44
            val feed=when(column) {
                in 0..8 -> TW_RETURN_SHORT
                in 9..24 -> TW_RETURN_MIDDLE
                else -> TW_RETURN_LONG
            }
            if(column>8)play(TW_RETURN_LEVER,.76f,offset)
            play(feed,.82f,offset+if(column>8)24L else 0L)
            if(column>0) {
                val slide=when(column) { in 1..8 -> 93L; in 9..24 -> 108L; else -> 121L }
                val stop=duration-14L
                play(TW_RETURN_SLIDE,.70f,offset+slide,cut=stop-slide)
                play(TW_RETURN_STOP,.78f,offset+stop)
            }
            column=0
            offset+=duration
            nextTypeAt=nowMs+offset
            if(code=="Enter")return cues
        }
        if(printable) {
            if(code=="Space")play(TW_SPACE,.72f,offset,.96f)
            else play(strike(),.93f,offset)
            // Separate strikes that queued while the carriage was moving.
            if(offset>0L)nextTypeAt=nowMs+offset+55L
            column++
            if(column==37)play(TW_BELL,.30f,offset)
        } else when(code) {
            "Backspace" -> { column=(column-1).coerceAtLeast(0); play(TW_LINK,.56f) }
            "Tab" -> { column=((column/4+1)*4).coerceAtMost(44); play(TW_LINK,.56f) }
            "ArrowLeft" -> column=(column-1).coerceAtLeast(0)
            "ArrowRight" -> column=(column+1).coerceAtMost(43)
            "ArrowUp","ArrowDown" -> {
                play(if(secondDetent)TW_DETENT_B else TW_DETENT_A,.56f)
                secondDetent=!secondDetent
            }
        }
        return cues
    }
}
