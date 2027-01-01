package com.movablecamera.client;

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.preset.MovableCameraSettings;
import com.movablecamera.preset.PresetDependencies;
import com.movablecamera.preset.PresetEntry;
import com.movablecamera.preset.PresetKind;
import com.movablecamera.preset.PresetPrecheck;
import com.movablecamera.preset.PresetSort;
import com.movablecamera.preset.PresetStore;
import com.movablecamera.preset.LibraryListPresentation;
import com.movablecamera.preset.ScenePresets;
import com.movablecamera.preset.StoreListenerBinding;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.UIScreen;
import mchorse.bbs_mod.ui.framework.elements.IUITreeEventListener;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIConfirmOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.ScrollDirection;
import mchorse.bbs_mod.ui.utils.UI;

import java.util.ArrayList;
import java.util.List;

/**
 * The full preset library section embedded directly inside BBS's own settings page (left-column
 * section "预设库" of the movablecamera module). Replaces the old bottom-dashboard preset panel and
 * bottom-of-clip preset rows.
 *
 * <p>Primary job is loading presets through the non-committal bird's-eye placement stage: nothing
 * touches the film until the user clicks Confirm inside that stage.</p>
 */
public class UIPresetLibrarySettingsView extends UIElement implements IUITreeEventListener
{
    private final PresetStore store = MovableCameraStore.get();
    private final PresetUi.QueryFilter filter = new PresetUi.QueryFilter();

    private final UITextbox search;
    private final UICirculate kindFilter;
    private final UIButton favButton;
    private final UIScrollView list;
    private final UILabel infoLabel;
    private final UITextbox nameBox;

    private final UILabel statusLine1;
    private final UILabel statusLine2;
    private UIButton favoriteButton;

    private final List<PresetListRow> rows = new ArrayList<>();
    private final StoreListenerBinding storeBinding;
    private boolean listening;
    private LibraryListPresentation.Hint lastRenderedHint;

    private String selectedId = "";
    private String legacyTargetId = "";
    private String nameDraft = "";
    private boolean updatingFilter;

