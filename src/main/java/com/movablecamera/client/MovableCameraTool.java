package com.movablecamera.client;

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.OverlayMath;
import mchorse.bbs_mod.api.client.editor.FilmEditorTool;
import mchorse.bbs_mod.ui.film.controller.UIFilmController;
import mchorse.bbs_mod.ui.framework.UIContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;

/**
 * Film-editor tool of the addon. Draws the 3D manipulator and camera trajectory in the world
 * pass and forwards input to the manipulator. It renders NO floating preview button: preset
 * actions live in the movable camera layer's own properties panel so the view stays clear.
 */
public class MovableCameraTool extends FilmEditorTool
{
    private final UIFilmController controller;
    private final AnchorGizmo gizmo;

    public MovableCameraTool(UIFilmController controller)
    {
        this.controller = controller;
        this.gizmo = new AnchorGizmo(controller);
        this.noCulling();
    }

    @Override
    public boolean click(UIContext context)
    {
        if (PlacementStage.isActive())
        {
            return PlacementStage.get().handleToolClick(context);
        }

        return this.gizmo.click(context);
    }

    @Override
    public boolean release(UIContext context)
    {
        if (PlacementStage.isActive())
        {
            return PlacementStage.get().handleToolRelease(context);
        }

        return this.gizmo.release(context);
    }

    @Override
    public boolean key(UIContext context)
    {
        if (PlacementStage.isActive())
        {
            return PlacementStage.get().handleToolKey(context);
        }

        if (this.gizmo.isDragging() && context.isPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE))
        {
            return this.gizmo.cancelDragRestore();
        }

        return false;
    }

    @Override
    public void updateTool(UIContext context)
    {
        if (PlacementStage.isActive())
        {
            this.gizmo.cancel();
            PlacementStage stage = PlacementStage.get();

            if (stage.filmPanel.preview != null && stage.filmPanel.preview.getViewport() != null)
            {
                stage.update(context, stage.filmPanel.preview.getViewport());
            }

            return;
        }

        this.gizmo.update(context);
    }

    @Override
    public void stopTool()
    {
        /* BBS calls stopTool() as an interaction-ended callback (notably from UIFilmController.
         * stopGizmoInteraction() on every unconsumed mouse release, and from setFlight(true)).
         * It must only end in-progress drags — never cancel the whole placement session. */
        if (PlacementStage.isActive())
        {
            PlacementStage.get().endDrags();
        }

        this.gizmo.cancelDragRestore();
        this.gizmo.cancel();
    }

    @Override
    public void renderTool(WorldRenderContext context)
    {
        if (mchorse.bbs_mod.client.BBSRendering.isIrisShadowPass())
        {
            return;
        }

        /* Editing helpers never enter the export/screenshot texture (including the pending frame). */
        if (ExportGuard.suppressesEditingOverlays())
        {
            return;
        }

        if (PlacementStage.isActive())
        {
            PlacementStage.get().renderWorld(context);

            return;
        }

        MovableCameraClip clip = this.gizmo.activeClip();

        if (clip == null)
        {
            return;
        }

        float cursor = this.controller.panel.getKeyframeCursor(0F);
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
}
