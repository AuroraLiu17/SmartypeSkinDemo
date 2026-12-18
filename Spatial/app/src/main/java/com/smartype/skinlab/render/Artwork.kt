package com.smartype.skinlab.render

import android.graphics.*
import com.smartype.skinlab.domain.model.*
import kotlin.math.*

/** A flat printable face and a *separate*, opaque, black-to-white emission map.
 * The same coordinates drive the Shared Space proof, hit testing and every mesh UV. */
internal object Template {
    const val width = .273184f
    const val deckTop = -.127110f
    const val deckDepth = .121918f
    const val padTop = .004187f
    const val padDepth = .121952f
    const val padArtWidth = .244f
    fun padArtDepth(skin: Skin) = if (skin.hardwareShape && skin.padArt==null) .108f else .104f
    const val padArtZ = .06516f
    const val totalDepth = .253249f
    const val atlasWidth = 2048
    const val atlasHeight = 960
    const val pitch = atlasWidth / width
    fun left(k: KeySlot) = (k.x - k.width/2 + width/2) * pitch
    fun top(k: KeySlot) = (k.z - k.depth/2 - deckTop) * pitch
    fun radius(k: KeySlot, skin: Skin) = when {
        skin.profile=="typewriter" -> min(k.width,k.depth)*.49f
        skin.hardwareShape -> min(if (k.z<-.102f) .00495f else .00425f,k.depth*.48f)
        else -> min(.00255f,k.depth*.23f)
    }
    fun hit(keys: List<KeySlot>, x: Float, y: Float): KeySlot? = keys.firstOrNull {
        abs(x - .5f - it.x/width) <= (it.width+.001f)/(2*width) &&
            abs(y * totalDepth + deckTop - it.z) <= (it.depth+.0005f)/2
    }
}

internal data class Artwork(val albedo: Bitmap, val mask: Bitmap, val palm: Bitmap, val palmArt: Boolean)

internal fun argb(rgb: Int) = rgb or Color.BLACK
internal fun blend(a: Int,b: Int,t: Float): Int {
    fun c(n: Int) = (((a shr n and 255)*(1f-t)+(b shr n and 255)*t).roundToInt()).coerceIn(0,255)
    return Color.rgb(c(16),c(8),c(0))
}
internal fun bitmap(w: Int, h: Int) = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
internal fun ink(rgb: Int) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color=argb(rgb) }
internal fun Paint.stroke(width: Float) = apply { style=Paint.Style.STROKE; strokeWidth=width; strokeCap=Paint.Cap.ROUND; strokeJoin=Paint.Join.ROUND }
internal fun Canvas.poly(p: Paint,vararg points: Float) {
    val path = Path()
    path.moveTo(points[0],points[1])
    for (i in 2 until points.size step 2) path.lineTo(points[i],points[i+1])
    path.close()
    drawPath(path,p)
}
private fun Canvas.stamp(mark: String,x: Float,y: Float,r: Float,color: Int) {
    val p=ink(color)
    save()
    translate(x,y)
    scale(r,r)
    when(mark) {
        "bolt" -> poly(p,-.12f,-1f,.67f,-1f,.08f,-.13f,.64f,-.13f,-.54f,1.1f,-.18f,.18f,-.72f,.18f)
        "snow" -> repeat(6) {
            drawLine(0f,0f,0f,1f,p.stroke(.13f))
            drawLine(-.22f,.52f,0f,.74f,p)
            drawLine(.22f,.52f,0f,.74f,p)
            rotate(60f)
        }
        "orbit" -> {
            drawCircle(0f,0f,.63f,p.stroke(.105f))
            rotate(-32f)
            drawOval(-1.3f,-.3f,1.3f,.3f,p)
            drawCircle(.9f,-.73f,.1f,ink(color))
        }
        "ribbon" -> {
            poly(p,0f,-.72f,.57f,0f,0f,.72f,-.57f,0f)
            drawLine(-1.8f,0f,-.83f,0f,p.stroke(.12f))
            drawLine(.83f,0f,1.8f,0f,p)
        }
    }
    restore()
}

