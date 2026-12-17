package com.smartype.skinlab.ui.lab.components

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.*
import com.smartype.skinlab.domain.model.KeySound
import com.smartype.skinlab.platform.DocumentActivity
import com.smartype.skinlab.ui.lab.LabViewModel

@Composable
internal fun SoundEditor(lab:LabViewModel, modifier: Modifier) {
    val ty=PicoTheme.typography
    val secondary=PicoTheme.colorScheme.labelSecondary
    val enabled=lab.eligible
    Column(modifier.padding(horizontal=32.dp,vertical=24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().height(52.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Text("按键音效",style=ty.titleMedium)
            Text(lab.selected?.skin?.name.orEmpty()+"   /   "+lab.voiceName,modifier=Modifier.weight(1f),
                style=ty.bodyMedium,color=secondary,maxLines=1,overflow=TextOverflow.Ellipsis)
            Text(if(lab.sound) "声音开启" else "已静音",style=ty.labelMedium)
            Switch(lab.sound,lab::soundOn,Modifier.semantics { contentDescription="此皮肤的按键音效" })
            Action("取消",enabled=!lab.busy) { lab.closeSoundEdit(revert=true) }
            Action(if(lab.dirty) "应用并返回" else "完成",enabled=enabled,primary=true) {
                if(lab.dirty) lab.confirm { lab.closeSoundEdit() } else lab.closeSoundEdit()
            }
        }
        Row(Modifier.fillMaxWidth().weight(1f),horizontalArrangement=Arrangement.spacedBy(36.dp)) {
            BoardPreview(lab,Modifier.weight(.93f).fillMaxHeight())
            Column(Modifier.weight(1.12f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement=Arrangement.spacedBy(10.dp)) {
                if(lab.soundFiles==null) SoundChoices(lab) else AudioInbox(lab)
            }
        }
        Row(Modifier.fillMaxWidth().height(44.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(lab.message,modifier=Modifier.weight(1f).semantics { liveRegion=LiveRegionMode.Polite },
                style=ty.bodyMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
            Action("恢复皮肤原声",enabled=enabled) { lab.restoreVoice() }
            Action("试打",enabled=enabled) { lab.playDemo() }
        }
    }
}

@Composable
private fun SoundChoices(lab:LabViewModel) {
    val ty=PicoTheme.typography
    val secondary=PicoTheme.colorScheme.labelSecondary
    val context=LocalContext.current
    val set=lab.recordings
    val normal=set?.normal.orEmpty()
    val listening=lab.sound && lab.sounds!=null
    val enabled=lab.eligible
    fun pick(code: String?) {
        context.startActivity(Intent(context,DocumentActivity::class.java)
            .putExtra("audioSkin",lab.selected?.token).putExtra("audioKey",code)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Text("内置音色",style=ty.titleSmall,modifier=Modifier.weight(1f))
        Action("静音",enabled=enabled,primary=!lab.sound) { lab.soundOn(false) }
        if(set!=null) Action("我的录音",enabled=enabled,primary=listening) { lab.selectRecordings() }
    }
    for(row in KeySound.entries.chunked(4)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            for(v in row) {
                val current=lab.sound && lab.sounds==null && lab.keySound==v
                Action(v.title,Modifier.weight(1f).semantics {
                    selected=current
                    contentDescription="内置键音 · "+v.title
                },enabled,current) { lab.selectVoice(v) }
            }
        }
    }
    Spacer(Modifier.height(2.dp))
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Text("普通键   "+normal.size+" / 8",style=ty.titleSmall,modifier=Modifier.weight(1f))
        Action("从文件添加",enabled=enabled && normal.size<8,primary=normal.isEmpty()) { pick(null) }
        Action("收件箱",enabled=enabled && normal.size<8) { lab.browseAudio(null) }
    }
    Text("可多选 1–8 段，每段最长 3 秒。未绑定的键每次按下随机播放一段。",style=ty.bodySmall,color=secondary)
    if(normal.isEmpty()) {
        Text("支持 WAV、MP3、M4A、OGG 和 FLAC。添加后可点每段试听。",
            style=ty.bodySmall,color=secondary)
    }
    for(row in normal.indices.chunked(2)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),
            verticalAlignment=Alignment.CenterVertically) {
            for(i in row) {
                val clip=normal[i]
                Action("试听 "+(i+1)+" · "+clip.durationMs+" ms",Modifier.weight(1f),enabled && listening) {
                    lab.listen(clip)
                }
                Action("移除",Modifier.semantics { contentDescription="移除普通键音 "+(i+1) },
                    enabled && (normal.size>1 || set?.bindings.isNullOrEmpty())) { lab.removeSound(i) }
            }
            if(row.size==1) Spacer(Modifier.weight(1f))
        }
    }
    Spacer(Modifier.height(2.dp))
    val key=lab.bindingKey
    val bound=set?.bindings?.get(key)
    val boundKeys=set?.bindings?.keys.orEmpty()
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("单键绑定   ·   "+lab.keyTitle(key),Modifier.weight(1f),style=ty.titleSmall,maxLines=1)
        Action(if(bound==null) "从文件绑定" else "更换声音",enabled=enabled && set!=null) { pick(key) }
        Action("收件箱",Modifier.semantics { contentDescription="从收件箱绑定"+lab.keyTitle(key) },
            enabled && set!=null) { lab.browseAudio(key) }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        for(code in (listOf("Space","Enter","Backspace")+key+boundKeys).distinct()) {
            Action(lab.keyTitle(code)+(if(code in boundKeys) " · 已绑" else ""),enabled=enabled,primary=code==key) {
                lab.target(code)
            }
        }
    }
    if(bound!=null) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("优先播放此键的声音",Modifier.weight(1f),style=ty.bodySmall,color=secondary)
        Action("试听 · "+bound.durationMs+" ms",enabled=enabled && listening) { lab.listen(bound) }
        Action("解除绑定",enabled=enabled) { lab.unbind() }
    } else Text(if(set==null) "先添加普通键音，再给空格、回车或其他键指定声音。"
        else "当前使用随机键音。点左边的键帽，或按下实体键盘上的键来切换目标。",style=ty.bodySmall,color=secondary)
}

@Composable
private fun AudioInbox(lab:LabViewModel) {
    val title=lab.soundTarget?.let { "绑定到 "+lab.keyTitle(it) } ?: "添加普通键音"
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("收件箱  ·  "+title,style=PicoTheme.typography.titleSmall,modifier=Modifier.weight(1f))
        Action("刷新",enabled=!lab.busy) { lab.browseAudio(lab.soundTarget) }
        Action("返回",enabled=!lab.busy) { lab.dismissFiles() }
    }
    val files=lab.soundFiles.orEmpty()
    if(files.isEmpty()) Text("把短音频放进应用的 inbox 文件夹，再点刷新。也可以返回后从系统文件选择器导入。",
        style=PicoTheme.typography.bodyMedium,color=PicoTheme.colorScheme.labelSecondary)
    files.forEach { file ->
        Action(file.name,Modifier.fillMaxWidth(),enabled=!lab.busy) { lab.audioFile(file) }
    }
}
