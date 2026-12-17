package com.smartype.skinlab.ui.lab

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smartype.skinlab.data.repository.*
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.platform.KeyAudio
import com.smartype.skinlab.render.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

internal enum class Shelf { NAV, SKINS, FILES, LAYOUT, VOICES, SOUNDS, LIGHT, COLOR, TRAIL, TRAIL_COLOR, ENV, FIT }

internal data class PreparedSkin(val entry:Entry,val light:Backlight,val mapping:Mapping,
    val artwork:Artwork,val geometry:CapGeometry,val keepSounds:Boolean=false)

internal class LabViewModel(private val app: Context, private val repository: SkinRepository) : ViewModel() {
    private val preferences = app.getSharedPreferences("controls",Context.MODE_PRIVATE)
    var entries by mutableStateOf<List<Entry>>(emptyList())
        private set
    var selected by mutableStateOf<Entry?>(null)
        private set
    var active by mutableStateOf<Entry?>(null)
        private set
    private var savedLight = Backlight()
    var light by mutableStateOf(Backlight())
        private set
    var mapping by mutableStateOf(Mapping())
        private set
    var art by mutableStateOf<Artwork?>(null)
        private set
    var layout = listOf<KeySlot>()
        private set
    var playback by mutableStateOf(KeyPlayback.original(FactoryFinish.defaultSkin()))
        private set
    val sound get()=playback.enabled
    val sounds get()=playback.current
    val recordings get()=playback.recordings
    private var editingOriginal:KeyPlayback?=null
    var editSounds by mutableStateOf(false)
    var bindingKey by mutableStateOf("Space")
        private set
    var soundFiles by mutableStateOf<List<File>?>(null)
        private set
    var soundTarget by mutableStateOf<String?>(null)
        private set
    private var voiceRevision=0L
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf("正在加载皮肤…")
    var inbox by mutableStateOf<List<File>?>(null)
    var inspect by mutableStateOf<String?>(null)
        private set
    var surround by mutableStateOf(Surround.MIXED)
    var changeSurround: Surround? = null
    var reopenView: DeskBookmark? = null
    var openEnvironment by mutableStateOf(false)
    var immersionReading by mutableIntStateOf(-1)
    var finish by mutableStateOf(Finish.ORIGINAL)
    var studio by mutableStateOf(StudioLight.ROOM)
    var tracked by mutableStateOf(false)
    var trackingAvailable by mutableStateOf(false)
    var inStage by mutableStateOf(false)
    var libraryResumed by mutableStateOf(false)
    var requestStage by mutableStateOf(false)
    var requestClose by mutableStateOf(false)
    var stageReady by mutableStateOf(false)
    var stageError by mutableStateOf<String?>(null)
    var stageBusy by mutableStateOf(false)
        private set
    var stageNote by mutableStateOf<String?>(null)
    var shelf by mutableStateOf(Shelf.NAV)
    private var uvStage:UvFrame?=null
    private var switchJob:Job?=null
    private var pendingSkin:PreparedSkin?=null
    val padInput=com.smartype.skinlab.platform.PadInput()

    fun stageStarted(uv:UvFrame) {
        uvStage=uv
        stageNote=null
        shelf=if(openEnvironment) Shelf.ENV else Shelf.NAV
    }

    fun stageEnded() {
        switchJob?.cancel()
        switchJob=null
        uvStage=null
        pendingSkin=null
        stageBusy=false
        stageNote=null
        shelf=Shelf.NAV
        if(changeSurround==null) padInput.leaveSpace() else padInput.release()
    }

    fun previewSkin(entry:Entry, labels:Mapping=mapping, effect:Backlight?=null) {
        val uv=uvStage ?: return
        if(!inStage || !stageReady || requestClose || stageBusy || !entry.skin.compatible) return
        if(entries.none { it.token==entry.token }) return
        val chosen=effect ?: if(entry.token==active?.token) savedLight else entry.skin.backlight
        if(entry.token==selected?.token && chosen==light && labels==mapping && (effect!=null || entry.playback==playback)) return
        val keepSounds=effect!=null && entry.token==selected?.token
        stageNote=null
        stageBusy=true
        val slots=layout
        switchJob=viewModelScope.launch {
            try {
                val next=withContext(Dispatchers.Default) {
                    drawing.withLock {
                        ensureActive()
                        val skin=entry.skin.copy(backlight=chosen)
                        val image=ArtworkMaker(skin,labels).prepare(slots)
                        ensureActive()
                        PreparedSkin(entry,chosen,labels,image,CapGeometry(slots,skin,uv),keepSounds)
                    }
                }
                ensureActive()
                if(uvStage===uv) pendingSkin=next
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) {
                Log.w("Smartype","Stage skin rejected: "+e.javaClass.simpleName)
                if(uvStage===uv) rejectSkin()
            }
        }
    }

