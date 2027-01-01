package io.github.mineboundsmenu;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.fabricmc.loader.api.metadata.CustomValue;

/** Finds the installed GamblingAsian mods, what they offer to the menu and how they update. */
final class Mods {
	/** A mod joins the menu with this entrypoint. The README describes what it returns. */
	private static final String ENTRYPOINT = "gamblingasian:menu";
	/**
	 * A mod joins /updateallmods by naming its update command, without the slash, in its fabric.mod.json:
	 * {@code "custom": {"gamblingasian:update_command": "updatemymod"}}.
	 */
	private static final String UPDATE_KEY = "gamblingasian:update_command";

	/** Mods released before that key existed. New mods do not belong here. */
	private static final Map<String, String> OLDER_MODS = Map.of(
			"chargetracker", "chargeinfo update",
			"miningxphud", "updatexphud",
			"progresshud", "updatetreasure",
			"elderminetimer", "updateeldertimer",
			"mineboundsdrops", "mbdrops update",
			"echowaypoint", "updateechowaypoint",
			"mineboundsmap", "updateworldmap",
			"chestsearch", "updatechestsearch");

	/** One installed mod. The page is null when the mod offers none. */
	record Entry(String id, String name, String version, Page page) { }

	private Mods() { }

	/** All installed mods except this one, by name. */
	static List<Entry> installed() {
		Map<String, Page> pages = pages();
		List<Entry> entries = new ArrayList<>();

		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			String id = mod.getMetadata().getId();

			if (!id.equals(ModMenuClient.MOD_ID) && (pages.containsKey(id) || updateCommand(mod) != null)) {
				entries.add(new Entry(id, mod.getMetadata().getName().replaceFirst("(?i)^minebounds ", ""),
						mod.getMetadata().getVersion().getFriendlyString(), pages.get(id)));
			}
		}

		entries.sort(Comparator.comparing(Entry::name));
		return entries;
	}

	@SuppressWarnings("rawtypes")
	private static Map<String, Page> pages() {
		Map<String, Page> pages = new HashMap<>();

		for (EntrypointContainer<Supplier> container : FabricLoader.getInstance().getEntrypointContainers(ENTRYPOINT, Supplier.class)) {
			String id = container.getProvider().getMetadata().getId();

			try {
				pages.put(id, Page.read((Map<?, ?>) container.getEntrypoint().get()));
			} catch (RuntimeException | LinkageError e) {
				// One broken mod must not keep the others out of the menu.
				ModMenuClient.LOGGER.error("Could not read the menu page of {}", id, e);
			}
		}

		return pages;
	}

	/** The update command of each installed mod, this one included, by the mod's name. */
	static Map<String, String> updateCommands() {
		Map<String, String> commands = new TreeMap<>();

		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			String command = updateCommand(mod);

			if (command != null) {
				commands.put(mod.getMetadata().getName(), command);
			}
		}

		return commands;
	}

	private static String updateCommand(ModContainer mod) {
		CustomValue declared = mod.getMetadata().getCustomValue(UPDATE_KEY);
		return declared != null && declared.getType() == CustomValue.CvType.STRING
				? declared.getAsString() : OLDER_MODS.get(mod.getMetadata().getId());
	}
}
