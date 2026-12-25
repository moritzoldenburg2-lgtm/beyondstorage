package de.mts.beyondstorage.neoforge.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Sharp-edged industrial button with cyan hover/focus border and no rounded vanilla sprites.
 */
public final class FlatButton extends AbstractWidget {
    private final Runnable onPress;
    private boolean toggled;
    private int accentColor = UiTokens.ACCENT_CYAN;

    public FlatButton(int x, int y, int width, int height, Component message, Runnable onPress) {
        super(x, y, width, height, message);
        this.onPress = onPress;
    }

    public void setToggled(boolean toggled) {
        this.toggled = toggled;
    }

    public boolean isToggled() {
        return this.toggled;
    }

    public void setAccentColor(int accentColor) {
        this.accentColor = accentColor;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        boolean highlighted = this.active && (isHoveredOrFocused() || this.toggled);
        int bg = !this.active
                ? UiTokens.BG_DEEP
                : (highlighted ? UiTokens.SLOT_SURFACE_HOVER : UiTokens.SLOT_SURFACE);
        int border = highlighted ? this.accentColor : UiTokens.BORDER_LINE;
        int textColor = !this.active
                ? UiTokens.TEXT_SECONDARY
                : (highlighted ? this.accentColor : UiTokens.TEXT_PRIMARY);

        g.fill(getX(), getY(), getX() + this.width, getY() + this.height, bg);
        g.outline(getX(), getY(), this.width, this.height, border);

        Font font = Minecraft.getInstance().font;
        String label = getMessage().getString();
        int textX = getX() + (this.width - font.width(label)) / 2;
        int textY = getY() + (this.height - 8) / 2;
        g.text(font, label, textX, textY, textColor, false);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (this.active && this.visible) {
            this.onPress.run();
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.active && this.visible && event.isSelection()) {
            playDownSound(Minecraft.getInstance().getSoundManager());
            this.onPress.run();
            return true;
        }
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, createNarrationMessage());
    }
}
