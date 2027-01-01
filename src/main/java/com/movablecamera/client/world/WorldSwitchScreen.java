package com.movablecamera.client.world;

import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

final class WorldSwitchScreen extends Screen
{
    private final Screen parent;
    private final WorldSwitcher worlds;
    private WorldSwitcher.Phase shown;
    private CompletableFuture<List<WorldProtection.Entry>> loading;
    private List<WorldProtection.Entry> entries = List.of();
    private int selected = -1;
    private int page;
    private int rows;
    private int left;
    private int span;

    static Text text(String key, Object... args)
    {
        return Text.translatable("movablecamera.worlds." + key, args);
    }

    static void addButton(MinecraftClient client, Screen screen, WorldSwitcher worlds)
    {
        if (!(screen instanceof GameMenuScreen) || !WorldSwitcher.available(client)) return;
        List<ClickableWidget> buttons = Screens.getButtons(screen);
        Text quit = Text.translatable("menu.returnToMenu");
        ClickableWidget exit = buttons.stream().filter(button -> button instanceof ButtonWidget
            && button.getMessage().equals(quit)).findFirst().orElse(null);
        if (exit == null) return; // The unfocused pause screen only contains a title.
        int x = exit.getX();
        int y = exit.getY() + exit.getHeight() + 4;
        int width = exit.getWidth();
        if (y + 20 > screen.height)
        {
            int switchWidth = Math.min(90, width / 2 - 4);
            exit.setWidth(width - switchWidth - 4);
            x += width - switchWidth;
            y = exit.getY();
            width = switchWidth;
        }
        buttons.add(ButtonWidget.builder(text("menu"), button -> client.setScreen(new WorldSwitchScreen(screen, worlds)))
            .dimensions(x, y, width, 20).build());
    }

    private WorldSwitchScreen(Screen parent, WorldSwitcher worlds)
    {
        super(text("menu"));
        this.parent = parent;
        this.worlds = worlds;
    }

