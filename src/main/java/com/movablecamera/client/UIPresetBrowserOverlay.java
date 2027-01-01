package com.movablecamera.client;

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.Vec3;
import com.movablecamera.preset.MovableCameraSettings;
import com.movablecamera.preset.PresetDependencies;
import com.movablecamera.preset.PresetEntry;
import com.movablecamera.preset.PresetKind;
import com.movablecamera.preset.PresetPrecheck;
import com.movablecamera.preset.PresetSort;
import com.movablecamera.preset.PresetStore;
import com.movablecamera.preset.ScenePresets;
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.ScrollDirection;
import mchorse.bbs_mod.ui.utils.UI;

import java.util.ArrayList;
import java.util.List;

/**
 * Editor-side preset browser organized around the user's task chain:
 * find &amp; select (left) → understand &amp; place (right body) → apply or apply-and-calibrate (fixed bottom).
 *
 * <p>Primary actions and status banners never live inside a scroll view. Rows are two-line cards
 * updated in place on selection, and new captures/imports reset filters so the new item is always visible.</p>
 */
public class UIPresetBrowserOverlay extends UIOverlayPanel
{
    private final UIFilmPanel filmPanel;
    private final PresetStore store;
    private final PresetUi.QueryFilter filter = new PresetUi.QueryFilter();

    private final UIElement left;
    private final UIElement right;
    private UITextbox search;
    private UICirculate kindFilter;
    private UIButton favButton;
    private UIButton categoryButton;
    private UICirculate sortFilter;
    private UILabel countLabel;
    private UIScrollView list;
    private UIButton clearFilterButton;

    private final UILabel nameLabel;
    private final UILabel metaLabel1;
    private final UILabel metaLabel2;
    private final UILabel precheckLabel;
    private final UILabel precheckSubLabel;
    private final UIScrollView bodyScroll;

    private final UILabel statusLine1;
    private final UILabel statusLine2;
    private final UIButton applyButton;
    private final UIButton applyCalibrateButton;

    private final List<PresetListRow> rows = new ArrayList<>();
    private String selectedId = "";
    private String targetEntityId = "";
    private boolean autoPlay;
    private boolean updatingWidgets;
    private UIButton favoriteSelected;

    private double placeX;
    private double placeY;
    private double placeZ;

    private UITrackpad placeTrackX;
    private UITrackpad placeTrackY;
    private UITrackpad placeTrackZ;
    private String depsStatusNote = "";
    private int depsStatusColor = 0x9fb0bd;

    public UIPresetBrowserOverlay(UIFilmPanel filmPanel, PresetStore store)
    {
        super(MCKeys.BROWSE_TITLE);

        this.filmPanel = filmPanel;
        this.store = store;
        this.autoPlay = MovableCameraSettings.autoPlay();

        Vec3 initial = PresetUi.defaultPlacement(filmPanel, null);

        this.placeX = initial.x;
        this.placeY = initial.y;
        this.placeZ = initial.z;

        this.left = new UIElement();
        this.left.relative(this.content).xy(8, 6).w(0.44F, -10).h(1F, -12);

        this.right = new UIElement();
        this.right.relative(this.content).x(0.44F, 4).y(6).w(0.56F, -12).h(1F, -12);

        this.buildLeftColumn();

        UIElement header = new UIElement();

        header.relative(this.right).xy(0, 0).w(1F).h(92);

        this.nameLabel = UI.label(MCKeys.EMPTY_SELECTION, 18, 0xffffff).labelAnchor(0F, 0.5F);
        this.metaLabel1 = UI.label(IKey.EMPTY, 13, 0xb8c8d4).labelAnchor(0F, 0.5F);
        this.metaLabel2 = UI.label(IKey.EMPTY, 13, 0x8fd3ff).labelAnchor(0F, 0.5F);
        this.precheckLabel = UI.label(IKey.EMPTY, 14, 0x8fe09b).labelAnchor(0F, 0.5F);
        this.precheckSubLabel = UI.label(IKey.EMPTY, 12, 0x9fb0bd).labelAnchor(0F, 0.5F);

        this.nameLabel.relative(header).xy(0, 11).w(1F).h(18);
        this.metaLabel1.relative(header).xy(0, 29).w(1F).h(13);
        this.metaLabel2.relative(header).xy(0, 44).w(1F).h(13);
        this.precheckLabel.relative(header).xy(0, 63).w(1F).h(14);
        this.precheckSubLabel.relative(header).xy(0, 80).w(1F).h(12);

        header.add(this.nameLabel, this.metaLabel1, this.metaLabel2, this.precheckLabel, this.precheckSubLabel);

        this.bodyScroll = new UIScrollView(ScrollDirection.VERTICAL);
        this.bodyScroll.relative(this.right).x(0).y(98).w(1F).h(1F, -182);
        this.bodyScroll.column(4).stretch().vertical().height(20);
        this.bodyScroll.scroll.cancelScrolling();

        this.statusLine1 = UI.label(IKey.EMPTY, 15, 0x9fd0a8).labelAnchor(0F, 0.5F);
        this.statusLine2 = UI.label(IKey.EMPTY, 14, 0x9fb0bd).labelAnchor(0F, 0.5F);
        this.statusLine1.relative(this.right).x(0).y(1F, -80).w(1F).h(15);
        this.statusLine2.relative(this.right).x(0).y(1F, -64).w(1F).h(14);

        this.applyButton = new UIButton(MCKeys.BROWSE_PLACE_APPLY, (b) -> this.applySelected(false));
        this.applyButton.color(0x2f7d4f, 0x3c9963);
        this.applyButton.tooltip(MCKeys.BROWSE_PLACE_APPLY_TIP);

        this.applyCalibrateButton = new UIButton(MCKeys.BROWSE_PLACE_CALIB, (b) -> this.applySelected(true));
        this.applyCalibrateButton.color(0x2c5d7d, 0x38769e);
        this.applyCalibrateButton.tooltip(MCKeys.BROWSE_PLACE_CALIB_TIP);

        UIElement primaryRow = UI.row(5, 0, 22, this.applyButton, this.applyCalibrateButton);

        primaryRow.relative(this.right).x(0).y(1F, -48).w(1F).h(22);

        UIButton checkDeps = new UIButton(MCKeys.BTN_CHECK_DEPS, (b) -> this.checkSelectedDependencies());
        checkDeps.tooltip(MCKeys.BTN_CHECK_DEPS_TOOLTIP);

        UIButton closeButton = new UIButton(MCKeys.CAL_BTN_CLOSE, (b) -> this.close());
        UIElement secondaryRow = UI.row(5, 0, 20, checkDeps, closeButton);

        secondaryRow.relative(this.right).x(0).y(1F, -24).w(1F).h(20);

        this.right.add(header, this.bodyScroll, this.statusLine1, this.statusLine2, primaryRow, secondaryRow);
        this.content.add(this.left, this.right);

        this.setDefaultPlacementForSelected();
        this.refreshList();
        this.rebuildDetails();
        this.setStatus(MCKeys.BROWSE_READY_HINT.get(), "", 0x9fb0bd);
    }

