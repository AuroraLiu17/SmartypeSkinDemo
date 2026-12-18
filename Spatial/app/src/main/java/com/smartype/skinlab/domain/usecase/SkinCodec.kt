package com.smartype.skinlab.domain.usecase

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.smartype.skinlab.domain.model.*
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Base64
import java.util.zip.CRC32

const val FILE_LIMIT = 20 * 1024 * 1024

fun InputStream.boundedData(): ByteArray = use { source ->
    val buf = ByteArray(32768)
    val result = ByteArrayOutputStream()
    while (true) {
        val n = source.read(buf)
        if (n < 0) break
        require(n != 0 && result.size() + n <= FILE_LIMIT) { "文件超过 20 MiB 或无法读取" }
        result.write(buf, 0, n)
    }
    result.toByteArray()
}

fun readTemplate(stream: InputStream): List<KeySlot> = stream.bufferedReader().use {
    JsonParser.parseReader(it).asJsonObject["keys"].asJsonArray.map { raw ->
        val key = raw.asJsonObject
        val t = key["top"].asJsonArray
        val s = key["size"].asJsonArray
        KeySlot(key["code"].asString, key["label"].asString, t[0].asFloat, t[1].asFloat,
            t[2].asFloat, s[0].asFloat, s[1].asFloat)
    }.also { list -> check(list.size == 78 && list.map(KeySlot::code).distinct().size == 78) }
}

/** No paths, external URIs, scripts or arbitrary materials enter the renderer. */
class SkinCodec(layout: List<KeySlot>, private val verifyImage: (ByteArray) -> Unit) {
    private val keyMap = layout.associateBy { it.code }
    private val labels = layout.filter { it.dynamic }.associate { key ->
        key.code to listOf(Mapping(),Mapping(true,"AI"),Mapping(false,"Volume")).map { it.label(key) }.toSet()
    }

