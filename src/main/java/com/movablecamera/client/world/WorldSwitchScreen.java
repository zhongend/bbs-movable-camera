package com.movablecamera.client.world;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.WorldIcon;
import net.minecraft.client.gui.widget.AlwaysSelectedEntryListWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

final class WorldSwitchScreen extends Screen
{
    private final Screen parent;
    private final WorldSwitcher worlds;
    private CompletableFuture<List<WorldProtection.Entry>> loading;
    private List<WorldProtection.Entry> entries = List.of();
    private Saves list;
    private ButtonWidget primary;
    private ButtonWidget secondary;
    private ButtonWidget stopAll;
    private ButtonWidget settings;
    private ButtonWidget back;
    private String selectedId;
    private double scroll;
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
        worlds.prepareMenu(client);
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
        boolean compact = width >= 190 && VoxyHandoff.deferred(client);
        if (compact)
        {
            int right = width / 2 - 2;
            width -= right + 4;
            buttons.add(VoxyHandoff.restoreButton(client, worlds, x + width + 4, y, right));
        }
        ButtonWidget open = ButtonWidget.builder(text("menu"), button -> client.setScreen(new WorldSwitchScreen(screen, worlds)))
            .dimensions(x, y, width, 20).build();
        buttons.add(open);
        ScreenEvents.afterTick(screen).register(menu ->
        {
            WorldJob job = worlds.currentJob();
            int ready = worlds.readyCount();
            if (compact && job != null) open.setMessage(text("compact_progress", job.progress() + "%"));
            else if (compact && ready > 0) open.setMessage(text("compact_ready", ready));
            else if (job != null) open.setMessage(text("menu_progress", ready, job.progress() + "%"));
            else if (ready > 0) open.setMessage(text("menu_ready", ready));
            else open.setMessage(text("menu"));
        });
        ScreenEvents.afterRender(screen).register((menu, context, mouseX, mouseY, tickDelta) ->
        {
            WorldJob job = worlds.currentJob();
            if (job != null) bar(context, open.getX() + 2, open.getY() + open.getHeight() - 4, open.getWidth() - 4, job.progress());
        });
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
        this.disposeList();
        this.span = Math.min(404, this.width - 26);
        this.left = (this.width - this.span) / 2;
        this.list = this.addDrawableChild(new Saves(this.client));
        if (this.loading == null && this.entries.isEmpty()) this.readList();
        else this.populate();

