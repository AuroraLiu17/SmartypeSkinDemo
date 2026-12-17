package com.smartype.skinlab.ui.stage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.*
import com.smartype.skinlab.data.repository.Entry
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.render.argb
import com.smartype.skinlab.ui.lab.*
import com.smartype.skinlab.ui.lab.components.Action
import com.smartype.skinlab.ui.lab.components.Palette
import java.io.File
import kotlin.math.roundToInt

@Composable
private fun Strip(selectable:Boolean=false,block:@Composable RowScope.()->Unit) {
    Row(if(selectable) Modifier.fillMaxWidth().selectableGroup() else Modifier.fillMaxWidth(),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp),content=block)
}

@Composable
internal fun ApplySkin(lab:LabViewModel) {
    Action(if(lab.busy) "保存中" else if(lab.dirty) "应用皮肤" else "已应用",
        enabled=lab.eligible && lab.dirty && !lab.stageBusy,primary=lab.dirty) {
        lab.stageNote=null
        lab.confirm { if(lab.inStage) lab.stageNote="已保存皮肤、光效和键音" }
    }
}

private val Entry.title get()=if(bundled) when(skin.id) {
    "volt"->"皮卡丘"
    "noel"->"圣诞"
    "folio"->"打字机"
    "aurora"->"极光"
    else->skin.name
} else skin.name