    fun decode(bytes: ByteArray): Skin {
        require(bytes.size in 1..FILE_LIMIT) { "需要 1 字节至 20 MiB 的皮肤文件" }
        val s = try {
            val text = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
            JsonReader(text.reader()).use { reader ->
                reader.strictness = Strictness.STRICT
                val value = reader.node(0, intArrayOf(12000))
                require(reader.peek() == JsonToken.END_DOCUMENT && value.isJsonObject)
                value.asJsonObject
            }
        } catch (_: Exception) {
            throw IllegalArgumentException("清单不是有效的 UTF-8 JSON，请检查字段是否重复或嵌套过深")
        }
        s.only("schema id name version author sku type keys semantic style body touchpad geometry backlight padEffect keySound customSounds")
        s.integer("schema", 1..1)
        val id = s.word("id", 64)
        require(idPattern.matches(id) && id != "stock") { "皮肤 ID 无效或已保留" }
        val name = s.word("name")
        val version = s.word("version", 24, "1.0")
        if (s.has("author")) s.word("author")
        val rawSku = s.choice("sku", "CN US UK DE JP DEMO78")
        val type = s.choice("type", "2D 3D")
        // The original DEMO78 and CN-demo templates have identical IDs, labels, centres and sizes.
        // Only migrate the legacy 2D form. Every physical key is still checked against CN below.
        require(rawSku!="DEMO78" || type=="2D") { "旧 DEMO78 仅兼容 2D 键面" }
        val sku = if(rawSku=="DEMO78") "CN" else rawSku
        val images = ImageBudget(verifyImage)
        val rules = s.dict("keys")
        require(rules.size() <= 128) { "键位过多" }
        var visual = false
        val keys = rules.entrySet().associate { (code, raw) ->
            require(idPattern.matches(code) && (sku != "CN" || code in keyMap)) { "未知物理键位 " + code.take(48) }
            require(raw.isJsonObject) { "按键规则必须是对象" }
            val rule = raw.asJsonObject.only("backgroundColor background full variants legend")
            val item = Decoration(rule.colorOrNull("backgroundColor"),
                rule.get("background")?.let { images.load(it) },
                rule.get("full")?.let { images.load(it) },
                images.map(rule.dict("variants", true)),
                rule.choice("legend", "center corner", "center") == "corner")
            if (item.color != null || item.background != null ||
                (item.full != null && keyMap[code]?.dynamic != true) ||
                item.variants.keys.any { sku!="CN" || it in labels[code].orEmpty() }) visual = true
            code to item
        }
        val semantic = images.map(s.dict("semantic"))
        val factory = type=="3D" && s.dict("geometry").get("profile")?.let {
            it.isJsonPrimitive && it.asString=="factory"
        }==true
        require(factory || visual || semantic.keys.any { label -> sku!="CN" || labels.values.any { label in it } }) { "缺少可显示的视觉资源" }
        val t = s.dict("style", true).only("color size font rim mark")
        val style = PaintStyle(t.colorOrNull("color") ?: 0xFAFBFC,
            t.integer("size", 10..24, 16), t.colorOrNull("rim"),
            t.choice("font", "sans mono serif", "sans"),
            t.choice("mark", "none bolt snow ribbon orbit", "none"))
        val light = if (!s.has("backlight")) Backlight() else {
            val b = s.dict("backlight").only("mode color brightness periodMs decayMs zone")
            val mode = b.choice("mode", "off steady breathe reactive")
            val brightness = b.number("brightness")
            require(brightness in 0.0..1.0) { "亮度须在 0 至 1 之间" }
            Backlight(Mode.valueOf(mode.uppercase()), b.color("color"), brightness.toFloat(),
                b.integer("periodMs", 1600..12000, 3200), b.integer("decayMs", 100..2000, 400),
                b.choice("zone", "legend edge both", "both"))
        }
        val trail = if (!s.has("padEffect")) { if (factory) PadEffect(TrailKind.OFF) else PadEffect() } else {
            val info=s.dict("padEffect").only("mode color fadeMs")
            val kind=TrailKind.valueOf(info.choice("mode","off silk stars").uppercase())
            PadEffect(kind,info.colorOrNull("color"),info.integer("fadeMs",150..1800,720))
        }
        val voice=if (s.has("keySound")) {
            val token=s.word("keySound")
            requireNotNull(KeySound.entries.firstOrNull { it.token==token }) { "不支持的按键音色" }
        } else null
        val result = Skin(id, name, version, sku, type, keys = keys, semantic = semantic, soundOverride=voice,
            customSounds=s["customSounds"]?.let { SoundFiles.decode(it, keyMap.keys) },
            style = style, backlight = light.copy(trail=trail))
        if (type == "2D") {
            require(listOf("body","touchpad","geometry").none(s::has)) { "2D 皮肤仅可修改键面" }
            return result
        }
        val body = s.dict("body").only("color").color("color")
        val pad = s.dict("touchpad").only("color art leftArt rightArt")
        val geo = s.dict("geometry").only("shape depthMm allKeys profile")
        geo.choice("shape", "rounded")
        geo.integer("depthMm", if(factory) 0..0 else 2..2)
        val physical = geo["allKeys"]
        require(physical != null && physical.isJsonArray) { "缺少物理键位列表" }
        val labels = physical.asJsonArray.map { e ->
            require(e.isJsonPrimitive && e.asJsonPrimitive.isString && idPattern.matches(e.asString)) { "键位格式错误" }
            e.asString
        }
        require(labels.size in 1..128 && labels.distinct().size == labels.size &&
            (sku != "CN" || labels.toSet() == keyMap.keys)) { "3D 皮肤需完整覆盖物理键且无重复" }
        return result.copy(body = body, pad = pad.color("color"),
            leftArt = pad.get("leftArt")?.let { images.load(it, true) },
            rightArt = pad.get("rightArt")?.let { images.load(it, true) },
            padArt = pad.get("art")?.let { images.load(it, true) },
            profile = geo.choice("profile", "soft typewriter factory", "soft"))
    }

    private fun JsonReader.node(depth: Int, remaining: IntArray): JsonElement {
        remaining[0]--
        require(depth <= 9 && remaining[0]>=0)
        return when (peek()) {
            JsonToken.BEGIN_OBJECT -> {
                beginObject()
                val obj = JsonObject()
                while (hasNext()) {
                    val name = nextName()
                    require(name.length <= 80 && !obj.has(name) && obj.size() < 128)
                    obj.add(name, node(depth + 1,remaining))
                }
                endObject()
                obj
            }
            JsonToken.BEGIN_ARRAY -> {
                beginArray()
                val values = JsonArray()
                while (hasNext()) {
                    require(values.size() < 128)
                    values.add(node(depth + 1,remaining))
                }
                endArray()
                values
            }
            JsonToken.NUMBER -> {
                val raw = nextString()
                require(raw.length <= 32)
                JsonPrimitive(raw.toBigDecimal())
            }
            JsonToken.STRING -> JsonPrimitive(nextString())
            else -> error("Unsupported JSON value")
        }
    }

    private class ImageBudget(val verify: (ByteArray) -> Unit) {
        private val cache = mutableMapOf<String, ByteArray>()
        private var pixels = 0L

        fun map(obj: JsonObject): Map<String, ByteArray> {
            require(obj.size() <= 64) { "语义数量超限" }
            return obj.entrySet().associate { (key, value) ->
                require(key.isNotBlank() && key.length <= 32 && !unsafe.containsMatchIn(key)) { "无效语义" }
                key to load(value)
            }
        }

