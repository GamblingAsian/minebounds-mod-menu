package io.github.mineboundsmenu;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Map;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/**
 * The client-side {@code /updateallmods} command. It runs the update command of every installed GamblingAsian mod, so
 * each mod still downloads, checks and installs its own release, and answers in chat itself.
 */
final class UpdateAllCommand {
	static final String NAME = "updateallmods";

	private UpdateAllCommand() { }

	static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(ClientCommands.literal(NAME).executes(context -> updateAll(dispatcher, context.getSource())));
	}

	private static int updateAll(CommandDispatcher<FabricClientCommandSource> dispatcher, FabricClientCommandSource source) {
		Map<String, String> commands = Mods.updateCommands();
		source.sendFeedback(Component.literal("[Update All] ").withStyle(ChatFormatting.LIGHT_PURPLE)
				.append(Component.literal("Checking " + commands.size() + " mods: " + String.join(", ", commands.keySet()))
						.withStyle(ChatFormatting.WHITE)));
		int started = 0;

		for (Map.Entry<String, String> mod : commands.entrySet()) {
			try {
				dispatcher.execute(mod.getValue(), source);
				started++;
			} catch (CommandSyntaxException | RuntimeException e) {
				// One broken mod must not stop the others from updating.
				ModMenuClient.LOGGER.warn("Could not run /{} for {}", mod.getValue(), mod.getKey(), e);
				source.sendError(Component.literal(mod.getKey() + " could not check for updates. See latest.log."));
			}
		}

		return started;
	}
}
