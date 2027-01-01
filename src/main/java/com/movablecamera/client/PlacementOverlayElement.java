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
 * {@code RegisterPreviewOverlaysEvent}). The root element stays visible and full-viewport so its
 * {@code render} is never skipped; only the child card is shown/enabled while a placement task is
 * active on this preview, so normal editing is unaffected when it is not. Layout comes from the
 * pure {@link PlacementMath.HudLayout}, shared by drawing and hit-testing.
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
    private final UIElement xyzRow;
    private final UIElement quickRow;
    private final UIElement viewRow;
    private final UIButton playPauseButton;
    private final UIButton closeSmall;
    private final UIButton collapseButton;
    private final UIButton confirm;
    private final UIButton cancel;
    private final UIButton topView;
    private final UIButton pageButton;

    private boolean syncingPads;
    private Vec3 lastSyncedPlacement;
    private int lastLayoutKey = Integer.MIN_VALUE;
    private PlacementStage lastStage;

    public PlacementOverlayElement(UIFilmPreview preview)
    {
        this.preview = preview;

        /* Root covers the preview and is never hidden: its render() toggles the card child. */
        this.culled = false;
        this.full(preview);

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
        this.infoLabel = UI.label(IKey.EMPTY, 14, 0xb8c8d4).labelAnchor(0F, 0.5F);

        this.closeSmall = new UIButton(PresetUi.key("✕"), (b) -> PlacementStage.cancelCurrent(true));
        this.closeSmall.tooltip(MCKeys.PLACE_CANCEL_BTN);

        this.collapseButton = new UIButton(PresetUi.key("▾"), (b) ->
        {
            PlacementStage s = this.activeStage();

            if (s != null)
            {
                if (s.hudState == PlacementMath.HudLayout.STATE_COLLAPSED)
                {
                    s.hudState = PlacementMath.HudLayout.STATE_EXPANDED;
                }
                else
                {
                    s.hudState = PlacementMath.HudLayout.STATE_COLLAPSED;
                }

                s.hudLayout = null;
                this.lastLayoutKey = Integer.MIN_VALUE;
            }
        });
        this.collapseButton.tooltip(MCKeys.PLACE_COLLAPSE_BTN);

        this.pageButton = new UIButton(PresetUi.key("1/3"), (b) ->
        {
            PlacementStage s = this.activeStage();

            if (s != null)
            {
                s.hudPage = ((s.hudPage % 3) + 3 + 1) % 3;
                s.hudLayout = null;
                this.lastLayoutKey = Integer.MIN_VALUE;
            }
        });
        this.pageButton.tooltip(MCKeys.PLACE_PAGE_TIP);

        this.padX = trackpad(0);
        this.padY = trackpad(1);
        this.padZ = trackpad(2);
        this.xyzRow = UI.row(4, 0, 20, this.padX, this.padY, this.padZ);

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

        this.quickRow = UI.row(4, 0, 20, fromPlayer, ahead, ground, reset);

        this.topView = new UIButton(MCKeys.PLACE_TOP_VIEW_BTN, (b) ->
        {
            PlacementStage s = this.activeStage();
            if (s != null) s.toggleTopDown();
        });
        this.topView.tooltip(MCKeys.PLACE_TOP_VIEW_TIP);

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

        this.viewRow = UI.row(4, 0, 20, this.topView, centerView, this.playPauseButton, fitView);

        this.confirm = new UIButton(MCKeys.PLACE_CONFIRM_BTN, (b) ->
        {
            PlacementStage s = this.activeStage();
            if (s != null) s.confirm(false);
        });
        this.confirm.color(0x2f7d4f, 0x3c9963);
        this.confirm.tooltip(MCKeys.PLACE_CONFIRM_TIP);

        this.cancel = new UIButton(MCKeys.PLACE_CANCEL_BTN, (b) -> PlacementStage.cancelCurrent(true));
        this.cancel.color(0x6e2d2d, 0x8a3a3a);

        this.card.add(this.titleLabel, this.closeSmall, this.collapseButton, this.pageButton, this.infoLabel, this.xyzRow,
            this.quickRow, this.viewRow, this.confirm, this.cancel);
        this.add(this.card);

        this.card.setVisible(false);
        this.card.setEnabled(false);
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

        return stage.filmPanel != null && stage.filmPanel.preview == this.preview ? stage : null;
    }

    private void place(UIElement element, int[] rect, PlacementMath.HudLayout layout)
    {
        element.relative(this.card);
        element.x(rect[0] - layout.x).y(rect[1] - layout.y).w(rect[2]).h(rect[3]);
    }

    private void applyLayout(PlacementStage stage, PlacementMath.HudLayout layout)
    {
        this.card.x(layout.x).y(layout.y).w(layout.w).h(layout.h);

        place(this.titleLabel, layout.titleRect, layout);
        place(this.infoLabel, layout.infoRect, layout);
        place(this.closeSmall, layout.closeRect, layout);
        place(this.collapseButton, layout.expandRect, layout);
        place(this.pageButton, layout.pageRect, layout);
        place(this.confirm, layout.confirmRect, layout);
        place(this.cancel, layout.cancelRect, layout);
        place(this.xyzRow, layout.xyzRect, layout);
        place(this.quickRow, layout.quickRect, layout);
        place(this.viewRow, layout.viewRect, layout);

        this.titleLabel.setVisible(layout.titleRect[2] > 0);
        this.infoLabel.setVisible(layout.showInfo && layout.infoRect[2] > 0);
        this.pageButton.setVisible(layout.pageRect[2] > 0 && layout.pageRect[3] > 0);
        this.pageButton.setEnabled(layout.pageRect[2] > 0 && layout.pageRect[3] > 0);
        this.pageButton.label = PresetUi.key((layout.page + 1) + "/3");

        this.xyzRow.setVisible(layout.showXyz);
        this.xyRowEnabled(this.xyzRow, layout.showXyz);
        this.quickRow.setVisible(layout.showQuick);
        this.quickRow.setEnabled(layout.showQuick);
        this.viewRow.setVisible(layout.showView);
        this.viewRow.setEnabled(layout.showView);
        this.topView.setEnabled(layout.showView);
        this.playPauseButton.setEnabled(layout.showView);

        boolean mini = layout.mode == PlacementMath.HudLayout.MODE_MINI;
        boolean compactLabels = mini || layout.mode == PlacementMath.HudLayout.MODE_PAGED || layout.w < 280;

        this.collapseButton.label = PresetUi.key(mini ? "▴" : "▾");
        this.collapseButton.tooltip(mini ? MCKeys.PLACE_EXPAND_BTN : MCKeys.PLACE_COLLAPSE_BTN);
        this.confirm.label = compactLabels ? MCKeys.PLACE_CONFIRM_SHORT : MCKeys.PLACE_CONFIRM_BTN;
        this.cancel.label = compactLabels ? MCKeys.PLACE_CANCEL_SHORT : MCKeys.PLACE_CANCEL_BTN;

        this.card.resize();
    }

    private void xyRowEnabled(UIElement row, boolean enabled)
    {
        row.setEnabled(enabled);
    }

    private void layoutCard(PlacementStage stage)
    {
        Area viewport = stage.filmPanel.preview.getViewport();

        if (viewport == null || viewport.w <= 0 || viewport.h <= 0)
        {
            return;
        }

        PlacementMath.HudLayout layout = stage.resolveHudLayout(viewport);
        int key = ((layout.mode * 31 + layout.x) * 31 * 31
            + (layout.y * 131 + layout.w) * 131 + layout.h * 3 + layout.page) * 7 + layout.pagedRow;

        if (key != this.lastLayoutKey || this.lastStage != stage)
        {
            this.lastLayoutKey = key;
            this.lastStage = stage;
            this.applyLayout(stage, layout);
        }

        stage.hudLayout = layout;
        stage.hudCard = this.card;
    }

    @Override
    public void resize()
    {
        super.resize();

        PlacementStage stage = this.activeStage();

        if (stage != null)
        {
            this.lastLayoutKey = Integer.MIN_VALUE;
            this.layoutCard(stage);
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
        PlacementStage stage = this.activeStage();

        if (stage == null)
        {
            /* Inactive: nothing is drawn or intercepted; normal Gizmo labels/hints still draw. */
            this.card.setVisible(false);
            this.card.setEnabled(false);
            this.lastStage = null;
            AnchorGizmo.renderGuiOverlay(context, this.preview);
            return;
        }

        this.card.setEnabled(true);
        this.card.setVisible(true);
        this.layoutCard(stage);
        this.syncTrackpads(stage);
        this.playPauseButton.label = PresetUi.key((stage.previewPlaying ? MCKeys.PLACE_PAUSE_PREVIEW : MCKeys.PLACE_PLAY_PREVIEW).get());
        this.topView.label = PresetUi.key((stage.isTopDown() ? MCKeys.PLACE_TOP_VIEW_BTN : MCKeys.PLACE_TOP_VIEW_BTN).get());

        this.titleLabel.label = PresetUi.key(MCKeys.PLACE_CARD_TITLE.get().replace("%s", stage.entry.name));
        this.infoLabel.label = PresetUi.key(String.format(
            Locale.ROOT,
            MCKeys.PLACE_CARD_INFO_FMT.get(),
            stage.previewFilm.replays.getList().size(),
            stage.previewFilm.camera.get().size(),
            stage.baseTick
        ));

        super.render(context);
        stage.renderGuiOverlay(context);
    }

    /* Clicks, release and keys are routed through MovableCameraTool's FilmEditorTool hooks, which
     * run before BBS's actor pickers. Wheel reaches this preview layer natively. */

    @Override
    protected boolean subMouseScrolled(UIContext context)
    {
        PlacementStage stage = this.activeStage();

        if (stage == null)
        {
            return false;
        }

        if (this.card.isVisible() && this.card.area.isInside(context))
        {
            if (stage.hudLayout != null && stage.hudLayout.mode == PlacementMath.HudLayout.MODE_PAGED && context.mouseWheel != 0D)
            {
                int step = context.mouseWheel > 0D ? -1 : 1;
                stage.hudPage = ((stage.hudPage + step) % 3 + 3) % 3;
                stage.hudLayout = null;
                this.lastLayoutKey = Integer.MIN_VALUE;
            }

            return true;
        }

        return stage.scrollZoom(context, stage.filmPanel.preview.getViewport());
    }

    @Override
    protected boolean subKeyPressed(UIContext context)
    {
        PlacementStage stage = this.activeStage();

        if (stage == null)
        {
            return false;
        }

        /* Single shared handler with the tool hook; PlacementInputGuard prevents any double confirm. */
        return stage.handleToolKey(context);
    }
}
