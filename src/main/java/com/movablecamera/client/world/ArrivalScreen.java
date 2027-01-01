package com.movablecamera.client.world;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

/** Hot logins wait for the real landing chunk. BBS can build the editor in its in-game idle path. */
public final class ArrivalScreen extends Screen
{
    private final long shownAt = Util.getMeasuringTimeMs();

    public ArrivalScreen()
    {
        super(Text.translatable("multiplayer.downloadingTerrain"));
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public boolean shouldCloseOnEsc() { return false; }

    public boolean initialFrames()
    {
        return Util.getMeasuringTimeMs() - this.shownAt < 250;
    }

    public static void checkLanding(MinecraftClient client)
    {
        WorldSlot slot = WorldSlot.arriving(client);
        if (slot == null || !slot.positioned() || client.player == null || client.world == null) return;
        var pos = client.player.getChunkPos();
        // ClientWorld.isChunkLoaded always returns true in 1.20.1. Reject the empty fallback chunk.
        if (client.world.getChunkManager().getWorldChunk(pos.x, pos.z, false) == null) return;
        slot.landed();
        if (client.currentScreen instanceof ArrivalScreen screen) screen.close();
    }

    @Override
    public void tick()
    {
        checkLanding(this.client);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta)
    {
        if (Util.getMeasuringTimeMs() - this.shownAt > 2000)
            context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, this.height / 2, 0xFFFFFF);
    }
}
