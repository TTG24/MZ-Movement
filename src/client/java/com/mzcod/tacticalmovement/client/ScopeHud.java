package com.mzcod.tacticalmovement.client;

import com.mzcod.tacticalmovement.TacticalMovement;
import com.mzcod.tacticalmovement.client.animation.GunFirstPerson;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

// Looking through a scoped rifle's scope (GunFirstPerson.scope): the sight picture (textures/gui/scope.png, made by
// tools/scope_overlay.py) as high as the screen, a clear lens with a reticle and a soft edge, and the rest of the screen
// a see-through dark. It fades in over the last part of aiming. The crosshair is hidden while it shows.
public final class ScopeHud {
	private static final Identifier SCOPE = TacticalMovement.id("textures/gui/scope.png");
	/** The outside dark's opacity: the same as the texture's edge (tools/scope_overlay.py OUT_ALPHA). */
	private static final float OUT_ALPHA = 0.82F;

	private ScopeHud() {
	}

	public static void register() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CROSSHAIR, TacticalMovement.id("scope"), ScopeHud::render);
		HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, crosshair -> (g, delta) -> {
			if (shown() < 0.5F) {
				crosshair.extractRenderState(g, delta);
			}
		});
	}

	/** How much of the scope shows now (0..1): only in first person. */
	private static float shown() {
		Minecraft mc = Minecraft.getInstance();
		return mc.options.getCameraType().isFirstPerson() ? GunFirstPerson.scope() : 0;
	}

	private static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		float s = shown();
		if (s <= 0) {
			return;
		}
		int w = g.guiWidth(), h = g.guiHeight();
		int size = h;
		int x = (w - size) / 2, y = 0;
		int dark = Math.round(OUT_ALPHA * 255 * s) << 24;
		g.fill(0, 0, x, h, dark);
		g.fill(x + size, 0, w, h, dark);
		g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, SCOPE, x, y, 0.0F, 0.0F, size, size, 512, 512, 512, 512,
			(Math.round(255 * s) << 24) | 0xFFFFFF);
	}
}
