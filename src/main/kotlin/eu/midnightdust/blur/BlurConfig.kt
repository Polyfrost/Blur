package eu.midnightdust.blur

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import org.polyfrost.compose.render.PolyColor
import org.polyfrost.oneconfig.api.config.v1.Config
import org.polyfrost.oneconfig.api.config.v1.ConfigManager
import org.polyfrost.oneconfig.api.config.v1.Tree
import org.polyfrost.oneconfig.api.config.v1.addDependency
import org.polyfrost.oneconfig.api.config.v1.annotations.Color
import org.polyfrost.oneconfig.api.config.v1.annotations.Dropdown
import org.polyfrost.oneconfig.api.config.v1.annotations.Include
import org.polyfrost.oneconfig.api.config.v1.annotations.Slider
import org.polyfrost.oneconfig.api.config.v1.annotations.Switch
import org.polyfrost.oneconfig.api.config.v1.annotations.TextList
import org.polyfrost.oneconfig.api.config.v1.disabledWhen
import org.polyfrost.oneconfig.api.ui.v1.ModToggles
import java.io.IOException
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val SCREENS = "Screens"
private const val STYLE = "Style"
private const val ANIMATIONS = "Animations"

private const val FILE = "blur.json"
private const val LEGACY_FILE = "legacyguiblur.json"
private val GSON = GsonBuilder().setPrettyPrinting().create()

/**
 * OneConfig UI for Blur+'s config. `blur.json` is read and written in Blur+'s MidnightConfig schema so both
 * ports can share one file. The radius is in `options.txt` instead, like Blur+.
 */
object BlurConfig : Config(FILE, "assets/blur/icon.png", "Legacy GUI Blur", Category.VISUALS) {
    // set when blur.json could not be read or backed up, so saving would destroy the only copy
    private var writeBlocked = false

    // "enabled": false from before the switch moved to BlurToggle, kept in blur.json until it is moved over
    private var disableOnMigrate = false
    private var toggleReady = false

    @Include
    @JvmField
    var configVersion = 3

    @Switch(title = "Apply Blur to Containers", category = SCREENS)
    @JvmField
    var blurContainers = true

    @Switch(title = "Apply Blur to Books", category = SCREENS)
    @JvmField
    var blurBooks = true

    @Switch(title = "Apply Blur to Signs", category = SCREENS)
    @JvmField
    var blurSigns = true

    @Switch(title = "Apply Blur to Command Blocks", category = SCREENS)
    @JvmField
    var blurCommandBlocks = true

    @Switch(title = "Apply Blur to Death Screen", category = SCREENS)
    @JvmField
    var blurDeathScreen = false

    @Switch(title = "Apply Blur to Title Screen", category = SCREENS)
    @JvmField
    var blurTitleScreen = false

    @Switch(title = "Darken Title Screen Background", category = SCREENS)
    @JvmField
    var darkenTitleScreen = false

    @Switch(title = "Reduce Blur on In-Game Screens", category = SCREENS)
    @JvmField
    var reduceInGameBlur = false

    @Switch(title = "Show Screen ID", description = "Shows the current screen's ID in the top left corner of the game window. Use it to find screen IDs to add to the fields below.", category = SCREENS, subcategory = "Advanced")
    @JvmField
    var showScreenID = false

    // null when OneConfig reloads a blur.json with a broken list
    @TextList(title = "Force-enabled Screens", description = "Screens where the blur should be force-enabled", category = SCREENS, subcategory = "Advanced")
    @JvmField
    var forceEnabledScreens: Array<String>? = arrayOf(
        "dev.emi.emi.screen.RecipeScreen",
        "mezz.jei.gui.recipes.RecipesGui",
        "me.shedaniel.rei.impl.client.gui.screen.DefaultDisplayViewingScreen",
    )

    @TextList(title = "Force-disabled Screens", description = "Screens where the blur should be force-disabled", category = SCREENS, subcategory = "Advanced")
    @JvmField
    var forceDisabledScreens: Array<String>? = arrayOf(
        "net.irisshaders.iris.gui.screen.ShaderPackScreen",
    )