        int half = this.span / 2 - 2;
        this.primary = this.addDrawableChild(ButtonWidget.builder(text("preload"), b -> this.runPrimary())
            .dimensions(this.left, this.height - 49, half, 20).build());
        this.secondary = this.addDrawableChild(ButtonWidget.builder(text("load"), b -> this.runSecondary())
            .dimensions(this.left + half + 4, this.height - 49, half, 20).build());
        int third = (this.span - 8) / 3;
        this.stopAll = this.addDrawableChild(ButtonWidget.builder(text("cancel_all"), b -> this.worlds.cancelAll())
            .dimensions(this.left, this.height - 25, third, 20).build());
        this.settings = this.addDrawableChild(ButtonWidget.builder(text("settings"), b ->
            this.client.setScreen(new WorldSettingsScreen(this, this.worlds)))
            .dimensions(this.left + third + 4, this.height - 25, this.span - 2 * third - 8, 20).build());
        this.back = this.addDrawableChild(ButtonWidget.builder(ScreenTexts.BACK, b -> this.close())
            .dimensions(this.left + this.span - third, this.height - 25, third, 20).build());
        this.updateButtons();
    }

    private void readList()
    {
        var storage = this.client.getLevelStorage();
        var current = WorldProtection.root(this.client.getServer());
        Set<String> owned = new HashSet<>(this.worlds.jobs.keySet());
        this.loading = CompletableFuture.supplyAsync(() ->
        {
            try { return WorldProtection.list(storage, current, owned); }
            catch (Exception error) { throw new CompletionException(error); }
        }, Util.getIoWorkerExecutor());
    }

    CompletableFuture<List<WorldProtection.Entry>> savedWorlds()
    {
        return this.loading == null ? CompletableFuture.completedFuture(this.entries) : this.loading;
    }

    private void populate()
    {
        for (var entry : this.entries)
        {
            Row row = new Row(entry);
            this.list.append(row);
            if (entry.id().equals(this.selectedId)) this.list.setSelected(row);
        }
        this.list.setScrollAmount(this.scroll);
    }

    private void disposeList()
    {
        if (this.list == null) return;
        Row selected = this.list.getSelectedOrNull();
        this.selectedId = selected == null ? null : selected.entry.id();
        this.scroll = this.list.getScrollAmount();
        for (Row row : this.list.children()) if (row.icon != null) row.icon.close();
        this.list = null;
    }

    @Override
    public void removed()
    {
        this.disposeList();
    }

    @Override
    public void tick()
    {
        if (this.loading != null && this.loading.isDone())
        {
            try
            {
                this.entries = this.loading.join();
                this.entries.sort(Comparator.comparingInt(entry ->
                {
                    WorldJob job = this.worlds.jobs.get(entry.id());
                    if (job != null && job.state == WorldJob.State.READY) return 0;
                    return job != null || this.worlds.selections.ids().contains(entry.id()) ? 1 : 2;
                }));
            }
            catch (CompletionException error) { this.worlds.error = text("io"); }
            this.loading = null;
            this.populate();
        }
        this.updateButtons();
    }

    private void updateButtons()
    {
        Row row = this.list.getSelectedOrNull();
        WorldJob job = row == null ? null : this.worlds.jobs.get(row.entry.id());
        boolean ready = job != null && job.state == WorldJob.State.READY;
        boolean pending = job != null && job.pending();
        boolean idle = this.worlds.phase == WorldSwitcher.Phase.IDLE;
        boolean valid = idle && row != null && row.entry.issue() == null;
        this.primary.setMessage(text(ready ? "switch" : pending ? "cancel" : "preload"));
        this.primary.active = valid && this.worlds.selections.background() && (job == null || job.state != WorldJob.State.STOPPING) && (!ready || this.worlds.canSwitch());
        this.secondary.setMessage(text(ready ? "release" : "load"));
        this.secondary.active = valid && (ready || (job == null || job.state == WorldJob.State.FAILED) && this.worlds.canLoad());
        this.stopAll.active = idle && this.worlds.pendingCount() > 0;
        this.back.active = this.shouldCloseOnEsc();
        this.settings.active = this.back.active;
    }

    private void runPrimary()
    {
        Row row = this.list.getSelectedOrNull();
        if (row == null) return;
        String id = row.entry.id();
        WorldJob job = this.worlds.jobs.get(id);
        if (job != null && job.state == WorldJob.State.READY) this.worlds.swap(this.client, id);
        else if (job != null && job.pending()) this.worlds.cancel(id);
        else this.select(id, false);
    }

    private void runSecondary()
    {
        Row row = this.list.getSelectedOrNull();
        if (row == null) return;
        String id = row.entry.id();
        WorldJob job = this.worlds.jobs.get(id);
        if (job != null && job.state == WorldJob.State.READY) this.worlds.cancel(id);
        else this.worlds.request(id, true);
    }

    private void select(String id, boolean remember)
    {
        if (this.worlds.phase != WorldSwitcher.Phase.IDLE || !this.worlds.selections.background()) return;
        boolean removing = remember && this.worlds.selections.ids().contains(id);
        Runnable change = () ->
        {
            try
            {
                if (remember) this.worlds.selections.toggle(id);
                if (removing)
                {
                    WorldJob job = this.worlds.jobs.get(id);
                    if (job != null && job.pending()) this.worlds.cancel(id);
                }
                else this.worlds.request(id, false);
            }
            catch (IOException error)
            {
                this.worlds.error = text("preferences");
                WorldSwitcher.LOG.warn("Could not save world selection", error);
            }
        };
        Set<String> requested = new HashSet<>(this.worlds.selections.ids());
        this.worlds.jobs.values().stream().filter(j -> j.state != WorldJob.State.FAILED).forEach(j -> requested.add(j.id));
        requested.add(id);
        long free = WorldSelections.headroom();
        if (!removing && WorldSelections.warn(requested.size(), free))
        {
            this.client.setScreen(new ConfirmScreen(yes ->
            {
                if (yes) change.run();
                this.client.setScreen(this);
            }, text("warning_title").copy().formatted(Formatting.RED, Formatting.BOLD),
                text("warning", requested.size(), free >> 20), text("proceed"), ScreenTexts.CANCEL));
        }
        else change.run();
    }

    @Override
    public boolean shouldCloseOnEsc()
    {
        WorldJob job = this.worlds.currentJob();
        return this.worlds.phase == WorldSwitcher.Phase.IDLE && (job == null || !job.direct);
    }

    @Override
    public void close()
    {
        if (this.shouldCloseOnEsc()) this.client.setScreen(this.parent);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers)
    {
        if (keyCode == GLFW.GLFW_KEY_SPACE && this.getFocused() == this.list && this.list.getSelectedOrNull() != null)
        {
            this.list.getSelectedOrNull().toggle();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    static void bar(DrawContext context, int x, int y, int width, int progress)
    {
        context.fill(x, y, x + width, y + 2, 0xFF263439);
        context.fill(x, y, x + width * progress / 100, y + 2, 0xFF69DBB0);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta)
    {
        this.renderBackground(context);
        this.line(context, this.title, 8, 0xFFFFFF);
        if (this.client.getServer() != null)
            this.line(context, text("summary", WorldProtection.id(this.client.getServer()), this.worlds.readyCount(),
                this.worlds.pendingCount()), 23, 0xC4D9DC);
        super.render(context, mouseX, mouseY, delta);
        if (this.entries.isEmpty()) this.line(context, text(this.loading == null ? "none" : "reading"), 53, 0xAAAAAA);
        WorldJob job = this.worlds.currentJob();
        Text message = this.worlds.rememberHint();
        if (job != null)
        {
            message = text("progress", job.id, label(job), job.progress() + "%");
            bar(context, this.left, this.height - 73, this.span, job.progress());
        }
        if (this.worlds.showSaving()) message = this.worlds.savingMessage();
        this.line(context, message, this.height - 85, 0x9FE5C7);
        if (this.worlds.error != null) this.line(context, this.worlds.error, this.height - 64, 0xFF8B80);
        else this.line(context, job == null ? text("hold_hint", this.worlds.quickKey.getBoundKeyLocalizedText())
            : this.worlds.rememberHint(), this.height - 64, 0xBBBBBB);
    }

    static Text label(WorldJob job)
    {
        return text("state." + job.state.name().toLowerCase(Locale.ROOT));
    }

    static WorldIcon loadIcon(MinecraftClient client, WorldProtection.Entry entry)
    {
        WorldIcon icon = WorldIcon.forWorld(client.getTextureManager(), entry.id());
        if (entry.icon() != null)
        {
            try { icon.load(NativeImage.read(new ByteArrayInputStream(entry.icon()))); }
            catch (IOException | RuntimeException error) { WorldSwitcher.LOG.debug("Invalid world icon", error); }
        }
        return icon;
    }

    private void line(DrawContext context, Text label, int y, int color)
    {
        context.drawCenteredTextWithShadow(this.textRenderer, this.textRenderer.trimToWidth(label.getString(), this.width - 12),
            this.width / 2, y, color);
    }

    private final class Saves extends AlwaysSelectedEntryListWidget<Row>
    {
        Saves(MinecraftClient client)
        {
            super(client, WorldSwitchScreen.this.width, WorldSwitchScreen.this.height, 36, WorldSwitchScreen.this.height - 90, 39);
            this.setRenderBackground(false);
            this.setRenderHorizontalShadows(false);
        }

        void append(Row row) { this.addEntry(row); }
        @Override public int getRowWidth() { return WorldSwitchScreen.this.span; }
        @Override protected int getScrollbarPositionX() { return this.getRowRight() + 3; }
    }

    private final class Row extends AlwaysSelectedEntryListWidget.Entry<Row>
    {
        final WorldProtection.Entry entry;
        WorldIcon icon;

        Row(WorldProtection.Entry entry) { this.entry = entry; }

        @Override
        public Text getNarration()
        {
            return Text.literal(this.entry.name() + " " + this.entry.id());
        }

        void toggle()
        {
            if (this.entry.issue() == null || worlds.selections.ids().contains(this.entry.id()))
                select(this.entry.id(), true);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button)
        {
            if (button != 0) return false;
            list.setSelected(this);
            WorldJob job = worlds.jobs.get(this.entry.id());
            worlds.error = job == null ? null : job.error;
            updateButtons();
            if (mouseX >= list.getRowRight() - 27) this.toggle();
            else if (mouseX < list.getRowLeft() + 32 && job != null && job.state == WorldJob.State.READY)
                worlds.swap(client, this.entry.id());
            return true;
        }

        @Override
        public void render(DrawContext context, int index, int y, int x, int width, int height, int mouseX, int mouseY, boolean hovered, float delta)
        {
            if (this.icon == null) this.icon = loadIcon(client, this.entry);
            context.drawTexture(this.icon.getTextureId(), x, y, 0, 0, 32, 32, 32, 32);
            WorldJob job = worlds.jobs.get(this.entry.id());
            boolean ready = job != null && job.state == WorldJob.State.READY;
            int color = ready ? 0x86EBA7 : 0xA7CDD1;
            Text status = job == null ? Text.empty() : label(job);
            if (job != null && job.pending()) status = status.copy().append(" " + job.progress() + "%");
            if (this.entry.issue() != null || job != null && job.error != null)
            {
                color = 0xFF897E;
                status = this.entry.issue() == null ? label(job) : text(this.entry.issue());
            }
            int right = x + width - 32;
            int start = x + 39;
            int statusX = right - textRenderer.getWidth(status);
            String name = this.entry.name().isBlank() ? this.entry.id() : this.entry.name();
            context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(name, Math.max(0, statusX - start - 6)), start, y + 3, 0xFFFFFF);
            context.drawTextWithShadow(textRenderer, status, statusX, y + 3, color);
            WorldKey key = worlds.selections.hotkeys().get(this.entry.id());
            String hint = key == null ? "" : "[" + key.label() + "]";
            int keyX = right - textRenderer.getWidth(hint);
            context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(this.entry.id(), keyX - start - 4), start, y + 17, 0xABABAB);
            if (key != null) context.drawTextWithShadow(textRenderer, hint, keyX, y + 17, 0xFFE28E);
            if (job != null && job.pending()) bar(context, start, y + 30, right - start, job.progress());
            int check = x + width - 22;
            boolean selected = worlds.selections.ids().contains(this.entry.id());
            boolean over = hovered && mouseX >= check - 5;
            context.fill(check, y + 8, check + 16, y + 24, over ? 0xFFFFFFFF : 0xFF9E9E9E);
            context.fill(check + 1, y + 9, check + 15, y + 23, selected ? 0xFF276141 : 0xFF161616);
            if (selected) context.drawCenteredTextWithShadow(textRenderer, "✔", check + 8, y + 12, 0xA6FFBA);
            if (over) WorldSwitchScreen.this.setTooltip(worlds.rememberHint());
            else if (hovered && ready && mouseX < x + 32) WorldSwitchScreen.this.setTooltip(text("switch"));
        }
    }
}
