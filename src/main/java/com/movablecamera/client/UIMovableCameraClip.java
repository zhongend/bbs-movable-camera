package com.movablecamera.client;

import com.movablecamera.clip.AnchorSegment;
import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.GizmoMath;
import com.movablecamera.core.Rig;
import com.movablecamera.core.RigMath;
import com.movablecamera.core.Vec3;
import com.movablecamera.preset.PresetDependencies;
import com.movablecamera.preset.PresetEntry;
import com.movablecamera.preset.PresetKind;
import com.movablecamera.preset.PresetPrecheck;
import com.movablecamera.preset.PresetSort;
import com.movablecamera.preset.PresetStore;
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.camera.clips.CameraClipContext;
import mchorse.bbs_mod.camera.data.Point;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.camera.values.ValuePoint;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.UIClipsPanel;
import mchorse.bbs_mod.ui.film.clips.UIKeyframeClip;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UISection;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIListOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.utils.clips.ClipContext;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Properties panel of {@link MovableCameraClip}. Everything a stock keyframe clip has is inherited
 * (channels, envelope, additive toggle, the keyframe editor); this adds the anchor section that
 * makes the whole layer movable and lets it ride replay entities, plus the timed binding switch
 * schedule (dynamic multi-character binding).
 */
public class UIMovableCameraClip extends UIKeyframeClip
{
    private UISection anchorSection;
    private UICirculate mode;
    private UIButton entityButton;
    private UIToggle followPitch;
    private UIButton rebaseButton;
    private UIButton resetButton;
    private UIToggle showPathToggle;
    private UIToggle showGizmoToggle;
    private final UIButton[] gizmoModes = new UIButton[3];
    private final UITrackpad[] anchorInputs = new UITrackpad[6];
    private UIButton activeSwitchButton;
    private AnchorSegment displayedSegment;
    private Film displayedFilm;
    private int displayedMode = -2;
    private UIButton importPresetButton;

    /* Layer-integrated preset browser (same store and placement flow as the BBS settings library). */
    private final PresetStore presetStore = MovableCameraStore.get();
    private final PresetUi.QueryFilter presetFilter = new PresetUi.QueryFilter();
    private UIElement presetRowsBox;
    private UITextbox presetSearch;
    private UICirculate presetKindFilter;
    private UIButton presetFavButton;
    private UIButton presetPlaceButton;
    private UIButton presetSaveButton;
    private UIButton presetLibraryButton;
    private final List<UIButton> presetRowButtons = new ArrayList<>();
    private final List<String> presetRowIds = new ArrayList<>();
    private String selectedPresetId = "";

    private UISection switchesSection;
    private UIButton addSwitchButton;
    private UIButton clearSwitchesButton;
    private final List<UIButton> switchRows = new ArrayList<>();

    public UIMovableCameraClip(MovableCameraClip clip, IUIClipsDelegate editor)
    {
        /* UIClip's constructor calls registerPanels() while subclass field initializers have NOT
         * run yet (presetFilter / presetRowButtons / presetStore would still be null). So only stock
         * panels are built during super(); addon sections that touch subclass fields are built here,
         * after super() and after all field initializers have completed. */
        super(clip, editor);

        this.anchorSection = this.buildAnchorSection();
        // Keep the two stock metadata rows first, but put layer controls before the envelope.
        if (this.panels.getChildren().size() > 2)
            this.panels.addBefore(this.panels.getChildren().get(2), this.anchorSection);
        else this.panels.add(this.anchorSection);

        this.switchesSection = this.buildSwitchesSection();
        this.panels.add(this.switchesSection);

        this.panels.add(this.buildPresetSection());
        this.panels.resize();
    }

    private UISection buildPresetSection()
    {
        this.presetFilter.sort = PresetSort.RECENTLY_UPDATED;

        this.presetSearch = new UITextbox(64, (text) ->
        {
            this.presetFilter.query = text == null ? "" : text;
            this.refreshPresetRows();
        });
        this.presetSearch.placeholder(MCKeys.PRESET_SEARCH);

        this.presetKindFilter = new UICirculate((b) ->
        {
            this.presetFilter.kindIndex = b.getValue();
            this.refreshPresetRows();
        });
        this.presetKindFilter.addLabel(MCKeys.FILTER_ALL);
        this.presetKindFilter.addLabel(MCKeys.LIB_KIND_CAMERA_SHORT);
        this.presetKindFilter.addLabel(MCKeys.LIB_KIND_BUNDLE);
        this.presetKindFilter.addLabel(MCKeys.LIB_KIND_CHARACTER_SHORT);

        this.presetFavButton = new UIButton(MCKeys.FILTER_FAVORITES, (b) ->
        {
            this.presetFilter.favoritesOnly = !this.presetFilter.favoritesOnly;
            this.presetFavButton.label = PresetUi.key((this.presetFilter.favoritesOnly ? "★ " : "☆ ") + MCKeys.FILTER_FAVORITES.get());
            this.refreshPresetRows();
        });

        this.presetRowsBox = new UIElement();
        this.presetRowsBox.column(2).stretch().vertical().height(20);

        this.presetPlaceButton = new UIButton(MCKeys.PRESET_PLACE_BTN, (b) -> this.placeSelectedPreset());
        this.presetPlaceButton.color(0x2f7d4f, 0x3c9963);
        this.presetPlaceButton.tooltip(MCKeys.PRESET_PLACE_TIP);

        this.presetSaveButton = new UIButton(MCKeys.PRESET_SAVE_BTN, (b) -> this.saveCurrentPreset());
        this.presetSaveButton.tooltip(MCKeys.PRESET_SAVE_TIP);

        this.presetLibraryButton = new UIButton(MCKeys.PRESET_LIBRARY_BTN, (b) ->
            PresetLibrarySettingsOpener.openLibrarySection(this.getContext()));
        this.presetLibraryButton.tooltip(MCKeys.PRESET_LIBRARY_TIP);

        UISection section = this.section(MCKeys.SECTION_PRESETS,
            this.presetSearch,
            UI.row(this.presetKindFilter, this.presetFavButton),
            this.presetRowsBox,
            this.presetPlaceButton,
            UI.row(this.presetSaveButton, this.presetLibraryButton)
        );

        // UIClipsPanel.pickClip calls fillData immediately after construction. Only precheck
        // the visible presets there, rather than twice on every layer selection.
        return section;
    }

