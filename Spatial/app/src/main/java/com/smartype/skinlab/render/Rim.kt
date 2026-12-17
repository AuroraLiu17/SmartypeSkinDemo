package com.smartype.skinlab.render

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.math.Vector3

/** Extend only the shell. The hinge-facing face stays fixed, and no key, UV, anchor or
 * sensor coordinate inherits this scale. Dimensions here and in Bounds are metres. */
internal data class Rim(val scale:Vector3,val shift:Vector3) {
    companion object {
        fun fit(box:BoundingBox, pad:Boolean, mm:Int):Rim {
            require(box.size.x>.20f && box.size.z>.10f && mm in 0..4)
            val margin=mm*.001f
            val sx=1f+2f*margin/box.size.x
            val sz=1f+margin/box.size.z
            val pivot=if(pad) box.min.z else box.max.z
            return Rim(Vector3(sx,1f,sz),Vector3(box.center.x*(1f-sx),0f,pivot*(1f-sz)))
        }
    }
}
