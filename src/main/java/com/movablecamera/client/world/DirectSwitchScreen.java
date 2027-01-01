package com.movablecamera.client.world;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.Util;

/** No picker or icon loading on the direct path. Only display progress for a cold/slow switch. */
final class DirectSwitchScreen extends Screen
{
    private final WorldSwitcher worlds;
    private final IntegratedServer source;
    private final WorldJob job;
    private final boolean startedHere;
    private final long openedAt = Util.getMeasuringTimeMs();
    private final boolean wasReady;

    DirectSwitchScreen(WorldSwitcher worlds, IntegratedServer source, WorldJob job, boolean startedHere)
    {
        super(WorldSwitchScreen.text("direct", job.id));
        this.worlds = worlds;
        this.source = source;
        this.job = job;
        this.startedHere = startedHere;
        this.wasReady = job.state == WorldJob.State.READY;
    }

    @Override
    public void tick()
    {
        if (this.worlds.phase != WorldSwitcher.Phase.IDLE || this.client.getServer() != this.source) return;
        if (!this.client.isWindowFocused() || !WorldSwitcher.available(this.client))
        {
            this.close();
            return;
        }
        if (this.worlds.jobs.get(this.job.id) != this.job || this.job.error != null
            || this.job.state == WorldJob.State.STOPPING || this.job.state == WorldJob.State.FAILED)
        {
            if (this.client.player != null) this.client.player.sendMessage(
                this.job.error == null ? WorldSwitchScreen.text("failed") : this.job.error, true);
            this.close();
            return;
        }
        if (this.job.state == WorldJob.State.READY && this.worlds.canSwitch()) this.worlds.swap(this.client, this.job.id);
    }

    WorldJob requestedJob()
    {
        return this.job;
    }

    long openedAt()
    {
        return this.openedAt;
    }

    boolean wasReady()
    {
        return this.wasReady;
    }

    @Override
    public boolean shouldCloseOnEsc()
    {
        return this.worlds.phase == WorldSwitcher.Phase.IDLE;
    }

    @Override
    public void removed()
    {
        // Only cancel work that this press started. A regular preload keeps its place.
        if (this.startedHere && this.job.pending() && this.worlds.jobs.get(this.job.id) == this.job)
            this.worlds.cancel(this.job.id);
        WorldSlot.of(this.source).releaseHold();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta)
    {
        if (Util.getMeasuringTimeMs() - this.openedAt < 180) return;
        boolean waiting = this.worlds.phase == WorldSwitcher.Phase.IDLE;
        var detail = waiting ? WorldSwitchScreen.text("waiting_key", WorldSwitchScreen.label(this.job), this.job.progress() + "%")
            : WorldSwitchScreen.text("saving");
        int x = this.width / 2;
        int y = this.height / 2;
        int half = Math.min(168, x - 6);
        context.fill(x - half, y - 22, x + half, y + 22, 0xDA13191D);
        context.drawCenteredTextWithShadow(this.textRenderer, this.textRenderer.trimToWidth(this.title.getString(), 2 * half - 8), x, y - 13, 0xFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer, detail, x, y + 3, 0xA7D9B0);
        if (waiting) WorldSwitchScreen.bar(context, x - half, y + 20, 2 * half, this.job.progress());
    }
}