    private void refreshPresetRows()
    {
        if (this.presetRowsBox == null)
        {
            return;
        }

        this.presetRowsBox.removeAll();
        this.presetRowButtons.clear();
        this.presetRowIds.clear();

        List<PresetEntry> entries = this.presetFilter.apply(this.presetStore);
        // Keep the selected row visible when a search is cleared or the recency order changes.
        // If necessary, use the last visible slot for it instead of silently picking row zero.
        if (entries.size() > 10)
        {
            for (int i = 10; i < entries.size(); i++)
            {
                if (entries.get(i).id.equals(this.selectedPresetId))
                {
                    entries = new ArrayList<>(entries);
                    Collections.swap(entries, 9, i);
                    break;
                }
            }
        }
        int shown = 0;

        for (PresetEntry entry : entries)
        {
            if (shown >= 10)
            {
                break;
            }

            PresetPrecheck.Result pre = PresetPrecheck.check(entry);
            UIButton row = new UIButton(PresetUi.key(PresetUi.rowTitle(entry) + "  ·  " + PresetUi.kindLabel(entry)), (b) ->
            {
                if (this.presetRowButtons.contains(b)) this.selectVisiblePreset(entry.id);
            });

            row.tooltip(PresetUi.key(PresetUi.rowSubtitle(entry, pre)));

            this.presetRowsBox.add(row);
            this.presetRowButtons.add(row);
            this.presetRowIds.add(entry.id);
            shown += 1;
        }

        if (entries.isEmpty())
        {
            UIButton empty = new UIButton(MCKeys.PRESET_LIST_EMPTY, (b) ->
                PresetLibrarySettingsOpener.openLibrarySection(this.getContext()));
            this.presetRowsBox.add(empty);
        }
        else if (entries.size() > shown)
        {
            UIButton more = new UIButton(PresetUi.key("… +" + (entries.size() - shown) + "  ·  " + MCKeys.PRESET_LIBRARY_BTN.get()),
                (b) -> PresetLibrarySettingsOpener.openLibrarySection(this.getContext()));
            this.presetRowsBox.add(more);
        }

        this.selectVisiblePreset(this.selectedPresetId);
        this.presetRowsBox.resize();

        if (this.panels != null && this.panels.hasParent())
        {
            this.panels.resize();
        }
    }

    /** Never place an invisible eleventh match. Selection alone must not rebuild the list,
     * rerun validation, or change scroll position while a row is handling a click. */
    private void selectVisiblePreset(String id)
    {
        this.selectedPresetId = this.presetRowIds.contains(id) ? id
            : this.presetRowIds.isEmpty() ? "" : this.presetRowIds.get(0);
        for (int i = 0; i < this.presetRowButtons.size(); i++)
        {
            boolean selected = this.presetRowIds.get(i).equals(this.selectedPresetId);
            this.presetRowButtons.get(i).color(selected ? 0x2b4b66 : 0x383838, selected ? 0x38607f : 0x505050);
        }
        this.presetPlaceButton.setEnabled(!this.selectedPresetId.isEmpty());
    }

    private UIFilmPanel filmPanelForPreset()
    {
        if (this.editor instanceof UIClipsPanel panel)
        {
            return panel.filmPanel;
        }

        return null;
    }

    private PresetEntry selectedPresetEntry()
    {
        return this.presetRowIds.contains(this.selectedPresetId) ? this.presetStore.get(this.selectedPresetId) : null;
    }

    private void placeSelectedPreset()
    {
        UIFilmPanel filmPanel = this.filmPanelForPreset();
        PresetEntry entry = this.selectedPresetEntry();

        if (entry == null)
        {
            this.refreshPresetRows();
            this.notify(MCKeys.EMPTY_SELECTION.get(), true);

            return;
        }

        if (filmPanel == null || filmPanel.getData() == null)
        {
            this.notify(MCKeys.BROWSE_NO_FILM.get(), true);

            return;
        }

        PresetPrecheck.Result pre = PresetPrecheck.check(entry);

        if (pre.blockingWithoutFilmTarget())
        {
            this.notify(pre.structureError ? MCKeys.PRECHECK_STRUCTURE_ERROR.get()
                : pre.emptyPreset ? MCKeys.DEP_KIND_EMPTY.get() : MCKeys.PRECHECK_SLOT_ERROR.get(), true);

            return;
        }

        if (pre.legacyNeedsEntity)
        {
            if (filmPanel.getData().replays.getList().isEmpty())
            {
                this.notify(MCKeys.MSG_NO_REPLAYS_IN_FILM.get(), true);

                return;
            }

            PresetUi.pickReplay(this.getContext(), filmPanel.getData(), MCKeys.BROWSE_BIND_BUTTON.get(), (id) ->
                this.startPresetPlacement(filmPanel, entry, id, false));

            return;
        }

        this.startPresetPlacement(filmPanel, entry, "", true);
    }

