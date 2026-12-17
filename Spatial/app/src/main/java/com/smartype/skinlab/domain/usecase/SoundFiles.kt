package com.smartype.skinlab.domain.usecase

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.smartype.skinlab.domain.model.CustomSounds
import com.smartype.skinlab.domain.model.KeyClip
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** Only bounded PCM crosses the skin boundary. No platform codec runs on a skin's contents. */
object KeyWav {
    const val SECONDS = 3
    const val MAX_WAVE = 44 + 48000 * 2 * 2 * SECONDS
    fun pcm(samples: ByteArray, rate: Int, channels: Int): KeyClip {
        require(rate in 8000..48000 && channels in 1..2) { "需要 8–48 kHz 的单声道或双声道音效" }
        val align = channels * 2
        require(samples.isNotEmpty() && samples.size % align == 0) { "音频数据不完整" }
        require(samples.size <= SECONDS * rate * align) { "每段按键音效最长 3 秒" }
        val wav = ByteBuffer.allocate(44 + samples.size).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray()).putInt(wav.capacity() - 8).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate).putInt(rate * align)
            .putShort(align.toShort()).putShort(16).put("data".toByteArray()).putInt(samples.size).put(samples)
        return KeyClip(wav.array(), ((samples.size / align * 1000 + rate/2) / rate).coerceAtLeast(1))
    }

    fun read(bytes: ByteArray): KeyClip {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(bytes.size >= 44 && buf.int == 0x46464952 && buf.int == bytes.size - 8 &&
            buf.int == 0x45564157) { "WAV 文件头或长度错误" }
        var rate = 0
        var channels = 0
        var audio: ByteArray? = null
        while (buf.hasRemaining()) {
            require(buf.remaining() >= 8) { "WAV 数据块不完整" }
            val tag = buf.int
            val n = buf.int
            require(n in 0..buf.remaining() && n + (n and 1) <= buf.remaining()) { "WAV 数据长度错误" }
            val end = buf.position() + n + (n and 1)
            when (tag) {
                0x20746d66 -> { // fmt
                    require(rate == 0 && n >= 16 && buf.short.toInt() == 1) { "皮肤中的 WAV 需为 PCM 16 位" }
                    channels = buf.short.toInt()
                    rate = buf.int
                    require(rate in 8000..48000 && channels in 1..2 && buf.int == rate * channels * 2 &&
                        buf.short.toInt() == channels * 2 && buf.short.toInt() == 16) { "需要 8–48 kHz、单或双声道的 PCM 16 位 WAV" }
                }
                0x61746164 -> { // data
                    require(audio == null && rate > 0 && n in 1..MAX_WAVE - 44) { "音频为空、过长或包含重复数据" }
                    audio = ByteArray(n).also { buf.get(it) }
                }
            }
            buf.position(end)
        }
        return pcm(requireNotNull(audio) { "缺少 WAV 采样数据" }, rate, channels)
    }
}

object SoundFiles {
    private const val PREFIX = "data:audio/wav;base64,"
    fun encode(sounds: CustomSounds): JsonObject {
        fun url(clip: KeyClip) = PREFIX + Base64.getEncoder().encodeToString(clip.wave)
        return JsonObject().apply {
            add("normal", JsonArray().also { arr -> sounds.normal.forEach { arr.add(url(it)) } })
            add("bindings", JsonObject().also { obj ->
                sounds.bindings.forEach { (code, clip) -> obj.addProperty(code, url(clip)) }
            })
        }
    }

    fun decode(value: JsonElement, validCodes: Set<String>): CustomSounds {
        require(value.isJsonObject) { "customSounds 必须是对象" }
        val obj = value.asJsonObject
        require(obj.keySet().all { it == "normal" || it == "bindings" }) { "存在未知音效字段" }
        val group = obj["normal"]
        require(group?.isJsonArray == true && group.asJsonArray.size() in 1..8) { "普通键音应有 1–8 个" }
        val map = obj["bindings"] ?: JsonObject()
        require(map.isJsonObject && map.asJsonObject.keySet().all { it in validCodes }) { "单键绑定中有未知物理按键" }
        var used = 0
        fun clip(v: JsonElement): KeyClip {
            require(v.isJsonPrimitive && v.asJsonPrimitive.isString) { "键音必须为内嵌 WAV" }
            val text = v.asString
            require(text.startsWith(PREFIX) && text.length <= PREFIX.length + (KeyWav.MAX_WAVE + 2) / 3 * 4) {
                "仅接受不超过 3 秒的内嵌 WAV 音效"
            }
            val data = try { Base64.getDecoder().decode(text.substring(PREFIX.length)) }
                catch (_: IllegalArgumentException) { throw IllegalArgumentException("键音编码无效") }
            used += data.size
            require(used <= CustomSounds.MAX_BYTES) { "音效总大小超过 4 MiB" }
            return KeyWav.read(data)
        }
        return CustomSounds(group.asJsonArray.map(::clip),
            map.asJsonObject.entrySet().associate { (key, raw) -> key to clip(raw) })
    }
}
