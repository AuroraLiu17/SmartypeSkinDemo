package com.smartype.skinlab

import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.domain.model.Articulation.*
import com.smartype.skinlab.domain.usecase.readTemplate
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.random.Random

class TypewriterMechanismTest {
    private val engine=TypewriterMechanism(Random(766))
    private val keys=readTemplate(File("../creator/smartype-skin/assets/layout.json").inputStream())
    private fun press(code:String,at:Long=0L)=engine.event(code,true,at)
    private val hits=setOf(TW_DESIGNER_KEY_A,TW_DESIGNER_KEY_B,TW_DESIGNER_KEY_C,TW_DESIGNER_KEY_D)

    @Test fun samePhysicalKeySelectsAllFourOriginalStrikesWithoutRepeats() {
        val notes=(0..199).map {
            val cue=press("KeyA",it*90L).first()
            assertEquals(KeySound.TYPEWRITER,cue.voice)
            assertEquals(.93f,cue.left)
            assertEquals(cue.left,cue.right)
            assertEquals(1f,cue.rate)
            assertTrue(cue.sample.startsWith("tw_designer_key_"))
            if(it%25==24)press("Enter",it*90L+32)
            cue.part
        }
        assertEquals(hits,notes.toSet())
        assertTrue(notes.zipWithNext().none { it.first==it.second })
    }

    @Test fun oneStrikeNoSyntheticReleaseOrPanAndIndependentSpace() {
        val silent=setOf("Power","F1")
        for(key in keys) {
            engine.reset()
            val cues=press(key.code)
            assertTrue(engine.event(key.code,false,120).isEmpty())
            assertTrue(cues.all { it.sample.startsWith("tw_") && it.left==it.right })
            when {
                key.code in silent -> assertTrue(cues.isEmpty())
                key.code=="Space" -> assertEquals(KeyCue(KeySound.TYPEWRITER,TW_SPACE,.72f,.72f,.96f),cues.single())
                key.code.startsWith("Key") || key.code.startsWith("Digit") ->
                    assertTrue(cues.single().part in hits)
                key.code.startsWith("Shift") || key.code=="ArrowLeft" ->
                    assertEquals(KeyCue(KeySound.TYPEWRITER,TW_KEYCAP_SNAP,.28f,.28f,1f),cues.single())
            }
        }
        engine.reset()
        assertEquals(TW_LINK,press("Tab").last().part)
        assertEquals(TW_LINK,press("Backspace").last().part)
        assertEquals(TW_DETENT_A,press("ArrowDown").last().part)
        assertEquals(TW_DETENT_B,press("ArrowUp").last().part)
    }

    @Test fun exactFeedSlideAndStopForEveryTravelDistance() {
        for(n in 0..44) {
            engine.reset()
            repeat(n) { press("KeyQ",it*92L) }
            val row=press("Enter",5000)
            val duration=if(n==0)150L else 160L+277L*n/44
            val expected=when(n) { in 0..8 -> TW_RETURN_SHORT; in 9..24 -> TW_RETURN_MIDDLE; else -> TW_RETURN_LONG }
            assertEquals(TW_KEYCAP_SNAP,row.first().part)
            assertTrue(row.none { it.part==TW_BELL })
            assertEquals(if(n>8)1 else 0,row.count { it.part==TW_RETURN_LEVER })
            assertEquals(if(n>8)24L else 0L,row.single { it.part==expected }.delayMs)
            assertEquals(.82f,row.single { it.part==expected }.left)
            assertEquals(if(n==0)2 else if(n<=8)4 else 5,row.size)
            if(n>0) {
                val slide=row.single { it.part==TW_RETURN_SLIDE }
                assertEquals(when(n) { in 1..8 -> 93L; in 9..24 -> 108L; else -> 121L },slide.delayMs)
                assertEquals(.70f,slide.left)
                assertEquals(TW_RETURN_STOP,row.last().part)
                assertEquals(.78f,row.last().left)
                assertEquals(duration-14L,row.last().delayMs)
                assertEquals(row.last().delayMs,slide.delayMs+slide.taperAfterMs)
            }
            assertEquals(duration-20L,press("KeyZ",5020).single().delayMs)
        }
    }

    @Test fun marginBellOnlyAt37AndAutomaticCarriageAt45() {
        repeat(44) { index ->
            val row=press("KeyS",index*100L)
            assertEquals(index==36,row.any { it.part==TW_BELL && it.left==.30f && it.rate==1f })
        }
        val wrap=press("KeyR",4400)
        assertEquals(listOf(TW_RETURN_LEVER,TW_RETURN_LONG,TW_RETURN_SLIDE,TW_RETURN_STOP),wrap.dropLast(1).map { it.part })
        assertTrue(wrap.last().part in hits)
        assertEquals(437L,wrap.last().delayMs)
        assertEquals(392L,press("KeyT",4500).single().delayMs)
        engine.reset()
        assertEquals(0L,press("KeyA",4510).single().delayMs)
        assertEquals(TW_RETURN_SHORT,press("Enter",4570)[1].part)
    }
}
