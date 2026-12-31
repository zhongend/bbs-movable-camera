package com.movablecamera.client;

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.Vec3;
import com.movablecamera.preset.PresetDependencies;
import com.movablecamera.preset.PresetEntry;
import com.movablecamera.preset.PresetKind;
import com.movablecamera.preset.PresetPrecheck;
import com.movablecamera.preset.PresetSort;
import com.movablecamera.preset.PresetStore;
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.dashboard.panels.UIDashboardPanel;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIConfirmOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.ScrollDirection;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.ui.utils.UIUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Dashboard preset-library manager rebuilt around five explicit jobs:
 * view, select, apply (to the open film editor), manage metadata/files, and calibrate.
 *
 * <p>Primary actions sit in two fixed bars above a persistent status banner; only statistics,
 * placement inputs and metadata fields scroll below them. Unsaved metadata drafts are tracked
 * with a visible dirty badge and never silently discarded on row click or delete.</p>
 */
public class UIPresetManagerPanel extends UIDashboardPanel
{
    private final PresetStore store;
    private final PresetUi.QueryFilter filter = new PresetUi.QueryFilter();

    private final UILabel headerLabel;
    private final UIElement left;
    private UITextbox search;
    private UICirculate kindFilter;
    private UIButton categoryButton;
    private UIButton favButton;
    private UICirculate sortFilter;
    private UILabel countLabel;
    private UIScrollView list;

    private final UIElement right;
    private UILabel nameLabel;
    private UILabel dirtyLabel;
    private UIButton saveButton;
    private UIButton applyButton;
    private UIButton applyCalibrateButton;
    private UILabel statusLine1;
    private UILabel statusLine2;
    private UIScrollView details;

    private final List<PresetListRow> rows = new ArrayList<>();

    private String selectedId = "";
    private String targetEntityId = "";
    private boolean autoPlay = true;
    private boolean updatingWidgets;

    private PresetEntry draft;
    private String draftId = "";
    private String draftTags = "";
    private boolean draftDirty;
    private boolean fillingForm;

    private double placeX;
    private double placeY;
    private double placeZ;

    private UITrackpad placeTrackX;
    private UITrackpad placeTrackY;
    private UITrackpad placeTrackZ;

    public UIPresetManagerPanel(UIDashboard dashboard, PresetStore store)
    {
        super(dashboard);

        this.store = store;

        UIElement topBar = new UIElement();

        topBar.relative(this).xy(10, 8).w(1F, -20).h(22);

        this.headerLabel = UI.label(MCKeys.MANAGER_TITLE, 18, 0xffffff).labelAnchor(0F, 0.5F);
        this.headerLabel.relative(topBar).xy(0, 10).w(1F, -344).h(18);

        UIButton importButton = new UIButton(MCKeys.BTN_IMPORT, (b) -> this.importPresets());
        importButton.tooltip(MCKeys.BTN_IMPORT_TOOLTIP);

        UIButton importBbs = new UIButton(MCKeys.BTN_IMPORT_BBS_SHORT, (b) -> this.importBbsPresets());
        importBbs.tooltip(MCKeys.BTN_IMPORT_BBS_TOOLTIP);

        UIButton refreshButton = new UIButton(MCKeys.BTN_REFRESH, (b) -> this.refreshLibraryFromDisk());
        refreshButton.tooltip(MCKeys.BTN_REFRESH_TIP);

        UIButton folderButton = new UIButton(MCKeys.BTN_OPEN_FOLDER, (b) -> UIUtils.openFolder(this.store.getRootDir()));
        folderButton.tooltip(MCKeys.BTN_OPEN_FOLDER_TIP);

        UIElement tools = UI.row(5, 0, 20, importButton, importBbs, refreshButton, folderButton);

        tools.relative(topBar).x(1F, -332).y(1).w(332).h(20);
        topBar.add(this.headerLabel, tools);

        this.left = new UIElement();
        this.left.relative(this).xy(10, 36).w(272).h(1F, -46);

        this.right = new UIElement();
        this.right.relative(this).x(292).y(36).w(1F, -302).h(1F, -46);

        this.add(topBar, this.left, this.right);

        this.buildLeftColumn();
        this.buildRightColumn();

        this.onAppear(() ->
        {
            this.store.reload();

            if (!this.draftDirty)
            {
                this.ensureValidSelection();
            }

            this.ensureDraftForCurrent();
            this.refreshList();
            this.rebuildDetails();
        });

        this.ensureValidSelection();
        this.ensureDraftForCurrent();
        this.setDefaultPlacementForSelected();
        this.refreshList();
        this.rebuildDetails();
    }

    @Override
    public boolean needsBackground()
    {
        return true;
    }

