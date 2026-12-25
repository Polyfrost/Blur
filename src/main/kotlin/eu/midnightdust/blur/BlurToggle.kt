package eu.midnightdust.blur

import org.polyfrost.oneconfig.api.toggle.v1.ModToggle
import org.polyfrost.oneconfig.api.ui.v1.ModToggles

class BlurToggle : ModToggle {
    private val shared = ModToggles.handle(Blur.MOD_ID)

    init {
        // OneConfig creates its toggle entrypoints only once disabled-mods is loaded, so a change made now is saved
        BlurConfig.migrateEnabled(true)
    }

    override fun isEnabled(): Boolean = shared.isEnabled

    override fun setEnabled(enabled: Boolean) {
        shared.isEnabled = enabled
    }
}
