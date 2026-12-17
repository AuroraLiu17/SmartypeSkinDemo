package com.smartype.skinlab.render

import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.*
import com.pico.spatial.sense.keyboard.*
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.hmd.HMDTrackingData
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import kotlinx.coroutines.*
import java.util.UUID
import kotlin.math.*

internal data class Pose(val position: Vector3,val rotation: Quat,val nanos: Long)
internal data class Anchors(val id: UUID,val keyboard: Pose,val pad: Pose?)

internal class HeadReference : AutoCloseable {
    private val provider=HMDTrackingProvider()
    @Volatile var latest: Pose? = null
        private set
    private var listening=false
    private val listener=object: DataProvider.DataListener<HMDTrackingData> {
        override fun onProvideData(data: HMDTrackingData) {
            val p=data.hmdPose.position
            val q=data.hmdPose.rotation
            if (!p.isFinite() || !q.isFinite() || q.length()<.01f) return
            val f=q.normalize().rotateVector(Vector3(0f,0f,-1f))
            if (f.x*f.x+f.z*f.z<.001f) return
            val yaw=atan2(-f.x,-f.z)/2
            latest=Pose(Vector3(p.x,p.y,p.z),Quat(0f,sin(yaw),0f,cos(yaw)),System.nanoTime())
        }
    }
    fun begin() {
        if(listening) return
        provider.addListener(listener)
        listening=true
        provider.start()
    }
    override fun close() {
        if (listening) {
            provider.removeListener(listener)
            provider.stop()
            listening=false
        }
        latest=null
    }
}

/** Copy public pose samples only. A generation prevents late SDK callbacks reviving a closed scene. */
internal class KeyboardAnchors(private val scope: CoroutineScope) : AutoCloseable {
    private val manager=PICOKeyboardTrackingManager
    private val keyboards=linkedMapOf<UUID,Pose>()
    private val pads=linkedMapOf<UUID,Pose>()
    private var selected: UUID?=null
    private var currentPad: UUID?=null
    private var subscription: Cancellable?=null
    private var discovery: Job?=null
    @Volatile private var generation=0L
    @Volatile var failed=false
        private set

    fun begin() {
        if(subscription!=null) return
        failed=false
        val session=++generation
        subscription=manager.subscribeAnchorUpdate(object : AnchorUpdateSubscriber<PICOKeyboardAnchor> {
            override fun onUpdate(update: AnchorUpdate<PICOKeyboardAnchor>) {
                if (generation!=session) return
                when (update.event) {
                    AnchorUpdate.Event.REMOVED -> remove(session,update.anchor.anchorUUID)
                    AnchorUpdate.Event.ADDED,AnchorUpdate.Event.LOADED,AnchorUpdate.Event.UPDATED ->
                        record(session,update.anchor)
                    else -> Unit
                }
            }
        })
        manager.start()
        discovery=scope.launch {
            while(isActive && generation==session) {
                if (manager.state==TrackingState.RUNNING && pair()?.pad==null) {
                    try {
                        val started=System.nanoTime()
                        withTimeoutOrNull(1600) { manager.loadAllAnchors() }?.forEach { record(session,it,started) }
                    } catch (stop: CancellationException) { throw stop }
                    catch (_: SecurityException) { failed=true;break }
                    catch (_: IllegalStateException) { /* service changed state during the snapshot */ }
                    catch (_: Exception) { failed=true;break }
                }
                delay(900)
            }
        }
    }
    @Synchronized private fun remove(session: Long,id: UUID) {
        if(session!=generation) return
        keyboards.remove(id)
        pads.remove(id)
    }

    private fun record(session: Long,anchor: PICOKeyboardAnchor,snapshotAt: Long?=null) {
        if (session!=generation) return
        val id=anchor.anchorUUID
        val target=when(anchor.category) {
            PICOKeyboardCategory.KEYBOARD -> keyboards
            PICOKeyboardCategory.TOUCHPAD -> pads
            else -> return
        }
        val t=if (anchor.isReady && anchor.isTracking) anchor.transform else null
        val p=t?.position
        val q=t?.quaternion
        val sample=if (p!=null && q!=null && p.isFinite() && q.isFinite() && q.length()>.01f)
            Pose(Vector3(p.x,p.y,p.z),Quat(q.x,q.y,q.z,q.w).normalize(),System.nanoTime()) else null
        synchronized(this) {
            if (generation!=session) return
            if (snapshotAt!=null && (target[id]?.nanos ?: 0L)>snapshotAt) return
            if (sample==null) target.remove(id) else target[id]=sample
        }
    }
    @Synchronized fun pair(): Anchors? {
        if (subscription==null || failed || manager.state!=TrackingState.RUNNING) return null
        val now=System.nanoTime()
        fun fresh(p: Pose) = now-p.nanos in 0L..2_500_000_000L
        val id=selected?.takeIf { keyboards[it]?.let(::fresh)==true } ?:
            keyboards.entries.filter { fresh(it.value) }.maxByOrNull { it.value.nanos }?.key ?: return null
        if(id!=selected) { currentPad=null;selected=id }
        val deck=keyboards.getValue(id)
        fun near(p: Pose) = fresh(p) && (p.position-deck.position).length() in .035f.. .19f
        val pad=currentPad?.takeIf { pads[it]?.let(::near)==true } ?:
            pads.entries.filter { near(it.value) }.minByOrNull { (it.value.position-deck.position).length() }?.key
        currentPad=pad
        return Anchors(id,deck,pad?.let { pads[it] })
    }
    override fun close() {
        generation++
        discovery?.cancel()
        discovery=null
        val active=subscription
        subscription=null
        active?.cancel()
        synchronized(this) { keyboards.clear();pads.clear();selected=null;currentPad=null }
        if(active!=null) manager.stop()
    }
}
