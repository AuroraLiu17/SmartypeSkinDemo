package com.smartype.skinlab.domain.model

/** Settings for this viewing session only. They never change an imported skin or its export. */
internal enum class Surround(val id:String, val percent:Int) {
    MIXED("SmartypeDesk",0), LIGHT("SmartypeDesk30",30),
    STUDIO("SmartypeDesk60",60), FULL("SmartypeDesk100",100);
    val mixed get()=this==MIXED
    val label get()=if(mixed) "实景透视" else "沉浸 $percent%"
    fun next()=entries[(ordinal+1)%entries.size]
}

internal enum class Finish(val title:String) {
    ORIGINAL("原色"), SOFT("柔光"), PBR("受光");
    fun next()=entries[(ordinal+1)%entries.size]
}

/** Simulation controls, independent of physical room brightness and passthrough. */
internal enum class StudioLight(val title:String, val ambient:Float, val fill:Float) {
    DIM("弱光",.24f,0f), ROOM("自然",1f,0f), BRIGHT("补光",1f,1450f);
    fun next()=entries[(ordinal+1)%entries.size]
}
