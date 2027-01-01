package io.github.mineboundsmenu;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ModMenuClient implements ClientModInitializer {
	public static final String MOD_ID = "mineboundsmenu";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	private static boolean openMenu;

	@Override
	public void onInitializeClient() {
		AutoUpdater.start();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		KeyMapping open = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.mineboundsmenu.open", InputConstants.KEY_F8, category));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (open.consumeClick()) {
				openMenu |= client.gui.screen() == null;
			}

			// The chat closes after a command, and would close a screen opened by it too.
			if (openMenu) {
				openMenu = false;

				if (client.player != null) {
					client.gui.setScreen(new MenuScreen());
				}
			}

			// The updater runs on its own thread, and at launch there is no chat to write to yet.
			String notice = AutoUpdater.notice;

			if (notice != null && client.player != null) {
				AutoUpdater.notice = null;
				say(notice);
			}
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
			dispatcher.register(ClientCommands.literal("mbmenu").executes(context -> {
				openMenu = true;
				return 1;
			}));
			dispatcher.register(ClientCommands.literal("updatemodmenu").executes(context -> {
				say("Checking GitHub for updates...");
				AutoUpdater.checkNow();
				return 1;
			}));
			UpdateAllCommand.register(dispatcher);
		});
	}

	/** Writes to the player's own chat. Nothing is sent to the server. */
	static void say(String text) {
		Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(
				Component.literal("[Mod Menu] ").withStyle(ChatFormatting.GOLD)
						.append(Component.literal(text).withStyle(ChatFormatting.GRAY)));
	}
}
