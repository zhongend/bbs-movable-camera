package com.movablecamera.client;

import com.movablecamera.preset.PresetDependencies;
import com.movablecamera.preset.PresetEntry;
import com.movablecamera.preset.PresetKind;
import com.movablecamera.preset.PresetStore;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.dashboard.panels.UIDashboardPanel;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIConfirmOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.ScrollDirection;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.ui.utils.UIUtils;
import mchorse.bbs_mod.ui.utils.icons.Icons;

import java.io.File;
import java.util.List;

/**
 * Dedicated preset-library management screen ("可移动相机 · 预设库"): browse, search, filter by
 * kind/favourite/tag, edit metadata (name, description, category, tags, favourite), duplicate,
 * delete (to the trash folder), export to / import from files, and inspect statistics and revision
 * history. It belongs to this addon alone and lives in the dashboard taskbar next to BBS's panels.
 */
public class UIPresetManagerPanel extends UIDashboardPanel
{
    private final PresetStore store;

    private final UIElement left;
    private final UIScrollView list;
    private final UIScrollView details;

    private final UITextbox search;
    private final UICirculate kindFilter;
    private final UICirculate favFilter;
    private final UICirculate categoryFilter;

    private String query = "";
    private int kindIndex;
    private String categoryName = "";
    private boolean favoritesOnly;
    private String selectedId = "";
    private PresetEntry draft;
    private String draftTags = "";
    private final List<String> categories = new java.util.ArrayList<>();

    public UIPresetManagerPanel(UIDashboard dashboard, PresetStore store)
    {
        super(dashboard);

        this.store = store;

        this.left = new UIElement();
        this.left.relative(this).xy(10, 10).w(230).h(1F, -20);

        this.search = new UITextbox(64, (text) ->
        {
            this.query = text == null ? "" : text;

            this.refreshList();
        });
        this.search.relative(this.left).xy(0, 0).w(1F).h(20);
        this.search.placeholder(MCKeys.SEARCH);

        this.kindFilter = new UICirculate((b) ->
        {
            this.kindIndex = b.getValue();

            this.refreshList();
        });
        this.kindFilter.addLabel(MCKeys.FILTER_ALL);
        this.kindFilter.addLabel(MCKeys.FILTER_CAMERA);
        this.kindFilter.addLabel(MCKeys.FILTER_SCENE);
        this.kindFilter.addLabel(MCKeys.FILTER_CHARACTER);
        this.kindFilter.relative(this.left).xy(0, 24).w(0.62F, -2).h(20);

        this.favFilter = new UICirculate((b) ->
        {
            this.favoritesOnly = b.getValue() == 1;

            this.refreshList();
        });
        this.favFilter.addLabel(MCKeys.FILTER_ALL);
        this.favFilter.addLabel(MCKeys.FILTER_FAVORITES);
        this.favFilter.relative(this.left).xy(0.62F, 24).w(0.38F, -2).h(20);

        this.categoryFilter = new UICirculate((b) ->
        {
            int index = b.getValue();

            this.categoryName = index > 0 && index <= this.categories.size()
                ? this.categories.get(index - 1)
                : "";

            this.refreshList();
        });
        this.categoryFilter.addLabel(MCKeys.FILTER_ALL_CATEGORIES);
        this.categoryFilter.relative(this.left).xy(0, 48).w(1F).h(20);

        this.list = new UIScrollView(ScrollDirection.VERTICAL);
        this.list.relative(this.left).xy(0, 72).w(1F).h(1F, -124);
        this.list.column(3).stretch().vertical().height(20);
        this.list.scroll.cancelScrolling();

        UIButton importButton = new UIButton(MCKeys.BTN_IMPORT, (b) -> this.importPresets());
        importButton.tooltip(MCKeys.BTN_IMPORT_TOOLTIP);

        UIButton folderButton = new UIButton(MCKeys.BTN_OPEN_FOLDER, (b) -> UIUtils.openFolder(this.store.getRootDir()));
        UIButton refreshButton = new UIButton(MCKeys.BTN_REFRESH, (b) ->
        {
            this.store.reload();
            this.ensureSelection();
            this.refreshList();
            this.rebuildDetails();
        });

        UIElement tools = UI.row(importButton, folderButton, refreshButton);
        tools.relative(this.left).x(0).y(1F, -22).w(1F).h(20);

        UIButton importBbs = new UIButton(MCKeys.BTN_IMPORT_BBS, (b) -> this.importBbsPresets());
        importBbs.tooltip(MCKeys.BTN_IMPORT_BBS_TOOLTIP);
        importBbs.relative(this.left).x(0).y(1F, -46).w(1F).h(20);

        this.left.add(this.search, this.kindFilter, this.favFilter, this.categoryFilter, this.list, importBbs, tools);

        this.details = new UIScrollView(ScrollDirection.VERTICAL);
        this.details.relative(this).xy(252, 10).w(1F, -262).h(1F, -20);
        this.details.column(4).stretch().vertical().height(20);
        this.details.scroll.cancelScrolling();

        this.add(this.left, this.details);

        this.onAppear(() ->
        {
            this.store.reload();
            this.ensureSelection();
            this.refreshList();
            this.rebuildDetails();
        });

        this.ensureSelection();
        this.refreshList();
        this.rebuildDetails();
    }

