package eu.midnightdust.blur;

import org.polyfrost.oneconfig.api.toggle.v1.ModToggle;
import org.polyfrost.oneconfig.api.ui.v1.ModToggles;

public final class BlurToggle implements ModToggle {
    public static final String KEY = Blur.MOD_ID;

    private final ModToggle shared = ModToggles.handle(KEY);

    public BlurToggle() {
        // OneConfig creates its toggle entrypoints only once disabled-mods is loaded, so a change made now is saved
        BlurConfig.migrateEnabled(true);
    }

    public static boolean enabled() {
        return ModToggles.isEnabled(KEY);
    }

    @Override
    public boolean isEnabled() {
        return shared.isEnabled();
    }

    @Override
    public void setEnabled(boolean enabled) {
        shared.setEnabled(enabled);
    }
}