    @Slider(title = "Radius", description = "Shared with Menu Background Blurriness on newer versions.", category = STYLE, subcategory = "Blur", min = 0F, max = MenuBlurriness.MAX.toFloat())
    @JvmField
    var radius = MenuBlurriness.DEFAULT

    @Switch(title = "Gradient as Background", category = STYLE, subcategory = "Gradient")
    @JvmField
    var useGradient = true

    @Color(title = "Gradient Start Color", category = STYLE, subcategory = "Gradient", alpha = true)
    @JvmField
    var gradientStartColor = PolyColor(75 shl 24)

    @Color(title = "Gradient End Color", category = STYLE, subcategory = "Gradient", alpha = true)
    @JvmField
    var gradientEndColor = PolyColor(75 shl 24)

    @Slider(title = "Gradient Rotation", category = STYLE, subcategory = "Gradient", min = 0F, max = 360F)
    @JvmField
    var gradientRotation = 0

    @Slider(title = "Fade Time (in milliseconds)", category = ANIMATIONS, subcategory = "Animations", min = 1F, max = 2000F)
    @JvmField
    var fadeTimeMillis = 300

    @Slider(title = "Fade Out Time (in milliseconds)", category = ANIMATIONS, subcategory = "Animations", min = 1F, max = 2000F)
    @JvmField
    var fadeOutTimeMillis = 300

    @Dropdown(title = "Blur Animation Curve", category = ANIMATIONS, subcategory = "Animations", options = ["Flat", "Sine", "Quad", "Cubic", "Quart", "Quint", "Expo", "Circ", "Back", "Elastic"])
    @JvmField
    var blurAnimationCurve = Easing.FLAT

    @Dropdown(title = "Background Gradient Animation Curve", category = ANIMATIONS, subcategory = "Animations", options = ["Flat", "Sine", "Quad", "Cubic", "Quart", "Quint", "Expo", "Circ", "Back", "Elastic"])
    @JvmField
    var backgroundAnimationCurve = Easing.FLAT

    override fun makeTree(): Tree? {
        val tree: Tree = super.makeTree() ?: return null
        // throwing is the only way custom_save reports failure, so OneConfig can show its write-failed notice
        tree.addMetadata("custom_save", Runnable { check(write()) { "Failed to write $FILE" } })
        return tree
    }

    override fun onInitialized(tree: Tree) {
        MenuBlurriness.listen { radius = it }
        val legacy = read()
        if (configVersion < 3) {
            forceEnabledScreens = add(forceEnabledScreens, "mezz.jei.gui.recipes.RecipesGui")
            forceEnabledScreens = add(forceEnabledScreens, "me.shedaniel.rei.impl.client.gui.screen.DefaultDisplayViewingScreen")
            configVersion = 3
        }
        normalize()
        for (option in listOf("gradientStartColor", "gradientEndColor", "gradientRotation", "backgroundAnimationCurve", "darkenTitleScreen")) {
            tree.addDependency(option, "useGradient")
        }
        tree.getProp("darkenTitleScreen").disabledWhen(
            tree.getProp("blurTitleScreen"), tree.getProp("forceEnabledScreens"), tree.getProp("forceDisabledScreens"),
        ) {
            val title = TitleScreen::class.java.name
            forceDisabledScreens?.contains(title) == true || (!blurTitleScreen && forceEnabledScreens?.contains(title) != true)
        }
        // retire the legacy file only once blur.json holds its values, so a crash in between re-imports it
        if (write() && legacy != null) {
            try {
                Files.move(legacy, legacy.resolveSibling("$LEGACY_FILE.migrated"), StandardCopyOption.REPLACE_EXISTING)
                Blur.LOGGER.info("Migrated {}", LEGACY_FILE)
            } catch (e: IOException) {
                Blur.LOGGER.warn("Failed to retire {}", legacy, e)
            }
        }
        migrateEnabled(false)
        if (Minecraft.getInstance()?.options != null && MenuBlurriness.takePendingSave()) saveOptions()
    }

    @Synchronized
    fun migrateEnabled(fromToggle: Boolean) {
        if (fromToggle) toggleReady = true
        if (!toggleReady || !disableOnMigrate) return
        ModToggles.setEnabled(Blur.MOD_ID, false)
        disableOnMigrate = false
        Blur.LOGGER.info("Moved Enable GUI blur = off to the shared {} switch", Blur.MOD_ID)
        write()
    }

