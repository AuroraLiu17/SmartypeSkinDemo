package com.smartype.skinlab

import com.google.gson.JsonParser
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.domain.usecase.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs

class VoiceTest {
    private val layout=readTemplate(File("../creator/smartype-skin/assets/layout.json").inputStream())
    private val codec=SkinCodec(layout) { require(it.size>32) }
    private fun source(name:String):ByteArray {
        val bundled=File("src/main/assets/skins/$name.skin.json")
        return (if(bundled.exists()) bundled else File("../examples/$name.skin.json")).readBytes()
    }

    @Test fun allVoicesHaveDistinctNamesAndSurviveExport() {
        val files=listOf("Aurora","Folio","Noel","Stardust","Pikachu","MintAfterglow","PlumTrio")
        assertEquals(KeySound.STANDARD,Skin().keySound)
        val actual=files.map { name ->
            val bytes=source(name)
            val s=codec.decode(bytes)
            assertNull(s.soundOverride)
            val saved=codec.decode(exportData(bytes,s,layout,s.backlight))
            assertEquals(s.keySound,saved.keySound)
            s.keySound
        }
        assertEquals(KeySound.entries.drop(1),actual)
        assertEquals(KeySound.CRYSTAL,KeySound.defaultFor("stardust.deaf0012","orbit","soft"))
    }

    @Test fun trialShapesAreBoundedContinuousAndDistinct() {
        val shapes=listOf("noel","stardust","folio","aurora").map { id ->
            val points=(0..106).map { TrialPath.sample(id,it/106f) }
            assertTrue(points.all { it.x in PadArea.X0..PadArea.X1 && it.z in PadArea.Z0..PadArea.Z1 && it.id<0 })
            assertTrue(points.zipWithNext().all { (a,b) -> kotlin.math.hypot(a.x-b.x,a.z-b.z)<.012f })
            points
        }
        assertEquals(4,shapes.distinct().size)
    }

    @Test fun customVoiceUsesOnlyTheAllowList() {
        val doc=JsonParser.parseString(source("Stardust").decodeToString()).asJsonObject
        for(voice in KeySound.entries) {
            doc.addProperty("keySound",voice.token)
            val data=doc.toString().toByteArray()
            val parsed=codec.decode(data)
            assertEquals(voice,parsed.keySound)
            val reopened=codec.decode(exportData(data,parsed,layout,parsed.backlight))
            assertEquals(voice,reopened.keySound)
        }
        for(value in listOf("null","true","50","[]","{}","\"file:///tmp/key.wav\"","\"TYPEWRITER\"",
            "\"https://example.invalid/a.wav\"","\"custom\"")) {
            doc.add("keySound",JsonParser.parseString(value))
            assertThrows(IllegalArgumentException::class.java) { codec.decode(doc.toString().toByteArray()) }
        }
    }

    @Test fun sixArticulationsStayBoundedAndFollowKeyboardPosition() {
        for(v in KeySound.entries.filter { it!=KeySound.TYPEWRITER }) {
            val files=mutableSetOf<String>()
            for(k in layout) for(down in listOf(true,false)) {
                val cue=KeyCue.forKey(v,k,down)
                assertEquals(cue,KeyCue.forKey(v,k,down))
                assertEquals(v,cue.voice)
                assertTrue(cue.rate in .8f..1.4f && cue.left in .3f.. .65f && cue.right in .3f.. .65f)
                if(abs(k.x)>.01f) assertEquals(k.x>0f,cue.right>cue.left)
                files.add(cue.sample)
                if(v==KeySound.STANDARD) continue
                if(k.code=="Enter" || k.code=="Space") {
                    assertEquals(if(!down) Articulation.RETURN else if(k.code=="Enter") Articulation.ENTER else Articulation.SPACE,cue.part)
                } else if(!down && k.width<.024f) assertEquals(Articulation.UP,cue.part)
            }
            assertEquals(if(v==KeySound.STANDARD) 2 else 6,files.size)
        }
    }
}
