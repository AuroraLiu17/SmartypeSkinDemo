package com.smartype.skinlab.domain.model

/** A skin's local choices. Switching sources keeps the recordings private and available. */
data class KeyPlayback(
    val voice: KeySound,
    val enabled: Boolean,
    val recordings: CustomSounds? = null,
    val useRecordings: Boolean = recordings != null,
) {
    init { require(!useRecordings || recordings != null) }
    val current get() = recordings.takeIf { useRecordings }
    val title get() = if (!enabled) "静音" else if (useRecordings) "自定义" else voice.title

    fun choose(next: KeySound) = copy(voice=next, enabled=true, useRecordings=false)
    fun importBank(bank: CustomSounds) = copy(recordings=bank, useRecordings=true, enabled=true)

    companion object {
        fun original(skin: Skin, bank: CustomSounds? = skin.customSounds): KeyPlayback {
            // A bare factory finish is an opt-in instrument, including exported factory derivatives.
            val audible = skin.profile!="factory" || skin.soundOverride!=null || bank!=null
            return KeyPlayback(skin.keySound, audible, bank)
        }
    }
}