    public UIPresetLibrarySettingsView()
    {
        this.h(428);

        UILabel header = UI.label(MCKeys.LIB_VIEW_HEADER, 16, 0x8fd3ff).labelAnchor(0F, 0.5F);

        header.relative(this).xy(0, 8).w(1F).h(16);

        this.search = new UITextbox(64, (text) ->
        {
            this.filter.query = text == null ? "" : text;

            if (!this.updatingFilter)
            {
                this.refreshList();
            }
        });
        this.search.placeholder(MCKeys.BROWSE_SEARCH);
        this.search.relative(this).xy(0, 20).w(1F, -74).h(20);

        UIButton refresh = new UIButton(MCKeys.BTN_REFRESH, (b) ->
        {
            this.store.reload();
            this.refreshList();
            this.rebuildSelectionInfo();
            this.setStatus(MCKeys.MSG_STORE_RELOADED.get(), "", 0x9fd0a8);
        });
        refresh.relative(this).x(1F, -68).y(20).w(68).h(20);

        this.kindFilter = new UICirculate((b) ->
        {
            this.filter.kindIndex = b.getValue();

            if (!this.updatingFilter)
            {
                this.refreshList();
            }
        });
        this.kindFilter.addLabel(MCKeys.FILTER_ALL);
        this.kindFilter.addLabel(MCKeys.LIB_KIND_CAMERA_SHORT);
        this.kindFilter.addLabel(MCKeys.LIB_KIND_BUNDLE);
        this.kindFilter.addLabel(MCKeys.LIB_KIND_CHARACTER_SHORT);
        this.kindFilter.relative(this).xy(0, 44).w(1F, -78).h(20);

        this.favButton = new UIButton(MCKeys.FILTER_FAVORITES, (b) ->
        {
            this.filter.favoritesOnly = !this.filter.favoritesOnly;
            this.refreshFavButton();
            this.refreshList();
        });
        this.favButton.relative(this).x(1F, -72).y(44).w(72).h(20);

        this.list = new UIScrollView(ScrollDirection.VERTICAL);
        this.list.relative(this).xy(0, 68).w(1F).h(140);
        this.list.column(3).stretch().vertical().height(34);
        this.list.scroll.cancelScrolling();

        this.infoLabel = UI.label(IKey.EMPTY, 15, 0xb8c8d4).labelAnchor(0F, 0.5F);
        this.infoLabel.relative(this).xy(0, 222).w(1F).h(15);

        UIButton place = new UIButton(MCKeys.LIB_PLACE_PREVIEW_BTN, (b) -> this.placeSelected());
        place.color(0x2f7d4f, 0x3c9963);
        place.tooltip(MCKeys.LIB_PLACE_PREVIEW_TIP);
        place.relative(this).x(0).y(242).w(0.62F, -2).h(24);

        UIButton large = new UIButton(MCKeys.LIB_LARGE_BROWSER_BTN, (b) -> this.openLargeBrowser());
        large.tooltip(MCKeys.LIB_LARGE_BROWSER_TIP);
        large.relative(this).x(0.62F, 2).y(242).w(0.38F, -2).h(24);

        UIButton captureLayer = new UIButton(MCKeys.BROWSE_CAPTURE_CAMERA, (b) -> this.captureCurrentLayer());
        captureLayer.relative(this).x(0).y(270).w(0.5F, -2).h(20);

        UIButton captureChars = new UIButton(MCKeys.LIB_CAPTURE_CHARS_SHORT, (b) -> this.openCaptureDialog());
        captureChars.relative(this).x(0.5F, 2).y(270).w(0.5F, -2).h(20);

        this.nameBox = new UITextbox(100, (text) ->
        {
            this.nameDraft = text == null ? "" : text;
        });
        this.nameBox.placeholder(MCKeys.META_NAME);
        this.nameBox.relative(this).x(0).y(294).w(1F, -74).h(20);

        UIButton saveName = new UIButton(MCKeys.BTN_SAVE_NAME_SHORT, (b) -> this.saveName());
        saveName.tooltip(MCKeys.BTN_SAVE_NAME_TIP);
        saveName.relative(this).x(1F, -68).y(294).w(68).h(20);

        UIButton importBtn = new UIButton(MCKeys.BTN_IMPORT, (b) -> this.importFromFolder());
        UIButton importBbs = new UIButton(MCKeys.BTN_IMPORT_BBS_SHORT, (b) -> this.importBbs());
        importBbs.tooltip(MCKeys.BTN_IMPORT_BBS_TOOLTIP);
        UIButton exportBtn = new UIButton(MCKeys.BTN_EXPORT, (b) -> this.exportSelected());

        UIElement importRow = UI.row(4, 0, 20, importBtn, importBbs, exportBtn);

        importRow.relative(this).x(0).y(318).w(1F).h(20);

        UIButton duplicateBtn = new UIButton(MCKeys.BTN_DUPLICATE, (b) -> this.duplicateSelected());
        UIButton depsBtn = new UIButton(MCKeys.LIB_DEPS_SHORT, (b) -> this.checkDeps());
        depsBtn.tooltip(MCKeys.BTN_CHECK_DEPS_TOOLTIP);
        this.favoriteButton = new UIButton(MCKeys.BTN_FAVORITE, (b) -> this.toggleFavorite());
        UIButton deleteBtn = new UIButton(MCKeys.BTN_DELETE, (b) -> this.confirmDelete());
        deleteBtn.color(0x8c2f2f, 0xa83d3d);

        UIElement manageRow = UI.row(4, 0, 20, duplicateBtn, depsBtn, this.favoriteButton, deleteBtn);

        manageRow.relative(this).x(0).y(342).w(1F).h(20);

        UIButton calibrate = new UIButton(MCKeys.MANAGER_CALIBRATE_CURRENT, (b) -> this.calibrateCurrentLayer());
        calibrate.tooltip(MCKeys.MANAGER_CALIBRATE_CURRENT_TIP);
        calibrate.relative(this).x(0).y(366).w(1F).h(20);

        this.statusLine1 = UI.label(IKey.EMPTY, 15, 0x9fd0a8).labelAnchor(0F, 0.5F);
        this.statusLine2 = UI.label(IKey.EMPTY, 14, 0x9fb0bd).labelAnchor(0F, 0.5F);
        this.statusLine1.relative(this).xy(0, 392).w(1F).h(15);
        this.statusLine2.relative(this).xy(0, 410).w(1F).h(14);

        this.add(this.search, this.kindFilter, this.favButton, this.list, this.infoLabel,
            place, large, captureLayer, captureChars, this.nameBox, saveName, importRow, manageRow,
            calibrate, this.statusLine1, this.statusLine2, header);

        this.storeBinding = new StoreListenerBinding(this.store, () ->
        {
            this.refreshList();
            this.rebuildSelectionInfo();
        }, this::isViewAliveInTree);

        this.filter.sort = PresetSort.RECENTLY_UPDATED;
        this.refreshFavButton();
        this.refreshList();
        this.rebuildSelectionInfo();
        this.setStatus(MCKeys.LIB_READY_HINT.get(), "", 0x9fb0bd);
    }

