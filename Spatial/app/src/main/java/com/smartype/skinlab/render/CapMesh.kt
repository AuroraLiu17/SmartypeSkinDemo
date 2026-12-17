package com.smartype.skinlab.render

import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.math.*
import com.smartype.skinlab.domain.model.KeySlot
import com.smartype.skinlab.domain.model.Skin
import kotlin.math.*

/** Match UV orientation to an SDK plane instead of assuming a texture origin. */
internal data class UvFrame(val left: Float, val top: Float, val sign: Float) {
    fun uv(u: Float, v: Float) = Vector2(left+(1f-2f*left)*u,top+(1f-2f*top)*v)
}

/** Each physical key owns a rigid slice of the batch. Its UV region is unique to this cap.
 * Three rings produce a continuous rolled lip and a shaded skirt. */
internal fun keyMesh(key: KeySlot, skin: Skin, uv: UvFrame): MeshModel {
    val positions=ArrayList<Vector3>()
    val normals=ArrayList<Vector3>()
    val coords=ArrayList<Vector2>()
    val tangents=ArrayList<Vector4>()
    val colors=ArrayList<Color4>()
    val triangles=ArrayList<Int>()
    val round=skin.profile=="typewriter"
    val radius=Template.radius(key,skin)
    // Use the same ring count on every key of a layout so walls can be instanced.
    val detail=if(round) 5 else 3
    val n=4*(detail+1)
    val halfX=key.width/2
    val halfZ=key.depth/2
    val depth=if(skin.hardwareShape) .00295f else .002f
    val uInset=if(skin.hardwareShape) 1f-.00016f/key.width else .985f
    val vInset=if(skin.hardwareShape) 1f-.00016f/key.depth else .985f
    fun vertex(x: Float,y: Float,z: Float,normal: Vector3, tint: Float) {
        positions.add(Vector3(x,y,z))
        normals.add(normal)
        val t=if (abs(normal.x) < .95f)
            Vector3(1f-normal.x*normal.x,-normal.x*normal.y,-normal.x*normal.z).normalize()
            else Vector3(0f,0f,1f)
        tangents.add(Vector4(t.x,t.y,t.z,uv.sign))
        // Keep the top row of texels within its own rounded boundary.
        val u=(key.x+x*uInset+Template.width/2)/Template.width
        val v=(key.z+z*vInset-Template.deckTop)*Template.pitch/Template.atlasHeight
        coords.add(uv.uv(u,v))
        colors.add(Color4(tint,tint,tint,1f))
    }
    vertex(0f,0f,0f,Vector3(0f,1f,0f),1f)
    for (level in 0..2) {
        val inset=when(level) { 0->.00020f;1->0f;else->.00008f }
        val y=when(level) { 0->0f;1->-.00034f;else->-depth }
        val factor=when(level) { 0->1f;1->.81f;else->.35f }
        for (corner in 0..3) for (j in 0..detail) {
            val angle=(corner+j.toFloat()/detail)*PI.toFloat()/2
            val nx=cos(angle)
            val nz=sin(angle)
            val cx=(if (corner==0 || corner==3) 1 else -1)*(halfX-radius)
            val cz=(if (corner==0 || corner==1) 1 else -1)*(halfZ-radius)
            val normal=when(level) {
                0 -> Vector3(0f,1f,0f)
                1 -> Vector3(nx,.44f,nz).normalize()
                else -> Vector3(nx,0f,nz)
            }
            vertex(cx+(radius-inset)*nx,y,cz+(radius-inset)*nz,normal,factor)
        }
    }
    for (i in 0 until n) {
        val a=i+1
        val b=(i+1)%n+1
        triangles.addAll(listOf(0,b,a))
        for (layer in 0..1) {
            val c=a+n*layer
            val d=b+n*layer
            triangles.addAll(listOf(c,d,d+n,c,d+n,c+n))
        }
    }
    return MeshModel(positions,triangles,normals,tangents,coords,null,colors)
}
