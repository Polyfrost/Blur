package eu.midnightdust.blur;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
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

import java.io.Reader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * OneConfig UI for Blur+'s config. {@code blur.json} is read and written in Blur+'s MidnightConfig schema so both
 * ports can share one file; {@code enabled} and {@code radius} are extra keys only this port uses.
 */
public final class BlurConfig extends Config {
	private static final String GENERAL = "General";
	private static final String SCREENS = "Screens";
	private static final String STYLE = "Style";
	private static final String ANIMATION = "Animation";
	private static final String ADVANCED = "Advanced";

	private static final String FILE = "blur.json";
	private static final String LEGACY_FILE = "legacyguiblur.json";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static final BlurConfig INSTANCE = new BlurConfig();

	@Include
	public static int configVersion = 3;

	@Switch(title = "Enable GUI blur", description = "Disables blur on every screen without changing the individual screen settings.", category = GENERAL)
	public static boolean enabled = true;

	@Switch(title = "Blur containers", category = SCREENS)
	public static boolean blurContainers = true;

	@Switch(title = "Blur books", category = SCREENS)
	public static boolean blurBooks = true;

	@Switch(title = "Blur signs", category = SCREENS)
	public static boolean blurSigns = true;

	@Switch(title = "Blur command blocks", category = SCREENS)
	public static boolean blurCommandBlocks = true;

	@Switch(title = "Blur death screen", category = SCREENS)
	public static boolean blurDeathScreen = false;

	@Switch(title = "Blur title screen", category = SCREENS)
	public static boolean blurTitleScreen = false;

	@Switch(title = "Darken title screen", category = SCREENS)
	public static boolean darkenTitleScreen = false;

	@Switch(title = "Reduce container blur", category = SCREENS)
	public static boolean reduceInGameBlur = false;

	@Switch(title = "Show screen ID", category = ADVANCED)
	public static boolean showScreenID = false;

	@TextList(title = "Always blur these screens", category = ADVANCED)
	public static String[] forceEnabledScreens = {
		"dev.emi.emi.screen.RecipeScreen",
		"mezz.jei.gui.recipes.RecipesGui",
		"me.shedaniel.rei.impl.client.gui.screen.DefaultDisplayViewingScreen"
	};

	@TextList(title = "Never blur these screens", category = ADVANCED)
	public static String[] forceDisabledScreens = {
		"net.irisshaders.iris.gui.screen.ShaderPackScreen"
	};

	@Switch(title = "Use gradient", category = STYLE)
	public static boolean useGradient = true;

	@Slider(title = "Blur radius", category = STYLE, min = 0, max = 100)
	public static int radius = 8;

	@Color(title = "Gradient start color", category = STYLE, alpha = true)
	public static PolyColor gradientStartColor = new PolyColor(75 << 24);

	@Color(title = "Gradient end color", category = STYLE, alpha = true)
	public static PolyColor gradientEndColor = new PolyColor(75 << 24);

	@Slider(title = "Gradient rotation", category = STYLE, min = 0, max = 360)
	public static int gradientRotation = 0;

	@Slider(title = "Fade in", description = "Milliseconds until blur and background reach full strength.", category = ANIMATION, min = 1, max = 2000)
	public static int fadeTimeMillis = 300;

	@Slider(title = "Fade out", description = "Milliseconds until blur and background disappear.", category = ANIMATION, min = 1, max = 2000)
	public static int fadeOutTimeMillis = 300;

	@Dropdown(title = "Blur easing", category = ANIMATION, options = {"Flat", "Sine", "Quad", "Cubic", "Quart", "Quint", "Expo", "Circ", "Back", "Elastic"})
	public static Easing blurAnimationCurve = Easing.FLAT;

	@Dropdown(title = "Background easing", category = ANIMATION, options = {"Flat", "Sine", "Quad", "Cubic", "Quart", "Quint", "Expo", "Circ", "Back", "Elastic"})
	public static Easing backgroundAnimationCurve = Easing.FLAT;

	private BlurConfig() {
		super(FILE, "assets/blur/icon.png", "Legacy GUI Blur", Category.VISUALS);
	}

	@Override
	protected Tree makeTree() {
		Tree tree = super.makeTree();
		if (tree != null) tree.addMetadata("custom_save", (Runnable) BlurConfig::write);
		return tree;
	}

	@Override
	protected void onInitialized(Tree tree) {
		read();
		if (configVersion < 3) {
			forceEnabledScreens = add(forceEnabledScreens, "mezz.jei.gui.recipes.RecipesGui");
			forceEnabledScreens = add(forceEnabledScreens, "me.shedaniel.rei.impl.client.gui.screen.DefaultDisplayViewingScreen");
			configVersion = 3;
		}
		normalize();
		write();
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}