        fun load(value: JsonElement, pad: Boolean = false): ByteArray {
            require(value.isJsonPrimitive && value.asJsonPrimitive.isString) { "需要内嵌图片" }
            val url = value.asString
            val jpeg = pad && url.startsWith("data:image/jpeg;base64,")
            require((jpeg || url.startsWith("data:image/png;base64,")) &&
                url.length < if (pad) 4_000_000 else 200_000) { "图片过大或格式错误" }
            return cache.getOrPut(url) {
                val data = try { Base64.getDecoder().decode(url.substringAfter(',')) }
                    catch (_: IllegalArgumentException) { throw IllegalArgumentException("图片编码无效") }
                val limit = if (pad) 2048 else 512
                val (w,h) = if (jpeg) jpegSize(data) else pngSize(data)
                pixels += w.toLong() * h
                require(w in 1..limit && h in 1..limit && pixels in 1L..8_388_608L) { "图片分辨率或总解码量超限" }
                verify(data)
                data
            }
        }

        private fun pngSize(b: ByteArray): Pair<Int,Int> {
            require(b.size >= 45 && b.int(0) == 0x89504e47.toInt() && b.int(4) == 0x0d0a1a0a &&
                b.int(8) == 13 && b.int(12) == 0x49484452) { "PNG 文件头无效" }
            var p = 8
            while (p <= b.size - 12) {
                val n = b.int(p)
                require(n in 0..b.size-p-12 && CRC32().apply { update(b,p+4,n+4) }.value.toInt() == b.int(p+8+n)) { "PNG 数据损坏" }
                val end = b.int(p+4) == 0x49454e44
                p += n + 12
                if (end && n == 0 && p == b.size) return b.int(16) to b.int(20)
            }
            throw IllegalArgumentException("PNG 文件不完整")
        }

        private fun jpegSize(b: ByteArray): Pair<Int,Int> {
            require(b.size >= 12 && b.short(0) == 0xffd8 && b.short(b.size-2) == 0xffd9) { "JPEG 文件不完整" }
            var i = 2
            while (i+9 < b.size && b.u(i) == 255) {
                val marker = b.u(i+1)
                val length = b.short(i+2)
                if (marker in 192..194) return b.short(i+7) to b.short(i+5)
                if (length < 2 || marker == 218) break
                i += length + 2
            }
            throw IllegalArgumentException("JPEG 格式错误")
        }

        private fun ByteArray.u(i: Int) = this[i].toInt() and 255
        private fun ByteArray.short(i: Int) = u(i) * 256 + u(i+1)
        private fun ByteArray.int(i: Int) = (short(i) shl 16) or short(i+2)
    }
}

private val idPattern = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}")
private val unsafe = Regex("[\\x00-\\x1F\\x7F-\\x9F\\u202A-\\u202E\\u2066-\\u2069]")
private fun JsonObject.only(list: String): JsonObject {
    val valid = list.split(' ')
    require(keySet().all { it in valid }) { "含未支持的字段，请使用声明式皮肤格式" }
    return this
}
private fun JsonObject.dict(name: String, optional: Boolean = false): JsonObject {
    val v = get(name)
    if (optional && v == null) return JsonObject()
    require(v != null && v.isJsonObject) { "$name 必须是对象" }
    return v.asJsonObject
}
private fun JsonObject.word(name: String, limit: Int = 48, default: String? = null): String {
    val v = get(name) ?: return default ?: throw IllegalArgumentException("缺少 $name")
    require(v.isJsonPrimitive && v.asJsonPrimitive.isString && v.asString.isNotBlank() &&
        v.asString.length <= limit && !unsafe.containsMatchIn(v.asString)) { "$name 格式无效" }
    return v.asString
}
private fun JsonObject.choice(name:String, options:String, default:String? = null) =
    word(name, 48, default).also { require(it in options.split(' ')) { "$name 取值无效" } }
private fun JsonObject.number(name: String): Double {
    val v = get(name)
    require(v != null && v.isJsonPrimitive && v.asJsonPrimitive.isNumber && v.asDouble.isFinite()) { "$name 必须为数字" }
    return v.asDouble
}
private fun JsonObject.integer(name: String, range: IntRange, default: Int? = null): Int {
    if (default != null && !has(name)) return default
    val n = number(name)
    require(n == n.toInt().toDouble() && n.toInt() in range) { "$name 须为 $range 范围内的整数" }
    return n.toInt()
}
private fun JsonObject.color(name: String) = word(name, 7).also {
    require(it.matches(Regex("#[0-9a-fA-F]{6}"))) { "$name 需要 #RRGGBB 颜色" }
}.substring(1).toInt(16)
private fun JsonObject.colorOrNull(name: String) = if (has(name)) color(name) else null
