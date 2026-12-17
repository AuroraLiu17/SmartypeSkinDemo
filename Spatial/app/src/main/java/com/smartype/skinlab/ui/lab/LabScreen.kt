package com.smartype.skinlab.ui.lab

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.pico.spatial.ui.design.*
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.OpenStageResult
import com.pico.spatial.ui.platform.containers.StageStyle
import com.smartype.skinlab.platform.*
import com.smartype.skinlab.ui.lab.components.*
import kotlinx.coroutines.*

@Composable
internal fun LabScreen(lab: LabViewModel, modifier: Modifier) {
    val context=LocalContext.current
    val navigator=LocalSpatialNavigator.current
    val scope=rememberCoroutineScope()
    val life=LocalLifecycleOwner.current.lifecycle.currentStateAsState().value
    var opening by remember { mutableStateOf(false) }
    DisposableEffect(lab,life) {
        val running=life.isAtLeast(Lifecycle.State.STARTED)
        lab.libraryResumed=life==Lifecycle.State.RESUMED
        if (running) lab.enter()
        onDispose {
            lab.libraryResumed=false
            if(running) lab.leave()
        }
    }

    fun show(tracking: Boolean) {
        if (lab.inStage || opening || !lab.eligible) return
        if (tracking && !context.hasSpaceGrant()) {
            context.startActivity(Intent(context,PermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        lab.tracked=tracking
        lab.clearInput()
        opening=true
        scope.launch {
            try {
                val preset=lab.surround
                val style=if(preset.mixed) StageStyle.Mixed else StageStyle.Progressive
                when(val result=navigator.openStage(preset.id,style,upperLimbRenderMode=UpperLimbRenderMode.Visible)) {
                    is OpenStageResult.Error -> lab.message="空间打开失败 " + result.reason.take(45)
                    is OpenStageResult.NotAllowed -> lab.message="系统暂时无法打开空间"
                    is OpenStageResult.Allowed -> {
                        lab.message="正在准备空间键盘…"
                        if (withTimeoutOrNull(10000) { while(!lab.inStage) delay(100); true }==null)
                            lab.message="空间暂未就绪，请重试"
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { lab.message="无法打开空间，请重试" }
            finally { opening=false }
        }
    }
    LaunchedEffect(lab.requestStage,life,lab.eligible,lab.inStage,opening) {
        if(lab.requestStage && lab.eligible && !lab.inStage && !opening && life==Lifecycle.State.RESUMED) {
            lab.requestStage=false
            show(lab.tracked)
        }
    }

    val scheme=PicoTheme.colorScheme
    val ty=PicoTheme.typography
    if (lab.editSounds) {
        SoundEditor(lab,modifier.observeKeyboard(lab))
        return
    }
    Column(modifier.observeKeyboard(lab).padding(horizontal=32.dp,vertical=24.dp)) {
        Row(Modifier.fillMaxWidth().height(56.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Smartype",style=ty.headlineMedium)
            Text("键盘皮肤",style=ty.titleMedium,color=scheme.labelSecondary)
            Spacer(Modifier.weight(1f))
            Action("自定义键音",enabled=lab.eligible && !opening) { lab.startSoundEdit() }
            Action("恢复默认",enabled=!lab.busy && lab.entries.isNotEmpty()) { lab.reset() }
            Action("收件箱",enabled=!lab.busy) { lab.scan() }
            Action("导出皮肤",enabled=lab.eligible) {
                context.startActivity(Intent(context,DocumentActivity::class.java)
                    .putExtra("export",lab.selected?.token)
                    .putExtra("base",lab.selected?.skin?.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            Action("导入皮肤",enabled=!lab.busy,primary=true) {
                context.startActivity(Intent(context,DocumentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        Spacer(Modifier.height(16.dp))
        if(lab.entries.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center) {
                if (lab.busy) CircularProgressIndicator() else Action("重新加载") { lab.reload() }
            }
        } else {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement=Arrangement.spacedBy(24.dp)) {
                Library(lab,Modifier.fillMaxHeight().width(236.dp))
                BoardPreview(lab,Modifier.weight(1f).fillMaxHeight())
                Tuning(lab,Modifier.fillMaxHeight().width(244.dp),
                    preview={ lab.openSpace(false) },track={
                        if (lab.dirty) lab.confirm { lab.openSpace(true) }
                        else lab.openSpace(true)
                    })
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Text("CN   /   78 键",style=ty.labelMedium,color=scheme.labelSecondary)
            Text(lab.message,modifier=Modifier.weight(1f).semantics { liveRegion=LiveRegionMode.Polite },
                style=ty.bodyMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
            if(lab.inStage) {
                Action("退出空间") { lab.requestClose=true }
            } else {
                Action("环境 · "+lab.surround.label,Modifier.semantics {
                    contentDescription="切换进入空间时的沉浸度，当前"+lab.surround.label
                },enabled=!opening) { lab.surround=lab.surround.next() }
                Action("试打",enabled=lab.eligible && !opening) { lab.playDemo() }
            }
        }
    }
}
