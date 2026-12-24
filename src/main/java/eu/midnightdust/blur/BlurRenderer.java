package eu.midnightdust.blur;

import eu.midnightdust.blur.mixin.PostChainAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.CommandBlockScreen;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.inventory.BookEditScreen;
import net.minecraft.client.gui.screen.inventory.menu.InventoryMenuScreen;
import net.minecraft.client.gui.screen.inventory.menu.SignEditScreen;
import net.minecraft.client.render.PostChain;
import net.minecraft.client.render.PostPass;
import net.minecraft.client.render.pipeline.RenderTarget;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.shaders.Uniform;
import net.minecraft.resource.Identifier;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.vector.Matrix4f;
import org.polyfrost.oneconfig.api.ui.v1.OneConfigUI;

import java.io.IOException;

public final class BlurRenderer extends GuiElement {
	private static final Identifier SHADER = new Identifier(Blur.MOD_ID, "shaders/post/fade_in_blur.json");
	// programs share the minecraft namespace on 1.8.9; OneConfig ships a fade_in_blur that would replace ours
	private static final String BLUR_PROGRAM = "legacy_gui_blur";
	private static final String COPY_PROGRAM = "legacy_gui_blur_copy";
	private static final BlurRenderer GUI = new BlurRenderer();

	private static PostChain shader;
	private static RenderTarget shaderMain;
	private static int shaderWidth;
	private static int shaderHeight;
	private static int shaderScale;
	private static boolean blurTarget;
	private static boolean backgroundTarget;
	private static boolean reduced;
	private static long transitionStarted;
	private static float blurStart;
	private static float backgroundStart;
	private static float blurProgress;
	private static float backgroundProgress;

	private BlurRenderer() {
	}

	public static void render() {
		if (!BlurToggle.enabled()) {
			disable();
			return;
		}

		Minecraft minecraft = Minecraft.getInstance();
		updateTarget(minecraft.screen);
		updateProgress();

		if (blurProgress < 0.001F) return;

		if (blurTarget) reduced = isReducedBlur(minecraft.screen);
		float blurRadius = BlurConfig.radius * (reduced ? 0.5F : 1F);
		int scale = downscaleFor(blurRadius);
		if (scale == 1 && blurRadius * blurProgress < 1F) return;
		if (!loadShader(minecraft, scale)) return;
		for (PostPass pass : ((PostChainAccessor) shader).blur$getPasses()) {
			Uniform radius = pass.getEffect().getUniform("Radius");
			Uniform progress = pass.getEffect().getUniform("Progress");
			if (radius != null) radius.set(blurRadius / scale);
			if (progress != null) progress.set(blurProgress);
		}
		RenderTarget main = minecraft.getRenderTarget();
		int filterMode = main.filterMode;
		main.setFilterMode(GL11.GL_LINEAR);
		shader.process(0F);
		GlStateManager.enableDepthTest();
		main.setFilterMode(filterMode);
	}

	private static int downscaleFor(float radius) {
		if (radius >= 12F) return 4;
		if (radius >= 3F) return 2;
		return 1;
	}

	public static boolean renderBackground(Screen screen) {
		if (!BlurToggle.enabled()) return false;
		// render() skips menus without a world
		if (screen == Minecraft.getInstance().screen) {
			updateTarget(screen);
			updateProgress();
		}
		if (!backgroundTarget || !BlurConfig.useGradient) return false;
		// Hide vanilla background before the fade shows
		if (backgroundProgress < 0.001F) return true;

		int width = screen.width;
		int height = screen.height;
		float scale = (float) Math.sqrt(width * width + height * height) / Math.min(width, height);
		GL11.glPushMatrix();
		GL11.glTranslatef(width / 2F, height / 2F, 0F);
		GL11.glRotatef(BlurConfig.gradientRotation, 0F, 0F, 1F);
		GL11.glScalef(scale, scale, 1F);
		GUI.fillGradient(-width / 2, -height / 2, width / 2, height / 2, color(false), color(true));
		GL11.glPopMatrix();
		return true;
	}

	private static void updateTarget(Screen screen) {
		boolean nextBlur = shouldBlur(screen);
		boolean nextBackground = shouldDrawBackground(screen, nextBlur);
		if (nextBlur == blurTarget && nextBackground == backgroundTarget) return;

		updateProgress();
		blurTarget = nextBlur;
		backgroundTarget = nextBackground;
		blurStart = blurProgress;
		backgroundStart = backgroundProgress;
		transitionStarted = System.nanoTime();
	}

	private static void updateProgress() {
		if (transitionStarted == 0L) return;
		float elapsed = (System.nanoTime() - transitionStarted) / 1_000_000F;
		float blurProgressTime = Math.min(elapsed / (blurTarget ? BlurConfig.fadeTimeMillis : BlurConfig.fadeOutTimeMillis), 1F);
		float backgroundProgressTime = Math.min(elapsed / (backgroundTarget ? BlurConfig.fadeTimeMillis : BlurConfig.fadeOutTimeMillis), 1F);
		blurProgress = interpolate(blurStart, blurTarget ? 1F : 0F, BlurConfig.blurAnimationCurve.apply(blurProgressTime));
		backgroundProgress = interpolate(backgroundStart, backgroundTarget ? 1F : 0F, BlurConfig.backgroundAnimationCurve.apply(backgroundProgressTime));
	}