    private void refreshFavButton()
    {
        this.favButton.label = PresetUi.key((this.filter.favoritesOnly ? "★ " : "☆ ") + MCKeys.FILTER_FAVORITES.get());
    }

    @Override
    protected void onAdd(UIElement parent)
    {
        super.onAdd(parent);

        this.listening = true;
        this.attachIfAlive();
    }

    @Override
    protected void onRemove(UIElement parent)
    {
        this.listening = false;
        this.storeBinding.detach();

        super.onRemove(parent);
    }

    @Override
    public void onAddedToTree(UIElement element)
    {
        this.listening = true;
        this.attachIfAlive();
    }

    @Override
    public void onRemovedFromTree(UIElement element)
    {
        this.listening = false;
        this.storeBinding.detach();
    }

    @Override
    public void render(UIContext context)
    {
        if (this.isViewAliveInTree())
        {
            this.listening = true;
            this.storeBinding.attach();
        }
        else
        {
            this.storeBinding.detach();
        }

        super.render(context);
    }

    private void attachIfAlive()
    {
        if (this.listening && isAttachedToLiveTree(this))
        {
            this.storeBinding.attach();
        }
    }

    private boolean isViewAliveInTree()
    {
        return this.listening && isAttachedToLiveTree(this);
    }

    /**
     * Verifies the element is still genuinely inside a live UI root (not merely pointing at a stale
     * parent reference left behind by non-callback removals such as remove(IUIElement)).
     */
    public static boolean isAttachedToLiveTree(UIElement element)
    {
        return element != null
            && element.hasParent()
            && element.getParent().getChildren().contains(element)
            && element.getRoot() != null;
    }

    private void refreshList()
    {
        List<PresetEntry> entries = this.filter.apply(this.store);
        List<String> filteredIds = new ArrayList<>();
        List<String> rowIds = new ArrayList<>();

        for (PresetEntry entry : entries)
        {
            filteredIds.add(entry.id);
        }

        for (PresetListRow row : this.rows)
        {
            rowIds.add(row.entryId);
        }

        LibraryListPresentation.Hint hint = LibraryListPresentation.hintFor(this.store.size(), entries.size());
        String nextSelected = LibraryListPresentation.resolveSelectedId(this.selectedId, filteredIds);
        boolean selectionChanged = !nextSelected.equals(this.selectedId == null ? "" : this.selectedId);

        this.selectedId = nextSelected;

        if (selectionChanged)
        {
            this.legacyTargetId = "";
        }

        /* Only reuse rendered children when the hint state and row ids both match. First render of an
         * empty library has lastRenderedHint == null and therefore always builds the hint label. */
        if (LibraryListPresentation.canReuseRows(hint, this.lastRenderedHint, filteredIds, rowIds))
        {
            this.refreshRowHighlights();

            if (selectionChanged)
            {
                this.rebuildSelectionInfo();
            }

            return;
        }

        this.list.removeAll();
        this.rows.clear();
        this.lastRenderedHint = hint;

        if (hint == LibraryListPresentation.Hint.LIBRARY_EMPTY)
        {
            this.list.add(UI.label(MCKeys.EMPTY_LIBRARY, 20, 0xb0bec8));
            this.list.resize();
            this.rebuildSelectionInfo();

            return;
        }

        if (hint == LibraryListPresentation.Hint.FILTER_EMPTY)
        {
            this.list.add(UI.label(MCKeys.BROWSE_EMPTY, 20, 0xb0bec8));
            this.list.resize();
            this.rebuildSelectionInfo();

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
        this.rebuildSelectionInfo();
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
            this.setStatus(target ? MCKeys.BTN_FAVORITE.get() : MCKeys.BTN_UNFAVORITE.get(), "", 0x9fd0a8);
            this.refreshList();
            this.rebuildSelectionInfo();
        }
        else
        {
            this.setStatus(MCKeys.MSG_FAVORITE_FAILED.get(), MCKeys.MSG_STORE_ERROR.get(), 0xff7b7b);
        }
    }

