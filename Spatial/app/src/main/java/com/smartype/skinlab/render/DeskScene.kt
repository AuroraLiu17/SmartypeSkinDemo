package com.smartype.skinlab.render

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.*
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.ui.lab.LabViewModel
import kotlinx.coroutines.*
import java.util.UUID
import kotlin.math.*

internal val Entity.pose: TransformComponent
    get() = components[TransformComponent::class.java] ?: TransformComponent().also { components.set(it) }
private fun Entity.group(name: String) = Entity().also { it.setName(name); addChild(it) }
private fun Entity.visible(show: Boolean) { if(enabled!=show) enabled=show }

/** Only values, never live entities, cross an explicit switch to another Stage. */
internal data class DeskBookmark(
    val turn:Float, val tilt:Float, val zoom:Float, val deck:Trim, val palm:Trim, val anchorId:UUID?
)

/** All SDK handles belong to this one Stage and are created/assigned on its main thread. */
internal class DeskScene(
    private val lab:LabViewModel, scope:CoroutineScope, private val preset:Surround
) : AutoCloseable {
    val root = Entity().apply { setName("Smartype") }
    var presenting=false
    private val deck=root.group("KeyboardAnchor").apply { enabled=false }
    private val palm=root.group("TouchpadAnchor").apply { enabled=false }
    private val resources=mutableListOf<Resource>()
    private val deckShell=deck.group("KeyboardShell")
    private val padShell=palm.group("TouchpadShell")
    private val targets=mutableListOf<Entity>()
    private lateinit var deckOriginal:BoundingBox
    private lateinit var padOriginal:BoundingBox
    private lateinit var plate:Entity
    private lateinit var pad:Entity
    private lateinit var studio:Studio
    private var current:SkinLayer?=null
    private val batch get()=current?.batch
    private var resizeRim=true
    private val sparks=PadOverlay(lab.padInput)
    private var switches=0
    private var deckBounds:BoundingBox?=null
    private var padBounds:BoundingBox?=null
    private var panelWidth=0f
    private var resizePanel=false
    private var dock:Pose?=null
    private val head=HeadReference()
    private val anchors=KeyboardAnchors(scope)
    private val tracking=lab.tracked
    private var toolbar: Entity?=null
    private var origin: Pose?=null
    private var started=0L
    private var recenter=true
    private var poseDirty=true
    private var closed=false
    private var resumed=false
    private val view=lab.reopenView.also { lab.reopenView=null }
    private var anchorId: UUID?=view?.anchorId
    private var flip: Boolean?=null
    private var turn=view?.turn ?: 0f
    private var tilt=view?.tilt ?: 0.88f
    private var magnification=view?.zoom ?: 1.55f
    private var previousTracking=false
    private var trackedPad by mutableStateOf(false)
    val hasPad get()=trackedPad && lab.trackingAvailable
    private val sample=ResponseSample()
    private var trackingError=false
    private var lastDeck: Pose?=null
    private var lastPalm: Pose?=null
    var bare by mutableStateOf(false)
        private set
    var deckTrim by mutableStateOf(view?.deck ?: Trim())
        private set
    var padTrim by mutableStateOf(view?.palm ?: Trim())
        private set
    var status by mutableStateOf("正在准备键盘…")
        private set
    var ready by mutableStateOf(false)
        private set

    private fun <T:Resource> keep(asset: T): T = asset.also { it.toGlobal(); resources.add(it) }
    private fun movePreservingPose(node: Entity,owner: Entity) {
        val p=owner.convertPositionFrom(Vector3.ZERO,node)
        val q=owner.convertRotationFrom(Quat.identity(),node)
        val s=owner.convertScaleFrom(Vector3(1f,1f,1f),node)
        check(node.removeFromParent())
        owner.addChild(node)
        node.pose.apply { position=p;quaternion=q;scaleVector=s }
    }

    suspend fun initialize(content: SpatialViewContent,controls: Entity) {
        content.addEntity(root)
        toolbar=controls
        controls.enabled=false
        root.addChild(controls)
        val selected=checkNotNull(lab.selected).skin.copy(backlight=lab.light)
        val art=checkNotNull(lab.art)
        val glb=Entity.loadSuspend("asset://keyboard-cn.glb")
        if (closed) { glb.destroy(); throw CancellationException("Stage ended") }
        deckShell.addChild(glb)
        val nodes=mutableMapOf<String,Entity>()
        fun index(e: Entity) { nodes.putIfAbsent(e.getName(),e);e.getChildren().forEach(::index) }
        index(glb)
        plate=requireNotNull(nodes["JP_Geo"]) { "缺少键盘底座" }
        pad=requireNotNull(nodes["CK_Geo"]) { "缺少触控板" }
        val bounds=glb.getVisualBounds(root)
        Log.i("Smartype","GLB bounds size="+bounds.size+" min="+bounds.min+" max="+bounds.max)
        check(!bounds.isEmpty() && bounds.size.x in 0.270f..0.276f && bounds.size.z in 0.250f..0.256f) {
            "模型单位不匹配"
        }
        // The build packs JP + RJ and both CK submeshes. JM is replaced by the two cap batches.
        movePreservingPose(pad,padShell)
        deckOriginal=deckShell.getVisualBounds(deck)
        padOriginal=padShell.getVisualBounds(palm)
        studio=Studio(root,deck,resources,preset)
        val uv=MeshResource.createPlane(1f,1f).use { reference ->
            val pos=reference.getPositions()
            val tex=checkNotNull(reference.getUv0())
            val indices=0 until pos.size/3
            UvFrame(tex[indices.minBy { pos[it*3] }*2],tex[indices.maxBy { pos[it*3+1] }*2+1],
                reference.getTangents()?.getOrNull(3) ?: 1f)
        }
        val geo=withContext(Dispatchers.Default) { CapGeometry(lab.layout,selected,uv) }
        if (closed) throw CancellationException()
        current=SkinLayer(lab).also { layer ->
            try {
                layer.build(studio,selected,art,geo)
                layer.attach(deck,palm,plate,pad)
            } catch(failure:Exception) { layer.close();throw failure }
        }
        // Invisible per-key hit targets retain independent semantics. No extra models or materials.
        if(!tracking) {
            val physics=keep(PhysicsMaterialResource())
            val shapes=lab.layout.map { it.width to it.depth }.distinct().associateWith { (width,depth) ->
                keep(ShapeResource.createBox(Vector3(width,0.002f,depth)))
            }
            for (i in lab.layout.indices) {
                val k=lab.layout[i]
                if (i > 0 && i % 16 == 0) delay(5)
                if(closed) throw CancellationException()
                val entity=deck.group("Cap."+k.code)
                targets.add(entity)
                entity.pose.position=geo.tops[i]
                val shape=shapes.getValue(Pair(k.width,k.depth))
                entity.components.set(CollisionComponent(listOf(shape),physics))
                entity.components.set(InteractableComponent())
                bindKey(content,entity,k,lab.mapping,::press)
            }
        }
        val deckBox=deck.getVisualBounds(deck)
        val palmBox=palm.getVisualBounds(palm)
        check(deckBox.size.x in 0.269f..0.277f && palmBox.size.x in 0.269f..0.277f) { "独立锚点比例异常" }
        deckBounds=deckBox
        padBounds=palmBox
        lab.stageStarted(uv)
        lab.response=sample
        ready=true
        poseDirty=true
        status=if(tracking) "等待官方键盘进入视野" else "空间预览"
        if(tracking) coverRim()
        val count=geo.common.count { it }
        val triangles=geo.bodies.triangles+geo.skirt.triangleIndices.size/3*count
        Log.i("Smartype","Ready 78 caps • deck="+deckBox.size+" palm="+palmBox.size+" tracking="+tracking+
            " skin="+selected.id+" UV="+uv+" caps="+triangles+" instances="+count+
            " lights="+geo.lights.triangles+" surfaceVerts="+geo.bodies.vertexCount+" lampVerts="+geo.lights.vertexCount)
    }

    private fun coverRim() {
        if(!tracking || !resizeRim) return
        fun apply(shell:Entity,box:BoundingBox,isPad:Boolean,edge:Int) {
            val fit=Rim.fit(box,isPad,edge)
            shell.pose.apply { scaleVector=fit.scale;position=fit.shift }
        }
        apply(deckShell,deckOriginal,false,deckTrim.edge)
        apply(padShell,padOriginal,true,padTrim.edge)
        deckBounds=deck.getVisualBounds(deck)
        padBounds=palm.getVisualBounds(palm)
        resizeRim=false
        lastDeck=null
        Log.i("Smartype","Rim deckMm="+deckTrim.edge+" padMm="+padTrim.edge+
            " deckWidthMm="+deckBounds!!.size.x*1000+" padWidthMm="+padBounds!!.size.x*1000)
    }

    private fun swap(now:Long) {
        val next=lab.preparedSkin() ?: return
        val before=current ?: return lab.rejectSkin()
        val layer=SkinLayer(lab)
        val geom=next.geometry
        try {
            layer.build(studio,next.entry.skin,next.artwork,geom)
            layer.attach(deck,palm,plate,pad)
        } catch(e:Exception) {
            before.style.sync(now,force=true)
            layer.close()
            lab.rejectSkin()
            Log.w("Smartype","Could not switch skin",e)
            return
        }
        val updateNames=lab.mapping!=next.mapping
        for((i,target) in targets.withIndex()) {
            target.pose.position=geom.tops[i]
            if(updateNames) updateKeyLabel(target,lab.layout[i],next.mapping)
        }
        toolbar?.components?.get(AccessibilityComponent::class.java)?.value=next.entry.skin.name
        lab.acceptSkin(next)
        current=layer
        before.close()
        bare=false
        sparks.clear()
        deckBounds=deck.getVisualBounds(deck)
        padBounds=palm.getVisualBounds(palm)
        lastDeck=null
        poseDirty=true
        switches++
        Log.i("Smartype","Stage skin switched count="+switches+" tracking="+tracking+
            " shape="+next.entry.skin.profile+" keys="+geom.tops.size+" targets="+targets.size)
    }

    fun demoTrail() { sparks.demo() }

    fun resume(permission: Boolean) {
        if(closed || resumed) return
        resumed=true
        started=SystemClock.uptimeMillis()
        runCatching { head.begin() }.onFailure { Log.w("Smartype","HMD unavailable",it) }
        if(tracking) {
            trackingError=!permission
            if(permission) try { anchors.begin() } catch (e: Exception) {
                trackingError=true
                Log.w("Smartype","Keyboard tracking unavailable",e)
            }
        }
    }

    fun pause() {
        resumed=false
        if(closed) return
        sparks.pause()
        anchors.close()
        head.close()
        lab.clearInput()
        lab.trackingAvailable=false
        deck.visible(false)
        palm.visible(false)
        previousTracking=false
        lastDeck=null
        lastPalm=null
        recenter=true
        poseDirty=true
        flip=null
        clearTravel()
    }

    fun fail(e: Exception) {
        presenting=true
        recenter=true
        status="模型加载失败，可返回皮肤库"
        Log.e("Smartype","Scene not ready",e)
    }

    fun press(code: String): Boolean {
        if (!ready || closed || tracking || !resumed || !deck.enabled) return false
        lab.tap(code)
        return true
    }
    fun target(entity: Entity?) {
        val name=entity?.getName() ?: return
        if (name.startsWith("Cap.")) press(name.substringAfter('.'))
    }
    fun reset() {
        clearTrim()
        bare=false
        recenter=true
        turn=0f; tilt=0.88f; magnification=1.55f
        poseDirty=true
    }
    fun compare() {
        bare=!bare
        sparks.clear()
        lab.clearInput()
        clearTravel()
    }
    fun shift(padOnly:Boolean, axis:Int, step:Int) {
        if(axis==3) resizeRim=true
        if (padOnly) {
            padTrim=padTrim.adjust(axis,step)
            lastPalm=null
        } else {
            deckTrim=deckTrim.adjust(axis,step)
            lastDeck=null
        }
    }
    private fun clearTrim() {
        resizeRim=true
        deckTrim=Trim();padTrim=Trim()
        lastDeck=null;lastPalm=null
    }
    fun overhead() { turn=0f;tilt=PI.toFloat()/2;poseDirty=true }
    fun rotate(radians: Float) { turn+=radians;poseDirty=true }
    fun zoom(factor: Float) { magnification=(magnification*factor).coerceIn(0.85f,1.87f);poseDirty=true }
    fun drag(dx: Float,dy: Float) {
        if (!tracking) { turn+=dx*0.004f;tilt=(tilt+dy*0.004f).coerceIn(0.24f,1.57f);poseDirty=true }
    }

    fun rememberView()=DeskBookmark(turn,tilt,magnification,deckTrim,padTrim,anchorId)

    fun panelChanged(width:Float,height:Float) {
        // Attachment panels on some ROMs have empty visual bounds. Use the SDK's physical
        // conversion on the measured Compose content, keeping its bottom pivot fixed.
        if(width in 0.05f..2f && height>0f) {
            panelWidth=width
            resizePanel=true
            Log.i("Smartype","Attachment size m="+width+" x "+height+" bottom-centre")
        }
    }
    private fun movePanel(pose:Pose) {
        val panel=toolbar ?: return
        val width=if(tracking) 0.347f else 0.456f
        val scale=if(panelWidth>0f) width/panelWidth else if(tracking) 0.67f else 0.88f
        place(panel,pose.position,pose.rotation,scale)
        panel.visible(true)
        dock=pose
    }

    fun frame(dt: Float) {
        if (closed || !resumed || !presenting) return
        val now=SystemClock.uptimeMillis()
        if (recenter) {
            val sample=head.latest?.takeIf { java.lang.System.nanoTime()-it.nanos in 0L..500_000_000L }
            if(sample==null && now-started<1200) return
            val eye=sample ?: origin ?: Pose(Vector3(0f,1.2f,0f),Quat.identity(),0L)
            origin=eye
            if(::studio.isInitialized) studio.center(root,eye.position)
            // A reachable fallback while waiting for tracking or if loading fails.
            if(!ready || tracking) movePanel(Pose(eye.position+eye.rotation.rotateVector(Vector3(0f,-0.185f,-0.82f)),eye.rotation,eye.nanos))
            recenter=false
            poseDirty=true
        }
        if(resizePanel) {
            dock?.let(::movePanel)
            resizePanel=false
        }
        if(!ready) return
        swap(now)
        current?.style?.sync(now)
        if (tracking) {
            if(!follow()) { sparks.clear();return }
        } else if(poseDirty) {
            val eye=origin ?: return
            val rotation=spinY(turn)*spinX(tilt)
            val placement=PanelDock.preview(eye,rotation,magnification,listOfNotNull(deckBounds,padBounds))
            val p=eye.position+eye.rotation.rotateVector(placement.offset)
            val q=eye.rotation*rotation
            place(deck,p,q,magnification)
            place(palm,p,q,magnification)
            deck.visible(true)
            palm.visible(true)
            movePanel(placement.panel)
            poseDirty=false
            Log.i("Smartype","Preview placed • size="+deck.getVisualBounds(root,enabledOnly=true).size+
                " scale="+magnification+" tilt="+tilt+" gapSlope="+PanelDock.GAP_SLOPE)
        }
        sparks.frame(now,palm,lab.light,tracking,lab.selected?.skin?.id.orEmpty())
        batch?.let {
            val accepted=it.update(dt,now,lab.light,lab.presses,lab.motionVersion)
            val submitted=SystemClock.uptimeMillis()
            if(accepted) sample.submitted(submitted,it.activeCount)
            sample.endBurst(submitted)?.let { report -> Log.i("Smartype",report) }
        }
    }

    private fun clearTravel() { batch?.reset() }

    private fun place(entity: Entity,position: Vector3,rotation: Quat,scale: Float) {
        entity.pose.apply {
            this.position=root.convertPositionFrom(position,null)
            quaternion=root.convertRotationFrom(rotation,null)
            scaleVector=Vector3(scale,scale,scale)
        }
    }

    private fun follow(): Boolean {
        val pair=if(trackingError) null else anchors.pair()
        if (pair==null) {
            status=when {
                trackingError || anchors.failed -> "空间数据不可用，请返回检查权限"
                anchorId!=null -> "已失追，皮肤已隐藏"
                else -> "等待官方键盘进入视野"
            }
            if(previousTracking) {
                Log.i("Smartype","Anchor lost • skin hidden")
                deck.visible(false);palm.visible(false)
                lab.trackingAvailable=false
                lab.clearInput();clearTravel()
                previousTracking=false;lastDeck=null;lastPalm=null
            }
            return false
        }
        if (anchorId!=pair.id) {
            if (anchorId!=null) clearTrim()
            anchorId=pair.id
            flip=null
            lab.clearInput()
            clearTravel()
        }
        coverRim()
        val keyboard=pair.keyboard
        val pad=pair.pad
        if (pad!=null && flip==null) {
            flip=Registration.reversed(keyboard,pad)
            if (flip!=null) lastDeck=null
        }
        if (lastDeck!==keyboard) {
            val pose=Registration.keyboard(keyboard,flip==true,deckTrim)
            place(deck,pose.position,pose.rotation,1f)
            val viewer=head.latest ?: origin
            if(viewer!=null) movePanel(PanelDock.keyboard(pose,checkNotNull(deckBounds),viewer.position))
            lastDeck=keyboard
        }
        if (pad!=null && lastPalm!==pad) {
            val pose=Registration.touchpad(pad,padTrim)
            place(palm,pose.position,pose.rotation,1f)
        }
        lastPalm=pad
        deck.visible(!bare)
        palm.visible(!bare && pad!=null)
        if(!previousTracking || trackedPad!=(pad!=null)) {
            trackedPad=pad!=null
            Log.i("Smartype","Anchor active • touchpad="+trackedPad+" dock=keyboard liftMm=18 gapMm=22")
        }
        previousTracking=true
        lab.trackingAvailable=!bare
        status=when {
            bare -> "已隐藏皮肤，对照实物"
            pad!=null -> "键盘与触控板已追踪"
            else -> "键盘已追踪，等待触控板"
        }
        return !bare
    }

    override fun close() {
        if(closed) return
        sample.endBurst(SystemClock.uptimeMillis(),force=true)?.let { Log.i("Smartype",it) }
        if(lab.response===sample) lab.response=null
        pause()
        closed=true
        batch?.let { Log.i("Smartype","Batch writes • body="+it.bodyWrites+" mask="+it.lightWrites+
            " movedInstances="+it.changedInstances+" idleFrames="+it.idleFrames+" deferred="+it.deferredFrames) }
        lab.stageEnded()
        sparks.close()
        current?.close()
        current=null
        targets.clear()
        root.destroy()
        resources.asReversed().forEach { it.close() }
        resources.clear()
    }
    companion object { const val LEVELS=255 }
}
