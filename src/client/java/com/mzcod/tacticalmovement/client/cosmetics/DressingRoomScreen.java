package com.mzcod.tacticalmovement.client.cosmetics;

import com.google.gson.JsonObject;
import com.mzcod.tacticalmovement.client.animation.TacticalRenderStateAccess;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSizes;
import com.mzcod.tacticalmovement.movement.MovementStance;
import com.mzcod.tacticalmovement.network.CosmeticActionPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The dressing room: your character, turning, ready with a pistol and wearing what you pick, beside the shelf of one
 * slot at a time. Drag it to turn it (it turns by itself again after a few seconds), scroll over it to zoom, towards the
 * part you are choosing for, and drag up or down while zoomed to look along it. Picking a cosmetic tries it on; the button buys it (asked twice), wears it or takes it off. The server does the doing and sends
 * back how things stand. With a Cosmetics plugin that keeps it, the body (Male / Female: the female figure or none) is
 * picked under the character, with the Bust and Hips sliders for Female and the Muscles slider for Male; it shows at once
 * and goes to the server (on a pick, on letting go of a slider, on leaving), which tells everyone with the mod.
 */
public final class DressingRoomScreen extends Screen {
	private static final String[][] TABS = {{"hat", "Hats"}, {"face", "Face"}, {"cloak", "Cloaks"}, {"shirt", "Shirts"}, {"pants", "Pants"},
		{"shoes", "Shoes"}};
	private static final int ROW = 22;
	private static final int WHITE = 0xFFFFFFFF, GREY = 0xFFAAAAAA, GOLD = 0xFFF0C45A, GREEN = 0xFF7CE07C, RED = 0xFFFF7070, AQUA = 0xFF6FE0E0;
	private static final int PANEL = 0xB0101214, ROW_PICKED = 0x60F0C45A, ROW_OVER = 0x30FFFFFF;
	/** How long after being turned by hand the figure starts turning by itself again. */
	private static final long SPIN_AGAIN = 5_000_000_000L;
	private static final float ZOOM_OUT = 0.8F, ZOOM_IN = 3.5F, ZOOM_STEP = 1.15F;
	/** The middle of the whole figure, and how tall and wide a space it needs (blocks; the gun reaches out ahead). */
	private static final float MIDDLE = 1.05F, TALL = 2.4F, WIDE = 1.45F;

	private RoomData data;
	private String tab = "hat";
	/** The cosmetic picked on the shelf (tried on), or null. */
	private String picked;
	private boolean confirming;
	/** The last action's message still showing (until you move on to something else). */
	private boolean showMessage = true;
	private int scroll;
	/** The turn of the character (degrees); it turns by itself except while, and shortly after, being dragged. */
	private float turn = 20.0F;
	private boolean dragging;
	/** When it was last turned by hand (nanoTime), or long ago. */
	private long turnedAt = System.nanoTime() - SPIN_AGAIN;
	private float zoom = 1.0F;
	/** How far up or down the view was dragged while zoomed in (blocks). */
	private float lift;
	/** Blocks to a pixel of the screen, as the figure was last drawn. */
	private float blocksPerPixel;
	private long lastFrame = System.nanoTime();
	/** The Female sizes (0..1, at least MIN_SIZE), as the sliders set them; read from FigureSizes on first layout. */
	private float bust = FigureSizes.DEFAULT_SIZE, hips = FigureSizes.DEFAULT_SIZE;
	/** The Male Muscles slider (0..1); read from FigureSizes on first layout, kept through a switch to Female and back. */
	private float muscle = FigureSizes.DEFAULT_SIZE;
	private boolean sizesRead;
	/** A slider moved since the sizes were last sent. */
	private boolean unsent;
	/** Female never goes down to 0 / 0, which is Male (no figure). */
	private static final float MIN_SIZE = 0.05F;

	DressingRoomScreen(RoomData data) {
		super(Component.literal("Dressing Room"));
		this.data = data;
	}

