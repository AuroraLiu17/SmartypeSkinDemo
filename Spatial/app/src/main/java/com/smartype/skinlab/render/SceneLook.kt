package com.smartype.skinlab.render

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.ui.lab.LabViewModel
import kotlin.math.*

private fun rgb(c:Int, intensity:Float=1f):Color4 {
    fun ch(shift:Int):Float {
        val encoded=(c shr shift and 255)/255f
        return intensity*if(encoded<=.04045f) encoded/12.92f else ((encoded+.055f)/1.055f).pow(2.4f)
    }
    return Color4(ch(16),ch(8),ch(0),1f)
}

/** The neutral finish uses the second palette axis for the bezel and latch. Themed colours stay flat. */
internal fun shellPalette(skin:Skin):Bitmap {
    val map=bitmap(128,16)
    val colors=intArrayOf(skin.body,skin.pad,skin.pad,
        blend(skin.body,Color.BLACK,.22f))
    for(x in 0 until map.width) {
        val t=((x%32-8)/15f).coerceIn(0f,1f)
        val c=blend(colors[x/32],Color.BLACK,(1f-t)*.32f)
        for(y in 0 until map.height) {
            // Symmetric around V=0.5 so both texture origins produce the same result.
            val relief=((abs(y-7.5f)-.5f)/7f).coerceIn(0f,1f)
            val tone=when {
                !skin.hardwareShape -> c
                x<32 -> blend(blend(c,Color.BLACK,.08f),Color.WHITE,.109f*relief)
                x<64 -> blend(c,Color.WHITE,.23f*relief)
                else -> c
            }
            map.setPixel(x,y,tone)
        }
    }
    return map
}

/** Shared material bindings. Base color and the lamp mask remain separate in every finish. */
internal class SceneLook(
    private val lab:LabViewModel,
    skin:Skin,
    private val lighting:Studio,
    art:Artwork,
    private val resources:MutableList<Resource>,
) {
    private fun <T:Resource> keep(asset:T):T=asset.also { it.toGlobal();resources.add(it) }
    val ink=keep(TextureResource.create(art.albedo))
    val shell=keep(TextureResource.create(shellPalette(skin)))
    val pad=if(art.palmArt) keep(TextureResource.create(art.palm)) else null
    private val mask=keep(TextureResource.create(art.mask))
    private val illumination=mutableListOf<EnvironmentLightingSettingsComponent>()
    private val assignments=mutableListOf<Pair<ModelComponent,TextureResource>>()
    private val styles=mutableMapOf<Pair<Finish,TextureResource>,Material>()
    private var current:Finish?=null
    private var lastLight:StudioLight?=null
    private var lampTint=lab.light.color
    private var lampGain=DeskScene.LEVELS
    val lamp=keep(UnlitMaterial.create(BlendingMode.ADD).apply {
        setBaseColorTexture(mask)
        setBaseColor(rgb(lampTint,1.45f))
        setDepthWrite(false)
        setDepthTest(true)
        setApplyToneMapping(false)
        setCullingMode(MaterialCullingMode.NONE)
    })
    fun material(texture:TextureResource,finish:Finish=lab.finish):Material=styles.getOrPut(finish to texture) {
        if(finish==Finish.ORIGINAL) keep(UnlitMaterial.create().apply {
            setApplyToneMapping(false)
            setBaseColor(Color4(1f,1f,1f,1f))
            setBaseColorTexture(texture)
            setCullingMode(MaterialCullingMode.NONE)
        }) else keep(PhysicallyBasedMaterial.create().apply {
            setRoughness(if(texture===ink) .65f else .55f)
            setMetallic(if(texture===ink) .015f else .08f)
            val k=if(finish==Finish.SOFT) .62f else 1f
            setBaseColor(Color4(k,k,k,1f))
            setBaseColorTexture(texture)
            if(finish==Finish.SOFT) {
                setEmissiveTexture(texture)
                setEmissiveColor(Color4(.42f,.42f,.42f,1f))
            }
            setCullingMode(MaterialCullingMode.NONE)
        })
    }

    fun bind(entity:Entity,texture:TextureResource) {
        entity.components[ModelComponent::class.java]?.let {
            val environment=entity.components[EnvironmentLightingSettingsComponent::class.java]
                ?: EnvironmentLightingSettingsComponent(lab.studio.ambient).also { c -> entity.components.set(c) }
            illumination.add(environment)
            assignments.add(it to texture)
        }
        entity.getChildren().forEach { bind(it,texture) }
    }

    fun sync(now:Long=0L,force:Boolean=false) {
        val style=lab.finish
        val light=lab.studio
        val changed=force || current!=style || light!=lastLight
        if(force || current!=style) {
            for ((model,texture) in assignments) {
                val m=material(texture,style)
                for(i in 0 until model.materials.size) model.materials[i]=m
            }
            current=style
        }
        val effect=lab.light
        val gain=if(effect.mode==Mode.REACTIVE) DeskScene.LEVELS else
            (effect.level(now,false,null)*DeskScene.LEVELS).roundToInt()
        if (lampTint!=effect.color || gain!=lampGain) {
            lampGain=gain
            lampTint=effect.color
            lamp.setBaseColor(rgb(lampTint,1.45f*gain/DeskScene.LEVELS))
        }
        if(changed) {
            illumination.forEach { it.scale=light.ambient }
            lighting.sync(style,light)
            lastLight=light
            Log.i("Smartype","Finish="+style+" studio="+light+" models="+assignments.size+
                " surfaceMaterials="+assignments.distinctBy { it.second }.size+" sky="+lighting.hasSky)
        }
    }
}