    private void buildLeftColumn()
    {
        this.search = new UITextbox(64, (text) ->
        {
            this.filter.query = text == null ? "" : text;

            if (!this.updatingWidgets)
            {
                this.refreshList();
            }
        });
        this.search.placeholder(MCKeys.BROWSE_SEARCH);
        this.search.relative(this.left).xy(0, 0).w(1F).h(20);

        this.kindFilter = new UICirculate((b) ->
        {
            this.filter.kindIndex = b.getValue();

            if (!this.updatingWidgets)
            {
                this.refreshList();
            }
        });
        this.kindFilter.addLabel(MCKeys.FILTER_ALL);
        this.kindFilter.addLabel(MCKeys.FILTER_CAMERA);
        this.kindFilter.addLabel(MCKeys.FILTER_SCENE);
        this.kindFilter.addLabel(MCKeys.FILTER_CHARACTER);
        this.kindFilter.relative(this.left).xy(0, 24).w(1F).h(20);

        this.categoryButton = new UIButton(PresetUi.key(PresetUi.categoryLabel(null)), (b) ->
            PresetUi.pickCategory(this.getContext(), this.store, (picked) ->
            {
                this.filter.category = picked;
                this.refreshCategoryButton();
                this.refreshList();
            }));
        this.categoryButton.tooltip(MCKeys.CATEGORY_PICK_TOOLTIP);
        this.categoryButton.relative(this.left).xy(0, 48).w(1F, -78).h(20);

        this.favButton = new UIButton(MCKeys.FILTER_FAVORITES, (b) ->
        {
            this.filter.favoritesOnly = !this.filter.favoritesOnly;
            this.refreshFavButton();
            this.refreshList();
        });
        this.favButton.tooltip(MCKeys.FILTER_FAV_TOOLTIP);
        this.favButton.relative(this.left).x(1F, -72).y(48).w(72).h(20);

        this.sortFilter = new UICirculate((b) ->
        {
            this.filter.sort = PresetSort.byIndex(b.getValue());

            if (!this.updatingWidgets)
            {
                this.refreshList();
            }
        });
        this.sortFilter.addLabel(MCKeys.SORT_DEFAULT);
        this.sortFilter.addLabel(MCKeys.SORT_RECENT_USED);
        this.sortFilter.addLabel(MCKeys.SORT_RECENT_UPDATED);
        this.sortFilter.addLabel(MCKeys.SORT_NAME);
        this.sortFilter.relative(this.left).xy(0, 72).w(1F).h(20);

        this.countLabel = UI.label(IKey.EMPTY, 14, 0x9fb0bd).labelAnchor(0F, 0.5F);
        this.countLabel.relative(this.left).xy(0, 103).w(1F).h(14);

        this.list = new UIScrollView(ScrollDirection.VERTICAL);
        this.list.relative(this.left).xy(0, 114).w(1F).h(1F, -214);
        this.list.column(3).stretch().vertical().height(34);
        this.list.scroll.cancelScrolling();

        this.clearFilterButton = new UIButton(MCKeys.BTN_CLEAR_FILTERS, (b) -> this.clearAllFilters());
        this.clearFilterButton.tooltip(MCKeys.BTN_CLEAR_FILTERS_TIP);
        this.clearFilterButton.relative(this.left).x(0).y(1F, -96).w(1F).h(20);

        UIButton importBbs = new UIButton(MCKeys.BTN_IMPORT_BBS, (b) -> this.importBbsPresets());
        importBbs.tooltip(MCKeys.BTN_IMPORT_BBS_TOOLTIP);

        this.favoriteSelected = new UIButton(MCKeys.BTN_FAVORITE, (b) -> this.toggleFavorite());
        this.favoriteSelected.tooltip(MCKeys.BTN_UNFAVORITE);

        UIButton refresh = new UIButton(MCKeys.BTN_REFRESH, (b) ->
        {
            this.store.reload();
            this.depsStatusNote = "";
            this.refreshList();
            this.rebuildDetails();
            this.setStatus(MCKeys.MSG_STORE_RELOADED.get(), "", 0x9fd0a8);
        });
        refresh.tooltip(MCKeys.BTN_REFRESH_TIP);

        UIElement importRow = UI.row(4, 0, 20, importBbs, this.favoriteSelected, refresh);

        importRow.relative(this.left).x(0).y(1F, -74).w(1F).h(20);

        UIButton captureCamera = new UIButton(MCKeys.BROWSE_CAPTURE_CAMERA, (b) -> this.captureCamera());
        captureCamera.tooltip(MCKeys.BROWSE_CAPTURE_CAMERA_TOOLTIP);

        UIButton captureScene = new UIButton(MCKeys.BROWSE_CAPTURE_SCENE, (b) -> this.openSceneCapture());
        captureScene.tooltip(MCKeys.BROWSE_CAPTURE_SCENE_TOOLTIP);

        UIElement captureRow = UI.row(4, 0, 20, captureCamera, captureScene);

        captureRow.relative(this.left).x(0).y(1F, -50).w(1F).h(20);

        this.left.add(this.search, this.kindFilter, this.categoryButton, this.favButton, this.sortFilter,
            this.countLabel, this.list, this.clearFilterButton, importRow, captureRow);

        this.refreshFavButton();
    }

