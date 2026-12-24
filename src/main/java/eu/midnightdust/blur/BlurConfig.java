package eu.midnightdust.blur;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.polyfrost.compose.render.PolyColor;
import org.polyfrost.oneconfig.api.config.v1.Config;
import org.polyfrost.oneconfig.api.config.v1.ConfigManager;
import org.polyfrost.oneconfig.api.config.v1.Tree;
import org.polyfrost.oneconfig.api.config.v1.annotations.Color;
import org.polyfrost.oneconfig.api.config.v1.annotations.Dropdown;
import org.polyfrost.oneconfig.api.config.v1.annotations.Include;
import org.polyfrost.oneconfig.api.config.v1.annotations.Slider;
import org.polyfrost.oneconfig.api.config.v1.annotations.Switch;
import org.polyfrost.oneconfig.api.config.v1.annotations.TextList;
import org.polyfrost.oneconfig.api.ui.v1.ModToggles;

import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * OneConfig UI for Blur+'s config. {@code blur.json} is read and written in Blur+'s MidnightConfig schema so both
 * ports can share one file. The radius is in {@code options.txt} instead, like Blur+.
 */
public final class BlurConfig extends Config {
    private static final String SCREENS = "Screens";
    private static final String STYLE = "Style";
    private static final String ANIMATIONS = "Animations";

    private static final String FILE = "blur.json";
    private static final String LEGACY_FILE = "legacyguiblur.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    // set when blur.json could not be read or backed up, so saving would destroy the only copy
    private static boolean writeBlocked;
    // "enabled": false from before the switch moved to BlurToggle, kept in blur.json until it is moved over
    private static boolean disableOnMigrate;
    private static boolean toggleReady;

    public static final BlurConfig INSTANCE = new BlurConfig();

    @Include
    public static int configVersion = 3;

    @Switch(title = "Apply Blur to Containers", category = SCREENS)
    public static boolean blurContainers = true;

    @Switch(title = "Apply Blur to Books", category = SCREENS)
    public static boolean blurBooks = true;

    @Switch(title = "Apply Blur to Signs", category = SCREENS)
    public static boolean blurSigns = true;

    @Switch(title = "Apply Blur to Command Blocks", category = SCREENS)
    public static boolean blurCommandBlocks = true;

    @Switch(title = "Apply Blur to Death Screen", category = SCREENS)
    public static boolean blurDeathScreen = false;

    @Switch(title = "Apply Blur to Title Screen", category = SCREENS)
    public static boolean blurTitleScreen = false;

    @Switch(title = "Darken Title Screen Background", category = SCREENS)
    public static boolean darkenTitleScreen = false;

    @Switch(title = "Reduce Blur on In-Game Screens", category = SCREENS)
    public static boolean reduceInGameBlur = false;

    @Switch(title = "Show Screen ID", description = "Shows the current screen's ID in the top left corner of the game window. Use it to find screen IDs to add to the fields below.", category = SCREENS, subcategory = "Advanced")
    public static boolean showScreenID = false;

    @TextList(title = "Force-enabled Screens", description = "Screens where the blur should be force-enabled", category = SCREENS, subcategory = "Advanced")
    public static String[] forceEnabledScreens = {
            "dev.emi.emi.screen.RecipeScreen",
            "mezz.jei.gui.recipes.RecipesGui",
            "me.shedaniel.rei.impl.client.gui.screen.DefaultDisplayViewingScreen"
    };

    @TextList(title = "Force-disabled Screens", description = "Screens where the blur should be force-disabled", category = SCREENS, subcategory = "Advanced")
    public static String[] forceDisabledScreens = {
            "net.irisshaders.iris.gui.screen.ShaderPackScreen"
    };

    @Slider(title = "Radius", description = "Shared with Menu Background Blurriness on newer versions.", category = STYLE, subcategory = "Blur", min = 0, max = MenuBlurriness.MAX)
    public static int radius = MenuBlurriness.DEFAULT;

    @Switch(title = "Gradient as Background", category = STYLE, subcategory = "Gradient")
    public static boolean useGradient = true;

