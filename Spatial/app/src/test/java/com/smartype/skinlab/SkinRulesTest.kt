package com.smartype.skinlab

import com.google.gson.JsonParser
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.domain.usecase.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SkinRulesTest {
    private val keys = readTemplate(File("../creator/smartype-skin/assets/layout.json").inputStream())
    private val codec = SkinCodec(keys) { require(it.size > 32) }
    private val directory = File("src/main/assets/skins")
    private val old = File("../../CN-demo")
    private fun skin(name: String, dir: File = directory) = File(dir,"$name.skin.json").readBytes()
    private fun key(name: String) = keys.first { it.code == name }
    private val json get() = JsonParser.parseString(skin("Pikachu").decodeToString()).asJsonObject
    private fun reject(data: ByteArray) {
        assertThrows(IllegalArgumentException::class.java) { codec.decode(data) }
    }

    @Test fun allNewAndOldPackagesLoad() {
        val files = (directory.listFiles()!!.toList() + old.listFiles()!!).filter { it.name.endsWith(".skin.json") }
        assertEquals(7,files.size)
        files.forEach { file ->
            val s = codec.decode(file.readBytes())
            assertTrue(s.compatible)
            if (file.parentFile == directory) {
                assertEquals(78,s.keys.size)
                assertTrue(s.threeD)
                assertNotEquals(Mode.OFF,s.backlight.mode)
            }
        }
    }
    @Test fun layoutAndCorners() {
        assertEquals(78,keys.size)
        keys.forEach { k ->
            assertTrue(k.x-k.width/2 >= -.137f && k.x+k.width/2 <= .137f)
            assertTrue(k.z-k.depth/2 >= -.128f && k.z+k.depth/2 <= 0f)
            assertTrue(k.y in .005f.. .007f)
            assertTrue(keys.none { other -> other != k &&
                kotlin.math.abs(other.x-k.x) < (k.width+other.width)/2 &&
                kotlin.math.abs(other.z-k.z) < (k.depth+other.depth)/2 })
        }
    }
    @Test fun legacyFallbackAndMacSwitch() {
        val pastel = codec.decode(skin("Pastel",old))
        val ctrl = key("ControlLeft")
        assertNotNull(pastel.resolve(ctrl,Mapping(true)).exact)
        assertNull(pastel.resolve(ctrl,Mapping()).exact)
        assertEquals("Win",Mapping().label(key("MetaLeft")))
        assertEquals("Option",Mapping(true).label(key("AltRight")))
        assertEquals("AI",Mapping().nextFunction().label(key("F2")))
        val accent = codec.decode(skin("Accent",old))
        assertFalse(accent.resolve(key("KeyZ"),Mapping()).custom)
        assertTrue(accent.resolve(key("KeyA"),Mapping()).custom)
    }
    @Test fun staleFunctionImageNeverOverridesVariantOrIcon() {
        val stale = byteArrayOf(1)
        val exact = byteArrayOf(2)
        val icon = byteArrayOf(3)
        val s = Skin(keys=mapOf("F2" to Decoration(full=stale, variants=mapOf("AI" to exact))),
            semantic=mapOf("Volume" to icon))
        val f2 = key("F2")
        assertNull(s.resolve(f2, Mapping()).exact)
        assertSame(exact,s.resolve(f2,Mapping(f2="AI")).exact)
        assertSame(icon,s.resolve(f2,Mapping(f2="Volume")).icon)
    }
    @Test fun badGeometryColorAndForeignFieldsFail() {
        listOf("body","geometry","touchpad","semantic","name","sku").forEach { field ->
            reject(json.apply { remove(field) }.toString().toByteArray())
        }
        reject(json.apply { getAsJsonObject("geometry").getAsJsonArray("allKeys").add("KeyA") }.toString().toByteArray())
        reject(json.apply { getAsJsonObject("keys").add("FakeKey", getAsJsonObject("keys")["KeyA"]) }.toString().toByteArray())
        reject(json.apply { getAsJsonObject("body").addProperty("color","#0000") }.toString().toByteArray())
        reject(json.apply { addProperty("script","javascript") }.toString().toByteArray())
        reject(json.apply { addProperty("id","../../test") }.toString().toByteArray())
    }
    @Test fun malformedOrOversizeInputRejected() {
        reject("{\"schema\":1,\"schema\":1}".toByteArray())
        reject((json.toString().dropLast(1) + ",\"name\":\"dup\"}").toByteArray())
        reject((json.toString() + "{}").toByteArray())
        reject(byteArrayOf(-61,0))
        reject(("[".repeat(8000) + "]".repeat(8000)).toByteArray())
        assertThrows(IllegalArgumentException::class.java) { ByteArray(FILE_LIMIT+1).inputStream().boundedData() }
    }
    @Test fun palmRoundTripAndMappedLegend() {
        val original=json
        val pad=original.getAsJsonObject("touchpad")
        val image=pad.remove("art")
        pad.add("leftArt",image)
        pad.add("rightArt",image)
        val f2=original.getAsJsonObject("keys").getAsJsonObject("F2")
        f2.addProperty("legend","corner")
        val bytes=original.toString().toByteArray()
        val s=codec.decode(bytes)
        assertNull(s.padArt)
        assertNotNull(s.leftArt)
        assertSame(s.leftArt,s.rightArt)
        assertTrue(s.keys.getValue("F2").corner)
        assertEquals("AI",s.resolve(key("F2"), Mapping(f2="AI")).semantic)
        val copy=codec.decode(exportData(bytes,s,keys,s.backlight))
        assertArrayEquals(s.leftArt,copy.leftArt)
        assertArrayEquals(s.rightArt,copy.rightArt)
        for (field in listOf("leftArt","rightArt","other")) {
            pad.addProperty(field,"https://invalid")
            reject(original.toString().toByteArray())
            pad.remove(field)
        }
        f2.addProperty("legend","hidden")
        reject(original.toString().toByteArray())
    }
    @Test fun invalidArtBlockedBeforeBitmapDecode() {
        reject(json.apply { getAsJsonObject("touchpad").addProperty("art","https://untrusted") }.toString().toByteArray())
        reject(json.apply { getAsJsonObject("touchpad").addProperty("art","data:image/png;base64,AA==") }.toString().toByteArray())
    }
    @Test fun skuImportIsSeparateFromEligibility() {
        val s = codec.decode(json.apply { addProperty("sku","JP") }.toString().toByteArray())
        assertFalse(s.compatible)
    }
    @Test fun lightIsBoundedAndCancellable() {
        val l = Backlight(mode=Mode.REACTIVE, brightness=.85f, decayMs=600)
        assertEquals(0f,l.level(0,false,null))
        assertEquals(.85f,l.level(350,true,null))
        assertEquals(.85f,l.level(100,false,100))
        assertEquals(.2125f,l.level(400,false,100))
        assertEquals(0f,l.level(700,false,100))
        assertEquals(0f,l.copy(mode=Mode.OFF).level(1,true,null))
        val cycle = l.copy(mode=Mode.BREATHE)
        assertTrue(cycle.level(1600,false,null) > cycle.level(0,false,null))
        assertEquals(cycle.level(0,false,null),cycle.level(3200,false,null))
    }
    @Test fun exportKeepsArtworkAndReopensAsDistinctCustomSkin() {
        val light = Backlight(Mode.BREATHE,0x00A2E2,.61f,4700,710,"edge")
        listOf("Noel","Folio","Aurora","Pikachu","Pastel","Accent","Retro","stock").forEach { name ->
            val bytes=when(name) {
                "stock" -> null
                "Pastel","Accent","Retro" -> skin(name,old)
                else -> skin(name)
            }
            val s=bytes?.let { codec.decode(it) } ?: FactoryFinish.defaultSkin()
            val data=exportData(bytes,s,keys,light)
            val next=codec.decode(data)
            assertEquals(s.id+".custom",next.id)
            assertEquals(light,next.backlight)
            assertArrayEquals(s.padArt,next.padArt)
            if(bytes!=null) assertEquals(s.style,next.style)
            else assertEquals(FactoryFinish.INK,next.style.ink)
            assertEquals(s.profile,next.profile)
            if (bytes!=null) assertEquals(s.keys.keys,next.keys.keys)
            assertArrayEquals(data,exportData(data,next,keys,light))
        }
    }
    @Test fun physicalHoldSurvivesTapAndTrackingLossClearsBothSources() {
        val p=Presses(78)
        assertTrue(p.down(1,true,50))
        assertFalse(p.down(1,true,60))
        p.tap(1,90,300)
        assertTrue(p.held(1,420))
        assertNull(p.releasedAt(1,420))
        assertTrue(p.down(1,false,430))
        assertEquals(430L,p.releasedAt(1,445))
        p.tap(2,445,200)
        p.down(3,true,446)
        p.clear()
        for (idx in 0..77) {
            assertFalse(p.held(idx,450))
            assertNull(p.releasedAt(idx,450))
        }
    }
    @Test fun migrateHistoric2dAfterProvingEveryKeyMatches() {
        val original=File("../..")
        val early=readTemplate(File(original,"layout.json").inputStream())
        assertEquals(keys,early)
        for (name in listOf("Pastel","Accent")) {
            val source=skin(name,original)
            val item=codec.decode(source)
            assertEquals("CN",item.sku)
            val exported=exportData(source,item,keys,Backlight())
            assertEquals("CN",JsonParser.parseString(exported.decodeToString()).asJsonObject["sku"].asString)
        }
        reject(json.apply { addProperty("sku","DEMO78") }.toString().toByteArray())
    }
    @Test fun resourcesMustMatchAVisibleKeyAndVariant() {
        val original=JsonParser.parseString(skin("Pastel",old).decodeToString()).asJsonObject
        val png=original.getAsJsonObject("semantic")["Command"].asString
        fun minimal(keys:String,semantic:String="{}")=(
            """{"schema":1,"id":"x","name":"demo","type":"2D","sku":"CN","keys":$keys,"semantic":$semantic}"""
        ).toByteArray()
        reject(minimal("""{"F2":{"full":"$png"}}"""))
        reject(minimal("""{"KeyJ":{"variants":{"AI":"$png"}}}"""))
        reject(minimal("{}","""{"Invalid":"$png"}"""))
        assertTrue(codec.decode(minimal("{}","""{"Command":"$png"}""")).compatible)
        assertTrue(codec.decode(minimal("""{"F2":{"variants":{"Volume":"$png"}}}""")).compatible)
    }
    @Test fun lightingBudgetRejected() {
        listOf("brightness" to 2,"periodMs" to 200,"decayMs" to -1).forEach { (name,value) ->
            reject(json.apply { getAsJsonObject("backlight").addProperty(name,value) }.toString().toByteArray())
        }
        reject(json.apply { getAsJsonObject("backlight").addProperty("mode","script") }.toString().toByteArray())
    }
}
