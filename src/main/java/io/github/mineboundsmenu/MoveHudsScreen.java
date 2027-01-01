package io.github.mineboundsmenu;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Shows the HUDs of all mods at once, to drag and resize them. The mods know this class by its name and stop drawing
 * their HUD themselves while it is open.
 */
final class MoveHudsScreen extends Screen {
	private static final int OUTLINE = 0xFFFFFFFF;
	private static final int ACTIVE = 0xFF55FF55;

	/** One mod's HUD and where it was drawn in the last frame. */
	static final class Piece {
		final String name;
		final Page page;
		float[] at = new float[4];

		private Piece(String name, Page page) {
			this.name = name;
			this.page = page;
		}

		private boolean contains(double x, double y) {
			return x >= at[0] && x < at[0] + at[2] && y >= at[1] && y < at[1] + at[3];
		}
	}

	private final Screen parent;
	/** In the order of drawing, so the last one is on top. */
	final List<Piece> pieces = new ArrayList<>();
	private Piece dragged;
	private double grabX;
	private double grabY;
	private double mouseX = -1;
	private double mouseY = -1;

	MoveHudsScreen(Screen parent) {
		super(Component.literal("Move HUDs"));
		this.parent = parent;

		for (Mods.Entry mod : Mods.installed()) {
			if (mod.page() != null && mod.page().hud() != null && mod.page().hud().shown().get()) {
				pieces.add(new Piece(mod.name(), mod.page()));
			}
		}
	}

	private Piece under(double x, double y) {
		return pieces.reversed().stream().filter(piece -> piece.contains(x, y)).findFirst().orElse(null);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics) {
		// No blur or darkening, so the HUDs can be placed against the real game view.
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		super.extractRenderState(graphics);

		for (Piece piece : List.copyOf(pieces)) {
			try {
				piece.at = piece.page.hud().draw().apply(graphics);
			} catch (RuntimeException | LinkageError e) {
				ModMenuClient.LOGGER.error("Could not draw the HUD of {}", piece.name, e);
				pieces.remove(piece);
			}
		}

		Piece active = dragged != null ? dragged : under(mouseX, mouseY);

		for (Piece piece : pieces) {
			graphics.outline(Math.round(piece.at[0]), Math.round(piece.at[1]), Math.round(piece.at[2]), Math.round(piece.at[3]),
					piece == active ? ACTIVE : OUTLINE);
		}

		if (active != null) {
			int x = Math.clamp(Math.round(active.at[0]), 0, Math.max(0, width - font.width(active.name) - 4));
			int y = Math.round(active.at[1]) >= 12 ? Math.round(active.at[1]) - 12 : Math.round(active.at[1] + active.at[3]) + 1;
			graphics.fill(x, y, x + font.width(active.name) + 4, y + 11, 0xD0000000);
			graphics.text(font, active.name, x + 2, y + 2, ACTIVE, true);
		}

		if (dragged == null) {
			graphics.centeredText(font, Component.literal(pieces.isEmpty() ? "No HUDs are turned on."
					: "Drag a HUD to move it. Scroll on it to change its size."), width / 2, height / 2 + 20, OUTLINE);
			graphics.centeredText(font, Component.literal("Press Esc when you are done."), width / 2, height / 2 + 32, OUTLINE);
		}
	}

	@Override
	public void mouseMoved(double x, double y) {
		mouseX = x;
		mouseY = y;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		Piece piece = event.isLeftMouse() ? under(event.x(), event.y()) : null;

		if (piece == null) {
			return super.mouseClicked(event, doubleClick);
		}

		dragged = piece;
		grabX = event.x() - piece.at[0];
		grabY = event.y() - piece.at[1];
		pieces.remove(piece);
		pieces.add(piece);
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
		if (dragged == null) {
			return super.mouseDragged(event, deltaX, deltaY);
		}

		dragged.page.hud().move().accept(event.x() - grabX, event.y() - grabY);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragged == null) {
			return super.mouseReleased(event);
		}

		dragged.page.save().run();
		dragged = null;
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		Piece piece = under(x, y);

		if (piece != null) {
			piece.page.hud().resize().accept((int) Math.signum(scrollY));
		}

		return true;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void removed() {
		// Resizing and an unfinished drag only changed the live settings.
		pieces.forEach(piece -> piece.page.save().run());
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