	void update(RoomData now) {
		data = now;
		confirming = false;
		showMessage = true;
		if (picked != null && entry(picked) == null) {
			picked = null;
		}
		rebuildWidgets();
	}

	// ------------------------------------------------------------------------------------------------------------ layout

	private int split() {
		return Math.max(130, width * 38 / 100);
	}

	private int listTop() {
		return 48;
	}

	private int listBottom() {
		return height - 62;
	}

	private int rows() {
		return Math.max(1, (listBottom() - listTop()) / ROW);
	}

	private List<RoomData.Entry> shelf() {
		List<RoomData.Entry> out = new ArrayList<>();
		for (RoomData.Entry e : data.items()) {
			if (e.slot().equals(tab)) {
				out.add(e);
			}
		}
		return out;
	}

	private RoomData.Entry entry(String id) {
		for (RoomData.Entry e : data.items()) {
			if (e.id().equals(id)) {
				return e;
			}
		}
		return null;
	}

	@Override
	protected void init() {
		int left = split() + 4, right = width - 8, each = (right - left) / TABS.length;
		for (int i = 0; i < TABS.length; i++) {
			String slot = TABS[i][0];
			Button button = Button.builder(Component.literal(TABS[i][1]), b -> {
				tab = slot;
				picked = null;
				lift = 0.0F;
				confirming = false;
				showMessage = false;
				scroll = 0;
				rebuildWidgets();
			}).bounds(left + i * each, 24, each - 2, 20).build();
			button.active = !slot.equals(tab);
			addRenderableWidget(button);
		}
		scroll = Mth.clamp(scroll, 0, Math.max(0, shelf().size() - rows()));

		// what can be done with the picked one
		RoomData.Entry e = picked == null ? null : entry(picked);
		String wearing = data.worn().get(tab);
		Button action;
		if (e == null) {
			action = Button.builder(Component.literal(wearing == null ? "Pick something" : "Take off"), b -> send("off", null, -1))
				.bounds(left, height - 28, right - left, 20).build();
			action.active = wearing != null;
		} else if (e.owned()) {
			boolean on = e.id().equals(wearing);
			action = Button.builder(Component.literal(on ? "Take off" : "Wear"), b -> send(on ? "off" : "wear", e.id(), -1))
				.bounds(left, height - 28, right - left, 20).build();
		} else if (e.price() != null) {
			String label = !e.affordable() ? "Not enough money (" + e.price() + ")" : confirming ? "Click again to pay " + e.price() : "Buy for " + e.price();
			action = Button.builder(Component.literal(label), b -> {
				if (confirming) {
					confirming = false;
					send("buy", e.id(), e.cost());
				} else {
					confirming = true;
					rebuildWidgets();
				}
			}).bounds(left, height - 28, right - left, 20).build();
			action.active = e.affordable();
		} else {
			action = Button.builder(Component.literal("Earned, not bought"), b -> {
			}).bounds(left, height - 28, right - left, 20).build();
			action.active = false;
		}
		addRenderableWidget(action);

		int half = (split() - 20) / 2;
		addRenderableWidget(Button.builder(Component.literal("Take all off"), b -> {
			picked = null;
			send("offall", null, -1);
		}).bounds(8, height - 28, half, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(12 + half, height - 28, half, 20).build());

		// the body: two buttons, the one in effect greyed (like the open tab)
		if (bodyChoice()) {
			readSizes();
			boolean female = female();
			Button male = Button.builder(Component.literal("Body: Male"), b -> pickBody(false)).bounds(8, height - 52, half, 20).build();
			Button fem = Button.builder(Component.literal("Body: Female"), b -> pickBody(true)).bounds(12 + half, height - 52, half, 20).build();
			male.active = female;
			fem.active = !female;
			addRenderableWidget(male);
			addRenderableWidget(fem);
			if (female) {
				addRenderableWidget(new SizeSlider(8, height - 76, half, BUST));
				addRenderableWidget(new SizeSlider(12 + half, height - 76, half, HIPS));
			} else {
				addRenderableWidget(new SizeSlider(8, height - 76, 2 * half + 4, MUSCLE));
			}
		}
	}

	/** The sizes the sliders start at: the player's Female sizes if they have them, else the default. */
	private void readSizes() {
		LocalPlayer player = minecraft.player;
		if (sizesRead || player == null) {
			return;
		}
		sizesRead = true;
		muscle = FigureSizes.muscle(player.getUUID());
		if (FigureSizes.hasChosen(player.getUUID())) {
			FigureSizes.Size size = FigureSizes.of(player.getUUID(), false);
			if (!size.off()) {
				bust = Math.max(MIN_SIZE, size.bust());
				hips = Math.max(MIN_SIZE, size.hips());
			}
		}
	}

	private static final int BUST = 0, HIPS = 1, MUSCLE = 2;

	/** Bust, Hips (Female) or Muscles (Male), 0..100%: moves the character's body as it is dragged, and is sent when let
	 * go. */
	private final class SizeSlider extends AbstractSliderButton {
		private final int kind;

		SizeSlider(int x, int y, int w, int kind) {
			super(x, y, w, 20, Component.empty(), kind == BUST ? bust : kind == HIPS ? hips : muscle);
			this.kind = kind;
			updateMessage();
		}

		private float size() {
			// (Muscles goes all the way down: 0 is a lean build, not "no body")
			return kind == MUSCLE ? Mth.clamp((float) value, 0.0F, 1.0F) : Math.max(MIN_SIZE, (float) value);
		}

		@Override
		protected void updateMessage() {
			String name = kind == BUST ? "Bust: " : kind == HIPS ? "Hips: " : "Muscles: ";
			setMessage(Component.literal(name + Math.round(size() * 100) + "%"));
		}

		@Override
		protected void applyValue() {
			switch (kind) {
				case BUST -> bust = size();
				case HIPS -> hips = size();
				default -> muscle = size();
			}
			unsent = true;
			LocalPlayer player = minecraft.player;
			if (player == null) {
				return;
			}
			if (kind == MUSCLE) {
				FigureSizes.setMuscle(player.getUUID(), muscle);
			} else {
				FigureSizes.setChosen(player.getUUID(), bust, hips);
			}
		}

		@Override
		public void onRelease(MouseButtonEvent event) {
			super.onRelease(event);
			sendSizes();
		}
	}

	/** Sends the slider sizes if they moved since last sent (let go of a slider, or leaving the screen). */
	private void sendSizes() {
		if (unsent) {
			boolean female = female();
			LocalPlayer player = minecraft.player;
			if (!female && player != null) {
				// moving Muscles on a body never picked (a wide skin's male) picks Male, as the server will keep it
				FigureSizes.setChosen(player.getUUID(), 0.0F, 0.0F);
			}
			FigureSync.send(female ? bust : 0.0F, female ? hips : 0.0F, muscle);
		}
		unsent = false;
	}

	@Override
	public void removed() {
		// (arrow keys move a slider with no letting go)
		sendSizes();
		super.removed();
	}

	/** Whether the body can be picked: the server keeps it (or the dev client's test room). */
	private boolean bodyChoice() {
		return FigureSync.supported() || DressingRoom.testRoom;
	}

	/** Whether the local player's body is the female figure now: their pick, or (never picked) their skin's (slim). */
	private boolean female() {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return false;
		}
		if (FigureSizes.hasChosen(player.getUUID())) {
			return !FigureSizes.of(player.getUUID(), false).off();
		}
		return player.getSkin().model() == PlayerModelType.SLIM;
	}