    @Override
    public boolean needsBackground()
    {
        return true;
    }

    /* ------------------------------------------------------------ list */

    private void refreshCategories()
    {
        this.categories.clear();
        this.categories.addAll(this.store.categories());

        List<IKey> labels = this.categoryFilter.getLabels();

        labels.clear();
        this.categoryFilter.addLabel(MCKeys.FILTER_ALL_CATEGORIES);

        for (String category : this.categories)
        {
            this.categoryFilter.addLabel(IKey.constant(category));
        }

        int index = 0;

        if (!this.categoryName.isEmpty())
        {
            int found = this.categories.indexOf(this.categoryName);

            if (found >= 0)
            {
                index = found + 1;
            }
            else
            {
                this.categoryName = "";
            }
        }

        this.categoryFilter.setValue(index);
    }

    private String selectedCategory()
    {
        return this.categoryName.isEmpty() ? null : this.categoryName;
    }

    private void ensureSelection()
    {
        if (this.store.get(this.selectedId) == null)
        {
            List<PresetEntry> all = this.store.all();

            this.selectedId = all.isEmpty() ? "" : all.get(0).id;
            this.draft = null;
            this.draftTags = "";
        }
    }

    private void refreshList()
    {
        this.refreshCategories();

        List<PresetEntry> entries = PresetUi.filterKind(
            this.store.search(this.query, PresetUi.storeKind(this.kindIndex), this.selectedCategory(), null, this.favoritesOnly),
            this.kindIndex
        );
        boolean selectionVisible = false;

        for (PresetEntry entry : entries)
        {
            if (entry.id.equals(this.selectedId))
            {
                selectionVisible = true;

                break;
            }
        }

        this.list.removeAll();

        if (entries.isEmpty())
        {
            /* A filter that hides everything must not leave a hidden preset selected/editable. */
            this.selectedId = "";
            this.draft = null;
            this.draftTags = "";
            this.list.add(UI.label(this.store.size() == 0 ? MCKeys.EMPTY_LIBRARY : MCKeys.BROWSE_EMPTY));
            this.list.resize();
            this.rebuildDetails();

            return;
        }

        /* Keep the visible selection inside the filtered list so the highlighted row and the
         * details panel never disagree. */
        if (!selectionVisible)
        {
            this.selectedId = entries.get(0).id;
            this.draft = null;
            this.draftTags = "";
            this.rebuildDetails();
        }

        for (PresetEntry entry : entries)
        {
            UIButton row = new UIButton(IKey.constant(PresetUi.rowTitle(entry)), (b) -> this.select(entry.id));

            if (entry.id.equals(this.selectedId))
            {
                row.color(0x2b4b66);
            }

            this.list.add(row);
        }

        this.list.resize();
    }

    private void select(String id)
    {
        this.selectedId = id;
        this.draft = null;
        this.draftTags = "";
        this.refreshList();
        this.rebuildDetails();
    }

    /* ------------------------------------------------------------ details editor */

