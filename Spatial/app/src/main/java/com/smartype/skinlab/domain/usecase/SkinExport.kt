package com.smartype.skinlab.domain.usecase

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.smartype.skinlab.domain.model.*

/** Preserve embedded images, author and mappings. Never mutate the source document. */
fun exportData(source: ByteArray?, skin: Skin, layout: List<KeySlot>, light: Backlight): ByteArray {
    require(skin.compatible)
    val doc=if(source==null) JsonObject().apply {
        require(skin.id=="stock")
        addProperty("schema",1)
        addProperty("sku","CN")
        addProperty("type","3D")
        addProperty("version","1.0")
        fun tint(color: Int) = JsonObject().apply { addProperty("color","#%06X".format(color)) }
        add("style",tint(FactoryFinish.INK))
        add("body",tint(FactoryFinish.BODY))
        add("touchpad",tint(FactoryFinish.PALM))
        add("geometry",JsonObject().apply {
            addProperty("shape","rounded")
            addProperty("profile","factory")
            addProperty("depthMm",0)
            add("allKeys",JsonArray().apply { layout.forEach { add(it.code) } })
        })
        add("semantic",JsonObject())
        add("keys",JsonObject())
    } else JsonParser.parseString(source.decodeToString().removePrefix("\uFEFF")).asJsonObject
    val label=skin.name.removeSuffix(" · 自定义").take(42).dropLastWhile { it.isHighSurrogate() }
    doc.addProperty("sku",skin.sku)
    doc.addProperty("id",skin.id.removeSuffix(".custom").take(57)+".custom")
    doc.addProperty("name",label+" · 自定义")
    if (skin.soundOverride!=null || KeySound.defaultFor(doc["id"].asString,skin.style.mark,skin.profile)!=skin.keySound) {
        doc.addProperty("keySound",skin.keySound.token)
    } else doc.remove("keySound")
    if (skin.customSounds==null) doc.remove("customSounds")
    else doc.add("customSounds",SoundFiles.encode(skin.customSounds))
    doc.add("backlight", JsonObject().apply {
        addProperty("mode",light.mode.name.lowercase())
        addProperty("color","#%06X".format(light.color))
        addProperty("zone",light.zone)
        addProperty("brightness",light.brightness)
        addProperty("periodMs",light.periodMs)
        addProperty("decayMs",light.decayMs)
    })
    if (skin.profile=="factory" || doc.has("padEffect") || light.trail!=PadEffect()) {
        doc.add("padEffect",JsonObject().apply {
            addProperty("mode",light.trail.kind.name.lowercase())
            light.trail.color?.let { addProperty("color","#%06X".format(it)) }
            addProperty("fadeMs",light.trail.fadeMs)
        })
    }
    return doc.toString().encodeToByteArray()
}
