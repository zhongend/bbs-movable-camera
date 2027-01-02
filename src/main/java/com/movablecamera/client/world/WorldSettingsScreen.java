package com.movablecamera.client.world;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;

import static com.movablecamera.client.world.WorldSwitchScreen.text;

final class WorldSettingsScreen extends Screen
{
    private final WorldSwitchScreen parent;
    private final WorldSwitcher worlds;
    private ButtonWidget binding;
    private boolean capturing;
    private Text error;

    WorldSettingsScreen(WorldSwitchScreen parent, WorldSwitcher worlds)
    {
        super(text("settings_title"));
        this.parent = parent;
        this.worlds = worlds;
    }

    private Text automatic()
    {
        return text(this.worlds.selections.automatic() ? "automatic_on" : "automatic_off");
    }

    private Text keyLabel()
    {
        return this.capturing ? text("choose_key") : text("binding", this.worlds.quickKey.getBoundKeyLocalizedText());
    }

    private Text voxyLabel()
    {
        return text(this.worlds.selections.autoVoxy() ? "voxy_auto" : "voxy_manual");
    }

    private int top()
    {
        return this.height / 2 - (VoxyHandoff.supported() ? 84 : 65);
    }

    @Override
    protected void init()
    {
        int width = Math.min(260, this.width - 24);
        int left = (this.width - width) / 2;
        int top = this.top();
        this.addDrawableChild(ButtonWidget.builder(this.automatic(), button ->
        {
            this.capturing = false;
            this.binding.setMessage(this.keyLabel());
            try
            {
                this.worlds.selections.setAutomatic(!this.worlds.selections.automatic());
                button.setMessage(this.automatic());
                this.error = null;
            }
            catch (IOException failure)
            {
                this.error = text("preferences");
                WorldSwitcher.LOG.warn("Cannot save preload settings", failure);
            }
        }).dimensions(left, top, width, 20).build());
        this.binding = this.addDrawableChild(ButtonWidget.builder(this.keyLabel(), button ->
        {
            this.capturing = !this.capturing;
            this.error = null;
            button.setMessage(this.keyLabel());
        }).dimensions(left, top + 43, width, 20).build());
        this.addDrawableChild(ButtonWidget.builder(text("keys"), b ->
        {
            this.capturing = false;
            this.client.setScreen(new WorldKeysScreen(this, this.worlds, this.parent.savedWorlds()));
        }).dimensions(left, top + 85, width, 20).build());
        int next = top + 109;
        if (VoxyHandoff.supported())
        {
            this.addDrawableChild(ButtonWidget.builder(this.voxyLabel(), button ->
            {
                this.capturing = false;
                this.binding.setMessage(this.keyLabel());
                try
                {
                    this.worlds.selections.setAutoVoxy(!this.worlds.selections.autoVoxy());
                    button.setMessage(this.voxyLabel());
                    this.error = null;
                }
                catch (IOException failure)
                {
                    this.error = text("preferences");
                    WorldSwitcher.LOG.warn("Cannot save distant terrain setting", failure);
                }
            }).dimensions(left, next, width, 20).tooltip(Tooltip.of(text("voxy_auto_hint"))).build());
            next += 24;
            if (VoxyHandoff.deferred(this.client))
            {
                this.addDrawableChild(VoxyHandoff.restoreButton(this.client, this.worlds, left, next, width));
                next += 24;
            }
        }
        this.addDrawableChild(ButtonWidget.builder(text("options"), b ->
            this.client.setScreen(new WorldOptionsScreen(this, this.worlds)))
            .dimensions(left, next + 3, width - 72, 20).build());
        this.addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, button -> this.close())
            .dimensions(left + width - 68, next + 3, 68, 20).build());
    }

    @Override
    public boolean keyPressed(int code, int scan, int modifiers)
    {
        if (!this.capturing) return super.keyPressed(code, scan, modifiers);
        if (code != GLFW.GLFW_KEY_ESCAPE)
        {
            for (var entry : this.worlds.selections.hotkeys().entrySet())
            {
                if (entry.getValue().isPlain() && entry.getValue().code() == code)
                {
                    this.error = text("key_taken", entry.getKey());
                    return true;
                }
            }
            for (KeyBinding key : this.client.options.allKeys)
            {
                if (key != this.worlds.quickKey && key.matchesKey(code, scan))
                {
                    this.error = text("conflict", Text.translatable(key.getTranslationKey()));
                    return true;
                }
            }
            this.client.options.setKeyCode(this.worlds.quickKey, InputUtil.fromKeyCode(code, scan));
            KeyBinding.updateKeysByCode();
        }
        this.error = null;
        this.capturing = false;
        this.binding.setMessage(this.keyLabel());
        return true;
    }

    @Override
    public void close()
    {
        this.client.setScreen(this.parent);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta)
    {
        this.renderBackground(context);
        int center = this.width / 2;
        int top = this.top();
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, center, top - 24, 0xFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer, text("automatic_hint"), center, top + 25, 0xBDBDBD);
        Text hint = this.error != null ? this.error : text(this.capturing ? "cancel_key" : "binding_hint");
        context.drawCenteredTextWithShadow(this.textRenderer, hint, center, top + 69, this.error != null ? 0xFF8B80 : 0xBDBDBD);
        super.render(context, mouseX, mouseY, delta);
    }
}
