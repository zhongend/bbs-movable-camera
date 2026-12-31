package com.movablecamera.client;

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.Vec3;
import com.movablecamera.preset.PresetDependencies;
import com.movablecamera.preset.PresetEntry;
import com.movablecamera.preset.PresetKind;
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
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlayPanel;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.ui.utils.ScrollDirection;
import net.minecraft.client.MinecraftClient;

import java.util.List;

/**
 * The film editor's preset browser: pick a preset from the addon library, choose where its origin
 * is placed, and apply it to the open film — or capture the selected movable camera layer (alone
 * when world-anchored, bundled with its character when character-referenced) or a set of character
 * replays as a new preset.
 */
public class UIPresetBrowserOverlay extends UIOverlayPanel
{
    private final UIFilmPanel filmPanel;
    private final PresetStore store;

    private final UIElement left;
    private final UIElement right;

    private final UITextbox search;
    private final UICirculate kindFilter;
    private final UICirculate favFilter;
    private final UICirculate categoryFilter;
    private final UIScrollView list;

    private final UIScrollView details;

    private String selectedId = "";
    private String targetEntityId = "";
    private String query = "";
    private int kindIndex;
    private String categoryName = "";
    private boolean favoritesOnly;
    private final List<String> categories = new java.util.ArrayList<>();

    /* Placement point of the next apply, in world coordinates. */
    private double placeX;
    private double placeY;
    private double placeZ;

    public UIPresetBrowserOverlay(UIFilmPanel filmPanel, PresetStore store)
    {
        super(MCKeys.BROWSE_TITLE);

        this.filmPanel = filmPanel;
        this.store = store;

        /* Default placement: the current camera position rather than the world origin (0,0,0).
         * Presets store origin-relative offsets, so placing them at (0,0,0) would spawn characters
         * and camera pivots far away from the set — often underground or out of view entirely. */
        Camera initialCamera = this.filmPanel == null ? null : this.filmPanel.getCamera();

        if (initialCamera != null)
        {
            this.placeX = initialCamera.position.x;
            this.placeY = initialCamera.position.y;
            this.placeZ = initialCamera.position.z;
        }

        this.left = new UIElement();
        this.right = new UIElement();

        this.left.relative(this.content).xy(8, 8).w(0.5F, -12).h(1F, -16);
        this.right.relative(this.content).x(0.5F).y(8).w(0.5F, -8).h(1F, -16);

        this.search = new UITextbox(64, (text) ->
        {
            this.query = text == null ? "" : text;

            this.refreshList();
        });
        this.search.relative(this.left).xy(0, 0).w(1F).h(20);
        this.search.placeholder(MCKeys.BROWSE_SEARCH);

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

        /* Folder filter, mirroring BBS's folder-based replay presets: categories are virtual
         * folders stored in each preset's metadata. */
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

        UIButton importBbs = new UIButton(MCKeys.BTN_IMPORT_BBS, (b) -> this.importBbsPresets());
        importBbs.tooltip(MCKeys.BTN_IMPORT_BBS_TOOLTIP);
        importBbs.relative(this.left).x(0).y(1F, -46).w(1F).h(20);

        UIButton captureCamera = new UIButton(MCKeys.BROWSE_CAPTURE_CAMERA, (b) -> this.captureCamera());
        captureCamera.tooltip(MCKeys.BROWSE_CAPTURE_CAMERA_TOOLTIP);

        UIButton captureScene = new UIButton(MCKeys.BROWSE_CAPTURE_SCENE, (b) -> this.openSceneCapture());
        captureScene.tooltip(MCKeys.BROWSE_CAPTURE_SCENE_TOOLTIP);

        UIElement captureRow = UI.row(captureCamera, captureScene);
        captureRow.relative(this.left).x(0).y(1F, -22).w(1F).h(20);

        this.left.add(this.search, this.kindFilter, this.favFilter, this.categoryFilter, this.list, importBbs, captureRow);

        this.details = new UIScrollView(ScrollDirection.VERTICAL);
        this.details.relative(this.right).xy(0, 0).w(1F).h(1F);
        this.details.column(4).stretch().vertical().height(20);
        this.details.scroll.cancelScrolling();

        this.right.add(this.details);

        this.content.add(this.left, this.right);

        /* No store listener on purpose: the overlay is modal, so only its own capture actions can
         * change the library while it is open, and they call refreshList() directly. Keeping a
         * listener here would leak the closed overlay whenever the screen is torn down without
         * firing onClose. */
        this.refreshList();
        this.rebuildDetails();
    }