    private void startPresetPlacement(UIFilmPanel filmPanel, PresetEntry entry, String targetId, boolean checkDeps)
    {
        if (checkDeps)
        {
            PresetDependencies.Report report = PresetDependencies.analyze(entry);

            if (!report.ok())
            {
                UIContext context = this.getContext();

                if (context != null)
                {
                    UIOverlay.addOverlay(context, new UIDependencyOverlay(entry, this.presetStore, () ->
                    {
                        PresetEntry latest = this.presetStore.get(entry.id);

                        if (latest != null)
                        {
                            this.startPresetPlacement(filmPanel, latest, targetId, false);
                        }
                    }, this::refreshPresetRows), 440, 0.74F);
                }

                return;
            }
        }

        try
        {
            /* Layer-panel import reuses this layer in place as the main camera on confirm (recorded now,
             * verified by identity at confirm); ScenePresets skips reuse for pure character presets. */
            PlacementStage.start(filmPanel, entry, targetId, null, (MovableCameraClip) this.clip);
        }
        catch (Exception e)
        {
            MovableCameraClientAddon.LOGGER.error("Could not start placement stage from layer panel for preset {}: {}", entry.id, e.toString(), e);
            this.notify(e.getMessage() == null ? MCKeys.BROWSE_APPLY_FAILED.get() : e.getMessage(), true);
        }
    }

    private void saveCurrentPreset()
    {
        UIFilmPanel filmPanel = this.filmPanelForPreset();
        Film film = filmPanel == null ? null : filmPanel.getData();
        MovableCameraClip clip = (MovableCameraClip) this.clip;

        if (film == null)
        {
            this.notify(MCKeys.MSG_NO_FILM.get(), true);

            return;
        }

        try
        {
            PresetEntry created = PresetUi.captureAndStore(this.presetStore, film, clip);

            if (created == null)
            {
                this.notify(MCKeys.MSG_STORE_ERROR.get(), true);

                return;
            }

            this.selectedPresetId = created.id;
            this.refreshPresetRows();
            this.notify(MCKeys.BROWSE_CAPTURED.get() + ": " + created.name, false);
        }
        catch (Exception e)
        {
            this.notify(MCKeys.MSG_BUNDLE_CHARACTER_MISSING.get() + ": " + PresetUi.errorText(e), true);
        }
    }

    private UISection buildSwitchesSection()
    {
        MovableCameraClip clip = (MovableCameraClip) this.clip;

        this.addSwitchButton = new UIButton(MCKeys.BTN_ADD_SWITCH, (b) -> this.openSwitchPicker());
        this.addSwitchButton.tooltip(MCKeys.BTN_ADD_SWITCH_TOOLTIP);

        this.clearSwitchesButton = new UIButton(MCKeys.BTN_CLEAR_SWITCHES, (b) -> this.clearSwitches());
        this.clearSwitchesButton.tooltip(MCKeys.BTN_CLEAR_SWITCHES_TOOLTIP);

        UISection section = this.section(MCKeys.SECTION_SWITCHES, UI.row(this.addSwitchButton, this.clearSwitchesButton));

        return section;
    }

    private UISection buildAnchorSection()
    {
        /* this.clip is assigned by UIClip's constructor; this section is built after super() returns. */
        MovableCameraClip clip = (MovableCameraClip) this.clip;

        /* The mode switch is a change of reference frame, not a reset: onModeChanged converts the
         * anchor so the layer keeps its world pose at the cursor tick. */
        this.mode = new UICirculate((b) -> this.onModeChanged(b.getValue()));
        this.mode.addLabel(MCKeys.MODE_WORLD);
        this.mode.addLabel(MCKeys.MODE_ENTITY);
        this.mode.tooltip(MCKeys.BASE_ANCHOR_TIP);
        this.activeSwitchButton = new UIButton(MCKeys.ACTIVE_SWITCH, b ->
        {
            if (this.displayedSegment != null && this.targetCurrent()) this.openSegmentEditor(this.displayedSegment);
        });
        this.activeSwitchButton.color(0x2b4b66, 0x38607f);
        this.activeSwitchButton.tooltip(MCKeys.ACTIVE_SWITCH_TIP);

        this.entityButton = new UIButton(MCKeys.ENTITY_NONE, (b) -> this.openEntityPicker());
        this.entityButton.tooltip(MCKeys.ENTITY_SELECT_TOOLTIP);

        this.followPitch = this.toggle(MCKeys.FOLLOW_PITCH, clip.followPitch);
        this.followPitch.tooltip(MCKeys.FOLLOW_PITCH_TOOLTIP);

        IKey[] labels = {MCKeys.ANCHOR_POS_X, MCKeys.ANCHOR_POS_Y, MCKeys.ANCHOR_POS_Z,
            MCKeys.ANCHOR_YAW, MCKeys.ANCHOR_PITCH, MCKeys.ANCHOR_ROLL};
        for (int i = 0; i < this.anchorInputs.length; i++)
        {
            int axis = i;
            this.anchorInputs[i] = new UITrackpad(v -> this.editAnchorComponent(axis, v));
            this.anchorInputs[i].tooltip(labels[i]);
        }

        this.rebaseButton = new UIButton(MCKeys.BTN_REBASE, (b) -> this.rebaseToCamera());
        this.rebaseButton.tooltip(MCKeys.BTN_REBASE_TOOLTIP);

        this.resetButton = new UIButton(MCKeys.BTN_RESET, (b) -> this.resetAnchor());
        this.resetButton.tooltip(MCKeys.BTN_RESET_TOOLTIP);

        /* Preview visualization toggles (stored on the clip, so they travel with it). */
        this.showPathToggle = this.toggle(MCKeys.SHOW_PATH, clip.showPath);
        this.showPathToggle.tooltip(MCKeys.SHOW_PATH_TOOLTIP);
        this.showGizmoToggle = this.toggle(MCKeys.SHOW_GIZMO, clip.showGizmo);
        this.showGizmoToggle.tooltip(MCKeys.SHOW_GIZMO_TOOLTIP);

        IKey[] modes = {MCKeys.GIZMO_MODE_MOVE, MCKeys.GIZMO_MODE_ROTATE, MCKeys.GIZMO_MODE_BOTH};
        for (int i = 0; i < this.gizmoModes.length; i++)
        {
            int choice = i;
            this.gizmoModes[i] = new UIButton(modes[i], b -> this.chooseGizmoMode(choice));
            this.gizmoModes[i].tooltip(MCKeys.GIZMO_MODE_LABEL);
        }

        /* Layer-level preset import entry: opens the addon's library section; the chosen preset
         * still goes through the non-committal placement preview before touching the film. */
        this.importPresetButton = new UIButton(MCKeys.BTN_IMPORT_PRESET, (b) ->
            PresetLibrarySettingsOpener.openLibrarySection(this.getContext()));
        this.importPresetButton.tooltip(MCKeys.BTN_IMPORT_PRESET_TOOLTIP);

        /* Initial visibility before the first fillData() call. */
        boolean entityMode = clip.anchorMode.get() == MovableCameraClip.ANCHOR_ENTITY;

        this.entityButton.setVisible(entityMode);
        this.followPitch.setVisible(entityMode);
        this.rebaseButton.setVisible(!entityMode);
        this.activeSwitchButton.setVisible(false);

        return this.section(
            MCKeys.SECTION_ANCHOR,
            UI.row(this.gizmoModes[0], this.gizmoModes[1], this.gizmoModes[2]),
            UI.row(this.showPathToggle, this.showGizmoToggle),
            this.mode,
            this.activeSwitchButton,
            this.entityButton,
            this.followPitch,
            UI.row(this.anchorInputs[0], this.anchorInputs[1], this.anchorInputs[2]),
            UI.row(this.anchorInputs[3], this.anchorInputs[4], this.anchorInputs[5]),
            UI.row(this.rebaseButton, this.resetButton),
            this.importPresetButton
        );
    }

