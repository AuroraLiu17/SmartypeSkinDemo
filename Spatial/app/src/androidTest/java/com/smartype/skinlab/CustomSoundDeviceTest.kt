package com.smartype.skinlab

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.smartype.skinlab.data.repository.*
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.domain.usecase.*
import com.smartype.skinlab.platform.*
import com.smartype.skinlab.ui.lab.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Local-only emulator tests. Test documents are private pending MediaStore entries. */
@RunWith(AndroidJUnit4::class)
class CustomSoundDeviceTest {
    private val inst=InstrumentationRegistry.getInstrumentation()
    private val args=InstrumentationRegistry.getArguments()
    private val app get()=inst.targetContext.applicationContext as SpatialApplication
    private fun ui(block: LabViewModel.()->Unit) = inst.runOnMainSync { app.lab.block() }
    private fun await(note:String, check:LabViewModel.()->Boolean) {
        val end=SystemClock.elapsedRealtime()+20000
        while(SystemClock.elapsedRealtime()<end) {
            var ok=false
            ui { ok=check() }
            if(ok) return
            SystemClock.sleep(55)
        }
        fail("Timeout $note · "+app.lab.message+" · "+app.lab.stageError)
    }
    private fun shot(name:String) {
        val dwell=args.getString("soundMs","0").toLong().coerceIn(0L,9000L)
        if(dwell>0) {
            SystemClock.sleep(650)
            Log.i("SmartypeTest","CUSTOM_PANEL "+name)
            SystemClock.sleep(dwell)
        }
    }

    @Test fun compressedSourcesBecomeBoundedPcm() {
        val pool=KeyAudio(app)
        try {
            val clips=listOf("mp3","m4a","ogg","flac").map { ext ->
                val clip=AudioImport.read(inst.context.assets.open("audio-check/short.$ext"))
                assertTrue("$ext "+clip.durationMs,clip.durationMs in 90..290)
                assertEquals(clip,KeyWav.read(clip.wave))
                assertTrue(clip.wave.drop(44).any { it!=0.toByte() })
                Log.i("SmartypeTest","AUDIO_DECODE $ext "+clip.durationMs+"ms")
                clip
            }
            val all=CustomSounds(clips)
            ui { pool.prepare(KeySound.STANDARD,all) }
            await("compressed load") { pool.ready(KeySound.STANDARD) }
            for(c in clips) {
                ui { assertTrue(pool.audition(KeySound.STANDARD,c)) }
                SystemClock.sleep(85)
            }
        } finally { ui { pool.close() } }
    }

    /** Optional integration check for files built on the host. No change to the active library. */
    @Test fun exportedFactoryInInbox() {
        val names=args.getString("verifyVoice")
        org.junit.Assume.assumeTrue("Pass -e verifyVoice with the two generated file names",!names.isNullOrEmpty())
        val repo=SkinRepository(app)
        val layout=repo.layout.associateBy { it.code }
        for(name in requireNotNull(names).split(',')) {
            val source=repo.inboxFiles().single { it.name==name }
            val skin=repo.fromInbox(source).entry.skin
            assertEquals("factory",skin.profile)
            assertTrue(skin.keys.isEmpty())
            assertEquals(Mode.OFF,skin.backlight.mode)
            assertEquals(TrailKind.OFF,skin.backlight.trail.kind)
            val set=requireNotNull(skin.customSounds)
            assertEquals(8,set.normal.size)
            assertEquals(3,set.bindings.size)
            assertTrue(set.bindings.keys.containsAll(listOf("Space","Enter")))
            val pool=KeyAudio(app)
            try {
                ui { pool.prepare(skin.keySound,set) }
                await("creator export") { pool.ready(skin.keySound) }
                for(code in set.bindings.keys+"KeyA") {
                    ui {
                        val key=layout.getValue(code)
                        val cue=requireNotNull(pool.play(skin.keySound,key,true))
                        val played=set.pool[requireNotNull(cue.clipIndex)]
                        if(code=="KeyA")assertTrue(played in set.normal)
                        else assertEquals(set.bindings.getValue(code),played)
                        assertNull(pool.play(skin.keySound,key,false))
                    }
                    SystemClock.sleep(55)
                }
                Log.i("SmartypeTest","CREATOR_PASS normal=8 bound=3 factory=true")
            } finally { ui { pool.close() } }
        }
    }