    private void refreshFavButton()
    {
        String star = this.filter.favoritesOnly ? "★ " : "☆ ";

        this.favButton.label = PresetUi.key(star + MCKeys.FILTER_FAVORITES.get());
        this.favButton.color(this.filter.favoritesOnly ? 0x6b5320 : 0x3a3f45, this.filter.favoritesOnly ? 0x87692b : 0x4b535c);
    }

    private void refreshCategoryButton()
    {
        this.categoryButton.label = PresetUi.key(PresetUi.categoryLabel(this.filter.category) + "  ▾");
    }

    private void clearAllFilters()
    {
        this.updatingWidgets = true;
        this.filter.clear();
        this.search.setText("");
        this.kindFilter.setValue(0);
        this.sortFilter.setValue(PresetSort.DEFAULT.index);
        this.updatingWidgets = false;

        this.refreshCategoryButton();
        this.refreshFavButton();
        this.refreshList();
    }

    /** Resets filters so a freshly captured/imported id is guaranteed to be in the visible list. */
    private void revealSelectionInList()
    {
        if (!this.filter.hasActiveFilters())
        {
            return;
        }

        this.updatingWidgets = true;
        this.filter.clear();
        this.search.setText("");
        this.kindFilter.setValue(0);
        this.sortFilter.setValue(this.filter.sort.index);
        this.updatingWidgets = false;

        this.refreshCategoryButton();
        this.refreshFavButton();
    }

    private void refreshList()
    {
        List<PresetEntry> entries = this.filter.apply(this.store);

        if (!entries.isEmpty() && !containsId(entries, this.selectedId))
        {
            this.selectedId = entries.get(0).id;
            this.targetEntityId = "";
            this.depsStatusNote = "";
            this.setDefaultPlacementForSelected();
            this.rebuildDetails();
        }
        else if (entries.isEmpty())
        {
            if (!this.selectedId.isEmpty())
            {
                this.selectedId = "";
                this.targetEntityId = "";
                this.depsStatusNote = "";
                this.rebuildDetails();
            }
        }

        this.countLabel.label = PresetUi.key(String.format(MCKeys.COUNT_SUMMARY_FORMAT.get(), entries.size(), this.store.size()));
        this.clearFilterButton.color(this.filter.hasActiveFilters() ? 0x3c5b7a : 0x3a3f45,
            this.filter.hasActiveFilters() ? 0x4f769c : 0x4b535c);

        this.list.removeAll();
        this.rows.clear();

        if (entries.isEmpty())
        {
            this.list.add(UI.label(this.store.size() == 0 ? MCKeys.EMPTY_LIBRARY : MCKeys.BROWSE_EMPTY, 20, 0xb0bec8));
            this.list.resize();

            return;
        }

        for (PresetEntry entry : entries)
        {
            final String id = entry.id;
            PresetPrecheck.Result pre = PresetPrecheck.check(entry);
            PresetListRow row = new PresetListRow(() -> this.select(id));

            row.entryId = id;
            row.setRow(PresetUi.rowTitle(entry), PresetUi.rowSubtitle(entry, pre), id.equals(this.selectedId), pre.invalidSlotBinding);
            this.rows.add(row);
            this.list.add(row);
        }

        this.list.resize();
    }