    /** Rebuilds the switch rows shown in the binding-schedule section. */
    private void refreshSwitchRows()
    {
        UISection section = this.switchesSection;

        if (section == null)
        {
            return;
        }

        MovableCameraClip clip = (MovableCameraClip) this.clip;

        for (UIButton row : this.switchRows)
        {
            section.fields.remove(row);
        }

        this.switchRows.clear();

        for (AnchorSegment segment : clip.segments.all())
        {
            UIButton row = new UIButton(IKey.constant(this.switchLabel(segment)), (b) -> this.openSegmentEditor(segment));

            section.fields.add(row);
            this.switchRows.add(row);
        }

        this.clearSwitchesButton.setVisible(!clip.segments.all().isEmpty());
        section.fields.resize();

        if (this.panels != null && this.panels.hasParent())
        {
            this.panels.resize();
        }
    }

    private String switchLabel(AnchorSegment segment)
    {
        float start = segment.start.get();
        String tick = start == (float) Math.floor(start) ? String.valueOf((int) start) : String.format("%.1f", start);
        String binding;

        if (segment.mode.get() == MovableCameraClip.ANCHOR_ENTITY)
        {
            String id = segment.entity.get();
            String name = "#" + id;

            if (id != null && !id.isEmpty())
            {
                Film film = this.editor.getFilm();
                Replay replay = film == null ? null : film.replays.getById(id);

                if (replay != null)
                {
                    name = replay.getName();
                }
            }

            binding = MCKeys.SWITCH_ENTITY.get() + ": " + name;
        }
        else
        {
            binding = MCKeys.SWITCH_WORLD.get();
        }

        return "@" + tick + "  →  " + binding;
    }

    private void chooseGizmoMode(int choice)
    {
        MovableCameraClip clip = (MovableCameraClip) this.clip;
        if (this.editor.getClip() != clip || (clip.gizmoMode.get() == choice && clip.showGizmo.get())) return;
        BaseValue.edit(clip, c ->
        {
            clip.gizmoMode.set(choice);
            clip.showGizmo.set(true);
        });
        this.refreshModes(clip);
    }

    private void refreshModes(MovableCameraClip clip)
    {
        int mode = clip.showGizmo.get() ? clip.gizmoMode.get() : -1;
        if (this.displayedMode == mode) return;
        this.displayedMode = mode;
        this.showGizmoToggle.setValue(clip.showGizmo.get());
        for (int i = 0; i < this.gizmoModes.length; i++)
            this.gizmoModes[i].color(i == mode ? 0x2b6581 : 0x383838, i == mode ? 0x367b99 : 0x505050);
    }

    /** The rendered target is a capability, not a path into a mutable segment list. An old
     * field losing focus after a seek/undo must never commit its value to a new segment. */
    private boolean targetCurrent()
    {
        MovableCameraClip clip = (MovableCameraClip) this.clip;
        return this.editor.getClip() == clip && this.displayedFilm != null && this.editor.getFilm() == this.displayedFilm
            && GizmoMath.containsIdentity(this.displayedFilm.camera.get(), clip)
            && clip.segmentAt(this.cursorLocalTime(clip)) == this.displayedSegment;
    }