    @Test fun officialUpgradeAndPerSkinSave() {
        // Real SharedPreferences, isolated from the user's library. No clearing application data.
        val prefix="upgrade-"+java.util.UUID.randomUUID()+"-"
        val sandbox=object:android.content.ContextWrapper(app) {
            override fun getSharedPreferences(name:String,mode:Int) = super.getSharedPreferences(prefix+name,mode)
        }
        val controls=sandbox.getSharedPreferences("controls",0)
        val old=sandbox.getSharedPreferences("skin-v1",0)
        try {
            check(controls.edit().putBoolean("sound",true).commit())
            check(old.edit().putString("active","stock").putBoolean("factoryV1",true).commit())
            val repo=SkinRepository(sandbox)
            val stock=repo.open().active
            assertFalse(stock.playback.enabled)
            assertSame(stock,repo.open().items.first())
            assertTrue(repo.open().items.drop(1).all { it.playback.enabled })
            val custom=stock.copy(playback=stock.playback.choose(KeySound.STANDARD))
            repo.apply(custom,stock.skin.backlight)
            val reopened=SkinRepository(sandbox).open()
            assertTrue(reopened.active.playback.enabled)
            assertEquals(KeySound.STANDARD,reopened.active.playback.voice)
            val noel=reopened.items.first { it.skin.id=="noel" }
            repo.apply(noel.copy(playback=noel.playback.copy(enabled=false)),noel.skin.backlight)
            val current=SkinRepository(sandbox).open()
            assertEquals("noel",current.active.skin.id)
            assertFalse(current.active.playback.enabled)
            assertEquals("stock",current.items.first().token)
            assertTrue(current.items.first().playback.enabled)
            assertTrue(current.items.first { it.skin.id=="folio" }.playback.enabled)
            repo.apply(stock,stock.skin.backlight)
            check(controls.edit().putBoolean("sound",false).commit())
            val legacy=SkinRepository(sandbox).open()
            assertFalse(legacy.active.playback.enabled)
            assertFalse(legacy.items.first { it.skin.id=="folio" }.playback.enabled)
            assertEquals(1,legacy.items.count { it.token=="stock" })
        } finally {
            app.deleteSharedPreferences(prefix+"controls")
            app.deleteSharedPreferences(prefix+"skin-v1")
        }
    }

