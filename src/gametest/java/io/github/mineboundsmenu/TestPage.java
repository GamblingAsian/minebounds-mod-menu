package io.github.mineboundsmenu;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A made-up mod's page, with one setting of each kind and one that the menu does not know. */
public final class TestPage implements Supplier<Map<String, Object>> {
	static boolean flag;
	static int option;
	static int number = 50;
	static int runs;
	static int saves;

	@Override
	public Map<String, Object> get() {
		Runnable save = () -> saves++;
		Runnable run = () -> runs++;
		Supplier<Boolean> getFlag = () -> flag;
		Consumer<Boolean> setFlag = value -> flag = value;
		Supplier<Integer> getOption = () -> option;
		Consumer<Integer> setOption = value -> option = value;
		Supplier<Integer> getNumber = () -> number;
		Consumer<Integer> setNumber = value -> number = value;
		return Map.of("save", save, "settings", List.of(
				Map.of("type", "toggle", "name", "Flag", "get", getFlag, "set", setFlag),
				Map.of("type", "from the future", "name", "Unknown"),
				Map.of("type", "choice", "name", "Option", "options", List.of("One", "Two"), "get", getOption, "set", setOption),
				Map.of("type", "heading", "name", "More"),
				Map.of("type", "number", "name", "Number", "min", 0, "max", 100, "step", 10, "unit", "%", "get", getNumber,
						"set", setNumber),
				Map.of("type", "button", "name", "Run", "run", run)));
	}
}
