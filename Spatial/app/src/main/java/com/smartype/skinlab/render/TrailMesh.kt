package com.smartype.skinlab.render

import android.graphics.Color
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import com.smartype.skinlab.domain.model.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Arrays
import kotlin.math.*

/** Two procedural tiles. The left is a soft disc, the right a fine four-point glint. */
private fun starMap()=bitmap(128,64).apply {
    for(y in 0 until 64) for(x in 0 until 128) {
        val dx=abs((x%64-31.5)/31.5)
        val dy=abs((y-31.5)/31.5)
        val r2=dx*dx+dy*dy
        val value=if(x<64) exp(-5.8*r2) else {
            val radial=exp(-28*r2)
            val rays=exp(-38*min(dx,dy))*(1.0-max(dx,dy)).pow(1.5)
            .6*radial+1.7*rays
        }
        val level=(255*sqrt(value.coerceIn(0.0,1.0))).roundToInt()
        setPixel(x,y,Color.rgb(level,level,level))
    }
}

internal class TrailMesh:AutoCloseable {
    private val assets=mutableListOf<Resource>()
    private var entity:Entity?=null
    private lateinit var mesh:MeshResource
    private val data=ByteBuffer.allocate(QUADS*4*STRIDE).order(ByteOrder.nativeOrder())
    private var n=0
    private fun <T:Resource> keep(asset:T):T=asset.also { it.toGlobal();assets.add(it) }

    fun attach(palm:Entity) {
        val descriptor=RawMeshDescriptorBuilder().use {
            it.streamLayout(RawMeshStreamLayout(bufferSlot=0,stride=STRIDE))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION,MeshVertexAttributeType.FLOAT3))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR,MeshVertexAttributeType.UBYTE4,true,12))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV0,MeshVertexAttributeType.FLOAT2,false,16))
                .vertexCount(QUADS*4).indexCount(QUADS*6).indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .boundingBox(BoundingBox(Vector3(PadArea.CX,Y,PadArea.CZ),Vector3(.066f,.001f,.054f)))
                .isDynamic(true).addSubMesh(0,QUADS*6,0,"trail",PrimitiveType.TRIANGLES).build()
        }
        mesh=keep(descriptor.use {
            RawMesh.create(it).use { raw ->
                check(raw.populateIndicesBuffer { b ->
                    val to=b.order(ByteOrder.nativeOrder()).asShortBuffer()
                    val order=intArrayOf(0,2,1,1,2,3)
                    repeat(QUADS) { j->for(i in order) to.put((j*4+i).toShort()) }
                    true
                })
                check(raw.populateVertexBuffer(0,::write))
                MeshResource.createWithRawMesh(raw,"PadStars")
            }
        })
        val texture=keep(TextureResource.create(starMap()))
        val material=keep(UnlitMaterial.create(BlendingMode.ADD).apply {
            setApplyToneMapping(false)
            setDepthTest(true)
            setDepthWrite(false)
            setCullingMode(MaterialCullingMode.NONE)
            setBaseColorTexture(texture)
            setBaseColor(Color4(1.8f,1.8f,1.8f,1f))
        })
        val object3D=ModelEntity(mesh,material)
        entity=object3D
        object3D.enabled=false
        object3D.setName("PadTrail")
        palm.addChild(object3D)
    }

    private fun write(b:ByteBuffer):Boolean { b.put(0,data.array());return true }
    private fun quad(x:Float,z:Float,r:Float,rgb:Int,power:Float,star:Boolean=false) {
        if(n>=QUADS || r<.0001f || power<.005f) return
        val x0=max(PadArea.X0,x-r);val x1=min(PadArea.X1,x+r)
        val z0=max(PadArea.Z0,z-r);val z1=min(PadArea.Z1,z+r)
        if(x0>=x1 || z0>=z1) return
        val u=if(star) .75f else .25f
        fun channel(k:Int)=((rgb shr k and 255)*power).roundToInt().coerceIn(0,255).toByte()
        val red=channel(16);val green=channel(8);val blue=channel(0)
        for(i in 0..3) {
            val px=if(i and 1==0) x0 else x1
            val pz=if(i<2) z0 else z1
            data.putFloat(px).putFloat(Y).putFloat(pz)
                .put(red).put(green).put(blue).put(255.toByte())
                .putFloat(u+.24f*(px-x)/r).putFloat(.5f+.48f*(pz-z)/r)
        }
        n++
    }
    fun draw(stroke:PadStroke,now:Long,style:PadEffect,color:Int):Boolean {
        n=0
        data.clear()
        val points=stroke.points
        val head=points.last()
        val energy=1f-stroke.age(head,now,style.fadeMs)
        val phase=now%24000L*.009f
        val stars=style.kind==TrailKind.STARS
        quad(head.x,head.z,.014f,color,.65f*energy)
        quad(head.x,head.z,.0055f,0xffffff,energy)
        if(stars) {
            quad(head.x,head.z,.012f,0xffffff,energy,true)
            for(i in 0..3) {
                val theta=phase*.34f+i*1.571f
                val distance=.008f+.003f*sin(theta*3f)
                quad(head.x+cos(theta)*distance,head.z+sin(theta)*distance,
                    .0045f+.002f*cos(phase+i*2),0xffffff,energy*.79f,true)
            }
        }
        for(i in points.lastIndex downTo 0) {
            val a=points[i]
            val b=if(i>0 && points[i-1].group==a.group) points[i-1] else a
            val age=stroke.age(a,now,style.fadeMs)
            val intensity=(1-age)*(1-age)
            val width=.0039f*(1f-age*.73f)
            val steps=ceil(hypot(a.x-b.x,a.z-b.z)/.00145f).toInt().coerceIn(1,24)
            for(j in 0 until steps) {
                val t=j.toFloat()/steps
                val x=a.x+(b.x-a.x)*t;val z=a.z+(b.z-a.z)*t
                quad(x,z,width,color,intensity*.45f)
                if(j%2==0) quad(x,z,width*2.6f,color,intensity*.072f)
            }
            if(stars && a.index%2==0) {
                val seed=a.index*2.39996f
                val extent=.0028f+.010f*age+.002f*cos(seed*2f)
                val sparkle=.64f+.36f*sin(seed+phase*1.6f)
                val size=(.0024f+.0054f*sparkle)*(1f-.5f*age)
                val x=a.x+sin(seed)*extent
                val z=a.z+cos(seed)*extent
                quad(x,z,size*1.3f,color,.28f*intensity)
                quad(x,z,size,if(a.index%6==0) 0xffedbc else 0xffffff,energyOf(age)*sparkle,true)
            }
            if(n>=QUADS) break
        }
        // Unused quads degenerate at the origin and never draw a stale trail.
        Arrays.fill(data.array(),data.position(),data.capacity(),0.toByte())
        val ok=mesh.updateRawMeshVertexBuffer(0,::write)
        if(ok && entity?.enabled==false) entity?.enabled=true
        return ok
    }
    private fun energyOf(age:Float)=1f-age
    fun hide() { if(entity?.enabled==true) entity?.enabled=false }
    override fun close() {
        entity?.destroy();entity=null
        assets.asReversed().forEach { it.close() }
        assets.clear()
    }
    companion object {
        const val QUADS=320
        const val STRIDE=24
        const val Y=.0069f
    }
}
