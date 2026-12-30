package eu.midnightdust.blur

import com.mojang.blaze3d.pipeline.RenderTarget
import com.mojang.blaze3d.platform.GlStateManager
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiElement
import net.minecraft.client.gui.screen.game.BookEditScreen
import net.minecraft.client.gui.screen.game.CommandBlockScreen
import net.minecraft.client.gui.screen.game.DeathScreen
import net.minecraft.client.gui.screen.game.SignEditScreen
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.render.PostPass
import net.minecraft.client.renderer.PostChain
import net.minecraft.resources.ResourceLocation
import org.lwjgl.opengl.GL11
import org.lwjgl.util.vector.Matrix4f
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.ModToggles
import org.polyfrost.oneconfig.api.ui.v1.OneConfigUI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object BlurRenderer : GuiElement() {
    private val SHADER = ResourceLocation(Blur.MOD_ID, "shaders/post/fade_in_blur.json")

    // programs share the minecraft namespace on 1.8.9; OneConfig ships a fade_in_blur that would replace ours
    private const val BLUR_PROGRAM = "legacy_gui_blur"
    private const val COPY_PROGRAM = "legacy_gui_blur_copy"

    private var shader: PostChain? = null
    private var shaderMain: RenderTarget? = null
    private var shaderWidth = 0
    private var shaderHeight = 0
    private var shaderScale = 0
    private var blurTarget = false
    private var backgroundTarget = false
    private var reduced = false
    private var transitionStarted = 0L
    private var blurStart = 0F
    private var backgroundStart = 0F
    private var blurProgress = 0F
    private var backgroundProgress = 0F

    @JvmStatic
    fun render() {
        if (!ModToggles.isEnabled(Blur.MOD_ID)) {
            disable()
            return
        }

        val minecraft = Minecraft.getInstance()
        updateTarget(minecraft.screen)
        updateProgress()

        if (blurProgress < 0.001F) return

        if (blurTarget) reduced = isReducedBlur(minecraft.screen)
        val blurRadius = BlurConfig.radius * (if (reduced) 0.5F else 1F)
        val scale = downscaleFor(blurRadius)
        if (scale == 1 && blurRadius * blurProgress < 1F) return
        val chain = loadShader(minecraft, scale) ?: return
        val passes = chain.passes
        for (i in passes.indices) {
            val effect = passes[i].effect
            effect.getUniform("Radius")?.set(blurRadius / scale)
            effect.getUniform("Progress")?.set(blurProgress)
        }
        val main = minecraft.mainRenderTarget
        val filterMode = main.filterMode
        main.setFilterMode(GL11.GL_LINEAR)
        chain.process(0F)
        GlStateManager.enableDepthTest()
        main.setFilterMode(filterMode)
    }

    private fun downscaleFor(radius: Float): Int = when {
        radius >= 12F -> 4
        radius >= 3F -> 2
        else -> 1
    }

    @JvmStatic
    fun renderBackground(screen: Screen): Boolean {
        if (!ModToggles.isEnabled(Blur.MOD_ID)) return false
        // render() skips menus without a world
        if (screen === Minecraft.getInstance().screen) {
            updateTarget(screen)
            updateProgress()
        }
        if (!backgroundTarget || !BlurConfig.useGradient) return false
        // Hide vanilla background before the fade shows
        if (backgroundProgress < 0.001F) return true

        val width = screen.width
        val height = screen.height
        val scale = sqrt((width * width + height * height).toDouble()).toFloat() / min(width, height)
        GL11.glPushMatrix()
        GL11.glTranslatef(width / 2F, height / 2F, 0F)
        GL11.glRotatef(BlurConfig.gradientRotation.toFloat(), 0F, 0F, 1F)
        GL11.glScalef(scale, scale, 1F)
        fillGradient(-width / 2, -height / 2, width / 2, height / 2, color(false), color(true))
        GL11.glPopMatrix()
        return true
    }

    private fun updateTarget(screen: Screen?) {
        val nextBlur = shouldBlur(screen)
        val nextBackground = shouldDrawBackground(screen, nextBlur)
        if (nextBlur == blurTarget && nextBackground == backgroundTarget) return

        updateProgress()
        blurTarget = nextBlur
        backgroundTarget = nextBackground
        blurStart = blurProgress
        backgroundStart = backgroundProgress
        transitionStarted = System.nanoTime()
    }

    private fun updateProgress() {
        if (transitionStarted == 0L) return
        val elapsed = (System.nanoTime() - transitionStarted) / 1_000_000F
        val blurProgressTime = min(elapsed / (if (blurTarget) BlurConfig.fadeTimeMillis else BlurConfig.fadeOutTimeMillis), 1F)
        val backgroundProgressTime = min(elapsed / (if (backgroundTarget) BlurConfig.fadeTimeMillis else BlurConfig.fadeOutTimeMillis), 1F)
        blurProgress = interpolate(blurStart, if (blurTarget) 1F else 0F, BlurConfig.blurAnimationCurve.apply(blurProgressTime))
        backgroundProgress = interpolate(backgroundStart, if (backgroundTarget) 1F else 0F, BlurConfig.backgroundAnimationCurve.apply(backgroundProgressTime))
    }

    private fun loadShader(minecraft: Minecraft, scale: Int): PostChain? {
        val main = minecraft.mainRenderTarget
        if (shaderMain !== main || shaderWidth != main.width || shaderHeight != main.height || shaderScale != scale) closeShader()
        shader?.let { return it }

        try {
            val chain = PostChain(minecraft.textureManager, minecraft.resourceManager, main, SHADER)
            shader = chain
            buildPasses(chain, main, scale)
            shaderMain = main
            shaderWidth = main.width
            shaderHeight = main.height
            shaderScale = scale
            return chain
        } catch (e: Exception) {
            Blur.LOGGER.warn("Could not load Legacy GUI Blur shader", e)
            closeShader()
            return null
        }
    }

    private fun buildPasses(chain: PostChain, main: RenderTarget, scale: Int) {
        var low = main
        var step = 2
        while (step <= scale) {
            val next = addTarget(chain, "down$step", max(1, main.width / step), max(1, main.height / step))
            addPass(chain, COPY_PROGRAM, low, next)
            low = next
            step *= 2
        }
        val swap = addTarget(chain, "swap", low.width, low.height)
        repeat(3) {
            addPass(chain, BLUR_PROGRAM, low, swap).effect.getUniform("BlurDir").set(1F, 0F)
            addPass(chain, BLUR_PROGRAM, swap, low).effect.getUniform("BlurDir").set(0F, 1F)
        }
        if (low !== main) addPass(chain, COPY_PROGRAM, low, main)
    }

    private fun addTarget(chain: PostChain, name: String, width: Int, height: Int): RenderTarget {
        // addTempTarget would add a depth buffer, which no pass uses
        val target = RenderTarget(width, height, false)
        chain.customRenderTargets[name] = target
        target.setFilterMode(GL11.GL_LINEAR)
        return target
    }

    private fun addPass(chain: PostChain, program: String, input: RenderTarget, output: RenderTarget): PostPass {
        val pass = chain.addPass(program, input, output)
        pass.setOrthoMatrix(orthoMatrix(output))
        return pass
    }

    private fun orthoMatrix(target: RenderTarget): Matrix4f {
        val matrix = Matrix4f()
        matrix.setIdentity()
        matrix.m00 = 2F / target.width
        matrix.m11 = 2F / -target.height
        matrix.m22 = -0.0020001999F
        matrix.m33 = 1F
        matrix.m03 = -1F
        matrix.m13 = 1F
        matrix.m23 = -1.0001999F
        return matrix
    }

    @JvmStatic
    fun closeShader() {
        shader?.close()
        shader = null
        shaderMain = null
        shaderWidth = 0
        shaderHeight = 0
        shaderScale = 0
    }

    private fun disable() {
        if (!blurTarget && !backgroundTarget && shader == null && transitionStarted == 0L) return
        closeShader()
        blurTarget = false
        backgroundTarget = false
        transitionStarted = 0L
        blurStart = 0F
        backgroundStart = 0F
        blurProgress = 0F
        backgroundProgress = 0F
        reduced = false
    }

    // OneConfigUI is the only way to recognize OneConfig's screens
    @OptIn(ExperimentalOneConfigUiApi::class)
    private fun shouldBlur(screen: Screen?): Boolean {
        if (screen == null) return false
        val name = screen.javaClass.name
        if (BlurConfig.forceDisabledScreens?.contains(name) == true) return false
        if (BlurConfig.forceEnabledScreens?.contains(name) == true) return true
        if (OneConfigUI.isOneConfigScreen(screen)) return false
        // No world to blur, keep dirt
        if (Minecraft.getInstance().level == null && screen !is TitleScreen) return false
        // a when over the screen would compile to an invokedynamic type switch, and this runs every frame
        if (screen is ChatScreen) return false
        if (screen is TitleScreen) return BlurConfig.blurTitleScreen
        if (screen is DeathScreen) return BlurConfig.blurDeathScreen
        if (screen is BookEditScreen) return BlurConfig.blurBooks
        if (screen is SignEditScreen) return BlurConfig.blurSigns
        if (screen is CommandBlockScreen) return BlurConfig.blurCommandBlocks
        if (screen is AbstractContainerScreen) return BlurConfig.blurContainers
        return true
    }

    private fun shouldDrawBackground(screen: Screen?, blur: Boolean): Boolean =
        blur && (screen !is TitleScreen || BlurConfig.darkenTitleScreen)

    @JvmStatic
    fun renderScreenId() {
        val minecraft = Minecraft.getInstance()
        val screen = minecraft.screen
        if (BlurConfig.showScreenID && screen != null) {
            minecraft.font.drawWithShadow(screen.javaClass.name, 2F, 2F, 0xFF80DFFF.toInt())
        }
    }

    private fun isReducedBlur(screen: Screen?): Boolean =
        BlurConfig.reduceInGameBlur &&
            (screen is AbstractContainerScreen || screen is BookEditScreen || screen is SignEditScreen || screen is CommandBlockScreen || screen is DeathScreen)

    private fun interpolate(start: Float, end: Float, progress: Float): Float = start + (end - start) * progress

    private fun color(second: Boolean): Int {
        val argb = (if (second) BlurConfig.gradientEndColor else BlurConfig.gradientStartColor).argb
        val alpha = max(0, min(255, ((argb ushr 24) * backgroundProgress).toInt()))
        return (alpha shl 24) or (argb and 0xFFFFFF)
    }
}