    @Override
    protected void init()
    {
        this.span = Math.min(364, this.width - 20);
        this.left = (this.width - this.span) / 2;
        this.rows = Math.max(1, (this.height - 136) / 23);
        if (this.worlds.phase == WorldSwitcher.Phase.EMPTY && this.shown != WorldSwitcher.Phase.EMPTY)
        {
            this.selected = -1;
            this.page = 0;
            this.entries = List.of();
            var storage = this.client.getLevelStorage();
            var path = WorldProtection.root(this.client.getServer());
            this.loading = CompletableFuture.supplyAsync(() ->
            {
                try { return WorldProtection.list(storage, path); }
                catch (Exception error) { throw new CompletionException(error); }
            }, Util.getIoWorkerExecutor());
        }
        this.shown = this.worlds.phase;
        if (this.shown == WorldSwitcher.Phase.EMPTY) this.picker();
        else if (this.shown == WorldSwitcher.Phase.READY || this.shown == WorldSwitcher.Phase.PRELOADING)
        {
            this.pair(this.height / 2, text("switch"), button -> this.worlds.swap(this.client),
                text("release"), button -> this.worlds.release()).active = this.shown == WorldSwitcher.Phase.READY;
        }
        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.BACK, button -> this.close())
            .dimensions(this.left, this.height - 26, this.span, 20).build()).active = this.shouldCloseOnEsc();
    }

    private ButtonWidget pair(int y, Text a, ButtonWidget.PressAction first, Text b, ButtonWidget.PressAction second)
    {
        int half = this.span / 2 - 2;
        this.addDrawableChild(ButtonWidget.builder(b, second).dimensions(this.left + half + 4, y, half, 20).build());
        return this.addDrawableChild(ButtonWidget.builder(a, first).dimensions(this.left, y, half, 20).build());
    }

    private void picker()
    {
        if (this.selected >= 0) this.page = this.selected / this.rows;
        int pages = Math.max(1, (this.entries.size() + this.rows - 1) / this.rows);
        this.page = Math.min(this.page, pages - 1);
        int start = this.page * this.rows;
        for (int row = 0; row < this.rows && start + row < this.entries.size(); row++)
        {
            int index = start + row;
            WorldProtection.Entry entry = this.entries.get(index);
            String label = entry.name().equals(entry.id()) ? entry.id() : entry.name() + "  ·  " + entry.id();
            if (entry.issue() != null) label = text(entry.issue()).getString() + "  ·  " + entry.id();
            if (index == this.selected) label = "▶  " + label;
            ButtonWidget button = this.addDrawableChild(ButtonWidget.builder(Text.literal(this.textRenderer.trimToWidth(label, this.span - 12)), b ->
            {
                this.selected = index;
                this.worlds.error = null;
                this.clearAndInit();
            }).dimensions(this.left, 44 + row * 23, this.span, 20).tooltip(Tooltip.of(Text.literal(entry.id()))).build());
            button.active = entry.issue() == null;
        }
        if (pages > 1)
        {
            this.addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> this.page(-1))
                .dimensions(this.left, this.height - 91, 42, 20).build()).active = this.page > 0;
            this.addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> this.page(1))
                .dimensions(this.left + this.span - 42, this.height - 91, 42, 20).build()).active = this.page + 1 < pages;
        }
        boolean valid = this.selected >= 0;
        var load = this.addDrawableChild(ButtonWidget.builder(text("load"), b -> this.prepare(false))
            .dimensions(this.left, this.height - 50, this.span / 2 - 2, 20).tooltip(Tooltip.of(text("load_hint"))).build());
        load.active = valid;
        this.addDrawableChild(ButtonWidget.builder(text("preload"), b -> this.prepare(true))
            .dimensions(this.left + this.span / 2 + 2, this.height - 50, this.span / 2 - 2, 20)
            .tooltip(Tooltip.of(text("preload_hint"))).build()).active = valid && WorldSlot.isolated();
    }

    private void prepare(boolean preload)
    {
        this.worlds.prepare(this.client, this.entries.get(this.selected), preload);
        this.clearAndInit();
    }

    private void page(int delta)
    {
        this.selected = -1;
        this.page += delta;
        this.clearAndInit();
    }

    @Override
    public void tick()
    {
        if (this.loading != null && this.loading.isDone())
        {
            try { this.entries = this.loading.join(); }
            catch (CompletionException error) { this.worlds.error = text("io"); }
            this.loading = null;
            this.clearAndInit();
        }
        if (this.shown != this.worlds.phase) this.clearAndInit();
    }

    @Override
    public boolean shouldCloseOnEsc()
    {
        return this.worlds.phase != WorldSwitcher.Phase.BACKUP && this.worlds.phase != WorldSwitcher.Phase.SAVING;
    }

    @Override
    public void close()
    {
        if (this.shouldCloseOnEsc()) this.client.setScreen(this.parent);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta)
    {
        this.renderBackground(context);
        this.line(context, this.title, 11, 0xFFFFFF);
        var server = this.client.getServer();
        if (server != null) this.line(context, text("current", WorldProtection.id(server)), 27, 0xB5C6CE);
        if (this.shown == WorldSwitcher.Phase.EMPTY)
        {
            if (this.entries.isEmpty()) this.line(context, text(this.loading == null ? "none" : "reading"), 55, 0xAAAAAA);
            if (this.entries.size() > this.rows)
                this.line(context, Text.literal((this.page + 1) + " / " + ((this.entries.size() + this.rows - 1) / this.rows)), this.height - 85, 0xFFFFFF);
            if (this.worlds.error == null) this.line(context, text("protection"), this.height - 65, 0xA7D9B0);
        }
        else
        {
            this.line(context, text(this.shown.name().toLowerCase(Locale.ROOT), this.worlds.targetName), this.height / 2 - 22, 0xA7D9B0);
        }
        if (this.worlds.error != null) this.line(context, this.worlds.error, this.height - 65, 0xFF9393);
        super.render(context, mouseX, mouseY, delta);
    }

    private void line(DrawContext context, Text label, int y, int color)
    {
        context.drawCenteredTextWithShadow(this.textRenderer, this.textRenderer.trimToWidth(label.getString(), this.width - 12), this.width / 2, y, color);
    }
}