    private void rebuildDetails()
    {
        this.details.removeAll();

        PresetEntry saved = this.store.get(this.selectedId);

        if (saved == null)
        {
            this.details.add(UI.label(MCKeys.EMPTY_SELECTION));
            this.details.resize();

            return;
        }

        if (this.draft == null || !this.draft.id.equals(saved.id))
        {
            this.draft = saved.copy();
            this.draftTags = String.join(", ", saved.tags);
        }

        final PresetEntry draft = this.draft;

        this.details.add(UI.label(MCKeys.META_NAME));
        this.details.add(this.textbox(100, draft.name, (t) -> draft.name = t));

        this.details.add(UI.label(MCKeys.META_DESCRIPTION));
        this.details.add(this.textbox(300, draft.description, (t) -> draft.description = t));

        this.details.add(UI.label(MCKeys.META_CATEGORY));
        this.details.add(this.textbox(120, draft.category, (t) -> draft.category = t));

        this.details.add(UI.label(MCKeys.META_TAGS));
        this.details.add(this.textbox(200, this.draftTags, (t) -> this.draftTags = t));

        UIToggle favorite = new UIToggle(MCKeys.META_FAVORITE, draft.favorite, (t) -> draft.favorite = t.getValue());
        this.details.add(favorite);

        this.details.add(this.info(MCKeys.META_KIND.get() + ": " + PresetUi.kindLabel(saved)));
        this.details.add(this.info(MCKeys.META_KEYS.get() + ": " + saved.keyframeCount()));
        this.details.add(this.info(MCKeys.META_DURATION.get() + ": " + PresetUi.formatDuration(saved.duration())));
        this.details.add(this.info(MCKeys.META_CAMERAS.get() + ": " + saved.cameraCount()));

        if (saved.kind == PresetKind.SCENE)
        {
            this.details.add(this.info(MCKeys.META_CHARACTERS.get() + ": " + saved.characterCount()));
            this.details.add(this.info(saved.isEntityRooted() ? MCKeys.META_ENTITY_ROOTED.get() : MCKeys.META_ROOT_WORLD.get()));

            int bound = saved.primaryBoundSlot();

            if (bound >= 0)
            {
                String label = saved.characterLabel(bound);

                this.details.add(this.info(MCKeys.META_BOUND_CHARACTER.get() + ": #" + bound + (label != null ? "  " + label : "")));
            }
        }

        if (saved.needsEntity())
        {
            this.details.add(this.info(MCKeys.META_NEEDS_ENTITY.get()));
        }

        this.details.add(this.info(MCKeys.META_CREATED.get() + ": " + PresetUi.formatTime(saved.createdAt)));
        this.details.add(this.info(MCKeys.META_UPDATED.get() + ": " + PresetUi.formatTime(saved.updatedAt)));
        this.details.add(this.info(MCKeys.META_USAGE.get() + ": " + saved.usageCount));
        this.details.add(this.info(MCKeys.META_HISTORY.get() + ": " + this.store.historyCount(saved.id)));

        if (saved.source != null && !saved.source.isEmpty())
        {
            this.details.add(this.info(MCKeys.META_SOURCE.get() + ": " + saved.source));
        }

        this.details.add(this.info(MCKeys.META_ID.get() + ": " + saved.id));

        UIButton save = new UIButton(MCKeys.BTN_SAVE, (b) -> this.saveDraft());
        UIButton dupe = new UIButton(MCKeys.BTN_DUPLICATE, (b) -> this.duplicateSelected());
        this.details.add(UI.row(save, dupe));

        UIButton export = new UIButton(MCKeys.BTN_EXPORT, (b) -> this.exportSelected());
        export.tooltip(MCKeys.BTN_EXPORT_TOOLTIP);

        UIButton delete = new UIButton(MCKeys.BTN_DELETE, (b) -> this.confirmDelete());
        delete.color(0x8c2f2f);

        this.details.add(UI.row(export, delete));

        if (saved.replayCount() > 0)
        {
            /* The bundled characters of a scene can be re-exported as a plain BBS replay preset
             * ({"replays": [...]}) for BBS's own replay list. */
            UIButton exportBbs = new UIButton(MCKeys.BTN_EXPORT_BBS, (b) -> this.exportBbsReplay());
            exportBbs.tooltip(MCKeys.BTN_EXPORT_BBS_TOOLTIP);
            this.details.add(exportBbs);
        }

        UIButton checkDeps = new UIButton(MCKeys.BTN_CHECK_DEPS, (b) -> this.checkSelectedDependencies());
        checkDeps.tooltip(MCKeys.BTN_CHECK_DEPS_TOOLTIP);
        this.details.add(checkDeps);

        this.details.resize();
    }

    private UITextbox textbox(int max, String value, java.util.function.Consumer<String> setter)
    {
        UITextbox box = new UITextbox(max, (text) -> setter.accept(text == null ? "" : text));

        box.setText(value == null ? "" : value);

        return box;
    }

    private UILabel info(String text)
    {
        return UI.label(IKey.constant(text), 20, 0xbbbbbb);
    }

    /* ------------------------------------------------------------ actions */