    private static boolean containsId(List<PresetEntry> entries, String id)
    {
        for (PresetEntry entry : entries)
        {
            if (entry.id.equals(id))
            {
                return true;
            }
        }

        return false;
    }

    private void select(String id)
    {
        if (id.equals(this.selectedId))
        {
            return;
        }

        this.selectedId = id;
        this.targetEntityId = "";
        this.depsStatusNote = "";

        this.refreshRowHighlights();
        this.setDefaultPlacementForSelected();
        this.rebuildDetails();
        this.setStatus(MCKeys.BROWSE_READY_HINT.get(), "", 0x9fb0bd);
    }

    /** Updates row highlight and labels in place — no removeAll, no scroll jump. */
    private void refreshRowHighlights()
    {
        for (PresetListRow row : this.rows)
        {
            PresetEntry entry = this.store.get(row.entryId);

            if (entry != null)
            {
                PresetPrecheck.Result pre = PresetPrecheck.check(entry);

                row.setRow(PresetUi.rowTitle(entry), PresetUi.rowSubtitle(entry, pre),
                    entry.id.equals(this.selectedId), pre.invalidSlotBinding);
            }
        }
    }

    private void setDefaultPlacementForSelected()
    {
        PresetEntry entry = this.store.get(this.selectedId);
        Vec3 placement = PresetUi.defaultPlacement(this.filmPanel, entry);

        this.placeX = placement.x;
        this.placeY = placement.y;
        this.placeZ = placement.z;

        this.syncPlacementTrackpads();
    }

    private void syncPlacementTrackpads()
    {
        if (this.placeTrackX != null)
        {
            this.placeTrackX.setValue(this.placeX);
            this.placeTrackY.setValue(this.placeY);
            this.placeTrackZ.setValue(this.placeZ);
        }
    }

    /* ------------------------------------------------------------ details */

