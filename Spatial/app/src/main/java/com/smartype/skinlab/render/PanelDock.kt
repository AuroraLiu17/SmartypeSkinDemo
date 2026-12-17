package com.smartype.skinlab.render

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.*

internal fun spinX(a:Float)=Quat(sin(a/2),0f,0f,cos(a/2))
internal fun spinY(a:Float)=Quat(0f,sin(a/2),0f,cos(a/2))

/** All distances are in metres. The SDK attachment pivot is its bottom centre, even when expanded. */
internal object PanelDock {
    const val LIFT=.018f
    const val BEYOND=.022f
    const val GAP_SLOPE=.024f
    const val PREVIEW_DEPTH=.83f
    const val LOWER_SLOPE=.595f
    private const val DISTANCE=.77f
    data class Preview(val offset:Vector3,val panel:Pose)

    fun keyboard(deck:Pose,bounds:BoundingBox,viewer:Vector3):Pose {
        val q=deck.rotation
        val bottom=Vector3(bounds.center.x,bounds.max.y+LIFT,bounds.min.z-BEYOND)
        val p=deck.position+q.rotateVector(bottom)
        val eye=Quat(-q.x,-q.y,-q.z,q.w).rotateVector(viewer-p)
        val pitch=atan2(eye.y,eye.z).coerceIn(.30f,1.22f)
        // Positive local up becomes +Y and -Z, so the top can never lean over the keys.
        return Pose(p,q*spinX(-pitch),deck.nanos)
    }

    /** Project both anchor boxes into the fixed preview camera. Rotation can bring a corner
     * closer to the viewer than the original back row. Keep the entire silhouette clear. */
    fun preview(viewer:Pose, turn:Quat, scale:Float, boxes:List<BoundingBox>):Preview {
        val corners=ArrayList<Vector3>(boxes.size*8)
        // Place the controls close to the horizon; raise the preview only as much as
        // necessary to retain the front of the touchpad at large zoom / oblique angles.
        var y=-.225f
        for (box in boxes) {
            val lo=box.min
            val hi=box.max
            for (i in 0..7) {
                val corner=Vector3(if (i and 1==0) lo.x else hi.x,
                    if (i and 2==0) lo.y else hi.y, if (i and 4==0) lo.z else hi.z)
                val rotated=turn.rotateVector(corner*scale)
                corners.add(rotated)
                y=max(y,-LOWER_SLOPE*(DISTANCE-rotated.z)-rotated.y)
            }
        }
        val offset=Vector3(0f,y,-DISTANCE)
        val highest=corners.maxOf { (it.y+y)/(DISTANCE-it.z) }
        val bottom=Vector3(0f,PREVIEW_DEPTH*(highest+GAP_SLOPE),-PREVIEW_DEPTH)
        return Preview(offset,Pose(viewer.position+viewer.rotation.rotateVector(bottom),viewer.rotation,viewer.nanos))
    }
}