	/** Shows the pick on the character at once and tells the server (once per click, never per frame). */
	private void pickBody(boolean female) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		float b = female ? bust : 0.0F, h = female ? hips : 0.0F;
		FigureSizes.setChosen(player.getUUID(), b, h);
		FigureSizes.setMuscle(player.getUUID(), muscle);
		FigureSync.send(b, h, muscle);
		unsent = false;
		rebuildWidgets();
	}

	private void send(String what, String id, int price) {
		JsonObject o = new JsonObject();
		o.addProperty("do", what);
		if (id != null) {
			o.addProperty("id", id);
		}
		if (what.equals("off")) {
			o.addProperty("slot", tab);
			picked = null;
		}
		if (price >= 0) {
			o.addProperty("price", price);
		}
		ClientPlayNetworking.send(new CosmeticActionPayload(o.toString()));
		rebuildWidgets();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ------------------------------------------------------------------------------------------------------------ drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		int split = split();
		g.fill(8, 24, split - 4, height - 32, PANEL);
		g.fill(split + 4, listTop() - 2, width - 8, height - 32, PANEL);
		super.extractRenderState(g, mouseX, mouseY, partialTick);
		g.text(font, title, 10, 10, WHITE);
		String money = data.money() == null ? "" : "Your money: " + data.money();
		g.text(font, money, width - 8 - font.width(money), 10, GOLD);
		// (both bodies have a row of sliders above the Body buttons)
		int bottom = bodyChoice() ? height - 80 : height - 32;
		character(g, 8, 24, split - 4, bottom);
		String hint = "Drag to turn, scroll to zoom";
		if (font.width(hint) < split - 16) {
			g.text(font, hint, (split + 4 - font.width(hint)) / 2, bottom - 11, GREY);
		}
		if (bodyChoice() && FigureSizes.localOverride() != null && font.width("/tacticaledbg figure is on") < split - 16) {
			// the debug command wins over the pick on your own character
			g.text(font, "/tacticaledbg figure is on", 12, 28, GREY);
		}

		List<RoomData.Entry> shelf = shelf();
		int left = split + 6, right = width - 10;
		if (shelf.isEmpty()) {
			g.text(font, "Nothing here yet.", left + 4, listTop() + 6, GREY);
		}
		for (int i = 0; i < rows() && scroll + i < shelf.size(); i++) {
			RoomData.Entry e = shelf.get(scroll + i);
			int y = listTop() + i * ROW;
			boolean over = mouseX >= left && mouseX < right && mouseY >= y && mouseY < y + ROW - 2;
			if (e.id().equals(picked)) {
				g.fill(left, y, right, y + ROW - 2, ROW_PICKED);
			} else if (over) {
				g.fill(left, y, right, y + ROW - 2, ROW_OVER);
			}
			g.item(icon(e), left + 2, y + 2);
			boolean wearing = e.id().equals(data.worn().get(tab));
			String status = wearing ? "Wearing" : e.owned() ? "Owned" : e.price() != null ? e.price() : "Locked";
			int colour = wearing ? GREEN : e.owned() ? AQUA : e.price() != null ? e.affordable() ? GOLD : RED : GREY;
			g.text(font, font.plainSubstrByWidth(e.name(), right - left - 34 - font.width(status)), left + 24, y + 6, WHITE);
			g.text(font, status, right - 4 - font.width(status), y + 6, colour);
		}
		if (shelf.size() > rows()) {
			int track = rows() * ROW, bar = Math.max(10, track * rows() / shelf.size());
			int at = listTop() + (track - bar) * scroll / Math.max(1, shelf.size() - rows());
			g.fill(width - 10, at, width - 8, at + bar, 0x80FFFFFF);
		}

		// under the list: the feat of the picked one, or what just happened
		RoomData.Entry e = picked == null ? null : entry(picked);
		int infoY = height - 56;
		if (e != null && !e.owned() && e.unlock() != null) {
			String progress = e.have() >= 0 ? " (" + Math.min(e.have(), e.need()) + " / " + e.need() + ")" : "";
			g.text(font, font.plainSubstrByWidth((e.price() != null ? "Or earn it: " : "Earn it: ") + e.unlock() + progress, right - left), left, infoY, GOLD);
		}
		if (showMessage && !data.message().isEmpty()) {
			g.text(font, font.plainSubstrByWidth(data.message(), right - left), left, infoY + 12, data.worked() ? GREEN : RED);
		}
	}

	private ItemStack icon(RoomData.Entry e) {
		Identifier own = e.icon() == null ? null : Identifier.tryParse(e.icon());
		if (own != null && BuiltInRegistries.ITEM.containsKey(own)) {
			return new ItemStack(BuiltInRegistries.ITEM.getValue(own));
		}
		return Outfit.icon(Outfit.id("icon/" + e.id()));
	}

	/** What the character shows: what is worn, with the picked cosmetic tried on. */
	private Map<String, String> showing() {
		Map<String, String> chosen = new HashMap<>(data.worn());
		RoomData.Entry e = picked == null ? null : entry(picked);
		if (e != null) {
			chosen.put(e.slot(), e.id());
		}
		return chosen;
	}

	private void character(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		long now = System.nanoTime();
		if (!dragging && now - turnedAt >= SPIN_AGAIN) {
			turn += (now - lastFrame) / 1.0E9F * 30.0F;
		}
		lastFrame = now;
		@SuppressWarnings({"unchecked", "rawtypes"})
		EntityRenderer<LocalPlayer, EntityRenderState> renderer = (EntityRenderer) minecraft.getEntityRenderDispatcher().getRenderer(player);
		EntityRenderState state = renderer.createRenderState(player, 1.0F);
		if (!(state instanceof AvatarRenderState avatar)) {
			return;
		}
		Map<String, String> chosen = showing();
		// standing at ease and well lit, whatever you are doing in the world
		avatar.shadowPieces.clear();
		avatar.outlineColor = 0;
		avatar.lightCoords = 0xF000F0;
		avatar.nameTag = null;
		avatar.scoreText = null;
		avatar.displayFireAnimation = false;
		avatar.isInvisible = false;
		avatar.isInvisibleToPlayer = false;
		avatar.isSpectator = false;
		avatar.hasRedOverlay = false;
		avatar.deathTime = 0.0F;
		avatar.pose = Pose.STANDING;
		avatar.isCrouching = false;
		avatar.isDiscrete = false;
		avatar.isPassenger = false;
		avatar.isFallFlying = false;
		avatar.isVisuallySwimming = false;
		avatar.swimAmount = 0.0F;
		avatar.walkAnimationSpeed = 0.0F;
		avatar.isAutoSpinAttack = false;
		avatar.bedOrientation = null;
		avatar.bodyRot = 180.0F + turn;
		avatar.yRot = 0.0F;
		avatar.xRot = FigurePose.AIM;
		avatar.scale = 1.0F;
		avatar.boundingBoxWidth = 0.6F;
		avatar.boundingBoxHeight = 1.8F;
		avatar.swingAnimation = 0.0F;
		avatar.currentSwing = null;
		avatar.isUsingItem = false;
		// a pistol in the right hand (its model is in the server's gun pack)
		ItemStack gun = pistol();
		avatar.mainArm = HumanoidArm.RIGHT;
		avatar.rightArmPose = HumanoidModel.ArmPose.ITEM;
		avatar.leftArmPose = HumanoidModel.ArmPose.EMPTY;
		avatar.rightHandItemStack = gun;
		avatar.leftHandItemStack = ItemStack.EMPTY;
		avatar.leftHandItemState.clear();
		minecraft.getItemModelResolver().updateForLiving(avatar.rightHandItemState, gun, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, player);
		// (not this player's id: nothing that is playing on you plays on the figure)
		avatar.id = FigurePose.ID;
		TacticalRenderStateAccess stance = (TacticalRenderStateAccess) avatar;
		stance.tacticalMovement$setStance(MovementStance.STANDING);
		stance.tacticalMovement$setProneBlend(0.0F);
		stance.tacticalMovement$setProneMove(0.0F);
		stance.tacticalMovement$setCrouchBlend(0.0F);
		stance.tacticalMovement$setCrouchMove(0.0F);
		stance.tacticalMovement$setSprintBlend(0.0F);
		stance.tacticalMovement$setSneakBlend(0.0F);
		stance.tacticalMovement$setHoldingSword(false);
		stance.tacticalMovement$setLocalPlayer(false);
		ItemStack head = Outfit.head(chosen);
		avatar.headEquipment = head;
		long time = now / 50_000_000L; // in ticks
		avatar.chestEquipment = Outfit.chest(chosen, this::entry, time);
		avatar.legsEquipment = Outfit.legs(chosen, this::entry, time);
		avatar.feetEquipment = Outfit.feet(chosen, this::entry, time);
		avatar.wornHeadType = null;
		avatar.wornHeadProfile = null;
		avatar.headItem.clear();
		if (!head.isEmpty()) {
			minecraft.getItemModelResolver().updateForLiving(avatar.headItem, head, ItemDisplayContext.HEAD, player);
		}

		// the whole body, until zoomed: then closer on the part being chosen for
		int size = Math.max(1, (int) (Math.min((y1 - y0 - 20) / TALL, (x1 - x0 - 4) / WIDE) * zoom));
		blocksPerPixel = 1.0F / size;
		float towards = Mth.clamp((zoom - 1.0F) / 1.2F, 0.0F, 1.0F);
		float middle = Mth.clamp(Mth.lerp(towards, MIDDLE, part()) + (zoom > 1.0F ? lift : 0.0F), 0.1F, 1.95F);
		Quaternionf tilt = new Quaternionf().rotateX(8.0F * Mth.DEG_TO_RAD);
		Quaternionf upright = new Quaternionf().rotateZ(Mth.PI).mul(tilt);
		g.entity(state, size, new Vector3f(0.0F, middle, 0.0F), upright, tilt, x0, y0, x1, y1);
	}

	private static ItemStack pistol() {
		ItemStack gun = new ItemStack(Items.IRON_HOE);
		gun.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath("mzguns", "m1911"));
		CompoundTag tag = new CompoundTag();
		tag.putBoolean("tacticalmovement:gun", true);
		gun.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return gun;
	}

	/** How high the part the open tab dresses is (blocks). */
	private float part() {
		return switch (tab) {
			case "hat" -> 1.72F;
			case "face" -> 1.58F;
			case "pants" -> 0.55F;
			case "shoes" -> 0.22F;
			default -> 1.12F;
		};
	}

	// ------------------------------------------------------------------------------------------------------------ the mouse

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		double x = event.x(), y = event.y();
		if (x >= split() + 6 && x < width - 10 && y >= listTop() && y < listTop() + rows() * ROW) {
			List<RoomData.Entry> shelf = shelf();
			int i = scroll + (int) (y - listTop()) / ROW;
			if (i < shelf.size()) {
				picked = Objects.equals(picked, shelf.get(i).id()) ? null : shelf.get(i).id();
				confirming = false;
				showMessage = false;
				rebuildWidgets();
				return true;
			}
		}
		dragging = overFigure(x, y);
		return dragging;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging) {
			turn += (float) dx * 2.0F;
			turnedAt = System.nanoTime();
			if (zoom > 1.0F) {
				// the figure follows the mouse; kept to what the view can show, so it answers at once on the way back
				float towards = Mth.clamp((zoom - 1.0F) / 1.2F, 0.0F, 1.0F), middle = Mth.lerp(towards, MIDDLE, part());
				lift = Mth.clamp(lift + (float) dy * blocksPerPixel, 0.1F - middle, 1.95F - middle);
			}
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	private boolean overFigure(double x, double y) {
		return x >= 8 && x < split() - 4 && y >= 24 && y < height - 32;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (overFigure(x, y)) {
			zoom = Mth.clamp(zoom * (float) Math.pow(ZOOM_STEP, scrollY), ZOOM_OUT, ZOOM_IN);
			if (zoom <= 1.0F) {
				lift = 0.0F;
			}
			return true;
		}
		if (x >= split()) {
			scroll = Mth.clamp(scroll - (int) Math.signum(scrollY), 0, Math.max(0, shelf().size() - rows()));
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}
}
