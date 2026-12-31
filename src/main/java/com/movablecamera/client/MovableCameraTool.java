package com.movablecamera.client;

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.OverlayMath;
import mchorse.bbs_mod.api.client.editor.FilmEditorTool;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.film.controller.UIFilmController;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.utils.Area;
import mchorse.bbs_mod.ui.utils.UIUtils;
import mchorse.bbs_mod.utils.colors.Colors;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;

/**
 * Film-editor tool of the addon. It owns three preview affordances for the selected movable camera
 * layer, all reusing the same clip data and coordinate math:
 * <ul>
 *   <li>a small "presets" button in the preview's top-right corner (opens the preset browser);</li>
 *   <li>the {@link AnchorGizmo}: Blender-style three-axis translate/rotate handles on the layer's
 *       root, draggable directly in the 3D preview;</li>
 *   <li>the {@link CameraTrajectory}: the layer's sampled world path with keyframe, start, end and
 *       current-camera markers.</li>
 * </ul>
 * The tool itself takes no layout space; its hooks only consume input that lands on its handles.
 */
public class MovableCameraTool extends FilmEditorTool
{
    private static final int BUTTON_WIDTH = 112;
    private static final int BUTTON_HEIGHT = 20;
    private static final int MARGIN = 8;

    private final UIFilmController controller;
    private final Area button = new Area();
    private final AnchorGizmo gizmo;

    public MovableCameraTool(UIFilmController controller)
    {
        this.controller = controller;
        this.gizmo = new AnchorGizmo(controller);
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
        /* The button is a screen-space control: test it before depth-less gizmo axes so an axis
         * passing behind the button never steals its click. */
        if (OverlayMath.buttonClickFirst(context.mouseButton, this.layoutButton() && this.button.isInside(context.mouseX, context.mouseY)))
        {
            UIUtils.playClick();
            UIOverlay.addOverlay(context, new UIPresetBrowserOverlay(this.controller.panel, MovableCameraStore.get()), 580, 0.82F);

            return true;
        }

        return this.gizmo.click(context);
    }

    @Override
    public boolean release(UIContext context)
    {
        return this.gizmo.release(context);
    }

    @Override
    public void updateTool(UIContext context)
    {
        this.gizmo.update(context);
    }

    @Override
    public void stopTool()
    {
        this.gizmo.cancel();
    }

    @Override
    public void renderTool(WorldRenderContext context)
    {
        MovableCameraClip clip = this.gizmo.activeClip();

        if (clip == null)
        {
            return;
        }

        int cursor = this.controller.panel.getCursor();
        boolean allowed = this.gizmo.overlaysAllowed();

        if (OverlayMath.showPath(allowed, clip.showPath.get()))
        {
            CameraTrajectory.render(context, this.controller.panel, clip, cursor);
        }

        if (OverlayMath.showGizmo(allowed, clip.showGizmo.get()))
        {
            this.gizmo.render(context, clip);
        }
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