    private void rebuildDetails()
    {
        this.bodyScroll.removeAll();

        PresetEntry entry = this.store.get(this.selectedId);

        if (entry == null)
        {
            this.nameLabel.label = MCKeys.EMPTY_SELECTION;
            this.metaLabel1.label = IKey.EMPTY;
            this.metaLabel2.label = IKey.EMPTY;
            this.precheckLabel.label = IKey.EMPTY;
            this.precheckSubLabel.label = IKey.EMPTY;

            this.bodyScroll.add(UI.label(MCKeys.EMPTY_SELECTION, 20, 0xb0bec8));
            this.bodyScroll.resize();
            this.applyButton.setEnabled(false);
            this.applyCalibrateButton.setEnabled(false);

            return;
        }

        this.applyButton.setEnabled(true);
        this.applyCalibrateButton.setEnabled(true);

        if (this.favoriteSelected != null)
        {
            this.favoriteSelected.label = entry.favorite ? MCKeys.BTN_UNFAVORITE : MCKeys.BTN_FAVORITE;
        }

        PresetPrecheck.Result pre = PresetPrecheck.check(entry);

        this.nameLabel.label = PresetUi.key(PresetUi.rowTitle(entry));
        this.metaLabel1.label = PresetUi.key(PresetUi.kindLabel(entry) + "  ·  " + PresetUi.formatDuration(pre.durationTicks)
            + "  ·  " + MCKeys.META_CAMERAS.get() + " " + pre.cameraCount + " / " + MCKeys.META_CHARACTERS.get() + " " + pre.characterCount);

        if (entry.kind == PresetKind.SCENE)
        {
            String rootInfo = entry.isEntityRooted() ? MCKeys.META_ENTITY_ROOTED.get() : MCKeys.META_ROOT_WORLD.get();
            int bound = entry.primaryBoundSlot();

            if (bound >= 0 && bound < pre.characterCount)
            {
                String charName = entry.characterLabel(bound);

                rootInfo += "  ·  " + MCKeys.META_BOUND_CHARACTER.get() + ": " + (charName != null ? charName : "#" + bound);
            }

            this.metaLabel2.label = PresetUi.key(rootInfo);
        }
        else
        {
            this.metaLabel2.label = PresetUi.key(MCKeys.META_KEYS.get() + ": " + pre.cameraKeyframes
                + (pre.additiveCamera ? "  ·  " + MCKeys.CAL_ISSUE_ADDITIVE_MODE.get() : ""));
        }

        updatePrecheckBanner(pre);

        /* Scrollable body: placement settings and extra metadata only (never primary CTAs). */
        this.bodyScroll.add(UI.label(MCKeys.BROWSE_PLACEMENT));

        this.placeTrackX = placeTrack(0);
        this.placeTrackY = placeTrack(1);
        this.placeTrackZ = placeTrack(2);
        this.syncPlacementTrackpads();

        this.bodyScroll.add(UI.row(4, 0, 20, this.placeTrackX, this.placeTrackY, this.placeTrackZ));

        UIButton fromCamera = new UIButton(MCKeys.BROWSE_PLACE_CAMERA, (b) -> this.applyPlacementPreset(0));
        UIButton fromPlayer = new UIButton(MCKeys.BROWSE_PLACE_PLAYER, (b) -> this.applyPlacementPreset(1));
        UIButton fromAhead = new UIButton(MCKeys.BROWSE_PLACE_AHEAD, (b) -> this.applyPlacementPreset(2));
        UIButton zero = new UIButton(MCKeys.BROWSE_PLACE_ZERO, (b) -> this.applyPlacementPreset(3));

        fromCamera.tooltip(MCKeys.BROWSE_PLACE_CAMERA);
        fromAhead.tooltip(MCKeys.BROWSE_PLACE_AHEAD_TIP);
        zero.tooltip(MCKeys.BROWSE_PLACE_ZERO);

        this.bodyScroll.add(UI.row(3, 0, 20, fromCamera, fromPlayer, fromAhead, zero));

        if (pre.legacyNeedsEntity)
        {
            Film film = this.filmPanel == null ? null : this.filmPanel.getData();
            String label = this.targetEntityId.isEmpty()
                ? MCKeys.BROWSE_NO_ENTITY.get()
                : PresetUi.replayName(film, this.targetEntityId);
            UIButton bind = new UIButton(PresetUi.key(MCKeys.BROWSE_BIND_BUTTON.get() + ": " + label), (b) ->
            {
                Film currentFilm = this.filmPanel == null ? null : this.filmPanel.getData();

                if (currentFilm == null)
                {
                    this.setStatus(MCKeys.BROWSE_NO_FILM.get(), MCKeys.NO_FILM_RECOVERY_HINT.get(), 0xff7b7b);
                    return;
                }

                if (currentFilm.replays.getList().isEmpty())
                {
                    this.setStatus(MCKeys.MSG_NO_REPLAYS_IN_FILM.get(), "", 0xf0c46c);
                    return;
                }

                PresetUi.pickReplay(this.getContext(), currentFilm, MCKeys.BROWSE_BIND_BUTTON.get(), (id) ->
                {
                    this.targetEntityId = id;
                    this.rebuildDetails();
                });
            });

            bind.tooltip(MCKeys.BROWSE_BIND_TOOLTIP);

            if (this.targetEntityId.isEmpty())
            {
                bind.color(0x6b5320, 0x87692b);
            }

            this.bodyScroll.add(bind);
        }

        if (pre.invalidSlotBinding)
        {
            UIButton fixSlots = new UIButton(MCKeys.DEP_BIND_SLOT, (b) -> this.checkSelectedDependencies());

            fixSlots.color(0x7d3b2f, 0x9e4d3f);
            this.bodyScroll.add(fixSlots);
        }

        UIToggle playToggle = new UIToggle(MCKeys.BROWSE_AUTOPLAY, this.autoPlay, (t) -> this.autoPlay = t.getValue());

        playToggle.tooltip(MCKeys.BROWSE_AUTOPLAY_TIP);
        this.bodyScroll.add(playToggle);
        this.bodyScroll.add(UI.label(MCKeys.APPLY_RULES_LINE1, 13, 0x9fb0bd));
        this.bodyScroll.add(UI.label(MCKeys.APPLY_RULES_LINE2, 13, 0x9fb0bd));

        if (entry.category != null && !entry.category.isEmpty())
        {
            this.bodyScroll.add(UI.label(IKey.constant(MCKeys.META_CATEGORY.get() + ": " + entry.category), 14, 0x9fb0bd));
        }

        if (entry.description != null && !entry.description.isEmpty())
        {
            this.bodyScroll.add(UI.label(IKey.constant(entry.description), 15, 0xc4d0d8));
        }

        if (!entry.tags.isEmpty())
        {
            this.bodyScroll.add(UI.label(IKey.constant("#" + String.join("  #", entry.tags)), 14, 0x9fd89f));
        }

        this.bodyScroll.add(UI.label(PresetUi.key(MCKeys.META_USAGE.get() + ": " + entry.usageCount
            + "  ·  " + MCKeys.META_UPDATED.get() + ": " + PresetUi.formatTime(entry.updatedAt)), 14, 0x8e9ba6));
        this.bodyScroll.add(UI.label(PresetUi.key(MCKeys.ENTITY_BOUND_TOOLTIP.get()), 12, 0x7f8c96));

        this.bodyScroll.resize();
    }

    private UITrackpad placeTrack(int axis)
    {
        UITrackpad trackpad = new UITrackpad((v) ->
        {
            if (axis == 0)
            {
                this.placeX = v;
            }
            else if (axis == 1)
            {
                this.placeY = v;
            }
            else
            {
                this.placeZ = v;
            }
        }).forcedLabel(PresetUi.key(axis == 0 ? "X" : axis == 1 ? "Y" : "Z"));

        trackpad.tooltip(axis == 0 ? MCKeys.BROWSE_PLACE_X : axis == 1 ? MCKeys.BROWSE_PLACE_Y : MCKeys.BROWSE_PLACE_Z);

        return trackpad;
    }

