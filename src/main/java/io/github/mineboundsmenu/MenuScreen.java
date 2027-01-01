package io.github.mineboundsmenu;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** The mods on the left, the settings of the chosen one on the right. */
final class MenuScreen extends Screen {
	private static final int MARGIN = 8;
	private static final int SIDEBAR = 112;
	private static final int TOP = 28;
	private static final int ROW = 22;
	private static final int GAP = 4;
	/** The widest that a setting gets. */
	private static final int MAX_COLUMN = 180;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GOLD = 0xFFFFD24A;
	private static final int GRAY = 0xFFA0A0A0;
	/** Where the settings go that are scrolled out of view. */
	private static final int OFF_SCREEN = -1000;
	/** These really have nothing to set. */
	private static final List<String> WITHOUT_SETTINGS = List.of("mineboundsdrops", "chestsearch");

	/** The mod that was open last, also after closing the menu. */
	private static String selected = "";

	/** A setting's widget, or a heading when the widget is null, and its place from the top of the list. */
	private record Row(AbstractWidget widget, String heading, int y) { }

	private final List<Mods.Entry> mods = Mods.installed();
	private final List<Row> rows = new ArrayList<>();
	private int listHeight;
	private int scroll;
	/** A slider moved and its mod has not saved yet. */
	private boolean unsaved;

	MenuScreen() {
		super(Component.literal("MineBounds Mod Menu"));
	}

	private Mods.Entry current() {
		return mods.stream().filter(mod -> mod.id().equals(selected)).findFirst().orElse(mods.isEmpty() ? null : mods.getFirst());
	}

	private int listLeft() {
		return MARGIN + SIDEBAR + 12;
	}

	private int listBottom() {
		return height - 30;
	}

	@Override
	protected void init() {
		Mods.Entry current = current();
		int step = Math.min(ROW, (listBottom() - TOP) / Math.max(1, mods.size()));

		for (int i = 0; i < mods.size(); i++) {
			Mods.Entry mod = mods.get(i);
			Component label = Component.literal(mod.name()).withStyle(mod == current ? ChatFormatting.GOLD : ChatFormatting.WHITE);
			addRenderableWidget(Button.builder(label, button -> {
				save();
				selected = mod.id();
				scroll = 0;
				rebuildWidgets();
			}).pos(MARGIN, TOP + i * step).size(SIDEBAR, step - 2).build());
		}

		int width = (this.width - MARGIN * 2 + GAP) / 4;
		bottom(0, width, "Move HUDs", () -> minecraft.gui.setScreen(new MoveHudsScreen(this)));
		bottom(1, width, "Update all mods", () -> {
			onClose();
			minecraft.player.connection.sendCommand(UpdateAllCommand.NAME);
		});
		bottom(2, width, "Key binds", () -> minecraft.gui.setScreen(new KeyBindsScreen(this, minecraft.options)));
		bottom(3, width, "Done", this::onClose);

		rows.clear();
		listHeight = 0;

		if (current != null && current.page() != null) {
			addSettings(current.page());
		}

		place();
	}

	private void bottom(int index, int width, String name, Runnable run) {
		addRenderableWidget(Button.builder(Component.literal(name), button -> run.run())
				.pos(MARGIN + index * width, height - 24).size(width - GAP, 20).build());
	}

	private void addSettings(Page page) {
		int space = width - MARGIN - 6 - listLeft();
		int columns = space >= 260 ? 2 : 1;
		int columnWidth = Math.min(MAX_COLUMN, (space - GAP * (columns - 1)) / columns);
		int column = 0;
		int y = 0;

		for (Page.Setting setting : page.settings()) {
			if (setting instanceof Page.Heading heading) {
				y += column > 0 ? ROW : 0;
				column = 0;
				rows.add(new Row(null, heading.name(), y + 8));
				y += ROW;
				continue;
			}

			AbstractWidget widget = widget(page, setting, listLeft() + column * (columnWidth + GAP), columnWidth);
			rows.add(new Row(addRenderableWidget(widget), null, y));

			if (++column == columns) {
				column = 0;
				y += ROW;
			}
		}

		listHeight = y + (column > 0 ? ROW : 0);
	}

