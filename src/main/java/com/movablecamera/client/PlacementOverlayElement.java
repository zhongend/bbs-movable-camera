package com.movablecamera.client;

import com.movablecamera.core.PlacementMath;
import com.movablecamera.core.Vec3;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.film.UIFilmPreview;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.Area;
import mchorse.bbs_mod.ui.utils.UI;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/**
 * Non-modal placement HUD layer on top of the film preview viewport (registered via BBS's official
 * {@code RegisterPreviewOverlaysEvent}). Renders nothing and consumes nothing when no placement
 * stage is active on its owning preview, so normal editing is unaffected.
 */
public class PlacementOverlayElement extends UIElement
{
    private final UIFilmPreview preview;

    private final UIElement card;
    private final UILabel titleLabel;
    private final UILabel infoLabel;
    private final UITrackpad padX;
    private final UITrackpad padY;
    private final UITrackpad padZ;
    private final UIButton playPauseButton;

    private boolean syncingPads;
    private Vec3 lastSyncedPlacement;

    public PlacementOverlayElement(UIFilmPreview preview)
    {
        this.preview = preview;

        this.card = new UIElement()
        {
            @Override
            public void render(UIContext context)
            {
                context.batcher.box(this.area.x, this.area.y, this.area.ex(), this.area.ey(), 0xE418222E);
                context.batcher.box(this.area.x, this.area.y, this.area.ex(), this.area.y + 2, 0xFF4CC3FF);
                super.render(context);
            }
        };

        this.titleLabel = UI.label(IKey.EMPTY, 16, 0x8fdcff).labelAnchor(0F, 0.5F);
        this.titleLabel.relative(this.card).x(10).y(9).w(1F, -44).h(16);

        UIButton closeSmall = new UIButton(PresetUi.key("✕"), (b) -> PlacementStage.cancelCurrent(true));
        closeSmall.tooltip(MCKeys.PLACE_CANCEL_BTN);
        closeSmall.relative(this.card).x(1F, -28).y(4).w(22).h(18);

        this.infoLabel = UI.label(IKey.EMPTY, 14, 0xb8c8d4).labelAnchor(0F, 0.5F);
        this.infoLabel.relative(this.card).x(10).y(31).w(1F, -20).h(13);

        this.padX = trackpad(0);
        this.padY = trackpad(1);
        this.padZ = trackpad(2);
        UIElement xyzRow = UI.row(4, 0, 20, this.padX, this.padY, this.padZ);

        xyzRow.relative(this.card).x(10).y(45).w(1F, -20).h(20);

        UIButton fromPlayer = new UIButton(MCKeys.BROWSE_PLACE_PLAYER, (b) ->
        {
            PlacementStage s = this.activeStage();
            if (s != null) s.placeFromPlayer();
        });
        UIButton ahead = new UIButton(MCKeys.BROWSE_PLACE_AHEAD, (b) ->
        {
            PlacementStage s = this.activeStage();
            if (s != null) s.placeAheadOfView();
        });
        ahead.tooltip(MCKeys.BROWSE_PLACE_AHEAD_TIP);

        UIButton ground = new UIButton(MCKeys.PLACE_GROUND_BTN, (b) ->
        {
            PlacementStage s = this.activeStage();
            if (s != null) s.snapPlacementToGround();
        });
        ground.tooltip(MCKeys.PLACE_GROUND_TIP);

        UIButton reset = new UIButton(MCKeys.PLACE_RESET_BTN, (b) ->
        {
            PlacementStage s = this.activeStage();
            if (s != null) s.resetPlacement();
        });

        UIElement quickRow = UI.row(4, 0, 20, fromPlayer, ahead, ground, reset);

        quickRow.relative(this.card).x(10).y(69).w(1F, -20).h(20);

        UIButton topView = new UIButton(MCKeys.PLACE_TOP_VIEW_BTN, (b) ->
        {
            PlacementStage s = this.activeStage();
            if (s != null) s.toggleTopDown();
        });
        topView.tooltip(MCKeys.PLACE_TOP_VIEW_TIP);

        UIButton centerView = new UIButton(MCKeys.PLACE_CENTER_VIEW_BTN, (b) ->
        {
            PlacementStage s = this.activeStage();
            if (s != null) s.centerViewOnGroup();
        });

        this.playPauseButton = new UIButton(MCKeys.PLACE_PAUSE_PREVIEW, (b) ->
        {
            PlacementStage s = this.activeStage();
            if (s != null) s.previewPlaying = !s.previewPlaying;
        });

        UIButton fitView = new UIButton(MCKeys.PLACE_FIT_VIEW_BTN, (b) ->
        {
            PlacementStage s = this.activeStage();
            if (s != null) s.fitView();
        });

        UIElement viewRow = UI.row(4, 0, 20, topView, centerView, this.playPauseButton, fitView);

        viewRow.relative(this.card).x(10).y(93).w(1F, -20).h(20);

        UIButton confirm = new UIButton(MCKeys.PLACE_CONFIRM_BTN, (b) ->
        {
            PlacementStage s = this.activeStage();
            if (s != null) s.confirm(false);
        });

        confirm.color(0x2f7d4f, 0x3c9963);
        confirm.tooltip(MCKeys.PLACE_CONFIRM_TIP);
        confirm.relative(this.card).x(10).y(117).w(0.64F, -12).h(25);

        UIButton cancel = new UIButton(MCKeys.PLACE_CANCEL_BTN, (b) -> PlacementStage.cancelCurrent(true));
        cancel.color(0x6e2d2d, 0x8a3a3a);
        cancel.relative(this.card).x(0.64F, 2).y(117).w(0.36F, -12).h(25);

        this.card.add(this.titleLabel, closeSmall, this.infoLabel, xyzRow, quickRow, viewRow, confirm, cancel);
        this.add(this.card);
        this.setVisible(false);
    }