    private void refreshRowHighlights()
    {
        for (PresetListRow row : this.rows)
        {
            PresetEntry entry = this.store.get(row.entryId);

            if (entry != null)
            {
                PresetPrecheck.Result pre = PresetPrecheck.check(entry);

                row.setRow(PresetUi.rowTitle(entry), PresetUi.rowSubtitle(entry, pre), entry.id.equals(this.selectedId), pre.invalidSlotBinding);
            }
        }
    }

    /** Resets filters so a freshly created/imported id is visible in the list. */
    private void revealSelectionInList()
    {
        if (!this.filter.hasActiveFilters())
        {
            return;
        }

        this.updatingFilter = true;
        this.filter.clear();
        this.search.setText("");
        this.kindFilter.setValue(0);
        this.updatingFilter = false;
        this.refreshFavButton();
    }

    private void select(String id)
    {
        this.selectedId = id;
        this.legacyTargetId = "";
        this.refreshRowHighlights();
        this.rebuildSelectionInfo();
    }

    private void rebuildSelectionInfo()
    {
        PresetEntry entry = this.store.get(this.selectedId);

        this.nameDraft = entry == null ? "" : entry.name;
        this.nameBox.setText(this.nameDraft);

        if (entry == null)
        {
            this.infoLabel.label = MCKeys.EMPTY_SELECTION;
            this.infoLabel.color(0xb8c8d4, false);

            if (this.favoriteButton != null)
            {
                this.favoriteButton.label = MCKeys.BTN_FAVORITE;
                this.favoriteButton.setEnabled(false);
            }

            return;
        }

        if (this.favoriteButton != null)
        {
            this.favoriteButton.setEnabled(true);
            this.favoriteButton.label = entry.favorite ? MCKeys.BTN_UNFAVORITE : MCKeys.BTN_FAVORITE;
        }

        PresetPrecheck.Result pre = PresetPrecheck.check(entry);

        if (pre.staticCamera && pre.cameraCount > 0)
        {
            this.infoLabel.label = MCKeys.PRECHECK_STATIC_CAMERA;
            this.infoLabel.color(0xf0b36a, false);
        }
        else if (pre.characterDrivenMotion && pre.cameraCount > 0)
        {
            this.infoLabel.label = MCKeys.PRECHECK_CHARACTER_MOTION;
            this.infoLabel.color(0x8fd3ff, false);
        }
        else
        {
            this.infoLabel.label = PresetUi.key(PresetUi.kindLabel(entry) + "  ·  " + PresetUi.formatDurationCompact(pre.durationTicks)
                + "  ·  " + MCKeys.META_CAMERAS.get() + " " + pre.cameraCount + " / " + MCKeys.META_CHARACTERS.get() + " " + pre.characterCount);
            this.infoLabel.color(0x9fd89f, false);
        }
    }

    private void setStatus(String line1, String line2, int color)
    {
        this.statusLine1.label = IKey.constant(line1 == null ? "" : line1);
        this.statusLine1.color(color, false);
        this.statusLine2.label = IKey.constant(line2 == null ? "" : line2);
        this.statusLine2.color(color == 0xff7b7b ? color : 0x9fb0bd, false);
    }

    /* ------------------------------------------------------------ placement launch */

