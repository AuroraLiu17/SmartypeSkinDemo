package com.smartype.skinlab.render

import android.util.Log
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.platform.PadInput

/** A single optional additive pass shared by all marks, stars and the current contact.
 * There is no scene entity per particle. The entire overlay follows the pad anchor. */
internal class PadOverlay(private val input:PadInput):AutoCloseable {
    private val stroke=PadStroke()
    private var hands:Fingertips?=null
    private var layer:TrailMesh?=null
    private var seen=input.demoSerial
    private var demoAt=-1L
    private var failed=false
    private var handError=false
    private var source=""
    private var sampled=0
    private var submitted=0
    private var deferred=0

    fun demo()=input.demo()

    fun frame(now:Long,palm:Entity,effect:Backlight,tracked:Boolean,skinId:String) {
        val trail=effect.trail
        if(!palm.enabled || trail.kind==TrailKind.OFF) { clear();return }
        if(failed) return
        val touch=input.tick(now)
        if(seen!=input.demoSerial) {
            stroke.clear()
            seen=input.demoSerial
            demoAt=now
        }
        val demo=demoAt>=0 && now-demoAt<1780L
        val optical=tracked && input.hands && !input.capturing && !demo
        if(!optical) {
            hands?.close()
            hands=null
            handError=false
        } else if(hands==null && !handError) {
            try {
                hands=Fingertips()
                hands?.start()
                Log.i("Smartype","Pad hand provider requested state="+hands?.available)
            } catch(e:Exception) {
                hands?.close()
                hands=null
                handError=true
                input.message="手部追踪暂不可用，可试画"
                Log.w("Smartype","Hand provider unavailable: "+e.javaClass.simpleName)
            }
        }
        input.handReady=hands?.available==true
        val point=when {
            demo -> {
                val t=(now-demoAt)/1780f
                TrialPath.sample(skinId,t)
            }
            input.capturing -> touch
            optical -> hands?.sample(palm,now)
            else -> null
        }
        val next=when {
            demo->"demo"
            input.capturing->"touchpad"
            optical->"hand"
            else->"idle"
        }
        if(point!=null) {
            if(source!=next) {
                source=next
                Log.i("Smartype","Trail source="+source+" kind="+trail.kind+" fadeMs="+trail.fadeMs)
            }
            sampled++
        }
        stroke.update(now,point,trail.fadeMs)
        if(stroke.points.isEmpty()) {
            idle()
            return
        }
        try {
            val renderer=layer ?: TrailMesh().also {
                layer=it
                it.attach(palm)
            }
            val accepted=renderer.draw(stroke,now,trail,trail.color ?: effect.color)
            if(accepted) submitted++ else deferred++
        } catch(e:Exception) {
            failed=true
            layer?.close()
            layer=null
            input.release()
            input.message="轨迹暂不可用，键盘仍可使用"
            Log.w("Smartype","Pad overlay unavailable: "+e.javaClass.simpleName)
        }
    }

    private fun idle() {
        layer?.hide()
        if(source.isNotEmpty()) {
            Log.i("Smartype","Trail idle source="+source+" samples="+sampled+
                " writes="+submitted+" deferred="+deferred)
            source=""
            sampled=0;submitted=0;deferred=0
        }
    }
    fun clear() {
        if(input.capturing) input.release()
        stroke.clear()
        demoAt=-1L
        input.handReady=false
        seen=input.demoSerial
        hands?.close()
        hands=null
        idle()
    }
    fun pause()=clear()
    override fun close() {
        clear()
        layer?.close();layer=null
    }
}