/** The studio is owned by the Stage, not the active skin. */
internal class Studio(root:Entity,deck:Entity,private val resources:MutableList<Resource>,preset:Surround) {
    private fun <T:Resource> keep(asset:T):T=asset.also { it.toGlobal();resources.add(it) }
    private val backdrop=if(!preset.mixed) keep(UnlitMaterial.create().apply {
        setApplyToneMapping(false)
        setBaseColorTexture(keep(TextureResource.load("studio.png",option=TextureCreateOption())))
        setCullingMode(MaterialCullingMode.FRONT)
        setDepthTest(true)
        setDepthWrite(true)
    }) else null
    private val fill=DirectionalLightComponent(Color4(1f,.972f,.925f,1f),0f,false)
    private val studio=Entity().apply {
        setName("StudioFill")
        components.set(TransformComponent().apply { quaternion=spinX(-1.19f) })
        components.set(fill)
        enabled=false
        deck.addChild(this)
    }

    private var skyEntity:Entity?=null
    fun center(root:Entity,position:Vector3) {
        skyEntity?.components?.get(TransformComponent::class.java)?.position=root.convertPositionFrom(position,null)
    }

    init {
        if(backdrop!=null) {
            val sphere=keep(MeshResource.createSphere(4f))
            val sky=ModelEntity(sphere,backdrop)
            sky.setName("Studio")
            skyEntity=sky
            root.addChild(sky)
            val ibl=keep(TextureResource.load("studio.png",option=ImageBasedLightingGenerationOption().apply {
                desiredCubemapFaceSize=32L
                name="StudioIBL"
            }))
            sky.components.set(StageEnvironmentLightingComponent(ImageBasedLightSource.Single(ibl),9.8f))
        }
    }

    val hasSky get()=backdrop!=null
    fun sync(style:Finish,light:StudioLight) {
        fill.intensity=light.fill
        studio.enabled=style!=Finish.ORIGINAL && light.fill>0f
        val amount=when(light) { StudioLight.DIM->.34f; StudioLight.ROOM->.72f; StudioLight.BRIGHT->1.2f }
        backdrop?.setBaseColor(Color4(amount,amount,amount,1f))
    }
}
