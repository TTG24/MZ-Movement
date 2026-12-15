package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.client.cutscene.GameOverCutscene;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// The game-over cutscene moves the camera itself (the player is a spectator somewhere else meanwhile).
@Mixin(Camera.class)
public abstract class CameraCutsceneMixin {
	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(Vec3 position);

	@Shadow
	@Final
	private Quaternionf rotation;

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void tacticalMovement$cutsceneCamera(float partialTicks, CallbackInfo ci) {
		float[] view = GameOverCutscene.camera(partialTicks);
		if (view != null) {
			this.setRotation(view[3], view[4]);
			if (view[5] != 0.0F) {
				this.rotation.rotateZ((float) Math.toRadians(view[5]));
			}
			this.setPosition(new Vec3(view[0], view[1], view[2]));
			return;
		}
		// development client only: "#orbit" parks the third-person camera round the player to look at their body from a side
		float[] orbit = com.mzcod.tacticalmovement.client.debug.DevCommands.orbit;
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		if (orbit != null && mc.player != null && !mc.options.getCameraType().isFirstPerson()) {
			float yaw = mc.player.yBodyRot + orbit[0], pitch = orbit[1];
			double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
			Vec3 look = new Vec3(-Math.sin(yr) * Math.cos(pr), -Math.sin(pr), Math.cos(yr) * Math.cos(pr));
			Vec3 target = mc.player.getPosition(partialTicks).add(0, orbit[3], 0);
			this.setRotation(yaw, pitch);
			this.setPosition(target.subtract(look.scale(orbit[2])));
		}
	}

	// Held poses (FigurePoses): step them once a frame, and in first person put the eye where the posed head is (lying: down
	// by the floor, sitting / kneeling: lower), following the pose's blend there and back
	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void tacticalMovement$poseEye(float partialTicks, CallbackInfo ci) {
		com.mzcod.tacticalmovement.client.animation.FigurePoses.frame();
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		Camera self = (Camera) (Object) this;
		if (GameOverCutscene.isActive() || mc.player == null || self.entity() != mc.player || self.isDetached()) {
			return;
		}
		Vec3 off = com.mzcod.tacticalmovement.client.animation.FigurePoses.eyeOffset(mc.player, partialTicks);
		if (off != null) {
			this.setPosition(self.position().add(off));
		}
	}
}
