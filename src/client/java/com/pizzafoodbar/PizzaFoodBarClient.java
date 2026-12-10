package com.pizzafoodbar;

import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ThreadLocalRandom;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public class PizzaFoodBarClient implements ClientModInitializer {
	private static final int SLOT_EDGE = 0xDC3B1F0E;
	private static final int SLOT_FILL = 0x96281409;

	private static final int ICON = 9;
	private static final int STEP = 8;
	private static final int BAR_Y_OFFSET = 39;

	private static ItemStack lastFood = null;

	private static Item usingFood = null;
	private static int usingRemaining = Integer.MAX_VALUE;
	private static boolean loaded = false;

	@Override
	public void onInitializeClient() {
		ClientTickEvents.END_CLIENT_TICK.register(PizzaFoodBarClient::tick);

		HudElementRegistry.replaceElement(VanillaHudElements.FOOD_BAR, PizzaFoodBarClient::wrap);
	}

	private static HudElement wrap(HudElement original) {
		InvocationHandler handler = (proxy, method, args) -> {
			if (method.getDeclaringClass() == Object.class) {
				return switch (method.getName()) {
					case "equals" -> proxy == args[0];
					case "hashCode" -> System.identityHashCode(proxy);
					default -> "PizzaFoodBarHudElement";
				};
			}
			if (method.isDefault()) {
				return InvocationHandler.invokeDefault(proxy, method, args);
			}
			if (lastFood == null) {
				try {
					return method.invoke(original, args);
				} catch (InvocationTargetException e) {
					throw e.getCause();
				}
			}
			if (args != null && args.length > 0 && args[0] instanceof GuiGraphicsExtractor graphics) {
				drawFoodItemBar(graphics);
			}
			return null;
		};
		return (HudElement) Proxy.newProxyInstance(
				HudElement.class.getClassLoader(), new Class<?>[] { HudElement.class }, handler);
	}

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
			if (usingFood != null && usingRemaining <= 2) {
				lastFood = new ItemStack(usingFood);
				save(usingFood);
			}
			usingFood = null;
			usingRemaining = Integer.MAX_VALUE;
		}
	}

	private static void drawFoodItemBar(GuiGraphicsExtractor graphics) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || player.isCreative() || player.isSpectator()) {
			return;
		}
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

			graphics.fill(x + 1, y, x + ICON - 1, y + ICON, SLOT_EDGE);
			graphics.fill(x, y + 1, x + ICON, y + ICON - 1, SLOT_EDGE);
			graphics.fill(x + 1, y + 1, x + ICON - 1, y + ICON - 1, SLOT_FILL);

			if (food >= i * 2 + 2) {
				drawItemIcon(graphics, x, y);
			} else if (food == i * 2 + 1) {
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

	private static Path saveFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("pizza-food-bar.txt");
	}

	private static void save(Item item) {
		try {
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			Files.writeString(saveFile(), id.toString(), StandardCharsets.UTF_8);
		} catch (IOException | RuntimeException ignored) {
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
		}
	}
}
