package com.smartype.skinlab

import android.content.Intent
import android.content.ContentValues
import android.provider.MediaStore
import android.view.InputDevice
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.MeshInstancesResource
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.smartype.skinlab.data.repository.SkinRepository
import com.smartype.skinlab.data.repository.Entry
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.domain.usecase.SkinCodec
import com.smartype.skinlab.platform.*
import com.smartype.skinlab.render.*
import com.smartype.skinlab.ui.lab.LabViewModel
import com.smartype.skinlab.ui.lab.Shelf
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Emulator tests call the same import, apply and navigation actions used by the screen.
 * They never grant a spatial permission, inject input into other apps or operate a physical device. */
@RunWith(AndroidJUnit4::class)
class SkinLabTest {
    private val inst=InstrumentationRegistry.getInstrumentation()
    private val app get() = inst.targetContext.applicationContext as SpatialApplication
    private val args=InstrumentationRegistry.getArguments()
    private fun ui(block: LabViewModel.()->Unit) = inst.runOnMainSync { app.lab.block() }
    private fun await(what: String,block: LabViewModel.()->Boolean) {
        val start=SystemClock.uptimeMillis()
        while(SystemClock.uptimeMillis()-start<20000) {
            var result=false
            ui { result=block() }
            if(result) return
            SystemClock.sleep(85)
        }
        fail(what+" timed out • "+app.lab.message+" • "+app.lab.stageError)
    }
    private fun start() {
        inst.targetContext.startActivity(Intent(inst.targetContext,LaunchActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        await("skin proof") { eligible }
        assertEquals(78,app.lab.layout.size)
        assertTrue(app.lab.entries.size>=5)
        SystemClock.sleep(1200)
    }

    @Test fun launchApplyAndRestore() {
        start()
        val prefs=app.getSharedPreferences("controls",android.content.Context.MODE_PRIVATE)
        val seen=prefs.contains("seen")
        val original=checkNotNull(app.lab.active)
        val originalLight=SkinRepository(app).open().light
        try {
            ui { choose(entries.first { it.skin.id=="noel" }) }
            await("Noel") { eligible && selected?.skin?.id=="noel" }
            ui { setMode(Mode.STEADY);brightness(.65f);nextColor();nextZone() }
            await("color and zone") { eligible && light.zone=="edge" }
            ui { confirm() }
            await("apply") { !busy && active?.skin?.id=="noel" && !dirty }
            val again=SkinRepository(app).open()
            assertEquals("noel",again.active.skin.id)
            assertEquals(Mode.STEADY,again.light.mode)
            assertEquals(.65f,again.light.brightness)
            assertEquals("edge",again.light.zone)
            assertEquals(0xFFECC1,again.light.color)
            ui { configure(Mapping(true,"AI")) }
            await("relabel") { eligible && mapping.mac }
            val changed=app.lab.art
            ui { configure(Mapping(false,"Volume")) }
            await("F2") { eligible && art !== changed }
            ui { reset() }
            await("restore") { !busy && active?.skin?.id=="stock" && eligible }
        } finally {
            ui { choose(original) }
            await("restore original") { eligible }
            SkinRepository(app).apply(original,originalLight)
            if (!seen) prefs.edit().remove("seen").commit()
            ui { reload() }
            await("restored") { !busy }
        }
    }

    @Test fun proofAndEmission() {
        val repo=SkinRepository(app)
        val entries=repo.open().items
        val layout=repo.layout
        val i=layout.indexOfFirst { it.code=="KeyA" }
        val j=layout.indexOfFirst { it.code=="KeyB" }
        for (item in entries.filter { it.bundled && it.skin.threeD }) {
            val s=item.skin
            val art=ArtworkMaker(s,Mapping()).prepare(layout)
            val proof=Proof(layout,s,art)
            val presses=Presses(78)
            val w=1296
            val h=(w*Template.totalDepth/Template.width).toInt()
            fun draw(mode: Mode,time: Long): Bitmap {
                val b=bitmap(w,h)
                proof.draw(Canvas(b),w.toFloat(),h.toFloat(),s.backlight.copy(mode=mode),presses,time)
                return b
            }
            val base=draw(Mode.OFF,1000)
            val lit=draw(Mode.STEADY,1000)
            assertFalse("No changed pixels "+s.id,base.sameAs(lit))
            presses.down(i,true,1000)
            val single=draw(Mode.REACTIVE,1001)
            fun patch(b: Bitmap, slot: Int): Bitmap {
                val k=layout[slot]
                return Bitmap.createBitmap(b,(Template.left(k)*w/2048f).toInt(),(Template.top(k)*w/2048f).toInt(),
                    (k.width*w/Template.width).toInt(), (k.depth*w/Template.width).toInt())
            }
            assertFalse(patch(base,i).sameAs(patch(single,i)))
            assertTrue(patch(base,j).sameAs(patch(single,j)))
            presses.down(i,false,1200)
            val restore=draw(Mode.REACTIVE,1200L+s.backlight.decayMs)
            assertTrue(base.sameAs(restore))
            listOf(base,lit,single,restore,art.mask,art.albedo,art.palm).forEach { it.recycle() }
        }
        assertEquals("KeyA",physicalCode(KeyEvent.KEYCODE_A))
        assertEquals("F2",physicalCode(KeyEvent.KEYCODE_F2))
        assertNull(physicalCode(KeyEvent.KEYCODE_POWER))
        assertEquals(78,layout.count { k -> Template.hit(layout,.5f+k.x/Template.width,(k.z-Template.deckTop)/Template.totalDepth)==k })
    }

    @Test fun importInbox() {
        start()
        val dir=checkNotNull(app.getExternalFilesDir("inbox")).apply { mkdirs() }
        val id="qa."+java.util.UUID.randomUUID()
        val source=app.assets.open("skins/Aurora.skin.json").bufferedReader().use { it.readText() }
        val json=com.google.gson.JsonParser.parseString(source).asJsonObject
        json.addProperty("id",id)
        val ok=File.createTempFile("lab-valid-", ".skin.json", dir)
        val rejected=File.createTempFile("lab-invalid-", ".skin.json", dir)
        try {
            ok.writeText(json.toString())
            json.getAsJsonObject("backlight").addProperty("brightness",1.1)
            rejected.writeText(json.toString())
            checkRejection(ok,rejected,id)
        } finally {
            ok.delete()
            rejected.delete()
        }
    }

    private fun checkRejection(ok: File,rejected: File,id: String) {
        val previous=app.lab.active!!.token
        ui { scan() }
        await("scan") { !busy && inbox!=null }
        val item=app.lab.inbox!!.first { it.name==ok.name }
        ui { take(item) }
        await("import") { !busy && eligible && selected?.skin?.id==id }
        assertEquals(previous,app.lab.active?.token)
        val preview=app.lab.selected!!
        ui { scan() }
        await("re-scan") { !busy && inbox!=null }
        val bad=app.lab.inbox!!.first { it.name==rejected.name }
        ui { take(bad) }
        await("reject") { !busy && inbox==null }
        assertEquals(previous,app.lab.active?.token)
        assertEquals(preview.token,app.lab.selected?.token)
        assertTrue(app.lab.message.contains("亮度"))
        ui { removeCurrent() }
        await("remove test fixture") { !busy && entries.none { it.token==preview.token } }
    }

    @Test fun partialSkinLeavesOther75KeysAlone() {
        val skin=Skin(id="test.violet",keys=changed.associateWith { Decoration(color=0x40135A) },
            style=PaintStyle(ink=0xFAFCF0,size=21,rim=0xFF004A,font="serif",mark="bolt"))
        checkThreeKeyArtwork(skin,Mapping())
    }

    private val changed=setOf("Escape","Space","Enter")

    @Test fun distributedPlumMatchesStockOnUnchangedKeysInBothMappings() {
        val source=inst.context.assets.open("PlumTrio.skin.json").use { it.readBytes() }
        val skin=SkinCodec(SkinRepository(app).layout) { error("Unexpected image in PlumTrio") }.decode(source)
        assertEquals("plum.trio",skin.id)
        assertEquals(changed,skin.keys.keys)
        assertEquals(Mode.OFF,skin.backlight.mode)
        for (mapping in listOf(Mapping(),Mapping(true,"AI"))) checkThreeKeyArtwork(skin,mapping)
    }

    private fun checkThreeKeyArtwork(skin:Skin, mapping:Mapping) {
        val keys=SkinRepository(app).layout
        val stock=ArtworkMaker(FactoryFinish.defaultSkin(),mapping).prepare(keys)
        val partial=ArtworkMaker(skin,mapping).prepare(keys)
        fun grab(b:Bitmap,k:KeySlot):Bitmap {
            val f=b.width.toFloat()/Template.atlasWidth
            return Bitmap.createBitmap(b,(Template.left(k)*f).toInt(),(Template.top(k)*f).toInt(),
                (k.width*Template.pitch*f).toInt(),(k.depth*Template.pitch*f).toInt())
        }
        for (k in keys) {
            val before=grab(stock.albedo,k)
            val after=grab(partial.albedo,k)
            assertEquals(skin.id+" "+mapping+" "+k.code, k.code !in changed,before.sameAs(after))
            before.recycle();after.recycle()
        }
        assertTrue(stock.palm.sameAs(partial.palm))
        listOf(stock,partial).forEach { it.albedo.recycle();it.mask.recycle();it.palm.recycle() }
    }
    @Test fun exportRoundTrip() {
        val repo=SkinRepository(app)
        val library=repo.open()
        val sample=library.items.first { it.skin.id=="folio" }
        val files=repo.inboxFiles().toSet()
        val lamp=sample.skin.backlight.copy(color=0x8811FF, zone="both", mode=Mode.REACTIVE)
        val name=checkNotNull(repo.export(sample,lamp,null))
        val out=repo.inboxFiles().first { it.name==name }
        try {
            val imported=repo.fromInbox(out)
            assertEquals("folio.custom",imported.entry.skin.id)
            assertEquals(lamp,imported.entry.skin.backlight)
            assertArrayEquals(sample.skin.padArt,imported.entry.skin.padArt)
            assertEquals(name,repo.export(sample,lamp,null))
            assertEquals(library.active.token,repo.open().active.token)
        } finally { if(out !in files) out.delete() }
    }

    @Test fun realDocumentStreamAndRevisions() {
        val repo=SkinRepository(app)
        val lib=repo.open()
        val source=lib.items.first { it.skin.id=="noel" }
        val resolver=app.contentResolver
        val uri=requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME,"SmartypeTest.skin.json")
            put(MediaStore.MediaColumns.MIME_TYPE,"application/json")
            put(MediaStore.MediaColumns.IS_PENDING,1)
        }))
        try {
            val lamp=source.skin.backlight.copy(brightness=.33f,color=0x18EECA,zone="edge")
            assertNull(repo.export(source,lamp,uri))
            val skin=repo.fromUri(uri)
            assertEquals(lamp,skin.entry.skin.backlight)
            assertArrayEquals(source.skin.padArt,skin.entry.skin.padArt)
            val id="qa."+java.util.UUID.randomUUID()
            fun write(sku:String) {
                val original=com.google.gson.JsonParser.parseString(skin.raw.decodeToString()).asJsonObject
                original.addProperty("id",id)
                original.addProperty("sku",sku)
                resolver.openOutputStream(uri,"wt")!!.use { it.write(original.toString().encodeToByteArray()) }
            }
            write("CN")
            val active=repo.save(repo.fromUri(uri))
            repo.apply(active,lamp)
            try {
                write("JP")
                val foreign=repo.save(repo.fromUri(uri))
                val result=repo.open()
                assertTrue(result.items.any { it.token==active.token })
                assertTrue(result.items.any { it.token==foreign.token })
                assertTrue(runCatching { repo.apply(foreign,lamp) }.isFailure)
                assertEquals(active.token,repo.open().active.token)
                resolver.openOutputStream(uri,"wt")!!.use { it.write("{}".toByteArray()) }
                assertTrue(runCatching { repo.fromUri(uri) }.isFailure)
                assertEquals(active.token,repo.open().active.token)
            } finally {
                repo.apply(lib.active,lib.light)
                repo.open().items.filter { it.skin.id==id }.forEach { repo.remove(it) }
            }
        } finally {
            resolver.delete(uri,null,null)
        }
        assertEquals(lib.active.token,repo.open().active.token)
    }

    @Test fun registrationUsesIndependentLocalAxes() {
        val key=Pose(Vector3(2f,1f,-3f),Quat.identity(),90000000L)
        val pad=key.copy(position=Vector3(2f,1f,-2.87f))
        assertEquals(false,Registration.reversed(key,pad))
        assertEquals(true,Registration.reversed(key.copy(rotation=Quat(0f,1f,0f,0f)),pad))
        assertNull(Registration.reversed(key,pad.copy(nanos=0L)))
        assertNull(Registration.reversed(key,pad.copy(position=Vector3(2.1f,1f,-2.87f))))
        val origin=Registration.keyboard(key,false,Trim())
        assertEquals(-2.93385f,origin.position.z,.00001f)
        assertEquals(.9967f,origin.position.y,.00001f)
        val rotated=Registration.keyboard(key.copy(rotation=Quat(0f,1f,0f,0f)),true,Trim())
        assertTrue((rotated.position-origin.position).length()<.00001f)
        val p=Registration.touchpad(pad,Trim())
        assertEquals(-2.9395f,p.position.z,.00001f)
        assertEquals(.9937f,p.position.y,.00001f)
        val altered=Registration.touchpad(pad,Trim().adjust(0,1).adjust(1,30).adjust(2,-30))
        assertEquals(.001f,altered.position.x-p.position.x,.00001f)
        assertEquals(.012f,altered.position.y-p.position.y,.00001f)
        assertEquals(-.012f,altered.position.z-p.position.z,.00001f)
    }

    @Test fun focusedKeyboardPath() {
        start()
        val idx=app.lab.layout.indexOfFirst { it.code=="KeyJ" }
        val initial=app.lab.motionVersion
        var route=""
        var first=false
        var repeat=false
        var up=false
        var consumed=false
        ui {
            val activity=ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .firstOrNull { it.window.callback is android.view.Window.Callback }
            val cb=activity?.window?.callback
            route=activity?.javaClass?.simpleName.orEmpty()+" "+cb?.javaClass?.simpleName.orEmpty()
            val stamp=SystemClock.uptimeMillis()
            fun key(action:Int)=KeyEvent(stamp,stamp,action,KeyEvent.KEYCODE_J,0,0,1,0,0,InputDevice.SOURCE_KEYBOARD)
            val down=key(KeyEvent.ACTION_DOWN)
            cb?.dispatchKeyEvent(down)
            first=presses.held(idx,stamp) && motionVersion==initial+1
            consumed=observeHardware(down)
            repeat=presses.held(idx,stamp) && motionVersion==initial+1
            cb?.dispatchKeyEvent(key(KeyEvent.ACTION_UP))
            up=!presses.held(idx,stamp) && motionVersion==initial+2
        }
        assertTrue("Focused window "+route,first)
        assertTrue("Delivery must not double press",repeat)
        assertTrue("Release missed "+route,up)
        assertFalse(consumed)
        Log.i("SmartypeTest","Verified window key routing "+route)
    }

    @Test fun sevenDistributableImports() {
        start()
        val original=app.lab.active!!.token
        val samples=mapOf("Pikachu" to "volt","Folio" to "folio","Noel" to "noel","Aurora" to "aurora",
            "MintAfterglow" to "pastel.mint.afterglow","PlumTrio" to "plum.trio","Stardust" to "stardust")
        val dir=app.getExternalFilesDir("inbox")!!
        for ((name,id) in samples) {
            val bundled=name !in listOf("MintAfterglow","PlumTrio","Stardust")
            val preview=File.createTempFile("qa-$name-", ".skin.json",dir)
            try {
                val asset=if(bundled) app.assets.open("skins/$name.skin.json") else inst.context.assets.open("$name.skin.json")
                asset.use { input -> preview.outputStream().use { input.copyTo(it) } }
                val repo=SkinRepository(app)
                val candidate=repo.fromInbox(preview)
                assertEquals(id,candidate.entry.skin.id)
                if(!bundled && app.lab.entries.any { it.skin.id==id }) {
                    // An existing user import stays intact. Validate the source without replacing it.
                    ArtworkMaker(candidate.entry.skin,Mapping()).prepare(repo.layout)
                    continue
                }
                ui { take(preview) }
                await("sample $name") { !busy && eligible && selected?.skin?.id==id }
                assertEquals(original,app.lab.active?.token)
                assertEquals(bundled,app.lab.selected?.bundled)
                if(!bundled) {
                    ui { removeCurrent() }
                    await("remove $name") { !busy && eligible && entries.none { it.skin.id==id } }
                }
            } finally { preview.delete() }
        }
    }

    @Test fun themeAudioLoadsAndDuplicateEdgesStaySilent() {
        start()
        val original=app.lab.sound
        try {
            ui { if(!sound) soundOn(true) }
            val codec=SkinCodec(app.lab.layout) { require(it.size>32) }
            val extras=listOf("MintAfterglow","PlumTrio","Stardust").map { name ->
                val bytes=inst.context.assets.open("$name.skin.json").use { it.readBytes() }
                Entry("fixture-"+name,codec.decode(bytes))
            }
            val samples=app.lab.entries.filter { it.bundled }+extras
            assertEquals(KeySound.entries.toSet(),samples.map { it.skin.keySound }.toSet())
            for(item in samples) {
                ui { choose(item) }
                await("selected instrument "+item.skin.id) { eligible && selected===item }
                // Test each built-in explicitly. Stock must not play until the user opts in.
                ui { selectVoice(item.skin.keySound) }
                await("load "+item.skin.keySound) { eligible && selected===item && soundReady }
                if(item.skin.keySound==KeySound.TYPEWRITER) {
                    val recorded=mutableListOf<KeyCue>()
                    for(code in listOf("KeyA","KeyB","Space","Enter")) {
                        ui {
                            val now=SystemClock.uptimeMillis()
                            assertNotNull(physical(code,true,now,false) { recorded.add(it) })
                            assertNull(physical(code,true,now,false) { recorded.add(it) })
                            assertNull(physical(code,false,now+1,false) { recorded.add(it) })
                        }
                        SystemClock.sleep(116)
                    }
                    await("short carriage") { recorded.size>=7 }
                    assertEquals(7,recorded.size)
                    assertNotEquals(recorded[0].sample,recorded[1].sample)
                    assertTrue(recorded.take(2).all { it.sample.startsWith("tw_designer_key_") && it.left==.93f })
                    assertEquals(listOf("tw_space","tw_keycap_snap","tw_return_short","tw_return_slide","tw_return_stop"),
                        recorded.drop(2).map { it.sample })
                    Log.i("SmartypeTest","AUDIO voice=typewriter samples=16 accepted="+recorded.size+" silentKeyUp=4")
                    continue
                }
                val seen=mutableSetOf<String>()
                for(code in listOf("KeyA","KeyB","Space","Enter")) {
                    val t=SystemClock.uptimeMillis()
                    var on:KeyCue?=null
                    var off:KeyCue?=null
                    var duplicate:KeyCue?=null
                    ui { on=physical(code,true,t,false);duplicate=physical(code,true,t,false) }
                    assertNull(duplicate)
                    SystemClock.sleep(62)
                    ui { off=physical(code,false,SystemClock.uptimeMillis(),false) }
                    assertEquals(item.skin.keySound,checkNotNull(on).voice)
                    assertEquals(item.skin.keySound,checkNotNull(off).voice)
                    seen.add(checkNotNull(on).sample)
                    seen.add(checkNotNull(off).sample)
                    SystemClock.sleep(55)
                }
                assertEquals(if(item.skin.keySound==KeySound.STANDARD) 2 else 6,seen.size)
                Log.i("SmartypeTest","AUDIO voice="+item.skin.keySound.token+" samples="+seen.size+" accepted=8")
            }
            var muted:KeyCue?=null
            ui {
                soundOn(false)
                muted=physical("KeyM",true,SystemClock.uptimeMillis(),false)
                physical("KeyM",false,SystemClock.uptimeMillis(),false)
            }
            assertNull(muted)
            assertFalse(app.lab.soundReady)
            ui { soundOn(true) }
            await("sound restored") { soundReady }
        } finally {
            ui { if(sound!=original) soundOn(original); reload() }
            await("restore selection") { !busy && eligible }
        }
    }

    @Test fun typewriterCancelsPendingRailWhenMutedOrSwitched() {
        start()
        val original=app.lab.sound
        val taps=mutableListOf<KeyCue>()
        val writer=app.lab.entries.first { it.bundled && it.skin.id=="folio" }
        val other=app.lab.entries.first { it.bundled && it.skin.id=="aurora" }
        try {
            for(mute in listOf(true,false)) {
                ui { if(!sound)soundOn(true);choose(writer) }
                await("writer ready") { eligible && selected===writer && soundReady }
                ui {
                    taps.clear()
                    val now=SystemClock.uptimeMillis()
                    repeat(9) { physical("KeyA",true,now,false);physical("KeyA",false,now,false) }
                    physical("Enter",true,now,false) { taps.add(it) }
                    physical("Enter",false,now,false)
                    assertEquals(listOf("tw_keycap_snap","tw_return_lever"),taps.map { it.sample })
                    if(mute)soundOn(false) else choose(other)
                }
                SystemClock.sleep(380)
                ui { assertEquals(2,taps.size) }
            }
            await("switch restored") { eligible && selected===other && soundReady }
        } finally {
            ui { if(sound!=original)soundOn(original);reload() }
            await("original skin") { !busy && eligible }
        }
    }

    @Test fun repeatSpaceAndConfirm() {
        start()
        val repo=SkinRepository(app)
        val before=repo.open()
        val prefs=app.getSharedPreferences("controls",android.content.Context.MODE_PRIVATE)
        val seen=prefs.contains("seen")
        try {
            for (id in listOf("folio","noel","stock","aurora")) {
                ui { choose(entries.first { it.skin.id==id }) }
                await("switch $id") { !busy && eligible && selected?.skin?.id==id }
                ui { confirm { openSpace(false) } }
                await("confirm then navigate $id") { inStage && (stageReady || stageError!=null) }
                assertNull(app.lab.stageError)
                assertEquals(id,app.lab.active?.skin?.id)
                ui { tap("Space",350) }
                SystemClock.sleep(650)
                ui { requestClose=true }
                await("return $id") { !inStage && !stageReady && eligible && libraryResumed }
                SystemClock.sleep(450)
            }
        } finally {
            repo.apply(before.active,before.light)
            if(!seen) prefs.edit().remove("seen").commit()
            ui { reload() }
            await("restore original library") { !busy && eligible }
        }
    }

    @Test fun heldInSpace() {
        start()
        ui { choose(entries.first { it.skin.id=="aurora" }); setMode(Mode.REACTIVE) }
        await("aurora proof") { eligible }
        ui { openSpace(false) }
        await("aurora ready") { inStage && stageReady }
        SystemClock.sleep(1150)
        val indices=app.lab.layout.mapIndexedNotNull { idx,k -> if (k.code in setOf("KeyW","KeyA","KeyS","KeyD")) idx else null }
        val duration=args.getString("captureMs","500").toLong().coerceIn(500L,12000L)
        val started=SystemClock.uptimeMillis()
        fun send(action:Int) {
            var held=false
            var route="unavailable"
            ui {
                val resumed=ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                val owner=resumed.firstOrNull { it.hasWindowFocus() } ?: resumed.firstOrNull()
                val cb=owner?.window?.callback
                route=owner?.javaClass?.simpleName.orEmpty()+" "+cb?.javaClass?.simpleName.orEmpty()
                for (code in intArrayOf(KeyEvent.KEYCODE_W,KeyEvent.KEYCODE_A,KeyEvent.KEYCODE_S,KeyEvent.KEYCODE_D))
                    cb?.dispatchKeyEvent(KeyEvent(started,SystemClock.uptimeMillis(),action,code,0,0,1,0,0,InputDevice.SOURCE_KEYBOARD))
                held=indices.all { presses.held(it,SystemClock.uptimeMillis())==(action==KeyEvent.ACTION_DOWN) }
            }
            assertTrue("Stage window "+route,held)
            Log.i("SmartypeTest","Stage synthetic keys action="+action+" route="+route)
        }
        try {
            send(KeyEvent.ACTION_DOWN)
            SystemClock.sleep(duration)
            send(KeyEvent.ACTION_UP)
            SystemClock.sleep(960+duration)
            val now=SystemClock.uptimeMillis()
            assertTrue(indices.all { idx->app.lab.light.level(now,false,app.lab.presses.releasedAt(idx,now))==0f })
        } finally {
            ui { requestClose=true }
            await("return to library") { !inStage && eligible && libraryResumed }
        }
    }

    @Test fun initialPreviewDoesNotApply() {
        val repo=SkinRepository(app)
        val saved=repo.open()
        val prefs=app.getSharedPreferences("controls",android.content.Context.MODE_PRIVATE)
        val seen=prefs.contains("seen")
        val previous=prefs.getBoolean("seen",false)
        val emulator=android.os.Build.DEVICE.contains("emulator") ||
            android.os.Build.HARDWARE.startsWith("ranchu") || android.os.Build.FINGERPRINT.contains("emulator")
        val previewDemo=args.getString("freshDemo")=="yes"
        val stockOnly=saved.active.skin.id=="stock" && saved.items.all { it.bundled }
        val returnToFreshInstall=previewDemo && emulator && stockOnly
        Log.i("SmartypeTest","Fresh preview test explicit="+previewDemo+" emulator="+emulator+" originalStock="+stockOnly)
        try {
            prefs.edit().remove("seen").commit()
            start()
            ui { reload() }
            await("fresh preview") { eligible && selected?.token==saved.active.token }
            assertEquals(saved.active.token,app.lab.active?.token)
            assertEquals(saved.active.token,repo.open().active.token)
            SystemClock.sleep(args.getString("previewMs","0").toLong().coerceIn(0,15000))
        } finally {
            if(seen && !returnToFreshInstall) prefs.edit().putBoolean("seen",previous).commit()
            ui { reload() }
            await("reset preview") { eligible }
        }
    }

    @Test fun keyboardAndPreviewDocksClearTheCompleteBoard() {
        // Measured shell bounds include the hinge, the lamp plane and fully raised 3D keys.
        val bounds=BoundingBox(Vector3(0f,.005f,-.061f),Vector3(.137f,.005f,.0662f))
        val pad=BoundingBox(Vector3(0f,.0035f,.065f),Vector3(.137f,.0035f,.0615f))
        val eye=Pose(Vector3(0f,1.33f,0f),Quat.identity(),10L)
        for(yaw in listOf(-.79f,0f,.74f)) for (tilt in listOf(-.14f,0f,.32f)) {
            val q=spinY(yaw)*spinX(tilt)
            val deck=Pose(Vector3(.06f,.77f,-.36f),q,12L)
            val dock=PanelDock.keyboard(deck,bounds,eye.position)
            for(x in listOf(-.18f,.18f)) for(y in listOf(0f,.12f)) {
                val vertex=dock.position+dock.rotation.rotateVector(Vector3(x,y,0f))
                val local=Quat(-q.x,-q.y,-q.z,q.w).rotateVector(vertex-deck.position)
                assertTrue(local.y>=bounds.max.y+PanelDock.LIFT-.00001f)
                assertTrue(local.z<=bounds.min.z-PanelDock.BEYOND+.00001f)
                assertTrue(vertex.y<eye.position.y)
            }
        }
        for(degree in 0 until 360 step 15) for(tilt in listOf(.24f,.88f,1.57f)) for(scale in listOf(.85f,1.55f,1.87f)) {
            val q=spinY(Math.toRadians(degree.toDouble()).toFloat())*spinX(tilt)
            val boxes=listOf(bounds,pad)
            val dock=PanelDock.preview(eye,q,scale,boxes)
            val p=dock.panel.position-eye.position
            for(b in boxes) for(x in listOf(b.min.x,b.max.x)) for(y in listOf(b.min.y,b.max.y))
                for(z in listOf(b.min.z,b.max.z)) {
                    val v=dock.offset+q.rotateVector(Vector3(x,y,z)*scale)
                    assertTrue(v.y/(-v.z)>=-PanelDock.LOWER_SLOPE-.00001f)
                    assertTrue(p.y/(-p.z)-v.y/(-v.z)>=PanelDock.GAP_SLOPE-.00001f)
                }
        }
    }

    @Test fun dockStaysBelowTheEyeAndClearInProjectedViews() {
        // Compare rays in keyboard-local YZ. A separating plane parallel to the keyboard's
        // X axis through the eye separates the silhouettes even from an off-centre seat.
        val shell=BoundingBox(Vector3(0f,.005f,-.061f),Vector3(.137f,.007f,.068f))
        val touch=BoundingBox(Vector3(0f,.0035f,.065f),Vector3(.137f,.0035f,.0615f))
        val hinge=Vector3(.01f,.76f,-.39f)
        var gap=Float.POSITIVE_INFINITY
        var below=Float.POSITIVE_INFINITY
        var count=0
        for (height in listOf(.35f,.5f,.7f)) for(distance in listOf(.22f,.4f,.58f))
            for (side in listOf(-.16f,0f,.16f)) for(yaw in listOf(-.6f,0f,.6f))
                for(tilt in listOf(-.15f,0f,.15f)) for(fold in listOf(-.2f,0f,.2f)) {
                    val eye=hinge+Vector3(side,height,distance)
                    val q=spinY(yaw)*spinX(tilt)
                    val inv=Quat(-q.x,-q.y,-q.z,q.w)
                    val desk=Pose(hinge,q,100L)
                    val panel=PanelDock.keyboard(desk,shell,eye)
                    val localEye=inv.rotateVector(eye-hinge)
                    fun elevation(p:Vector3)=kotlin.math.atan2(p.y-localEye.y,localEye.z-p.z)
                    var highest=-Float.MAX_VALUE
                    for(box in listOf(shell,touch)) for(x in listOf(box.min.x,box.max.x))
                        for(y in listOf(box.min.y,box.max.y)) for(z in listOf(box.min.z,box.max.z)) {
                            val point=Vector3(x,y,z)
                            highest=maxOf(highest,elevation(if(box===touch) spinX(fold).rotateVector(point) else point))
                        }
                    for(x in listOf(-.174f,.174f)) for(y in listOf(0f,.084f)) {
                        // Include the expanded shelf at its measured scale, rounded outwards.
                        val corner=panel.position+panel.rotation.rotateVector(Vector3(x,y,0f))
                        gap=minOf(gap,elevation(inv.rotateVector(corner-hinge))-highest)
                        below=minOf(below,eye.y-corner.y)
                    }
                    count++
                }
        Log.i("SmartypeTest","DOCK poses="+count+" minProjectionDeg="+Math.toDegrees(gap.toDouble())+
            " minBelowEyeM="+below)
        assertEquals(729,count)
        assertTrue("Panel projected across the keys",gap>0f)
        assertTrue("Controls above the viewer",below>0f)
    }

    @Test fun lightingKeepsHeldKeysAndNewStageClearsThem() {
        start()
        ui {
            choose(entries.first { it.skin.id=="aurora" })
            setMode(Mode.REACTIVE)
            brightness(.73f)
            nextColor()
            surround=Surround.MIXED
            finish=Finish.ORIGINAL
            studio=StudioLight.ROOM
        }
        await("aurora ready") { eligible && selected?.skin?.id=="aurora" }
        val expected=app.lab.light
        val index=app.lab.layout.indexOfFirst { it.code=="KeyA" }
        try {
            ui { openSpace(false) }
            await("transparent") { inStage && stageReady && immersionReading==0 }
            for (target in listOf(Surround.LIGHT,Surround.STUDIO,Surround.FULL,Surround.MIXED)) {
                val last=checkNotNull(app.lab.response)
                ui { physical("KeyA",true,SystemClock.uptimeMillis(),false) }
                for(style in listOf(Finish.SOFT,Finish.PBR,Finish.ORIGINAL)) {
                    ui { finish=style;studio=studio.next() }
                    SystemClock.sleep(220)
                    ui {
                        assertTrue(presses.held(index,SystemClock.uptimeMillis()))
                        assertEquals(expected,light)
                        assertSame(last,response)
                    }
                }
                ui { switchSurround(target) }
                await("new stage "+target) {
                    surround==target && inStage && stageReady && !requestClose &&
                        immersionReading==target.percent && response!=null && response!==last
                }
                ui {
                    val now=SystemClock.uptimeMillis()
                    assertFalse(presses.held(index,now))
                    assertNull(presses.releasedAt(index,now))
                    assertEquals(expected,light)
                    assertEquals("aurora",selected?.skin?.id)
                    assertNull(stageError)
                    // A late release from the previous window must not create a new afterglow.
                    physical("KeyA",false,now,false)
                    assertNull(presses.releasedAt(index,now))
                }
            }
            Log.i("SmartypeTest","HELD finishChanges=12 stageTransitions=4 staleAfterglow=0")
        } finally {
            ui {
                clearInput()
                changeSurround=null
                if(inStage) requestClose=true
                openEnvironment=false
                surround=Surround.MIXED
                studio=StudioLight.ROOM
                finish=Finish.ORIGINAL
            }
            await("return to library") { !inStage && eligible && libraryResumed }
        }
    }

    @Test fun shellExpansionKeepsHingeAndKeyPitchFixed() {
        val cases=listOf(false to BoundingBox(Vector3(0f,.00325f,-.060783f),Vector3(.136576f,.00325f,.066327f)),
            true to BoundingBox(Vector3(0f,.00325f,.065163f),Vector3(.136592f,.00325f,.060976f)))
        for((pad,b) in cases) for(edge in 0..4) {
            val fit=Rim.fit(b,pad,edge)
            val mm=edge*.001f
            assertEquals(1f,fit.scale.y,1e-6f)
            assertEquals(b.min.x-mm,b.min.x*fit.scale.x+fit.shift.x,1e-6f)
            assertEquals(b.max.x+mm,b.max.x*fit.scale.x+fit.shift.x,1e-6f)
            assertEquals(b.min.z-if(pad) 0f else mm,b.min.z*fit.scale.z+fit.shift.z,1e-6f)
            assertEquals(b.max.z+if(pad) mm else 0f,b.max.z*fit.scale.z+fit.shift.z,1e-6f)
        }
        val anchor=Pose(Vector3(-.2f,1.2f,-.13f),spinX(.2f)*spinY(.3f),101L)
        for(mm in 0..4) {
            assertEquals(Registration.keyboard(anchor,false,Trim()),Registration.keyboard(anchor,false,Trim(edge=mm)))
            assertEquals(Registration.touchpad(anchor,Trim()),Registration.touchpad(anchor,Trim(edge=mm)))
        }
    }

    @Test fun openInboxAndPreviewWithoutLeavingFullSpace() {
        start()
        val repo=SkinRepository(app)
        val original=repo.open().active.token
        val file=File.createTempFile("qa-trail-", ".skin.json",app.getExternalFilesDir("inbox")!!)
        val testId="qa.trail."+System.nanoTime()
        try {
            val text=inst.context.assets.open("Stardust.skin.json").bufferedReader().use { it.readText() }
            file.writeText(text.replace("\"stardust\"","\""+testId+"\""))
            ui { choose(entries.first { it.skin.id=="volt" }) }
            await("select reference") { !busy && eligible && selected?.skin?.id=="volt" }
            ui { openSpace(false) }
            await("open preview") { stageReady && inStage }
            val session=app.lab.response
            var found=false
            ui { stageInbox { files -> found=file in files } }
            await("read inbox") { !busy && found }
            ui { importInSpace(file) { shelf=Shelf.SKINS } }
            await("preview new file") { !busy && !stageBusy && selected?.skin?.id==testId }
            assertSame(session,app.lab.response)
            assertEquals(original,app.lab.active?.token)
            assertEquals(PadEffect(TrailKind.STARS,0x57e7ff,1200),app.lab.light.trail)
            ui { previewSkin(active!!) }
            await("back to applied") { !stageBusy && !dirty }
            assertSame(session,app.lab.response)
            assertEquals(original,repo.open().active.token)
            Log.i("SmartypeTest","STAGE_INBOX previewed=true reverted=true sameSession=true")
        } finally {
            ui { if(inStage) requestClose=true }
            await("exit inbox test") { !inStage && eligible && libraryResumed }
            repo.open().items.firstOrNull { it.skin.id==testId }?.let { repo.remove(it) }
            file.delete()
            ui { reload() }
            await("library ready") { !busy && eligible }
        }
    }

    @Test fun fullSpaceSkinSwitchAndTrail() {
        start()
        val repo=SkinRepository(app)
        val saved=repo.open()
        val prefs=app.getSharedPreferences("controls",android.content.Context.MODE_PRIVATE)
        val seen=prefs.contains("seen")
        val savedMapping=app.lab.mapping
        val dwell=args.getString("panelMs","0").toLong().coerceIn(0L,8000L)
        fun shot(name:String) {
            SystemClock.sleep(if(dwell>0) 550 else 140)
            Log.i("SmartypeTest","SHELF "+name)
            if(dwell>0) SystemClock.sleep(dwell)
        }
        ui {
            choose(entries.first { it.skin.id=="aurora" })
            surround=Surround.MIXED
            studio=StudioLight.ROOM
            finish=Finish.ORIGINAL
        }
        await("ready to open") { eligible && selected?.skin?.id=="aurora" }
        try {
            ui { openSpace(false) }
            await("enter space") { stageReady && inStage && !requestClose }
            val session=checkNotNull(app.lab.response)
            fun remains() {
                ui {
                    assertTrue(stageReady && inStage && !requestClose)
                    assertNull(stageError)
                    assertSame(session,response)
                    assertNotNull(art)
                    assertFalse(padInput.capturing || padInput.hands)
                }
            }
            fun switch(id:String) {
                ui {
                    val item=entries.first { it.skin.id==id }
                    previewSkin(item)
                    assertNotNull(art)
                }
                await("swap "+id) { !stageBusy && selected?.skin?.id==id }
                remains()
            }
            ui { shelf=Shelf.SKINS }
            switch("folio")
            shot("skins")
            switch("stock")
            ui {
                assertEquals(entries.first().token,"stock")
                restoreVoice()
                assertFalse(sound)
                val now=SystemClock.uptimeMillis()
                assertNull(physical("KeyA",true,now,false))
                assertNull(physical("KeyA",false,now+1,false))
                shelf=Shelf.VOICES
                selectVoice(KeySound.CHIME)
            }
            await("in-place selection") { soundReady && voiceName=="雪铃" }
            ui {
                val now=SystemClock.uptimeMillis()
                assertEquals(KeySound.CHIME,physical("KeyA",true,now,false)?.voice)
                physical("KeyA",false,now+1,false)
                soundOn(false)
                assertFalse(soundReady)
                shelf=Shelf.SKINS
            }
            switch("volt")
            switch("noel")
            switch("aurora")
            assertEquals(saved.active.token,repo.open().active.token)
            ui { changeLayout(Mapping(true,"AI")) }
            await("mac layout") { !stageBusy && mapping==Mapping(true,"AI") }
            ui { changeLayout(savedMapping) }
            await("restore labels") { !stageBusy && mapping==savedMapping }
            await("new instrument on same Stage") { soundReady || !sound }
            if(app.lab.sound) {
                var cue:KeyCue?=null
                ui {
                    cue=physical("KeyL",true,SystemClock.uptimeMillis(),false)
                    physical("KeyL",false,SystemClock.uptimeMillis(),false)
                }
                assertEquals(KeySound.LINEAR,checkNotNull(cue).voice)
            }
            val before=app.lab.light.zone
            ui { nextZone() }
            await("change mask") { !stageBusy && light.zone!=before }
            remains()
            ui { shelf=Shelf.LIGHT;setMode(Mode.STEADY);brightness(.73f);lampColor(0xff75bf) }
            assertEquals(0xff75bf,app.lab.light.color)
            shot("lights")
            ui { shelf=Shelf.COLOR }
            shot("rgb")
            ui {
                shelf=Shelf.TRAIL
                setMode(Mode.REACTIVE)
                trail(PadEffect(TrailKind.STARS,0x57e7ff,1200))
            }
            shot("before")
            val start=SystemClock.uptimeMillis()
            ui { padInput.demo() }
            SystemClock.sleep(570L)
            Log.i("SmartypeTest","SHELF trail")
            SystemClock.sleep(3300L-(SystemClock.uptimeMillis()-start).coerceAtMost(3300L))
            shot("after")
            remains()
            ui { confirm() }
            await("apply in space") { !busy && !dirty && active?.skin?.id=="aurora" }
            assertEquals(PadEffect(TrailKind.STARS,0x57e7ff,1200),repo.open().light.trail)
            assertEquals(0xff75bf,repo.open().light.color)
            switch("folio")
            ui { previewSkin(active!!) }
            await("undo preview") { !stageBusy && !dirty && selected?.skin?.id=="aurora" }
            remains()
            Log.i("SmartypeTest","STAGE_SWITCH sameSession=true apply=ok undo=ok")
        } finally {
            ui { if(inStage) requestClose=true }
            await("restore library") { !inStage && eligible && libraryResumed }
            repo.apply(saved.active,saved.light)
            if(!seen) prefs.edit().remove("seen").commit()
            ui { reload() }
            await("restored selection") { !busy && eligible }
        }
    }

    @Test fun compareEnvironments() {
        start()
        ui {
            choose(entries.first { it.skin.id=="volt" })
            setMode(Mode.OFF)
            finish=Finish.ORIGINAL
            studio=StudioLight.ROOM
            surround=Surround.MIXED
            openEnvironment=true
        }
        await("proof") { eligible && selected?.skin?.id=="volt" }
        val delay=args.getString("comparisonMs","0").toLong().coerceIn(0L,9500L)
        val route=listOf(
            Triple(Surround.MIXED,Finish.ORIGINAL,StudioLight.ROOM),
            Triple(Surround.MIXED,Finish.PBR,StudioLight.ROOM),
            Triple(Surround.MIXED,Finish.SOFT,StudioLight.ROOM),
            Triple(Surround.MIXED,Finish.PBR,StudioLight.DIM),
            Triple(Surround.MIXED,Finish.SOFT,StudioLight.DIM),
            Triple(Surround.MIXED,Finish.ORIGINAL,StudioLight.DIM),
            Triple(Surround.MIXED,Finish.PBR,StudioLight.BRIGHT),
            Triple(Surround.MIXED,Finish.SOFT,StudioLight.BRIGHT),
            Triple(Surround.MIXED,Finish.ORIGINAL,StudioLight.BRIGHT),
            Triple(Surround.LIGHT,Finish.ORIGINAL,StudioLight.ROOM),
            Triple(Surround.STUDIO,Finish.ORIGINAL,StudioLight.ROOM),
            Triple(Surround.FULL,Finish.ORIGINAL,StudioLight.ROOM),
            Triple(Surround.FULL,Finish.PBR,StudioLight.ROOM),
            Triple(Surround.FULL,Finish.PBR,StudioLight.DIM),
            Triple(Surround.FULL,Finish.PBR,StudioLight.BRIGHT),
            Triple(Surround.MIXED,Finish.ORIGINAL,StudioLight.ROOM),
        )
        try {
            ui { openSpace(false) }
            await("initial space") { stageReady && inStage && immersionReading==0 }
            for((i,setting) in route.withIndex()) {
                val (target,material,light)=setting
                ui {
                    finish=material
                    studio=light
                    if(surround!=target) switchSurround(target)
                }
                await("switch to $target") {
                    surround==target && stageReady && inStage && !requestClose &&
                        immersionReading==target.percent && stageError==null
                }
                assertEquals("volt",app.lab.selected!!.skin.id)
                assertEquals(Mode.OFF,app.lab.light.mode)
                assertEquals(material,app.lab.finish)
                assertEquals(light,app.lab.studio)
                SystemClock.sleep(if(delay>0) 1350 else 480)
                Log.i("SmartypeTest","COMPARE $i $target $material $light actual="+app.lab.immersionReading)
                if(i<route.lastIndex && delay>0) SystemClock.sleep(delay)
            }
        } finally {
            ui {
                changeSurround=null
                if(inStage) requestClose=true
                studio=StudioLight.ROOM
                finish=Finish.ORIGINAL
                surround=Surround.MIXED
                openEnvironment=false
            }
            await("return after environmental comparison") { !inStage && eligible && libraryResumed }
        }
    }

    @Test fun inspectSdkMeshesAndIdleWrites() {
        start()
        ui { choose(entries.first { it.skin.id=="aurora" }) }
        await("aurora proof") { eligible && selected?.skin?.id=="aurora" }
        ui { openSpace(false) }
        await("preview renderer") { inStage && stageReady }
        try {
            // Use isolated handles on the main thread. No user input, renderer internals or live scene edits.
            val geo=CapGeometry(app.lab.layout,app.lab.selected!!.skin,UvFrame(0f,1f,1f))
            val a=geo.keys.indexOfFirst { it.code=="KeyA" }
            val wide=geo.keys.indexOfFirst { it.code=="Space" }
            val state=Presses(78)
            val light=app.lab.light.copy(mode=Mode.REACTIVE,brightness=1f,decayMs=760)
            ui {
                val plate=MeshResource.createPlane(Template.padArtWidth,Template.padArtDepth(selected!!.skin),.003f).use { it.getTriangleCount() }
                val sphere=MeshResource.createSphere(4f).use { it.getTriangleCount() }
                val wall=MeshResource.createWithMeshModel(geo.skirt,name="WallProof").use { it.getTriangleCount() }
                Log.i("SmartypeTest","MESH palmPrint="+plate+" sky="+sphere+" singleWall="+wall)
                assertTrue(plate>0)
                assertTrue(sphere>0)
                assertEquals(32,wall)
                val glow=Entity().apply { enabled=false }
                try {
                    geo.bodies.mesh().use { bodies ->
                        geo.lights.mesh().use { lights ->
                            val instances=geo.keys.indices.filter { geo.common[it] }.map {
                                MeshInstancesResource.Instance(geo.keys[it].code,geo.instance(it,0f))
                            }
                            MeshInstancesResource.create("ProofWalls",instances).use { skirts ->
                                assertEquals(55,skirts.count)
                                // These logical ticks share one instrumentation callback. Submit each real
                                // SDK stream only once and use a controlled accept/reject function thereafter.
                                var rejectLamp=false
                                val written=mutableSetOf<BatchData>()
                                val batch=CapBatch(geo,bodies,lights,glow,skirts) { data,mesh ->
                                    if(data.light && rejectLamp) false else !written.add(data) || data.submit(mesh)
                                }
                                batch.update(.06f,1000,light,state,1)
                                repeat(90) { batch.update(.016f,1001L+it,light,state,1) }
                                assertEquals(90,batch.idleFrames)
                                assertEquals(0,batch.bodyWrites)
                                assertEquals(0,batch.lightWrites)
                                state.down(a,true,1120)
                                state.tap(wide,1120,180)
                                batch.update(.06f,1121,light,state,2)
                                assertEquals(2,batch.activeCount)
                                assertEquals(1,batch.changedInstances)
                                assertTrue(glow.enabled)
                                batch.update(.06f,1240,light,state,2)
                                assertEquals(1,batch.bodyWrites)
                                assertEquals(1,batch.lightWrites)
                                batch.update(.06f,1301,light,state,2)
                                assertEquals(2,batch.bodyWrites)
                                batch.update(.06f,2140,light,state,2)
                                assertEquals(1,batch.activeCount)
                                state.down(a,false,2200)
                                batch.update(.06f,2200,light,state,3)
                                batch.update(.06f,2960,light,state,3)
                                assertEquals(0,batch.activeCount)
                                assertEquals(2,batch.changedInstances)
                                assertFalse(glow.enabled)
                                assertEquals(2,written.size)
                                batch.reset()
                                rejectLamp=true
                                state.down(a,true,3000)
                                assertFalse(batch.update(.06f,3001,light,state,4))
                                assertEquals(1,batch.deferredFrames)
                                assertFalse(glow.enabled)
                                rejectLamp=false
                                assertTrue(batch.update(.06f,3020,light,state,4))
                                assertTrue(glow.enabled)
                                state.clear()
                                batch.reset()
                                assertFalse(glow.enabled)
                                val breathe=light.copy(mode=Mode.BREATHE)
                                batch.update(.06f,3100,breathe,state,5)
                                val writes=batch.lightWrites
                                repeat(120) { batch.update(.016f,3120L+it*16,breathe,state,5) }
                                assertEquals(writes,batch.lightWrites)
                                assertEquals(78,batch.activeCount)
                                Log.i("SmartypeTest","BATCH idle=90 startupWrites=0 heldWrites=0 retry=passed breatheExtraWrites=0")
                            }
                        }
                    }
                } finally { glow.destroy() }
            }
        } finally {
            ui { requestClose=true }
            await("return from SDK resource test") { !inStage && eligible && libraryResumed }
        }
    }

    @Test fun atlasAndBatchBudget() {
        val repo=SkinRepository(app)
        val entries=repo.open().items
        for(item in entries.filter { it.bundled }) {
            val skin=item.skin
            val art=ArtworkMaker(skin,Mapping()).prepare(repo.layout)
            val palette=shellPalette(skin)
            val textures=listOf(art.albedo,art.mask,art.palm,palette)
            try {
                assertEquals(1536,art.albedo.width)
                assertEquals(720,art.albedo.height)
                assertEquals(1024,art.mask.width)
                assertEquals(480,art.mask.height)
                assertTrue(textures.sumOf { it.byteCount }<8*1024*1024)
                val geo=CapGeometry(repo.layout,skin,UvFrame(0f,1f,1f))
                val round=skin.profile=="typewriter"
                assertEquals(if(skin.hardwareShape) .00052f else .001f,geo.maxTravel)
                val walls=geo.common.count { it }
                assertEquals(55,walls)
                val sum=geo.bodies.triangles+geo.skirt.triangleIndices.size/3*walls
                assertEquals(if(round) 9360 else 6240,sum)
                assertEquals(if(round) 1872 else 1248,geo.lights.triangles)
                assertTrue(geo.bodies.vertexCount<65536 && geo.lights.vertexCount<65536)
                assertTrue(geo.tops.zip(repo.layout).all { (top,key) ->
                    top.x==key.x && top.z==key.z &&
                        kotlin.math.abs(top.y-key.y-(if(skin.hardwareShape) .00006f else .002f))<.000001f
                })
                Log.i("SmartypeTest","BUDGET "+skin.id+" totalBytes="+textures.sumOf { it.byteCount }+
                    " caps="+sum+" lamp="+geo.lights.triangles+" instanced="+walls)
            } finally { textures.forEach(Bitmap::recycle) }
        }
    }

    @Test fun blackcatStage() {
        start()
        val repo=SkinRepository(app)
        val initial=repo.open().active.token
        val data=inst.context.assets.open("blackcat.skin.json").use { it.readBytes() }
        val file=repo.inboxFiles().firstOrNull {
            it.name.startsWith("blackcat-") && it.length()==data.size.toLong() && it.readBytes().contentEquals(data)
        }
        val entry=file?.let { repo.fromInbox(it).entry } ?:
            Entry("demo-blackcat",SkinCodec(app.lab.layout) { require(it.size>32) }.decode(data))
        val hold=args.getString("holdMs","0").toLong().coerceIn(0,12000)
        try {
            ui { choose(entry) }
            await("blackcat") { eligible && selected?.skin?.id=="blackcat.ink" && soundReady }
            ui {
                surround=Surround.FULL
                finish=Finish.ORIGINAL
                reopenView=DeskBookmark(0f,1.04f,1.85f,Trim(),Trim(),null)
                openSpace(false)
            }
            await("cat stage") { stageReady && inStage && soundReady && !tracked }
            val cues=mutableSetOf<Int>()
            for(code in listOf("KeyT","Enter","Space")) {
                ui {
                    val cue=physical(code,true,SystemClock.uptimeMillis(),false)
                    cues.add(checkNotNull(cue?.clipIndex))
                }
                SystemClock.sleep(180)
                if(code=="Space") {
                    Log.i("SmartypeTest","CAT_READY inbox=${file!=null} distinctClips=${cues.size}")
                    repeat((hold/1500).toInt()+1) {
                        ui { padInput.demo() }
                        SystemClock.sleep(1500)
                    }
                }
                ui { assertNull(physical(code,false,SystemClock.uptimeMillis(),false)) }
                SystemClock.sleep(680)
            }
            assertEquals(3,cues.size)
            SystemClock.sleep(500)
            ui {
                assertNull(stageError)
                assertTrue(stageReady && inStage && !padInput.hands && !padInput.capturing)
                assertEquals(entry.skin.backlight,light)
            }
        } finally {
            ui { if (inStage) requestClose=true }
            await("exit cat") { !inStage && eligible && libraryResumed }
            ui { choose(checkNotNull(active)) }
            assertEquals(initial,repo.open().active.token)
        }
    }

    @Test fun spacePreview() {
        start()
        val name=args.getString("skin","volt")
        ui { choose(entries.first { it.skin.id==name }) }
        await("proof") { eligible && selected?.skin?.id==name }
        ui {
            args.getString("light")?.let { setMode(Mode.valueOf(it)) }
            finish=Finish.valueOf(args.getString("finish","ORIGINAL"))
            studio=StudioLight.valueOf(args.getString("studio","ROOM"))
            surround=Surround.valueOf(args.getString("surround","MIXED"))
            openEnvironment=args.getString("controls")=="environment"
        }
        val dwell=args.getString("dwell","0").toLong().coerceIn(0L,90000L)
        ui { openSpace(false) }
        await("enter Stage") { inStage }
        await("build Stage") { stageReady || stageError!=null }
        assertNull(app.lab.stageError)
        Log.i("SmartypeTest","SPACE_READY "+name)
        ui { playDemo() }
        SystemClock.sleep(2400+dwell)
        ui { requestClose=true }
        await("return Shared") { !inStage && eligible && libraryResumed }
        Log.i("SmartypeTest","SPACE_RETURNED "+name)
        SystemClock.sleep(900)
    }
}