    private void editAnchorComponent(int axis, double v)
    {
        if (!Double.isFinite(v) || !this.targetCurrent()) return;
        MovableCameraClip clip = (MovableCameraClip) this.clip;
        AnchorSegment segment = this.displayedSegment;
        if (segment != null)
        {
            // A switch's list index has no shared meaning across different layers.
            Point p = segment.pos.get();
            double before = switch (axis)
            {
                case 0 -> p.x;
                case 1 -> p.y;
                case 2 -> p.z;
                case 3 -> segment.yaw.get();
                case 4 -> segment.pitch.get();
                default -> segment.roll.get();
            };
            if (v == before) return;
            BaseValue.edit(clip, c ->
            {
                if (axis < 3) setPointAxis(segment.pos, axis, v);
                else (axis == 3 ? segment.yaw : axis == 4 ? segment.pitch : segment.roll).set(v);
            });
            return;
        }

        // Preserve native multi-selection for base anchors. Programmatic pickClip and undo
        // can leave the open layer outside UIClips.selection; never edit a stale selection.
        boolean multi = !(this.editor instanceof UIClipsPanel panel)
            || GizmoMath.containsIdentity(panel.clips.getClipsFromSelection(), clip);
        if (axis < 3)
        {
            if (multi) this.editor.editMultiple(clip.anchorPos, p -> setPointAxis(p, axis, v));
            else BaseValue.edit(clip.anchorPos, p -> setPointAxis(p, axis, v));
        }
        else
        {
            var angle = axis == 3 ? clip.anchorYaw : axis == 4 ? clip.anchorPitch : clip.anchorRoll;
            if (multi) this.editor.editMultiple(angle, a -> a.set(v));
            else BaseValue.edit(angle, a -> a.set(v));
        }
    }

    private static void setPointAxis(ValuePoint value, int axis, double v)
    {
        Point current = value.get();

        value.set(new Point(
            axis == 0 ? v : current.x,
            axis == 1 ? v : current.y,
            axis == 2 ? v : current.z
        ));
    }

    @Override
    public void fillData()
    {
        super.fillData();
        this.refreshAnchor(true);
        this.refreshSwitchRows();
        this.refreshPresetRows();
    }

    @Override
    public void render(UIContext context)
    {
        this.refreshAnchor(false);
        super.render(context);
    }

    private void refreshAnchor(boolean force)
    {
        MovableCameraClip clip = (MovableCameraClip) this.clip;
        this.refreshModes(clip);
        AnchorSegment segment = clip.segmentAt(this.cursorLocalTime(clip));
        Film film = this.editor.getFilm();
        boolean changed = segment != this.displayedSegment || film != this.displayedFilm;
        if (changed)
        {
            for (UITrackpad input : this.anchorInputs) if (input.isUserEditing()) return;
        }
        if (changed || force)
        {
            this.displayedSegment = segment;
            this.displayedFilm = film;
            boolean entityMode = clip.anchorMode.get() == MovableCameraClip.ANCHOR_ENTITY;
            this.mode.setVisible(segment == null);
            this.activeSwitchButton.setVisible(segment != null);
            if (segment != null)
                this.activeSwitchButton.label = IKey.constant(MCKeys.ACTIVE_SWITCH.get() + " " + this.switchLabel(segment));
            this.mode.setValue(entityMode ? MovableCameraClip.ANCHOR_ENTITY : MovableCameraClip.ANCHOR_WORLD);
            this.entityButton.label = IKey.constant(this.entityLabel(clip.anchorEntity.get()));
            this.entityButton.setVisible(segment == null && entityMode);
            this.followPitch.setVisible(segment == null && entityMode);
            this.rebaseButton.setVisible(segment == null && !entityMode);
            this.resetButton.label = segment == null ? MCKeys.BTN_RESET : MCKeys.RESET_SWITCH;
            if (changed && !force && this.panels.hasParent()) this.panels.resize();
        }

        AnchorGizmo.Draft draft = AnchorGizmo.draftFor(clip);
        if (draft != null && draft.segment() == segment)
        {
            Rig r = draft.offset();
            this.syncInput(0, r.x);
            this.syncInput(1, r.y);
            this.syncInput(2, r.z);
            this.syncInput(3, r.yaw);
            this.syncInput(4, r.pitch);
            this.syncInput(5, r.roll);
            return;
        }
        Point p = (segment == null ? clip.anchorPos : segment.pos).get();
        this.syncInput(0, p.x);
        this.syncInput(1, p.y);
        this.syncInput(2, p.z);
        this.syncInput(3, (segment == null ? clip.anchorYaw : segment.yaw).get());
        this.syncInput(4, (segment == null ? clip.anchorPitch : segment.pitch).get());
        this.syncInput(5, (segment == null ? clip.anchorRoll : segment.roll).get());
    }

    private void syncInput(int index, double value)
    {
        UITrackpad input = this.anchorInputs[index];
        if (!input.isUserEditing() && Double.compare(input.getValue(), value) != 0) input.setValue(value);
    }

    private String entityLabel(String id)
    {
        if (id == null || id.isEmpty())
        {
            return MCKeys.ENTITY_NONE.get();
        }

        Film film = this.editor.getFilm();

        if (film != null)
        {
            Replay replay = film.replays.getById(id);

            if (replay != null)
            {
                return replay.getName();
            }
        }

        return "#" + id;
    }

    private ClipContext clipContext()
    {
        if (this.editor instanceof UIClipsPanel panel)
        {
            return panel.filmPanel.getRunner().getContext();
        }

        return null;
    }