    private void applyPlacementPreset(int mode)
    {
        Camera camera = this.filmPanel == null ? null : this.filmPanel.getCamera();

        if (mode == 0 && camera != null)
        {
            this.placeX = camera.position.x;
            this.placeY = camera.position.y;
            this.placeZ = camera.position.z;
        }
        else if (mode == 1)
        {
            net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();

            if (mc != null && mc.player != null)
            {
                this.placeX = mc.player.getX();
                this.placeY = mc.player.getY();
                this.placeZ = mc.player.getZ();
            }
        }
        else if (mode == 2)
        {
            Vec3 ahead = PresetUi.placementAhead(camera, MovableCameraSettings.placeDistance());

            this.placeX = ahead.x;
            this.placeY = ahead.y;
            this.placeZ = ahead.z;
        }
        else if (mode == 3)
        {
            this.placeX = 0D;
            this.placeY = 0D;
            this.placeZ = 0D;
        }

        this.syncPlacementTrackpads();
    }

    private void updatePrecheckBanner(PresetPrecheck.Result pre)
    {
        if (pre.structureError)
        {
            this.precheckLabel.label = MCKeys.PRECHECK_STRUCTURE_ERROR;
            this.precheckLabel.color(0xff8787, false);
        }
        else if (pre.emptyPreset)
        {
            this.precheckLabel.label = MCKeys.DEP_KIND_EMPTY;
            this.precheckLabel.color(0xff8787, false);
        }
        else if (pre.invalidSlotBinding)
        {
            this.precheckLabel.label = MCKeys.PRECHECK_SLOT_ERROR;
            this.precheckLabel.color(0xff8787, false);
        }
        else if (pre.legacyNeedsEntity)
        {
            this.precheckLabel.label = MCKeys.PRECHECK_LEGACY_ENTITY;
            this.precheckLabel.color(0xf0c46c, false);
        }
        else if (pre.staticCamera && pre.cameraCount > 0)
        {
            this.precheckLabel.label = MCKeys.PRECHECK_STATIC_CAMERA;
            this.precheckLabel.color(0xf0c46c, false);
        }
        else if (pre.characterDrivenMotion && pre.cameraCount > 0)
        {
            this.precheckLabel.label = MCKeys.PRECHECK_CHARACTER_MOTION;
            this.precheckLabel.color(0x8fd3ff, false);
        }
        else if (pre.cameraCount == 0 && pre.characterCount > 0)
        {
            this.precheckLabel.label = MCKeys.PRECHECK_CHARACTER_ONLY;
            this.precheckLabel.color(0x8fd3ff, false);
        }
        else
        {
            this.precheckLabel.label = MCKeys.PRECHECK_READY;
            this.precheckLabel.color(0x8fe09b, false);
        }

        this.precheckSubLabel.label = this.depsStatusNote.isEmpty() ? MCKeys.DEP_NOT_CHECKED_HINT : IKey.constant(this.depsStatusNote);
        this.precheckSubLabel.color(this.depsStatusNote.isEmpty() ? 0x9fb0bd : this.depsStatusColor, false);
    }

    private void setStatus(String line1, String line2, int color)
    {
        this.statusLine1.label = IKey.constant(line1 == null ? "" : line1);
        this.statusLine1.color(color, false);
        this.statusLine2.label = IKey.constant(line2 == null ? "" : line2);
        this.statusLine2.color(color == 0xff7b7b ? color : 0x9fb0bd, false);
    }

    /* ------------------------------------------------------------ actions */

    private void applySelected(boolean andCalibrate)
    {
        UIContext context = this.getContext();
        PresetEntry entry = this.store.get(this.selectedId);
        Film film = this.filmPanel == null ? null : this.filmPanel.getData();

        if (entry == null)
        {
            this.setStatus(MCKeys.EMPTY_SELECTION.get(), "", 0xf0c46c);

            return;
        }

        if (film == null)
        {
            this.setStatus(MCKeys.BROWSE_NO_FILM.get(), MCKeys.NO_FILM_RECOVERY_HINT.get(), 0xff7b7b);
            PresetUi.notify(context, true, MCKeys.BROWSE_NO_FILM.get());

            return;
        }

        PresetPrecheck.Result pre = PresetPrecheck.check(entry);

        if (pre.blockingWithoutFilmTarget())
        {
            String reason = pre.structureError ? MCKeys.PRECHECK_STRUCTURE_ERROR.get()
                : pre.emptyPreset ? MCKeys.DEP_KIND_EMPTY.get()
                : MCKeys.PRECHECK_SLOT_ERROR.get();

            this.setStatus(reason, MCKeys.PRECHECK_FIX_HINT.get(), 0xff7b7b);
            PresetUi.notify(context, true, reason);

            return;
        }

        if (pre.legacyNeedsEntity && this.targetEntityId.isEmpty())
        {
            this.setStatus(MCKeys.BROWSE_ENTITY_NEEDED.get(), MCKeys.BROWSE_BIND_TOOLTIP.get(), 0xf0c46c);
            PresetUi.notify(context, true, MCKeys.BROWSE_ENTITY_NEEDED.get());

            return;
        }

        PresetDependencies.Report report = PresetDependencies.analyze(entry);

        if (!report.ok())
        {
            this.depsStatusNote = MCKeys.MSG_IMPORT_DEPS.get().replace("%s", String.valueOf(report.issues.size()));
            this.depsStatusColor = 0xf0b36a;
            this.updatePrecheckBanner(pre);

            UIOverlay.addOverlay(context, new UIDependencyOverlay(entry, this.store,
                () -> this.applySelectedForce(andCalibrate), this::refreshAfterDependencyFix), 440, 0.74F);

            return;
        }

        this.depsStatusNote = MCKeys.MSG_DEPS_OK.get();
        this.depsStatusColor = 0x8fe09b;
        this.applySelectedForce(andCalibrate);
    }