    fun preparedSkin():PreparedSkin?=pendingSkin.also { pendingSkin=null }
    fun rejectSkin() {
        stageNote="切换失败，已保留原皮肤"
        stageBusy=false
    }

    fun acceptSkin(next:PreparedSkin) {
        clearInput()
        selected=next.entry
        if(!next.keepSounds) selectSounds(next.entry)
        mapping=next.mapping
        light=next.light
        art=next.artwork
        stageBusy=false
        message="已预览 "+next.entry.skin.name
    }

    fun changeLayout(labels:Mapping) {
        selected?.let { previewSkin(it,labels,light) }
    }

    fun importInSpace(file:File, done:()->Unit) {
        if(!inStage || stageBusy) return
        val owner=uvStage ?: return
        stageNote=null
        work("正在校验…") {
            try {
                val (entry,library)=withContext(Dispatchers.IO) {
                    val item=repository.save(repository.fromInbox(file))
                    item to repository.open()
                }
                install(library)
                if(uvStage===owner) {
                    if(entry.skin.compatible) previewSkin(library.items.first { it.token==entry.token })
                    else stageNote="已导入，"+entry.skin.sku+" 不适配中规键盘"
                    done()
                }
            } catch(stop:CancellationException) { throw stop }
            catch(failure:Exception) {
                if(uvStage===owner) stageNote="导入失败，请检查文件或剩余名额"
            }
        }
    }

    fun stageInbox(done:(List<File>)->Unit) {
        val owner=uvStage ?: return
        work("正在读取收件箱…") {
            val found=withContext(Dispatchers.IO) { repository.inboxFiles() }
            if(uvStage===owner) done(found)
        }
    }

    fun switchSurround(next:Surround) {
        if(!stageReady || !inStage || requestClose || stageBusy || busy) return
        changeSurround=next
        requestClose=true
    }

    fun openSpace(physical: Boolean) {
        // confirm() can request the Stage before its IO guard drops. The screen
        // consumes this request only after the operation completes and resumes.
        if (art == null || selected?.skin?.compatible != true || inStage) return
        stageError = null
        requestClose = false
        tracked = physical
        requestStage = true
    }
    var motionVersion by mutableIntStateOf(0)
        private set
    val presses = Presses(78)
    var response: ResponseSample? = null
    private var preparing: Job? = null
    private val drawing = Mutex()
    private var demo: Job? = null
    private var audio: KeyAudio? = null
    private var owners = 0
    private var index = emptyMap<String,Int>()
    val dirty get() = selected?.token != active?.token || light != savedLight || playback != selected?.playback
    val eligible get() = selected?.skin?.compatible == true && art != null && !busy

    init { reload() }

