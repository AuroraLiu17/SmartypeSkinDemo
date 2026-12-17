package com.smartype.skinlab.domain.model

/** The original named voices remain separate from locally imported press recordings. */
enum class KeySound(val title:String) {
    STANDARD("原厂"), LINEAR("静轴"), TYPEWRITER("字锤"), CHIME("雪铃"),
    CRYSTAL("星晶"), SPARK("电弧"), BUBBLE("水滴"), WOOD("木音");

    val token=name.lowercase()

    companion object {
        fun defaultFor(id:String,mark:String,profile:String):KeySound {
            val base=id.removeSuffix(".custom")
            return when {
                base=="folio" || profile=="typewriter" -> TYPEWRITER
                base=="noel" || mark=="snow" -> CHIME
                base=="volt" || mark=="bolt" -> SPARK
                base=="aurora" -> LINEAR
                base=="stardust" || base.startsWith("stardust.") -> CRYSTAL
                base=="plum.trio" -> WOOD
                base=="pastel.mint.afterglow" -> BUBBLE
                mark=="ribbon" -> TYPEWRITER
                mark=="orbit" -> LINEAR
                else -> STANDARD
            }
        }
    }
}

internal enum class Articulation {
    TAP, ALT, SPACE, ENTER, UP, RETURN,
    TW_DESIGNER_KEY_A, TW_DESIGNER_KEY_B, TW_DESIGNER_KEY_C, TW_DESIGNER_KEY_D,
    TW_SPACE, TW_KEYCAP_SNAP, TW_LINK, TW_BELL, TW_DETENT_A, TW_DETENT_B,
    TW_RETURN_LEVER, TW_RETURN_SHORT, TW_RETURN_MIDDLE, TW_RETURN_LONG, TW_RETURN_SLIDE, TW_RETURN_STOP
}

/** One stream. The writer can schedule several streams for one carriage return. */
internal data class KeyCue(
    val voice:KeySound, val part:Articulation, val left:Float, val right:Float, val rate:Float,
    val delayMs:Long=0, val taperAfterMs:Long=0, val clipIndex:Int?=null
) {
    val sample: String get()=if(clipIndex!=null) "user_$clipIndex" else when(voice) {
        KeySound.STANDARD -> if(part==Articulation.UP) "key_up" else "key_down"
        KeySound.TYPEWRITER -> part.name.lowercase()
        else -> "voice_"+voice.token+"_"+part.name.lowercase()
    }

    companion object {
        // A compact pentatonic range avoids discordant neighbours without making a typing melody.
        private val notes=floatArrayOf(1f,1.122462f,.890899f,1f,1.33484f,1.189207f,1.122462f,.890899f)
        fun forKey(voice:KeySound,key:KeySlot,down:Boolean):KeyCue {
            require(voice!=KeySound.TYPEWRITER) { "Use the stateful writer for mechanical sounds" }
            val wide=key.width>.024f
            val index=Math.floorMod(key.code.hashCode(),31)
            val part=when {
                voice==KeySound.STANDARD -> if(down) Articulation.TAP else Articulation.UP
                !down -> if(wide) Articulation.RETURN else Articulation.UP
                key.code=="Enter" -> Articulation.ENTER
                key.code=="Space" -> Articulation.SPACE
                index%2==0 -> Articulation.ALT
                else -> Articulation.TAP
            }
            val rate=when {
                voice==KeySound.STANDARD -> 1f
                !down -> .976f+index*.002f
                part==Articulation.SPACE || part==Articulation.ENTER -> 1f
                voice==KeySound.CHIME || voice==KeySound.CRYSTAL -> notes[index%notes.size]
                else -> (.949f+index*.0034f)*(if(wide) .93f else 1f)
            }
            val pan=(key.x/.135f).coerceIn(-1f,1f)*.21f
            val gain=if(voice==KeySound.STANDARD) .44f else .50f
            return KeyCue(voice,part,gain*(1f-pan),gain*(1f+pan),rate)
        }
    }
}