/** Five bundled choices fit in one row. Imported entries use the same selector and preview path. */
@Composable
internal fun StageLibrary(lab:LabViewModel) {
    val items=lab.entries.filter { it.skin.compatible }
    val pinned=items.filter { it.token=="stock" }
    val rest=items.filterNot { it.token=="stock" }
    val pages=((rest.size+3)/4).coerceAtLeast(1)
    var page by remember(lab.selected?.token,pages) {
        mutableIntStateOf(rest.indexOfFirst { it.token==lab.selected?.token }.coerceAtLeast(0)/4)
    }
    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var cursor by remember { mutableIntStateOf(0) }
    val enabled=!lab.stageBusy && !lab.busy && lab.stageReady
    if(lab.shelf==Shelf.FILES) {
        val total=((files.size+2)/3).coerceAtLeast(1)
        Strip {
            if(files.isEmpty()) Text("收件箱为空，请先从电脑传入 .skin.json",style=PicoTheme.typography.bodyMedium)
            files.drop(cursor*3).take(3).forEach { file ->
                Action(file.name.removeSuffix(".skin.json"),Modifier.weight(1f),enabled) {
                    lab.importInSpace(file) { lab.shelf=Shelf.SKINS }
                }
            }
        }
        Strip {
            Action("返回选肤",enabled=enabled) { lab.shelf=Shelf.SKINS;lab.stageNote=null }
            Action("刷新",enabled=enabled) { lab.stageInbox { files=it;cursor=0 } }
            Spacer(Modifier.weight(1f))
            if(total>1) {
                Action("上一页",enabled=cursor>0 && enabled) { cursor-- }
                Text("${cursor+1} / $total",style=PicoTheme.typography.labelMedium)
                Action("下一页",enabled=cursor+1<total && enabled) { cursor++ }
            }
        }
        return
    }
    Strip(selectable=true) {
        val group=pinned+rest.drop(page*4).take(4)
        group.forEach { entry ->
            val chosen=entry.token==lab.selected?.token
            val applied=entry.token==lab.active?.token
            ToggleButton(checked=chosen,enabled=enabled,onCheckedChange={ if(!chosen) lab.previewSkin(entry) },
                modifier=Modifier.weight(1f).height(48.dp).semantics {
                    selected=chosen
                    contentDescription=entry.skin.name
                    stateDescription=when { chosen && lab.dirty -> "预览中";applied->"已应用";else->"可预览" }
                },size=ButtonDefaults.buttonSize(height=48.dp),contentPadding=PaddingValues(horizontal=8.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    Palette(entry.skin,22)
                    Text(entry.title,style=PicoTheme.typography.labelMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
        }
        if(group.size<5) Spacer(Modifier.weight((5-group.size).toFloat()))
    }
    Strip {
        if(pages>1) {
            Action("上页",enabled=enabled && page>0) { page-- }
            Text("${page+1}/$pages",style=PicoTheme.typography.labelMedium)
            Action("下页",enabled=enabled && page+1<pages) { page++ }
        }
        Action("收件箱",enabled=enabled) {
            lab.stageNote=null
            lab.stageInbox { files=it;cursor=0;lab.shelf=Shelf.FILES }
        }
        Action("键位",enabled=enabled) { lab.shelf=Shelf.LAYOUT }
        Spacer(Modifier.weight(1f))
        Action("撤销预览",enabled=enabled && lab.dirty) { lab.active?.let { lab.previewSkin(it) } }
        ApplySkin(lab)
        Action("完成") { lab.shelf=Shelf.NAV }
    }
}

@Composable
internal fun LayoutTools(lab:LabViewModel) {
    val enabled=!lab.stageBusy && !lab.busy
    Strip {
        Action(if(lab.mapping.mac) "Mac" else "Windows",enabled=enabled) {
            lab.changeLayout(lab.mapping.copy(mac=!lab.mapping.mac))
        }
        Action("F2 · "+lab.mapping.functionName,enabled=enabled) { lab.changeLayout(lab.mapping.nextFunction()) }
        Action("选键音 · "+lab.voiceName,enabled=enabled) { lab.stageNote=null;lab.shelf=Shelf.VOICES }
        Action("自定义键音",enabled=enabled) { lab.startSoundEdit() }
        Spacer(Modifier.weight(1f))
        Action("返回选肤") { lab.shelf=Shelf.SKINS }
    }
}

/** Two rows keep the sound picker inside the same attachment above the keyboard. */
@Composable
internal fun VoiceTools(lab:LabViewModel) {
    val enabled=lab.stageReady && !lab.busy && !lab.stageBusy
    for((i,row) in KeySound.entries.chunked(4).withIndex()) Strip {
        for(v in row) {
            val current=lab.sound && lab.sounds==null && lab.keySound==v
            Action(v.title,Modifier.weight(1f).semantics { selected=current;contentDescription="内置键音 · "+v.title },
                enabled,current) { lab.selectVoice(v) }
        }
        if(i==0) {
            Action("静音",enabled=enabled,primary=!lab.sound) { lab.soundOn(false) }
            Action("试打",enabled=enabled) { lab.playDemo() }
            Action("返回",enabled=enabled) { lab.shelf=Shelf.LAYOUT;lab.stageNote=null }
        } else {
            if(lab.recordings!=null) Action("我的录音",enabled=enabled,primary=lab.sound && lab.sounds!=null) {
                lab.selectRecordings()
            }
            Action("导入",enabled=enabled) { lab.startSoundEdit() }
            ApplySkin(lab)
        }
    }
}

/** The local inbox works while the headset remains in Full Space. */
@Composable
internal fun SoundTools(lab:LabViewModel) {
    val enabled=lab.stageReady && !lab.busy && !lab.stageBusy
    val files=lab.soundFiles
    if(files!=null) {
        var page by remember(files) { mutableIntStateOf(0) }
        val total=((files.size+2)/3).coerceAtLeast(1)
        Strip {
            if(files.isEmpty()) Text("请将短音频放入应用收件箱，再点刷新",style=PicoTheme.typography.bodyMedium)
            for(file in files.drop(page*3).take(3)) {
                Action(file.name,Modifier.weight(1f),enabled) { lab.audioFile(file) }
            }
        }
        Strip {
            Action("返回键音",enabled=enabled) { lab.dismissFiles() }
            Action("刷新",enabled=enabled) { lab.browseAudio(lab.soundTarget) }
            Spacer(Modifier.weight(1f))
            if(total>1) {
                Action("上页",enabled=enabled && page>0) { page-- }
                Text("${page+1} / $total",style=PicoTheme.typography.labelMedium)
                Action("下页",enabled=enabled && page+1<total) { page++ }
            }
        }
        return
    }
    val clips=lab.recordings?.normal.orEmpty()
    val listening=lab.sound && lab.sounds!=null
    var index by remember(clips) { mutableIntStateOf((clips.size-1).coerceAtLeast(0)) }
    val key=lab.bindingKey
    val bound=lab.recordings?.bindings?.get(key)
    Strip {
        Action("普通 ${clips.size}/8 · 添加",enabled=enabled && clips.size<8) { lab.browseAudio(null) }
        if(clips.isNotEmpty()) {
            Action("第 ${index+1} 段",enabled=enabled && clips.size>1) { index=(index+1)%clips.size }
            Action("试听",enabled=enabled && listening) { lab.listen(clips[index]) }
            Action("移除",enabled=enabled && (clips.size>1 || lab.recordings?.bindings.isNullOrEmpty())) { lab.removeSound(index) }
        }
        if(clips.isNotEmpty() && !listening) {
            Action("用录音",enabled=enabled) { lab.selectRecordings() }
        } else Action("选键音",enabled=enabled) { lab.shelf=Shelf.VOICES;lab.stageNote=null }
        Spacer(Modifier.weight(1f))
        Action("返回",enabled=enabled) { lab.closeSoundEdit() }
    }
    Strip {
        for(code in listOf("Space","Enter"))
            Action(lab.keyTitle(code),enabled=enabled,primary=key==code) { lab.target(code) }
        Action((if(bound==null) "绑定 · " else "换音 · ")+lab.keyTitle(key),
            Modifier.weight(1f),enabled && clips.isNotEmpty()) { lab.browseAudio(key) }
        if(bound!=null) {
            Action("听单键",enabled=enabled && listening) { lab.listen(bound) }
            Action("解除",enabled=enabled) { lab.unbind() }
        }
        ApplySkin(lab)
    }
}

@Composable
private fun Wheel(rgb:Int,side:Int=24) {
    Canvas(Modifier.size(side.dp)) { drawCircle(Color(argb(rgb))) }
}

private fun hex(rgb:Int)="#%06X".format(rgb)
private val colors=listOf(0xFF634F to "珊瑚红",0xFFB845 to "琥珀",0xFFE97B to "柠檬黄",
    0x61FFC1 to "薄荷",0x36E4FF to "冰蓝",0x5686FF to "钴蓝",0xBD87FF to "紫罗兰",
    0xFF75BF to "玫瑰粉",0xFFFFFF to "白色")

@Composable
private fun Swatches(lab:LabViewModel,pad:Boolean,enabled:Boolean) {
    val rgb=if(pad) lab.light.trail.color ?: lab.light.color else lab.light.color
    val default=lab.selected?.skin?.backlight?.color ?: 0x82efff
    fun select(c:Int?) {
        if(pad) lab.trail(lab.light.trail.copy(color=c)) else lab.lampColor(c ?: default)
    }
    Strip(selectable=true) {
        Action(if(pad) "跟随灯色" else "原灯色",enabled=enabled,primary=pad && lab.light.trail.color==null) { select(null) }
        for((c,name) in colors) {
            val on=rgb==c && (!pad || lab.light.trail.color!=null)
            ToggleButton(checked=on,onCheckedChange={ select(c) },enabled=enabled,
                modifier=Modifier.size(40.dp).semantics {
                    contentDescription=(if(pad) "轨迹" else "背光")+name+" "+hex(c)
                    selected=on
                },size=ButtonDefaults.Small,contentPadding=PaddingValues(0.dp)) { Wheel(c,23) }
        }
        Spacer(Modifier.weight(1f))
        Action(hex(rgb),Modifier.semantics { contentDescription="自定义 RGB "+hex(rgb) },enabled) {
            lab.shelf=if(pad) Shelf.TRAIL_COLOR else Shelf.COLOR
        }
    }
}

@Composable
internal fun CustomColor(lab:LabViewModel,pad:Boolean) {
    val rgb=if(pad) lab.light.trail.color ?: lab.light.color else lab.light.color
    Strip {
        Wheel(rgb,32)
        Text(hex(rgb),style=PicoTheme.typography.titleSmall)
        for((shift,label) in listOf(16 to "红",8 to "绿",0 to "蓝")) {
            val value=rgb shr shift and 255
            Text(label+value,style=PicoTheme.typography.labelMedium)
            Slider(value/255f,{ amount ->
                val current=if(pad) lab.light.trail.color ?: lab.light.color else lab.light.color
                val code=(current and (255 shl shift).inv()) or ((amount*255).roundToInt().coerceIn(0,255) shl shift)
                if(pad) lab.trail(lab.light.trail.copy(color=code)) else lab.lampColor(code)
            }, Modifier.weight(1f).semantics { contentDescription=label+"色通道" },enabled=!lab.busy && !lab.stageBusy)
        }
    }
    Strip {
        Text(if(pad) "轨迹颜色" else "按键背光颜色",style=PicoTheme.typography.bodyMedium)
        Spacer(Modifier.weight(1f))
        Action(if(pad) "试画" else "试打") { if(pad) lab.padInput.demo() else lab.playDemo() }
        ApplySkin(lab)
        Action("完成") { lab.shelf=if(pad) Shelf.TRAIL else Shelf.LIGHT }
    }
}

@Composable
internal fun LightTools(lab:LabViewModel,available:Boolean) {
    val enabled=!lab.stageBusy && !lab.busy
    val zone=when(lab.light.zone) { "edge"->"键缘";"both"->"字面和键缘";else->"字面" }
    Strip {
        Action(lab.light.mode.title,Modifier.semantics { contentDescription="切换背光模式，当前"+lab.light.mode.title },enabled) {
            lab.setMode(lab.light.mode.next())
        }
        Action(zone,enabled=enabled) { lab.nextZone() }
        Slider(lab.light.brightness,lab::brightness,Modifier.weight(1f).semantics {
            contentDescription="背光亮度"
        },enabled=enabled && lab.light.mode!=Mode.OFF)
        Text((100*lab.light.brightness).roundToInt().toString()+"%",style=PicoTheme.typography.labelMedium)
        Action("试打",enabled=enabled && available,click=lab::playDemo)
        ApplySkin(lab)
        Action("完成") { lab.shelf=Shelf.NAV }
    }
    Swatches(lab,false,enabled)
}

@Composable
internal fun TrailTools(lab:LabViewModel,ready:Boolean) {
    val input=lab.padInput
    val trail=lab.light.trail
    val on=trail.kind!=TrailKind.OFF
    val enabled=!lab.stageBusy && !lab.busy
    val view=LocalView.current
    Strip {
        Action("轨迹 · "+trail.kind.title,enabled=enabled) { lab.trail(trail.copy(kind=trail.kind.next())) }
        Action("${trail.fadeMs} ms",Modifier.semantics { contentDescription="渐隐时间 ${trail.fadeMs} 毫秒" },enabled && on) {
            val times=listOf(300,720,1200,1700)
            lab.trail(trail.copy(fadeMs=times.firstOrNull { it>trail.fadeMs } ?: times.first()))
        }
        if(lab.tracked) {
            Action(if(input.hands) "跟随中" else "手指跟随",enabled=on && enabled,
                primary=input.hands) { input.toggleHands() }
            Action(if(input.capturing) "停止绘制" else "触控绘制",enabled=on && enabled && ready,
                primary=input.capturing) { input.toggleCapture(view) }
        }
        Spacer(Modifier.weight(1f))
        Action("试画",enabled=on && ready && enabled) { input.demo() }
        ApplySkin(lab)
        Action("完成") { input.release();lab.shelf=Shelf.NAV }
    }
    Swatches(lab,true,enabled && on)
}
