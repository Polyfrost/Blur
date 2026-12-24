package eu.midnightdust.blur;

import java.util.function.IntConsumer;

public final class MenuBlurriness {
    public static final String KEY = "menuBackgroundBlurriness";
    public static final int DEFAULT = 5;
    public static final int MAX = 20;
    private static final int OLD_DEFAULT = 8;

    private static int value = DEFAULT;
    private static IntConsumer listener;
    private static boolean fromOptions;
    private static boolean pendingSave;

    private MenuBlurriness() {
    }

    public static int get() {
        return value;
    }

    public static void load(String raw) {
        try {
            value = clamp(Integer.parseInt(raw.trim()));
            fromOptions = true;
            pendingSave = false;
        } catch (NumberFormatException e) {
            Blur.LOGGER.warn("Ignoring invalid {} value {}", KEY, raw);
            return;
        }
        if (listener != null) listener.accept(value);
    }

    static void importOld(int radius) {
        if (fromOptions) return;
        value = radius == OLD_DEFAULT ? DEFAULT : clamp(radius);
        pendingSave = true;
        if (listener != null) listener.accept(value);
    }

    public static boolean takePendingSave() {
        boolean save = pendingSave;
        pendingSave = false;
        return save;
    }

    public static boolean set(int radius) {
        radius = clamp(radius);
        if (radius == value) return false;
        value = radius;
        return true;
    }

    static void listen(IntConsumer listener) {
        MenuBlurriness.listener = listener;
        listener.accept(value);
    }

    public static int clamp(int radius) {
        return Math.max(0, Math.min(MAX, radius));
    }
}
