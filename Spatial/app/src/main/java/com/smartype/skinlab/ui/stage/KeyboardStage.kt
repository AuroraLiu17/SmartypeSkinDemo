package com.smartype.skinlab.ui.stage

import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.System as SceneSystem
import com.pico.spatial.ui.design.*
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.setAccessibilityActions
import com.pico.spatial.ui.foundation.dsl.registerSystem
import com.pico.spatial.ui.foundation.dsl.unregisterSystem
import com.pico.spatial.ui.foundation.gesture.*
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.LocalStageImmersionManager
import com.smartype.skinlab.domain.model.*
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.smartype.skinlab.HOME
import com.smartype.skinlab.platform.hasSpaceGrant
import com.smartype.skinlab.platform.observeKeyboard
import com.smartype.skinlab.render.DeskScene
import com.smartype.skinlab.ui.lab.LabViewModel
import com.smartype.skinlab.ui.lab.Shelf
import com.smartype.skinlab.ui.lab.components.Action
import kotlinx.coroutines.*

internal class KeyboardRuntime(val desk: DeskScene) : Component()
class KeyboardSystem : SceneSystem() {
    private val query=EntityQueryCondition.hasComponent(KeyboardRuntime::class.java)
    override fun update(context: SceneUpdateContext) {
        context.scene.queryEntity(query).forEach { it.components[KeyboardRuntime::class.java]?.desk?.frame(context.deltaTime.toFloat()) }
    }
}