    /**
     * Anchor pose to pull a world-space key back into the layer frame at a local time. Follows the
     * schedule: live entities from the runner context are preferred, otherwise the bound replay's
     * own curve at {@code clip.tick + localTime} is used, so keying under any binding never falls
     * back to a raw offset by accident.
     */
    private Rig anchorForKeying(MovableCameraClip clip, ClipContext context, float localTime)
    {
        Film film = this.editor.getFilm();
        float filmTime = clip.tick.get() + localTime;
        MovableCameraClip.FrameLookup lookup = (id, followPitch) ->
        {
            if (id == null || id.isEmpty())
            {
                return null;
            }

            Replay replay = this.boundReplay(film, id);

            if (replay != null)
            {
                return MovableCameraClip.replayEntityFrame(replay, filmTime, followPitch);
            }

            if (context instanceof CameraClipContext cameraContext)
            {
                IEntity entity = cameraContext.entities.get(id);

                if (entity != null)
                {
                    return RigMath.entityFrame(entity.getX(), entity.getY(), entity.getZ(), entity.getYaw(), entity.getPitch(), followPitch);
                }
            }

            return null;
        };

        return clip.anchorWorldAt(localTime, false, lookup);
    }

    /* ------------------------------------------------------------ binding switches */

    private void openSwitchPicker()
    {
        UIContext context = this.getContext();
        Film film = this.editor.getFilm();

        if (context == null || film == null)
        {
            return;
        }

        Map<String, String> byLabel = new LinkedHashMap<>();
        UIListOverlayPanel picker = new UIListOverlayPanel(MCKeys.PICK_SWITCH_TITLE, null);

        picker.callback((picked) ->
        {
            String key = picked == null || picked.isEmpty() ? null : byLabel.get(picked.get(0));

            picker.close();

            if (key != null)
            {
                this.addSwitchAtCursor(key);
            }
        });

        /* Empty id = fixed world pose from the switch onward. */
        String worldLabel = MCKeys.SWITCH_WORLD.get() + "  ·  " + MCKeys.SWITCH_WORLD_HINT.get();
        byLabel.put(worldLabel, "");
        picker.addValues(Collections.singletonList(worldLabel));

        for (Replay replay : film.replays.getList())
        {
            String label = MCKeys.SWITCH_ENTITY.get() + ": " + replay.getName() + "  (" + replay.getId() + ")";
            byLabel.put(label, replay.getId());
            picker.addValues(Collections.singletonList(label));
        }

        UIOverlay.addOverlay(context, picker, 320, 0.6F);
    }

    /**
     * Inserts a binding switch at the cursor tick. Continuity first: the world anchor just before
     * the switch tick (left limit of the schedule) is evaluated, the new binding's offset is solved
     * from it ({@code O_new = E_new(T)^-1 o A_world(T^-)}, or the world pose itself for a world
     * switch) and only then stored. Both bindings therefore evaluate to the same world anchor at
     * the switch tick — the camera never jumps.
     *
     * @param entityId target character replay id, or {@code ""} for a fixed world pose
     */
    private void addSwitchAtCursor(String entityId)
    {
        MovableCameraClip clip = (MovableCameraClip) this.clip;
        Film film = this.editor.getFilm();

        if (film == null)
        {
            this.notify(MCKeys.MSG_NO_FILM.get(), true);

            return;
        }

        float duration = Math.max(1, clip.duration.get());
        UIContext context = this.getContext();
        float cursorFilm = this.preciseKeyframeCursor(context);
        float switchTick = Math.max(0F, Math.min(cursorFilm - clip.tick.get(), duration));
        /* Never delete an existing switch on collision: resolve to nearest free start instead. */
        float freeTick = clip.segments.findFreeStart(switchTick, duration, null);
        float filmTime = clip.tick.get() + freeTick;

        /* Binding in effect just before the switch tick. */
        Rig worldBefore = clip.anchorWorldAt(freeTick, true, MovableCameraClip.curveFrames(film, filmTime));

        AnchorSegment segment = new AnchorSegment("");
        boolean entityBound = entityId != null && !entityId.isEmpty();

        segment.start.set(freeTick);
        segment.followPitch.set(clip.followPitch.get());

        if (entityBound)
        {
            Replay target = film.replays.getById(entityId);

            if (target == null)
            {
                this.notify(MCKeys.MSG_ENTITY_MISSING.get(), true);

                return;
            }

            Rig newFrame = MovableCameraClip.replayEntityFrame(target, filmTime, clip.followPitch.get());
            Rig offset = RigMath.relative(newFrame, worldBefore);

            segment.mode.set(MovableCameraClip.ANCHOR_ENTITY);
            segment.entity.set(entityId);
            segment.slot.set(0);
            segment.setOffset(offset);
        }
        else
        {
            segment.mode.set(MovableCameraClip.ANCHOR_WORLD);
            segment.entity.set("");
            segment.slot.set(0);
            segment.followPitch.set(false);
            segment.setOffset(worldBefore);
        }

        BaseValue.edit(clip, (c) -> clip.segments.addSegment(segment));

        this.fillData();
        this.notify((entityBound ? MCKeys.MSG_SWITCH_ADDED : MCKeys.MSG_SWITCH_WORLD_ADDED).get(), false);
    }

    /** Exact keyframe authoring cursor: fractional when integer snapping is off, whole tick when on. */
    private float preciseKeyframeCursor(UIContext context)
    {
        float transition = context != null ? context.getTransition() : 0F;

        return this.editor.getKeyframeCursor(transition);
    }

    private void openSegmentEditor(AnchorSegment segment)
    {
        UIContext context = this.getContext();

        if (context == null)
        {
            return;
        }

        UIOverlay.addOverlay(context, new UISegmentEditOverlay(this.editor.getFilm(), (MovableCameraClip) this.clip, segment, this::fillData, () -> (double) this.preciseKeyframeCursor(this.getContext())), 300, 0.78F);
    }

