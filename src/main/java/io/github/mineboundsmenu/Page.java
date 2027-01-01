package io.github.mineboundsmenu;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** What one mod offers to the menu, read from the plain maps that cross over between the mods. */
record Page(Runnable save, Hud hud, List<Setting> settings) {
	sealed interface Setting {
		String name();
	}

	record Heading(String name) implements Setting { }

	record Toggle(String name, Supplier<Boolean> get, Consumer<Boolean> set) implements Setting { }

	record Choice(String name, List<String> options, Supplier<Integer> get, Consumer<Integer> set) implements Setting { }

	record Number(String name, int min, int max, int step, String unit, Supplier<Integer> get, Consumer<Integer> set)
			implements Setting { }

	record Button(String name, Runnable run) implements Setting { }

	record OpenScreen(String name, Function<Object, Object> open) implements Setting { }

	/** draw takes the graphics and returns x, y, width and height. */
	record Hud(Supplier<Boolean> shown, Function<Object, float[]> draw, BiConsumer<Double, Double> move,
			Consumer<Integer> resize) { }

	static Page read(Map<?, ?> page) {
		List<Setting> settings = new ArrayList<>();

		for (Object setting : (List<?>) page.get("settings")) {
			Setting read = setting((Map<?, ?>) setting);

			if (read != null) {
				settings.add(read);
			}
		}

		Map<?, ?> hud = (Map<?, ?>) page.get("hud");
		return new Page(get(page, "save"), hud == null ? null
				: new Hud(get(hud, "shown"), get(hud, "draw"), get(hud, "move"), get(hud, "resize")), settings);
	}

	private static Setting setting(Map<?, ?> from) {
		String name = get(from, "name");
		return switch (Page.<String>get(from, "type")) {
			case "heading" -> new Heading(name);
			case "toggle" -> new Toggle(name, get(from, "get"), get(from, "set"));
			case "choice" -> new Choice(name, get(from, "options"), get(from, "get"), get(from, "set"));
			case "number" -> new Number(name, Page.<Integer>get(from, "min"), Page.<Integer>get(from, "max"),
					Page.<Integer>get(from, "step"), get(from, "unit"), get(from, "get"), get(from, "set"));
			case "button" -> new Button(name, get(from, "run"));
			case "screen" -> new OpenScreen(name, get(from, "open"));
			// From a newer version of the mod than this menu knows.
			default -> null;
		};
	}

	@SuppressWarnings("unchecked")
	private static <T> T get(Map<?, ?> from, String key) {
		Object value = from.get(key);

		if (value == null) {
			throw new IllegalArgumentException("Missing " + key + " in " + from.keySet());
		}

		return (T) value;
	}
}
