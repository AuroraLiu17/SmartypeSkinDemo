package com.smartype.skinlab.render

import android.graphics.*
import com.smartype.skinlab.domain.model.*
import kotlin.math.roundToInt

/** The overview is a scale drawing in the same template space as the 3D mesh. */
internal class Proof(private val keys: List<KeySlot>, private val skin: Skin, private val art: Artwork) {
    private val color = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val emit = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        xfermode=PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private var lastColor = -1
    private val base=Paint(Paint.ANTI_ALIAS_FLAG)
    private val faces = keys.map {
        val left=Template.left(it)
        val top=Template.top(it)
        RectF(left,top,left+it.width*Template.pitch,top+it.depth*Template.pitch)
    }
    private fun sourceRects(image:Bitmap) = faces.map { r ->
        val f=image.width.toFloat()/Template.atlasWidth
        Rect().apply { RectF(r.left*f,r.top*f,r.right*f,r.bottom*f).round(this) }
    }
    private val sources = sourceRects(art.albedo)
    private val masks = sourceRects(art.mask)
    private val radii = keys.map { Template.radius(it,skin)*Template.pitch }
    private val pad = RectF().apply {
        val half = Template.padArtWidth/2
        val top = Template.padArtZ-Template.padArtDepth(skin)/2-Template.deckTop
        set((Template.width/2-half)*Template.pitch,top*Template.pitch,
            (Template.width/2+half)*Template.pitch,(top+Template.padArtDepth(skin))*Template.pitch)
    }
    private val dst=RectF()
    fun draw(c: Canvas, width: Float, height: Float, light: Backlight, presses: Presses, now: Long) {
        if (lastColor != light.color) {
            lastColor=light.color
            emit.colorFilter=LightingColorFilter(argb(light.color),0)
        }
        c.save()
        c.scale(width/Template.atlasWidth,height/(Template.totalDepth*Template.pitch))
        val w=Template.atlasWidth.toFloat()
        val end=Template.totalDepth*Template.pitch
        val split=Template.deckDepth*Template.pitch
        val below=(Template.padTop-Template.deckTop)*Template.pitch
        val shade=blend(skin.body,Color.BLACK,.55f)
        fun section(y: Float,z: Float,r: Float,fill: Int) {
            base.color=argb(fill)
            c.drawRoundRect(0f,y,w,z,r,r,base)
        }
        base.color=shade
        if(skin.hardwareShape) {
            base.shader=LinearGradient(0f,split,0f,below,
                blend(skin.body,Color.BLACK,.48f),blend(skin.body,Color.BLACK,.09f),Shader.TileMode.CLAMP)
            c.drawRect(77f,split-26f,w-77f,below+26f,base)
            base.shader=null
        } else c.drawRect(57f,split-26f,w-57f,below+26f,base)
        section(8f,split+7f,74f,shade)
        section(0f,split,74f,blend(skin.body,Color.WHITE,.12f))
        section(6f,split,74f,skin.body)
        section(below,end,77f,blend(skin.pad,Color.BLACK,.37f))
        section(below,end-13f,77f,skin.pad)
        if (skin.hardwareShape) {
            // Low-contrast surround and the shallow moulded well on the open folio.
            base.shader=LinearGradient(0f,0f,0f,split,blend(skin.body,Color.WHITE,.08f),
                blend(skin.body,Color.BLACK,.05f),Shader.TileMode.CLAMP)
            c.drawRoundRect(4f,5f,w-4f,split-5f,74f,74f,base)
            base.shader=null
            base.color=blend(skin.body,Color.BLACK,.13f)
            c.drawRoundRect(32f,62f,w-32f,split-31f,57f,57f,base)
            base.color=blend(skin.pad,Color.WHITE,.21f)
            c.drawRoundRect(w*.397f,end-23f,w*.603f,end-5f,11f,11f,base)
        }
        if (art.palmArt) c.drawBitmap(art.palm,null,pad,color)
        else {
            base.color=blend(skin.pad,Color.BLACK,.18f)
            c.drawRoundRect(w*.264f,below+67f,w*.736f,end-67f,34f,34f,base)
        }
        for (i in keys.indices) {
            val r=faces[i]
            val radius=radii[i]
            val isDown = presses.held(i,now)
            val offset=if(isDown) (if(skin.hardwareShape) 3.6f else 7f) else 0f
            base.color=blend(skin.body,Color.BLACK,.65f)
            if(skin.hardwareShape) c.drawRoundRect(r.left-1.3f,r.top+1f,r.right+1.3f,r.bottom+4.6f,radius,radius,base)
            else c.drawRoundRect(r.left-2f,r.top+5f,r.right+2f,r.bottom+9f,radius,radius,base)
            dst.set(r)
            dst.offset(0f,offset)
            c.drawBitmap(art.albedo,sources[i],dst,color)
            val amount=light.level(now,isDown,presses.releasedAt(i,now))
            if (amount>0f) {
                emit.alpha=(amount*238).roundToInt()
                c.drawBitmap(art.mask,masks[i],dst,emit)
            }
            if(isDown && !skin.hardwareShape) {
                base.color=0x40FFFFFF
                c.drawRoundRect(dst,radius,radius,base)
            }
        }
        c.restore()
    }
}
