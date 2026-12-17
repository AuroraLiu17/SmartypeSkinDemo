package com.smartype.skinlab

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.smartype.skinlab.data.repository.Entry
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.domain.usecase.SkinCodec
import com.smartype.skinlab.platform.LaunchActivity
import com.smartype.skinlab.platform.SpatialApplication
import com.smartype.skinlab.render.DeskBookmark
import com.smartype.skinlab.render.Trim
import com.smartype.skinlab.ui.lab.LabViewModel
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A scripted emulator performance in the actual Stage. Timings and cue parameters for this
 * synthetic take are returned via instrumentation only. Production input never writes a score.
 */
@RunWith(AndroidJUnit4::class)
class ShareTake {
    private val inst=InstrumentationRegistry.getInstrumentation()
    private val app get()=inst.targetContext.applicationContext as SpatialApplication
    private val args=InstrumentationRegistry.getArguments()
    private fun ui(block:LabViewModel.()->Unit)=inst.runOnMainSync { app.lab.block() }
    private fun waitFor(label:String,ready:LabViewModel.()->Boolean) {
        val deadline=SystemClock.uptimeMillis()+18000L
        while(SystemClock.uptimeMillis()<deadline) {
            var ok=false
            ui { ok=ready() }
            if(ok)return
            SystemClock.sleep(55)
        }
        fail(label+" "+app.lab.message+" "+app.lab.stageError)
    }
    private data class Action(val at:Int,val code:String,val down:Boolean=true)

    private fun score():List<Action> {
        val a=mutableListOf(Action(-980,"Start"),Action(-600,"Clear"),Action(3200,"Trace"),
            Action(9040,"Glow"),Action(9180,"Trace"),Action(12310,"Clear"),Action(13000,"End"),Action(13380,"Clear"))
        fun note(ms:Int,code:String,hold:Int=124) {
            a.add(Action(ms,code));a.add(Action(ms+hold,code,false))
        }
        val rhythm=listOf(310,667,934,1210,1390,1620,1880,2054)
        for((i,c) in "SMARTYPE".withIndex()) note(rhythm[i],"Key"+c,if(i==0)220 else 132)
        note(2370,"Space",235)
        note(2810,"Enter",202)
        for((i,c) in "FDSA".withIndex()) note(5470+i*190,"Key"+c,232)
        note(6280,"Space",197)
        for((i,c) in "ASDFGHJKL".withIndex()) note(6760+i*146,"Key"+c,244)
        note(8250,"Space",201)
        note(8640,"Enter",177)
        for((i,c) in "PICO".withIndex()) note(9660+i*228,"Key"+c,144)
        note(10980,"Space",183)
        note(11365,"Enter",188)
        return a.sortedBy { it.at }
    }

