package eu.midnightdust.blur.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import eu.midnightdust.blur.Blur;
import eu.midnightdust.blur.MenuBlurriness;
import net.minecraft.client.options.GameOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

@Mixin(GameOptions.class)
public abstract class GameOptionsMixin {
	@Shadow
	private File file;

	@Shadow
	public abstract void save();

	@Inject(method = "load", at = @At("HEAD"))
	private void blur$loadBlurriness(CallbackInfo ci) {
		if (file == null || !file.isFile()) return;
		String prefix = MenuBlurriness.KEY + ":";
		try {
			for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
				if (line.startsWith(prefix)) MenuBlurriness.load(line.substring(prefix.length()));
			}
		} catch (IOException e) {
			Blur.LOGGER.warn("Failed to read {} from {}", MenuBlurriness.KEY, file, e);
		}
	}

	@Inject(method = "<init>(Lnet/minecraft/client/Minecraft;Ljava/io/File;)V", at = @At("RETURN"))
	private void blur$saveImportedBlurriness(CallbackInfo ci) {
		if (MenuBlurriness.takePendingSave()) save();
	}

	// OneConfig re-adds lines it remembers from load, but a line written here wins
	@WrapOperation(method = "save", at = @At(value = "INVOKE", target = "Ljava/io/PrintWriter;close()V"))
	private void blur$saveBlurriness(PrintWriter writer, Operation<Void> original) {
		writer.println(MenuBlurriness.KEY + ":" + MenuBlurriness.get());
		original.call(writer);
	}
}
