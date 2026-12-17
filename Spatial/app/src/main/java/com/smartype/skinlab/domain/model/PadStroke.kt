package com.smartype.skinlab.domain.model

import kotlin.math.*

/** Metres in the independent pad frame. Measured from CK_Geo's inset top primitive. */
internal object PadArea {
    const val CX=.000574f
    const val CZ=.065156f
    const val TOP=.00630f
    // Inset 1.5 mm to keep the halo away from the rounded corners.
    const val HALF_W=.0637f
    const val HALF_D=.0512f
    const val X0=CX-HALF_W
    const val X1=CX+HALF_W
    const val Z0=CZ-HALF_D
    const val Z1=CZ+HALF_D

    fun fromTouch(u:Float,v:Float,id:Int):Contact? {
        if(u !in 0f..1f || v !in 0f..1f) return null
        return Contact(X0+u*2*HALF_W,Z0+v*2*HALF_D,id)
    }

    // The hand joint is above the skin of the fingertip. Hysteresis avoids rapid transitions
    // near the entry threshold. This is an optical approximation, not a pressure reading.
    fun near(x:Float,y:Float,z:Float,continuing:Boolean):Boolean {
        val high=if(continuing) .022f else .014f
        return x in X0..X1 && z in Z0..Z1 && (y-TOP) in -.011f..high
    }
}

internal data class Contact(val x:Float,val z:Float,val id:Int)

/** A discontinuity, a lift or a changed finger starts a new stroke. No saved history. */
internal class PadStroke {
    class Node(val x:Float,val z:Float,val id:Int,val group:Int,val index:Int,var stamp:Long)
    val points=ArrayDeque<Node>(MAX_POINTS)
    private var serial=0
    private var group=0
    var pressed=false
        private set
    var strokes=0
        private set

    fun clear() {
        pressed=false
        points.clear()
    }
    fun update(now:Long,next:Contact?,fadeMs:Int) {
        while(points.isNotEmpty() && now-points.first().stamp>=fadeMs) points.removeFirst()
        if(next==null || next.x !in PadArea.X0..PadArea.X1 || next.z !in PadArea.Z0..PadArea.Z1) {
            pressed=false
            return
        }
        val prev=points.lastOrNull()
        val distance=if(prev==null) 0f else hypot(prev.x-next.x,prev.z-next.z)
        if(!pressed || prev==null || prev.id!=next.id || now-prev.stamp !in 0L..100L || distance>.032f) {
            group++
            strokes++
        } else if(distance<.00070f) {
            prev.stamp=now
            return
        }
        if(points.size==MAX_POINTS) points.removeFirst()
        points.addLast(Node(next.x,next.z,next.id,group,++serial,now))
        pressed=true
    }
    fun age(node:Node,now:Long,fadeMs:Int)=((now-node.stamp).toFloat()/fadeMs).coerceIn(0f,1f)
    companion object { const val MAX_POINTS=88 }
}
