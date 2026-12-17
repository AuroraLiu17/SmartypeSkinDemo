package com.smartype.skinlab.ui.lab.components

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.*
import com.smartype.skinlab.domain.model.Mode
import com.smartype.skinlab.render.Proof
import com.smartype.skinlab.render.Template
import com.smartype.skinlab.ui.lab.LabViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
internal fun BoardPreview(lab: LabViewModel,modifier: Modifier) {
    val item=lab.selected ?: return
    val art=lab.art
    Column(modifier,horizontalAlignment=Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.Center) {
            when {
                !item.skin.compatible -> Text("此皮肤仅适用 " + item.skin.sku + " 布局")
                art==null -> if (lab.message.contains("失败")) Text(lab.message) else CircularProgressIndicator()
                else -> {
                    val proof = remember(art) { Proof(lab.layout,item.skin,art) }
                    val time=remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
                    val light=lab.light
                    val version=lab.motionVersion
                    LaunchedEffect(art,version,light,lab.inStage) {
                        val since=SystemClock.uptimeMillis()
                        time.longValue=since
                        if (!lab.inStage && (version!=0 || light.mode==Mode.BREATHE)) {
                            while (isActive && ((light.mode==Mode.BREATHE && light.brightness>0) ||
                                    time.longValue < since + light.decayMs + 500)) {
                                delay(32)
                                time.longValue=SystemClock.uptimeMillis()
                            }
                        }
                    }
                    Canvas(Modifier.fillMaxHeight().aspectRatio(Template.width/Template.totalDepth)
                        .semantics {
                            contentDescription = item.skin.name + "，中规 78 键预览"
                            onClick(label="试按空格") { lab.tap("Space");true }
                        }
                        .pointerInput(art) {
                            detectTapGestures { point ->
                                Template.hit(lab.layout,point.x/size.width,point.y/size.height)?.let { lab.tap(it.code) }
                            }
                        }) {
                        drawIntoCanvas { proof.draw(it.nativeCanvas,size.width,size.height,light,lab.presses,time.longValue) }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(if(lab.editSounds) "点按键帽选键并试听   ·   当前 "+lab.keyTitle(lab.bindingKey) else
            lab.inspect ?: if (lab.dirty) "预览中  ·  点击键帽试按" else "已应用  ·  点击键帽试按",
            style=PicoTheme.typography.bodySmall,color=PicoTheme.colorScheme.labelSecondary,maxLines=1)
    }
}