@Composable
internal fun KeyboardStage(lab: LabViewModel, preset:Surround) {
    val level=if(preset.mixed) 0 else LocalStageImmersionManager.current.currentImmersionLevel.intValue
    LaunchedEffect(level) {
        lab.immersionReading=level
        Log.i("Smartype","Stage preset="+preset+" actualImmersion="+level)
    }
    val context=LocalContext.current
    val nav=LocalSpatialNavigator.current
    val scope=rememberCoroutineScope()
    var minimized by remember { mutableStateOf(false) }
    fun restoreHome() {
        if (!minimized) return
        val restored=nav.restoreWindowContainer(HOME)
        if (restored) minimized=false
        Log.i("Smartype","Restored library before close="+restored)
    }
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    if (lab.selected==null || lab.art==null) {
        LaunchedEffect(Unit) { restoreHome();nav.closeStage() }
        return
    }
    val scene=remember(lab,preset) { DeskScene(lab,scope,preset) }
    LaunchedEffect(lab.requestClose) {
        if (lab.requestClose) {
            scene.presenting=false
            scene.root.enabled=false
            lab.stageReady=false
            // The navigator only accepts restoreWindowContainer while the Stage is open.
            restoreHome()
            nav.closeStage()
        }
    }
    DisposableEffect(scene,lifecycle) {
        registerSystem<KeyboardSystem>()
        lab.inStage=true
        lab.enter()
        val events=LifecycleEventObserver { _,event ->
            when(event) {
                Lifecycle.Event.ON_START,Lifecycle.Event.ON_RESUME -> scene.resume(context.hasSpaceGrant())
                Lifecycle.Event.ON_STOP -> scene.pause()
                else -> Unit
            }
        }
        lifecycle.addObserver(events)
        onDispose {
            lifecycle.removeObserver(events)
            unregisterSystem<KeyboardSystem>()
            if(minimized) nav.restoreWindowContainer(HOME)
            lab.inStage=false
            lab.stageReady=false
            lab.requestClose=false
            lab.leave()
            if(lab.changeSurround!=null) lab.reopenView=scene.rememberView()
            scene.close()
            lab.immersionReading=-1
            val next=lab.changeSurround
            lab.changeSurround=null
            lab.openEnvironment=next!=null
            if(next!=null) {
                lab.surround=next
                lab.openSpace(lab.tracked)
            } else lab.message="已返回皮肤库"
            Log.i("Smartype","Stage closed and resources released")
        }
    }
    // Wait until the Stage actually contains its controls. Keep Shared Space reachable on errors.
    LaunchedEffect(scene.ready,lab.requestClose) {
        if(scene.ready && !minimized && !lab.requestClose) {
            minimized=nav.minimizeWindowContainer(HOME)
            if(!minimized) {
                delay(200)
                if(lab.requestClose) return@LaunchedEffect
                minimized=nav.minimizeWindowContainer(HOME)
            }
            Log.i("Smartype","Home minimized="+minimized)
            // The system animates window minimisation. Do not show the keyboard through it.
            if(minimized) delay(440)
            if(!lab.requestClose) {
                scene.presenting=true
                lab.stageReady=true
            }
        }
    }
    SpatialView(
        Modifier.fillMaxSize()
            .pointerInput(scene) {
                detectSpatialTapGesture(context,targetedToEntity=TargetEntity.any()) { scene.target(it.targetEntity) }
            }
            .pointerInput(scene) {
                detectSpatialDragGesture(context,targetedToEntity=TargetEntity.any {
                    it.getName().startsWith("Cap.")
                }) { scene.drag(it.dragAmount.x,it.dragAmount.y) }
            },
        attachments={
            AttachmentPanel("KeyboardTools",alignment=AttachmentPanelComponent.Alignment.BOTTOM_CENTER) {
                PicoTheme {
                    Tools(lab,scene,preset,level) { lab.requestClose=true }
                }
            }
        },
        initial={ content,attachments ->
            try {
                scene.root.components.set(KeyboardRuntime(scene))
                val controls=requireNotNull(attachments.entity("KeyboardTools"))
                controls.components.set(AccessibilityComponent(label="空间键盘控制栏",value=lab.selected?.skin?.name.orEmpty()).apply {
                    isAccessibilityElement=true
                })
                content.setAccessibilityActions(controls,"smartype.toolbar") {}
                scene.initialize(content, controls)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (e: Exception) { scene.fail(e); lab.stageError=e.message ?: "加载失败" }
        },
    )
}

@Composable
private fun Tools(lab:LabViewModel, scene:DeskScene, preset:Surround, level:Int, leave:()->Unit) {
    val shelf=lab.shelf
    var pad by remember { mutableStateOf(false) }
    var axis by remember { mutableIntStateOf(0) }
    fun show(tab:Shelf) {
        if(tab!=Shelf.TRAIL) lab.padInput.release()
        lab.stageNote=null
        lab.shelf=if(shelf==tab) Shelf.NAV else tab
    }
    val length=LocalPhysicalLengthConverter.current
    val density=LocalDensity.current
    val modifier=Modifier.width(680.dp).observeKeyboard(lab)
        .onSizeChanged { size ->
            with(density) {
                scene.panelChanged(length.dpToLength(size.width.toDp(),LengthUnit.Meters),
                    length.dpToLength(size.height.toDp(),LengthUnit.Meters))
            }
        }
        .clip(RoundedCornerShape(26.dp)).backgroundMaterial(style=Material.Thick)
        .padding(horizontal=16.dp,vertical=12.dp)
    val ty=PicoTheme.typography
    val style=if(preset.mixed) "透视" else "$level%"
    val available=scene.ready && (!lab.tracked || lab.trackingAvailable) && !lab.stageBusy
    Column(modifier,verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(lab.selected?.skin?.name.orEmpty(),style=ty.titleSmall,
                    maxLines=1,overflow=TextOverflow.Ellipsis)
                val detail=when {
                    !scene.ready -> scene.status
                    lab.stageBusy -> "正在准备外观…"
                    lab.busy -> lab.message
                    lab.stageNote!=null -> lab.stageNote!!
                    shelf==Shelf.TRAIL -> lab.padInput.message ?: when {
                        !lab.tracked -> "试画预览 · 贴合后可跟随"
                        !scene.hasPad -> "请先让触控板进入视野"
                        lab.padInput.hands && !lab.padInput.handReady -> "等待手部追踪"
                        lab.padInput.hands -> "手指跟随 · 光学估计"
                        else -> "绘制会暂停光标，Esc 退出"
                    }
                    shelf==Shelf.SKINS -> if(lab.dirty) "预览中 · 应用后保存" else "已应用"
                    shelf==Shelf.FILES -> "收件箱 · 选择文件预览"
                    shelf==Shelf.VOICES -> "键音 · "+lab.voiceName
                    shelf==Shelf.SOUNDS -> "点按键帽选择绑定目标"
                    shelf==Shelf.FIT -> if(axis==3) "包边只扩外壳，键位不变" else scene.status
                    lab.tracked -> scene.status
                    shelf==Shelf.ENV -> if(lab.finish==Finish.ORIGINAL) "原色不受场景光照影响" else "虚拟布光 · 不改变真实房间"
                    lab.inspect!=null -> lab.inspect!!
                    else -> lab.finish.title+"  ·  "+lab.studio.title
                }
                Text(detail,style=ty.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis,
                    color=PicoTheme.colorScheme.labelSecondary)
            }
            Action("皮肤库",primary=shelf==Shelf.SKINS || shelf==Shelf.LAYOUT || shelf==Shelf.VOICES || shelf==Shelf.SOUNDS || shelf==Shelf.FILES) { show(Shelf.SKINS) }
            Action("背光 · "+lab.light.mode.title,primary=shelf==Shelf.LIGHT || shelf==Shelf.COLOR) { show(Shelf.LIGHT) }
            Action("轨迹",primary=shelf==Shelf.TRAIL || shelf==Shelf.TRAIL_COLOR) { show(Shelf.TRAIL) }
            Action("环境 · "+style,primary=shelf==Shelf.ENV) { show(Shelf.ENV) }
            Action("退出空间",click=leave)
        }
        when (shelf) {
            Shelf.SKINS,Shelf.FILES->StageLibrary(lab)
            Shelf.LAYOUT->LayoutTools(lab)
            Shelf.VOICES->VoiceTools(lab)
            Shelf.SOUNDS->SoundTools(lab)
            Shelf.LIGHT->LightTools(lab,available)
            Shelf.TRAIL->TrailTools(lab,available && (!lab.tracked || scene.hasPad))
            Shelf.COLOR,Shelf.TRAIL_COLOR->CustomColor(lab,shelf==Shelf.TRAIL_COLOR)
            else->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),
                verticalAlignment=Alignment.CenterVertically) {
            when(shelf) {
                Shelf.NAV -> {
                    if(!lab.tracked) {
                        Action("俯视") { scene.overhead() }
                        Action("旋转") { scene.rotate(.38f) }
                        Action("缩小") { scene.zoom(.84f) }
                        Action("放大") { scene.zoom(1.18f) }
                    } else {
                        if (preset.mixed) {
                            Action(if(scene.bare) "显示皮肤" else "对照实物",enabled=scene.ready) { scene.compare() }
                        } else {
                            Action("回到透视",enabled=scene.ready) { lab.switchSurround(Surround.MIXED) }
                        }
                        Action("位置微调",enabled=scene.ready) { show(Shelf.FIT) }
                    }
                    Action("复位") { scene.reset() }
                    Spacer(Modifier.weight(1f))
                    Action("试打",enabled=available,primary=true,click=lab::playDemo)
                }
                Shelf.ENV -> {
                    Action("材质 · "+lab.finish.title) { lab.finish=lab.finish.next() }
                    Action("布光 · "+lab.studio.title) { lab.studio=lab.studio.next() }
                    Spacer(Modifier.weight(1f))
                    Action("恢复原色") { lab.finish=Finish.ORIGINAL;lab.studio=StudioLight.ROOM }
                    Action("完成") { show(Shelf.ENV) }
                }
                Shelf.FIT -> {
                    val trim=if(pad) scene.padTrim else scene.deckTrim
                    Action(if(pad) "触控板" else "键盘") { pad=!pad }
                    val direction=when(axis) { 0 -> "左右"; 1 -> "高度"; 2 -> "远近"; else -> "包边" }
                    val value=when(axis) { 0 -> trim.right; 1 -> trim.up; 2 -> trim.near;else -> trim.edge }
                    Action(direction+"  "+value+" mm") { axis=(axis+1)%4 }
                    Action(when(axis) { 0 -> "左"; 1 -> "降"; 2 -> "远";else->"收" }+" 1 mm",
                        enabled=value > if(axis==3) 0 else -12) { scene.shift(pad,axis,-1) }
                    Action(when(axis) { 0 -> "右"; 1 -> "升"; 2 -> "近";else->"扩" }+" 1 mm",
                        enabled=value < if(axis==3) 4 else 12) { scene.shift(pad,axis,1) }
                    if(axis!=3) Action("包边 ${trim.edge} mm") { axis=3 }
                    else Action("原始尺寸",enabled=value!=0) { scene.shift(pad,3,-value) }
                    Spacer(Modifier.weight(1f))
                    Action("完成") { show(Shelf.FIT) }
                }
                else -> Unit
            }
            }
        }
        if(shelf==Shelf.ENV) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Text("切换沉浸度",style=ty.bodyMedium)
            Surround.entries.forEach { target ->
                val active=if(target.mixed) preset.mixed else !preset.mixed && level==target.percent
                Action(if(target.mixed) "实景" else target.label,Modifier.weight(1f).semantics {
                    selected=active
                },enabled=scene.ready && !lab.requestClose && !lab.stageBusy && !lab.busy,primary=active) {
                    if(!active) lab.switchSurround(target)
                }
            }
        }
    }
}