    @Test fun record() {
        val id=args.getString("theme").orEmpty()
        assumeTrue(id in setOf("folio","noel","aurora","stardust","stock"))
        val stock=id=="stock"
        val build=android.os.Build.HARDWARE+" "+android.os.Build.DEVICE+" "+android.os.Build.FINGERPRINT
        assumeTrue(build.contains("emulator") || build.contains("ranchu") || build.contains("swan_arm64"))
        inst.targetContext.startActivity(Intent(inst.targetContext,LaunchActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        waitFor("boot") { eligible && libraryResumed }
        val initialMapping=app.lab.mapping
        val original=app.lab.active?.token
        // Use only the packaged voice, even when the local library has a personal override.
        val input=if(id!="stardust") app.lab.entries.first { it.bundled && it.skin.id==id }.let { Entry(it.token,it.skin,it.bundled) } else {
            val data=inst.context.assets.open("Stardust.skin.json").use { it.readBytes() }
            Entry("demo-stardust",SkinCodec(app.lab.layout) { require(it.size>32) }.decode(data))
        }
        val default=input.skin.backlight
        val details=when(id) {
            "stock" -> PadEffect(TrailKind.OFF)
            "folio" -> PadEffect(TrailKind.SILK,0xffc279,1450)
            "noel" -> PadEffect(TrailKind.STARS,0xffd364,1780)
            "stardust" -> PadEffect(TrailKind.STARS,0x57e7ff,1760)
            else -> PadEffect(TrailKind.SILK,0x61ffc1,950)
        }
        val typing=if(stock) Mode.OFF else Mode.REACTIVE
        val ending=when(id) { "stock" -> Mode.OFF; "noel" -> Mode.BREATHE; else -> Mode.STEADY }
        if(stock) {
            assertEquals("factory",input.skin.profile)
            assertEquals(KeySound.STANDARD,input.skin.keySound)
            assertEquals(Mode.OFF,default.mode)
            assertEquals(TrailKind.OFF,default.trail.kind)
            assertTrue(input.skin.keys.isEmpty())
        }
        val events=score().filterNot { stock && (it.code=="Trace" || it.code=="Glow") }
        val notes=mutableListOf<String>()
        try {
            ui {
                choose(input)
                if(mapping!=Mapping())configure(Mapping())
            }
            waitFor("selected") { eligible && selected?.token==input.token && sounds==null && (if(stock) !sound && !soundReady else soundReady) }
            ui {
                if(light.zone=="edge")nextZone()
                if(light.zone=="legend")nextZone()
            }
            waitFor("both zones") { eligible && light.zone=="both" }
            ui {
                setMode(typing);brightness(1f);lampColor(default.color);trail(details)
                surround=Surround.FULL
                studio=StudioLight.ROOM
                finish=Finish.ORIGINAL
                reopenView=DeskBookmark(0f,1.04f,1.85f,Trim(),Trim(),null)
                openSpace(false)
            }
            waitFor("stage") { stageReady && inStage && (if(stock) !sound else soundReady) && !tracked && immersionReading==100 }
            SystemClock.sleep(630)
            val epoch=SystemClock.uptimeMillis()+5200
            Log.i("SmartypeTest","TAKE_READY "+id)
            notes.add("TAKE $id "+input.skin.keySound.token+" "+default.color+" "+details.kind+" "+
                (details.color ?: 0).toString()+" "+details.fadeMs+" "+ending)
            for(action in events) {
                val ms=epoch+action.at-SystemClock.uptimeMillis()
                if(ms>0)SystemClock.sleep(ms)
                var receipt=""
                ui {
                    val now=SystemClock.uptimeMillis()
                    val stamp=now-epoch
                    receipt=when(action.code) {
                        "Start","End" -> {
                            // Both sync slates lie outside the delivered footage.
                            lampColor(0xffffff);brightness(1f);setMode(Mode.STEADY)
                            "SYNC "+action.code+" "+stamp
                        }
                        "Clear" -> {
                            setMode(typing);lampColor(default.color);brightness(1f)
                            "CLEAR "+stamp
                        }
                        "Trace" -> { padInput.demo();"TRACE "+stamp }
                        "Glow" -> {
                            brightness(if(id=="folio") .47f else if(id=="noel") .88f else .73f)
                            setMode(ending)
                            "GLOW "+stamp
                        }
                        else -> {
                            if(stock) check(light.mode==Mode.OFF && light.trail.kind==TrailKind.OFF && sounds==null)
                            if(stock) {
                                check(!sound && physical(action.code,action.down,now,false)==null)
                                "EDGE "+stamp+" "+(if(action.down) 1 else 0)+" "+action.code
                            } else if(input.skin.keySound==KeySound.TYPEWRITER) {
                                // Record actual accepted streams separately from the 64 scripted key edges.
                                // A release is intentionally silent and one return can trigger five parts.
                                val first=physical(action.code,action.down,now,false) { cue ->
                                    val at=SystemClock.uptimeMillis()-epoch
                                    val cut=if(cue.taperAfterMs>0)
                                        (stamp+cue.delayMs+cue.taperAfterMs-at).coerceAtLeast(1L) else 0L
                                    notes.add("NOTE $at "+cue.sample+" "+cue.left+" "+cue.right+" "+cue.rate+
                                        " 1 "+action.code+" "+cut)
                                }
                                if((first!=null)!=action.down)"MISSED "+stamp else
                                    "EDGE "+stamp+" "+(if(action.down) 1 else 0)+" "+action.code
                            } else {
                                val cue=physical(action.code,action.down,now,false)
                                if(cue==null) "MISSED "+stamp else
                                    "NOTE "+stamp+" "+cue.sample+" "+cue.left+" "+cue.right+" "+cue.rate+
                                    " "+(if(action.down) 1 else 0)+" "+action.code
                            }
                        }
                    }
                }
                notes.add(receipt)
            }
            val take=notes.joinToString("\n")
            inst.sendStatus(2,Bundle().apply { putString("performance","\n"+take+"\nEND_TAKE") })
            assertFalse(take.contains("MISSED"))
            if(stock) {
                assertEquals(64,notes.count { it.startsWith("EDGE ") })
                assertFalse(notes.any { it.startsWith("NOTE ") })
            } else if(input.skin.keySound==KeySound.TYPEWRITER) {
                assertEquals(64,notes.count { it.startsWith("EDGE ") })
                assertEquals(43,notes.count { it.startsWith("NOTE ") })
                assertEquals(25,notes.count { it.contains(" tw_designer_key_") })
                assertEquals(3,notes.count { it.contains(" tw_return_stop ") })
                assertFalse(notes.any { it.contains(" tw_bell ") })
            } else assertEquals(64,notes.count { it.startsWith("NOTE ") })
            assertEquals(original,app.lab.active?.token)
            assertFalse(app.lab.padInput.capturing || app.lab.padInput.hands)
            assertTrue(app.lab.inStage && app.lab.stageReady)
            SystemClock.sleep(3400)
        } finally {
            ui { if(inStage)requestClose=true }
            waitFor("exit") { !inStage && eligible && libraryResumed }
            ui {
                if(mapping!=initialMapping)configure(initialMapping)
                reload()
            }
            waitFor("restore") { !busy && eligible }
        }
    }
}
