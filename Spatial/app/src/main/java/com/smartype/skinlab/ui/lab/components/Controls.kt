package com.smartype.skinlab.ui.lab.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.*
import com.smartype.skinlab.domain.model.*
import com.smartype.skinlab.render.argb
import com.smartype.skinlab.ui.lab.LabViewModel
import kotlin.math.roundToInt

@Composable
internal fun Action(label: String, modifier: Modifier=Modifier, enabled: Boolean=true,
                    primary: Boolean=false, click: ()->Unit) {
    val colors=if (primary) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(
        containerColor=PicoTheme.colorScheme.fillTertiary,contentColor=PicoTheme.colorScheme.labelPrimary)
    Button(onClick=click, modifier=modifier, size=ButtonDefaults.Small, enabled=enabled,
        contentPadding=PaddingValues(horizontal=12.dp),colors=colors) {
        Text(label, maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}

@Composable
internal fun Palette(skin: Skin,side:Int=32) {
    val colors=remember(skin) { if(skin.profile=="factory") listOf(skin.body,0x858C96,skin.pad,0x535A64)
        else listOf(skin.body,skin.keys["KeyA"]?.color ?: skin.pad,
        skin.keys["Enter"]?.color ?: skin.style.ink,skin.backlight.color) }
    Canvas(Modifier.size(side.dp)) {
        val cell=size.width*.46f
        for ((i,c) in colors.withIndex()) {
            drawRoundRect(Color(argb(c)),Offset((i%2)*(size.width-cell),(i/2)*(size.width-cell)),
                Size(cell,cell),CornerRadius(cell*.26f))
        }
    }
}

@Composable
private fun SkinRow(lab:LabViewModel,e:com.smartype.skinlab.data.repository.Entry) {
    val ty=PicoTheme.typography
    val current=lab.selected?.token==e.token
    val active=lab.active?.token==e.token
    val skin=e.skin
    ToggleButton(checked=current,enabled=!lab.busy,onCheckedChange={ if(!current) lab.choose(e) },
        modifier=Modifier.fillMaxWidth().height(66.dp).clip(RoundedCornerShape(16.dp)).semantics {
            selected=current
            stateDescription=if(active) "已应用" else if(current) "预览中" else "未选择"
        },size=ButtonDefaults.buttonSize(height=66.dp),
        contentPadding=PaddingValues(horizontal=14.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Palette(skin)
            Column(Modifier.weight(1f)) {
                Text(skin.name,style=ty.labelLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
                val state=when {
                    active -> "已应用"
                    !skin.compatible -> skin.sku+" 不适配"
                    !e.bundled -> "已导入"
                    skin.id=="stock" -> "默认"
                    else -> "样例"
                }
                val detail=if(e.token=="stock") (if(current) lab.voiceName else e.playback.title) else skin.version
                Text(state+"  ·  "+skin.type+"  ·  "+detail,style=ty.bodySmall,
                    maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun Library(lab: LabViewModel,modifier: Modifier) {
    var remove by remember(lab.selected?.token) { mutableStateOf(false) }
    val entry=lab.selected
    val files=lab.inbox
    val ty=PicoTheme.typography
    val scheme=PicoTheme.colorScheme
    Column(modifier,verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(if(files==null) "皮肤库  " + lab.entries.size else "收件箱",
            style=ty.titleSmall,color=scheme.labelSecondary)
        if (files==null) {
            // The official card stays reachable even with a long imported collection.
            lab.entries.firstOrNull { it.token=="stock" }?.let { SkinRow(lab,it) }
            val other=lab.entries.filterNot { it.token=="stock" }
            val scroll=rememberScrollState()
            val stride=with(LocalDensity.current) { 74.dp.roundToPx() }
            LaunchedEffect(entry?.token,scroll.maxValue) {
                val top=other.indexOfFirst { it.token==entry?.token }*stride
                if(entry?.token=="stock") scroll.scrollTo(0)
                if(top>=0 && (top<scroll.value || top+stride>scroll.value+scroll.viewportSize))
                    scroll.scrollTo((top-stride*2).coerceAtLeast(0))
            }
            Column(Modifier.weight(1f).verticalScroll(scroll).selectableGroup(),
                verticalArrangement=Arrangement.spacedBy(8.dp)) {
                other.forEach { SkinRow(lab,it) }
            }
            if (entry!=null && !entry.bundled && lab.active?.token!=entry.token) {
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    if(remove) Action("取消") { remove=false }
                    Action(if(remove) "确认移除" else "从库中移除",enabled=!lab.busy) {
                        if(remove) lab.removeCurrent() else remove=true
                    }
                }
            }
        } else {
            Text("从电脑传入的皮肤会显示在这里。选中文件后可预览，再决定是否应用。",
                style=ty.bodySmall,color=scheme.labelSecondary)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement=Arrangement.spacedBy(10.dp)) {
                files.forEach { file -> Action(file.name,Modifier.fillMaxWidth(),!lab.busy) { lab.take(file) } }
                if (files.isEmpty()) Text("暂无 .skin.json 文件",style=ty.bodyMedium)
            }
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Action("返回皮肤库") { lab.inbox=null }
                Action("刷新",enabled=!lab.busy) { lab.scan() }
            }
        }
    }
}

@Composable
internal fun Tuning(lab: LabViewModel, modifier: Modifier, preview: ()->Unit, track: ()->Unit) {
    val s=PicoTheme.colorScheme
    val ty=PicoTheme.typography
    val light=lab.light
    val enabled=lab.eligible
    Column(modifier) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("虚拟背光",style=ty.titleSmall)
            Spacer(Modifier.weight(1f))
            if(light.mode!=Mode.OFF) {
                Canvas(Modifier.size(12.dp)) { drawCircle(Color(argb(light.color))) }
                Spacer(Modifier.width(8.dp))
                Text(String.format("#%06X",light.color),style=ty.bodySmall,color=s.labelSecondary)
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.selectableGroup(),verticalArrangement=Arrangement.spacedBy(7.dp)) {
            for (row in Mode.entries.chunked(2)) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                row.forEach { m ->
                    ToggleButton(light.mode==m,{ lab.setMode(m) },Modifier.weight(1f).height(38.dp),
                        size=ButtonDefaults.Small,enabled=enabled) { Text(m.title) }
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("亮度",style=ty.bodySmall,color=s.labelSecondary)
            Spacer(Modifier.weight(1f))
            Text(if(light.mode==Mode.OFF) "已关闭" else (light.brightness*100).roundToInt().toString()+"%",style=ty.labelMedium)
        }
        Slider(light.brightness,lab::brightness,Modifier.fillMaxWidth().height(34.dp)
            .semantics { contentDescription="背光亮度" },enabled=enabled && light.mode!=Mode.OFF)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Action("换灯色",Modifier.weight(1f),enabled,click=lab::nextColor)
            val zone=when(light.zone) { "legend" -> "字面"; "edge" -> "键缘"; else -> "字面和键缘" }
            Action(zone,Modifier.weight(1.4f).semantics { contentDescription="切换发光区域，当前"+zone },
                enabled,click=lab::nextZone)
        }
        Spacer(Modifier.height(10.dp))
        Text("键位演示",style=ty.titleSmall)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Action(if(lab.mapping.mac) "Mac" else "Windows",Modifier.weight(1f),enabled) {
                lab.configure(lab.mapping.copy(mac=!lab.mapping.mac))
            }
            Action("F2  "+lab.mapping.functionName,Modifier.weight(1f),enabled) {
                lab.configure(lab.mapping.nextFunction())
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("按键音效 · "+lab.voiceName,style=ty.bodyMedium)
            Spacer(Modifier.weight(1f))
            Switch(lab.sound,lab::soundOn,Modifier.semantics { contentDescription="此皮肤的按键音效，"+lab.voiceName })
        }
        Spacer(Modifier.weight(1f))
        Action(if(lab.dirty) "应用皮肤" else "已应用",Modifier.fillMaxWidth().height(44.dp),
            enabled && lab.dirty,true) { lab.confirm() }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Action("空间预览",Modifier.weight(1f),enabled,click=preview)
            Action(if(lab.dirty) "应用并贴合" else "贴合真机",Modifier.weight(1f),enabled,click=track)
        }
    }
}
