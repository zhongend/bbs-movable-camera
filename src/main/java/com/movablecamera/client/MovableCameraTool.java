package com.movablecamera.client;

import mchorse.bbs_mod.api.client.editor.FilmEditorTool;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.film.controller.UIFilmController;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.utils.Area;
import mchorse.bbs_mod.ui.utils.UIUtils;
import mchorse.bbs_mod.utils.colors.Colors;

/**
 * Film-editor tool that draws a small "presets" button inside the preview's top-right corner and
 * opens the preset browser (apply / capture / merge with replays) on click. The tool itself takes
 * no layout space and never consumes input outside its button rectangle.
 */
public class MovableCameraTool extends FilmEditorTool
{
    private static final int BUTTON_WIDTH = 112;
    private static final int BUTTON_HEIGHT = 20;
    private static final int MARGIN = 8;

    private final UIFilmController controller;
    private final Area button = new Area();

    public MovableCameraTool(UIFilmController controller)
    {
        this.controller = controller;
        this.noCulling();
    }

    /** Recomputes the button rectangle from the preview viewport; false while there is no room. */
    private boolean layoutButton()
    {
        UIFilmPanel panel = this.controller.panel;

        if (panel == null || panel.preview == null)
        {
            return false;
        }

        Area area = panel.preview.area;

        if (area.w < BUTTON_WIDTH + 40 || area.h < 80)
        {
            return false;
        }

        this.button.set(
            area.ex() - BUTTON_WIDTH - MARGIN,
            area.y + MARGIN,
            BUTTON_WIDTH,
            BUTTON_HEIGHT
        );

        return true;
    }

    @Override
    public boolean click(UIContext context)
    {
        if (context.mouseButton != 0 || !this.layoutButton() || !this.button.isInside(context.mouseX, context.mouseY))
        {
            return false;
        }

        UIUtils.playClick();
        UIOverlay.addOverlay(context, new UIPresetBrowserOverlay(this.controller.panel, MovableCameraStore.get()), 580, 0.82F);

        return true;
    }

    @Override
    public void render(UIContext context)
    {
        super.render(context);

        if (!this.layoutButton())
        {
            return;
        }

        boolean hover = this.button.isInside(context.mouseX, context.mouseY);
        int background = hover ? 0xE63D7EBC : 0xD02B4F73;

        context.batcher.surfaceBox(this.button.x, this.button.y, this.button.ex(), this.button.ey(), background, true, true);

        String label = context.batcher.getFont().limitToWidth(MCKeys.TOOL_BUTTON.get(), this.button.w - 8);
        int tx = this.button.x + (this.button.w - context.batcher.getFont().getWidth(label)) / 2;
        int ty = this.button.y + (this.button.h - context.batcher.getFont().getHeight()) / 2;

        context.batcher.text(label, tx, ty, Colors.WHITE, true);
    }
}