    private void clearSwitches()
    {
        MovableCameraClip clip = (MovableCameraClip) this.clip;

        if (clip.segments.all().isEmpty())
        {
            return;
        }

        BaseValue.edit(clip, (c) -> clip.segments.clearSegments());
        this.fillData();
        this.notify(MCKeys.MSG_SWITCH_CLEARED.get(), false);
    }

    /* ------------------------------------------------------------ actions */

    private void openEntityPicker()
    {
        if (!this.targetCurrent() || this.displayedSegment != null) return;
        UIContext context = this.getContext();
        Film film = this.editor.getFilm();

        if (context == null || film == null)
        {
            return;
        }

        Map<String, String> byLabel = new LinkedHashMap<>();
        UIListOverlayPanel picker = new UIListOverlayPanel(MCKeys.PICK_REPLAY_TITLE, null);

        picker.callback((picked) ->
        {
            String id = picked == null || picked.isEmpty() ? null : byLabel.get(picked.get(0));

            picker.close();

            if (id != null && film == this.editor.getFilm() && this.targetCurrent() && this.displayedSegment == null)
            {
                /* Picking a character switches the reference while keeping the layer's world
                 * anchor pose at the cursor tick — the camera does not jump. */
                this.rebindToCharacter(id);
                this.fillData();
            }
        });

        for (Replay replay : film.replays.getList())
        {
            String label = replay.getName() + "  (" + replay.getId() + ")";

            byLabel.put(label, replay.getId());
            picker.addValues(Collections.singletonList(label));
        }

        UIOverlay.addOverlay(context, picker, 280, 0.55F);
    }

    private void notify(String key, boolean error)
    {
        UIContext context = this.getContext();

        if (context == null)
        {
            return;
        }

        if (error)
        {
            context.notifyError(IKey.constant(key));
        }
        else
        {
            context.notifySuccess(IKey.constant(key));
        }
    }

    /**
     * Moves the layer's pivot to the current camera while keeping the world path unchanged:
     * every local key is re-expressed in the new anchor frame. The anchor lands on the camera's
     * position with zero rotation, so anchoring later edits to the camera is a no-op for the shot.
     */
    private void rebaseToCamera()
    {
        if (!this.targetCurrent() || this.displayedSegment != null) return;
        Camera camera = this.editor.getCamera();

        if (camera == null)
        {
            return;
        }

        MovableCameraClip clip = (MovableCameraClip) this.clip;
        Rig target = MovableCameraClip.poseOf(new Position(camera));

        /* The film is passed so that, with binding switches present, every key's world pose is
         * evaluated under the binding active at that key's tick before re-expressing it.
         * rebaseAnchor wraps its own writes in a single notification transaction. */
        clip.rebaseAnchor(this.editor.getFilm(), this.clipContext(), target);

        this.fillData();
        this.notify(MCKeys.MSG_REBASED.get(), false);
    }

    private Replay boundReplay(Film film, String id)
    {
        return film == null || id == null || id.isEmpty() ? null : film.replays.getById(id);
    }

    /** Cursor position in clip-local time, clamped to the layer duration. */
    private float cursorLocalTime(MovableCameraClip clip)
    {
        float t = this.editor.getKeyframeCursor(0F) - clip.tick.get();

        return Math.max(0F, Math.min(t, Math.max(0, clip.duration.get())));
    }

    /** Frame lookup backed by replay curves at the given clip-local time. */
    private MovableCameraClip.FrameLookup curveFramesAt(MovableCameraClip clip, float localTime)
    {
        return MovableCameraClip.curveFrames(this.editor.getFilm(), clip.tick.get() + localTime);
    }

    /**
     * Re-roots the base binding on {@code entityId} while keeping its world anchor pose at the
     * cursor tick. Delegates to the shared no-jump character conversion on the clip.
     */
    private void rebindToCharacter(String entityId)
    {
        MovableCameraClip clip = (MovableCameraClip) this.clip;
        Film film = this.editor.getFilm();

        if (this.boundReplay(film, entityId) == null
            || !clip.rebindBaseToCharacter(entityId, this.curveFramesAt(clip, this.cursorLocalTime(clip)), clip.followPitch.get()))
        {
            this.notify(MCKeys.MSG_ENTITY_MISSING.get(), true);
        }
    }

    /**
     * Reference-frame change. Both directions are chosen so the layer's world anchor pose at the
     * cursor tick stays continuous:
     * <ul>
     *   <li>world -> character: {@code O = E(t)^-1 o A_world(t)} (if a character is already chosen;
     *       otherwise the anchor falls back to the world pose until a character is picked, and
     *       picking one performs the same conversion);</li>
     *   <li>character -> world: {@code A_world = E(t) o O}.</li>
     * </ul>
     */
    private void onModeChanged(int newMode)
    {
        if (!this.targetCurrent() || this.displayedSegment != null) return;
        MovableCameraClip clip = (MovableCameraClip) this.clip;
        int oldMode = clip.anchorMode.get();

        if (newMode == oldMode)
        {
            this.fillData();

            return;
        }

        if (newMode == MovableCameraClip.ANCHOR_ENTITY)
        {
            String id = clip.anchorEntity.get();

            if (this.boundReplay(this.editor.getFilm(), id) != null)
            {
                this.rebindToCharacter(id);
            }
            else
            {
                /* No character yet: the layer keeps its world pose (anchorWorld falls back to the
                 * offset while no entity is bound) and the next character pick converts it. */
                BaseValue.edit(clip, (c) -> clip.anchorMode.set(MovableCameraClip.ANCHOR_ENTITY));
            }
        }
        else
        {
            float localTime = this.cursorLocalTime(clip);
            Rig worldAtCursor = clip.anchorWorldAt(localTime, false, this.curveFramesAt(clip, localTime));

            BaseValue.edit(clip, (c) ->
            {
                clip.anchorMode.set(MovableCameraClip.ANCHOR_WORLD);
                clip.anchorSlot.set(0);
                clip.setBaseOffset(worldAtCursor);
            });
        }

        this.fillData();
    }