	private static boolean loadShader(Minecraft minecraft, int scale) {
		RenderTarget main = minecraft.getRenderTarget();
		if (shader != null && (shaderMain != main || shaderWidth != main.width || shaderHeight != main.height || shaderScale != scale)) {
			closeShader();
		}
		if (shader != null) return true;

		try {
			shader = new PostChain(minecraft.getTextureManager(), minecraft.getResourceManager(), main, SHADER);
			buildPasses(main, scale);
			shaderMain = main;
			shaderWidth = main.width;
			shaderHeight = main.height;
			shaderScale = scale;
			return true;
		} catch (IOException | RuntimeException e) {
			Blur.LOGGER.warn("Could not load Legacy GUI Blur shader", e);
			closeShader();
			return false;
		}
	}

	private static void buildPasses(RenderTarget main, int scale) throws IOException {
		RenderTarget low = main;
		for (int step = 2; step <= scale; step *= 2) {
			RenderTarget next = addTarget("down" + step, Math.max(1, main.width / step), Math.max(1, main.height / step));
			addPass(COPY_PROGRAM, low, next);
			low = next;
		}
		RenderTarget swap = addTarget("swap", low.width, low.height);
		for (int i = 0; i < 3; i++) {
			addPass(BLUR_PROGRAM, low, swap).getEffect().getUniform("BlurDir").set(1F, 0F);
			addPass(BLUR_PROGRAM, swap, low).getEffect().getUniform("BlurDir").set(0F, 1F);
		}
		if (low != main) addPass(COPY_PROGRAM, low, main);
	}

	private static RenderTarget addTarget(String name, int width, int height) {
		shader.addTempTarget(name, width, height);
		RenderTarget target = ((PostChainAccessor) shader).blur$getTargets().get(name);
		target.setFilterMode(GL11.GL_LINEAR);
		return target;
	}

	private static PostPass addPass(String program, RenderTarget in, RenderTarget out) throws IOException {
		PostPass pass = shader.addPass(program, in, out);
		pass.setOrthoMatrix(orthoMatrix(out));
		return pass;
	}

	private static Matrix4f orthoMatrix(RenderTarget target) {
		Matrix4f matrix = new Matrix4f();
		matrix.setIdentity();
		matrix.m00 = 2F / target.width;
		matrix.m11 = 2F / -target.height;
		matrix.m22 = -0.0020001999F;
		matrix.m33 = 1F;
		matrix.m03 = -1F;
		matrix.m13 = 1F;
		matrix.m23 = -1.0001999F;
		return matrix;
	}

	public static void closeShader() {
		if (shader != null) shader.close();
		shader = null;
		shaderMain = null;
		shaderWidth = 0;
		shaderHeight = 0;
		shaderScale = 0;
	}

	private static void disable() {
		if (!blurTarget && !backgroundTarget && shader == null && transitionStarted == 0L) return;
		closeShader();
		blurTarget = false;
		backgroundTarget = false;
		transitionStarted = 0L;
		blurStart = 0F;
		backgroundStart = 0F;
		blurProgress = 0F;
		backgroundProgress = 0F;
		reduced = false;
	}

	private static boolean shouldBlur(Screen screen) {
		if (screen == null) return false;
		String name = screen.getClass().getName();
		if (BlurConfig.contains(BlurConfig.forceDisabledScreens, name)) return false;
		if (BlurConfig.contains(BlurConfig.forceEnabledScreens, name)) return true;
		if (OneConfigUI.isOneConfigScreen(screen)) return false;
		// No world to blur, keep dirt
		if (Minecraft.getInstance().world == null && !(screen instanceof TitleScreen)) return false;
		if (screen instanceof ChatScreen) return false;
		if (screen instanceof TitleScreen) return BlurConfig.blurTitleScreen;
		if (screen instanceof DeathScreen) return BlurConfig.blurDeathScreen;
		if (screen instanceof BookEditScreen) return BlurConfig.blurBooks;
		if (screen instanceof SignEditScreen) return BlurConfig.blurSigns;
		if (screen instanceof CommandBlockScreen) return BlurConfig.blurCommandBlocks;
		if (screen instanceof InventoryMenuScreen) return BlurConfig.blurContainers;
		return true;
	}

	private static boolean shouldDrawBackground(Screen screen, boolean blur) {
		if (!blur) return false;
		return !(screen instanceof TitleScreen) || BlurConfig.darkenTitleScreen;
	}

	public static void renderScreenId() {
		Minecraft minecraft = Minecraft.getInstance();
		if (BlurConfig.showScreenID && minecraft.screen != null) {
			minecraft.textRenderer.drawWithShadow(minecraft.screen.getClass().getName(), 2F, 2F, 0xFF80DFFF);
		}
	}

	private static boolean isReducedBlur(Screen screen) {
		return BlurConfig.reduceInGameBlur && (screen instanceof InventoryMenuScreen || screen instanceof BookEditScreen
			|| screen instanceof SignEditScreen || screen instanceof CommandBlockScreen || screen instanceof DeathScreen);
	}

	private static float interpolate(float start, float end, float progress) {
		return start + (end - start) * progress;
	}

	private static int color(boolean second) {
		int argb = (second ? BlurConfig.gradientEndColor : BlurConfig.gradientStartColor).getArgb();
		int alpha = Math.max(0, Math.min(255, (int) ((argb >>> 24) * backgroundProgress)));
		return alpha << 24 | argb & 0xFFFFFF;
	}
}
