package com.smartype.skinlab

import android.view.KeyEvent
import com.smartype.skinlab.domain.model.Mode
import com.smartype.skinlab.domain.model.ResponseSample
import com.smartype.skinlab.domain.model.Presses
import com.smartype.skinlab.domain.usecase.SkinCodec
import com.smartype.skinlab.domain.usecase.readTemplate
import com.smartype.skinlab.platform.physicalCode
import com.smartype.skinlab.render.DeskScene
import java.io.File
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test

/** Deterministic software checks. These do not send keystrokes, sample a device, or measure latency. */
class KeyboardResponseTest {
    private val layout = readTemplate(File("../creator/smartype-skin/assets/layout.json").inputStream())
    private val light = SkinCodec(layout) { error("Unexpected bitmap in Aurora") }.decode(
        File("src/main/assets/skins/Aurora.skin.json").readBytes()
    ).backlight
    private val state = Presses(layout.size)

    private fun position(code: Int): Int {
        val physical = checkNotNull(physicalCode(code))
        return layout.indexOfFirst { it.code == physical }.also { assertTrue(physical, it >= 0) }
    }

    private fun level(slot: Int, at: Long): Int =
        (light.level(at, state.held(slot, at), state.releasedAt(slot, at)) * DeskScene.LEVELS).roundToInt()

    @Test fun frameTimingAggregatesSimultaneousEdgesAndIgnoresCancelledInput() {
        val counter=ResponseSample()
        counter.edge(true,true,99,100)
        counter.edge(true,true,101,102)
        counter.submitted(110,2)
        counter.edge(false,false,130,132)
        counter.cancelPending()
        counter.submitted(200,0)
        assertNull(counter.endBurst(1600))
        assertEquals("Stage input totals down=2 up=1 externalDown=2 updates=1 updatesWithLight=1 sumToEcsMs=11 maxToEcsMs=11",
            counter.endBurst(1800))
        assertNull(counter.endBurst(1900,true))
        state.tap(0,0,180)
        assertEquals(180L,state.timeout(0,100))
        assertEquals(Long.MAX_VALUE,state.timeout(0,180))
        state.down(0,true,120)
        assertEquals(Long.MAX_VALUE,state.timeout(0,130))
    }

    @Test fun routesOnlyMappedKeysAndIsolatesEachSlot() {
        val routes = (0..511).mapNotNull { code -> physicalCode(code)?.let { code to it } }
        assertNull(physicalCode(KeyEvent.KEYCODE_POWER))
        assertEquals(layout.map { it.code }.toSet() - "Power", routes.map { it.second }.toSet())
        assertEquals(77, routes.size)
        assertEquals("KeyH", physicalCode(KeyEvent.KEYCODE_H))
        assertEquals("ShiftLeft", physicalCode(KeyEvent.KEYCODE_SHIFT_LEFT))
        assertEquals("ShiftRight", physicalCode(KeyEvent.KEYCODE_SHIFT_RIGHT))
        assertEquals("ArrowRight", physicalCode(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals("Escape", physicalCode(KeyEvent.KEYCODE_ESCAPE))
        assertEquals("ControlLeft", physicalCode(KeyEvent.KEYCODE_CTRL_LEFT))
        assertEquals(Mode.REACTIVE, light.mode)
        for ((code, name) in routes) {
            val i = position(code)
            assertTrue(state.down(i, true, 1000))
            assertFalse(state.down(i, true, 1070))
            for (j in layout.indices) {
                assertEquals(name, if (j == i) DeskScene.LEVELS else 0, level(j, 1000))
                assertEquals(name, if (j == i) DeskScene.LEVELS else 0, level(j, 4000))
            }
            assertTrue(state.down(i, false, 4050))
            assertFalse(state.down(i, false, 4060))
            assertEquals(4050L, state.releasedAt(i, 4060))
            assertTrue(layout.indices.all { level(it, 4810) == 0 })
            state.clear()
        }
    }

    @Test fun holdTwoKeysThenReleaseAndRetriggerIndependently() {
        val a = position(KeyEvent.KEYCODE_A)
        val s = position(KeyEvent.KEYCODE_S)
        val d = position(KeyEvent.KEYCODE_D)
        val full = DeskScene.LEVELS
        state.down(a, true, 1000)
        state.down(s, true, 1060)
        state.down(a, false, 1100)
        assertEquals(full, level(s, 1370))
        assertEquals(106, level(a, 1370))
        assertEquals(0, level(d, 1370))
        state.down(a, true, 1371)
        assertEquals(full, level(a, 1371))
        state.down(s, false, 1390)
        assertEquals(0, level(s, 2150))
        assertEquals(full, level(a, 2150))
        state.clear()
        assertTrue(layout.indices.all { level(it, 2151) == 0 })
    }

    @Test fun auroraCurveAndQuantizedLightTailAreDistinct() {
        val s = position(KeyEvent.KEYCODE_S)
        assertEquals(760, light.decayMs)
        assertEquals(255, DeskScene.LEVELS)
        state.down(s, true, 1000)
        state.down(s, false, 2000)
        val steps = (0L..760L).map { level(s, 2000 + it) }
        assertEquals(255, steps.first())
        assertTrue(steps.zipWithNext().all { (a,b) -> b <= a })
        assertEquals(727, steps.indexOfFirst { it == 0 })
        assertTrue(light.level(2727, false, 2000) > 0f)
        assertEquals(0f, light.level(2760, false, 2000))
    }
}
