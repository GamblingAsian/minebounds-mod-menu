package io.github.mineboundsmenu;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.AbstractWidget;

/** Uses the menu in the real game, with a made-up mod and with every real mod in trial-mods. */
public final class ModMenuGameTest implements FabricClientGameTest {
	private final AtomicInteger updates = new AtomicInteger();
	private ClientGameTestContext context;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
				ClientCommands.literal("updategametest").executes(command -> updates.incrementAndGet())));
		context.getInput().resizeWindow(1400, 900);
		context.runOnClient(client -> {
			client.options.guiScale().set(3);
			client.resizeGui();
		});

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(40);
			List<Mods.Entry> mods = context.computeOnClient(client -> Mods.installed());
			ModMenuClient.LOGGER.info("[test] mods: {}", mods.stream()
					.map(mod -> mod.id() + " " + mod.version() + (mod.page() == null ? " without page" : "")).toList());
			testMod();
			mods.stream().filter(mod -> !mod.id().contains("gametest")).forEach(this::realMod);
			moveHuds();
			smallWindow();
			updateAll();
		}
	}

	private void testMod() {
		context.getInput().pressKey(InputConstants.KEY_F8);
		context.waitForScreen(MenuScreen.class);
		click("Zz Test Mod");
		check("the unknown kind of setting is left out", find("Unknown") == null);
		click("Flag");
		check("a toggle changes and saves", TestPage.flag && TestPage.saves == 1);
		check("and its button says so", find("Flag: On") != null);
		click("Option");
		check("a choice goes to the next option", TestPage.option == 1 && find("Option: Two") != null);
		click("Option");
		check("and around", TestPage.option == 0);
		int saves = TestPage.saves;
		double[] at = find("Number");
		clickAt(at[0] + at[2] * 0.8, at[1] + 10);
		check("a slider changes and saves once: " + TestPage.number, TestPage.number == 80 && TestPage.saves == saves + 1);
		click("Run");
		check("a button runs", TestPage.runs == 1);
		click("Key binds");
		check("key binds open", !(screen() instanceof MenuScreen) && screen() != null);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(MenuScreen.class);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(null);
	}

	/** Opens the mod's page and changes every setting there and back. */
	private void realMod(Mods.Entry mod) {
		command("mbmenu");
		context.waitForScreen(MenuScreen.class);
		click(mod.name());
		context.waitTicks(3);
		context.takeScreenshot("page-" + mod.id());

		if (mod.page() != null) {
			int changed = 0;

			for (Page.Setting setting : mod.page().settings()) {
				Map<String, String> before = configs();

				if (!context.computeOnClient(client -> change(setting))) {
					continue;
				}

				context.runOnClient(client -> mod.page().save().run());
				check(mod.id() + ": " + setting.name() + " is saved", !configs().equals(before));
				context.waitTicks(2);
				context.runOnClient(client -> {
					change(setting);
					mod.page().save().run();
				});
				changed++;
			}

			check(mod.id() + ": changed " + changed + " settings", changed > 0);
			String toggle = mod.page().settings().stream().filter(Page.Toggle.class::isInstance).findFirst().orElseThrow().name();
			Map<String, String> before = configs();
			click(toggle);
			check(mod.id() + ": clicking " + toggle + " saves", !configs().equals(before));
			click(toggle);
			check(mod.id() + ": and back", configs().equals(before));

			for (Page.Setting setting : mod.page().settings()) {
				if (setting instanceof Page.OpenScreen) {
					click(setting.name());
					check(mod.id() + ": " + setting.name() + " opens", !(screen() instanceof MenuScreen));
					context.getInput().pressKey(InputConstants.KEY_ESCAPE);
					context.waitForScreen(MenuScreen.class);
				}
			}
		}

		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(null);
	}

	private final Map<String, Integer> numbers = new TreeMap<>();

	/** The first call changes it, the second changes it back. False for what has no value. */
	private boolean change(Page.Setting setting) {
		switch (setting) {
			case Page.Toggle toggle -> {
				boolean value = toggle.get().get();
				toggle.set().accept(!value);
				check(setting.name() + " changes", toggle.get().get() != value);
			}
			case Page.Choice choice -> {
				Integer old = numbers.remove(setting.name());
				int value = choice.get().get();
				int next = old != null ? old : (value + 1) % choice.options().size();

				if (old == null) {
					numbers.put(setting.name(), value);
				}

				choice.set().accept(next);
				check(setting.name() + " changes", choice.get().get() == next);
			}
			case Page.Number number -> {
				Integer old = numbers.remove(setting.name());
				int value = number.get().get();
				int next = old != null ? old : value + number.step() <= number.max() ? value + number.step() : value - number.step();

				if (old == null) {
					numbers.put(setting.name(), value);
				}

				number.set().accept(next);
				check(setting.name() + " changes to " + next + ": " + number.get().get(), number.get().get() == next);
			}
			default -> {
				return false;
			}
		}

		return true;
	}

	private void moveHuds() {
		command("mbmenu");
		context.waitForScreen(MenuScreen.class);
		click("Move HUDs");
		context.waitForScreen(MoveHudsScreen.class);
		context.waitTicks(3);
		MoveHudsScreen screen = (MoveHudsScreen) screen();
		// The one on top first, because they start on top of each other.
		List<MoveHudsScreen.Piece> pieces = List.copyOf(screen.pieces).reversed();
		ModMenuClient.LOGGER.info("[test] HUDs: {}", pieces.stream().map(piece -> piece.name).toList());

		for (int i = 0; i < pieces.size(); i++) {
			MoveHudsScreen.Piece piece = pieces.get(i);
			double toX = 150 + i % 2 * 160;
			double toY = 15 + i / 2 * 95;
			Map<String, String> before = configs();
			move(piece.at[0] + 3, piece.at[1] + 3);
			context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTick();
			move(toX + 3, toY + 3);
			context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTicks(3);
			check(piece.name + " is dragged to " + piece.at[0] + ", " + piece.at[1],
					Math.abs(piece.at[0] - toX) <= 1 && Math.abs(piece.at[1] - toY) <= 1);
			check(piece.name + " saves its place", !configs().equals(before));
			float size = piece.at[2];
			context.getInput().scroll(1);
			context.waitTicks(3);
			check(piece.name + " grows from " + size + " to " + piece.at[2], piece.at[2] > size);
			context.getInput().scroll(-1);
			context.waitTicks(3);
		}

		context.takeScreenshot("move-huds");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(MenuScreen.class);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(null);
	}

	/** The smallest size that Minecraft uses: everything has to be reachable by scrolling. */
	private void smallWindow() {
		context.getInput().resizeWindow(640, 480);
		context.runOnClient(client -> {
			client.options.guiScale().set(2);
			client.resizeGui();
		});
		command("mbmenu");
		context.waitForScreen(MenuScreen.class);

		if (find("Charge Tracker") != null) {
			click("Charge Tracker");
			check("the last setting is out of view", find("Reset HUD settings") == null);
			move(250, 100);

			for (int i = 0; i < 30; i++) {
				context.getInput().scroll(-1);
				context.waitTick();
			}

			check("and comes into view", find("Reset HUD settings") != null);
		}

		context.takeScreenshot("small-window");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(null);
	}

	private void updateAll() {
		command("updateallmods");
		check("the command reaches the made-up mod", updates.get() == 1);
		command("mbmenu");
		context.waitForScreen(MenuScreen.class);
		click("Update all mods");
		context.waitForScreen(null);
		check("and so does the button", updates.get() == 2);
		context.takeScreenshot("update-all");
	}

	private Map<String, String> configs() {
		Map<String, String> texts = new TreeMap<>();

		try (var files = Files.newDirectoryStream(FabricLoader.getInstance().getConfigDir(), "*.json")) {
			for (Path file : files) {
				texts.put(file.getFileName().toString(), Files.readString(file));
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}

		return texts;
	}

	private net.minecraft.client.gui.screens.Screen screen() {
		return context.computeOnClient(client -> client.gui.screen());
	}

	/** x, y and width of the visible widget whose text starts like this, or null. */
	private double[] find(String text) {
		return context.computeOnClient(client -> client.gui.screen().children().stream()
				.filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
				.filter(widget -> widget.getY() >= 0 && widget.getMessage().getString().startsWith(text)).findFirst()
				.map(widget -> new double[] {widget.getX(), widget.getY(), widget.getWidth()}).orElse(null));
	}

	private void click(String text) {
		double[] at = find(text);
		check("there is a button for " + text, at != null);
		clickAt(at[0] + 10, at[1] + 8);
	}

	private void clickAt(double x, double y) {
		move(x, y);
		context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
	}

	private void move(double x, double y) {
		double scale = context.computeOnClient(client -> (double) client.getWindow().getGuiScale());
		context.getInput().setCursorPos(x * scale, y * scale);
		context.waitTick();
	}

	private void command(String command) {
		context.runOnClient(client -> client.player.connection.sendCommand(command));
		context.waitTicks(3);
	}

	private void check(String what, boolean ok) {
		if (!ok) {
			throw new AssertionError(what);
		}

		ModMenuClient.LOGGER.info("[test] {} OK", what);
	}
}