    private void placeSelected()
    {
        UIContext context = this.getContext();
        PresetEntry entry = this.store.get(this.selectedId);

        if (entry == null)
        {
            this.setStatus(MCKeys.EMPTY_SELECTION.get(), "", 0xf0c46c);

            return;
        }

        PresetPrecheck.Result pre = PresetPrecheck.check(entry);

        if (pre.blockingWithoutFilmTarget())
        {
            String reason = pre.structureError ? MCKeys.PRECHECK_STRUCTURE_ERROR.get()
                : pre.emptyPreset ? MCKeys.DEP_KIND_EMPTY.get()
                : MCKeys.PRECHECK_SLOT_ERROR.get();

            this.setStatus(reason, MCKeys.PRECHECK_FIX_HINT.get(), 0xff7b7b);

            return;
        }

        UIFilmPanel filmPanel = findFilmPanel();

        if (filmPanel == null || filmPanel.getData() == null)
        {
            this.setStatus(MCKeys.BROWSE_NO_FILM.get(), MCKeys.NO_FILM_OPEN_IN_MANAGER_HINT.get(), 0xff7b7b);
            PresetUi.notify(context, true, MCKeys.BROWSE_NO_FILM.get());

            return;
        }

        if (pre.legacyNeedsEntity && this.legacyTargetId.isEmpty())
        {
            if (filmPanel.getData().replays.getList().isEmpty())
            {
                this.setStatus(MCKeys.MSG_NO_REPLAYS_IN_FILM.get(), "", 0xf0c46c);

                return;
            }

            PresetUi.pickReplay(context, filmPanel.getData(), MCKeys.BROWSE_BIND_BUTTON.get(), (id) ->
            {
                this.legacyTargetId = id;
                this.placeSelected();
            });

            return;
        }

        PresetDependencies.Report report = PresetDependencies.analyze(entry);

        if (!report.ok())
        {
            if (context != null)
            {
                UIOverlay.addOverlay(context, new UIDependencyOverlay(entry, this.store,
                    () ->
                    {
                        /* Re-read after fixes: the dependency overlay may have saved a new copy. */
                        PresetEntry latest = this.store.get(entry.id);

                        if (latest != null)
                        {
                            this.launchStage(latest, this.legacyTargetId);
                        }
                    }, this::refreshAfterDependencyFix), 440, 0.74F);
            }

            return;
        }

        this.launchStage(entry, this.legacyTargetId);
    }

    private void launchStage(PresetEntry entry, String targetEntityId)
    {
        UIContext context = this.getContext();
        UIDashboard dash = findOrOpenDashboard();

        if (dash != null && dash.getPanel(UIFilmPanel.class) == null && !dash.isFullyBuilt())
        {
            dash.finishBuilding();
        }

        UIFilmPanel filmPanel = dash == null ? null : dash.getPanel(UIFilmPanel.class);

        if (filmPanel == null || filmPanel.getData() == null)
        {
            String reason = MCKeys.BROWSE_NO_FILM.get();
            this.setStatus(reason, MCKeys.NO_FILM_OPEN_IN_MANAGER_HINT.get(), 0xff7b7b);
            PresetUi.notify(context != null ? context : filmPanel.getContext(), true, reason);
            MovableCameraClientAddon.LOGGER.warn("Placement from settings library rejected: no film open in editor");

            return;
        }

        if (dash.getPanels().panel != filmPanel)
        {
            dash.setPanel(filmPanel);
        }

        try
        {
            /* Start first and close preset-flow overlays only after the stage is actually running:
             * nothing covers the bird's-eye preview on success, and on failure the settings page
             * stays open with both its red status line and an error notification. */
            PlacementStage.start(filmPanel, entry, targetEntityId);
            PresetUi.closePresetOverlays(context);
        }
        catch (Exception e)
        {
            MovableCameraClientAddon.LOGGER.error("Could not start placement stage: {}", e.toString(), e);
            String reason = e.getMessage() == null || e.getMessage().isEmpty()
                ? MCKeys.BROWSE_APPLY_FAILED.get() : e.getMessage();

            this.setStatus(reason, MCKeys.APPLY_ERROR_RECOVERY_HINT.get(), 0xff7b7b);
            PresetUi.notify(context != null ? context : filmPanel.getContext(), true, reason);
        }
    }

    private static UIFilmPanel findFilmPanel()
    {
        UIDashboard dash = currentDashboardOrExisting();

        if (dash != null && dash.getPanel(UIFilmPanel.class) == null && !dash.isFullyBuilt())
        {
            dash.finishBuilding();
        }

        return dash == null ? null : dash.getPanel(UIFilmPanel.class);
    }

    private static UIDashboard currentDashboardOrExisting()
    {
        if (UIScreen.getCurrentMenu() instanceof UIDashboard dash)
        {
            return dash;
        }

        return BBSModClient.getDashboardIfCreated();
    }

    private static UIDashboard findOrOpenDashboard()
    {
        UIDashboard dash = currentDashboardOrExisting();

        if (dash == null)
        {
            dash = BBSModClient.getDashboard();
        }

        /* Never re-open an already visible Dashboard: UIScreen.open always creates a new screen. */
        if (UIScreen.getCurrentMenu() != dash)
        {
            UIScreen.open(dash);
        }

        return dash;
    }

