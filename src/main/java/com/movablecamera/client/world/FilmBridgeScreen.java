package com.movablecamera.client.world;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

/** Owns input between closing the editor (STOP + save) and the protected disconnect. */
final class FilmBridgeScreen extends Screen
{
    boolean resumeEditor;

    FilmBridgeScreen() { super(WorldSwitchScreen.text("transition")); }

    @Override public boolean shouldPause() { return false; }
    @Override public boolean shouldCloseOnEsc() { return false; }

    @Override public void render(DrawContext context, int x, int y, float delta)
    {
        context.drawCenteredTextWithShadow(textRenderer, WorldSwitchScreen.text("saving"), width / 2, height / 2, -1);
    }
}
