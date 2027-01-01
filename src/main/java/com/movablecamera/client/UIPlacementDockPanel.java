package com.movablecamera.client;

import com.movablecamera.core.Vec3;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.UIBaseMenu;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.utils.EventPropagation;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.ScrollDirection;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.ui.utils.UIConstants;

/**
 * Right-dock placement panel shown while a preset placement session is active. It occupies the
 * film editor's properties dock (editArea inside UIDockLayout) so placement is reachable even
 * when no camera layer is selected, including sessions started from the settings preset library.
 * Cancel/confirm teardown restores the layout and properties panel that were there before.
 *
 * <p>All controls live inside a vertical {@link UIScrollView} so a short properties dock still lets
 * the user reach Confirm and Cancel. Mouse events only block propagation inside this panel's area
 * ({@link EventPropagation#BLOCK_INSIDE}); keyboard propagation stays PASS so Esc/Enter still reach
 * the film controller's placement tool hooks.</p>
 */
public class UIPlacementDockPanel extends UIElement
{
    private final UIFilmPanel filmPanel;
    private final UIScrollView scroll;
    private final UILabel header;
    private final UILabel nameLabel;
    private final UILabel coordsLabel;
    private final UITrackpad padX;
    private final UITrackpad padY;
    private final UITrackpad padZ;
    private final UIButton playPause;
    private final UIButton confirm;
    private final UIButton cancel;
    private boolean syncing;
    private Vec3 lastPlacement = new Vec3(0D, 0D, 0D);

    public UIPlacementDockPanel(UIFilmPanel filmPanel)
    {
        this.filmPanel = filmPanel;

        this.culled = false;
        this.mouseEventPropagataion(EventPropagation.BLOCK_INSIDE);

        this.scroll = new UIScrollView(ScrollDirection.VERTICAL);
        this.scroll.full(this).column(UIConstants.MARGIN).scroll().vertical().stretch().padding(UIConstants.SCROLL_PADDING);

        this.header = UI.label(PresetUi.key(MCKeys.DOCK_PLACEMENT_TITLE.get()), 16, 0x8fd3ff).labelAnchor(0F, 0.5F);
        this.header.h(20);
        this.nameLabel = UI.label(IKey.EMPTY, 14, 0xe6eef5).labelAnchor(0F, 0.5F);
        this.nameLabel.h(18);

        this.coordsLabel = UI.label(PresetUi.key(MCKeys.PLACE_XYZ_LABEL.get()), 13, 0xb8c8d4).labelAnchor(0F, 0.5F);
        this.coordsLabel.h(16);

        this.padX = this.trackpad("X", 0);
        this.padY = this.trackpad("Y", 1);
        this.padZ = this.trackpad("Z", 2);
        UIElement xyz = UI.row(4, 0, 20, this.padX, this.padY, this.padZ);

        UIButton fromPlayer = new UIButton(MCKeys.BROWSE_PLACE_PLAYER, (b) -> this.withStage(PlacementStage::placeFromPlayer));
        UIButton ahead = new UIButton(MCKeys.BROWSE_PLACE_AHEAD, (b) -> this.withStage(PlacementStage::placeAheadOfView));
        UIElement quickRow = UI.row(4, 0, 20, fromPlayer, ahead);

        UIButton ground = new UIButton(MCKeys.PLACE_GROUND_BTN, (b) -> this.withStage(PlacementStage::snapPlacementToGround));
        UIButton reset = new UIButton(MCKeys.PLACE_RESET_BTN, (b) -> this.withStage(PlacementStage::resetPlacement));
        UIElement groundRow = UI.row(4, 0, 20, ground, reset);

        this.playPause = new UIButton(MCKeys.PLACE_PAUSE_PREVIEW, (b) -> this.withStage((s) -> s.previewPlaying = !s.previewPlaying));
        UIButton center = new UIButton(MCKeys.PLACE_CENTER_VIEW_BTN, (b) -> this.withStage(PlacementStage::centerViewOnGroup));
        UIElement viewRow = UI.row(4, 0, 20, this.playPause, center);

        this.confirm = new UIButton(MCKeys.PLACE_CONFIRM_BTN, (b) -> this.withStage((s) -> s.confirm(false)));
        this.confirm.color(0x2f7d4f, 0x3c9963);
        this.confirm.h(24);

        this.cancel = new UIButton(MCKeys.PLACE_CANCEL_BTN, (b) -> PlacementStage.cancelCurrent(true));
        this.cancel.color(0x6e2d2d, 0x8a3a3a);
        this.cancel.h(24);

        UILabel hint = UI.label(IKey.constant(MCKeys.DOCK_PLACEMENT_HINT.get()), 12, 0x9fb0bd).labelAnchor(0F, 0.5F);
        hint.h(18);

        this.scroll.add(this.header, this.nameLabel, this.coordsLabel, xyz, quickRow, groundRow, viewRow,
            this.confirm, this.cancel, hint);
        this.add(this.scroll);

        this.setVisible(true);
        this.setEnabled(true);
    }

    private UITrackpad trackpad(String label, int axis)
    {
        return new UITrackpad((v) ->
        {
            if (this.syncing)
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
                this.lastPlacement = stage.placement;
            }
        }).forcedLabel(PresetUi.key(label)).onlyNumbers();
    }

    private void withStage(java.util.function.Consumer<PlacementStage> action)
    {
        PlacementStage stage = this.activeStage();

        if (stage != null)
        {
            action.accept(stage);
        }
    }

    private PlacementStage activeStage()
    {
        if (!PlacementStage.isActive())
        {
            return null;
        }

        PlacementStage stage = PlacementStage.get();

        return stage.filmPanel == this.filmPanel ? stage : null;
    }

    UIButton confirmButton()
    {
        return this.confirm;
    }

    UIButton cancelButton()
    {
        return this.cancel;
    }

    UIButton playPauseButton()
    {
        return this.playPause;
    }

    UIScrollView scrollView()
    {
        return this.scroll;
    }

    @Override
    public void render(UIContext context)
    {
        PlacementStage stage = this.activeStage();

        if (stage == null)
        {
            this.setEnabled(false);

            return;
        }

        this.setEnabled(true);

        /* Opaque backing so the clip properties underneath never show through. */
        context.batcher.box(this.area.x, this.area.y, this.area.ex(), this.area.ey(), 0xF0141B24);
        context.batcher.box(this.area.x, this.area.y, this.area.ex(), this.area.y + 2, 0xFF4CC3FF);

        this.nameLabel.label = PresetUi.key(stage.entry.name);
        this.playPause.label = PresetUi.key((stage.previewPlaying ? MCKeys.PLACE_PAUSE_PREVIEW : MCKeys.PLACE_PLAY_PREVIEW).get());

        if (!stage.placement.equals(this.lastPlacement))
        {
            this.syncing = true;
            this.padX.setValue(stage.placement.x);
            this.padY.setValue(stage.placement.y);
            this.padZ.setValue(stage.placement.z);
            this.syncing = false;
            this.lastPlacement = stage.placement;
        }

        super.render(context);
    }

    /** Finds the dashboard owning this panel, or null. */
    static UIDashboard dashboardOf(UIFilmPanel panel)
    {
        return panel == null ? null : panel.dashboard;
    }

    /** Whether the placement panel is currently the visible right-dock content. */
    static boolean isCurrentMenu(UIBaseMenu menu)
    {
        return menu instanceof UIDashboard;
    }
}