	private static void read() {
		JsonObject json = parse(file());
		boolean ownFormat = json != null && json.has("radius") && !json.has("gradientStartColor");
		JsonObject legacy = ownFormat ? null : parse(ConfigManager.active().getFolder().resolve(LEGACY_FILE));
		if (legacy != null) {
			apply(legacy);
			Blur.LOGGER.info("Imported {}", LEGACY_FILE);
		}
		// legacyguiblur.json is newer than a blur.json that still stores colors as objects
		if (json != null && (legacy == null || !json.has("gradientStartColor"))) apply(json);
	}

	private static JsonObject parse(Path path) {
		if (!Files.isRegularFile(path)) return null;
		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			JsonElement json = new JsonParser().parse(reader);
			return json.isJsonObject() ? json.getAsJsonObject() : null;
		} catch (Exception e) {
			Blur.LOGGER.warn("Failed to read {}", path, e);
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
		// version 4 only appears in this port's own files and means the same as Blur+'s 3
		if (configVersion == 4 && json.has("radius")) configVersion = 3;
	}

	private static PolyColor readColor(JsonObject json, String field) {
		String key = colorKey(field);
		JsonElement hex = json.get(key);
		if (hex != null && hex.isJsonPrimitive()) {
			JsonElement alpha = json.get(key + "Alpha");
			int a = alpha != null && alpha.isJsonPrimitive() ? clamp(alpha.getAsInt(), 0, 255) : 75;
			return new PolyColor(a << 24 | parseHex(hex.getAsString()));
		}
		JsonElement legacy = json.get(field);
		if (legacy == null || !legacy.isJsonObject()) return null;
		JsonObject object = legacy.getAsJsonObject();
		JsonElement rgba = object.has("value") ? object.get("value") : object.get("rgba");
		if (rgba == null || !rgba.isJsonArray() || rgba.getAsJsonArray().size() != 4) return null;
		JsonArray c = rgba.getAsJsonArray();
		return new PolyColor(c.get(3).getAsInt() << 24 | c.get(0).getAsInt() << 16 | c.get(1).getAsInt() << 8 | c.get(2).getAsInt());
	}

	private static int parseHex(String hex) {
		try {
			return Integer.parseInt(hex.replace("#", ""), 16) & 0xFFFFFF;
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static void write() {
		JsonObject json = new JsonObject();
		for (Field field : fields()) {
			try {
				Object value = field.get(null);
				if (value instanceof PolyColor) {
					int argb = ((PolyColor) value).getRawArgb();
					String key = colorKey(field.getName());
					json.addProperty(key, String.format("#%06x", argb & 0xFFFFFF));
					json.addProperty(key + "Alpha", argb >>> 24);
				} else {
					json.add(field.getName(), GSON.toJsonTree(value));
				}
			} catch (IllegalAccessException e) {
				throw new IllegalStateException(e);
			}
		}
		// keep options only Blur+ has, such as rainbowMode
		JsonObject existing = parse(file());
		if (existing != null) {
			for (Map.Entry<String, JsonElement> entry : existing.entrySet()) {
				String key = entry.getKey();
				if (!json.has(key) && !key.equals("gradientStartColor") && !key.equals("gradientEndColor")) json.add(key, entry.getValue());
			}
		}
		Path file = file();
		try {
			Files.createDirectories(file.getParent());
			Files.write(file, GSON.toJson(json).getBytes(StandardCharsets.UTF_8));
		} catch (Exception e) {
			Blur.LOGGER.error("Failed to write {}", file, e);
		}
	}

	private static String colorKey(String field) {
		return field.substring(0, field.length() - "Color".length());
	}

	private static List<Field> fields() {
		List<Field> fields = new ArrayList<>();
		for (Field field : BlurConfig.class.getDeclaredFields()) {
			int modifiers = field.getModifiers();
			if (Modifier.isPublic(modifiers) && Modifier.isStatic(modifiers) && !Modifier.isFinal(modifiers)) fields.add(field);
		}
		return fields;
	}

	public static boolean contains(String[] screens, String screen) {
		return screens != null && Arrays.asList(screens).contains(screen);
	}

	private static void normalize() {
		if (gradientStartColor == null) gradientStartColor = new PolyColor(75 << 24);
		if (gradientEndColor == null) gradientEndColor = new PolyColor(75 << 24);
		radius = clamp(radius, 0, 100);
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
				case SINE: return (float) (0.5D - Math.cos(value * Math.PI) / 2D);
				case QUAD: return value * value;
				case CUBIC: return value * value * value;
				case QUART: return value * value * value * value;
				case QUINT: return value * value * value * value * value;
				case EXPO: return value == 0F ? 0F : (float) Math.pow(2D, 10D * value - 10D);
				case CIRC: return (float) (1D - Math.sqrt(1D - value * value));
				case BACK: return 2.70158F * value * value * value - 1.70158F * value * value;
				case ELASTIC:
					return value == 0F || value == 1F ? value : (float) (-Math.pow(2D, 10D * value - 10D) * Math.sin((value * 10D - 10.75D) * (2D * Math.PI / 3D)));
				default: return value;
			}
		}
	}
}