    private void resetAnchor()
    {
        if (!this.targetCurrent()) return;
        MovableCameraClip clip = (MovableCameraClip) this.clip;
        AnchorSegment segment = this.displayedSegment;
        Rig before = segment == null ? clip.anchorOffset() : segment.offset();
        if (before.x == 0 && before.y == 0 && before.z == 0 && before.yaw == 0 && before.pitch == 0 && before.roll == 0) return;

        BaseValue.edit(clip, (c) ->
        {
            Rig zero = new Rig(0, 0, 0, 0, 0, 0);
            if (segment == null) clip.setBaseOffset(zero);
            else segment.setOffset(zero);
        });

        this.refreshAnchor(true);
        this.notify(MCKeys.MSG_RESET.get(), false);
    }

    /* ------------------------------------------------------------ world -> local keying */

    @Override
    public void editClip(Position position)
    {
        MovableCameraClip clip = (MovableCameraClip) this.clip;
        ClipContext clipContext = this.clipContext();
        UIContext context = this.getContext();
        float tick = this.editor.getKeyframeCursor(context == null ? 0F : context.getTransition()) - clip.tick.get();
        float factor = clip.envelope.factorEnabled(clip.duration.get(), tick);

        Rig anchor = this.anchorForKeying(clip, clipContext, tick);

        if (clip.additive.get())
        {
            Position underneath = clip.getUnderneath();

            if (underneath == null || tick <= 0F || factor == 0F || !clip.enabled.get())
            {
                return;
            }

            /* World delta -> local delta: rotate the offset vector back by the anchor. */
            Vec3 delta = RigMath.vector(RigMath.inverse(anchor), new Vec3(
                position.point.x - underneath.point.x,
                position.point.y - underneath.point.y,
                position.point.z - underneath.point.z
            ));

            this.insertAdditiveKeyframe(clip, tick, clip.x, delta.x / factor);
            this.insertAdditiveKeyframe(clip, tick, clip.y, delta.y / factor);
            this.insertAdditiveKeyframe(clip, tick, clip.z, delta.z / factor);
            this.insertAdditiveKeyframe(clip, tick, clip.yaw, (position.angle.yaw - underneath.angle.yaw) / factor);
            this.insertAdditiveKeyframe(clip, tick, clip.pitch, (position.angle.pitch - underneath.angle.pitch) / factor);
            this.insertAdditiveKeyframe(clip, tick, clip.roll, (position.angle.roll - underneath.angle.roll) / factor);
            this.insertAdditiveKeyframe(clip, tick, clip.fov, (position.angle.fov - underneath.angle.fov) / factor);

            return;
        }

        /* The key equation in the other direction: Local = Anchor^-1 o World. */
        Position local = new Position();
        Rig localRig = RigMath.relative(anchor, MovableCameraClip.poseOf(position));

        local.point.set(localRig.x, localRig.y, localRig.z);
        local.angle.set((float) localRig.yaw, (float) localRig.pitch, (float) localRig.roll, position.angle.fov);

        if (!clip.distance.isEmpty())
        {
            double distance = clip.distance.interpolate(tick);

            if (distance != 0D)
            {
                org.joml.Vector3f rotation = mchorse.bbs_mod.utils.joml.Matrices.rotation(
                    mchorse.bbs_mod.utils.MathUtils.toRad(local.angle.pitch),
                    mchorse.bbs_mod.utils.MathUtils.toRad(-local.angle.yaw - 180)
                );

                local.point.x -= rotation.x * distance;
                local.point.y -= rotation.y * distance;
                local.point.z -= rotation.z * distance;
            }
        }

        this.insertKeyframe(tick, clip.x, local.point.x);
        this.insertKeyframe(tick, clip.y, local.point.y);
        this.insertKeyframe(tick, clip.z, local.point.z);
        this.insertKeyframe(tick, clip.yaw, local.angle.yaw);
        this.insertKeyframe(tick, clip.pitch, local.angle.pitch);
        this.insertKeyframe(tick, clip.roll, local.angle.roll);
        this.insertKeyframe(tick, clip.fov, local.angle.fov);
    }

    private void insertKeyframe(float tick, mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> channel, double value)
    {
        mchorse.bbs_mod.utils.keyframes.KeyframeSegment<Double> segment = channel.findSegment(tick);
        int insert = channel.insert(tick, value);

        if (segment != null)
        {
            channel.get(insert).copyOverExtra(segment.a);
        }
    }

    private void insertAdditiveKeyframe(MovableCameraClip clip, float tick, mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> channel, double offset)
    {
        double reference = clip.additiveReferenceOf(channel);
        boolean hasZero = false;

        for (int i = 0; i < channel.getKeyframes().size(); i++)
        {
            if (channel.getKeyframes().get(i).getTick() == 0F)
            {
                hasZero = true;

                break;
            }
        }

        if (!hasZero)
        {
            this.insertKeyframe(0F, channel, reference);
        }

        this.insertKeyframe(tick, channel, reference - offset);
    }
}