    @Test fun officialFirstSilentThenUserChoice() {
        val repo=SkinRepository(app)
        val current=repo.open()
        val stock=current.items.first()
        assertEquals("stock",stock.token)
        assertEquals("官方默认",stock.skin.name)
        assertEquals(1,current.items.count { it.token=="stock" })
        val original=KeyPlayback.original(stock.skin)
        assertFalse(original.enabled)
        app.startActivity(Intent(app,LaunchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        await("start") { eligible && libraryResumed }
        try {
            ui { choose(stock.copy(playback=original)) }
            await("official preview") { eligible && selected?.token=="stock" }
            ui {
                assertEquals("stock",entries.first().token)
                assertFalse(sound)
                assertFalse(soundReady)
                val before=motionVersion
                for(k in listOf("KeyA","Space","Enter")) {
                    val ms=SystemClock.uptimeMillis()
                    assertNull(physical(k,true,ms,false))
                    assertNull(physical(k,false,ms+1,false))
                }
                assertEquals(before+6,motionVersion)
            }
            shot("library")
            ui { startSoundEdit() }
            shot("voices")
            for(v in KeySound.entries) {
                ui { selectVoice(v) }
                await("stock "+v.title) { soundReady && keySound==v && voiceName==v.title }
                ui {
                    val t=SystemClock.uptimeMillis()
                    assertEquals(v,physical("KeyF",true,t,false)?.voice)
                    physical("KeyF",false,t+1,false)
                }
                SystemClock.sleep(90)
            }
            ui {
                closeSoundEdit(revert=true)
                assertEquals(original,playback)
                assertFalse(soundReady)
                soundOn(true)
            }
            await("manual enable") { soundReady && keySound==KeySound.STANDARD }
            ui {
                soundOn(false)
                assertFalse(soundReady)
                openSpace(false)
            }
            await("in space") { inStage && stageReady && !sound }
            ui { shelf=Shelf.SKINS }
            shot("space-library")
            ui { shelf=Shelf.VOICES }
            shot("space-voices")
            ui { selectVoice(KeySound.LINEAR) }
            await("space select") { soundReady && keySound==KeySound.LINEAR }
            ui {
                val t=SystemClock.uptimeMillis()
                assertEquals(KeySound.LINEAR,physical("Enter",true,t,false)?.voice)
                physical("Enter",false,t+1,false)
                restoreVoice()
                assertFalse(soundReady)
                assertFalse(sound)
                requestClose=true
            }
            await("stage exit") { !inStage && libraryResumed }
            assertEquals(current.active.token,repo.open().active.token)
            assertEquals(stock.playback,repo.open().items.first().playback)
            Log.i("SmartypeTest","OFFICIAL_PASS first=true silentEdges=6 motion=6 manualVoices=8 cancel=true space=true")
        } finally {
            ui { if(inStage) requestClose=true }
            if(app.lab.inStage) await("close Stage") { !inStage }
            ui { closeSoundEdit();reload() }
            await("restore") { eligible && !busy && selected?.token==current.active.token }
        }
    }

    @Test fun documentsBindingsRestoreAndSpace() {
        val repo=SkinRepository(app)
        val library=repo.open()
        val stock=library.items.first { it.token=="stock" }
        val prefs=app.getSharedPreferences("controls",android.content.Context.MODE_PRIVATE)
        val beforeSeen=prefs.all["seen"] as Boolean?
        val originalSound=app.lab.sound
        val uris=mutableListOf<Uri>()
        val resolver=app.contentResolver
        fun document(i:Int,body:ByteArray):Uri {
            val uri=checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME,"TestKey$i.wav")
                put(MediaStore.MediaColumns.MIME_TYPE,"audio/wav")
                put(MediaStore.MediaColumns.IS_PENDING,1)
            }))
            uris.add(uri)
            resolver.openOutputStream(uri,"wt")!!.use { it.write(body) }
            return uri
        }
        val file=File.createTempFile("smartype-",".wav",requireNotNull(app.getExternalFilesDir("inbox")))
        val out=File.createTempFile("smartype-",".skin.json",requireNotNull(app.getExternalFilesDir("inbox")))
        val tempId="qa."+java.util.UUID.randomUUID()
        // Exercise the real activity, its picker options and result parser with a deterministic
        // DocumentsUI response. No permission is granted and no other app is driven.
        fun pick(source:String, key:String?, documents:List<Uri>, expected:Int) {
            val result=Intent()
            if(documents.size==1) result.data=documents.single()
            else result.clipData=ClipData.newRawUri("test",documents.first()).apply {
                documents.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            val observed=java.util.concurrent.atomic.AtomicReference<Intent>()
            val monitor=object : Instrumentation.ActivityMonitor() {
                override fun onStartActivity(i:Intent):Instrumentation.ActivityResult? {
                    if(i.action!=Intent.ACTION_OPEN_DOCUMENT) return null
                    observed.set(i)
                    return Instrumentation.ActivityResult(Activity.RESULT_OK,result)
                }
            }
            inst.addMonitor(monitor)
            try {
                ui {
                    app.startActivity(Intent(app,DocumentActivity::class.java).putExtra("audioSkin",source)
                        .putExtra("audioKey",key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                await("document picker") { observed.get()!=null }
                val chooser=observed.get()
                assertEquals("audio/*",chooser.type)
                assertEquals(key==null,chooser.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE,false))
                assertTrue(chooser.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY,false))
                await("document import") {
                    !busy && libraryResumed && soundReady && (if(key==null) sounds?.normal?.size else sounds?.bindings?.size)==expected
                }
            } finally { inst.removeMonitor(monitor) }
        }
        fun strike(code:String):Int {
            var cue:KeyCue?=null
            ui {
                val now=SystemClock.uptimeMillis()
                cue=physical(code,true,now,false)
                assertNull(physical(code,true,now,false))
                assertNull(physical(code,false,now+1,false))
            }
            SystemClock.sleep(23)
            return requireNotNull(cue?.clipIndex) { "Expected a custom stream" }
        }
        try {
            val names=listOf("key_down","key_up","voice_linear_tap","voice_linear_alt",
                "voice_chime_tap","voice_wood_tap","voice_spark_tap","voice_crystal_tap",
                "voice_linear_space","voice_linear_enter","voice_wood_enter")
            val raw=names.map { name ->
                val id=app.resources.getIdentifier(name,"raw",app.packageName)
                app.resources.openRawResource(id).use { it.readBytes() }
            }
            val documents=raw.take(10).mapIndexed { i,bytes->document(i,bytes) }
            val broken=document(11,byteArrayOf(1,2,3,4,5))
            file.writeBytes(raw.last())
            val doc=com.google.gson.JsonParser.parseString(exportData(null,stock.skin,repo.layout,
                stock.skin.backlight).decodeToString()).asJsonObject
            doc.addProperty("name","系统默认 · 试音")
            doc.addProperty("id",tempId)
            out.writeText(doc.toString())
            val temp=repo.save(repo.fromInbox(out))
            app.startActivity(Intent(app,LaunchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            await("start") { eligible && libraryResumed }
            ui { choose(stock);setMode(Mode.OFF);trail(PadEffect(TrailKind.OFF)) }
            await("default") { eligible && selected?.token=="stock" }
            shot("factory")
            ui { choose(temp) }
            await("temporary document") { eligible && selected?.token==temp.token && !sound && !soundReady }
            ui { startSoundEdit();audioDocuments(listOf(documents[0],broken),temp.token,null) }
            await("reject broken") { !busy }
            assertFalse(app.lab.sound)
            assertNull(app.lab.sounds)
            pick(temp.token,null,documents.take(8),8)
            await("eight samples") { !busy && sounds?.normal?.size==8 && soundReady }
            val plain=checkNotNull(app.lab.sounds)
            ui { audioDocuments(listOf(documents.last()),temp.token,null) }
            await("reject ninth") { !busy }
            assertSame(plain,app.lab.sounds)
            for ((i,key) in listOf("Space","Enter").withIndex()) {
                ui { target(key) }
                pick(temp.token,key,listOf(documents[i+8]),i+1)
                await("binding $i") { !busy && soundReady && sounds?.bindings?.size==i+1 }
            }
            ui { target("KeyX");browseAudio("KeyX") }
            await("inbox") { !busy && file in soundFiles.orEmpty() }
            ui { audioFile(file) }
            await("inbox binding") { !busy && sounds?.bindings?.size==3 && soundReady }
            val set=checkNotNull(app.lab.sounds)
            assertEquals(11,set.pool.size)
            ui { target("Space") }
            shot("editor")
            val selected=mutableSetOf<Int>()
            repeat(96) { selected.add(strike("KeyA")) }
            assertTrue(selected.all { it in 0..7 } && selected.size>=6)
            repeat(4) {
                assertEquals(8,strike("Space"))
                assertEquals(9,strike("Enter"))
                assertEquals(10,strike("KeyX"))
            }
            ui {
                target("KeyX");unbind()
                assertNull(sounds?.bindings?.get("KeyX"))
            }
            await("unbind") { soundReady }
            assertTrue(strike("KeyX") in 0..7)
            ui { useSounds(set);soundOn(false);assertNull(physical("KeyB",true,0,false));clearInput();soundOn(true) }
            await("unmute") { soundReady }
            ui { confirm { closeSoundEdit() } }
            await("save") { !busy && !editSounds && !dirty && active?.token==temp.token }
            val restored=SkinRepository(app).open().active
            assertEquals(set,restored.sounds)
            assertNull(restored.skin.customSounds)
            val exportUri=checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME,"ToneTest.skin.json")
                put(MediaStore.MediaColumns.MIME_TYPE,"application/json")
                put(MediaStore.MediaColumns.IS_PENDING,1)
            }))
            uris.add(exportUri)
            repo.export(restored,restored.skin.backlight,exportUri)
            val reopened=repo.fromUri(exportUri)
            assertEquals(set,reopened.entry.skin.customSounds)
            assertFalse(reopened.raw.decodeToString().contains("content://"))
            assertEquals(TrailKind.OFF,reopened.entry.skin.backlight.trail.kind)
            ui { choose(entries.first { it.skin.id=="folio" }) }
            await("writer") { eligible && keySound==KeySound.TYPEWRITER && sounds==null && soundReady }
            ui { reload() }
            await("restored after reload") { !busy && eligible && sounds==set && soundReady }
            assertEquals(9,strike("Enter"))
            // Applying an alternate preset must not export hidden recordings or discard the bank.
            ui { selectVoice(KeySound.CHIME);confirm() }
            await("preset applied") { !busy && !dirty && soundReady && keySound==KeySound.CHIME }
            val parked=SkinRepository(app).open().active
            assertEquals(set,parked.playback.recordings)
            assertNull(parked.sounds)
            assertEquals(KeySound.CHIME,parked.playback.voice)
            repo.export(parked,parked.skin.backlight,exportUri)
            val named=repo.fromUri(exportUri)
            assertNull(named.entry.skin.customSounds)
            assertEquals(KeySound.CHIME,named.entry.skin.soundOverride)
            assertTrue(named.entry.playback.enabled)
            ui { soundOn(false);confirm() }
            await("silent preset") { !busy && !dirty && !sound }
            ui { reload() }
            await("saved mute") { !busy && eligible && !sound && keySound==KeySound.CHIME }
            val savedMute=SkinRepository(app).open().active
            repo.export(savedMute,savedMute.skin.backlight,exportUri)
            val silent=repo.fromUri(exportUri)
            assertFalse(silent.entry.playback.enabled)
            assertNull(silent.entry.skin.customSounds)
            ui { selectRecordings() }
            await("reselected bank") { soundReady && sounds==set }
            assertEquals(9,strike("Enter"))
            ui { confirm() }
            await("bank preserved") { !busy && !dirty && sounds==set && soundReady }
            ui { openSpace(false) }
            await("Full Space") { inStage && stageReady && soundReady }
            assertEquals(8,strike("Space"))
            ui { startSoundEdit();target("Space");browseAudio("Space") }
            await("Full Space files") { shelf==Shelf.SOUNDS && !busy && file in soundFiles.orEmpty() }
            ui { audioFile(file) }
            await("Full Space swap") { !busy && sounds?.bindings?.get("Space")==set.bindings["KeyX"] && soundReady }
            assertEquals(strike("KeyX"),strike("Space"))
            shot("spatial")
            ui { closeSoundEdit(revert=true);shelf=Shelf.NAV }
            await("undo") { soundReady && sounds==set }
            assertEquals(8,strike("Space"))
            ui { requestClose=true }
            await("exit") { !inStage && libraryResumed }
            ui { useSounds(null);confirm() }
            await("remove custom") { !busy && sounds==null && !dirty }
            assertNull(SkinRepository(app).open().active.sounds)
            Log.i("SmartypeTest","CUSTOM_PASS randomVariants="+selected.size+" pressed=96 independent=3 persisted=true")
        } finally {
            ui { if(inStage) requestClose=true }
            if(app.lab.inStage) await("close Stage") { !inStage }
            repo.apply(library.active,library.light)
            repo.open().items.firstOrNull { it.skin.id==tempId }?.let { repo.remove(it) }
            if(beforeSeen==null) prefs.edit().remove("seen").commit() else prefs.edit().putBoolean("seen",beforeSeen).commit()
            uris.forEach { resolver.delete(it,null,null) }
            file.delete();out.delete()
            ui { if(sound!=originalSound) soundOn(originalSound);closeSoundEdit();reload() }
            await("clean") { eligible && !busy && selected?.token==library.active.token }
        }
    }
}