    private void goToFilmEditorPanel()
    {
        UIDashboard dash = findOrOpenDashboard();

        if (dash != null)
        {
            UIFilmPanel fp = dash.getPanel(UIFilmPanel.class);

            if (fp != null)
            {
                dash.setPanel(fp);
            }
        }
    }

    private void closeHostOverlay()
    {
        UIElement element = this;

        while (element != null)
        {
            if (element instanceof UIOverlay overlay)
            {
                overlay.closeItself();

                return;
            }

            element = element.getParent();
        }
    }

    private void openLargeBrowser()
    {
        UIFilmPanel filmPanel = findFilmPanel();
        UIContext context = this.getContext();

        if (filmPanel == null || filmPanel.getData() == null)
        {
            this.setStatus(MCKeys.BROWSE_NO_FILM.get(), MCKeys.NO_FILM_OPEN_IN_MANAGER_HINT.get(), 0xff7b7b);
            goToFilmEditorPanel();

            return;
        }

        if (context != null)
        {
            UIOverlay.addOverlay(context, new UIPresetBrowserOverlay(filmPanel, this.store), 660, 0.86F);
        }
    }

    private void calibrateCurrentLayer()
    {
        UIFilmPanel filmPanel = findFilmPanel();

        if (filmPanel == null || filmPanel.getData() == null)
        {
            this.setStatus(MCKeys.BROWSE_NO_FILM.get(), MCKeys.NO_FILM_OPEN_IN_MANAGER_HINT.get(), 0xff7b7b);
            goToFilmEditorPanel();

            return;
        }

        MovableCameraClip clip = PresetUi.selectedMovableClip(filmPanel.cameraEditor);

        if (clip == null)
        {
            this.setStatus(MCKeys.BROWSE_CAPTURE_NEED_CLIP.get(), MCKeys.CAL_SELECT_LAYER_HINT.get(), 0xf0c46c);

            return;
        }

        UIContext context = this.getContext();

        closeHostOverlay();

        UIDashboard dash = currentDashboardOrExisting();

        if (dash != null && dash.getPanels().panel != filmPanel)
        {
            dash.setPanel(filmPanel);
        }

        UIContext overlayContext = filmPanel.getContext() != null ? filmPanel.getContext() : context;

        if (overlayContext != null)
        {
            UIOverlay.addOverlay(overlayContext, new UICalibrationOverlay(filmPanel, clip), 580, 0.86F);
        }
    }

    /* ------------------------------------------------------------ library management */

    private void saveName()
    {
        PresetEntry saved = this.store.get(this.selectedId);

        if (saved == null)
        {
            return;
        }

        String newName = this.nameDraft == null ? "" : this.nameDraft.trim();

        if (newName.isEmpty())
        {
            this.setStatus(MCKeys.MSG_NAME_EMPTY.get(), "", 0xf0c46c);

            return;
        }

        PresetEntry candidate = saved.copy();

        candidate.name = newName;

        if (this.store.save(candidate))
        {
            this.refreshList();
            this.rebuildSelectionInfo();
            this.setStatus(MCKeys.MSG_SAVED.get(), candidate.name, 0x9fd0a8);
        }
        else
        {
            this.setStatus(MCKeys.MSG_STORE_ERROR.get(), MCKeys.SAVE_FAILED_DRAFT_KEPT.get(), 0xff7b7b);
        }
    }

    private void captureCurrentLayer()
    {
        UIFilmPanel filmPanel = findFilmPanel();
        Film film = filmPanel == null ? null : filmPanel.getData();
        MovableCameraClip clip = filmPanel == null ? null : PresetUi.selectedMovableClip(filmPanel.cameraEditor);

        if (film == null || clip == null)
        {
            this.setStatus(MCKeys.BROWSE_CAPTURE_NEED_CLIP.get(), MCKeys.CAL_SELECT_LAYER_HINT.get(), 0xf0c46c);

            return;
        }

        try
        {
            PresetEntry created = PresetUi.captureAndStore(this.store, film, clip);

            if (created == null)
            {
                this.setStatus(MCKeys.MSG_STORE_ERROR.get(), "", 0xff7b7b);
                return;
            }

            this.updatingFilter = true;
            this.filter.clear();
            this.search.setText("");
            this.kindFilter.setValue(0);
            this.updatingFilter = false;
            this.refreshFavButton();

            this.selectedId = created.id;
            this.refreshList();
            this.rebuildSelectionInfo();
            this.setStatus(MCKeys.BROWSE_CAPTURED.get(), created.name, 0x9fd0a8);
        }
        catch (Exception e)
        {
            MovableCameraClientAddon.LOGGER.error("Capture from settings failed", e);
            this.setStatus(MCKeys.MSG_BUNDLE_CHARACTER_MISSING.get() + ": " + PresetUi.errorText(e), "", 0xff7b7b);
        }
    }

