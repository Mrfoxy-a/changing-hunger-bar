package com.pizzafoodbar;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ThreadLocalRandom;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Pizza food bar.
 *
 * Until you eat something, the food bar shows pizza slices (textures bundled in this mod).
 * Once you finish eating a food, every icon in the bar becomes that food's item icon.
 * The last food is remembered between game restarts.
 */
public class PizzaFoodBarClient implements ClientModInitializer {
	private static final Identifier SLOT_EMPTY = Identifier.fromNamespaceAndPath("pizzafoodbar", "hud/slot_empty");

	private static final int ICON = 9;       // size of a vanilla food icon in GUI pixels
	private static final int STEP = 8;       // distance between icons
	private static final int BAR_Y_OFFSET = 39; // vanilla: bar sits 39px above the bottom of the screen

	/** The food that the bar currently shows, or null to show pizza. */
	private static ItemStack lastFood = null;

	// eating tracking
	private static Item usingFood = null;
	private static int usingRemaining = Integer.MAX_VALUE;
	private static boolean loaded = false;

	@Override
	public void onInitializeClient() {
		ClientTickEvents.END_CLIENT_TICK.register(PizzaFoodBarClient::tick);

		HudElementRegistry.replaceElement(VanillaHudElements.FOOD_BAR, original -> (graphics, deltaTracker) -> {
			if (lastFood == null) {
				// nothing eaten yet: let the game draw the (pizza) food bar
				original.extractRenderState(graphics, deltaTracker);
				return;
			}
			drawFoodItemBar(graphics);
		});
	}

	// ---------------------------------------------------------------- tracking

	private static void tick(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null) {
			usingFood = null;
			return;
		}

		if (!loaded) {
			loaded = true;
			loadSaved();
		}

		if (player.isUsingItem()) {
			ItemStack using = player.getUseItem();
			if (using.has(DataComponents.FOOD)) {
				usingFood = using.getItem();
				usingRemaining = player.getUseItemRemainingTicks();
			} else {
				usingFood = null;
			}
		} else {
			// stopped using an item: if it was food and the timer had run out, it was eaten
			// (if you cancelled early, plenty of ticks were still remaining)
			if (usingFood != null && usingRemaining <= 2) {
				lastFood = new ItemStack(usingFood);
				save(usingFood);
			}
			usingFood = null;
			usingRemaining = Integer.MAX_VALUE;
		}
	}

	// ---------------------------------------------------------------- rendering

	private static void drawFoodItemBar(GuiGraphicsExtractor graphics) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || player.isCreative() || player.isSpectator()) {
			return;
		}
		// vanilla shows the mount's health instead of food while riding a living mount
		if (player.getVehicle() instanceof LivingEntity) {
			return;
		}

		int food = player.getFoodData().getFoodLevel();
		boolean shake = player.getFoodData().getSaturationLevel() <= 0.0F
				&& player.tickCount % (food * 3 + 1) == 0;

		int right = mc.getWindow().getGuiScaledWidth() / 2 + 91;
		int baseY = mc.getWindow().getGuiScaledHeight() - BAR_Y_OFFSET;

		for (int i = 0; i < 10; i++) {
			int x = right - i * STEP - ICON;
			int y = baseY + (shake ? ThreadLocalRandom.current().nextInt(3) - 1 : 0);

			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_EMPTY, x, y, ICON, ICON);

			if (food >= i * 2 + 2) {
				drawItemIcon(graphics, x, y);
			} else if (food == i * 2 + 1) {
				// half eaten: only the right half is still there
				graphics.enableScissor(x + ICON / 2, y, x + ICON, y + ICON);
				drawItemIcon(graphics, x, y);
				graphics.disableScissor();
			}
		}
	}

	private static void drawItemIcon(GuiGraphicsExtractor graphics, int x, int y) {
		graphics.pose().pushMatrix();
		graphics.pose().translate((float) x, (float) y);
		graphics.pose().scale(ICON / 16.0F, ICON / 16.0F);
		graphics.item(lastFood, 0, 0);
		graphics.pose().popMatrix();
	}

	// ---------------------------------------------------------------- saving

	private static Path saveFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("pizza-food-bar.txt");
	}

	private static void save(Item item) {
		try {
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			Files.writeString(saveFile(), id.toString(), StandardCharsets.UTF_8);
		} catch (IOException | RuntimeException ignored) {
			// not important enough to crash the game
		}
	}

	private static void loadSaved() {
		try {
			Path file = saveFile();
			if (!Files.exists(file)) {
				return;
			}
			Identifier id = Identifier.tryParse(Files.readString(file, StandardCharsets.UTF_8).trim());
			if (id == null) {
				return;
			}
			BuiltInRegistries.ITEM.getOptional(id).ifPresent(item -> lastFood = new ItemStack(item));
		} catch (IOException | RuntimeException ignored) {
			// fall back to pizza
		}
	}
}