	private AbstractWidget widget(Page page, Page.Setting setting, int x, int width) {
		if (setting instanceof Page.Number number) {
			return new Slider(number, x, width);
		}

		return Button.builder(label(setting), button -> {
			switch (setting) {
				case Page.Toggle toggle -> toggle.set().accept(!toggle.get().get());
				case Page.Choice choice -> choice.set().accept((choice.get().get() + 1) % choice.options().size());
				case Page.Button action -> action.run().run();
				case Page.OpenScreen open -> {
					minecraft.gui.setScreen((Screen) open.open().apply(this));
					return;
				}
				default -> { }
			}

			page.save().run();

			if (setting instanceof Page.Button) {
				// It may have changed the other settings.
				rebuildWidgets();
			} else {
				button.setMessage(label(setting));
			}
		}).pos(x, 0).size(width, 20).build();
	}

	private static Component label(Page.Setting setting) {
		MutableComponent name = Component.literal(setting.name());
		return switch (setting) {
			case Page.Toggle toggle -> name.append(": ").append(toggle.get().get()
					? Component.literal("On").withStyle(ChatFormatting.GREEN) : Component.literal("Off").withStyle(ChatFormatting.RED));
			case Page.Choice choice -> {
				int index = choice.get().get();
				yield name.append(": " + (index < 0 ? "Custom" : choice.options().get(index)));
			}
			case Page.OpenScreen open -> name.append("...");
			default -> name;
		};
	}

	/** Moves the settings to where they are scrolled to and hides the ones outside the list. */
	private void place() {
		scroll = Math.clamp(scroll, 0, Math.max(0, listHeight - (listBottom() - TOP)));

		for (Row row : rows) {
			if (row.widget() != null) {
				int y = TOP + row.y() - scroll;
				row.widget().setY(inside(y, 20) ? y : OFF_SCREEN);
			}
		}
	}

	private boolean inside(int y, int height) {
		return y >= TOP && y + height <= listBottom();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll -= (int) Math.signum(scrollY) * ROW;
		place();
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		boolean used = super.mouseReleased(event);
		save();
		return used;
	}

	private void save() {
		Mods.Entry current = current();

		if (unsaved && current != null && current.page() != null) {
			current.page().save().run();
		}

		unsaved = false;
	}

	@Override
	public void removed() {
		save();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		super.extractRenderState(graphics);
		graphics.text(font, title, MARGIN, 10, GOLD, true);
		Mods.Entry current = current();
		int left = listLeft();

		if (current == null) {
			graphics.text(font, "No MineBounds mods found.", left, TOP + 6, GRAY, true);
			return;
		}

		graphics.text(font, current.name(), left, 10, WHITE, true);
		graphics.text(font, current.version(), left + font.width(current.name()) + 6, 10, GRAY, true);

		if (current.page() == null) {
			boolean none = WITHOUT_SETTINGS.contains(current.id());
			graphics.text(font, none ? "This mod has no settings." : "This mod isn't connected to the menu yet.", left, TOP + 6, GRAY, true);

			if (!none) {
				graphics.text(font, "Update it, or use its own settings.", left, TOP + 18, GRAY, true);
			}

			return;
		}

		for (Row row : rows) {
			int y = TOP + row.y() - scroll;

			if (row.heading() != null && inside(y, 9)) {
				graphics.text(font, row.heading(), left, y, GOLD, true);
			}
		}

		int space = listBottom() - TOP;

		if (listHeight > space) {
			int bar = Math.max(12, space * space / listHeight);
			int y = TOP + (space - bar) * scroll / (listHeight - space);
			graphics.fill(width - 6, TOP, width - 3, listBottom(), 0x60000000);
			graphics.fill(width - 6, y, width - 3, y + bar, GRAY);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** A slider over whole steps between min and max. */
	private final class Slider extends AbstractSliderButton {
		private final Page.Number number;

		Slider(Page.Number number, int x, int width) {
			super(x, 0, width, 20, Component.empty(),
					Math.clamp((number.get().get() - number.min()) / (double) (number.max() - number.min()), 0.0, 1.0));
			this.number = number;
			setMessage(Component.literal(number.name() + ": " + number.get().get() + number.unit()));
		}

		private int chosen() {
			int steps = (int) Math.round(value * (number.max() - number.min()) / number.step());
			return Math.min(number.max(), number.min() + steps * number.step());
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.literal(number.name() + ": " + chosen() + number.unit()));
		}

		@Override
		protected void applyValue() {
			number.set().accept(chosen());
			unsaved = true;
		}
	}
}