    private UITrackpad trackpad(int axis)
    {
        IKey label = PresetUi.key(axis == 0 ? "X" : axis == 1 ? "Y" : "Z");
        UITrackpad trackpad = new UITrackpad((v) ->
        {
            if (this.syncingPads)
            {
                return;
            }

            PlacementStage stage = this.activeStage();

            if (stage != null)
            {
                double x = axis == 0 ? v : stage.placement.x;
                double y = axis == 1 ? v : stage.placement.y;
                double z = axis == 2 ? v : stage.placement.z;

                stage.setPlacement(x, y, z);
                this.lastSyncedPlacement = stage.placement;
            }
        }).forcedLabel(label);

        return trackpad;
    }

    private PlacementStage activeStage()
    {
        if (!PlacementStage.isActive())
        {
            return null;
        }

        PlacementStage stage = PlacementStage.get();

        return this.getParent() == stage.filmPanel.preview ? stage : null;
    }

    private void layoutCard(PlacementStage stage)
    {
        Area viewport = stage.filmPanel.preview.getViewport();
        int[] rect = PlacementMath.hudRect(viewport.x, viewport.y, viewport.w, viewport.h);

        this.card.area.setPos(rect[0], rect[1]);
        this.card.area.setSize(rect[2], rect[3]);
        this.card.resize();
        stage.hudCard = this.card;
    }

    @Override
    public void resize()
    {
        super.resize();

        PlacementStage stage = activeStage();

        if (stage != null)
        {
            layoutCard(stage);
        }
    }


    private void syncTrackpads(PlacementStage stage)
    {
        if (this.lastSyncedPlacement != null && this.lastSyncedPlacement.equals(stage.placement))
        {
            return;
        }

        this.syncingPads = true;
        this.padX.setValue(stage.placement.x);
        this.padY.setValue(stage.placement.y);
        this.padZ.setValue(stage.placement.z);
        this.syncingPads = false;
        this.lastSyncedPlacement = stage.placement;
    }

    @Override
    public void render(UIContext context)
    {
        PlacementStage stage = activeStage();

        /* Root stays visible so render is always called; toggling child visibility+enabled keeps
         * inactive children from both drawing and receiving clicks via childrenMouseClicked. */
        this.card.setEnabled(stage != null);
        this.card.setVisible(stage != null);

        if (stage == null)
        {
            return;
        }

        layoutCard(stage);
        syncTrackpads(stage);
        this.playPauseButton.label = IKey.constant((stage.previewPlaying ? MCKeys.PLACE_PAUSE_PREVIEW : MCKeys.PLACE_PLAY_PREVIEW).get());

        this.titleLabel.label = PresetUi.key(MCKeys.PLACE_CARD_TITLE.get().replace("%s", stage.entry.name));
        this.infoLabel.label = PresetUi.key(String.format(
            Locale.ROOT,
            MCKeys.PLACE_CARD_INFO_FMT.get(),
            stage.previewFilm.replays.getList().size(),
            stage.previewFilm.camera.get().size(),
            stage.baseTick
        ));

        super.render(context);
    }

    /* Clicks, release and ESC are routed through MovableCameraTool's FilmEditorTool hooks,
     * which run before BBS's actor pickers. Wheel reaches this preview layer natively. */

    @Override
    protected boolean subMouseScrolled(UIContext context)
    {
        PlacementStage stage = activeStage();

        if (stage == null)
        {
            return false;
        }

        if (this.card.area.isInside(context))
        {
            return true;
        }

        return stage.scrollZoom(context, stage.filmPanel.preview.getViewport());
    }

    @Override
    protected boolean subKeyPressed(UIContext context)
    {
        PlacementStage stage = activeStage();

        if (stage == null)
        {
            return false;
        }

        if (context.isPressed(GLFW.GLFW_KEY_ENTER) || context.isPressed(GLFW.GLFW_KEY_KP_ENTER))
        {
            stage.confirm(false);

            return true;
        }

        return false;
    }
}
