package com.smartype.skinlab

import android.graphics.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.smartype.skinlab.render.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Draw the original static, printable panel once during sample authoring. The app
 * only sees an embedded PNG and has no theme-specific portrait logic. */
@RunWith(AndroidJUnit4::class)
class PrintFixture {
    @Test fun writePrint() {
        val app=InstrumentationRegistry.getInstrumentation().targetContext
        val image=bitmap(1024,816)
        val canvas=Canvas(image)
        canvas.translate(512f,408f)
        canvas.scale(8f,8f)
        electricPrint(canvas)
        val dir=File(app.getExternalFilesDir(null),"proofs").apply { mkdirs() }
        File(dir,"volt.print.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
        image.recycle()
    }
    /** A fixed, graphic yellow print. Only the separate key mask is ever lit. */
    private fun electricPrint(c: Canvas) {
        val espresso=ink(0x39221B)
        c.drawColor(argb(0xFFD730))
        for (d in listOf(-1,1)) {
            c.save()
            c.scale(d.toFloat(),1f)
            c.poly(espresso,30f,-52f,66f,-52f,66f,-12f,56f,-26f,45f,-26f)
            c.drawCircle(40f,17f,12.1f,ink(0xEE4126))
            c.drawCircle(24.5f,-5.5f,7.5f,espresso)
            c.drawCircle(22.3f,-8.1f,2.65f,ink(Color.WHITE))
            c.drawPath(Path().apply {
                moveTo(0f,11f)
                cubicTo(3.9f,15.6f,8.2f,15.6f,12f,10.3f)
            },ink(0x39221B).stroke(1.8f))
            c.restore()
        }
        c.drawOval(-2.5f,2.6f,2.5f,5.4f,espresso)
    }
}