    private void refreshAfterDependencyFix()
    {
        this.depsStatusNote = MCKeys.MSG_DEPS_OK.get();
        this.depsStatusColor = 0x8fe09b;
        this.refreshList();
        this.rebuildDetails();
    }

    private void toggleFavorite()
    {
        PresetEntry saved = this.store.get(this.selectedId);

        if (saved == null)
        {
            return;
        }

        boolean target = !saved.favorite;

        if (PresetUi.toggleFavorite(this.store, saved.id))
        {
            this.refreshList();
            this.rebuildDetails();
            this.setStatus((target ? MCKeys.BTN_FAVORITE : MCKeys.BTN_UNFAVORITE).get(), "", 0x9fd0a8);
        }
        else
        {
            this.setStatus(MCKeys.MSG_FAVORITE_FAILED.get(), MCKeys.MSG_STORE_ERROR.get(), 0xff7b7b);
            PresetUi.notify(this.getContext(), true, MCKeys.MSG_FAVORITE_FAILED.get());
        }
    }

    private void applySelectedForce(boolean andCalibrate)
    {
        UIContext context = this.getContext();
        PresetEntry entry = this.store.get(this.selectedId);
        Film film = this.filmPanel == null ? null : this.filmPanel.getData();

        if (entry == null || film == null)
        {
            return;
        }

        try
        {
            UIFilmPanel panel = this.filmPanel;
            String targetId = this.targetEntityId;
            Vec3 placement = new Vec3(this.placeX, this.placeY, this.placeZ);
            boolean autoPlay = !andCalibrate && this.autoPlay;

            if (panel.dashboard != null && panel.dashboard.getPanels().panel != panel)
            {
                panel.dashboard.setPanel(panel);
            }

            /* Start before closing overlays: if launch fails, the browser remains visible with its status. */
            PlacementStage stage = PlacementStage.start(panel, entry, targetId, placement);

            stage.autoPlayOnConfirm = autoPlay;
            stage.setCalibrateAfterConfirm(andCalibrate);

            PresetUi.closePresetOverlays(context);
        }
        catch (Exception e)
        {
            MovableCameraClientAddon.LOGGER.error("Failed to apply preset {} ({}): {}", entry.id, entry.name, e.toString(), e);

            String reason = e instanceof PlacementStage.EntryException
                ? PresetUi.errorText(e)
                : MCKeys.BROWSE_APPLY_FAILED.get() + ": " + PresetUi.errorText(e);

            this.setStatus(reason, MCKeys.APPLY_ERROR_RECOVERY_HINT.get(), 0xff7b7b);
            PresetUi.notify(context, true, reason);
        }
    }

    private void checkSelectedDependencies()
    {
        PresetEntry entry = this.store.get(this.selectedId);

        if (entry == null)
        {
            return;
        }

        PresetDependencies.Report report = PresetDependencies.analyze(entry);

        this.depsStatusNote = report.ok() ? MCKeys.MSG_DEPS_OK.get() : MCKeys.DEP_SUMMARY.get().replace("%s", String.valueOf(report.issues.size()));
        this.depsStatusColor = report.ok() ? 0x8fe09b : 0xf0b36a;
        this.updatePrecheckBanner(PresetPrecheck.check(entry));

        if (!report.ok())
        {
            UIOverlay.addOverlay(this.getContext(), new UIDependencyOverlay(entry, this.store, null, this::refreshAfterDependencyFix), 440, 0.74F);
        }
        else
        {
            PresetUi.notify(this.getContext(), false, MCKeys.MSG_DEPS_OK.get());
        }
    }

    private void importBbsPresets()
    {
        UIContext context = this.getContext();

        try
        {
            int[] skipped = new int[1];
            List<String> failures = new ArrayList<>();
            List<PresetEntry> imported = this.store.importBbsPresets(
                mchorse.bbs_mod.BBSMod.getSettingsPath("presets/replays"),
                mchorse.bbs_mod.BBSMod.getSettingsPath("presets/clips"),
                mchorse.bbs_mod.BBSMod.getFactoryCameraClips(),
                skipped,
                failures
            );

            if (!imported.isEmpty())
            {
                this.revealSelectionInList();
                this.selectedId = imported.get(0).id;
                this.targetEntityId = "";
            }

            this.refreshList();
            this.setDefaultPlacementForSelected();
            this.rebuildDetails();

            if (imported.isEmpty() && failures.isEmpty())
            {
                String msg = MCKeys.MSG_IMPORT_BBS_NONE.get();

                this.setStatus(msg, "", 0xf0c46c);
                PresetUi.notify(context, false, msg);
            }
            else if (!failures.isEmpty())
            {
                String msg = MCKeys.MSG_IMPORTED_BBS.get() + ": " + imported.size() + "  ·  " + MCKeys.MSG_SKIPPED_FAILED_COUNT.get().replace("%s", String.valueOf(failures.size()));

                this.setStatus(msg, failures.get(0), imported.isEmpty() ? 0xff7b7b : 0xf0c46c);
                PresetUi.notify(context, imported.isEmpty(), msg);
            }
            else
            {
                String msg = MCKeys.MSG_IMPORTED_BBS.get() + ": " + imported.size();

                this.setStatus(msg, "", 0x9fd0a8);
                PresetUi.notify(context, false, msg);
            }
        }
        catch (Exception e)
        {
            MovableCameraClientAddon.LOGGER.error("BBS preset import failed", e);
            this.setStatus(MCKeys.MSG_STORE_ERROR.get() + ": " + PresetUi.errorText(e), "", 0xff7b7b);
            PresetUi.notify(context, true, MCKeys.MSG_STORE_ERROR.get() + ": " + PresetUi.errorText(e));
        }
    }