private fun contrastColor(face: Int, primary: Int): Int {
    fun l(c: Int): Double {
        fun channel(v: Int): Double {
            val s = v/255.0
            return if (s <= .04045) s/12.92 else ((s+.055)/1.055).pow(2.4)
        }
        return .2126*channel(Color.red(c))+.7152*channel(Color.green(c))+.0722*channel(Color.blue(c))+.05
    }
    val a=l(face)
    val b=l(primary)
    return if (max(a,b)/min(a,b) >= 3.5) primary else if (a>.23) 0x1D1920 else 0xFFF9EA
}

/** Canvas work runs on a worker. It never polls the SDK or uses the UI thread. */
internal class ArtworkMaker(private val skin: Skin, private val mapping: Mapping) {
    private val type = when (skin.style.font) {
        "mono" -> Typeface.MONOSPACE
        "serif" -> Typeface.SERIF
        else -> Typeface.SANS_SERIF
    }
    private val bold = Typeface.create(type,Typeface.BOLD)
    private val images = mutableMapOf<ByteArray,Bitmap>()
    private fun decode(data: ByteArray) = images.getOrPut(data) {
        requireNotNull(BitmapFactory.decodeByteArray(data,0,data.size)) { "无法解码皮肤贴图" }
    }

    fun prepare(layout: List<KeySlot>): Artwork {
        try {
            // Keep layout and glyph metrics in reference pixels. Both atlases use identical normalized UVs.
            val color = bitmap(1536,720)
            val mask = bitmap(1024,480).apply { eraseColor(Color.BLACK) }
            val a=Canvas(color).apply { scale(.75f,.75f) }
            val m=Canvas(mask).apply { scale(.5f,.5f) }
            layout.forEach { key -> face(a,m,key,skin.resolve(key,mapping)) }
            val pad=bitmap(976,(Template.padArtDepth(skin)*4000).roundToInt())
            palm(Canvas(pad))
            return Artwork(color,mask,pad,true)
        } finally {
            images.values.forEach(Bitmap::recycle)
            images.clear()
        }
    }