    private void openCaptureDialog()
    {
        UIFilmPanel filmPanel = findFilmPanel();
        Film film = filmPanel == null ? null : filmPanel.getData();
        UIContext context = this.getContext();

        if (film == null || context == null)
        {
            this.setStatus(MCKeys.BROWSE_NO_FILM.get(), MCKeys.NO_FILM_OPEN_IN_MANAGER_HINT.get(), 0xff7b7b);

            return;
        }

        MovableCameraClip clip = filmPanel != null ? PresetUi.selectedMovableClip(filmPanel.cameraEditor) : null;
        String defaultCategory = MovableCameraSettings.defaultCategory();

        UISceneCaptureOverlay dialog = new UISceneCaptureOverlay(film, clip, (name, category, tags, description, replays) ->
        {
            PresetEntry entry = new PresetEntry();

            entry.name = name;
            entry.category = category == null || category.trim().isEmpty() ? defaultCategory : category.trim();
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
                PresetUi.notify(this.getContext(), true, PresetUi.errorText(e));

                return false;
            }

            PresetEntry created = this.store.create(entry);

            if (created != null)
            {
                this.revealSelectionInList();
                this.selectedId = created.id;
                this.refreshList();
                this.rebuildSelectionInfo();
                this.setStatus(MCKeys.BROWSE_CAPTURED.get(), created.name, 0x9fd0a8);

                return true;
            }

            this.setStatus(MCKeys.MSG_STORE_ERROR.get(), PresetUi.errorText(new IllegalStateException(MCKeys.MSG_STORE_ERROR.get())), 0xff7b7b);
            PresetUi.notify(this.getContext(), true, MCKeys.MSG_STORE_ERROR.get());

            return false;
        });

