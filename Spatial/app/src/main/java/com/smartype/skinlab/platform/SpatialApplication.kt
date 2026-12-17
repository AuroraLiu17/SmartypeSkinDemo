package com.smartype.skinlab.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.smartype.skinlab.data.repository.SkinRepository
import com.smartype.skinlab.mainApp
import com.smartype.skinlab.ui.lab.LabViewModel

class SpatialApplication : Application() {
    // Shared and Stage containers are separate compositions. Hold one app session across both.
    internal val lab by lazy { LabViewModel(this,SkinRepository(this)) }
    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(Hardware { lab })
        launch(::mainApp)
    }
}