    private fun face(a: Canvas,m: Canvas,k: KeySlot,f: Face) {
        val p = Template.pitch
        val w=k.width*p
        val h=k.depth*p
        val r=Template.radius(k,skin)*p
        val rect=RectF(0f,0f,w,h)
        val shape=Path().apply { addRoundRect(rect,r,r,Path.Direction.CW) }
        for (canvas in listOf(a,m)) {
            canvas.save()
            canvas.translate(Template.left(k),Template.top(k))
            canvas.clipPath(shape)
        }
        val hardware=skin.hardwareShape && (!f.custom || skin.profile=="factory" && f.background==null && f.exact==null && f.icon==null)
        val localStyle = skin.style
        val rim = localStyle.rim ?: blend(f.color,Color.WHITE,.19f)
        val fill=ink(f.color).apply {
            shader=LinearGradient(0f,0f,0f,h,intArrayOf(blend(f.color,Color.WHITE,if(hardware) .064f else .13f),
                argb(f.color),blend(f.color,Color.BLACK,.08f)),floatArrayOf(0f,.35f,1f),Shader.TileMode.CLAMP)
        }
        a.drawRect(rect, fill)
        val brush=ink(Color.WHITE)
        if (f.exact != null) a.drawBitmap(decode(f.exact),null,rect,brush)
        else if (f.background!=null) a.drawBitmap(decode(f.background),null,rect,brush)
        val ringWidth = if (skin.profile == "typewriter") 7f else 3.3f
        fun border(canvas: Canvas, offset: Float, color: Int, width: Float) {
            val radius = max(0f,r-offset)
            canvas.drawRoundRect(offset,offset,w-offset,h-offset,radius,radius,ink(color).stroke(width))
        }
        if(hardware) {
            border(a,2.2f,blend(f.color,Color.BLACK,.71f),4.4f)
            border(a,5.1f,blend(f.color,Color.WHITE,.075f),1.5f)
        } else {
            border(a,ringWidth/2,blend(rim,Color.BLACK,.18f),ringWidth)
            border(a,ringWidth*.62f,blend(rim,Color.WHITE,.45f),1.55f)
        }
        if (skin.profile=="typewriter") border(a,10f,rim,1.6f)
        if (skin.backlight.zone!="legend") {
            border(m,5.5f,0x333333,11f)
            border(m,3.8f,0x888888,6.2f)
            border(m,3.4f,Color.WHITE,3.2f)
        }
        // Full images can include arbitrary artwork. Light the inner edge instead of
        // guessing where the glyph is, or adding an obsolete second legend.
        if (hardware) {
            val ink=if(skin.profile=="factory") skin.style.ink else FactoryFinish.INK
            FactoryPrint.legend(a,k,mapping,w,h,ink)
            if(skin.backlight.zone!="edge") {
                if(k.code=="Space") {
                    if(skin.backlight.zone=="legend") border(m,5f,Color.WHITE,4f)
                } else FactoryPrint.legend(m,k,mapping,w,h,Color.WHITE)
            }
        } else if (f.exact!=null || f.icon!=null) {
            if (f.icon!=null) a.drawBitmap(decode(f.icon),null,rect,brush)
            if (skin.backlight.zone=="legend") border(m,5f,0xEEEEEE,5f)
        } else {
            val text=when (f.semantic) {
                "Screenshot" -> "截图"
                "Volume" -> "音量"
                "Command" -> "Cmd"
                "Option" -> "Opt"
                "Control" -> "Ctrl"
                "Power" -> "电源"
                "～" -> "~"
                "＼" -> "\\"
                "’" -> "'"
                else -> f.semantic
            }
            val base = if (f.background!=null) skin.style.ink else
                contrastColor(f.color, if (f.custom) skin.style.ink else 0xF4F6FB)
            val corner=skin.keys[k.code]?.corner==true && skin.profile!="typewriter"
            val pen = ink(base).apply {
                typeface=bold
                textAlign=Paint.Align.CENTER
                textSize = min(53f,h*.49f)*(localStyle.size/16f)
                if (corner) textSize=min(textSize, min(32f,h*.34f))
                val width = measureText(text)
                val target = w * (if (skin.profile=="typewriter") .74f else .84f)
                if (width > target) textSize *= target/width
            }
            val cx = if (corner) 10f + pen.measureText(text)/2 else w/2
            val cy = if (corner) 8f + pen.textSize*.54f else h/2
            val baseline = cy-(pen.ascent()+pen.descent())/2f
            if (corner) {
                val outline=ink(contrastColor(base,0x080C15)).stroke(4f)
                outline.typeface=pen.typeface
                outline.textSize=pen.textSize
                outline.textAlign=pen.textAlign
                a.drawText(text,cx,baseline,outline)
            }
            a.drawText(text,cx,baseline,pen)
            if (skin.backlight.zone!="edge") {
                pen.color=Color.WHITE
                m.drawText(text,cx,baseline,pen)
            }
            val mark=localStyle.mark
            if (k.code=="Space" && mark!="none") {
                for (x in listOf(.18f,.82f)) {
                    a.stamp(mark,x*w,h/2,h*.25f,base)
                    if (skin.backlight.zone!="edge") m.stamp(mark,x*w,h/2,h*.25f,Color.WHITE)
                }
                for (x in listOf(.32f,.68f)) a.drawLine(w*x-.069f*w,h/2,w*x+.069f*w,h/2,ink(base).stroke(2.3f))
            }
            if (k.code=="KeyF" || k.code=="KeyJ") {
                a.drawLine(w*.42f,h*.823f,w*.58f,h*.823f,ink(base).stroke(3.3f))
            }
            if (mark=="bolt" && (k.code=="KeyP" || k.code=="KeyK")) {
                a.stamp(mark,w*.8f,h*.25f,10f,0xBF4719)
            }
        }
        a.restore()
        m.restore()
    }

