package com.smartype.skinlab

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.*
import com.smartype.skinlab.platform.SpatialApplication
import com.smartype.skinlab.domain.model.Surround
import com.smartype.skinlab.ui.lab.LabScreen
import com.smartype.skinlab.ui.stage.KeyboardStage

const val HOME = "SmartypeLibrary"

fun mainApp(scope: SpatialAppScope) = with(scope) {
    DefaultWindowContainer {
        PicoTheme {
            LabScreen((LocalContext.current.applicationContext as SpatialApplication).lab,
                Modifier.windowConstraints(width=1040.dp,height=632.dp))
        }
    }
    for (preset in Surround.entries) {
        val range = if(preset.mixed) Immersion.Default else Immersion(default=preset.percent,min=5,max=100)
        Stage(id=preset.id,immersion=range) {
            PicoTheme { KeyboardStage((LocalContext.current.applicationContext as SpatialApplication).lab, preset) }
        }
    }
}
