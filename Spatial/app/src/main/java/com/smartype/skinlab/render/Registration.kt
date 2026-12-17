package com.smartype.skinlab.render

import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs

/** All adjustments are session-local, expressed in the owner's axes and independent of the skin. */
internal data class Trim(val right:Int=0, val up:Int=0, val near:Int=0, val edge:Int=2) {
    fun adjust(axis:Int, step:Int):Trim {
        fun add(v:Int)=(v+step).coerceIn(-12,12)
        return when (axis) {
            0 -> copy(right=add(right))
            1 -> copy(up=add(up))
            3 -> copy(edge=(edge+step).coerceIn(0,4))
            else -> copy(near=add(near))
        }
    }
    fun meters()=Vector3(right*.001f,up*.001f,near*.001f)
}

/** Model origin at the hinge, two independent SDK poses in world metres. */
internal object Registration {
    fun reversed(key:Pose, pad:Pose):Boolean? {
        if (abs(pad.nanos-key.nanos)>=85_000_000L) return null
        val q=key.rotation
        val delta=pad.position-key.position
        val local=Quat(-q.x,-q.y,-q.z,q.w).rotateVector(delta)
        return if(abs(local.x)<.035f && abs(local.z) in .075f.. .165f && delta.length()<.18f) local.z<0f else null
    }
    fun keyboard(key:Pose, flip:Boolean, trim:Trim):Pose {
        val q=if(flip) key.rotation * Quat(0f,1f,0f,0f) else key.rotation
        val hinge=Vector3(0f,-.0033f,.06615f)+trim.meters()
        return Pose(key.position+q.rotateVector(hinge),q,key.nanos)
    }
    fun touchpad(pad:Pose, trim:Trim):Pose {
        val center=Vector3(0f,.0063f,.0695f)-trim.meters()
        return Pose(pad.position-pad.rotation.rotateVector(center),pad.rotation,pad.nanos)
    }
}
