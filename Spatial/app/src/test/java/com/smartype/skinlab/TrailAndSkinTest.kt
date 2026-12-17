package com.smartype.skinlab

import com.google.gson.JsonParser
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.domain.usecase.*
import com.smartype.skinlab.render.Trim
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TrailAndSkinTest {
    private val keys=readTemplate(File("../creator/smartype-skin/assets/layout.json").inputStream())
    private val codec=SkinCodec(keys) { require(it.size>32) }
    private val sample get()=File("../examples/Stardust.skin.json").readBytes()

    @Test fun padAndBacklightUseSeparateColorsOrFollow() {
        val original=codec.decode(sample)
        assertEquals(0xff75bf,original.backlight.color)
        assertEquals(PadEffect(TrailKind.STARS,0x57e7ff,1200),original.backlight.trail)
        for (kind in TrailKind.entries) for(color in listOf(0x008aff,0xffffff,0,null)) {
            val requested=original.backlight.copy(color=0x264180,trail=PadEffect(kind,color,830))
            val result=codec.decode(exportData(sample,original,keys,requested))
            assertEquals(requested,result.backlight)
            assertEquals(original.keys,result.keys)
        }
        val legacy=codec.decode(File("src/main/assets/skins/Aurora.skin.json").readBytes())
        assertEquals(PadEffect(),legacy.backlight.trail)
    }

    @Test fun rejectInvalidOrExecutableTrailControls() {
        for((key,value) in listOf("fadeMs" to "149","fadeMs" to "1801","fadeMs" to "420.5",
            "mode" to "\"other\"","color" to "\"red\"","script" to "\"file\"","permission" to "true")) {
            val doc=JsonParser.parseString(sample.decodeToString()).asJsonObject
            doc.getAsJsonObject("padEffect").add(key,JsonParser.parseString(value))
            assertThrows(IllegalArgumentException::class.java) { codec.decode(doc.toString().toByteArray()) }
        }
    }

    @Test fun touchesStayOnTheInsetAndDoNotUseDesktopCoordinates() {
        assertNull(PadArea.fromTouch(1540f,620f,0))
        assertNull(PadArea.fromTouch(Float.NaN,0f,0))
        assertNull(PadArea.fromTouch(0f,1.001f,0))
        val center=checkNotNull(PadArea.fromTouch(.5f,.5f,1))
        assertEquals(PadArea.CX,center.x,.000001f)
        assertEquals(PadArea.CZ,center.z,.000001f)
        for(u in listOf(0f,1f)) for(v in listOf(0f,1f)) {
            val c=checkNotNull(PadArea.fromTouch(u,v,2))
            assertTrue(PadArea.near(c.x,PadArea.TOP,c.z,false))
        }
        assertFalse(PadArea.near(center.x,.025f,center.z,false))
        assertTrue(PadArea.near(center.x,.025f,center.z,true))
        assertFalse(PadArea.near(center.x,.032f,center.z,true))
        assertFalse(PadArea.near(center.x,.005f,-.05f,false))
    }

    @Test fun singleContactRemainsThenFadesAndReleasesAllHistory() {
        val s=PadStroke()
        val c=PadArea.fromTouch(.5f,.5f,1)!!
        for(t in 0L..3000L step 10) s.update(t,c,720)
        assertEquals(1,s.points.size)
        s.update(3001L,null,720)
        assertFalse(s.pressed)
        val last=s.points.last()
        assertEquals(.5f,s.age(last,3360L,720),.00001f)
        s.update(3719L,null,720)
        assertEquals(1,s.points.size)
        s.update(3720L,null,720)
        assertTrue(s.points.isEmpty())
    }

    @Test fun avoidConnectingDifferentFingersLiftsAndJumpsAndBoundMemory() {
        val s=PadStroke()
        val base=PadArea.fromTouch(.5f,.5f,1)!!
        s.update(20,base,1200)
        s.update(25,base.copy(id=2),1200)
        s.update(30,base.copy(id=2,x=.05f),1200)
        s.update(40,null,1200)
        s.update(50,base,1200)
        s.update(170,base,1200)
        assertEquals(5,s.strokes)
        for(i in 1..500) s.update(170L+i,base.copy(x=(i%20)*.0011f),1200)
        assertEquals(PadStroke.MAX_POINTS,s.points.size)
        s.clear()
        assertFalse(s.pressed)
        assertTrue(s.points.isEmpty())
    }

    @Test fun overscanDoesNotMovePhysicalOrigins() {
        val trim=Trim()
        assertEquals(2,trim.edge)
        assertEquals(0,trim.adjust(3,-9).edge)
        assertEquals(4,trim.adjust(3,9).edge)
        assertEquals(Trim(3,1,-2,4),trim.adjust(0,3).adjust(1,1).adjust(2,-2).adjust(3,3))
    }
}