    private void buildLeftColumn()
    {
        this.search = new UITextbox(64, (text) ->
        {
            this.filter.query = text == null ? "" : text;

            if (!this.updatingWidgets)
            {
                this.onFilterChanged();
            }
        });
        this.search.placeholder(MCKeys.SEARCH);
        this.search.relative(this.left).xy(0, 0).w(1F).h(20);

        this.kindFilter = new UICirculate((b) ->
        {
            this.filter.kindIndex = b.getValue();

            if (!this.updatingWidgets)
            {
                this.onFilterChanged();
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
                this.onFilterChanged();
            }));
        this.categoryButton.tooltip(MCKeys.CATEGORY_PICK_TOOLTIP);
        this.categoryButton.relative(this.left).xy(0, 48).w(1F, -78).h(20);

        this.favButton = new UIButton(MCKeys.FILTER_FAVORITES, (b) ->
        {
            this.filter.favoritesOnly = !this.filter.favoritesOnly;
            this.refreshFavButton();
            this.onFilterChanged();
        });
        this.favButton.tooltip(MCKeys.FILTER_FAV_TOOLTIP);
        this.favButton.relative(this.left).x(1F, -72).y(48).w(72).h(20);

        this.sortFilter = new UICirculate((b) ->
        {
            this.filter.sort = PresetSort.byIndex(b.getValue());

            if (!this.updatingWidgets)
            {
                this.onFilterChanged();
            }
        });
        this.sortFilter.addLabel(MCKeys.SORT_DEFAULT);
        this.sortFilter.addLabel(MCKeys.SORT_RECENT_USED);
        this.sortFilter.addLabel(MCKeys.SORT_RECENT_UPDATED);
        this.sortFilter.addLabel(MCKeys.SORT_NAME);
        this.sortFilter.relative(this.left).xy(0, 72).w(1F).h(20);

        this.countLabel = UI.label(IKey.EMPTY, 14, 0x9fb0bd).labelAnchor(0F, 0.5F);
        this.countLabel.relative(this.left).xy(0, 97).w(1F).h(14);

        this.list = new UIScrollView(ScrollDirection.VERTICAL);
        this.list.relative(this.left).xy(0, 116).w(1F).h(1F, -146);
        this.list.column(3).stretch().vertical().height(34);
        this.list.scroll.cancelScrolling();

        UIButton clearFilters = new UIButton(MCKeys.BTN_CLEAR_FILTERS, (b) -> this.clearAllFilters());
        clearFilters.tooltip(MCKeys.BTN_CLEAR_FILTERS_TIP);
        clearFilters.relative(this.left).x(0).y(1F, -24).w(1F).h(20);

        this.left.add(this.search, this.kindFilter, this.categoryButton, this.favButton, this.sortFilter,
            this.countLabel, this.list, clearFilters);

        this.refreshFavButton();
    }

    private void buildRightColumn()
    {
        this.nameLabel = UI.label(MCKeys.EMPTY_SELECTION, 18, 0xffffff).labelAnchor(0F, 0.5F);
        this.nameLabel.relative(this.right).xy(0, 10).w(1F, -120).h(18);

        this.dirtyLabel = UI.label(MCKeys.DRAFT_DIRTY_BADGE, 14, 0xf0c46c).labelAnchor(1F, 0.5F);
        this.dirtyLabel.relative(this.right).x(1F, -106).y(9).w(106).h(14);
        this.dirtyLabel.setVisible(false);

        this.applyButton = new UIButton(MCKeys.BROWSE_APPLY, (b) -> this.applyFromManager(false));
        this.applyButton.color(0x2f7d4f, 0x3c9963);
        this.applyButton.tooltip(MCKeys.MANAGER_APPLY_TIP);

        this.applyCalibrateButton = new UIButton(MCKeys.BROWSE_APPLY_CAL, (b) -> this.applyFromManager(true));
        this.applyCalibrateButton.color(0x2c5d7d, 0x38769e);
        this.applyCalibrateButton.tooltip(MCKeys.BROWSE_APPLY_CAL_TIP);

        UIButton calibrateCurrent = new UIButton(MCKeys.MANAGER_CALIBRATE_CURRENT, (b) -> this.calibrateCurrentLayer());
        calibrateCurrent.tooltip(MCKeys.MANAGER_CALIBRATE_CURRENT_TIP);

        UIButton checkDeps = new UIButton(MCKeys.BTN_CHECK_DEPS, (b) -> this.checkSelectedDependencies());
        checkDeps.tooltip(MCKeys.BTN_CHECK_DEPS_TOOLTIP);

        UIElement bar1 = UI.row(5, 0, 22, this.applyButton, this.applyCalibrateButton, calibrateCurrent, checkDeps);

        bar1.relative(this.right).x(0).y(24).w(1F).h(22);

        this.saveButton = new UIButton(MCKeys.BTN_SAVE, (b) -> this.saveDraft());
        this.saveButton.tooltip(MCKeys.MANAGER_SAVE_TIP);

        UIButton duplicate = new UIButton(MCKeys.BTN_DUPLICATE, (b) -> this.duplicateSelected());
        UIButton export = new UIButton(MCKeys.BTN_EXPORT, (b) -> this.exportSelected());
        export.tooltip(MCKeys.BTN_EXPORT_TOOLTIP);

        UIButton exportBbs = new UIButton(MCKeys.BTN_EXPORT_BBS_SHORT, (b) -> this.exportBbsReplay());
        exportBbs.tooltip(MCKeys.BTN_EXPORT_BBS_TOOLTIP);

        UIButton delete = new UIButton(MCKeys.BTN_DELETE, (b) -> this.confirmDelete());
        delete.color(0x8c2f2f, 0xa83d3d);

        UIElement bar2 = UI.row(5, 0, 20, this.saveButton, duplicate, export, exportBbs, delete);

        bar2.relative(this.right).x(0).y(50).w(1F).h(20);

        this.statusLine1 = UI.label(IKey.EMPTY, 15, 0x9fd0a8).labelAnchor(0F, 0.5F);
        this.statusLine2 = UI.label(IKey.EMPTY, 14, 0x9fb0bd).labelAnchor(0F, 0.5F);
        this.statusLine1.relative(this.right).x(0).y(80).w(1F).h(15);
        this.statusLine2.relative(this.right).x(0).y(97).w(1F).h(14);

        this.details = new UIScrollView(ScrollDirection.VERTICAL);
        this.details.relative(this.right).x(0).y(118).w(1F).h(1F, -128);
        this.details.column(4).stretch().vertical().height(20);
        this.details.scroll.cancelScrolling();

        this.right.add(this.nameLabel, this.dirtyLabel, bar1, bar2, this.statusLine1, this.statusLine2, this.details);
    }