    private void saveDraft()
    {
        PresetEntry saved = this.store.get(this.selectedId);

        if (saved == null || this.draft == null)
        {
            return;
        }

        if (this.draft.name == null || this.draft.name.trim().isEmpty())
        {
            PresetUi.notify(this.getContext(), true, MCKeys.MSG_NAME_EMPTY.get());

            return;
        }

        /* Apply metadata onto a fresh copy of the latest saved entry: if disk write fails,
         * the stored entry stays untouched (and dependency fixes on payload stay intact). */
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
            this.refreshList();
            this.rebuildDetails();
            PresetUi.notify(this.getContext(), false, MCKeys.MSG_SAVED.get());
        }
        else
        {
            PresetUi.notify(this.getContext(), true, MCKeys.MSG_STORE_ERROR.get());
        }
    }

    private void duplicateSelected()
    {
        PresetEntry saved = this.store.get(this.selectedId);

        if (saved == null)
        {
            return;
        }

        PresetEntry copy = this.store.duplicate(saved.id);

        if (copy != null)
        {
            this.select(copy.id);
        }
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
            PresetUi.notify(this.getContext(), false, MCKeys.MSG_EXPORTED.get() + " → " + file.getName());
            UIUtils.openFolder(this.store.getExportsDir());
        }
        else
        {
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
            PresetUi.notify(this.getContext(), false, MCKeys.MSG_EXPORTED.get() + " → " + file.getName());
            UIUtils.openFolder(this.store.getExportsDir());
        }
        else
        {
            PresetUi.notify(this.getContext(), true, MCKeys.MSG_EXPORT_FAILED.get());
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
            if (Boolean.TRUE.equals(result))
            {
                this.store.delete(id);
                this.selectedId = "";
                this.draft = null;
                this.ensureSelection();
                this.refreshList();
                this.rebuildDetails();
                PresetUi.notify(this.getContext(), false, MCKeys.MSG_DELETED.get());
            }
        });

        UIOverlay.addOverlay(this.getContext(), confirm, 300, 140);
    }

    private void importBbsPresets()
    {
        try
        {
            int[] skipped = new int[1];
            List<PresetEntry> imported = this.store.importBbsPresets(
                mchorse.bbs_mod.BBSMod.getSettingsPath("presets/replays"),
                mchorse.bbs_mod.BBSMod.getSettingsPath("presets/clips"),
                mchorse.bbs_mod.BBSMod.getFactoryCameraClips(),
                skipped
            );

            if (imported.isEmpty())
            {
                PresetUi.notify(this.getContext(), false, MCKeys.MSG_IMPORT_BBS_NONE.get() + (skipped[0] > 0 ? " (" + skipped[0] + ")" : ""));
                this.refreshList();
                this.rebuildDetails();

                return;
            }

            this.selectedId = imported.get(0).id;
            this.draft = null;
            this.refreshList();
            this.rebuildDetails();
            PresetUi.notify(this.getContext(), false, MCKeys.MSG_IMPORTED_BBS.get() + ": " + imported.size() + (skipped[0] > 0 ? " (+" + skipped[0] + " skipped)" : ""));
        }
        catch (Exception e)
        {
            PresetUi.notify(this.getContext(), true, MCKeys.MSG_STORE_ERROR.get() + ": " + e.getMessage());
        }
    }

    private void importPresets()
    {
        this.store.getImportsDir().mkdirs();

        List<PresetEntry> imported = this.store.importFromFolder();

        if (imported.isEmpty())
        {
            PresetUi.notify(this.getContext(), true, MCKeys.MSG_IMPORT_NONE.get());
            UIUtils.openFolder(this.store.getImportsDir());

            return;
        }

        this.selectedId = imported.get(0).id;
        this.draft = null;
        this.refreshList();
        this.rebuildDetails();
        PresetUi.notify(this.getContext(), false, MCKeys.MSG_IMPORTED.get() + ": " + imported.size());

        /* Dependency check for every freshly imported preset: missing characters/resources show
         * the report with rebinding actions instead of failing silently later in the editor. */
        List<PresetEntry> problematic = new java.util.ArrayList<>();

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
        if (index >= entries.size())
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
            PresetUi.notify(this.getContext(), false, MCKeys.MSG_DEPS_OK.get());

            return;
        }

        UIOverlay.addOverlay(this.getContext(), new UIDependencyOverlay(saved, this.store, null, this::refreshAfterDependencyFix), 440, 0.74F);
    }

    private void refreshAfterDependencyFix()
    {
        this.refreshList();
        this.rebuildDetails();
    }
}
