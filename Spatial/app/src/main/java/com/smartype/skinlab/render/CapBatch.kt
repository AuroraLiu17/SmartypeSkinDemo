package com.smartype.skinlab.render

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import com.smartype.skinlab.domain.model.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** Local coordinates in metres relative to the deck hinge. Never rebuild an atlas on a keypress. */
internal class CapGeometry(val keys:List<KeySlot>, skin:Skin, uv:UvFrame) {
    // The natural key surface sits ~1 mm above the recessed tray. Leave clearance at full travel.
    val maxTravel=if(skin.hardwareShape) .00052f else .001f
    val tops=keys.map { Vector3(it.x,it.y+if(skin.hardwareShape) .00006f else .002f,it.z) }
    val common=keys.map { abs(it.width-.0159f)<.00001f && abs(it.depth-.0159f)<.00001f }
    val bodies:BatchData
    val lights:BatchData
    val skirt:MeshModel
    val skirtIndex=common.indexOf(true)
    init {
        val models=keys.map { keyMesh(it,skin,uv) }
        // The upper bevel keeps the original UVs. Only the repeated, label-free sidewalls
        // of square keys can be instanced with stock materials. Wide keys retain their radii.
        val ring=(models.first().positions.size-1)/3
        val prototype=models[skirtIndex]
        skirt=MeshModel(prototype.positions.drop(1+ring),
            prototype.triangleIndices.chunked(3).filter { it.min()>=1+ring }.flatten().map { it-1-ring },
            prototype.normals!!.drop(1+ring),prototype.tangents!!.drop(1+ring),
            List(ring*2) { Vector2(if(it<ring) .93359375f else .81640625f,.5f) })
        bodies=BatchData(models,tops,common,ring,false)
        lights=BatchData(models,tops,common,ring,true)
    }
    fun instance(i:Int, travel:Float):Transform {
        val k=keys[i]
        val ref=keys[skirtIndex]
        val t=tops[i]
        return Transform(Vector3(t.x,t.y-travel,t.z),Quat.identity(),Vector3(k.width/ref.width,1f,k.depth/ref.depth))
    }
}

/** Slot 0 contains positions and RGBA. Slot 1 contains static UVs and the surface basis. */
internal class BatchData(models:List<MeshModel>, tops:List<Vector3>, common:List<Boolean>, ring:Int, val light:Boolean) {
    private val first=IntArray(models.size+1)
    private val indices:ShortArray
    private val dynamic:ByteBuffer
    private val fixed:ByteBuffer
    private val y:FloatArray
    val vertexCount get()=first.last()
    val triangles get()=indices.size/3
    init {
        val ix=ArrayList<Short>()
        for ((i,m) in models.withIndex()) {
            val n=when { light -> 1+ring; common[i] -> 1+2*ring; else -> m.positions.size }
            first[i+1]=first[i]+n
            val tris=m.triangleIndices
            for (j in tris.indices step 3) {
                if (tris[j]>=n || tris[j+1]>=n || tris[j+2]>=n) continue
                for (v in j..j+2) ix.add((first[i]+tris[v]).toShort())
            }
        }
        check(vertexCount in 1..65535)
        indices=ix.toShortArray()
        y=FloatArray(vertexCount)
        dynamic=ByteBuffer.allocate(vertexCount*16).order(ByteOrder.nativeOrder())
        fixed=ByteBuffer.allocate(vertexCount*(if (light) 8 else 36)).order(ByteOrder.nativeOrder())
        for ((i,m) in models.withIndex()) {
            for (v in first[i] until first[i+1]) {
                val j=v-first[i]
                val p=m.positions[j]+tops[i]
                val uv=m.uv0!![j]
                val col=if (light) 0 else (m.colors!![j].red*255).roundToInt()
                y[v]=p.y+if(light) .00012f else 0f
                dynamic.putFloat(p.x).putFloat(y[v]).putFloat(p.z)
                dynamic.put(col.toByte()).put(col.toByte()).put(col.toByte()).put(255.toByte())
                fixed.putFloat(uv.x).putFloat(uv.y)
                if(!light) {
                    val normal=m.normals!![j]
                    val tangent=m.tangents!![j]
                    fixed.putFloat(normal.x).putFloat(normal.y).putFloat(normal.z)
                    fixed.putFloat(tangent.x).putFloat(tangent.y).putFloat(tangent.z).putFloat(tangent.w)
                }
            }
        }
    }