    @Color(title = "Gradient Start Color", category = STYLE, subcategory = "Gradient", alpha = true)
    public static PolyColor gradientStartColor = new PolyColor(75 << 24);

    @Color(title = "Gradient End Color", category = STYLE, subcategory = "Gradient", alpha = true)
    public static PolyColor gradientEndColor = new PolyColor(75 << 24);

    @Slider(title = "Gradient Rotation", category = STYLE, subcategory = "Gradient", min = 0, max = 360)
    public static int gradientRotation = 0;

    @Slider(title = "Fade Time (in milliseconds)", category = ANIMATIONS, subcategory = "Animations", min = 1, max = 2000)
    public static int fadeTimeMillis = 300;

    @Slider(title = "Fade Out Time (in milliseconds)", category = ANIMATIONS, subcategory = "Animations", min = 1, max = 2000)
    public static int fadeOutTimeMillis = 300;

    @Dropdown(title = "Blur Animation Curve", category = ANIMATIONS, subcategory = "Animations", options = {"Flat", "Sine", "Quad", "Cubic", "Quart", "Quint", "Expo", "Circ", "Back", "Elastic"})
    public static Easing blurAnimationCurve = Easing.FLAT;

    @Dropdown(title = "Background Gradient Animation Curve", category = ANIMATIONS, subcategory = "Animations", options = {"Flat", "Sine", "Quad", "Cubic", "Quart", "Quint", "Expo", "Circ", "Back", "Elastic"})
    public static Easing backgroundAnimationCurve = Easing.FLAT;

    private BlurConfig() {
        super(FILE, "assets/blur/icon.png", "Legacy GUI Blur", Category.VISUALS);
    }

    @Override
    protected Tree makeTree() {
        Tree tree = super.makeTree();
        // throwing is the only way custom_save reports failure, so OneConfig can show its write-failed notice
        if (tree != null) tree.addMetadata("custom_save", (Runnable) () -> {
            if (!write()) throw new IllegalStateException("Failed to write " + FILE);
        });
        return tree;
    }

