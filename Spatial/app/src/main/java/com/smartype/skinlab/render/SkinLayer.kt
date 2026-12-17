package com.smartype.skinlab.render

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.ui.lab.LabViewModel
import kotlin.math.PI

/** Installed as a unit during the ECS update. No Stage navigation, tracking subscription,
 * panel, collision target or GLB load is performed when a new skin is selected. */
internal class SkinLayer(private val lab:LabViewModel) : AutoCloseable {
    private val assets=mutableListOf<Resource>()
    private val deck=Entity().apply { setName("KeyArtwork") }
    private val palm=Entity().apply { setName("PadArtwork") }
    lateinit var batch:CapBatch
        private set
    lateinit var style:SceneLook
        private set
    private fun <T:Resource> keep(asset:T):T=asset.also { it.toGlobal();assets.add(it) }

    fun build(studio:Studio,skin:Skin,art:Artwork,geo:CapGeometry) {
        style=SceneLook(lab,skin,studio,art,assets)
        style.pad?.let { image ->
            val rectangle=keep(MeshResource.createPlane(Template.padArtWidth,Template.padArtDepth(skin),0.003f))
            val model=ModelEntity(rectangle,style.material(image))
            palm.addChild(model)
            model.setName("PalmPrint")
            model.pose.position=Vector3(0f,0.00665f,Template.padArtZ)
            model.pose.quaternion=spinX(-PI.toFloat()/2)
            style.bind(model,image)
        }
        val bodies=keep(geo.bodies.mesh())
        val lights=keep(geo.lights.mesh())
        val sides=keep(MeshResource.createWithMeshModel(geo.skirt,name="SharedWalls"))
        val instances=keep(MeshInstancesResource.create("KeyWalls",geo.keys.indices.filter { geo.common[it] }.map {
            MeshInstancesResource.Instance(geo.keys[it].code,geo.instance(it,0f))
        }))
        check(instances.count==geo.common.count { it })
        val skirt=ModelEntity(sides,style.material(style.shell))
        skirt.setName("InstancedWalls")
        requireNotNull(skirt.components[ModelComponent::class.java]).meshInstances=instances
        deck.addChild(skirt)
        style.bind(skirt,style.shell)
        val faces=ModelEntity(bodies,style.material(style.ink))
        faces.setName("KeyFaces")
        deck.addChild(faces)
        style.bind(faces,style.ink)
        val glow=ModelEntity(lights,style.lamp)
        glow.setName("KeyLight")
        glow.enabled=false
        deck.addChild(glow)
        batch=CapBatch(geo,bodies,lights,glow,instances)
    }

    fun attach(keys:Entity,rest:Entity,plate:Entity,pad:Entity) {
        keys.addChild(deck)
        rest.addChild(palm)
        style.bind(plate,style.shell)
        style.bind(pad,style.shell)
        style.sync(force=true)
    }

    override fun close() {
        deck.destroy()
        palm.destroy()
        assets.asReversed().forEach { it.close() }
        assets.clear()
    }
}