        UIOverlay.addOverlay(context, dialog, 360, 0.72F);
    }

    private void importFromFolder()
    {
        this.store.getImportsDir().mkdirs();

        List<String> failures = new ArrayList<>();
        List<PresetEntry> imported = this.store.importFromFolder(failures);

        if (imported.isEmpty() && failures.isEmpty())
        {
            String msg = MCKeys.MSG_IMPORT_NONE.get();

            this.setStatus(msg, MCKeys.IMPORT_FOLDER_GUIDE.get(), 0xf0c46c);
            mchorse.bbs_mod.ui.utils.UIUtils.openFolder(this.store.getImportsDir());

            return;
        }

        showImportResult(imported, failures, true);
    }

    private void importBbs()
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
                this.setStatus(MCKeys.MSG_IMPORT_BBS_NONE.get(), "", 0xf0c46c);
                this.refreshList();

                return;
            }

            showImportResult(imported, failures, false);
        }
        catch (Exception e)
        {
            MovableCameraClientAddon.LOGGER.error("BBS import from settings failed", e);
            this.setStatus(MCKeys.MSG_STORE_ERROR.get() + ": " + PresetUi.errorText(e), "", 0xff7b7b);
        }
    }

    private void showImportResult(List<PresetEntry> imported, List<String> failures, boolean folderMode)
    {
        if (!imported.isEmpty())
        {
            this.updatingFilter = true;
            this.filter.clear();
            this.search.setText("");
            this.kindFilter.setValue(0);
            this.updatingFilter = false;
            this.refreshFavButton();

            this.selectedId = imported.get(0).id;
        }

        this.refreshList();
        this.rebuildSelectionInfo();

        String main = imported.isEmpty() ? MCKeys.MSG_IMPORT_FAILED_ALL.get() : MCKeys.MSG_IMPORTED.get() + ": " + imported.size();
        String detail = failures.isEmpty() ? "" : MCKeys.MSG_SKIPPED_FAILED_COUNT.get().replace("%s", String.valueOf(failures.size())) + " — "
            + (failures.get(0).contains("archiving") ? MCKeys.MSG_IMPORT_ARCHIVE_FAILED.get() : failures.get(0));

        this.setStatus(main, detail, imported.isEmpty() ? 0xff7b7b : failures.isEmpty() ? 0x9fd0a8 : 0xf0c46c);

        /* Queue dependency review for newly imported presets with broken links. */
        List<PresetEntry> problematic = new ArrayList<>();

        for (PresetEntry entry : imported)
        {
            if (!PresetDependencies.analyze(entry).ok())
            {
                problematic.add(entry);
            }
        }

        if (!problematic.isEmpty() && this.getContext() != null)
        {
            PresetUi.notify(this.getContext(), true, MCKeys.MSG_IMPORT_DEPS.get().replace("%s", String.valueOf(problematic.size())));
            showDependencyQueue(problematic, 0);
        }
    }

    private void showDependencyQueue(List<PresetEntry> entries, int index)
    {
        if (index >= entries.size() || this.getContext() == null)
        {
            return;
        }

        PresetEntry entry = this.store.get(entries.get(index).id);
        final int next = index + 1;

        if (entry == null)
        {
            showDependencyQueue(entries, next);

            return;
        }

        if (PresetDependencies.analyze(entry).ok())
        {
            /* Already clean (e.g. fixed earlier in this batch): advance without an empty dialog. */
            showDependencyQueue(entries, next);

            return;
        }

        UIOverlay.addOverlay(this.getContext(), new UIDependencyOverlay(entry, this.store,
            () -> showDependencyQueue(entries, next), this::refreshAfterDependencyFix,
            () -> showDependencyQueue(entries, next)), 440, 0.74F);
    }

    private void exportSelected()
    {
        PresetEntry entry = this.store.get(this.selectedId);

        if (entry == null)
        {
            return;
        }

        java.io.File file = this.store.export(entry.id);

        if (file != null)
        {
            this.setStatus(MCKeys.MSG_EXPORTED.get() + ": " + file.getName(), file.getParent(), 0x9fd0a8);
            mchorse.bbs_mod.ui.utils.UIUtils.openFolder(this.store.getExportsDir());
        }
        else
        {
            this.setStatus(MCKeys.MSG_EXPORT_FAILED.get(), "", 0xff7b7b);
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

            return;
        }

        this.selectedId = copy.id;
        this.refreshList();
        this.rebuildSelectionInfo();
        this.setStatus(MCKeys.MSG_DUPLICATED.get(), copy.name, 0x9fd0a8);
    }

    private void checkDeps()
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

            return;
        }

        this.setStatus(MCKeys.DEP_SUMMARY.get().replace("%s", String.valueOf(report.issues.size())), MCKeys.PRECHECK_FIX_HINT.get(), 0xf0b36a);

        if (this.getContext() != null)
        {
            UIOverlay.addOverlay(this.getContext(), new UIDependencyOverlay(saved, this.store, null, this::refreshAfterDependencyFix), 440, 0.74F);
        }
    }

    private void confirmDelete()
    {
        PresetEntry saved = this.store.get(this.selectedId);
        UIContext context = this.getContext();

        if (saved == null || context == null)
        {
            return;
        }

        String id = saved.id;
        UIConfirmOverlayPanel confirm = new UIConfirmOverlayPanel(MCKeys.CONFIRM_DELETE_TITLE,
            IKey.constant(MCKeys.CONFIRM_DELETE_TEXT.get().replace("%s", saved.name)), (result) ->
        {
            if (!Boolean.TRUE.equals(result))
            {
                return;
            }

            if (this.store.delete(id))
            {
                this.selectedId = "";
                this.refreshList();
                this.rebuildSelectionInfo();
                this.setStatus(MCKeys.MSG_DELETED.get(), MCKeys.MSG_DELETE_TRASH_HINT.get(), 0x9fd0a8);
            }
            else
            {
                this.setStatus(MCKeys.MSG_DELETE_FAILED.get(), MCKeys.MSG_STORE_ERROR.get(), 0xff7b7b);
            }
        });

        UIOverlay.addOverlay(context, confirm, 320, 145);
    }

    private void refreshAfterDependencyFix()
    {
        this.refreshList();
        this.rebuildSelectionInfo();
        this.setStatus(MCKeys.DEP_REBOUND.get(), "", 0x9fd0a8);
    }
}
