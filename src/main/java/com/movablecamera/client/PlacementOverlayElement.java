package com.movablecamera.client;

import com.movablecamera.core.PlacementMath;
import mchorse.bbs_mod.ui.film.UIFilmPreview;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.utils.Area;

/**
 * Pass-through preview layer for placement mode. All placement controls now live in the right
 * properties dock ({@link UIPlacementDockPanel}); the preview itself only shows the world,
 * preview characters, camera trajectory, Gizmo and the drag feedback drawn by the stage. This
 * element deliberately keeps no card or click-blocking area so viewport drags (including view
 * rotation) always reach the film editor tool.
 */
public class PlacementOverlayElement extends UIElement
{
    private final UIFilmPreview preview;

    public PlacementOverlayElement(UIFilmPreview preview)
    {
        this.preview = preview;
        this.culled = false;
        this.mouseEventPropagataion(mchorse.bbs_mod.ui.framework.elements.utils.EventPropagation.PASS);
        this.full(preview);
    }

    private PlacementStage activeStage()
    {
        if (!PlacementStage.isActive())
        {
            return null;
        }

        PlacementStage stage = PlacementStage.get();

        return stage.filmPanel != null && stage.filmPanel.preview == this.preview ? stage : null;
    }

    @Override
    public void render(UIContext context)
    {
        PlacementStage stage = this.activeStage();

        if (stage != null)
        {
            stage.renderGuiOverlay(context);
        }
    }

    @Override
    protected boolean subMouseScrolled(UIContext context)
    {
        PlacementStage stage = this.activeStage();

        if (stage == null)
        {
            return false;
        }

        Area viewport = stage.filmPanel.preview.getViewport();

        return viewport != null && stage.scrollZoom(context, viewport);
    }

    @Override
    protected boolean subKeyPressed(UIContext context)
    {
        PlacementStage stage = this.activeStage();

        return stage != null && stage.handleToolKey(context);
    }
}
