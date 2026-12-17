package com.smartype.skinlab.domain.model

import kotlin.math.*

/** Only the explicitly requested trial uses these strokes. Sensor input always keeps its own path. */
internal object TrialPath {
    private class Pen(vararg xy:Float) {
        private val points=xy
        private val distance=FloatArray(xy.size/2)
        init {
            for(i in 1..distance.lastIndex) {
                val j=i*2
                distance[i]=distance[i-1]+hypot((xy[j]-xy[j-2])*127.4f,(xy[j+1]-xy[j-1])*102.4f)
            }
        }
        fun at(t:Float):Contact {
            val s=t*distance.last()
            var end=1
            while(end<distance.lastIndex && distance[end]<s)end++
            val f=(s-distance[end-1])/(distance[end]-distance[end-1])
            val j=end*2
            return point(points[j-2]*(1-f)+points[j]*f,points[j-1]*(1-f)+points[j+1]*f)
        }
    }

    private val tree=Pen(.50f,.13f, .33f,.39f, .425f,.39f, .24f,.61f,
        .36f,.61f, .165f,.82f, .835f,.82f, .64f,.61f, .76f,.61f, .575f,.39f, .67f,.39f, .50f,.13f)
    private val star=Pen(.50f,.119f,.705f,.86f,.174f,.38f,.826f,.38f,.295f,.86f,.50f,.119f)
    private fun point(u:Float,v:Float)=checkNotNull(PadArea.fromTouch(u,v,-10))

    fun sample(id:String,time:Float):Contact {
        val t=time.coerceIn(0f,1f)
        return when {
            id=="noel" || id=="noel.custom" -> tree.at(t)
            id=="stardust" || id.startsWith("stardust.") -> star.at(t)
            id=="folio" || id=="folio.custom" -> {
                val a=2*PI.toFloat()*t
                point(.50f-.37f*cos(a),.53f-.245f*sin(2*a)-.058f*cos(a))
            }
            else -> point(.10f+.80f*t,.52f+.245f*sin((t*2.55f+.4f)*PI.toFloat()))
        }
    }
}