    private fun palm(c: Canvas) {
        // In template millimeters, the cut line is 130.4 x 105.4 centered at X=0.57.
        val depth=Template.padArtDepth(skin)*1000
        c.scale(c.width/244f,c.height/depth)
        c.translate(122.57f,depth*.5f)
        val bg=skin.pad
        // Side windows are independent, upright and contained outside the tracking surface.
        fun side(bytes: ByteArray, center: Float) {
            val art=decode(bytes)
            val scale=min(52f/art.width,100f/art.height)
            val w=art.width*scale/2
            val h=art.height*scale/2
            c.drawBitmap(art,null,RectF(center-w,-h,center+w,h),ink(Color.WHITE))
        }
        if(skin.hardwareShape && skin.padArt==null) {
            FactoryPrint.palm(c,bg)
            skin.leftArt?.let { side(it,-92f) }
            skin.rightArt?.let { side(it,92f) }
            return
        }
        val rim=skin.style.rim ?: blend(bg,Color.WHITE,.25f)
        val mark=skin.style.mark
        val main=contrastColor(bg,skin.style.ink)
        c.drawColor(argb(bg))
        val frame=RectF(-64.2f,-51.1f,64.2f,51.1f)
        c.drawRoundRect(frame,5f,5f,ink(blend(bg,Color.BLACK,.18f)))
        c.save()
        c.clipPath(Path().apply { addRoundRect(frame,5f,5f,Path.Direction.CW) })
        if (skin.padArt!=null) {
            val art=decode(skin.padArt)
            val scale=min(frame.width()/art.width,frame.height()/art.height)
            val w=art.width*scale/2
            val h=art.height*scale/2
            c.drawRect(frame,ink(art.getPixel(0,0)))
            c.drawBitmap(art,null,RectF(-w,-h,w,h),ink(Color.WHITE))
        } else when (mark) {
            "bolt" -> c.stamp("bolt",0f,0f,26f,main)
            "orbit" -> {
                c.drawRect(frame,ink(bg).apply {
                    shader=RadialGradient(0f,0f,66f,blend(bg,skin.style.ink,.19f),argb(bg),Shader.TileMode.CLAMP)
                })
                c.stamp("orbit",0f,0f,26f,blend(skin.style.ink,0x36E4FF,.72f))
                for (i in 1..42) {
                    val x=(i*71%125-62).toFloat()
                    val y=(i*17%97-48).toFloat()
                    if (x*x+y*y>880) c.drawCircle(x,y,(i%3+1)*.26f,ink(main))
                }
            }
            "snow","ribbon" -> c.stamp(mark,0f,0f,21f,main)
        }
        c.restore()
        c.drawRoundRect(frame,5f,5f,ink(rim).stroke(.58f))
        for (d in listOf(-1,1)) {
            c.save()
            val image=if(d<0) skin.leftArt else skin.rightArt
            if(image!=null) {
                side(image,d*92f)
                c.restore()
                continue
            }
            c.scale(d.toFloat(),1f)
            if(mark=="ribbon") {
                repeat(3) { i -> c.drawLine(70f,-4f+i*4,110f-i*5,-4f+i*4,ink(rim).stroke(.58f)) }
                c.stamp(mark,93f,-15f,4f,rim)
                c.stamp(mark,93f,15f,4f,rim)
            } else if (mark!="none") {
                c.stamp(mark,92f,0f,9f,if(mark=="bolt") 0x59331D else rim)
                for (i in 0..5) {
                    val x=75f+(i*13%36)
                    val y=if (i%2==0) 19f+i*4 else -19f-i*4
                    c.stamp(mark,x,y,2f+i*.46f,blend(bg,main,.53f))
                }
            }
            c.restore()
        }
    }
}