    fun mesh():MeshResource {
        val desc=RawMeshDescriptorBuilder().use { builder ->
            builder.streamLayout(RawMeshStreamLayout(bufferSlot=0,stride=16))
                .streamLayout(RawMeshStreamLayout(bufferSlot=1,stride=if(light) 8 else 36))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION, MeshVertexAttributeType.FLOAT3))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR,MeshVertexAttributeType.UBYTE4,true,12))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV0,MeshVertexAttributeType.FLOAT2,false,0,1))
            if (!light) {
                builder.streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.NORMAL,MeshVertexAttributeType.FLOAT3,false,8,1))
                    .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.TANGENT,MeshVertexAttributeType.FLOAT4,false,20,1))
            }
            builder.vertexCount(vertexCount).indexCount(indices.size).indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .boundingBox(BoundingBox(Vector3(0f,.005f,-.065f),Vector3(.132f,.005f,.056f)))
                .isDynamic(true)
                .addSubMesh(0,indices.size,0,"keys",PrimitiveType.TRIANGLES).build()
        }
        return desc.use {
            RawMesh.create(it).use { raw ->
                check(raw.populateIndicesBuffer { b ->
                    b.order(ByteOrder.nativeOrder()).asShortBuffer().put(indices)
                    true
                })
                check(raw.populateVertexBuffer(0,::writeDynamic))
                check(raw.populateVertexBuffer(1) { b -> b.put(0,fixed.array()); true })
                MeshResource.createWithRawMesh(raw,if(light) "KeyLight" else "KeyFace")
            }
        }
    }
    private fun writeDynamic(buffer:ByteBuffer):Boolean {
        buffer.put(0,dynamic.array())
        return true
    }
    fun patch(i:Int,travel:Float,level:Int) {
        for (v in first[i] until first[i+1]) {
            val offset=v*16
            dynamic.putFloat(offset+4,y[v]-travel)
            if (light) {
                val tint=level.toByte()
                dynamic.put(offset+12,tint).put(offset+13,tint).put(offset+14,tint)
            }
        }
    }
    fun submit(target:MeshResource) = target.updateRawMeshVertexBuffer(0,::writeDynamic)
}

/** ECS owns this object. Presses are independent of preview hit targets and all GPU resources. */
internal class CapBatch(
    private val geo:CapGeometry,
    private val bodies:MeshResource,
    private val lights:MeshResource,
    private val glow:Entity,
    private val skirts:MeshInstancesResource,
    private val upload:(BatchData,MeshResource)->Boolean=BatchData::submit,
) {
    private val travel=FloatArray(geo.keys.size)
    private val levels=IntArray(geo.keys.size)
    var bodyWrites=0
        private set
    var lightWrites=0
        private set
    var changedInstances=0
        private set
    var activeCount=0
        private set
    private var prior:Backlight?=null
    private var revision=-1
    private var due=0L
    var idleFrames=0
        private set
    var deferredFrames=0
        private set
    private val movedWalls=BooleanArray(geo.keys.size)
    private var pendingBody=false
    private var pendingMask=false
    private var restore=false

    /** Focus loss, comparison and anchor changes can occur in the same frame. They only
     * hide the lamp and invalidate state. All buffer writes happen in the next ECS update. */
    fun reset() {
        restore=true
        due=0L
        activeCount=0
        if(glow.enabled) glow.enabled=false
    }

    fun update(dt:Float,now:Long,light:Backlight,presses:Presses,version:Int):Boolean {
        if (version==revision && light===prior && now<due) { idleFrames++;return true }
        prior=light
        revision=version
        due=Long.MAX_VALUE
        val step=dt.coerceIn(.001f,.08f)*.023f
        // Whole-keyboard brightness changes use a single shared material parameter.
        val common=when {
            light.mode==Mode.OFF || light.brightness<=0f -> 0
            light.mode==Mode.REACTIVE -> -1
            else -> DeskScene.LEVELS
        }
        var count=0
        for (i in travel.indices) {
            val down=presses.held(i,now)
            val start=if(restore) 0f else travel[i]
            val next=if(down) min(geo.maxTravel,start+step) else max(0f,start-step)
            val level=if(common>=0) common else
                (light.level(now,down,presses.releasedAt(i,now))*DeskScene.LEVELS).roundToInt()
            if(level>0) count++
            if(down) due=min(due,presses.timeout(i,now))
            if((next>0f && next<geo.maxTravel) || (!down && common<0 && level>0)) due=0L
            val moved=next!=travel[i]
            if(moved) {
                geo.bodies.patch(i,next,0)
                if(geo.common[i]) movedWalls[i]=true
                travel[i]=next
                pendingBody=true
            }
            if(moved || level!=levels[i]) {
                geo.lights.patch(i,next,level)
                levels[i]=level
                pendingMask=true
            }
        }
        restore=false
        activeCount=count
        // Submit at most once per stream per ECS tick. A rejected write keeps its dirty
        // state, so the next tick reuses the buffer with the newest key positions.
        if(pendingBody) {
            if(!upload(geo.bodies,bodies)) return retry()
            pendingBody=false
            bodyWrites++
        }
        for(i in movedWalls.indices) if(movedWalls[i]) {
            if(!skirts.update(geo.keys[i].code,geo.instance(i,travel[i]))) return retry()
            changedInstances++
            movedWalls[i]=false
        }
        if(pendingMask && count>0) {
            if(!upload(geo.lights,lights)) return retry()
            pendingMask=false
            lightWrites++
        }
        if(glow.enabled!=(count>0)) glow.enabled=count>0
        return true
    }

    private fun retry():Boolean {
        due=0L
        deferredFrames++
        if(glow.enabled) glow.enabled=false
        return false
    }
}
