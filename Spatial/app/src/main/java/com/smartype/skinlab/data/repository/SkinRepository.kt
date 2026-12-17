package com.smartype.skinlab.data.repository

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.gson.JsonParser
import com.smartype.skinlab.platform.AudioImport
import android.util.AtomicFile
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.domain.usecase.*
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

data class Entry(val token: String, val skin: Skin, val bundled: Boolean = false,
                 val playback: KeyPlayback = KeyPlayback.original(skin)) {
    val sounds get() = playback.current
}
data class Library(val items: List<Entry>, val active: Entry, val light: Backlight, val warning: String? = null)
data class Candidate(val entry: Entry, val raw: ByteArray, val file: File? = null)

/** Methods that read a document, decode a bitmap, or update storage run on IO. */
class SkinRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("skin-v1", Context.MODE_PRIVATE)
    // Respect an old explicit mute on upgrades. The former global ON must not opt stock in.
    private val legacyEnabled = context.getSharedPreferences("controls", Context.MODE_PRIVATE)
        .getBoolean("sound",true)
    private val directory = File(context.filesDir, "wardrobe")
    private val inbox get() = context.getExternalFilesDir("inbox")
    val layout by lazy { readTemplate(context.assets.open("layout.json")) }
    private val codec by lazy {
        SkinCodec(layout) { source ->
            val bytes = source.size
            val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(source, 0, bytes, info)
            require(info.outWidth in 1..2048 && info.outHeight in 1..2048 &&
                info.outMimeType in setOf("image/jpeg", "image/png")) { "无法读取图片或超过解码预算" }
            val bitmap = BitmapFactory.decodeByteArray(source, 0, bytes)
            requireNotNull(bitmap) { "图片解码失败" }
            bitmap.recycle()
        }
    }
    private val stock = Entry("stock", FactoryFinish.defaultSkin(), true)
    private val sampleFiles = listOf("Pikachu", "Noel", "Folio", "Aurora")
    private val bundled by lazy {
        listOf(stock) + sampleFiles.map { name ->
            read(context.assets.open("skins/$name.skin.json")).entry.copy(bundled = true)
        }
    }

    private fun read(source: InputStream): Candidate {
        val raw = source.boundedData()
        return Candidate(Entry(fingerprint(raw), codec.decode(raw)), raw)
    }

    private fun path(token: String) = File(directory, "$token.skin.json")
    private fun ref(key: String) = prefs.getString(key, null)
    private fun resolve(token: String?): Entry? {
        bundled.firstOrNull { it.token == token }?.let { return it }
        if (token == null || !token.matches(Regex("[0-9a-f]{64}"))) return null
        return runCatching { read(path(token).inputStream()).entry.takeIf { it.token == token } }.getOrNull()
    }

    private fun latest() = prefs.all.filterKeys { it.startsWith("import:") }.values.filterIsInstance<String>()
    @Synchronized
    fun open(): Library {
        inbox?.mkdirs()
        val tokens = latest()
        val own = tokens.mapNotNull(::resolve).distinctBy { it.token }.filterNot { it.bundled }
        val current = ref("active") ?: stock.token
        var audioWarning=false
        fun restored(entry: Entry): Entry = try { loadVoice(entry) }
            catch (_: Exception) { audioWarning=true;entry }
        val items = (bundled + own).map(::restored)
        // An earlier applied revision is independently retained until explicit confirmation.
        val active = (items.find { it.token == current } ?: resolve(current)?.let(::restored))?.takeIf { it.skin.compatible }
        val safe = active ?: items.first()
        val light = safe.skin.backlight
        val saved = if (active == null || (safe.token=="stock" && !prefs.getBoolean("factoryV1",false))) light else light.copy(
            mode = Mode.entries.find { it.name == ref("light") } ?: light.mode,
            color = prefs.getInt("color", light.color).takeIf { it in 0..0xFFFFFF } ?: light.color,
            zone = ref("zone")?.takeIf { it in setOf("edge","legend","both") } ?: light.zone,
            brightness = prefs.getFloat("brightness", light.brightness).coerceIn(0f,1f),
            trail=PadEffect(TrailKind.entries.firstOrNull { it.name==ref("trail") } ?: light.trail.kind,
                prefs.getInt("trailColor",light.trail.color ?: -1).takeIf { it in 0..0xffffff },
                prefs.getInt("fade",light.trail.fadeMs).coerceIn(150,1800)))
        val warning = when {
            active == null -> "已应用的文件不可读，已恢复官方默认"
            audioWarning -> "有自定义键音不可读，已回到皮肤原声"
            tokens.size > own.size -> "已略过不可读的历史皮肤"
            else -> null
        }
        return Library((items + safe).distinctBy { it.token }, safe, saved, warning)
    }

    fun fromUri(uri: Uri): Candidate {
        require(uri.scheme == "content") { "仅接受系统文件选择器返回的文档" }
        return read(requireNotNull(context.contentResolver.openInputStream(uri)) { "无法读取所选文件" })
    }

    internal fun soundFiles(): List<File> = inbox?.listFiles { f ->
        f.isFile && f.extension.lowercase() in AudioImport.extensions && f.canonicalFile.parentFile == inbox?.canonicalFile
    }?.sortedByDescending { it.lastModified() }?.take(128).orEmpty()

    internal fun audio(uri: Uri): KeyClip {
        require(uri.scheme=="content") { "请从系统文档中选择音效文件" }
        return AudioImport.read(requireNotNull(context.contentResolver.openInputStream(uri)) { "无法读取所选音效" })
    }
    internal fun audio(file: File): KeyClip {
        require(file in soundFiles()) { "音频已移动，请刷新收件箱" }
        return AudioImport.read(file.inputStream())
    }

    fun inboxFiles(): List<File> = inbox?.listFiles { f -> f.isFile && f.name.endsWith(".skin.json", true) }
        ?.filter { it.canonicalFile.parentFile == inbox?.canonicalFile }
        ?.sortedByDescending { it.lastModified() }?.take(24).orEmpty()

    fun fromInbox(file: File): Candidate {
        require(file in inboxFiles()) { "文件已移动，请重新扫描" }
        return read(file.inputStream()).copy(file = file)
    }

    fun export(entry: Entry, light: Backlight, destination: Uri?): String? {
        val bytes=when {
            entry.token==stock.token -> null
            entry.bundled -> {
                val name=sampleFiles[bundled.indexOfFirst { it.token==entry.token }-1]
                context.assets.open("skins/$name.skin.json").boundedData()
            }
            else -> path(entry.token).inputStream().boundedData()
        }
        require(bytes==null || fingerprint(bytes)==entry.token) { "源文件已改变，请重新导入" }
        val play=entry.playback
        val voice=when {
            entry.skin.profile=="factory" && !play.enabled && entry.sounds==null -> null
            entry.skin.profile=="factory" && play.enabled && entry.sounds==null -> play.voice
            entry.skin.keySound!=play.voice -> play.voice
            else -> entry.skin.soundOverride
        }
        // Never export a parked recording bank when the user picked a built-in voice.
        val chosen=entry.skin.copy(customSounds=entry.sounds,soundOverride=voice)
        val payload=exportData(bytes,chosen,layout,light)
        val checked=codec.decode(payload)
        check(checked.backlight==light && checked.customSounds==entry.sounds && checked.keySound==chosen.keySound && KeyPlayback.original(checked).enabled==KeyPlayback.original(chosen).enabled) { "导出校验失败" }
        if (destination!=null) {
            require(destination.scheme=="content") { "请使用系统保存位置" }
            checkNotNull(context.contentResolver.openOutputStream(destination,"wt")) { "无法写入所选文件" }
                .use { it.write(payload) }
            return null
        }
        val dir=checkNotNull(inbox) { "收件箱不可用" }.apply { mkdirs() }
        val out=File(dir,checked.id+"-"+fingerprint(payload).take(8)+".skin.json")
        if (out.exists()) {
            require(out.inputStream().boundedData().contentEquals(payload)) { "已有同名文件，请先移走" }
        } else {
            val tmp=File.createTempFile("export-", ".tmp",dir)
            try {
                tmp.writeBytes(payload)
                check(!out.exists() && tmp.renameTo(out)) { "保存失败" }
            } finally { if (tmp.exists()) tmp.delete() }
        }
        return out.name
    }

    @Synchronized
    fun save(candidate: Candidate): Entry {
        val next = candidate.entry
        bundled.find { it.token == next.token }?.let { return it }
        val key = "import:" + next.skin.id
        val previous = ref(key)
        // Keep the active file intact even when replacing an ID with an incompatible revision.
        require(previous != null || latest().size < 24) { "已达 24 个导入名额，请先移除一份旧皮肤" }
        directory.mkdirs()
        val file = path(next.token)
        val used = (latest() + listOfNotNull(ref("active"))).distinct().sumOf { path(it).length() }
        require(used + (if (file.exists()) 0 else candidate.raw.size) <= 64L * 1024 * 1024) { "皮肤库已满，请先移除旧皮肤" }
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(candidate.raw)
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
        check(prefs.edit().putString(key, next.token).commit()) { "无法更新皮肤库" }
        discardIfUnused(previous)
        return next
    }

    @Synchronized
    fun apply(entry: Entry, light: Backlight) {
        require(entry.skin.compatible) { "当前实验仅能应用中规布局" }
        val previous = ref("active")
        val voiceKey="voice:"+entry.token
        val oldVoice=ref(voiceKey)
        val newVoice=saveVoice(entry)
        val editor=prefs.edit().putString(voiceKey,newVoice)
            .putString("tone:"+entry.token,entry.playback.voice.token)
            .putBoolean("enabled:"+entry.token,entry.playback.enabled)
            .putBoolean("recordings:"+entry.token,entry.playback.useRecordings)
        if (entry.token=="stock") editor.putBoolean("factoryV1",true)
        check(editor.putString("active", entry.token).putString("light", light.mode.name)
            .putInt("color",light.color).putString("zone",light.zone)
            .putString("trail",light.trail.kind.name).putInt("trailColor",light.trail.color ?: -1)
            .putInt("fade",light.trail.fadeMs).putFloat("brightness", light.brightness).commit()) { "无法保存应用状态" }
        discardVoice(oldVoice)
        discardIfUnused(previous)
    }

    @Synchronized
    fun remove(entry: Entry) {
        require(!entry.bundled && ref("active") != entry.token) { "当前使用的皮肤需先切换再移除" }
        val key = "import:" + entry.skin.id
        if (ref(key) == entry.token) check(prefs.edit().remove(key).commit())
        discardIfUnused(entry.token)
    }

    private fun fingerprint(raw: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(raw).joinToString("") { "%02x".format(it) }

    // An applied edit is private to the source document. Only an explicit export embeds it.
    private val voices = File(context.filesDir,"key-voices")
    private fun voiceFile(hash: String): File {
        require(hash.matches(Regex("[0-9a-f]{64}")))
        return File(voices,"$hash.json")
    }

    private fun loadVoice(item: Entry): Entry {
        val id=item.token
        val bank=when(val hash=ref("voice:"+id)) {
            null -> item.skin.customSounds
            "builtin" -> null
            else -> {
                val bytes=voiceFile(hash).inputStream().boundedData()
                check(fingerprint(bytes)==hash)
                SoundFiles.decode(JsonParser.parseString(bytes.decodeToString()),layout.map { it.code }.toSet())
            }
        }
        val original=KeyPlayback.original(item.skin,bank)
        val named=ref("tone:"+id)
        val voice=KeySound.entries.firstOrNull { it.token==named } ?: original.voice
        val playback=original.copy(voice=voice,
            enabled=prefs.getBoolean("enabled:"+id,legacyEnabled && original.enabled),
            useRecordings=bank!=null && prefs.getBoolean("recordings:"+id,true))
        // Preserve the canonical bundled entry on reload if nothing was overridden.
        return if(playback==item.playback) item else item.copy(playback=playback)
    }

    private fun saveVoice(entry: Entry): String? {
        val set=entry.playback.recordings
        if (set==entry.skin.customSounds) return null
        if (set==null) return "builtin"
        require(set.bindings.keys.all { name -> layout.any { it.code==name } }) { "未知的键音绑定" }
        val bytes=SoundFiles.encode(set).toString().encodeToByteArray()
        val hash=fingerprint(bytes)
        val file=voiceFile(hash)
        if(file.exists() && file.readBytes().contentEquals(bytes)) return hash
        voices.mkdirs()
        val used=voices.listFiles().orEmpty().sumOf { it.length() }
        require(used+bytes.size<=32L*1024*1024) { "键音库已满，可先恢复其他皮肤的内置键音" }
        val atomic=AtomicFile(file)
        val stream=atomic.startWrite()
        try {
            stream.write(bytes)
            atomic.finishWrite(stream)
        } catch(e: Exception) { atomic.failWrite(stream); throw e }
        return hash
    }
    private fun discardVoice(hash: String?) {
        if(hash!=null && hash!="builtin" && hash !in prefs.all.values && hash.matches(Regex("[0-9a-f]{64}")))
            voiceFile(hash).delete()
    }

    // Only remove superseded, app-private, content-addressed copies. Never touch a source document.
    private fun discardIfUnused(token: String?) {
        if (token != null && token.matches(Regex("[0-9a-f]{64}")) &&
            token != ref("active") && token !in latest() && bundled.none { it.token == token }) {
            val key="voice:$token"
            val sound=ref(key)
            if(prefs.edit().remove(key).remove("tone:$token").remove("enabled:$token")
                    .remove("recordings:$token").commit()) discardVoice(sound)
            path(token).delete()
        }
    }
}
