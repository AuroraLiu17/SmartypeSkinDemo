package com.smartype.skinlab

import com.google.gson.*
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.domain.usecase.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.random.Random

class CustomSoundsTest {
    private val layout=readTemplate(File("../creator/smartype-skin/assets/layout.json").inputStream())
    private val codec=SkinCodec(layout) { require(it.size>32) }
    private val clips=List(10) { n -> KeyWav.pcm(ByteArray(480*(n+1)) { (it+n).toByte() },24000,1) }
    private val bank=CustomSounds(clips.take(8),mapOf("Space" to clips[8],"Enter" to clips[9],"KeyX" to clips[9]))
    private val stock=FactoryFinish.defaultSkin()

    @Test fun officialDefaultsAreQuietUntilExplicitlyConfigured() {
        val first=KeyPlayback.original(stock)
        assertEquals("官方默认",stock.name)
        assertFalse(first.enabled)
        assertEquals("静音",first.title)
        assertFalse(KeyPlayback.original(codec.decode(data(null))).enabled)
        for(voice in KeySound.entries) {
            val picked=first.choose(voice)
            assertTrue(picked.enabled)
            assertEquals(voice.title,picked.title)
            val configured=stock.copy(soundOverride=voice)
            val encoded=exportData(null,configured,layout,configured.backlight)
            val reopened=codec.decode(encoded)
            assertEquals(voice,reopened.soundOverride)
            assertEquals(picked,KeyPlayback.original(reopened))
            assertFalse(KeyPlayback.original(codec.decode(exportData(encoded,reopened.copy(soundOverride=null),layout,reopened.backlight))).enabled)
        }
        assertTrue(KeyPlayback.original(stock.copy(profile="soft")).enabled)
        assertTrue(KeyPlayback.original(stock.copy(customSounds=bank)).enabled)
    }

    @Test fun builtInSelectionParksPersonalAudioAndMuteDoesNotDiscardIt() {
        val edited=KeyPlayback.original(stock).importBank(bank)
        val muted=edited.copy(enabled=false)
        assertEquals("静音",muted.title)
        assertSame(bank,muted.recordings)
        val other=muted.choose(KeySound.CHIME)
        assertNull(other.current)
        assertSame(bank,other.recordings)
        assertEquals("雪铃",other.title)
        assertEquals(bank,other.importBank(other.recordings!!).current)
        assertEquals("自定义",edited.title)
        assertThrows(IllegalArgumentException::class.java) { KeyPlayback(KeySound.LINEAR,true,null,true) }
    }
    private fun data(set:CustomSounds?=bank) = exportData(null,stock.copy(customSounds=set),layout,stock.backlight)
    private fun invalid(block:(JsonObject)->Unit) {
        val doc=JsonParser.parseString(data().decodeToString()).asJsonObject
        block(doc.getAsJsonObject("customSounds"))
        assertThrows(IllegalArgumentException::class.java) { codec.decode(doc.toString().toByteArray()) }
    }

    @Test fun factoryHasNoActiveEffectsAndRoundTripsWithoutChangingAKey() {
        val parsed=codec.decode(data(null))
        assertEquals("factory",parsed.profile)
        assertTrue(parsed.hardwareShape && parsed.threeD)
        assertNull(parsed.customSounds)
        assertEquals(Mode.OFF,parsed.backlight.mode)
        assertEquals(TrailKind.OFF,parsed.backlight.trail.kind)
        assertEquals(0f,parsed.backlight.level(17,true,17))
        assertEquals(stock.style,parsed.style)
        assertEquals(stock.body,parsed.body)
        assertEquals(stock.pad,parsed.pad)
        assertNull(parsed.padArt)
        assertTrue(parsed.keys.isEmpty())
        for(key in layout) assertEquals(stock.resolve(key,Mapping()).color,parsed.resolve(key,Mapping()).color)
    }

    @Test fun creatorExamplesOpenInTheAppAndOnlyChangeSound() {
        val base=codec.decode(File("../creator/Factory.skin.json").readBytes())
        val example=codec.decode(File("../creator/FactoryAudio.skin.json").readBytes())
        assertEquals(base,example.copy(id=base.id,name=base.name,customSounds=null))
        assertEquals(Mode.OFF,example.backlight.mode)
        assertEquals(TrailKind.OFF,example.backlight.trail.kind)
        assertTrue(example.keys.isEmpty())
        val set=requireNotNull(example.customSounds)
        assertEquals(8,set.normal.size)
        assertEquals(setOf("Space","Enter","Backspace"),set.bindings.keys)
        assertEquals(11,set.pool.size)
        for(key in layout) {
            val clip=set.pool[set.select(key.code)]
            if (key.code in set.bindings) assertEquals(set.bindings[key.code],clip)
            else assertTrue(clip in set.normal)
        }
    }

