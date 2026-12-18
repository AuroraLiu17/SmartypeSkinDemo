package com.smartype.skinlab

import android.graphics.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.smartype.skinlab.data.repository.SkinRepository
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.render.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Native, deterministic overview drawn by exactly the same Proof class as Shared Space.
 * Reactive skins show representative simultaneous key-down states, never a baked glow. */
@RunWith(AndroidJUnit4::class)
class PreviewSheet {
    private val app get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo by lazy { SkinRepository(app) }
    private val keys get()=repo.layout
    private fun paint(c:Int, size:Float=26f, bold:Boolean=false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=argb(c)
        textSize=size
        typeface=Typeface.create("sans-serif",if(bold) Typeface.BOLD else Typeface.NORMAL)
    }
    private fun Canvas.label(t:String,x:Float,y:Float,color:Int,size:Float,bold:Boolean=false,end:Boolean=false) {
        val brush=paint(color,size,bold)
        brush.textAlign=if(end) Paint.Align.RIGHT else Paint.Align.LEFT
        drawText(t,x,y,brush)
    }
    private fun save(b:Bitmap,name:String) {
        val dir=File(app.getExternalFilesDir(null),"proofs").apply { mkdirs() }
        File(dir,"$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
        b.recycle()
    }
    private fun Presses.hold(vararg codes:String) {
        codes.forEach { down(keys.indexOfFirst { k-> k.code==it },true,920) }
    }
    /** Export real device-independent geometry and atlases from the same code path as Stage. */
    @Test fun factoryModel() {
        val s=repo.open().items.single { it.token=="stock" }.skin
        check(s.profile=="factory" && s.threeD && s.padArt==null && s.customSounds==null)
        check(s.backlight.mode==Mode.OFF && s.backlight.trail.kind==TrailKind.OFF)
        val art=ArtworkMaker(s,Mapping()).prepare(keys)
        val uv=UvFrame(0f,0f,1f)
        val geo=CapGeometry(keys,s,uv)
        val proof=Proof(keys,s,art)
        val board=bitmap(1504,(1504f*Template.totalDepth/Template.width).toInt())
        proof.draw(Canvas(board),board.width.toFloat(),board.height.toFloat(),s.backlight,Presses(78),0L)
        val dir=File(app.getExternalFilesDir(null),"proofs").apply { mkdirs() }
        java.util.zip.ZipOutputStream(File(dir,"factory.zip").outputStream().buffered()).use { zip ->
            fun part(name: String, body: ()->Unit) {
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                body()
                zip.closeEntry()
            }
            for((name,b) in listOf("board" to board,"caps" to art.albedo,"palm" to art.palm,"shell" to shellPalette(s))) {
                part(name+".png") { check(b.compress(Bitmap.CompressFormat.PNG,100,zip)) }
                b.recycle()
            }
            art.mask.recycle()
            part("caps.bin") {
                val output=java.io.DataOutputStream(zip)
                for ((idx,key) in keys.withIndex()) {
                    val model=keyMesh(key,s,uv)
                    val top=geo.tops[idx]
                    output.writeUTF(key.code)
                    output.writeFloat(top.x);output.writeFloat(top.y);output.writeFloat(top.z)
                    output.writeInt(model.positions.size)
                    output.writeInt(model.triangleIndices.size)
                    for((i,p) in model.positions.withIndex()) {
                        val normal=model.normals!![i]
                        val tex=model.uv0!![i]
                        for(v in listOf(p.x,p.y,p.z,normal.x,normal.y,normal.z,tex.x,tex.y,model.colors!![i].red))
                            output.writeFloat(v)
                    }
                    for(index in model.triangleIndices) output.writeShort(index)
                }
            }
            part("Factory.skin.json") {
                val payload=com.smartype.skinlab.domain.usecase.exportData(null,s,keys,s.backlight)
                val parsed=com.smartype.skinlab.domain.usecase.SkinCodec(keys) { error("No art expected") }.decode(payload)
                check(parsed.profile=="factory" && parsed.backlight==s.backlight && parsed.customSounds==null)
                zip.write(payload)
            }
        }
    }

    @Test fun blackcat() {
        val fixture=InstrumentationRegistry.getInstrumentation().context.assets.open("blackcat.skin.json").use { it.readBytes() }
        val candidate=repo.inboxFiles().firstOrNull {
            it.name.startsWith("blackcat-") && it.length()==fixture.size.toLong() && it.readBytes().contentEquals(fixture)
        }?.let(repo::fromInbox)
        val codec=com.smartype.skinlab.domain.usecase.SkinCodec(keys) { require(it.size>32) }
        val s=candidate?.entry?.skin ?: codec.decode(fixture)
        check(s.id=="blackcat.ink" && s.keys.size==78 && s.threeD)
        check(s.leftArt!=null && s.rightArt!=null && s.padArt==null && s.keys.getValue("Space").background==null)
        val bank=checkNotNull(s.customSounds)
        check(bank.normal.size==1 && bank.bindings.keys==setOf("Space","Enter") && bank.pool.size==3)
        check(listOf("KeyA","Space","Enter").map { bank.select(it) }.distinct().size==3)
        val light=s.backlight
        check(light.mode==Mode.REACTIVE && light.color==0xFFFFFF && light.zone=="edge")
        check(light.brightness==.85f && light.decayMs==650 && light.trail==PadEffect(TrailKind.STARS,null,720))
        check(s.resolve(keys.first { it.code=="F2" },Mapping(true,"Volume")).semantic=="Volume")
        val again=codec.decode(com.smartype.skinlab.domain.usecase.exportData(fixture,s,keys,light))
        check(again.leftArt.contentEquals(s.leftArt) && again.rightArt.contentEquals(s.rightArt))
        check(again.customSounds==bank && again.keys.getValue("KeyT").corner)
        val art=ArtworkMaker(s,Mapping()).prepare(keys)
        val bare=ArtworkMaker(s.copy(leftArt=null,rightArt=null),Mapping()).prepare(keys)
        var left=0
        var right=0
        for(y in 0 until art.palm.height) for(x in 0 until art.palm.width) {
            if(art.palm.getPixel(x,y)!=bare.palm.getPixel(x,y)) {
                when { x<230 -> left++; x>750 -> right++; else -> error("Palm art on touch surface") }
            }
        }
        check(left>500 && right>500)
        val proof=Proof(keys,s,art)
        val press=Presses(keys.size)
        fun frame(time:Long):Bitmap {
            val b=bitmap(1536,(1536f*Template.totalDepth/Template.width+.5f).toInt())
            proof.draw(Canvas(b),b.width.toFloat(),b.height.toFloat(),light,press,time)
            return b
        }
        val rest=frame(1000)
        val t=keys.indexOfFirst { it.code=="KeyT" }
        press.down(t,true,1001)
        val held=frame(1002)
        check(!rest.sameAs(held))
        press.down(t,false,1010)
        check(light.level(1335,false,press.releasedAt(t,1335))==.2125f)
        val fading=frame(1335)
        val off=frame(1660)
        check(!fading.sameAs(rest) && rest.sameAs(off))
        val key=keys[t]
        val x=(Template.left(key)*.75f).toInt()
        val y=(Template.top(key)*.75f).toInt()
        var changed=0
        for (j in 0 until rest.height step 2) for (i in 0 until rest.width step 2) {
            if(rest.getPixel(i,j)!=fading.getPixel(i,j)) {
                check(i in x-1..x+92 && j in y-1..y+92)
                check(i !in x+12..x+77 || j !in y+12..y+77)
                changed++
            }
        }
        check(changed>60)
        android.util.Log.i("SmartypeTest","BLACKCAT_PASS inbox=${candidate!=null} left=$left right=$right edge=$changed")
        save(rest,"blackcat-native")
        listOf(held,fading,off,art.albedo,art.mask,art.palm,bare.albedo,bare.mask,bare.palm).forEach { it.recycle() }
    }

    @Test fun collection() {
        val all=repo.open().items.filter { it.bundled && it.skin.threeD && it.skin.id!="stock" }
        check(all.size==4)
        val image=bitmap(1696,1724)
        val c=Canvas(image)
        c.drawColor(argb(0x101218))
        c.label("Smartype",54f,79f,0xF6F7FD,54f,true)
        c.label("键盘皮肤",325f,77f,0xB8BFCF,34f)
        c.label("PICO  Spatial  SDK     /     CN   78",1640f,76f,0xB8BFCF,26f,false,true)
        for ((index,item) in all.withIndex()) {
            val s=item.skin
            val light=s.backlight
            val art=ArtworkMaker(s,Mapping()).prepare(keys)
            val proof=Proof(keys,s,art)
            val x=54f+index%2*812
            val y=135f+index/2*790
            val w=776f
            val height=w*Template.totalDepth/Template.width
            val color=light.color
            val desc=when(light.mode) {
                Mode.REACTIVE -> "按键   "+light.decayMs+" ms"
                Mode.BREATHE -> "呼吸   "+(light.periodMs/1000f)+" s"
                Mode.STEADY -> "常亮   "+(light.brightness*100f).toInt()+"%"
                else -> "关闭"
            }
            c.label(s.name,x,y+24f,0xF3F4F9,31f,true)
            val metrics=paint(0xE9EAF0,25f)
            c.drawCircle(x+w-metrics.measureText(desc)-22f,y+15f,8f,paint(color))
            c.label(desc,x+w,y+24f,0xB9C3D3,25f,false,true)
            val press=Presses(keys.size)
            if (s.id=="volt") press.hold("KeyP","KeyK","Space")
            if (s.id=="aurora") press.hold("KeyW","KeyA","KeyS","KeyD","Space","Enter")
            c.save()
            c.translate(x,y+49f)
            proof.draw(c,w,height,light,press,if (light.mode==Mode.BREATHE) 1470L else 1000L)
            c.restore()
            listOf(art.albedo,art.mask,art.palm).forEach { it.recycle() }
        }
        save(image,"collection")
    }
    @Test fun lightingStages() {
        val s=repo.open().items.first { it.skin.id=="aurora" }.skin
        val image=bitmap(1632,534)
        val c=Canvas(image)
        c.drawColor(argb(0x101218))
        c.label("极光   /   按键背光",42f,68f,0xF5F7FD,39f,true)
        c.label("REACTIVE      #36E4FF     /     760 ms",1590f,64f,0xB6C3D3,24f,false,true)
        val art=ArtworkMaker(s,Mapping()).prepare(keys)
        val proof=Proof(keys,s,art)
        val k=keys.first { it.code=="KeyS" }
        val w=2110f
        val h=w*Template.totalDepth/Template.width
        val press=Presses(keys.size)
        for (i in 0..2) {
            val x=42f+i*524f
            val y=108f
            val t=when(i) { 0 -> 1000L; 1 -> 1490L; else -> 1870L }
            if(i==1) press.hold("KeyS")
            if(i==2) press.down(keys.indexOf(k),false,1600L)
            c.save()
            c.clipPath(Path().apply { addRoundRect(RectF(x,y,x+500f,y+319f),24f,24f,Path.Direction.CW) })
            c.translate(x+250f-w*(.5f+k.x/Template.width),y+159f-w*(k.z-Template.deckTop)/Template.width)
            proof.draw(c,w,h,s.backlight,press,t)
            c.restore()
            c.label(listOf("未按下","持续按住 S","松开 270 ms 后")[i],x,481f,0xDDE3EE,28f,true)
            val amount=s.backlight.level(t,press.held(keys.indexOf(k),t),press.releasedAt(keys.indexOf(k),t))
            c.label((amount*100+.5).toInt().toString()+"%",x+495f,481f,0x65DEF3,27f,true,true)
        }
        listOf(art.albedo,art.mask,art.palm).forEach { it.recycle() }
        save(image,"backlight")
    }
}