    private fun file(): Path = FabricLoader.getInstance().configDir.resolve(FILE)

    /**
     * Returns the legacy file to retire once its values are saved, or null if there was none.
     */
    private fun read(): Path? {
        parse(file())?.let(::apply)
        val legacyPath = ConfigManager.active().folder.resolve(LEGACY_FILE)
        val legacy = parse(legacyPath) ?: return null
        // legacyguiblur.json is the file this port last wrote, so it wins over Blur+'s values
        apply(legacy)
        Blur.LOGGER.info("Imported {}", LEGACY_FILE)
        return legacyPath
    }

    private fun parse(path: Path): JsonObject? {
        if (!Files.isRegularFile(path)) return null
        try {
            return Files.newBufferedReader(path).use { GSON.fromJson(it, JsonObject::class.java) } ?: throw IOException("$path is empty")
        } catch (e: Exception) {
            val backup = path.resolveSibling("${path.fileName}.corrupted")
            Blur.LOGGER.warn("Failed to read {}, backing it up to {}", path, backup, e)
            try {
                Files.copy(path, backup, StandardCopyOption.REPLACE_EXISTING)
            } catch (ex: IOException) {
                Blur.LOGGER.error("Failed to back up {}", path, ex)
                if (path == file()) writeBlocked = true
            }
            return null
        }
    }

    private fun apply(json: JsonObject) {
        for (field in fields()) {
            val name = field.name
            try {
                if (field.type == PolyColor::class.java) {
                    readColor(json, name)?.let { field.set(null, it) }
                    continue
                }
                var value: JsonElement? = json[name]
                if (value == null || value.isJsonNull) continue
                // OneConfig wraps enums as {"class": ..., "value": ...}
                if (value.isJsonObject) value = value.asJsonObject["value"]
                field.set(null, GSON.fromJson<Any>(value, field.type))
            } catch (e: Exception) {
                Blur.LOGGER.warn("Ignoring invalid config value {}", name, e)
            }
        }
        val enabled: JsonElement? = json["enabled"]
        if (enabled != null && enabled.isJsonPrimitive && enabled.asJsonPrimitive.isBoolean) {
            disableOnMigrate = !enabled.asBoolean
        }
        // version 4 only appears in this port's own files and means the same as Blur+'s 3
        if (configVersion == 4 && json.has("radius")) configVersion = 3
        val radius: JsonElement? = json["radius"]
        if (radius != null && radius.isJsonPrimitive && radius.asJsonPrimitive.isNumber) MenuBlurriness.importOld(radius.asInt)
    }

    private fun readColor(json: JsonObject, field: String): PolyColor? {
        val key = colorKey(field)
        val hex: JsonElement? = json[key]
        if (hex != null && hex.isJsonPrimitive) {
            val alpha: JsonElement? = json[key + "Alpha"]
            val a = if (alpha != null && alpha.isJsonPrimitive) alpha.asInt.coerceIn(0, 255) else 75
            return chroma(PolyColor((a shl 24) or parseHex(hex.asString)), json, key + "Chroma", key + "ChromaSpeed")
        }
        val legacy: JsonElement? = json[field]
        if (legacy == null || !legacy.isJsonObject) return null
        val color = legacy.asJsonObject
        val rgba: JsonElement? = if (color.has("value")) color["value"] else color["rgba"]
        if (rgba == null || !rgba.isJsonArray || rgba.asJsonArray.size() != 4) return null
        val c = rgba.asJsonArray
        val argb = (c[3].asInt shl 24) or (c[0].asInt shl 16) or (c[1].asInt shl 8) or c[2].asInt
        return chroma(PolyColor(argb), color, "chroma", "chromaSpeed")
    }

    private fun chroma(color: PolyColor, json: JsonObject, chromaKey: String, speedKey: String): PolyColor {
        val chroma: JsonElement? = json[chromaKey]
        val speed: JsonElement? = json[speedKey]
        val enabled = chroma != null && chroma.isJsonPrimitive && chroma.asBoolean
        return color.withChroma(enabled, if (speed != null && speed.isJsonPrimitive) speed.asFloat else color.chromaSpeed)
    }