    private fun work(start: String, action: suspend ()->Unit) {
        if (busy) return
        busy=true
        message=start
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message=if(e is IllegalArgumentException || e is IllegalStateException) e.message?.take(72) ?: "格式错误"
                    else "无法读取或保存文件，请检查文件和空间"
                if(inStage) stageNote=message
                Log.w("Smartype","Operation rejected: "+ e.javaClass.simpleName)
            } finally { busy=false }
        }
    }

    fun reload() = work("正在加载皮肤…") {
        requestStage=false
        val library=withContext(Dispatchers.IO) { repository.open() }
        layout=repository.layout
        index=layout.mapIndexed { i,k -> k.code to i }.toMap()
        install(library)
        choose(library.active)
        message=library.warning ?: "点按键帽或使用实体键盘试打"
    }

    private fun install(lib: Library) {
        entries=lib.items
        active=lib.active
        savedLight=lib.light
    }

    fun choose(item: Entry) {
        if(inStage) { previewSkin(item);return }
        requestStage=false
        reopenView=null
        openEnvironment=false
        clearInput()
        selected=item
        selectSounds(item)
        light=if(item.token==active?.token) savedLight else item.skin.backlight
        message=if(item.skin.compatible) "点按键帽可查看键位和匹配来源" else "已保存，当前仅支持中规 CN 布局"
        prepare()
    }

    fun configure(next: Mapping) {
        if(inStage) { changeLayout(next);return }
        mapping=next
        clearInput()
        prepare()
    }

    private fun prepare() {
        preparing?.cancel()
        art=null
        val entry=selected ?: return
        if (!entry.skin.compatible) return
        val labels=mapping
        val skin=entry.skin.copy(backlight=entry.skin.backlight.copy(zone=light.zone))
        preparing=viewModelScope.launch {
            try {
                val candidate=withContext(Dispatchers.Default) {
                    drawing.withLock {
                        ensureActive()
                        ArtworkMaker(skin,labels).prepare(layout)
                    }
                }
                ensureActive()
                if (entry===selected && labels==mapping) art=candidate
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Smartype","Cannot render",e)
                message="皮肤预览失败，已保留之前的设置"
            }
        }
    }

    fun setMode(mode: Mode) { stageNote=null;light=light.copy(mode=mode) }
    fun brightness(value: Float) { stageNote=null;light=light.copy(brightness=value.coerceIn(0f,1f)) }
    fun lampColor(value:Int) { stageNote=null;light=light.copy(color=value and 0xffffff) }
    fun trail(value:PadEffect) {
        stageNote=null
        if(value.kind==TrailKind.OFF) padInput.release()
        light=light.copy(trail=value)
    }
    fun nextColor() {
        val original=selected?.skin?.backlight?.color ?: return
        val colors=listOf(original,0xFFECC1,0xFF824E,0xF25FB7,0xB190FF,0x36E4FF,0x73FFAC).distinct()
        light=light.copy(color=colors[(colors.indexOf(light.color)+1)%colors.size])
    }
    fun nextZone() {
        val next=light.copy(zone=when(light.zone) { "edge" -> "legend"; "legend" -> "both"; else -> "edge" })
        if(inStage) { selected?.let { previewSkin(it,mapping,next) };return }
        light=next
        prepare()
    }
    fun soundOn(enable: Boolean) {
        if(!eligible || stageBusy || sound==enable) return
        updatePlayback(playback.copy(enabled=enable))
        soundMessage(if(enable) "键音已开启 · "+voiceName else "当前皮肤已静音")
    }

    fun selectVoice(voice:KeySound) {
        if(!eligible || stageBusy) return
        updatePlayback(playback.choose(voice))
        soundMessage("已选"+voice.title+"，可试打，应用后保存")
    }

    fun selectRecordings() {
        if(!eligible || stageBusy) return
        val bank=recordings ?: return
        updatePlayback(playback.importBank(bank))
        soundMessage("已选自定义录音，应用后保存")
    }

    fun restoreVoice() {
        if(!eligible || stageBusy) return
        val skin=selected?.skin ?: return
        val original=KeyPlayback.original(skin)
        updatePlayback(if(original.recordings==null) original.copy(recordings=recordings) else original)
        soundMessage("已恢复皮肤默认键音 · "+voiceName)
    }

    fun confirm(after: ()->Unit = {}) {
        val entry=selected ?: return
        if (!eligible || stageBusy) return
        val state=light
        val preview=entry.copy(playback=playback)
        work("正在应用…") {
            val library=withContext(Dispatchers.IO) { repository.apply(preview,state); repository.open() }
            install(library)
            if(selected?.token==entry.token) selected=library.active
            preferences.edit().putBoolean("seen",true).apply()
            message="已应用 " + entry.skin.name
            after()
        }
    }

    fun reset() {
        if (busy) return
        val stock=entries.firstOrNull { it.skin.id=="stock" } ?: return
        val original=stock.copy(playback=KeyPlayback.original(stock.skin).copy(recordings=stock.playback.recordings))
        mapping=Mapping()
        choose(original)
        light=original.skin.backlight
        work("正在恢复…") {
            val lib=withContext(Dispatchers.IO) { repository.apply(original,original.skin.backlight); repository.open() }
            install(lib)
            preferences.edit().putBoolean("seen",true).apply()
            message="已恢复官方默认，导入的皮肤仍在库中"
        }
    }

    fun removeCurrent() {
        val entry=selected ?: return
        work("正在移除…") {
            val lib=withContext(Dispatchers.IO) { repository.remove(entry);repository.open() }
            install(lib)
            choose(lib.active)
            message="已从皮肤库移除，源文件未改动"
        }
    }

    fun scan() = work("正在查找导入文件…") {
        val found=withContext(Dispatchers.IO) { repository.inboxFiles() }
        inbox=found
        message=if(found.isEmpty()) "收件箱为空，可从电脑发送 .skin.json" else "选择要导入的文件"
    }

    fun document(uri: Uri) = import { repository.fromUri(uri) }
    fun export(uri: Uri?, token: String?) {
        val entry=selected
        if (entry == null || entry.token!=token || !eligible) {
            message="当前预览已变化，请重新导出"
            return
        }
        val lightSnapshot=light
        val preview=entry.copy(playback=playback)
        work("正在打包皮肤…") {
            val inboxName=withContext(Dispatchers.IO) {
                repository.export(preview,lightSnapshot,uri)
            }
            message=if(inboxName==null) "外观、灯效和键音已导出" else "系统保存器不可用，已放入收件箱 " + inboxName
        }
    }
    fun take(file: File) = import { repository.fromInbox(file) }
    private fun import(read: ()->Candidate) {
        inbox=null
        work("正在校验皮肤…") {
            val (item,lib)=withContext(Dispatchers.IO) {
                val entry=repository.save(read())
                entry to repository.open()
            }
            install(lib)
            choose(lib.items.first { it.token == item.token })
            message=when {
                !item.skin.compatible -> "已导入 " + item.skin.sku + "，无法应用到 CN"
                item.bundled -> "与内置样例一致，已选中 " + item.skin.name
                else -> "已导入 " + item.skin.name + "，确认后应用"
            }
            Log.i("Smartype","Import validated • bundled="+item.bundled+" compatible="+item.skin.compatible)
        }
    }

    private fun selectSounds(entry: Entry) {
        soundFiles=null
        editSounds=false
        bindingKey="Space"
        editingOriginal=null
        updatePlayback(entry.playback)
    }

    private fun updatePlayback(value:KeyPlayback) {
        clearInput()
        playback=value
        voiceRevision++
        if(!sound) {
            audio?.close()
            audio=null
        } else if(audio==null) attachAudio()
        else audio?.prepare(keySound,sounds)
    }

    private fun soundMessage(text: String) {
        message=text
        if(inStage) stageNote=text
    }

    fun startSoundEdit() {
        editingOriginal=playback
        soundFiles=null
        inbox=null
        if(inStage) shelf=Shelf.SOUNDS else editSounds=true
        soundMessage("选择内置音色，或添加普通录音后给单键配音")
    }

    fun closeSoundEdit(revert: Boolean=false) {
        if(revert && busy) return
        soundFiles=null
        if(revert) {
            (editingOriginal ?: selected?.playback)?.let { updatePlayback(it) }
            soundMessage("已撤销本次键音修改")
        }
        editingOriginal=null
        editSounds=false
        if(inStage) { shelf=Shelf.LAYOUT; stageNote=null }
    }

    fun useSounds(value: CustomSounds?, note: String = "键音已更改，应用后保存") {
        val skin=selected?.skin ?: return
        val next=if(value==null) KeyPlayback.original(skin,null) else playback.importBank(value)
        updatePlayback(next)
        soundMessage(note)
    }

    fun removeSound(index: Int) {
        if(busy) return
        val set=recordings ?: return
        try {
            val remaining=set.remove(index)
            val skin=selected?.skin ?: return
            updatePlayback(if(remaining==null && playback.useRecordings) KeyPlayback.original(skin,null)
                else playback.copy(recordings=remaining))
            soundMessage("已移除录音，应用后保存")
        }
        catch(e: IllegalArgumentException) { soundMessage(e.message ?: "请保留一个普通键音") }
    }

    fun unbind() {
        if(busy) return
        val set=recordings ?: return
        updatePlayback(playback.copy(recordings=set.bind(bindingKey,null)))
        soundMessage("已解除单键绑定，此键改用随机普通键音")
    }

    fun target(code: String) {
        if(!busy && code in index) bindingKey=code
    }
    fun keyTitle(code: String) = when(code) {
        "Space" -> "空格"
        "Enter" -> "回车"
        "Backspace" -> "退格"
        "ShiftLeft" -> "左 Shift"
        "ShiftRight" -> "右 Shift"
        "AltLeft" -> "左 Alt"
        "AltRight" -> "右 Alt"
        "ControlLeft" -> "左 Ctrl"
        "ControlRight" -> "右 Ctrl"
        else -> index[code]?.let { layout[it].label } ?: code
    }

    fun listen(clip: KeyClip) {
        if(sounds==null) { soundMessage("请先选择我的录音");return }
        if(!sound) { soundMessage("已静音，请先打开键音");return }
        if(audio?.audition(keySound,clip)!=true) soundMessage("键音加载中，请稍后重试")
        else soundMessage("试听 · "+clip.durationMs+" 毫秒")
    }

    fun browseAudio(code: String?) {
        val token=selected?.token ?: return
        soundTarget=code
        work("正在读取音频收件箱…") {
            val files=withContext(Dispatchers.IO) { repository.soundFiles() }
            if(selected?.token==token) {
                soundFiles=files
                soundMessage(if(files.isEmpty()) "收件箱没有音效文件" else
                    if(code==null) "选择要添加的普通键音" else "选择要绑定到 "+keyTitle(code)+" 的声音")
            }
        }
    }
    fun dismissFiles() { soundFiles=null;stageNote=null;message="按键音效" }

    fun audioDocuments(uris: List<Uri>, token: String?, code: String?) =
        importAudio(uris.distinct(),token,code) { repository.audio(it) }
    fun audioFile(file: File) = importAudio(listOf(file),selected?.token,soundTarget) { repository.audio(it) }

    private fun <T> importAudio(sources: List<T>, token: String?, code: String?, read: (T)->KeyClip) {
        if(!eligible || token==null || token!=selected?.token || stageBusy) {
            soundMessage("预览已变化，请重新选择音效")
            return
        }
        val before=recordings
        val revision=voiceRevision
        work("正在导入音效…") {
            require(sources.isNotEmpty()) { "未选中音效" }
            if(code==null) require(sources.size+(before?.normal?.size ?: 0)<=8) { "最多 8 个普通键音，请减少选择或先移除旧音效" }
            else {
                require(code in index && sources.size==1) { "单个按键只能绑定一个声音" }
                require(before!=null) { "请先添加普通键音" }
            }
            val result=withContext(Dispatchers.IO) {
                val clips=sources.map(read)
                if(code==null) CustomSounds(before?.normal.orEmpty()+clips,before?.bindings.orEmpty())
                else checkNotNull(before).bind(code,clips.single())
            }
            require(selected?.token==token && revision==voiceRevision) { "皮肤已变化，请重新选择" }
            soundFiles=null
            val info=if(code==null) "已添加普通键音 · "+result.normal.size+"/8" else keyTitle(code)+"已绑定"
            useSounds(result,info+"，试打后点应用保存")
        }
    }

    val keySound get()=playback.voice
    val voiceName get()=playback.title
    val soundReady get()=sound && audio?.ready(keySound)==true

    private fun attachAudio() {
        if(owners>0 && sound && audio==null) audio=KeyAudio(app) { soundMessage("键音加载失败，请换用较短的 WAV") }.also { it.prepare(keySound,sounds) }
    }
    fun enter() { owners++; attachAudio() }
    fun leave() {
        owners=maxOf(0,owners-1)
        if(owners==0) { clearInput(); audio?.close(); audio=null }
    }
    fun clearInput() {
        demo?.cancel()
        audio?.silence()
        presses.clear()
        response?.cancelPending()
        inspect=null
        motionVersion++
    }

    fun physical(code: String, down: Boolean, eventMs:Long, external:Boolean,
                 accepted:((KeyCue)->Unit)?=null):KeyCue? {
        if (owners==0 || art==null || (inStage && tracked && !trackingAvailable)) return null
        val i=index[code] ?: return null
        val now=SystemClock.uptimeMillis()
        if (!presses.down(i,down,now)) return null
        if(down && (editSounds || shelf==Shelf.SOUNDS) && soundFiles==null) bindingKey=code
        response?.edge(down,external,eventMs,now)
        motionVersion++
        return if(sound) audio?.play(keySound,layout[i],down,accepted) else null
    }

    fun tap(code: String, duration: Long=180, selectBinding: Boolean=true) {
        val i=index[code] ?: return
        if (art==null || (inStage && tracked && !trackingAvailable)) return
        val skin=selected?.skin ?: return
        val now=SystemClock.uptimeMillis()
        val rev=selected?.token
        if(selectBinding && (editSounds || shelf==Shelf.SOUNDS) && soundFiles==null) bindingKey=code
        presses.tap(i,now,duration)
        val face=skin.resolve(layout[i],mapping)
        inspect="$code  ·  " + face.semantic + "  ·  " + face.source
        if (sound) audio?.play(keySound,layout[i],true)
        motionVersion++
        if(!sound || sounds!=null || keySound==KeySound.TYPEWRITER)return
        val revision=voiceRevision
        viewModelScope.launch {
            delay(duration)
            if (revision==voiceRevision && rev==selected?.token && presses.releasedAt(i,SystemClock.uptimeMillis())==now+duration && sound)
                audio?.play(keySound,layout[i],false)
        }
    }

    fun playDemo() {
        demo?.cancel()
        demo=viewModelScope.launch {
            for (key in listOf("KeyS","KeyM","KeyA","KeyR","KeyT","KeyY","KeyP","KeyE","Enter","Space")) {
                tap(key,260,selectBinding=false)
                delay(135)
            }
        }
    }

    override fun onCleared() { stageEnded();audio?.close() }
}