    private void captureCamera()
    {
        UIContext context = this.getContext();
        Film film = this.filmPanel == null ? null : this.filmPanel.getData();
        MovableCameraClip clip = PresetUi.selectedMovableClip(this.filmPanel.cameraEditor);

        if (film == null || clip == null)
        {
            this.setStatus(MCKeys.BROWSE_CAPTURE_NEED_CLIP.get(), "", 0xf0c46c);
            PresetUi.notify(context, true, MCKeys.BROWSE_CAPTURE_NEED_CLIP.get());

            return;
        }

        boolean bundled = clip.referencesCharacter();
        PresetEntry created;

        try
        {
            created = PresetUi.captureAndStore(this.store, film, clip);
        }
        catch (Exception e)
        {
            MovableCameraClientAddon.LOGGER.error("Preset capture failed", e);
            this.setStatus(MCKeys.MSG_BUNDLE_CHARACTER_MISSING.get() + ": " + PresetUi.errorText(e), "", 0xff7b7b);
            PresetUi.notify(context, true, MCKeys.MSG_BUNDLE_CHARACTER_MISSING.get());

            return;
        }

        if (created == null)
        {
            this.setStatus(MCKeys.MSG_STORE_ERROR.get(), "", 0xff7b7b);
            PresetUi.notify(context, true, MCKeys.MSG_STORE_ERROR.get());

            return;
        }

        this.revealSelectionInList();
        this.selectedId = created.id;
        this.targetEntityId = "";
        this.depsStatusNote = "";
        this.refreshList();
        this.setDefaultPlacementForSelected();
        this.rebuildDetails();

        String msg = (bundled ? MCKeys.BROWSE_CAPTURED_BUNDLED : MCKeys.BROWSE_CAPTURED).get();

        this.setStatus(msg, "", 0x9fd0a8);
        PresetUi.notify(context, false, msg);
    }

    private void openSceneCapture()
    {
        UIContext context = this.getContext();
        Film film = this.filmPanel == null ? null : this.filmPanel.getData();

        if (context == null)
        {
            return;
        }

        if (film == null)
        {
            PresetUi.notify(context, true, MCKeys.BROWSE_NO_FILM.get());

            return;
        }

        MovableCameraClip clip = PresetUi.selectedMovableClip(this.filmPanel.cameraEditor);

        UISceneCaptureOverlay dialog = new UISceneCaptureOverlay(film, clip, (name, category, tags, description, replays) ->
        {
            PresetEntry entry = new PresetEntry();

            entry.name = name;
            entry.category = category == null ? "" : category.trim();
            if (entry.category.isEmpty())
            {
                entry.category = MovableCameraSettings.defaultCategory();
            }
            entry.description = description == null ? "" : description.trim();
            entry.tags.addAll(PresetEntry.parseTags(tags));
            entry.kind = PresetKind.SCENE;
            entry.source = film.getId();

            try
            {
                entry.payload = clip != null ? ScenePresets.captureScene(film, clip, replays) : ScenePresets.captureCharacters(replays);
            }
            catch (Exception e)
            {
                this.setStatus(MCKeys.BROWSE_APPLY_FAILED.get() + ": " + PresetUi.errorText(e), "", 0xff7b7b);
                PresetUi.notify(this.getContext(), true, MCKeys.MSG_BUNDLE_CHARACTER_MISSING.get() + ": " + PresetUi.errorText(e));

                return false;
            }

            PresetEntry created = this.store.create(entry);

            if (created == null)
            {
                PresetUi.notify(this.getContext(), true, MCKeys.MSG_STORE_ERROR.get());
                this.setStatus(MCKeys.MSG_STORE_ERROR.get(), "", 0xff7b7b);

                return false;
            }

            this.revealSelectionInList();
            this.selectedId = created.id;
            this.targetEntityId = "";
            this.depsStatusNote = "";
            this.refreshList();
            this.setDefaultPlacementForSelected();
            this.rebuildDetails();
            this.setStatus(MCKeys.BROWSE_CAPTURED.get(), "", 0x9fd0a8);
            PresetUi.notify(this.getContext(), false, MCKeys.BROWSE_CAPTURED.get());

            return true;
        });

        UIOverlay.addOverlay(context, dialog, 360, 0.72F);
    }
}