    private fun parseHex(hex: String): Int = (hex.replace("#", "").toIntOrNull(16) ?: 0) and 0xFFFFFF

    private fun write(): Boolean {
        if (MenuBlurriness.set(radius)) saveOptions()
        if (writeBlocked) return false
        val json = JsonObject()
        for (field in fields()) {
            val value: Any? = field.get(null)
            if (value is PolyColor) {
                val argb = value.rawArgb
                val key = colorKey(field.name)
                json.addProperty(key, "#%06x".format(argb and 0xFFFFFF))
                json.addProperty(key + "Alpha", argb ushr 24)
                json.addProperty(key + "Chroma", value.chroma)
                json.addProperty(key + "ChromaSpeed", value.chromaSpeed)
            } else {
                json.add(field.name, GSON.toJsonTree(value))
            }
        }
        if (disableOnMigrate) json.addProperty("enabled", false)
        // keep options only Blur+ has, such as rainbowMode
        parse(file())?.entrySet()?.forEach { (key, value) ->
            if (!json.has(key) && key !in REPLACED_KEYS) json.add(key, value)
        }
        if (writeBlocked) return false
        val file = file()
        val tmp = file.resolveSibling("${file.fileName}.tmp")
        try {
            Files.createDirectories(file.parent)
            Files.write(tmp, GSON.toJson(json).toByteArray())
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
            }
            return true
        } catch (e: Exception) {
            Blur.LOGGER.error("Failed to write {}", file, e)
            try {
                Files.deleteIfExists(tmp)
            } catch (_: IOException) {
                // the next save overwrites it
            }
            return false
        }
    }

    private fun saveOptions() {
        Minecraft.getInstance()?.options?.save()
    }

    private fun colorKey(field: String): String = field.removeSuffix("Color")

    // blur.json's keys come from these fields, in declaration order
    private fun fields(): List<Field> = BlurConfig::class.java.declaredFields.filter {
        val modifiers = it.modifiers
        Modifier.isPublic(modifiers) && Modifier.isStatic(modifiers) && !Modifier.isFinal(modifiers) && it.name != "radius"
    }

    private fun normalize() {
        // Gson and OneConfig store null for values they don't know, whatever the field's type says
        for (field in fields()) {
            if (field.get(null) != null) continue
            when (field.type) {
                PolyColor::class.java -> field.set(null, PolyColor(75 shl 24))
                Easing::class.java -> field.set(null, Easing.FLAT)
                else -> field.set(null, emptyArray<String>())
            }
        }
        radius = MenuBlurriness.clamp(radius)
        gradientRotation = gradientRotation.coerceIn(0, 360)
        fadeTimeMillis = fadeTimeMillis.coerceIn(1, 2000)
        fadeOutTimeMillis = fadeOutTimeMillis.coerceIn(1, 2000)
    }

    private fun add(screens: Array<String>?, screen: String): Array<String> = when {
        screens == null -> arrayOf(screen)
        screen in screens -> screens
        else -> screens + screen
    }

    enum class Easing {
        FLAT,
        SINE,
        QUAD,
        CUBIC,
        QUART,
        QUINT,
        EXPO,
        CIRC,
        BACK,
        ELASTIC,
        ;

        fun apply(value: Float): Float = when (this) {
            FLAT -> value
            SINE -> (0.5 - cos(value * Math.PI) / 2.0).toFloat()
            QUAD -> value * value
            CUBIC -> value * value * value
            QUART -> value * value * value * value
            QUINT -> value * value * value * value * value
            EXPO -> if (value == 0F) 0F else 2.0.pow(10.0 * value - 10.0).toFloat()
            CIRC -> (1.0 - sqrt(1.0 - value * value)).toFloat()
            BACK -> 2.70158F * value * value * value - 1.70158F * value * value
            ELASTIC -> if (value == 0F || value == 1F) value else (-(2.0.pow(10.0 * value - 10.0)) * sin((value * 10.0 - 10.75) * (2.0 * Math.PI / 3.0))).toFloat()
        }
    }
}

// written under other names, or no longer in blur.json
private val REPLACED_KEYS = setOf("gradientStartColor", "gradientEndColor", "enabled", "radius")