    /* ------------------------------------------------------------ filters & list */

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
        this.onFilterChanged();
    }

    private void revealInList()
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

    private void onFilterChanged()
    {
        List<PresetEntry> entries = this.filter.apply(this.store);

        if (!this.draftDirty)
        {
            if (entries.isEmpty())
            {
                this.selectedId = "";
            }
            else if (!containsId(entries, this.selectedId))
            {
                this.selectedId = entries.get(0).id;
                this.targetEntityId = "";
            }

            this.ensureDraftForCurrent();
            this.setDefaultPlacementForSelected();
            this.rebuildDetails();
        }

        this.refreshList();

        if (this.draftDirty && !containsId(entries, this.selectedId) && !this.selectedId.isEmpty())
        {
            this.setStatus(MCKeys.DRAFT_FILTERED_HINT.get(), MCKeys.BTN_CLEAR_FILTERS.get() + "  ·  " + MCKeys.MANAGER_SAVE_TIP.get(), 0xf0c46c);
        }
    }

    private void ensureValidSelection()
    {
        List<PresetEntry> all = this.store.all();

        if (this.store.get(this.selectedId) == null)
        {
            this.selectedId = all.isEmpty() ? "" : all.get(0).id;
            this.targetEntityId = "";
        }
    }

    private void ensureDraftForCurrent()
    {
        if (this.draft != null && this.draftId.equals(this.selectedId))
        {
            return;
        }

        PresetEntry saved = this.store.get(this.selectedId);

        if (saved == null)
        {
            this.draft = null;
            this.draftId = "";
            this.draftTags = "";
            this.draftDirty = false;

            return;
        }

        this.draft = saved.copy();
        this.draftId = saved.id;
        this.draftTags = String.join(", ", saved.tags);
        this.draftDirty = false;
    }

    private void refreshLibraryFromDisk()
    {
        UIContext context = this.getContext();

        if (this.draftDirty)
        {
            UIConfirmOverlayPanel confirm = new UIConfirmOverlayPanel(MCKeys.CONFIRM_DISCARD_TITLE,
                MCKeys.CONFIRM_DISCARD_RELOAD_TEXT, (ok) ->
            {
                if (Boolean.TRUE.equals(ok))
                {
                    this.draftDirty = false;
                    this.draft = null;
                    this.doReloadLibrary();
                }
            });

            if (context != null)
            {
                UIOverlay.addOverlay(context, confirm, 350, 160);
            }

            return;
        }

        this.doReloadLibrary();
    }

    private void doReloadLibrary()
    {
        this.store.reload();
        this.ensureValidSelection();
        this.draft = null;
        this.draftDirty = false;
        this.ensureDraftForCurrent();
        this.refreshList();
        this.setDefaultPlacementForSelected();
        this.rebuildDetails();
        this.setStatus(MCKeys.MSG_STORE_RELOADED.get(), "", 0x9fd0a8);
    }

    private void refreshList()
    {
        List<PresetEntry> entries = this.filter.apply(this.store);

        this.headerLabel.label = PresetUi.key(MCKeys.MANAGER_TITLE.get() + "  ·  "
            + String.format(MCKeys.COUNT_SUMMARY_FORMAT.get(), entries.size(), this.store.size()));
        this.countLabel.label = PresetUi.key(String.format(MCKeys.COUNT_SUMMARY_FORMAT.get(), entries.size(), this.store.size()));

        this.list.removeAll();
        this.rows.clear();

        if (entries.isEmpty())
        {
            this.list.add(UI.label(this.store.size() == 0 ? MCKeys.EMPTY_LIBRARY : MCKeys.BROWSE_EMPTY, 20, 0xb0bec8));
            this.list.resize();
            this.refreshDraftIndicator();

            return;
        }

        for (PresetEntry entry : entries)
        {
            final String id = entry.id;
            PresetPrecheck.Result pre = PresetPrecheck.check(entry);
            PresetListRow row = new PresetListRow(() -> this.attemptSelect(id));

            row.entryId = id;
            row.setRow(PresetUi.rowTitle(entry), PresetUi.rowSubtitle(entry, pre), id.equals(this.selectedId), pre.invalidSlotBinding);
            this.rows.add(row);
            this.list.add(row);
        }

        this.list.resize();
        this.refreshDraftIndicator();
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

    private void attemptSelect(String id)
    {
        if (id.equals(this.selectedId))
        {
            return;
        }

        if (this.draftDirty && this.draft != null)
        {
            UIContext context = this.getContext();

            if (context != null)
            {
                UIConfirmOverlayPanel confirm = new UIConfirmOverlayPanel(MCKeys.CONFIRM_DISCARD_TITLE,
                    MCKeys.CONFIRM_DISCARD_TEXT, (ok) ->
                {
                    if (Boolean.TRUE.equals(ok))
                    {
                        this.draftDirty = false;
                        this.performSelect(id);
                    }
                    else
                    {
                        this.refreshRowHighlights();
                    }
                });

                UIOverlay.addOverlay(context, confirm, 350, 150);

                return;
            }
        }

        this.performSelect(id);
    }

    private void performSelect(String id)
    {
        this.selectedId = id;
        this.targetEntityId = "";
        this.draft = null;
        this.draftDirty = false;
        this.ensureDraftForCurrent();
        this.refreshRowHighlights();
        this.setDefaultPlacementForSelected();
        this.rebuildDetails();

        PresetEntry entry = this.store.get(id);

        this.setStatus(MCKeys.MANAGER_SELECTED_HINT.get(), entry != null ? PresetUi.kindLabel(entry) : "", 0x9fb0bd);
    }

    /* ------------------------------------------------------------ right details */

    private void markDirty()
    {
        if (this.fillingForm)
        {
            return;
        }

        this.draftDirty = true;
        this.refreshDraftIndicator();
    }

    private void refreshDraftIndicator()
    {
        if (this.dirtyLabel == null || this.saveButton == null)
        {
            return;
        }

        this.dirtyLabel.setVisible(this.draftDirty);
        this.saveButton.color(this.draftDirty ? 0x2f7d4f : 0x3b4652, this.draftDirty ? 0x3c9963 : 0x4d5b68);
    }

    private void rebuildDetails()
    {
        this.details.removeAll();
        this.fillingForm = true;

        PresetEntry saved = this.store.get(this.selectedId);

        this.ensureDraftForCurrent();

        if (saved == null || this.draft == null)
        {
            this.nameLabel.label = MCKeys.EMPTY_SELECTION;
            this.applyButton.setEnabled(false);
            this.applyCalibrateButton.setEnabled(false);
            this.saveButton.setEnabled(false);

            this.details.add(UI.label(MCKeys.EMPTY_SELECTION, 20, 0xb0bec8));
            this.details.add(UI.label(MCKeys.MANAGER_EMPTY_CTA, 18, 0x9fd0a8));
            this.details.resize();
            this.refreshDraftIndicator();
            this.fillingForm = false;

            return;
        }

        this.applyButton.setEnabled(true);
        this.applyCalibrateButton.setEnabled(true);
        this.saveButton.setEnabled(true);

        final PresetEntry draft = this.draft;
        PresetPrecheck.Result pre = PresetPrecheck.check(saved);

        this.nameLabel.label = PresetUi.key(PresetUi.rowTitle(saved));

        /* Overview stats. */
        this.details.add(UI.label(MCKeys.MANAGER_TAB_OVERVIEW, 18, 0x8fd3ff));
        this.details.add(info(MCKeys.META_KIND.get() + ": " + PresetUi.kindLabel(saved)));
        this.details.add(info(MCKeys.META_DURATION.get() + ": " + PresetUi.formatDuration(pre.durationTicks)));
        this.details.add(info(MCKeys.META_CAMERAS.get() + ": " + pre.cameraCount + "   ·   " + MCKeys.META_CHARACTERS.get() + ": " + pre.characterCount));
        this.details.add(info(MCKeys.META_KEYS.get() + ": " + pre.cameraKeyframes + " (镜头)  ·  " + pre.replayKeyframes + " (角色轨道)"));

        if (saved.kind == PresetKind.SCENE)
        {
            this.details.add(info(saved.isEntityRooted() ? MCKeys.META_ENTITY_ROOTED.get() : MCKeys.META_ROOT_WORLD.get()));

            int bound = saved.primaryBoundSlot();

            if (bound >= 0 && bound < pre.characterCount)
            {
                String label = saved.characterLabel(bound);

                this.details.add(info(MCKeys.META_BOUND_CHARACTER.get() + ": " + (label != null ? label : "#" + bound)));
            }
        }

        if (pre.invalidSlotBinding)
        {
            this.details.add(UI.label(MCKeys.PRECHECK_SLOT_ERROR, 16, 0xff8787));
        }

        if (pre.staticCamera && pre.cameraCount > 0)
        {
            this.details.add(UI.label(MCKeys.PRECHECK_STATIC_CAMERA, 16, 0xf0c46c));
        }

        this.details.add(info(MCKeys.META_CREATED.get() + ": " + PresetUi.formatTime(saved.createdAt)
            + "   " + MCKeys.META_UPDATED.get() + ": " + PresetUi.formatTime(saved.updatedAt)));
        this.details.add(info(MCKeys.META_USAGE.get() + ": " + saved.usageCount
            + "   ·   " + MCKeys.META_HISTORY.get() + ": " + this.store.historyCount(saved.id)));

        if (saved.source != null && !saved.source.isEmpty())
        {
            this.details.add(info(MCKeys.META_SOURCE.get() + ": " + saved.source));
        }

        this.details.add(info(MCKeys.META_ID.get() + ": " + saved.id));

        /* Placement parameters for the fixed Apply buttons above. */
        this.details.add(UI.label(MCKeys.MANAGER_PLACE_SECTION, 18, 0x8fd3ff));

        this.placeTrackX = placeTrack(0);
        this.placeTrackY = placeTrack(1);
        this.placeTrackZ = placeTrack(2);
        this.syncPlacementTrackpads();

        this.details.add(UI.row(4, 0, 20, this.placeTrackX, this.placeTrackY, this.placeTrackZ));

        UIButton fromCamera = new UIButton(MCKeys.BROWSE_PLACE_CAMERA, (b) -> this.applyPlacementPreset(0));
        UIButton fromPlayer = new UIButton(MCKeys.BROWSE_PLACE_PLAYER, (b) -> this.applyPlacementPreset(1));
        UIButton fromAhead = new UIButton(MCKeys.BROWSE_PLACE_AHEAD, (b) -> this.applyPlacementPreset(2));
        UIButton zero = new UIButton(MCKeys.BROWSE_PLACE_ZERO, (b) -> this.applyPlacementPreset(3));

        this.details.add(UI.row(3, 0, 20, fromCamera, fromPlayer, fromAhead, zero));

        if (pre.legacyNeedsEntity)
        {
            this.details.add(UI.label(MCKeys.META_NEEDS_ENTITY, 14, 0xf0c46c));

            Film film = this.currentFilm();
            String label = this.targetEntityId.isEmpty()
                ? MCKeys.BROWSE_NO_ENTITY.get()
                : PresetUi.replayName(film, this.targetEntityId);
            UIButton bind = new UIButton(PresetUi.key(MCKeys.BROWSE_BIND_BUTTON.get() + ": " + label), (b) ->
            {
                Film currentFilm = this.currentFilm();

                if (currentFilm == null)
                {
                    UIFilmPanel panel = this.filmPanel();

                    this.setStatus(MCKeys.BROWSE_NO_FILM.get(), MCKeys.NO_FILM_OPEN_IN_MANAGER_HINT.get(), 0xff7b7b);
                    this.offerOpenFilmPanel(panel, MCKeys.GO_FILM_CONFIRM_TEXT);

                    return;
                }

                if (currentFilm.replays.getList().isEmpty())
                {
                    this.setStatus(MCKeys.MSG_NO_REPLAYS_IN_FILM.get(), MCKeys.CAL_SELECT_LAYER_HINT.get(), 0xf0c46c);
                    return;
                }

                PresetUi.pickReplay(this.getContext(), currentFilm, MCKeys.BROWSE_BIND_BUTTON.get(), (id) ->
                {
                    this.targetEntityId = id;
                    this.rebuildDetails();
                });
            });

            bind.tooltip(MCKeys.BROWSE_BIND_TOOLTIP);
            this.details.add(bind);
        }

        UIToggle playToggle = new UIToggle(MCKeys.BROWSE_AUTOPLAY, this.autoPlay, (t) -> this.autoPlay = t.getValue());

        playToggle.tooltip(MCKeys.BROWSE_AUTOPLAY_TIP);
        this.details.add(playToggle);

        /* Metadata editor (save button fixed above in bar 2). */
        this.details.add(UI.label(MCKeys.MANAGER_EDIT_SECTION, 18, 0x8fd3ff));
        this.details.add(UI.label(MCKeys.META_NAME));
        this.details.add(this.textbox(100, draft.name, (t) -> draft.name = t));

        this.details.add(UI.label(MCKeys.META_CATEGORY));
        this.details.add(this.textbox(120, draft.category, (t) -> draft.category = t));

        this.details.add(UI.label(MCKeys.META_TAGS));
        this.details.add(this.textbox(200, this.draftTags, (t) -> this.draftTags = t));

        this.details.add(UI.label(MCKeys.META_DESCRIPTION));
        this.details.add(this.textbox(300, draft.description, (t) -> draft.description = t));

        this.details.add(new UIToggle(MCKeys.META_FAVORITE, draft.favorite, (t) ->
        {
            draft.favorite = t.getValue();
            this.markDirty();
        }));

        this.details.resize();
        this.syncPlacementTrackpads();
        this.refreshDraftIndicator();
        this.fillingForm = false;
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

    private void setDefaultPlacementForSelected()
    {
        PresetEntry entry = this.store.get(this.selectedId);
        Vec3 placement = PresetUi.defaultPlacement(this.filmPanel(), entry);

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

    private void applyPlacementPreset(int mode)
    {
        Camera camera = this.filmPanel() != null ? this.filmPanel().getCamera() : null;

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
            Vec3 ahead = PresetUi.placementAhead(camera, 4D);

            this.placeX = ahead.x;
            this.placeY = ahead.y;
            this.placeZ = ahead.z;
        }
        else
        {
            this.placeX = 0D;
            this.placeY = 0D;
            this.placeZ = 0D;
        }

        this.syncPlacementTrackpads();
    }

    private UITextbox textbox(int max, String value, Consumer<String> setter)
    {
        UITextbox box = new UITextbox(max, (text) ->
        {
            setter.accept(text == null ? "" : text);
            this.markDirty();
        });

        box.setText(value == null ? "" : value);

        return box;
    }

    private UILabel info(String text)
    {
        return UI.label(IKey.constant(text), 18, 0xb8c6d0);
    }

    private void setStatus(String line1, String line2, int color)
    {
        this.statusLine1.label = IKey.constant(line1 == null ? "" : line1);
        this.statusLine1.color(color, false);
        this.statusLine2.label = IKey.constant(line2 == null ? "" : line2);
        this.statusLine2.color(color == 0xff7b7b ? color : 0x9fb0bd, false);
    }

    private UIFilmPanel filmPanel()
    {
        return this.dashboard == null ? null : this.dashboard.getPanel(UIFilmPanel.class);
    }

    private Film currentFilm()
    {
        UIFilmPanel panel = this.filmPanel();

        return panel == null ? null : panel.getData();
    }

    /* ------------------------------------------------------------ metadata actions */

    private void saveDraft()
    {
        PresetEntry saved = this.store.get(this.selectedId);
        UIContext context = this.getContext();

        if (saved == null || this.draft == null || !this.draftId.equals(saved.id))
        {
            return;
        }

        if (this.draft.name == null || this.draft.name.trim().isEmpty())
        {
            this.setStatus(MCKeys.MSG_NAME_EMPTY.get(), MCKeys.MANAGER_NAME_RULE.get(), 0xf0c46c);
            PresetUi.notify(context, true, MCKeys.MSG_NAME_EMPTY.get());

            return;
        }

        PresetEntry candidate = saved.copy();

        candidate.name = this.draft.name.trim();
        candidate.description = this.draft.description == null ? "" : this.draft.description.trim();
        candidate.category = this.draft.category == null ? "" : this.draft.category.trim();
        candidate.favorite = this.draft.favorite;
        candidate.tags.clear();
        candidate.tags.addAll(PresetEntry.parseTags(this.draftTags));

        if (this.store.save(candidate))
        {
            this.draft = null;
            this.draftDirty = false;
            this.ensureDraftForCurrent();
            this.refreshList();
            this.rebuildDetails();
            this.setStatus(MCKeys.MSG_SAVED.get(), "", 0x9fd0a8);
            PresetUi.notify(context, false, MCKeys.MSG_SAVED.get());
        }
        else
        {
            this.setStatus(MCKeys.MSG_STORE_ERROR.get(), MCKeys.SAVE_FAILED_DRAFT_KEPT.get(), 0xff7b7b);
            PresetUi.notify(context, true, MCKeys.MSG_STORE_ERROR.get());
        }
    }

    private void duplicateSelected()
    {
        PresetEntry saved = this.store.get(this.selectedId);

        if (saved == null)
        {
            return;
        }

        PresetEntry copy = this.store.duplicate(saved.id, " (" + MCKeys.MSG_COPY_SUFFIX.get() + ")");

        if (copy == null)
        {
            this.setStatus(MCKeys.MSG_STORE_ERROR.get(), MCKeys.DUPLICATE_FAILED_HINT.get(), 0xff7b7b);
            PresetUi.notify(this.getContext(), true, MCKeys.MSG_STORE_ERROR.get());

            return;
        }

        this.attemptSelect(copy.id);
        this.setStatus(MCKeys.MSG_DUPLICATED.get(), copy.name, 0x9fd0a8);
    }

    private void exportSelected()
    {
        PresetEntry saved = this.store.get(this.selectedId);

        if (saved == null)
        {
            return;
        }

        File file = this.store.export(saved.id);

        if (file != null)
        {
            this.setStatus(MCKeys.MSG_EXPORTED.get() + " → " + file.getName(), file.getParent(), 0x9fd0a8);
            PresetUi.notify(this.getContext(), false, MCKeys.MSG_EXPORTED.get() + ": " + file.getName());
            UIUtils.openFolder(this.store.getExportsDir());
        }
        else
        {
            this.setStatus(MCKeys.MSG_EXPORT_FAILED.get(), MCKeys.MSG_STORE_ERROR.get(), 0xff7b7b);
            PresetUi.notify(this.getContext(), true, MCKeys.MSG_EXPORT_FAILED.get());
        }
    }

    private void exportBbsReplay()
    {
        PresetEntry saved = this.store.get(this.selectedId);

        if (saved == null)
        {
            return;
        }

        File file = this.store.exportBbsReplay(saved.id);

        if (file != null)
        {
            this.setStatus(MCKeys.MSG_EXPORTED.get() + " → " + file.getName(), file.getParent(), 0x9fd0a8);
            PresetUi.notify(this.getContext(), false, MCKeys.MSG_EXPORTED.get() + ": " + file.getName());
            UIUtils.openFolder(this.store.getExportsDir());
        }
        else
        {
            this.setStatus(MCKeys.MSG_EXPORT_FAILED.get(), MCKeys.EXPORT_BBS_ONLY_CHARACTERS.get(), 0xf0c46c);
            PresetUi.notify(this.getContext(), true, MCKeys.EXPORT_BBS_ONLY_CHARACTERS.get());
        }
    }

    private void confirmDelete()
    {
        PresetEntry saved = this.store.get(this.selectedId);

        if (saved == null)
        {
            return;
        }

        final String id = saved.id;
        final String name = saved.name;

        UIConfirmOverlayPanel confirm = new UIConfirmOverlayPanel(MCKeys.CONFIRM_DELETE_TITLE,
            IKey.constant(MCKeys.CONFIRM_DELETE_TEXT.get().replace("%s", name)), (result) ->
        {
            if (!Boolean.TRUE.equals(result))
            {
                return;
            }

            if (this.store.delete(id))
            {
                this.draftDirty = false;
                this.draft = null;
                this.selectedId = "";
                this.ensureValidSelection();
                this.ensureDraftForCurrent();
                this.refreshList();
                this.setDefaultPlacementForSelected();
                this.rebuildDetails();
                this.setStatus(MCKeys.MSG_DELETED.get(), MCKeys.MSG_DELETE_TRASH_HINT.get(), 0x9fd0a8);
                PresetUi.notify(this.getContext(), false, MCKeys.MSG_DELETED.get());
            }
            else
            {
                this.setStatus(MCKeys.MSG_DELETE_FAILED.get(), MCKeys.MSG_STORE_ERROR.get(), 0xff7b7b);
                PresetUi.notify(this.getContext(), true, MCKeys.MSG_DELETE_FAILED.get());
            }
        });

        if (this.getContext() != null)
        {
            UIOverlay.addOverlay(this.getContext(), confirm, 320, 145);
        }
    }

    /* ------------------------------------------------------------ apply & calibration */

    private void applyFromManager(boolean andCalibrate)
    {
        PresetEntry entry = this.store.get(this.selectedId);
        UIContext context = this.getContext();
        UIFilmPanel filmPanel = this.filmPanel();

        if (entry == null)
        {
            this.setStatus(MCKeys.EMPTY_SELECTION.get(), "", 0xf0c46c);

            return;
        }

        if (filmPanel == null || filmPanel.getData() == null)
        {
            this.setStatus(MCKeys.BROWSE_NO_FILM.get(), MCKeys.NO_FILM_OPEN_IN_MANAGER_HINT.get(), 0xff7b7b);
            PresetUi.notify(context, true, MCKeys.BROWSE_NO_FILM.get());
            this.offerOpenFilmPanel(filmPanel, MCKeys.GO_FILM_CONFIRM_TEXT);

            return;
        }

        PresetPrecheck.Result pre = PresetPrecheck.check(entry);

        if (pre.blockingWithoutFilmTarget())
        {
            String reason = pre.invalidSlotBinding ? MCKeys.PRECHECK_SLOT_ERROR.get() : MCKeys.PRECHECK_STRUCTURE_ERROR.get();

            this.setStatus(reason, MCKeys.PRECHECK_FIX_HINT.get(), 0xff7b7b);
            PresetUi.notify(context, true, reason);

            return;
        }

        if (pre.legacyNeedsEntity && this.targetEntityId.isEmpty())
        {
            this.setStatus(MCKeys.BROWSE_ENTITY_NEEDED.get(), MCKeys.LEGACY_AUTO_CONTINUE_HINT.get(), 0xf0c46c);
            PresetUi.pickReplay(context, filmPanel.getData(), MCKeys.BROWSE_BIND_BUTTON.get(), (id) ->
            {
                this.targetEntityId = id;
                this.rebuildDetails();
                this.applyFromManager(andCalibrate);
            });

            return;
        }

        PresetDependencies.Report report = PresetDependencies.analyze(entry);

        if (!report.ok())
        {
            if (context != null)
            {
                UIOverlay.addOverlay(context, new UIDependencyOverlay(entry, this.store,
                    () -> this.doApplyInFilm(andCalibrate), this::refreshAfterDependencyFix), 440, 0.74F);
            }

            return;
        }

        this.doApplyInFilm(andCalibrate);
    }

    private void doApplyInFilm(boolean andCalibrate)
    {
        PresetEntry entry = this.store.get(this.selectedId);
        UIFilmPanel filmPanel = this.filmPanel();
        UIContext context = this.getContext() != null ? this.getContext() : (filmPanel != null ? filmPanel.getContext() : null);

        if (entry == null || filmPanel == null || filmPanel.getData() == null)
        {
            PresetUi.notify(context, true, MCKeys.BROWSE_NO_FILM.get());

            return;
        }

        try
        {
            /* Switch dashboard onto the film editor first so enterEditing() attaches the runner
             * to the global CameraController before PresetUi positions the playhead and starts playback. */
            if (this.dashboard.getPanels().panel != filmPanel)
            {
                this.dashboard.setPanel(filmPanel);
            }

            PresetUi.ApplyOptions options = new PresetUi.ApplyOptions();

            options.placement = new Vec3(this.placeX, this.placeY, this.placeZ);
            options.tick = Math.max(0, filmPanel.getCursor());
            options.targetEntityId = this.targetEntityId;
            options.autoPlay = andCalibrate ? false : this.autoPlay;
            options.switchToCameraPov = true;

            PresetUi.ApplyOutcome outcome = PresetUi.applyWithOptions(filmPanel, entry, options);

            this.store.touch(entry.id);

            String summary = PresetUi.formatApplySummary(entry, outcome);

            PresetUi.notify(context, false, summary);

            if (andCalibrate && outcome.mainClip != null)
            {
                UIContext overlayContext = filmPanel.getContext() != null ? filmPanel.getContext() : context;

                if (overlayContext != null)
                {
                    UIOverlay.addOverlay(overlayContext, new UICalibrationOverlay(filmPanel, outcome.mainClip), 580, 0.86F);
                }
            }
        }
        catch (Exception e)
        {
            MovableCameraClientAddon.LOGGER.error("Manager preset apply failed for {}: {}", entry.id, e.toString(), e);

            String reason = MCKeys.BROWSE_APPLY_FAILED.get() + ": " + PresetUi.errorText(e);

            PresetUi.notify(context, true, reason);

            /* If still on manager, also surface persistently in its banner. */
            if (this.getContext() != null)
            {
                this.setStatus(reason, MCKeys.APPLY_ERROR_RECOVERY_HINT.get(), 0xff7b7b);
            }
        }
    }

    private void calibrateCurrentLayer()
    {
        UIFilmPanel filmPanel = this.filmPanel();
        UIContext context = this.getContext();

        if (filmPanel == null || filmPanel.getData() == null)
        {
            this.setStatus(MCKeys.BROWSE_NO_FILM.get(), MCKeys.NO_FILM_OPEN_IN_MANAGER_HINT.get(), 0xff7b7b);
            this.offerOpenFilmPanel(filmPanel, MCKeys.GO_FILM_CONFIRM_TEXT);

            return;
        }

        MovableCameraClip clip = PresetUi.selectedMovableClip(filmPanel.cameraEditor);

        if (clip == null)
        {
            this.setStatus(MCKeys.BROWSE_CAPTURE_NEED_CLIP.get(), MCKeys.CAL_SELECT_LAYER_HINT.get(), 0xf0c46c);
            PresetUi.notify(context, true, MCKeys.BROWSE_CAPTURE_NEED_CLIP.get());

            if (context != null)
            {
                UIConfirmOverlayPanel confirm = new UIConfirmOverlayPanel(MCKeys.CAL_TITLE,
                    MCKeys.CAL_GO_EDITOR_CONFIRM_TEXT, (ok) ->
                {
                    if (Boolean.TRUE.equals(ok) && this.dashboard != null)
                    {
                        this.dashboard.setPanel(filmPanel);
                    }
                });

                UIOverlay.addOverlay(context, confirm, 360, 150);
            }

            return;
        }

        if (this.dashboard.getPanels().panel != filmPanel)
        {
            this.dashboard.setPanel(filmPanel);
        }

        UIContext overlayContext = filmPanel.getContext() != null ? filmPanel.getContext() : context;

        if (overlayContext != null)
        {
            UIOverlay.addOverlay(overlayContext, new UICalibrationOverlay(filmPanel, clip), 580, 0.86F);
        }
    }

    private void offerOpenFilmPanel(UIFilmPanel filmPanel, IKey message)
    {
        UIContext context = this.getContext();

        if (context == null || filmPanel == null)
        {
            return;
        }

        UIConfirmOverlayPanel confirm = new UIConfirmOverlayPanel(MCKeys.MANAGER_TITLE, message, (ok) ->
        {
            if (Boolean.TRUE.equals(ok) && this.dashboard != null)
            {
                this.dashboard.setPanel(filmPanel);
            }
        });

        UIOverlay.addOverlay(context, confirm, 360, 150);
    }

    /* ------------------------------------------------------------ import / dependencies */

    private void importPresets()
    {
        this.store.getImportsDir().mkdirs();

        List<String> failures = new ArrayList<>();
        List<PresetEntry> imported = this.store.importFromFolder(failures);

        if (imported.isEmpty() && failures.isEmpty())
        {
            String msg = MCKeys.MSG_IMPORT_NONE.get();

            this.setStatus(msg, MCKeys.IMPORT_FOLDER_GUIDE.get(), 0xf0c46c);
            PresetUi.notify(this.getContext(), false, msg);
            UIUtils.openFolder(this.store.getImportsDir());

            return;
        }

        this.finishImport(imported, failures);
    }

    private void importBbsPresets()
    {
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

            if (imported.isEmpty() && failures.isEmpty())
            {
                String msg = MCKeys.MSG_IMPORT_BBS_NONE.get();

                this.setStatus(msg, MCKeys.IMPORT_BBS_NONE_HINT.get(), 0xf0c46c);
                PresetUi.notify(this.getContext(), false, msg);
                this.refreshList();
                this.rebuildDetails();

                return;
            }

            this.finishImport(imported, failures);
        }
        catch (Exception e)
        {
            MovableCameraClientAddon.LOGGER.error("BBS preset import failed in manager", e);
            this.setStatus(MCKeys.MSG_STORE_ERROR.get() + ": " + PresetUi.errorText(e), "", 0xff7b7b);
            PresetUi.notify(this.getContext(), true, MCKeys.MSG_STORE_ERROR.get());
        }
    }

    private void finishImport(List<PresetEntry> imported, List<String> failures)
    {
        if (!imported.isEmpty())
        {
            this.revealInList();
            this.draftDirty = false;
            this.draft = null;
            this.selectedId = imported.get(0).id;
            this.targetEntityId = "";
            this.ensureDraftForCurrent();
            this.setDefaultPlacementForSelected();
        }

        this.refreshList();
        this.rebuildDetails();

        String mainLine = imported.isEmpty() ? MCKeys.MSG_IMPORT_FAILED_ALL.get() : MCKeys.MSG_IMPORTED.get() + ": " + imported.size();
        String detail = failures.isEmpty() ? "" : MCKeys.MSG_SKIPPED_FAILED_COUNT.get().replace("%s", String.valueOf(failures.size())) + " — " + failures.get(0);

        if (!failures.isEmpty() && detail.length() > 180)
        {
            detail = detail.substring(0, 180);
        }

        int color = imported.isEmpty() ? 0xff7b7b : failures.isEmpty() ? 0x9fd0a8 : 0xf0c46c;

        this.setStatus(mainLine, detail, color);
        PresetUi.notify(this.getContext(), imported.isEmpty(), detail.isEmpty() ? mainLine : mainLine + " (" + failures.size() + " failed)");

        if (imported.isEmpty())
        {
            return;
        }

        List<PresetEntry> problematic = new ArrayList<>();

        for (PresetEntry entry : imported)
        {
            if (!PresetDependencies.analyze(entry).ok())
            {
                problematic.add(entry);
            }
        }

        if (!problematic.isEmpty())
        {
            PresetUi.notify(this.getContext(), true, MCKeys.MSG_IMPORT_DEPS.get().replace("%s", String.valueOf(problematic.size())));
            this.showDependencyQueue(problematic, 0);
        }
    }

    private void showDependencyQueue(List<PresetEntry> entries, int index)
    {
        if (index >= entries.size() || this.getContext() == null)
        {
            return;
        }

        final int next = index + 1;
        PresetEntry entry = this.store.get(entries.get(index).id);

        if (entry == null)
        {
            this.showDependencyQueue(entries, next);

            return;
        }

        UIOverlay.addOverlay(this.getContext(), new UIDependencyOverlay(entry, this.store,
            () -> this.showDependencyQueue(entries, next), this::refreshAfterDependencyFix), 440, 0.74F);
    }

    private void checkSelectedDependencies()
    {
        PresetEntry saved = this.store.get(this.selectedId);

        if (saved == null)
        {
            return;
        }

        PresetDependencies.Report report = PresetDependencies.analyze(saved);

        if (report.ok())
        {
            this.setStatus(MCKeys.MSG_DEPS_OK.get(), "", 0x9fd0a8);
            PresetUi.notify(this.getContext(), false, MCKeys.MSG_DEPS_OK.get());

            return;
        }

        this.setStatus(MCKeys.DEP_SUMMARY.get().replace("%s", String.valueOf(report.issues.size())),
            MCKeys.PRECHECK_FIX_HINT.get(), 0xf0b36a);

        if (this.getContext() != null)
        {
            UIOverlay.addOverlay(this.getContext(), new UIDependencyOverlay(saved, this.store, null, this::refreshAfterDependencyFix), 440, 0.74F);
        }
    }

    private void refreshAfterDependencyFix()
    {
        this.draft = null;
        this.draftDirty = false;
        this.ensureDraftForCurrent();
        this.refreshList();
        this.rebuildDetails();
        this.setStatus(MCKeys.DEP_REBOUND.get(), "", 0x9fd0a8);
    }
}