    /* ------------------------------------------------------------ list side */

    /** Reloads the category filter labels from the library and keeps the current pick valid. */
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
            this.selectedId = "";
            this.targetEntityId = "";
            this.list.add(UI.label(MCKeys.BROWSE_EMPTY));
            this.list.resize();
            this.rebuildDetails();

            return;
        }

        if (!selectionVisible)
        {
            this.selectedId = entries.get(0).id;
            this.targetEntityId = "";
            this.rebuildDetails();
        }

        for (PresetEntry entry : entries)
        {
            UIButton row = new UIButton(IKey.constant(PresetUi.rowTitle(entry)), (b) ->
            {
                this.selectedId = entry.id;
                this.targetEntityId = "";
                this.refreshList();
                this.rebuildDetails();
            });

            if (entry.id.equals(this.selectedId))
            {
                row.color(0x2b4b66);
            }

            this.list.add(row);
        }

        this.list.resize();
    }

    /* ------------------------------------------------------------ details side */

    private void rebuildDetails()
    {
        this.details.removeAll();

        PresetEntry entry = this.store.get(this.selectedId);

        if (entry == null)
        {
            this.details.add(UI.label(MCKeys.EMPTY_SELECTION));
            this.details.resize();

            return;
        }

        this.details.add(UI.label(IKey.constant(PresetUi.rowTitle(entry))));

        if (entry.category != null && !entry.category.isEmpty())
        {
            this.details.add(UI.label(IKey.constant("📁 " + entry.category)));
        }

        if (entry.description != null && !entry.description.isEmpty())
        {
            this.details.add(UI.label(IKey.constant(entry.description)));
        }

        String stats = MCKeys.META_KEYS.get() + ": " + entry.keyframeCount()
            + "  ·  " + MCKeys.META_DURATION.get() + ": " + PresetUi.formatDuration(entry.duration());

        this.details.add(UI.label(IKey.constant(stats), 20, 0xaaaaaa));

        if (entry.kind == PresetKind.SCENE)
        {
            if (!entry.isEntityRooted())
            {
                this.details.add(UI.label(MCKeys.META_ROOT_WORLD, 20, 0x8fd3ff));
            }
            else
            {
                this.details.add(UI.label(MCKeys.META_ENTITY_ROOTED, 20, 0x8fd3ff));
            }

            int characters = entry.characterCount();
            int bound = entry.primaryBoundSlot();

            if (characters > 0)
            {
                this.details.add(UI.label(IKey.constant(MCKeys.META_CHARACTERS.get() + ": " + characters), 20, 0xbbbbbb));
            }

            if (bound >= 0)
            {
                String name = entry.characterLabel(bound);

                this.details.add(UI.label(
                    IKey.constant(MCKeys.META_BOUND_CHARACTER.get() + ": #" + bound + (name != null ? "  " + name : "")),
                    20, 0x9fd89f));
            }
        }

        if (!entry.tags.isEmpty())
        {
            this.details.add(UI.label(IKey.constant("#" + String.join("  #", entry.tags)), 20, 0x9fd89f));
        }

        /* Avoid mutating the stored entry with UI state. */
        final PresetEntry target = entry;

        this.details.add(UI.label(MCKeys.BROWSE_PLACEMENT));

        UITrackpad x = new UITrackpad((v) -> this.placeX = v);
        UITrackpad y = new UITrackpad((v) -> this.placeY = v);
        UITrackpad z = new UITrackpad((v) -> this.placeZ = v);

        x.setValue(this.placeX);
        y.setValue(this.placeY);
        z.setValue(this.placeZ);
        x.tooltip(MCKeys.BROWSE_PLACE_X);
        y.tooltip(MCKeys.BROWSE_PLACE_Y);
        z.tooltip(MCKeys.BROWSE_PLACE_Z);

        this.details.add(UI.row(x, y, z));

        UIButton zero = new UIButton(MCKeys.BROWSE_PLACE_ZERO, (b) -> this.setPlacement(0D, 0D, 0D));
        UIButton player = new UIButton(MCKeys.BROWSE_PLACE_PLAYER, (b) -> this.placementFromPlayer());
        UIButton camera = new UIButton(MCKeys.BROWSE_PLACE_CAMERA, (b) -> this.placementFromCamera());

        this.details.add(UI.row(zero, player, camera));

        if (target.needsEntity())
        {
            Film film = this.filmPanel.getData();
            String label = this.targetEntityId.isEmpty()
                ? MCKeys.BROWSE_NO_ENTITY.get()
                : PresetUi.replayName(film, this.targetEntityId);

            UIButton bind = new UIButton(IKey.constant(MCKeys.BROWSE_BIND_BUTTON.get() + ": " + label), (b) ->
            {
                PresetUi.pickReplay(this.getContext(), this.filmPanel.getData(), MCKeys.BROWSE_BIND_BUTTON.get(), (id) ->
                {
                    this.targetEntityId = id;
                    this.rebuildDetails();
                });
            });
            bind.tooltip(MCKeys.BROWSE_BIND_TOOLTIP);

            this.details.add(bind);
        }

        UIButton apply = new UIButton(MCKeys.BROWSE_APPLY, (b) -> this.applySelected());
        apply.tooltip(MCKeys.BROWSE_APPLY_TOOLTIP);
        apply.color(0x2f7d4f);

        this.details.add(apply);

        this.details.resize();
    }

    private void setPlacement(double x, double y, double z)
    {
        this.placeX = x;
        this.placeY = y;
        this.placeZ = z;
        this.rebuildDetails();
    }

    private void placementFromPlayer()
    {
        MinecraftClient mc = MinecraftClient.getInstance();

        if (mc != null && mc.player != null)
        {
            this.setPlacement(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        }
    }

    private void placementFromCamera()
    {
        Camera camera = this.filmPanel.getCamera();

        if (camera != null)
        {
            this.setPlacement(camera.position.x, camera.position.y, camera.position.z);
        }
    }

    /* ------------------------------------------------------------ actions */

    private void applySelected()
    {
        UIContext context = this.getContext();
        PresetEntry entry = this.store.get(this.selectedId);
        Film film = this.filmPanel.getData();

        if (entry == null)
        {
            return;
        }

        if (film == null)
        {
            PresetUi.notify(context, true, MCKeys.BROWSE_NO_FILM.get());

            return;
        }

        if (entry.needsEntity() && this.targetEntityId.isEmpty())
        {
            PresetUi.notify(context, true, MCKeys.BROWSE_ENTITY_NEEDED.get());

            return;
        }

        /* Dependency gate: characters, forms, models and resources are checked before anything is
         * added to the film. Missing pieces open the report with rebinding actions; the user can
         * still choose to apply anyway. */
        PresetDependencies.Report report = PresetDependencies.analyze(entry);

        if (!report.ok())
        {
            UIOverlay.addOverlay(context, new UIDependencyOverlay(entry, this.store, this::applySelectedForce, null), 440, 0.74F);

            return;
        }

        this.applySelectedForce();
    }

    private void applySelectedForce()
    {
        UIContext context = this.getContext();
        PresetEntry entry = this.store.get(this.selectedId);
        Film film = this.filmPanel.getData();

        if (entry == null || film == null)
        {
            return;
        }

        try
        {
            int cursor = Math.max(0, this.filmPanel.getCursor());
            ScenePresets.ApplyResult result = PresetUi.applyToEditor(
                this.filmPanel, entry, new Vec3(this.placeX, this.placeY, this.placeZ), cursor, this.targetEntityId
            );

            this.store.touch(entry.id);

            if (!result.cameras.isEmpty())
            {
                this.filmPanel.showPanel(this.filmPanel.cameraEditor);
                this.filmPanel.cameraEditor.pickClip(result.cameras.get(0));
            }
            else if (!result.replays.isEmpty())
            {
                /* Character-only preset: bring up the replay editor and select the added character,
                 * which also scrolls it into view in the replay list and populates its channels. */
                this.filmPanel.showPanel(this.filmPanel.replayEditor);
                this.filmPanel.replayEditor.setReplay(result.replays.get(0));
            }

            PresetUi.notify(context, false, MCKeys.BROWSE_APPLIED.get());
            this.close();
        }
        catch (Exception e)
        {
            PresetUi.notify(context, true, MCKeys.BROWSE_APPLY_FAILED.get() + ": " + e.getMessage());
        }
    }

    private void importBbsPresets()
    {
        UIContext context = this.getContext();

        try
        {
            int[] skipped = new int[1];
            List<PresetEntry> imported = this.store.importBbsPresets(
                mchorse.bbs_mod.BBSMod.getSettingsPath("presets/replays"),
                mchorse.bbs_mod.BBSMod.getSettingsPath("presets/clips"),
                mchorse.bbs_mod.BBSMod.getFactoryCameraClips(),
                skipped
            );

            if (!imported.isEmpty())
            {
                this.selectedId = imported.get(0).id;
                this.targetEntityId = "";
            }

            this.refreshList();
            this.rebuildDetails();

            if (imported.isEmpty())
            {
                PresetUi.notify(context, false, MCKeys.MSG_IMPORT_BBS_NONE.get() + (skipped[0] > 0 ? " (" + skipped[0] + ")" : ""));
            }
            else
            {
                PresetUi.notify(context, false, MCKeys.MSG_IMPORTED_BBS.get() + ": " + imported.size());
            }
        }
        catch (Exception e)
        {
            PresetUi.notify(context, true, MCKeys.MSG_STORE_ERROR.get() + ": " + e.getMessage());
        }
    }

    private void captureCamera()
    {
        UIContext context = this.getContext();
        Film film = this.filmPanel.getData();
        MovableCameraClip clip = PresetUi.selectedMovableClip(this.filmPanel.cameraEditor);

        if (film == null || clip == null)
        {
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
            PresetUi.notify(context, true, MCKeys.MSG_BUNDLE_CHARACTER_MISSING.get() + ": " + e.getMessage());

            return;
        }

        if (created == null)
        {
            PresetUi.notify(context, true, MCKeys.MSG_STORE_ERROR.get());

            return;
        }

        this.selectedId = created.id;
        this.targetEntityId = "";
        this.refreshList();
        this.rebuildDetails();
        PresetUi.notify(context, false, (bundled ? MCKeys.BROWSE_CAPTURED_BUNDLED : MCKeys.BROWSE_CAPTURED).get());
    }

    private void openSceneCapture()
    {
        UIContext context = this.getContext();
        Film film = this.filmPanel.getData();

        if (context == null)
        {
            return;
        }

        if (film == null)
        {
            PresetUi.notify(context, true, MCKeys.BROWSE_NO_FILM.get());

            return;
        }

        /* The dialog also works with no movable layer selected: chosen characters alone become a
         * character preset. With a selected layer it becomes a character-camera preset and a
         * character-referenced layer is forced in as the reference. */
        MovableCameraClip clip = PresetUi.selectedMovableClip(this.filmPanel.cameraEditor);

        UISceneCaptureOverlay dialog = new UISceneCaptureOverlay(film, clip, (name, category, tags, description, replays) ->
        {
            PresetEntry entry = new PresetEntry();

            entry.name = name;
            entry.category = category == null ? "" : category.trim();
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
                PresetUi.notify(this.getContext(), true, MCKeys.BROWSE_APPLY_FAILED.get() + ": " + e.getMessage());

                return;
            }

            PresetEntry created = this.store.create(entry);

            if (created == null)
            {
                PresetUi.notify(this.getContext(), true, MCKeys.MSG_STORE_ERROR.get());
                return;
            }

            this.selectedId = created.id;
            this.targetEntityId = "";
            this.refreshList();
            this.rebuildDetails();
            PresetUi.notify(this.getContext(), false, MCKeys.BROWSE_CAPTURED.get());
        });

        UIOverlay.addOverlay(context, dialog, 360, 0.72F);
    }
}
