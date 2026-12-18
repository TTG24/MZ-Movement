package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.client.KnifeEditor;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// While the knife editor is active the mouse drives the item instead of the camera: steal the accumulated mouse
// delta before vanilla turns the player, so look stays put and the drag rotates/moves the knife.
@Mixin(MouseHandler.class)
public abstract class KnifeEditMouseMixin {
	@Inject(method = "turnPlayer", at = @At("HEAD"))
	private void tacticalMovement$steerKnife(double mousea, CallbackInfo ci) {
		if (!KnifeEditor.active) return;
		try {
			MouseHandler self = (MouseHandler) (Object) this;
			java.lang.reflect.Field fx = MouseHandler.class.getDeclaredField("accumulatedDX");
			java.lang.reflect.Field fy = MouseHandler.class.getDeclaredField("accumulatedDY");
			fx.setAccessible(true); fy.setAccessible(true);
			float dx = (float) fx.getDouble(self), dy = (float) fy.getDouble(self);
			fx.setDouble(self, 0); fy.setDouble(self, 0);
			boolean shift = KnifeEditor.shiftHeld(), ctrl = KnifeEditor.ctrlHeld();
			if (shift || ctrl) {
				KnifeEditor.tx += dx * 0.01; KnifeEditor.ty += -dy * 0.01;
				if (ctrl) KnifeEditor.tz += (dx + dy) * 0.01;
			} else {
				KnifeEditor.yaw += dx * 0.3; KnifeEditor.pitch += -dy * 0.3;
			}
		} catch (Exception ignored) {}
	}
}