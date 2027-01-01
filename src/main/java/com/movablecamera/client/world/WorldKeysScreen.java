package com.movablecamera.client.world;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.ControlsListWidget;
import net.minecraft.client.gui.screen.option.KeybindsScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static com.movablecamera.client.world.WorldSwitchScreen.text;

/** The vanilla controls screen, with a private set of rows backed by worlds.json. */
public final class WorldKeysScreen extends KeybindsScreen
{
    private final WorldSelections selections;
    private final CompletableFuture<List<WorldProtection.Entry>> saves;
    private ControlsListWidget list;
    private Binding[] bindings = new Binding[0];
    private boolean waiting;
    private int held;
    private Text error;

    WorldKeysScreen(Screen parent, WorldSwitcher worlds, CompletableFuture<List<WorldProtection.Entry>> saves)
    {
        super(parent, MinecraftClient.getInstance().options);
        this.selections = worlds.selections;
        this.saves = saves;
    }

    @Override
    protected void init()
    {
        this.selectedKeyBinding = null;
        this.held = 0;
        this.waiting = !this.saves.isDone();
        if (!this.waiting)
        {
            Map<String, Binding> rows = new LinkedHashMap<>();
            var current = this.client.getServer();
            if (current != null)
            {
                String id = WorldProtection.id(current);
                String name = current.getSaveProperties().getLevelName();
                rows.put(id, new Binding(id, name, true, false));
            }
            if (this.saves.isCompletedExceptionally()) this.error = text("io");
            else for (var save : this.saves.join())
                rows.putIfAbsent(save.id(), new Binding(save.id(), save.name(), false, false));
            // A renamed or removed save can still have a shortcut. Allow clearing it, never guess a new target.
            for (String id : this.selections.hotkeys().keySet())
                rows.computeIfAbsent(id, key -> new Binding(key, key, false, true));
            this.bindings = rows.values().toArray(Binding[]::new);
        }
        super.init();
    }

    @Override
    public void tick()
    {
        super.tick();
        if (this.waiting && this.saves.isDone()) this.clearAndInit();
    }

    public KeyBinding[] bindings()
    {
        return this.bindings;
    }

    public KeyBinding[] attach(ControlsListWidget list)
    {
        this.list = list;
        return this.bindings;
    }

    boolean listening()
    {
        return this.selectedKeyBinding instanceof Binding;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button)
    {
        this.error = null;
        if (!this.listening()) return super.mouseClicked(x, y, button);
        // A second click cancels keyboard capture. Do not let vanilla assign a mouse button.
        this.finishCapture();
        return true;
    }

    @Override
    public boolean keyPressed(int code, int scan, int modifiers)
    {
        if (!(this.selectedKeyBinding instanceof Binding binding)) return super.keyPressed(code, scan, modifiers);
        this.error = null;
        if (WorldKey.isModifier(code))
        {
            this.held = modifiers;
            this.list.updateChildren();
            return true;
        }
        if (code == GLFW.GLFW_KEY_ESCAPE || code == GLFW.GLFW_KEY_BACKSPACE || code == GLFW.GLFW_KEY_DELETE)
            binding.save(null);
        else
        {
            WorldKey key = WorldKey.fromEvent(code, modifiers);
            if (binding.missing) this.error = text("key_missing");
            else if (key == null) this.error = text("key_reserved");
            else
            {
                String other = this.selections.conflict(binding.id, key);
                Text control = key.conflict(this.gameOptions.allKeys, scan);
                if (other != null) this.error = text("key_taken", other);
                else if (control != null) this.error = text("conflict", control);
                else binding.save(key);
            }
        }
        if (this.error == null) this.finishCapture();
        return true;
    }

    @Override
    public boolean keyReleased(int code, int scan, int modifiers)
    {
        if (this.listening() && WorldKey.isModifier(code))
        {
            this.held = modifiers;
            this.list.updateChildren();
            return true;
        }
        return super.keyReleased(code, scan, modifiers);
    }

    private void finishCapture()
    {
        this.selectedKeyBinding = null;
        this.lastKeyCodeUpdateTime = Util.getMeasuringTimeMs();
        this.held = 0;
        this.list.updateChildren();
    }

    public void resetBindings()
    {
        this.error = null;
        try { this.selections.resetBindings(); }
        catch (IOException failure) { this.saveFailed(failure); }
        this.finishCapture();
    }

    private void saveFailed(IOException failure)
    {
        this.error = text("preferences");
        WorldSwitcher.LOG.warn("Cannot save world shortcuts", failure);
    }

    @Override
    public void removed()
    {
        // GameOptionsScreen would write options.txt. These rows have their own atomic store.
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta)
    {
        super.render(context, mouseX, mouseY, delta);
        if (this.waiting)
            context.drawCenteredTextWithShadow(this.textRenderer, text("reading"), this.width / 2, 36, 0xAAAAAA);
        if (this.error != null) this.setTooltip(this.error.copy().formatted(Formatting.RED));
    }

    /** Presentation adapter only. Never registered as a gameplay key or stored in options.txt. */
    public final class Binding extends KeyBinding
    {
        private final String id;
        private final String label;
        private final boolean missing;
        private final Text description;

        private Binding(String id, String name, boolean current, boolean missing)
        {
            super("key.movablecamera.world_slot", GLFW.GLFW_KEY_UNKNOWN, MISC_CATEGORY);
            this.id = id;
            this.missing = missing;
            String title = name.isBlank() ? id : name;
            String full = title.equals(id) ? title : title + " (" + id + ")";
            if (current) full = text("current", full).getString();
            this.description = Text.literal(full);
            int width = Math.min(150, WorldKeysScreen.this.width / 2 - 24);
            this.label = textRenderer.getWidth(full) <= width ? full : textRenderer.trimToWidth(full, width - 9) + "…";
        }

        private WorldKey key()
        {
            return selections.hotkeys().get(this.id);
        }

        private void save(WorldKey key)
        {
            try { selections.bind(this.id, key); }
            catch (IOException failure) { saveFailed(failure); }
        }

        public Text description()
        {
            return this.description;
        }

        @Override public String getCategory() { return "movablecamera.worlds." + (this.missing ? "key_missing" : "keys_hint"); }
        @Override public String getTranslationKey() { return this.label; }
        @Override public int compareTo(KeyBinding other) { return 0; } // Stable sort keeps current and ready worlds first.
        @Override public boolean isUnbound() { return this.key() == null; }
        @Override public boolean isDefault() { return this.isUnbound(); }

        @Override
        public boolean equals(KeyBinding other)
        {
            WorldKey key = this.key();
            return key != null && key.conflictsWith(other, 0);
        }

        @Override
        public Text getBoundKeyLocalizedText()
        {
            if (selectedKeyBinding == this && held != 0) return Text.literal(WorldKey.prefix(held) + "…");
            WorldKey key = this.key();
            return key == null ? InputUtil.UNKNOWN_KEY.getLocalizedText() : Text.literal(key.label());
        }

        @Override
        public void setBoundKey(InputUtil.Key key)
        {
            if (InputUtil.UNKNOWN_KEY.equals(key)) this.save(null);
        }
    }
}
