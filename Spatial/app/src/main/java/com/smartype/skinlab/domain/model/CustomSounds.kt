package com.smartype.skinlab.domain.model

import kotlin.random.Random

/** Canonical PCM16 wave. Bytes never contain the source URI, name, tags or cover art. */
class KeyClip internal constructor(internal val wave: ByteArray, val durationMs: Int) {
    private val hash = wave.contentHashCode()
    override fun hashCode() = hash
    override fun equals(other: Any?) = this === other ||
        (other is KeyClip && hash == other.hash && wave.contentEquals(other.wave))
}

data class CustomSounds(val normal: List<KeyClip>, val bindings: Map<String, KeyClip> = emptyMap()) {
    init {
        require(normal.size in 1..8) { "请选择 1–8 个普通键音" }
        require(bindings.size <= 78) { "单键绑定超过 78 个" }
        require((normal + bindings.values).sumOf { it.wave.size.toLong() } <= MAX_BYTES) {
            "这套键音超过 4 MiB，请使用更短的音效"
        }
    }

    // Build indices once, so a strike does no decoding, byte comparison or file access.
    internal val pool = (normal + bindings.values).distinct()
    private val normalIds = normal.map { pool.indexOf(it) }.toIntArray()
    private val boundIds = bindings.mapValues { pool.indexOf(it.value) }

    internal fun select(code: String, random: Random = Random.Default): Int =
        boundIds[code] ?: normalIds[random.nextInt(normalIds.size)]

    fun bind(code: String, clip: KeyClip?) = copy(bindings =
        if (clip == null) bindings - code else bindings + (code to clip))

    fun remove(index: Int): CustomSounds? {
        require(index in normal.indices)
        if (normal.size == 1) {
            require(bindings.isEmpty()) { "单键已绑定，请先添加替代音效或恢复内置音色" }
            return null
        }
        return copy(normal = normal.filterIndexed { i, _ -> i != index })
    }

    companion object {
        const val MAX_BYTES = 4 * 1024 * 1024
    }
}