    @Override
    protected void onInitialized(Tree tree) {
        MenuBlurriness.listen(value -> radius = value);
        Path legacy = read();
        if (configVersion < 3) {
            forceEnabledScreens = add(forceEnabledScreens, "mezz.jei.gui.recipes.RecipesGui");
            forceEnabledScreens = add(forceEnabledScreens, "me.shedaniel.rei.impl.client.gui.screen.DefaultDisplayViewingScreen");
            configVersion = 3;
        }
        normalize();
        // retire the legacy file only once blur.json holds its values, so a crash in between re-imports it
        if (write() && legacy != null) {
            try {
                Files.move(legacy, legacy.resolveSibling(LEGACY_FILE + ".migrated"), StandardCopyOption.REPLACE_EXISTING);
                Blur.LOGGER.info("Migrated {}", LEGACY_FILE);
            } catch (IOException e) {
                Blur.LOGGER.warn("Failed to retire {}", legacy, e);
            }
        }
        migrateEnabled(false);
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null && minecraft.options != null && MenuBlurriness.takePendingSave()) minecraft.options.save();
    }

    static synchronized void migrateEnabled(boolean fromToggle) {
        if (fromToggle) toggleReady = true;
        if (!toggleReady || !disableOnMigrate) return;
        ModToggles.setEnabled(BlurToggle.KEY, false);
        disableOnMigrate = false;
        Blur.LOGGER.info("Moved Enable GUI blur = off to the shared {} switch", BlurToggle.KEY);
        write();
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve(FILE);
    }

    /** @return the legacy file to retire once its values are saved, or null if there was none */
    private static Path read() {
        JsonObject json = parse(file());
        if (json != null) apply(json);
        Path legacyPath = ConfigManager.active().getFolder().resolve(LEGACY_FILE);
        JsonObject legacy = parse(legacyPath);
        if (legacy == null) return null;
        // legacyguiblur.json is the file this port last wrote, so it wins over Blur+'s values
        apply(legacy);
        Blur.LOGGER.info("Imported {}", LEGACY_FILE);
        return legacyPath;
    }

    private static JsonObject parse(Path path) {
        if (!Files.isRegularFile(path)) return null;
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return new JsonParser().parse(reader).getAsJsonObject();
        } catch (Exception e) {
            Path backup = path.resolveSibling(path.getFileName() + ".corrupted");
            Blur.LOGGER.warn("Failed to read {}, backing it up to {}", path, backup, e);
            try {
                Files.copy(path, backup, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                Blur.LOGGER.error("Failed to back up {}", path, ex);
                if (path.equals(file())) writeBlocked = true;
            }
            return null;
        }
    }

    private static void apply(JsonObject json) {
        for (Field field : fields()) {
            String name = field.getName();
            try {
                if (field.getType() == PolyColor.class) {
                    PolyColor color = readColor(json, name);
                    if (color != null) field.set(null, color);
                    continue;
                }
                JsonElement value = json.get(name);
                if (value == null || value.isJsonNull()) continue;
                // OneConfig wraps enums as {"class": ..., "value": ...}
                if (value.isJsonObject()) value = value.getAsJsonObject().get("value");
                field.set(null, GSON.fromJson(value, field.getType()));
            } catch (Exception e) {
                Blur.LOGGER.warn("Ignoring invalid config value {}", name, e);
            }
        }
        JsonElement enabled = json.get("enabled");
        if (enabled != null && enabled.isJsonPrimitive() && enabled.getAsJsonPrimitive().isBoolean()) {
            disableOnMigrate = !enabled.getAsBoolean();
        }
        // version 4 only appears in this port's own files and means the same as Blur+'s 3
        if (configVersion == 4 && json.has("radius")) configVersion = 3;
        JsonElement radius = json.get("radius");
        if (radius != null && radius.isJsonPrimitive() && radius.getAsJsonPrimitive().isNumber()) MenuBlurriness.importOld(radius.getAsInt());
    }

    private static PolyColor readColor(JsonObject json, String field) {
        String key = colorKey(field);
        JsonElement hex = json.get(key);
        if (hex != null && hex.isJsonPrimitive()) {
            JsonElement alpha = json.get(key + "Alpha");
            int a = alpha != null && alpha.isJsonPrimitive() ? clamp(alpha.getAsInt(), 0, 255) : 75;
            return chroma(new PolyColor(a << 24 | parseHex(hex.getAsString())), json, key + "Chroma", key + "ChromaSpeed");
        }
        JsonElement legacy = json.get(field);
        if (legacy == null || !legacy.isJsonObject()) return null;
        JsonObject object = legacy.getAsJsonObject();
        JsonElement rgba = object.has("value") ? object.get("value") : object.get("rgba");
        if (rgba == null || !rgba.isJsonArray() || rgba.getAsJsonArray().size() != 4) return null;
        JsonArray c = rgba.getAsJsonArray();
        return chroma(new PolyColor(c.get(3).getAsInt() << 24 | c.get(0).getAsInt() << 16 | c.get(1).getAsInt() << 8 | c.get(2).getAsInt()), object, "chroma", "chromaSpeed");
    }

    private static PolyColor chroma(PolyColor color, JsonObject json, String chromaKey, String speedKey) {
        JsonElement chroma = json.get(chromaKey);
        JsonElement speed = json.get(speedKey);
        boolean enabled = chroma != null && chroma.isJsonPrimitive() && chroma.getAsBoolean();
        return color.withChroma(enabled, speed != null && speed.isJsonPrimitive() ? speed.getAsFloat() : color.getChromaSpeed());
    }

    private static int parseHex(String hex) {
        try {
            return Integer.parseInt(hex.replace("#", ""), 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static boolean write() {
        if (MenuBlurriness.set(radius)) saveOptions();
        if (writeBlocked) return false;
        JsonObject json = new JsonObject();
        for (Field field : fields()) {
            try {
                Object value = field.get(null);
                if (value instanceof PolyColor) {
                    PolyColor color = (PolyColor) value;
                    int argb = color.getRawArgb();
                    String key = colorKey(field.getName());
                    json.addProperty(key, String.format("#%06x", argb & 0xFFFFFF));
                    json.addProperty(key + "Alpha", argb >>> 24);
                    json.addProperty(key + "Chroma", color.getChroma());
                    json.addProperty(key + "ChromaSpeed", color.getChromaSpeed());
                } else {
                    json.add(field.getName(), GSON.toJsonTree(value));
                }
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        if (disableOnMigrate) json.addProperty("enabled", false);
        // keep options only Blur+ has, such as rainbowMode
        JsonObject existing = parse(file());
        if (existing != null) {
            for (Map.Entry<String, JsonElement> entry : existing.entrySet()) {
                String key = entry.getKey();
                if (!json.has(key) && !key.equals("gradientStartColor") && !key.equals("gradientEndColor") && !key.equals("enabled") && !key.equals("radius")) json.add(key, entry.getValue());
            }
        }
        if (writeBlocked) return false;
        Path file = file();
        Path tmp = file.resolveSibling(FILE + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            Files.write(tmp, GSON.toJson(json).getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (Exception e) {
            Blur.LOGGER.error("Failed to write {}", file, e);
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
            }
            return false;
        }
    }

    private static void saveOptions() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null && minecraft.options != null) minecraft.options.save();
    }

    private static String colorKey(String field) {
        return field.substring(0, field.length() - "Color".length());
    }

    private static List<Field> fields() {
        List<Field> fields = new ArrayList<>();
        for (Field field : BlurConfig.class.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (Modifier.isPublic(modifiers) && Modifier.isStatic(modifiers) && !Modifier.isFinal(modifiers) && !field.getName().equals("radius")) fields.add(field);
        }
        return fields;
    }

    public static boolean contains(String[] screens, String screen) {
        return screens != null && Arrays.asList(screens).contains(screen);
    }

    private static void normalize() {
        if (gradientStartColor == null) gradientStartColor = new PolyColor(75 << 24);
        if (gradientEndColor == null) gradientEndColor = new PolyColor(75 << 24);
        radius = MenuBlurriness.clamp(radius);
        gradientRotation = clamp(gradientRotation, 0, 360);
        fadeTimeMillis = clamp(fadeTimeMillis, 1, 2000);
        fadeOutTimeMillis = clamp(fadeOutTimeMillis, 1, 2000);
        if (forceEnabledScreens == null) forceEnabledScreens = new String[0];
        if (forceDisabledScreens == null) forceDisabledScreens = new String[0];
        if (blurAnimationCurve == null) blurAnimationCurve = Easing.FLAT;
        if (backgroundAnimationCurve == null) backgroundAnimationCurve = Easing.FLAT;
    }

    private static String[] add(String[] screens, String screen) {
        if (contains(screens, screen)) return screens;
        String[] result = Arrays.copyOf(screens, screens.length + 1);
        result[screens.length] = screen;
        return result;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public enum Easing {
        FLAT,
        SINE,
        QUAD,
        CUBIC,
        QUART,
        QUINT,
        EXPO,
        CIRC,
        BACK,
        ELASTIC;

        public float apply(float value) {
            switch (this) {
                case SINE :
                    return (float) (0.5D - Math.cos(value * Math.PI) / 2D);
                case QUAD :
                    return value * value;
                case CUBIC :
                    return value * value * value;
                case QUART :
                    return value * value * value * value;
                case QUINT :
                    return value * value * value * value * value;
                case EXPO :
                    return value == 0F ? 0F : (float) Math.pow(2D, 10D * value - 10D);
                case CIRC :
                    return (float) (1D - Math.sqrt(1D - value * value));
                case BACK :
                    return 2.70158F * value * value * value - 1.70158F * value * value;
                case ELASTIC :
                    return value == 0F || value == 1F ? value : (float) (-Math.pow(2D, 10D * value - 10D) * Math.sin((value * 10D - 10.75D) * (2D * Math.PI / 3D)));
                default :
                    return value;
            }
        }
    }
}
