package com.smartype.skinlab.platform

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.system.Os
import kotlinx.coroutines.*
import com.smartype.skinlab.R
import com.smartype.skinlab.domain.model.*

/** Decode on selection. Swan and the other themes keep their original Android routing. */
internal class KeyAudio(private val context: Context, private val onError: () -> Unit = {}) : AutoCloseable {
    private val handler=Handler(Looper.getMainLooper())
    private val writer=TypewriterMechanism()
    private var bank:Bank?=null
    private var closed=false
    private var loading: Job?=null

    private class Bank(val mechanical:Boolean,val custom:CustomSounds?,val failed:()->Unit):AutoCloseable {
        val userIds=IntArray(custom?.pool?.size ?: 0)
        val samples=mutableMapOf<KeySound,Map<Articulation,Int>>()
        val loaded=mutableSetOf<Int>()
        val streams=IntArray(if(mechanical)10 else 14)
        var cursor=0
        val pool=SoundPool.Builder().setMaxStreams(streams.size).setAudioAttributes(
            AudioAttributes.Builder().setUsage(if(mechanical)AudioAttributes.USAGE_GAME
                else AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build().apply {
            setOnLoadCompleteListener { _,id,status -> if(status==0) loaded.add(id) else failed() }
        }
        override fun close() {
            pool.setOnLoadCompleteListener(null)
            pool.release()
        }
    }

    // Ordinary samples start at TAP, the sixteen verified writer resources at TW_DESIGNER_KEY_A.
    private fun sources(voice:KeySound):IntArray=when(voice) {
        KeySound.STANDARD -> intArrayOf(R.raw.key_down,R.raw.key_down,R.raw.key_down,
            R.raw.key_down,R.raw.key_up,R.raw.key_up)
        KeySound.LINEAR -> intArrayOf(
            R.raw.voice_linear_tap, R.raw.voice_linear_alt, R.raw.voice_linear_space,
            R.raw.voice_linear_enter, R.raw.voice_linear_up, R.raw.voice_linear_return)
        KeySound.TYPEWRITER -> intArrayOf(
            R.raw.tw_designer_key_a,R.raw.tw_designer_key_b,R.raw.tw_designer_key_c,R.raw.tw_designer_key_d,
            R.raw.tw_space,R.raw.tw_keycap_snap,R.raw.tw_link,R.raw.tw_bell,R.raw.tw_detent_a,R.raw.tw_detent_b,
            R.raw.tw_return_lever,R.raw.tw_return_short,R.raw.tw_return_middle,R.raw.tw_return_long,
            R.raw.tw_return_slide,R.raw.tw_return_stop)
        KeySound.CHIME -> intArrayOf(
            R.raw.voice_chime_tap, R.raw.voice_chime_alt, R.raw.voice_chime_space,
            R.raw.voice_chime_enter, R.raw.voice_chime_up, R.raw.voice_chime_return)
        KeySound.CRYSTAL -> intArrayOf(
            R.raw.voice_crystal_tap, R.raw.voice_crystal_alt, R.raw.voice_crystal_space,
            R.raw.voice_crystal_enter, R.raw.voice_crystal_up, R.raw.voice_crystal_return)
        KeySound.SPARK -> intArrayOf(
            R.raw.voice_spark_tap, R.raw.voice_spark_alt, R.raw.voice_spark_space,
            R.raw.voice_spark_enter, R.raw.voice_spark_up, R.raw.voice_spark_return)
        KeySound.BUBBLE -> intArrayOf(
            R.raw.voice_bubble_tap, R.raw.voice_bubble_alt, R.raw.voice_bubble_space,
            R.raw.voice_bubble_enter, R.raw.voice_bubble_up, R.raw.voice_bubble_return)
        KeySound.WOOD -> intArrayOf(
            R.raw.voice_wood_tap, R.raw.voice_wood_alt, R.raw.voice_wood_space,
            R.raw.voice_wood_enter, R.raw.voice_wood_up, R.raw.voice_wood_return)
    }

    private fun preload(bank:Bank, sounds:CustomSounds) = CoroutineScope(Dispatchers.IO).launch {
        try {
            for ((i,clip) in sounds.pool.withIndex()) {
                ensureActive()
                // The decoder takes a duplicate of the descriptor. No audio file is left behind.
                val fd=Os.memfd_create("smartype-key",0)
                try {
                    val bytes=clip.wave
                    var offset=0
                    while(offset<bytes.size) {
                        val count=Os.write(fd,bytes,offset,bytes.size-offset)
                        check(count>0)
                        offset+=count
                    }
                    withContext(Dispatchers.Main.immediate) {
                        if(!closed && this@KeyAudio.bank===bank) {
                            val id=bank.pool.load(fd,0,bytes.size.toLong(),1)
                            check(id!=0)
                            bank.userIds[i]=id
                        }
                    }
                } finally { Os.close(fd) }
            }
        } catch(stop:CancellationException) { throw stop }
        catch(_:Exception) {
            withContext(Dispatchers.Main.immediate) { if(!closed && this@KeyAudio.bank===bank) onError() }
        }
    }

    fun prepare(voice:KeySound, sounds:CustomSounds?=null) {
        if(closed)return
        val mechanical=sounds==null && voice==KeySound.TYPEWRITER
        val b=bank?.takeIf { it.mechanical==mechanical && it.custom===sounds } ?: run {
            loading?.cancel()
            silence()
            bank?.close()
            Bank(mechanical,sounds,onError).also {
                bank=it
                if(sounds!=null) loading=preload(it,sounds)
            }
        }
        if(sounds!=null || voice in b.samples)return
        val clips=mutableMapOf<Int,Int>()
        val start=if(mechanical)Articulation.TW_DESIGNER_KEY_A.ordinal else 0
        b.samples[voice]=sources(voice).mapIndexed { i,res ->
            val part=Articulation.entries[start+i]
            if(mechanical)check(context.resources.getResourceEntryName(res)==part.name.lowercase())
            part to clips.getOrPut(res) { b.pool.load(context,res,1) }
        }.toMap()
    }

    fun ready(voice:KeySound):Boolean {
        val b=bank ?: return false
        // Each custom bank owns its pool and loads each distinct wave exactly once.
        if(b.custom!=null) return !closed && b.loaded.size==b.userIds.size
        return !closed && b.samples[voice]?.values?.all { it in b.loaded }==true
    }

    fun audition(voice: KeySound, clip: KeyClip): Boolean {
        val bank=bank ?: return false
        val i=bank.custom?.pool?.indexOf(clip) ?: return false
        if(i<0 || !ready(voice)) return false
        silence()
        return start(bank,userCue(voice,i),2,SystemClock.uptimeMillis())
    }

    private fun userCue(voice:KeySound,id:Int) =
        KeyCue(voice,Articulation.TAP,.72f,.72f,1f,clipIndex=id)

    /** Return the first accepted immediate cue. Instrumented performances can also observe later streams. */
    fun play(voice:KeySound,key:KeySlot,down:Boolean,accepted:((KeyCue)->Unit)?=null):KeyCue? {
        val b=bank ?: return null
        if(closed)return null
        val now=SystemClock.uptimeMillis()
        if(b.custom!=null) {
            if(!down || !ready(voice))return null
            val cue=userCue(voice,b.custom.select(key.code))
            if(!start(b,cue,2,now))return null
            accepted?.invoke(cue)
            return cue
        }
        if(voice !in b.samples)return null
        if(voice!=KeySound.TYPEWRITER) {
            val cue=KeyCue.forKey(voice,key,down)
            if(!start(b,cue,if(down)2 else 1,now))return null
            accepted?.invoke(cue)
            return cue
        }
        if(!down || !ready(voice))return null
        var first:KeyCue?=null
        for(cue in writer.event(key.code,true,now)) {
            val at=now+cue.delayMs
            if(cue.delayMs==0L) {
                if(start(b,cue,1,at)) {
                    if(first==null)first=cue
                    accepted?.invoke(cue)
                }
            } else handler.postAtTime({
                if(!closed && bank===b && start(b,cue,1,at))accepted?.invoke(cue)
            },at)
        }
        return first
    }

    private fun start(b:Bank,cue:KeyCue,priority:Int,at:Long):Boolean {
        val id=if(cue.clipIndex!=null) b.userIds[cue.clipIndex] else b.samples[cue.voice]?.get(cue.part) ?: return false
        if(id !in b.loaded)return false
        val stream=b.pool.play(id,cue.left,cue.right,priority,0,cue.rate)
        if(stream==0)return false
        b.streams[b.cursor]=stream
        b.cursor=(b.cursor+1)%b.streams.size
        if(cue.taperAfterMs>0) {
            val end=at+cue.taperAfterMs
            for(step in 3 downTo 1) {
                val level=cue.left*step/4f
                handler.postAtTime({ b.pool.setVolume(stream,level,level) },end-step*4L)
            }
            handler.postAtTime({ b.pool.stop(stream) },end)
        }
        return true
    }

    fun silence() {
        handler.removeCallbacksAndMessages(null)
        writer.reset()
        val b=bank ?: return
        b.streams.forEachIndexed { i,id -> if(id!=0) { b.pool.stop(id);b.streams[i]=0 } }
    }

    override fun close() {
        if(closed)return
        closed=true
        loading?.cancel()
        silence()
        bank?.close()
        bank=null
    }
}