    @Test fun boundKeysAlwaysWinOtherKeysCanSelectAllEightSamples() {
        val rng=Random(2026)
        assertEquals(10,bank.pool.size)
        for(key in layout) {
            val actual=(1..512).map { bank.select(key.code,rng) }.toSet()
            val expected=when (key.code) {
                "Space" -> setOf(8)
                "Enter","KeyX" -> setOf(9)
                else -> (0..7).toSet()
            }
            assertEquals(key.code,expected,actual)
        }
        assertEquals(0,CustomSounds(clips.take(1)).select("Enter"))
        assertNull(CustomSounds(clips.take(1)).remove(0))
        assertThrows(IllegalArgumentException::class.java) { CustomSounds(clips.take(1),bank.bindings).remove(0) }
        assertTrue(bank.bind("Enter",null).select("Enter",rng) in 0..7)
    }

    @Test fun multiVariantSkinsReopenAndCanRevertToTheirBuiltInSound() {
        for(count in 1..8) {
            val set=bank.copy(normal=clips.take(count))
            val bytes=data(set)
            val parsed=codec.decode(bytes)
            assertEquals(set,parsed.customSounds)
            assertArrayEquals(bytes,exportData(bytes,parsed,layout,parsed.backlight))
            val reset=codec.decode(exportData(bytes,parsed.copy(customSounds=null),layout,parsed.backlight))
            assertNull(reset.customSounds)
        }
        for(path in listOf("src/main/assets/skins/Folio.skin.json","../examples/PlumTrio.skin.json")) {
            val bytes=File(path).readBytes()
            val parsed=codec.decode(bytes)
            val edited=exportData(bytes,parsed.copy(customSounds=bank),layout,parsed.backlight)
            val reopened=codec.decode(edited)
            assertEquals(parsed.keySound,reopened.keySound)
            assertEquals(bank,reopened.customSounds)
            assertArrayEquals(parsed.padArt,reopened.padArt)
        }
    }

    @Test fun rejectsCountTypeNamesPathsAndNonAudioInSkins() {
        invalid { it.remove("normal") }
        invalid { it.add("normal",JsonArray()) }
        invalid { it.getAsJsonArray("normal").apply { add(get(0)) } }
        invalid { it.addProperty("normal","Space") }
        invalid { it.addProperty("untrusted","url") }
        invalid { it.add("bindings",JsonArray()) }
        invalid { it.getAsJsonObject("bindings").apply { add("Return",get("Space")) } }
        for(bad in listOf("/storage/s.mp3","content://sounds/key","https://example.org/sample.ogg",
            "data:audio/wav;base64,AAAA","data:audio/wav;base64,@@","data:audio/ogg;base64,AAAA")) {
            invalid { it.getAsJsonObject("bindings").addProperty("KeyA",bad) }
            invalid { it.getAsJsonArray("normal").set(0,JsonPrimitive(bad)) }
        }
    }

    @Test fun wavMetadataNeverEntersThePoolAndLengthsAreBounded() {
        val a=clips.first().wave
        val wrapped=a.copyOfRange(0,36)+"JUNK".toByteArray()+byteArrayOf(3,0,0,0,7,8,9,0)+a.copyOfRange(36,a.size)
        wrapped[4]=(wrapped[4]+12).toByte()
        assertEquals(clips.first(),KeyWav.read(wrapped))
        for(offset in listOf(0,4,8,12,16,20,22,24,28,32,34,36,40,43)) {
            val bad=a.copyOf().apply { this[offset]=(this[offset]+3).toByte() }
            assertThrows(IllegalArgumentException::class.java) { KeyWav.read(bad) }
        }
        val max=KeyWav.pcm(ByteArray(48000*3*4),48000,2)
        assertEquals(3000,KeyWav.read(max.wave).durationMs)
        assertThrows(IllegalArgumentException::class.java) { KeyWav.pcm(ByteArray(48000*3*4+4),48000,2) }
        assertThrows(IllegalArgumentException::class.java) { CustomSounds(List(8) { max }) }
        assertThrows(IllegalArgumentException::class.java) { KeyWav.pcm(ByteArray(5),24000,1) }
        assertThrows(IllegalArgumentException::class.java) { KeyWav.pcm(ByteArray(0),24000,1) }
    }
}
