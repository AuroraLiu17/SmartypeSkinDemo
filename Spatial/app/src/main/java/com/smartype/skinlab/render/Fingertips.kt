package com.smartype.skinlab.render

import android.os.SystemClock
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.hand.*
import com.smartype.skinlab.domain.model.*
import kotlin.math.abs

/** The provider publishes world poses. Only the ECS thread converts a fresh sample
 * into pad-local coordinates. Never retain frames on disk or log joint positions. */
internal class Fingertips:AutoCloseable {
    private class Frame(val data:HandTrackingData,val at:Long)
    @Volatile private var latest:Frame?=null
    @Volatile private var active=false
    private val provider=HandTrackingProvider()
    private val listener=object:DataProvider.DataListener<HandTrackingData> {
        override fun onProvideData(data:HandTrackingData) {
            if(active) latest=Frame(data,SystemClock.uptimeMillis())
        }
    }
    private val tips=arrayOf(HandJoint.Index.INDEX_TIP,HandJoint.Index.MIDDLE_TIP,
        HandJoint.Index.RING_TIP,HandJoint.Index.LITTLE_TIP,HandJoint.Index.THUMB_TIP)
    private var last=-1
    val available get()=provider.state==DataProvider.State.STARTED

    fun start() {
        active=true
        provider.addListener(listener)
        provider.start()
    }
    fun sample(palm:Entity,now:Long):Contact? {
        val frame=latest
        if(!available || frame==null || now-frame.at !in -3L..110L) { last=-1;return null }
        var best:Contact?=null
        var score=Float.MAX_VALUE
        for (side in 0..1) {
            val hand=(if(side==0) frame.data.right else frame.data.left) ?: continue
            for ((i,finger) in tips.withIndex()) {
                val id=i+side*5
                val world=hand[finger].position
                if(!world.isFinite()) continue
                val p=palm.convertPositionFrom(world,null)
                if(!PadArea.near(p.x,p.y,p.z,id==last)) continue
                val cost=if(last==id) -1f else abs(p.y-PadArea.TOP-.005f)+i*.0005f
                if(cost<score) { score=cost;best=Contact(p.x,p.z,id) }
            }
        }
        last=best?.id ?: -1
        return best
    }
    override fun close() {
        if(active) {
            active=false
            runCatching { provider.removeListener(listener) }
            runCatching { provider.stop() }
        }
        latest=null
        last=-1
    }
}
