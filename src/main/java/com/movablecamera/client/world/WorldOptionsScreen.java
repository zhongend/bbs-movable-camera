package com.movablecamera.client.world;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;

import java.io.IOException;
import static com.movablecamera.client.world.WorldSwitchScreen.text;

final class WorldOptionsScreen extends Screen
{
    private final Screen parent;
    private final WorldSwitcher worlds;
    private int page;
    private boolean error;

    WorldOptionsScreen(Screen parent, WorldSwitcher worlds)
    {
        super(text("options"));
        this.parent = parent;
        this.worlds = worlds;
    }

    @Override protected void init()
    {
        int width = Math.min(286, this.width - 16);
        int x = (this.width - width) / 2;
        int rows = Math.max(1, (this.height - 80) / 23);
        var options = WorldOption.values();
        int pages = (options.length + rows - 1) / rows;
        page = Math.min(page, pages - 1);
        for (int i = 0; i < rows && page * rows + i < options.length; i++)
        {
            WorldOption option = options[page * rows + i];
            addDrawableChild(ButtonWidget.builder(worlds.optionLabel(option), b ->
            {
                try
                {
                    worlds.cycle(option);
                    b.setMessage(worlds.optionLabel(option));
                    error = false;
                }
                catch (IOException ex) { error = true; }
            }).dimensions(x, 30 + i * 23, width, 20).build());
        }
        int y = this.height - 27;
        addDrawableChild(ButtonWidget.builder(Text.literal("◀"), b -> { page--; clearAndInit(); })
            .dimensions(x, y, 45, 20).build()).active = page > 0;
        addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE.copy().append("  " + (page + 1) + "/" + pages), b -> close())
            .dimensions(x + 49, y, width - 98, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("▶"), b -> { page++; clearAndInit(); })
            .dimensions(x + width - 45, y, 45, 20).build()).active = page + 1 < pages;
    }

    @Override public void close() { client.setScreen(parent); }

    @Override public void render(DrawContext context, int mx, int my, float delta)
    {
        renderBackground(context);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 11, 0xFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer, text(error ? "preferences" : "options_hint"),
            width / 2, height - 42, error ? 0xFF8B80 : 0xBDBDBD);
        super.render(context, mx, my, delta);
    }
}
