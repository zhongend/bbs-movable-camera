package com.movablecamera.client;

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.GizmoMath;
import com.movablecamera.core.PlacementMath;
import com.movablecamera.core.Rig;
import com.movablecamera.core.RigMath;
import com.movablecamera.core.Vec3;
import com.movablecamera.preset.MovableCameraSettings;
import com.movablecamera.preset.PresetEntry;
import com.movablecamera.preset.PresetKind;
import com.movablecamera.preset.PresetPrecheck;
import com.movablecamera.preset.ScenePresets;
import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.BBSSettings;
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.camera.controller.ICameraController;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.ui.EditorLayoutNode;
import mchorse.bbs_mod.settings.values.ui.ValueEditorLayout;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.framework.elements.IUIElement;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.UIScreen;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.utils.Area;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Non-committal Cities: Skylines-style placement stage for loading a preset.
 *
 * <p>Before confirmation the target film is <b>never</b> touched: bundled characters are rendered
 * from a detached temporary {@link Film} through a {@link StageFilmController} registered on BBS's
 * {@code Films} (with {@code getActors() == null} so server actors are never driven and client
 * actions are skipped), while cameras are drawn as trajectory paths and heading markers. A group
 * translation gizmo moves every preview character and camera by the exact same delta. Clicking
 * Confirm applies the snapshot once through {@link PresetUi#applyWithOptions}; Cancel simply removes
 * the preview and restores the previous editing state.</p>
 */
public final class PlacementStage
{
    private static final double[][] COLORS = {
        {0.20, 0.85, 1.00},
        {1.00, 0.62, 0.20},
        {0.95, 0.42, 0.92},
        {0.40, 1.00, 0.55},
        {0.95, 0.90, 0.35}
    };

    private static PlacementStage current;

    public static PlacementStage get()
    {
        return current;
    }

    public static boolean isActive()
    {
        return current != null && !current.closed;
    }

    public static boolean isActiveFor(UIFilmPanel panel)
    {
        return isActive() && current.filmPanel == panel;
    }

    /** Called from the Fabric client tick so safety checks keep running even if the HUD is hidden. */
    public static void tickSafety()
    {
        PlacementStage stage = current;

        if (stage != null && !stage.closed)
        {
            stage.safetyCheck();
        }
        else if (stage != null && current == stage)
        {
            current = null;
        }
    }

    public final PresetEntry entry;
    public final UIFilmPanel filmPanel;
    public final Film targetFilm;
    public final Film previewFilm;
    public final String stageFilmId;
    public final Vec3 initialPlacement;
    public final int baseTick;
    public final String targetEntityId;
    public final UIDashboard ownerDashboard;
    /** World instance at preview entry: identity-checked so dimension switch / reconnect exits cleanly. */
    public final World initialWorld;

    /** Localized entry rejection (conflict / start failure) displayed verbatim by callers. */
    public static final class EntryException extends IllegalStateException
    {
        public EntryException(String message)
        {
            super(message);
        }

        public EntryException(String message, Throwable cause)
        {
            super(message, cause);
        }
    }

    public Vec3 placement;
    public boolean autoPlayOnConfirm = true;
    private boolean calibrateAfterConfirm;
    public Vec3 initialGroupCenter = new Vec3(0D, 0D, 0D);

    public double orbitYaw;
    public double orbitPitch;
    public double orbitDistance;
    public double viewCenterX;
    public double viewCenterY;
    public double viewCenterZ;

    public boolean previewPlaying = true;
    public float previewFilmTime;

    /** Placement HUD state: layout shared with the overlay, explicit user HUD state and page, drag hint text. */
    public PlacementMath.HudLayout hudLayout;
    public int hudState = PlacementMath.HudLayout.STATE_AUTO;
    public int hudPage;
    public String dragHintText = "";

    /** Pure input guard shared by tool hooks and overlay (single Enter entry + exclusive drag owner). */
    public final com.movablecamera.core.PlacementInputGuard inputGuard = new com.movablecamera.core.PlacementInputGuard();

    private PlacementMath.HudLayout cachedHudLayout;
    private int cachedHudLayoutHash = Integer.MIN_VALUE;
    private boolean hudPressActive;
    private int hudPressButton = -1;
    private boolean confirming;

    private final StageFilmController stageController;
    private final StageCameraController cameraController;

    /* Original editor state, restored on cancel when still valid. */
    private final boolean originalWasPlaying;
    private final boolean originalWasFlying;
    private final int originalCursor;
    private boolean pausedByStage;
    private boolean flightDisabledByStage;
    private boolean followSuppressed;
    private boolean followSettingRestored;
    private boolean originalPlayerFollowsCamera;
    private boolean filmControllerAdded;
    private boolean cameraControllerAdded;

    /* Drag state. dragMode: 0 none, 1..3 = X/Y/Z axes, 4 = XZ horizontal plane / center handle. */
    public int dragMode;
    public int viewDragMode;
    public int hoverMode;
    public int viewDragButton = -1;
    private int dragButton = -1;
    private int dragStartMouseX;
    private int dragStartMouseY;
    private boolean dragMoved;
    private double dragStartParam;
    private Vec3 dragStartHit;
    private Vec3 dragBasePlacement;
    private Vec3 dragAxisOrigin;
    private int lastMouseX;
    private int lastMouseY;
    private long lastFrameNanos;
    private boolean closed;
    private boolean topDownView;
    public UIElement hudCard;
    private UIPlacementDockPanel dockPanel;

    /* Cached baseline trajectory samples (preview film only, placement-independent). */
    private final List<PathCache> pathCaches = new ArrayList<>();
    private final List<Vec3> baselinePoints = new ArrayList<>();

    /** Target layer instance recorded at preview start for layer-entry import (null = create new layers). */
    public final MovableCameraClip targetLayer;

    private PlacementStage(UIFilmPanel filmPanel, PresetEntry entry, String targetEntityId, Vec3 placementOverride,
        MovableCameraClip targetLayer)
    {
        this.filmPanel = filmPanel;
        this.targetFilm = filmPanel.getData();
        this.targetLayer = targetLayer;
        this.initialWorld = MinecraftClient.getInstance().world;
        this.entry = entry.copy();
        this.targetEntityId = targetEntityId == null ? "" : targetEntityId;
        this.initialPlacement = placementOverride != null ? placementOverride : PresetUi.defaultPlacement(filmPanel, this.entry);
        this.placement = this.initialPlacement;
        this.autoPlayOnConfirm = MovableCameraSettings.autoPlay();
        this.baseTick = Math.max(0, filmPanel.getCursor());
        this.previewFilmTime = this.baseTick;
        this.ownerDashboard = this.filmPanel.dashboard;
        this.originalWasPlaying = filmPanel.isRunning();
        this.originalWasFlying = filmPanel.isFlying();
        this.originalCursor = filmPanel.getCursor();

        this.stageFilmId = "movablecamera_stage_" + Long.toHexString(System.nanoTime());
        this.previewFilm = new Film();
        this.previewFilm.setId(this.stageFilmId);

        this.buildPreviewContent();
        this.buildPreviewEvaluator();
        this.computeInitialGroupCenter();
        this.buildPathCaches();

        this.stageController = new StageFilmController(this.previewFilm, this);
        this.cameraController = new StageCameraController(this);
        this.lastFrameNanos = System.nanoTime();

        Position view = new Position(filmPanel.getWorldCamera());

        this.orbitYaw = view.angle.yaw;
        this.orbitPitch = MovableCameraSettings.birdEyePitch();
        this.fitViewInternal();
    }

    private static final String DOCK_EDIT_AREA_ID = "editArea";
    private String savedDockLayoutId;
    private EditorLayoutNode savedDockLayoutRoot;
    private Set<String> savedDockHiddenPanels;
    private boolean dockLayoutTouched;

    private void installDockPanel()
    {
        if (this.filmPanel == null || this.filmPanel.editArea == null || this.filmPanel.dock == null)
        {
            throw new IllegalStateException(MCKeys.PLACE_DOCK_FAILED.get());
        }

        /* Snapshot raw layout + hidden set (not dock.getLayoutRoot(), which already reconciles). */
        ValueEditorLayout layouts = BBSSettings.editorLayoutSettings;
        String editorLayoutId = this.filmPanel.isReplayEditorSelected() ? ValueEditorLayout.FILM_REPLAY : ValueEditorLayout.FILM_CAMERA;

        this.savedDockLayoutId = layouts.isBound(editorLayoutId) ? editorLayoutId : ValueEditorLayout.FILM;
        this.savedDockLayoutRoot = layouts.getLayout(this.savedDockLayoutId, EditorLayoutNode::defaultFilmLayout);
        this.savedDockHiddenPanels = new HashSet<>(layouts.getHiddenPanels(this.savedDockLayoutId));
        this.dockLayoutTouched = true;

        this.activatePropertiesDock();

        this.dockPanel = new UIPlacementDockPanel(this.filmPanel);
        this.dockPanel.full(this.filmPanel.editArea);
        this.filmPanel.editArea.add(this.dockPanel);
        this.dockPanel.setVisible(true);
        this.dockPanel.setEnabled(true);

        this.filmPanel.dock.setupFlex(true);
        this.filmPanel.updateTabVisibility();
        this.filmPanel.dock.resize();
        this.filmPanel.editArea.resize();
        this.dockPanel.resize();

        if (this.dockPanel.getParent() != this.filmPanel.editArea
            || !this.filmPanel.editArea.getChildren().contains(this.dockPanel)
            || this.dockPanel.area.w <= 0 || this.dockPanel.area.h <= 0)
        {
            throw new IllegalStateException(MCKeys.PLACE_DOCK_FAILED.get());
        }
    }

    /** Makes sure editArea is present, unhidden and its stack's active tab, without pushing layout undo. */
    private void activatePropertiesDock()
    {
        if (this.savedDockLayoutId == null || this.filmPanel == null || this.filmPanel.dock == null)
        {
            return;
        }

        ValueEditorLayout layouts = BBSSettings.editorLayoutSettings;
        Set<String> unhidden = new HashSet<>(layouts.getHiddenPanels(this.savedDockLayoutId));
        unhidden.remove(DOCK_EDIT_AREA_ID);
        layouts.setHiddenPanels(this.savedDockLayoutId, unhidden);

        EditorLayoutNode current = layouts.getLayout(this.savedDockLayoutId, EditorLayoutNode::defaultFilmLayout);
        Set<String> ids = new HashSet<>();
        EditorLayoutNode.collectPanelIds(current, ids);

        EditorLayoutNode next = ids.contains(DOCK_EDIT_AREA_ID)
            ? current
            : EditorLayoutNode.copyWithInsertSplitAtRoot(current, DOCK_EDIT_AREA_ID, EditorLayoutNode.EDGE_RIGHT, 0.25F);
        next = EditorLayoutNode.copyWithStackActivePanel(next, DOCK_EDIT_AREA_ID, DOCK_EDIT_AREA_ID);

        layouts.setLayout(this.savedDockLayoutId, next);
        this.filmPanel.dock.setupFlex(true);
        this.filmPanel.dock.refreshVisibility();
    }

    /** Restores exact pre-preview layout root, hidden panels and properties panel visibility (idempotent). */
    private void restorePropertiesDock()
    {
        if (!this.dockLayoutTouched || this.filmPanel == null || this.filmPanel.dock == null || this.savedDockLayoutId == null)
        {
            return;
        }

        this.dockLayoutTouched = false;

        try
        {
            ValueEditorLayout layouts = BBSSettings.editorLayoutSettings;
            layouts.setLayout(this.savedDockLayoutId, this.savedDockLayoutRoot);
            layouts.setHiddenPanels(this.savedDockLayoutId, new HashSet<>(this.savedDockHiddenPanels));
            this.filmPanel.dock.setupFlex(true);
            layouts.setHiddenPanels(this.savedDockLayoutId, new HashSet<>(this.savedDockHiddenPanels));
            this.filmPanel.updateTabVisibility();
            this.filmPanel.dock.resize();
        }
        catch (RuntimeException e)
        {
            MovableCameraClientAddon.LOGGER.warn("Could not restore film dock layout after placement", e);
        }

        this.savedDockLayoutId = null;
        this.savedDockLayoutRoot = null;
        this.savedDockHiddenPanels = null;
    }

    /** Cheap per-frame guard: keeps our dock panel on top inside editArea and editArea active/visible. */
    private void ensureDockPanelAccessible()
    {
        if (this.closed || this.dockPanel == null || this.filmPanel == null || this.filmPanel.editArea == null)
        {
            return;
        }

        UIElement area = this.filmPanel.editArea;
        List<IUIElement> children = area.getChildren();
        boolean topmost = !children.isEmpty() && children.get(children.size() - 1) == this.dockPanel;

        if (this.dockPanel.getParent() != area)
        {
            area.add(this.dockPanel);
            area.resize();
        }
        else if (!topmost)
        {
            this.dockPanel.removeFromParent();
            area.add(this.dockPanel);
        }

        boolean active = this.filmPanel.dock == null || this.filmPanel.dock.isPanelActive(DOCK_EDIT_AREA_ID);

        if (!active || !area.isVisible())
        {
            this.activatePropertiesDock();
        }

        if (!area.isVisible())
        {
            area.setVisible(true);
        }
        if (!this.dockPanel.isVisible())
        {
            this.dockPanel.setVisible(true);
        }
        if (!this.dockPanel.isEnabled())
        {
            this.dockPanel.setEnabled(true);
        }
    }

    public void setCalibrateAfterConfirm(boolean value)
    {
        this.calibrateAfterConfirm = value;
    }

    public boolean isTopDown()
    {
        return this.topDownView;
    }

    public boolean isClosed()
    {
        return this.closed;
    }

    /** Starts a placement session with default placement. */
    public static PlacementStage start(UIFilmPanel filmPanel, PresetEntry entry, String targetEntityId)
    {
        return start(filmPanel, entry, targetEntityId, null, null);
    }

    /** Starts a placement session; optional placementOverride seeds the gizmo's starting position. */
    public static PlacementStage start(UIFilmPanel filmPanel, PresetEntry entry, String targetEntityId, Vec3 placementOverride)
    {
        return start(filmPanel, entry, targetEntityId, placementOverride, null);
    }

    /** Starts a placement session with optional layer target to reuse in place on confirm. */
    public static PlacementStage start(UIFilmPanel filmPanel, PresetEntry entry, String targetEntityId, Vec3 placementOverride,
        MovableCameraClip targetLayer)
    {
        if (filmPanel == null || filmPanel.getData() == null)
        {
            throw new EntryException(MCKeys.BROWSE_NO_FILM.get());
        }

        if (entry == null)
        {
            throw new EntryException(MCKeys.PRECHECK_STRUCTURE_ERROR.get());
        }

        World entryWorld = MinecraftClient.getInstance().world;

        if (entryWorld == null)
        {
            throw new EntryException(MCKeys.PLACE_NO_WORLD.get());
        }

        /* Pre-entry conflict checks BEFORE any temporary editor state changes or closing active sessions. */
        mchorse.bbs_mod.ui.film.controller.UIFilmController controller = filmPanel.getController();
        boolean controllerRec = controller != null && controller.isRecording();
        boolean videoRec = filmPanel.recorder != null && filmPanel.recorder.isRecording();
        boolean exporting = filmPanel.recorder != null && filmPanel.recorder.isExporting();
        boolean controlling = controller != null && (controller.isControlling() || controller.getControlled() != null);
        int conflict = com.movablecamera.core.PlacementLifecycle.preflightConflict(controllerRec, videoRec, exporting, controlling);

        if (conflict != com.movablecamera.core.PlacementLifecycle.CONFLICT_NONE)
        {
            String msg = conflict == com.movablecamera.core.PlacementLifecycle.CONFLICT_RECORDING
                ? MCKeys.PLACE_CONFLICT_RECORDING.get()
                : conflict == com.movablecamera.core.PlacementLifecycle.CONFLICT_EXPORT
                    ? MCKeys.PLACE_CONFLICT_EXPORT.get()
                    : MCKeys.PLACE_CONFLICT_CONTROL.get();

            throw new EntryException(msg);
        }

        if (isActive())
        {
            current.cancel(false);
        }

        PresetPrecheck.Result pre = PresetPrecheck.check(entry);

        if (pre.blockingWithoutFilmTarget())
        {
            throw new EntryException(MCKeys.PRECHECK_SLOT_ERROR.get());
        }

        if (pre.legacyNeedsEntity && (targetEntityId == null || targetEntityId.isEmpty()))
        {
            throw new EntryException(MCKeys.BROWSE_ENTITY_NEEDED.get());
        }

        PlacementStage stage;

        try
        {
            stage = new PlacementStage(filmPanel, entry, targetEntityId, placementOverride, targetLayer);
        }
        catch (RuntimeException e)
        {
            MovableCameraClientAddon.LOGGER.error("Failed to construct placement preview content for {}", entry.id, e);
            throw new EntryException(String.format(Locale.ROOT, MCKeys.PLACE_ENTER_FAILED.get(), PresetUi.errorText(e)), e);
        }

        stage.originalPlayerFollowsCamera = mchorse.bbs_mod.BBSSettings.editorPlayerFollowsCamera.get();

        try
        {
            /* Each step records its own applied flag so failure at ANY step rolls back exactly what succeeded. */
            mchorse.bbs_mod.BBSSettings.editorPlayerFollowsCamera.set(false);
            filmPanel.setPlayerToCamera(false);
            stage.followSuppressed = true;

            if (filmPanel.isRunning())
            {
                filmPanel.togglePlayback();
                stage.pausedByStage = !filmPanel.isRunning();
            }

            filmPanel.setFlight(false);
            stage.flightDisabledByStage = stage.originalWasFlying;

            BBSModClient.getFilms().add(stage.stageController);
            stage.filmControllerAdded = BBSModClient.getFilms().getControllers().contains(stage.stageController);

            BBSModClient.getCameraController().add(stage.cameraController);
            stage.cameraControllerAdded = BBSModClient.getCameraController().has(stage.cameraController);

            current = stage;
            stage.installDockPanel();
        }
        catch (RuntimeException e)
        {
            if (current == stage)
            {
                current = null;
            }

            stage.closed = true;

            try
            {
                stage.cleanupStageObjects(true);
            }
            catch (RuntimeException cleanupError)
            {
                e.addSuppressed(cleanupError);
            }

            MovableCameraClientAddon.LOGGER.error("Failed to start placement stage; temporary state rolled back", e);

            throw new EntryException(String.format(Locale.ROOT, MCKeys.PLACE_ENTER_FAILED.get(), PresetUi.errorText(e)), e);
        }

        try
        {
            PresetUi.notify(filmPanel.getContext(), false, MCKeys.PLACE_ENTERED_MSG.get());
        }
        catch (RuntimeException notifyError)
        {
            MovableCameraClientAddon.LOGGER.warn("Could not show placement entered notification", notifyError);
        }

        return stage;
    }

    public static void cancelCurrent(boolean notifyUser)
    {
        if (isActive())
        {
            current.cancel(notifyUser);
        }
    }

    /* Isolated preview camera pipeline: deep-copied target camera layers + preset layers placed at
     * their exact formal insertion layers/ticks, evaluated with additive, envelope and bindings. */
    private com.movablecamera.clip.CameraPipelineSnapshot previewSnapshot;
    private final List<MovableCameraClip> presetEvalClips = new ArrayList<>();
    private final java.util.IdentityHashMap<MovableCameraClip, Integer> evalIndexByClip = new java.util.IdentityHashMap<>();
    private List<String> previewSlotIds = new ArrayList<>();
    private Vec3 lastEvalPlacement;
    private Vec3 lastPathPlacement;

    private void buildPreviewContent()
    {
        com.movablecamera.preset.PresetStructure.Shape shape = com.movablecamera.preset.PresetStructure.validate(this.entry.kind, this.entry.payload);
        List<mchorse.bbs_mod.data.types.MapType> replayMaps = shape == com.movablecamera.preset.PresetStructure.Shape.SCENE
            ? ScenePresets.prepareReplays(this.entry.payload, this.initialPlacement, this.baseTick)
            : new ArrayList<>();
        List<String> previewIds = new ArrayList<>();

        if (!replayMaps.isEmpty())
        {
            List<Replay> replays = ScenePresets.instantiateReplays(this.previewFilm, replayMaps);

            for (Replay replay : replays)
            {
                previewIds.add(replay.getId());
            }
        }

        this.previewSlotIds = previewIds;

        mchorse.bbs_mod.utils.factory.IFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory =
            BBSMod.getFactoryCameraClips();
        Vec3 p = this.initialPlacement;

        if (shape == com.movablecamera.preset.PresetStructure.Shape.SINGLE_CAMERA)
        {
            ScenePresets.applyCameraTo(factory, this.entry.payload.getMap("camera"), this.previewFilm.camera, p, this.baseTick, this.targetEntityId);
        }
        else if (shape == com.movablecamera.preset.PresetStructure.Shape.SCENE)
        {
            ScenePresets.TimedFrameLookup frames = ScenePresets.filmTimedFrames(this.previewFilm);

            for (mchorse.bbs_mod.data.types.BaseType type : this.entry.payload.getList("cameras"))
            {
                if (!type.isMap() || !type.asMap().has("clip", mchorse.bbs_mod.data.types.BaseType.TYPE_MAP))
                {
                    continue;
                }

                mchorse.bbs_mod.data.types.MapType camEntry = type.asMap();
                int cameraTick = Math.max(0, this.baseTick + camEntry.getInt("offset_tick", 0));

                ScenePresets.applySceneCameraTo(factory, camEntry.getMap("clip"), camEntry.getInt("bind", -1), previewIds,
                    this.previewFilm.camera, p, cameraTick, frames, cameraTick);
            }
        }
    }

    /** Builds the isolated combined camera pipeline mirroring formal apply's insertion layers and ticks. */
    private void buildPreviewEvaluator()
    {
        mchorse.bbs_mod.utils.factory.IFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory =
            BBSMod.getFactoryCameraClips();

        this.previewSnapshot = new com.movablecamera.clip.CameraPipelineSnapshot(this.targetFilm != null ? this.targetFilm.camera : null, factory);
        mchorse.bbs_mod.utils.clips.Clips combined = this.previewSnapshot.getIsolatedClips();
        this.presetEvalClips.clear();
        this.evalIndexByClip.clear();
        this.lastEvalPlacement = null;

        if (this.entry.kind == PresetKind.CAMERA && this.entry.payload.has("camera", mchorse.bbs_mod.data.types.BaseType.TYPE_MAP))
        {
            MovableCameraClip c = ScenePresets.applyCameraTo(factory, this.entry.payload.getMap("camera"), combined, this.initialPlacement, this.baseTick, this.targetEntityId);
            this.presetEvalClips.add(c);
            this.previewSnapshot.trackIds(c);
        }
        else if (this.entry.payload.has("cameras", mchorse.bbs_mod.data.types.BaseType.TYPE_LIST))
        {
            ScenePresets.TimedFrameLookup frames = ScenePresets.filmTimedFrames(this.previewFilm);

            for (mchorse.bbs_mod.data.types.BaseType type : this.entry.payload.getList("cameras"))
            {
                if (!type.isMap() || !type.asMap().has("clip", mchorse.bbs_mod.data.types.BaseType.TYPE_MAP))
                {
                    continue;
                }

                mchorse.bbs_mod.data.types.MapType camEntry = type.asMap();
                int cameraTick = Math.max(0, this.baseTick + camEntry.getInt("offset_tick", 0));
                MovableCameraClip c = ScenePresets.applySceneCameraTo(factory, camEntry.getMap("clip"), camEntry.getInt("bind", -1),
                    this.previewSlotIds, combined, this.initialPlacement, cameraTick, frames, cameraTick);

                this.presetEvalClips.add(c);
                this.previewSnapshot.trackIds(c);
            }
        }

        /* Map both isolated preset copies and baseline preview clips (same payload order) to indices. */
        int index = 0;

        for (MovableCameraClip c : this.presetEvalClips)
        {
            this.evalIndexByClip.put(c, index++);
        }

        int baselineIndex = 0;

        for (mchorse.bbs_mod.utils.clips.Clip clip : this.previewFilm.camera.get())
        {
            if (clip instanceof MovableCameraClip mc && baselineIndex < this.presetEvalClips.size())
            {
                this.evalIndexByClip.put(mc, baselineIndex++);
            }
        }
    }

    /** Updates isolated preset copies' anchor & segment fields to exact formal placement maps for atPlacement. */
    private void ensurePreviewPlacementApplied(Vec3 atPlacement)
    {
        if (atPlacement.equals(this.lastEvalPlacement))
        {
            return;
        }

        Vec3 safeAt = atPlacement;

        for (int i = 0; i < this.presetEvalClips.size(); i++)
        {
            MovableCameraClip target = this.presetEvalClips.get(i);
            mchorse.bbs_mod.data.types.MapType prepared = null;

            if (this.entry.kind == PresetKind.CAMERA && this.entry.payload.has("camera", mchorse.bbs_mod.data.types.BaseType.TYPE_MAP) && i == 0)
            {
                MovableCameraClip.FrameLookup refFrames = MovableCameraClip.curveFrames(this.targetFilm, this.baseTick);

                prepared = ScenePresets.prepareCameraMap(this.entry.payload.getMap("camera"), safeAt, this.targetEntityId, this.initialPlacement, refFrames);
            }
            else if (this.entry.payload.has("cameras", mchorse.bbs_mod.data.types.BaseType.TYPE_LIST) && i < this.entry.payload.getList("cameras").size())
            {
                mchorse.bbs_mod.data.types.BaseType item = this.entry.payload.getList("cameras").get(i);

                if (item.isMap() && item.asMap().has("clip", mchorse.bbs_mod.data.types.BaseType.TYPE_MAP))
                {
                    mchorse.bbs_mod.data.types.MapType camEntry = item.asMap();
                    Vec3 delta = this.groupDelta();
                    ScenePresets.TimedFrameLookup frames = (id, followPitch, filmTime) ->
                    {
                        Rig rig = ScenePresets.filmTimedFrames(this.previewFilm).frame(id, followPitch, filmTime);

                        return rig == null || delta.isZero() ? rig
                            : new Rig(rig.x + delta.x, rig.y + delta.y, rig.z + delta.z, rig.yaw, rig.pitch, rig.roll);
                    };

                    prepared = ScenePresets.prepareSceneCameraMap(camEntry.getMap("clip"), camEntry.getInt("bind", -1),
                        this.previewSlotIds, safeAt, frames, target.tick.get());
                }
            }

            if (prepared == null)
            {
                continue;
            }

            double px = target.anchorPos.get().x, py = target.anchorPos.get().y, pz = target.anchorPos.get().z;

            if (prepared.has("anchor_pos", mchorse.bbs_mod.data.types.BaseType.TYPE_MAP))
            {
                mchorse.bbs_mod.data.types.MapType posMap = prepared.getMap("anchor_pos");

                px = posMap.getDouble("x", px);
                py = posMap.getDouble("y", py);
                pz = posMap.getDouble("z", pz);
            }

            target.setBaseOffset(new Rig(px, py, pz,
                prepared.getDouble("anchor_yaw", target.anchorYaw.get()),
                prepared.getDouble("anchor_pitch", target.anchorPitch.get()),
                prepared.getDouble("anchor_roll", target.anchorRoll.get())));
            target.anchorMode.set(prepared.getInt("anchor_mode", target.anchorMode.get()));
            target.anchorEntity.set(prepared.getString("anchor_entity", target.anchorEntity.get()));
            target.anchorSlot.set(prepared.getInt("anchor_slot", target.anchorSlot.get()));
            target.followPitch.set(prepared.getBool("follow_pitch", target.followPitch.get()));

            if (prepared.has("segments", mchorse.bbs_mod.data.types.BaseType.TYPE_LIST))
            {
                target.segments.fromData(prepared.get("segments"));
                target.segments.sortByStart();
            }

            this.previewSnapshot.trackIds(target);
        }

        this.lastEvalPlacement = safeAt;
    }

    /**
     * Character frame lookup at filmTime that resolves preview characters first (shifted by group delta
     * relative to initialPlacement, matching how preview characters are drawn) and falls back to the
     * target film for legacy presets referencing an existing target character (which never moves).
     */
    private MovableCameraClip.FrameLookup previewFramesAtPlacement(float filmTime, Vec3 groupDelta)
    {
        MovableCameraClip.FrameLookup preview = MovableCameraClip.curveFrames(this.previewFilm, filmTime);
        MovableCameraClip.FrameLookup target = MovableCameraClip.curveFrames(this.targetFilm, filmTime);

        return (id, followPitch) ->
        {
            Rig rig = preview.frame(id, followPitch);

            if (rig != null)
            {
                return groupDelta == null || groupDelta.isZero()
                    ? rig
                    : new Rig(rig.x + groupDelta.x, rig.y + groupDelta.y, rig.z + groupDelta.z, rig.yaw, rig.pitch, rig.roll);
            }

            return target.frame(id, followPitch);
        };
    }

    private float previewLocalTime(MovableCameraClip clip)
    {
        return Math.max(0F, Math.min(clip.duration.get(), this.previewFilmTime - clip.tick.get()));
    }

    /** Full pipeline preview pose (lower target layers, insertion layer, additive, envelope, bindings). */
    private Rig previewCameraPose(MovableCameraClip clip, float localTime)
    {
        this.ensurePreviewPlacementApplied(this.placement);

        Integer index = this.evalIndexByClip.get(clip);

        if (this.previewSnapshot == null || index == null || index < 0 || index >= this.presetEvalClips.size())
        {
            float filmTimeFallback = clip.tick.get() + localTime;
            Vec3 gd = this.groupDelta();

            return clip.cameraWorldAtWithFrames(localTime, this.previewFramesAtPlacement(filmTimeFallback, gd));
        }

        MovableCameraClip evalClip = this.presetEvalClips.get(index);
        float[] tf = com.movablecamera.clip.CameraPipelineSnapshot.ticksAndFraction(evalClip.tick.get(), evalClip.duration.get(), localTime);
        float evaluatedFilmTime = (float) ((int) tf[0]) + tf[1];
        Vec3 delta = this.groupDelta();
        MovableCameraClip.FrameLookup frames = this.previewFramesAtPlacement(evaluatedFilmTime, delta);
        mchorse.bbs_mod.camera.data.Position pos = this.previewSnapshot.evaluate(
            (int) tf[0], tf[1], null, frames, evalClip.layer.get(), evalClip);

        return MovableCameraClip.poseOf(pos);
    }

    private void computeInitialGroupCenter()
    {
        List<Vec3> samples = this.collectSamples(false);

        Vec3 center = new Vec3(this.initialPlacement.x, this.initialPlacement.y, this.initialPlacement.z);

        if (!samples.isEmpty())
        {
            double sx = 0D, sy = 0D, sz = 0D;

            for (Vec3 v : samples)
            {
                sx += v.x;
                sy += v.y;
                sz += v.z;
            }

            center = new Vec3(sx / samples.size(), sy / samples.size(), sz / samples.size());
        }

        this.initialGroupCenter = center;
        this.viewCenterX = center.x;
        this.viewCenterY = center.y;
        this.viewCenterZ = center.z;
    }

    /** Samples preview geometry in initial-placement space (independent of the current placement). */
    private List<Vec3> collectSamples(boolean forRadius)
    {
        List<Vec3> samples = new ArrayList<>();
        float span = Math.max(1F, this.entry.duration());

        for (Replay replay : this.previewFilm.replays.getList())
        {
            float[] ticks = forRadius
                ? new float[] {this.baseTick, this.baseTick + span * 0.5F, this.baseTick + span}
                : new float[] {this.baseTick, this.baseTick + span / 3F, this.baseTick + span * 2F / 3F, this.baseTick + span};

            for (float tick : ticks)
            {
                float sample = replay.looping.get() > 0
                    ? ((tick % replay.looping.get()) + replay.looping.get()) % replay.looping.get()
                    : tick;
                double x = replay.keyframes.x.interpolate(sample);
                double y = replay.keyframes.y.interpolate(sample);
                double z = replay.keyframes.z.interpolate(sample);

                samples.add(new Vec3(x, y, z));

                if (forRadius)
                {
                    /* Character height so the framing leaves headroom above the feet. */
                    samples.add(new Vec3(x, y + 1.85D, z));
                }
            }
        }

        for (mchorse.bbs_mod.utils.clips.Clip clip : this.previewFilm.camera.get())
        {
            if (clip instanceof MovableCameraClip mc)
            {
                float dur = Math.max(1F, mc.duration.get());
                int count = forRadius ? 8 : 6;

                for (int i = 0; i < count; i++)
                {
                    float localT = dur * i / (count - 1F);
                    Rig w = this.previewCameraPose(mc, localT);

                    samples.add(new Vec3(w.x, w.y, w.z));
                }
            }
        }

        return samples;
    }

    private void buildPathCaches()
    {
        this.pathCaches.clear();
        this.baselinePoints.clear();

        for (mchorse.bbs_mod.utils.clips.Clip clip : this.previewFilm.camera.get())
        {
            if (!(clip instanceof MovableCameraClip mc))
            {
                continue;
            }

            PathCache cache = new PathCache();

            cache.clip = mc;
            cache.duration = Math.max(1F, mc.duration.get());

            for (float tick : cache.keyTicks(mc))
            {
                if (tick >= 0F && tick <= cache.duration)
                {
                    cache.keyLocalTicks.add(tick);
                }
            }

            fillPathCache(cache, false);
            this.pathCaches.add(cache);
        }

        for (Vec3 p : this.collectSamples(true))
        {
            this.baselinePoints.add(p);
        }

        this.lastPathPlacement = this.placement;
    }

    /** Displayed path samples are cached at the initial placement; moving the group only offsets
     * them by the placement delta when drawing (rigid translation), never re-evaluates the pipeline. */
    private void ensureDisplayPathsFresh()
    {
        this.lastPathPlacement = this.placement;
    }

    private void fillPathCache(PathCache cache, boolean includeBaseline)
    {
        cache.samples.clear();
        cache.keyPoses.clear();

        int samples = Math.min(72, Math.max(12, (int) cache.duration));

        for (int i = 0; i <= samples; i++)
        {
            float localT = cache.duration * i / samples;
            Rig pose = this.previewCameraPose(cache.clip, localT);

            cache.samples.add(new Vec3(pose.x, pose.y, pose.z));

            if (includeBaseline)
            {
                this.baselinePoints.add(new Vec3(pose.x, pose.y, pose.z));
            }
        }

        cache.start = this.previewCameraPose(cache.clip, 0F);
        cache.end = this.previewCameraPose(cache.clip, cache.duration);

        for (float tick : cache.keyLocalTicks)
        {
            Rig pose = this.previewCameraPose(cache.clip, tick);

            cache.keyPoses.add(new Vec3(pose.x, pose.y, pose.z));
        }
    }

    /** Radius of preview geometry around the initial center — translation-invariant by construction. */
    private double estimateRadius()
    {
        return PlacementMath.radius3D(this.baselinePoints, this.initialGroupCenter);
    }

    public Vec3 groupDelta()
    {
        return new Vec3(
            this.placement.x - this.initialPlacement.x,
            this.placement.y - this.initialPlacement.y,
            this.placement.z - this.initialPlacement.z
        );
    }

    public Vec3 gizmoOrigin()
    {
        Vec3 d = this.groupDelta();

        return new Vec3(this.initialGroupCenter.x + d.x, this.initialGroupCenter.y + d.y, this.initialGroupCenter.z + d.z);
    }

    public void setPlacement(double x, double y, double z)
    {
        if (finite(x) && finite(y) && finite(z))
        {
            this.placement = new Vec3(x, y, z);
            this.lastPathPlacement = null;
        }
    }

    private static boolean finite(double v)
    {
        return !Double.isNaN(v) && !Double.isInfinite(v);
    }

    public void placeFromPlayer()
    {
        MinecraftClient mc = MinecraftClient.getInstance();

        if (mc.player != null)
        {
            this.setPlacement(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        }
    }

    public void placeAheadOfView()
    {
        double distance = MovableCameraSettings.placeDistance();
        Rig orientation = new Rig(0D, 0D, 0D, this.orbitYaw, 0D, 0D);
        Vec3 fwd = RigMath.vector(orientation, new Vec3(0D, 0D, -1D));
        double horiz = Math.max(1E-6D, Math.hypot(fwd.x, fwd.z));
        double x = this.viewCenterX + fwd.x / horiz * distance;
        double z = this.viewCenterZ + fwd.z / horiz * distance;

        this.setPlacement(x, this.placement.y, z);
        this.snapPlacementToGround();
    }

    public void snapPlacementToGround()
    {
        MinecraftClient mc = MinecraftClient.getInstance();
        World world = mc.world;

        if (world == null || world != this.initialWorld || mc.player == null || this.closed)
        {
            return;
        }

        double x = this.placement.x;
        double z = this.placement.z;
        int bottom = world.getBottomY();
        int top = world.getTopY();
        final World probeWorld = world;

        /* Downward-only ray starting at most 0.6-1.5 blocks above feet: never hits an indoor roof above
         * the placement point, escapes slightly embedded slabs, handles negative Y and partial blocks. */
        double groundY = com.movablecamera.core.GroundSnapMath.findGroundY(this.placement.y, bottom, top, (fromY, toY) ->
        {
            if (fromY <= toY)
            {
                return Double.NaN;
            }

            BlockHitResult hit = probeWorld.raycast(new RaycastContext(
                new Vec3d(x, fromY, z), new Vec3d(x, toY, z),
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player));

            if (hit == null || hit.getType() == net.minecraft.util.hit.HitResult.Type.MISS)
            {
                return Double.NaN;
            }

            double hy = hit.getPos().y;
            return Double.isFinite(hy) ? hy : Double.NaN;
        });

        if (Double.isFinite(groundY))
        {
            this.setPlacement(x, groundY, z);
        }
        else
        {
            PresetUi.notify(this.filmPanel.getContext(), true, MCKeys.PLACE_GROUND_NONE.get());
        }
    }

    public void resetPlacement()
    {
        this.setPlacement(this.initialPlacement.x, this.initialPlacement.y, this.initialPlacement.z);
    }

    public void fitView()
    {
        this.topDownView = false;
        fitViewInternal();
    }

    private void fitViewInternal()
    {
        Vec3 origin = this.gizmoOrigin();

        this.viewCenterX = origin.x;
        this.viewCenterY = origin.y;
        this.viewCenterZ = origin.z;
        this.orbitPitch = MovableCameraSettings.birdEyePitch();

        double radius = this.estimateRadius();
        double fovDeg = 70D;

        if (this.filmPanel.getCamera() != null)
        {
            float fov = this.filmPanel.getCamera().fov;

            if (fov > 0.01F && Float.isFinite(fov))
            {
                fovDeg = Math.toDegrees(fov);
            }
        }

        Area viewport = this.filmPanel.preview.getViewport();
        double aspect = viewport != null && viewport.h > 0 ? viewport.w / (double) viewport.h : 16D / 9D;
        double hudFrac = viewport != null && viewport.h > 0 && this.hudLayout != null
            ? Math.min(0.35D, this.hudLayout.h / (double) viewport.h) : 0D;
        double dist = PlacementMath.fitViewDistance(radius, fovDeg, aspect);

        /* Reserve a little room for the HUD overlay above the subject. */
        dist *= 1D + hudFrac * 0.6D;

        this.orbitDistance = Math.max(6D, Math.min(600D, dist * MovableCameraSettings.birdEyeDistanceScale()));
    }

    public void toggleTopDown()
    {
        this.topDownView = !this.topDownView;
        this.orbitPitch = this.topDownView ? 86D : MovableCameraSettings.birdEyePitch();
    }

    public void centerViewOnGroup()
    {
        Vec3 g = this.gizmoOrigin();

        this.viewCenterX = g.x;
        this.viewCenterY = g.y;
        this.viewCenterZ = g.z;
    }

    public float previewEndTime()
    {
        float end = this.baseTick + Math.max(20, this.entry.duration());

        for (Replay replay : this.previewFilm.replays.getList())
        {
            end = Math.max(end, replay.getLastKeyframeTick() + 1F);
        }

        for (mchorse.bbs_mod.utils.clips.Clip clip : this.previewFilm.camera.get())
        {
            end = Math.max(end, clip.tick.get() + clip.duration.get());
        }

        return end;
    }

    public void cancel(boolean notifyUser)
    {
        if (this.closed)
        {
            return;
        }

        this.closed = true;
        this.cleanupStageObjects(true);

        if (notifyUser)
        {
            PresetUi.notify(this.filmPanel.getContext(), false, MCKeys.PLACE_CANCELLED_MSG.get());
        }
    }

    private static boolean presetHasCameraLayers(PresetEntry entry)
    {
        com.movablecamera.preset.PresetStructure.Shape shape = com.movablecamera.preset.PresetStructure.validate(entry.kind, entry.payload);

        if (shape == com.movablecamera.preset.PresetStructure.Shape.SINGLE_CAMERA)
        {
            return entry.payload.has("camera", mchorse.bbs_mod.data.types.BaseType.TYPE_MAP);
        }

        return entry.payload.has("cameras", mchorse.bbs_mod.data.types.BaseType.TYPE_LIST)
            && !entry.payload.getList("cameras").isEmpty();
    }

    public boolean confirm(boolean openCalibration)
    {
        if (this.closed || this.confirming)
        {
            return false;
        }

        this.confirming = true;

        try
        {
            return this.confirmInternal(openCalibration);
        }
        finally
        {
            this.confirming = false;
        }
    }

    private boolean confirmInternal(boolean openCalibration)
    {
        if (!this.contextStillValid())
        {
            try
            {
                PresetUi.notify(this.filmPanel.getContext(), true, MCKeys.PLACE_CONFIRM_STALE.get());
            }
            catch (RuntimeException notifyError)
            {
                MovableCameraClientAddon.LOGGER.warn("Could not display stale confirm notice", notifyError);
            }

            this.cancel(false);

            return false;
        }

        PresetEntry snapshot = this.entry.copy();
        UIFilmPanel panel = this.filmPanel;
        Vec3 finalPlacement = this.placement;
        int tick = this.baseTick;
        String targetId = this.targetEntityId;
        boolean autoPlay = this.autoPlayOnConfirm;
        MovableCameraClip reuseForApply = null;

        if (this.targetLayer != null && presetHasCameraLayers(snapshot))
        {
            for (mchorse.bbs_mod.utils.clips.Clip c : panel.getData().camera.get())
            {
                if (c == this.targetLayer)
                {
                    reuseForApply = this.targetLayer;
                    break;
                }
            }

            if (reuseForApply == null)
            {
                /* Identity verification failed: the recorded layer instance is no longer in the film.
                 * Refuse cleanly without touching formal data and without closing the preview. */
                try
                {
                    PresetUi.notify(panel.getContext(), true, MCKeys.PLACE_TARGET_LAYER_GONE.get());
                }
                catch (RuntimeException notifyError)
                {
                    MovableCameraClientAddon.LOGGER.warn("Could not display target layer identity notice", notifyError);
                }

                return false;
            }
        }

        this.closed = true;
        this.cleanupStageObjects(false);

        PresetUi.ApplyOutcome outcome;

        try
        {
            PresetUi.ApplyOptions options = new PresetUi.ApplyOptions();

            options.placement = finalPlacement;
            options.referencePlacement = this.initialPlacement;
            options.tick = tick;
            options.targetEntityId = targetId;
            options.autoPlay = autoPlay;
            options.switchToCameraPov = true;
            options.reuseCamera = reuseForApply;

            /* Formal commit happens here; ScenePresets.apply rolls back atomically on failure. */
            outcome = PresetUi.applyWithOptions(panel, snapshot, options);
        }
        catch (Exception e)
        {
            MovableCameraClientAddon.LOGGER.error("Placement confirm failed for preset {}: {}", snapshot.id, e.toString(), e);

            String reason = MCKeys.BROWSE_APPLY_FAILED.get() + ": " + PresetUi.errorText(e);

            try
            {
                PresetUi.notify(panel.getContext(), true, reason);
            }
            catch (RuntimeException notifyError)
            {
                MovableCameraClientAddon.LOGGER.warn("Could not display failure notification", notifyError);
            }

            return false;
        }

        /* Data is committed to the film now. Subsequent usage-count, summary or calibration UI failures
         * must NEVER prompt a reload or repeat apply. */

        try
        {
            MovableCameraStore.get().touch(snapshot.id);
        }
        catch (RuntimeException touchError)
        {
            MovableCameraClientAddon.LOGGER.warn("Preset committed but usage count touch failed for {}", snapshot.id, touchError);
        }

        try
        {
            String summary = PresetUi.formatApplySummary(snapshot, outcome);

            PresetUi.notify(panel.getContext(), false, summary);
        }
        catch (RuntimeException summaryError)
        {
            MovableCameraClientAddon.LOGGER.warn("Preset committed but apply summary notification failed", summaryError);
        }

        if ((openCalibration || this.calibrateAfterConfirm) && outcome.mainClip != null)
        {
            try
            {
                UIContext context = panel.getContext();

                if (context != null)
                {
                    mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay.addOverlay(
                        context, new UICalibrationOverlay(panel, outcome.mainClip), 580, 0.86F
                    );
                }
            }
            catch (RuntimeException calibError)
            {
                MovableCameraClientAddon.LOGGER.error("Preset committed but calibration panel failed to open", calibError);

                try
                {
                    PresetUi.notify(panel.getContext(), true, String.format(Locale.ROOT,
                        MCKeys.PLACE_CALIB_OPEN_FAILED.get(), PresetUi.errorText(calibError)));
                }
                catch (RuntimeException notifyError)
                {
                    MovableCameraClientAddon.LOGGER.warn("Could not display calibration failure notice", notifyError);
                }
            }
        }

        return true;
    }

    /** Full world/film/dashboard/panel/preview identity validity shared by confirm and safety checks. */
    public boolean contextStillValid()
    {
        boolean sameWorld = MinecraftClient.getInstance().world != null && MinecraftClient.getInstance().world == this.initialWorld;
        boolean sameFilm = this.filmPanel != null && this.filmPanel.getData() == this.targetFilm;
        boolean dashCurrent = this.ownerDashboard == null
            || (UIScreen.getCurrentMenu() == this.ownerDashboard && this.ownerDashboard.getPanels() != null);
        boolean panelSelected = this.ownerDashboard == null
            || (this.ownerDashboard.getPanels() != null && this.ownerDashboard.getPanels().panel == this.filmPanel);
        boolean previewOk = this.filmPanel != null && this.filmPanel.preview != null && this.filmPanel.preview.getViewport() != null;

        return com.movablecamera.core.PlacementLifecycle.contextStillValid(sameWorld, sameFilm, dashCurrent, panelSelected, previewOk);
    }

    private void cleanupStageObjects(boolean restoreOriginal)
    {
        /* Remove only this stage's controllers; removals are idempotent and individually guarded. */
        try
        {
            BBSModClient.getFilms().remove(this.stageFilmId);
        }
        catch (RuntimeException e)
        {
            MovableCameraClientAddon.LOGGER.warn("Could not remove placement stage film controller cleanly", e);
        }

        this.filmControllerAdded = false;

        try
        {
            BBSModClient.getCameraController().remove(this.cameraController);
        }
        catch (RuntimeException e)
        {
            MovableCameraClientAddon.LOGGER.warn("Could not remove placement stage camera controller cleanly", e);
        }

        this.cameraControllerAdded = false;

        this.inputGuard.reset();
        this.clearDragFields();
        this.hoverMode = 0;
        this.hudPressActive = false;
        this.hudPressButton = -1;
        this.cachedHudLayout = null;
        this.cachedHudLayoutHash = Integer.MIN_VALUE;
        this.hudCard = null;
        this.hudLayout = null;

        if (this.dockPanel != null)
        {
            this.dockPanel.setEnabled(false);
            this.dockPanel.setVisible(false);
            this.dockPanel.removeFromParent();
            this.dockPanel = null;
        }

        this.restorePropertiesDock();

        if (current == this)
        {
            current = null;
        }

        boolean editorIntact = false;

        try
        {
            editorIntact = this.contextStillValid();
        }
        catch (RuntimeException e)
        {
            editorIntact = false;
        }

        boolean panelRunning = false, panelFlying = false;
        if (this.filmPanel != null)
        {
            try { panelRunning = this.filmPanel.isRunning(); } catch (RuntimeException ignored) {}
            try { panelFlying = this.filmPanel.isFlying(); } catch (RuntimeException ignored) {}
        }

        boolean followNeedsRestore = this.followSuppressed && !this.followSettingRestored;
        com.movablecamera.core.PlacementLifecycle.RestorePlan plan = com.movablecamera.core.PlacementLifecycle.computeRestore(
            restoreOriginal, this.pausedByStage, this.originalWasPlaying, this.flightDisabledByStage, this.originalWasFlying,
            followNeedsRestore, editorIntact, panelRunning, panelFlying);

        /* Global follow setting is ALWAYS restored once, regardless of dashboard/panel closure. */
        if (!this.followSettingRestored && this.followSuppressed)
        {
            this.followSettingRestored = true;
            this.followSuppressed = false;

            try
            {
                mchorse.bbs_mod.BBSSettings.editorPlayerFollowsCamera.set(this.originalPlayerFollowsCamera);

                if (this.filmPanel != null)
                {
                    this.filmPanel.setPlayerToCamera(this.originalPlayerFollowsCamera);
                }
            }
            catch (RuntimeException e)
            {
                MovableCameraClientAddon.LOGGER.warn("Could not restore editorPlayerFollowsCamera setting", e);
            }
        }

        /* Never reactivate playback/flight on a closed, switched or invalid panel/world. */
        if (editorIntact && this.filmPanel != null)
        {
            if (plan.restoreCursor)
            {
                try
                {
                    if (this.filmPanel.getCursor() != this.originalCursor)
                    {
                        this.filmPanel.setCursor(this.originalCursor);
                    }
                }
                catch (RuntimeException e)
                {
                    MovableCameraClientAddon.LOGGER.warn("Could not restore editor cursor", e);
                }
            }

            if (plan.restorePlayback)
            {
                try
                {
                    if (!this.filmPanel.isRunning())
                    {
                        this.filmPanel.togglePlayback();
                    }
                }
                catch (RuntimeException e)
                {
                    MovableCameraClientAddon.LOGGER.warn("Could not restore playback state", e);
                }
            }

            if (plan.restoreFlight)
            {
                try
                {
                    if (!this.filmPanel.isFlying())
                    {
                        this.filmPanel.setFlight(true);
                    }
                }
                catch (RuntimeException e)
                {
                    MovableCameraClientAddon.LOGGER.warn("Could not restore flight state", e);
                }
            }
        }

        this.pausedByStage = false;
        this.flightDisabledByStage = false;
    }

    /* ------------------------------------------------------------ safety / per-frame update */

    private void safetyCheck()
    {
        if (this.closed)
        {
            return;
        }

        boolean invalid;

        try
        {
            invalid = !this.contextStillValid();
        }
        catch (RuntimeException e)
        {
            invalid = true;
        }

        if (invalid)
        {
            this.cancel(false);
        }
    }

    public void update(UIContext context, Area viewport)
    {
        if (this.closed)
        {
            return;
        }

        try
        {
            this.safetyCheck();

            if (this.closed)
            {
                return;
            }

            this.ensureDockPanelAccessible();

            long now = System.nanoTime();
            float dt = Math.min(0.1F, Math.max(0F, (now - this.lastFrameNanos) / 1E9F));

            this.lastFrameNanos = now;

            if (this.previewPlaying)
            {
                this.previewFilmTime += dt * 20F;

                float end = this.previewEndTime();

                if (this.previewFilmTime >= end)
                {
                    this.previewFilmTime = this.baseTick;
                }
            }

            if (!this.gizmoHandlesAllowed())
            {
                this.hoverMode = 0;

                if (this.dragMode != 0)
                {
                    /* F8 hidden mid-drag: stop Gizmo drag cleanly (preview placement stays where it is). */
                    this.endDrags();
                }
            }

            this.updateHover(context, viewport);
            this.updateActiveDrags(context, viewport);

            if (this.viewDragMode == 0 && this.dragMode == 0)
            {
                this.lastMouseX = context.mouseX;
                this.lastMouseY = context.mouseY;
            }
        }
        catch (RuntimeException e)
        {
            MovableCameraClientAddon.LOGGER.error("Placement stage update failed; cancelling preview", e);
            this.cancel(false);
        }
    }

    private Camera rayCamera()
    {
        Camera cam = new Camera();

        cam.position.set(this.filmPanel.getWorldCamera().position);
        cam.view.set(this.filmPanel.lastView);
        cam.projection.set(this.filmPanel.lastProjection);

        return cam;
    }

    /** Unified F8 / hold-hide gate shared by placement Gizmo drawing, labels, hover and hit testing. */
    public boolean gizmoHandlesAllowed()
    {
        return mchorse.bbs_mod.ui.framework.UIBaseMenu.shouldRenderAxes();
    }

    private int hitTestGizmo(Camera cam, Area viewport, double mx, double my)
    {
        if (!this.gizmoHandlesAllowed())
        {
            return 0;
        }

        Vec3 origin = this.gizmoOrigin();
        Vector2d center2 = new Vector2d();

        if (!WorldOverlayDraw.project(origin.x, origin.y, origin.z, cam, viewport, center2))
        {
            return 0;
        }

        double ppw = WorldOverlayDraw.worldPerPixelAt(cam, origin, viewport);

        if (!(ppw > 0D))
        {
            return 0;
        }

        double scale = GizmoMath.effectiveScale(MovableCameraSettings.gizmoScale(), viewport.w, viewport.h);
        double centerRadius = GizmoMath.centerRadius(scale);
        double tolerance = GizmoMath.hitTolerance(scale);

        /* 1. Center handle has a dedicated exclusive area. */
        if (GizmoMath.centerHit(mx, my, center2.x, center2.y, centerRadius, tolerance))
        {
            return 4;
        }

        /* 2. Yellow XZ diamond, tested against the real projected polygon. */
        double planeRadius = GizmoMath.PLANE_TWO_AXIS_PX * scale;
        double[] xs = new double[4];
        double[] ys = new double[4];
        boolean planeOk = true;
        double[][] corners = {
            {origin.x + ppw * planeRadius, origin.y, origin.z},
            {origin.x, origin.y, origin.z - ppw * planeRadius},
            {origin.x - ppw * planeRadius, origin.y, origin.z},
            {origin.x, origin.y, origin.z + ppw * planeRadius}
        };
        Vector2d tmp = new Vector2d();

        for (int i = 0; i < 4; i++)
        {
            if (!WorldOverlayDraw.project(corners[i][0], corners[i][1], corners[i][2], cam, viewport, tmp))
            {
                planeOk = false;
                break;
            }

            xs[i] = tmp.x;
            ys[i] = tmp.y;
        }

        if (planeOk && GizmoMath.pointInPolygon(mx, my, xs, ys, 4))
        {
            return 4;
        }

        /* 3. Axis arrow heads first, then shafts. Nearly view-aligned axes get no pick. */
        double axisLen = GizmoMath.axisLength(scale);
        double arrowLen = GizmoMath.arrowLength(scale);
        double arrowRadius = GizmoMath.arrowRadius(scale);
        double[][] axes = {{1D, 0D, 0D}, {0D, 1D, 0D}, {0D, 0D, 1D}};
        double[] tipX = new double[3];
        double[] tipY = new double[3];
        double[] baseX = new double[3];
        double[] baseY = new double[3];
        boolean[] ok = new boolean[3];

        for (int i = 0; i < 3; i++)
        {
            double[] u = axes[i];
            double tipWorldX = origin.x + u[0] * ppw * axisLen;
            double tipWorldY = origin.y + u[1] * ppw * axisLen;
            double tipWorldZ = origin.z + u[2] * ppw * axisLen;
            double baseWorldX = origin.x + u[0] * ppw * (axisLen - arrowLen);
            double baseWorldY = origin.y + u[1] * ppw * (axisLen - arrowLen);
            double baseWorldZ = origin.z + u[2] * ppw * (axisLen - arrowLen);

            if (WorldOverlayDraw.project(tipWorldX, tipWorldY, tipWorldZ, cam, viewport, tmp))
            {
                tipX[i] = tmp.x;
                tipY[i] = tmp.y;

                if (WorldOverlayDraw.project(baseWorldX, baseWorldY, baseWorldZ, cam, viewport, tmp))
                {
                    baseX[i] = tmp.x;
                    baseY[i] = tmp.y;
                    ok[i] = GizmoMath.axisProjectable(center2.x, center2.y, tipX[i], tipY[i]);
                }
            }
        }

        int bestAxis = 0;
        double bestScore = Double.MAX_VALUE;

        for (int i = 0; i < 3; i++)
        {
            if (!ok[i])
            {
                continue;
            }

            double score = GizmoMath.arrowHitScore(mx, my, center2.x, center2.y, baseX[i], baseY[i], tipX[i], tipY[i], arrowRadius, tolerance);

            if (score < bestScore)
            {
                bestScore = score;
                bestAxis = i + 1;
            }
        }

        if (bestAxis != 0)
        {
            return bestAxis;
        }

        double bestShaft = Double.MAX_VALUE;

        for (int i = 0; i < 3; i++)
        {
            if (!ok[i])
            {
                continue;
            }

            if (GizmoMath.shaftHit(mx, my, center2.x, center2.y, baseX[i], baseY[i], tipX[i], tipY[i], tolerance, scale))
            {
                double d = GizmoMath.segmentDistance(mx, my, center2.x, center2.y, baseX[i], baseY[i]);

                if (d < bestShaft)
                {
                    bestShaft = d;
                    bestAxis = i + 1;
                }
            }
        }

        return bestAxis;
    }

    private void updateHover(UIContext context, Area viewport)
    {
        if (this.dragMode != 0 || this.viewDragMode != 0 || this.hudPressActive)
        {
            return;
        }

        this.hoverMode = GizmoMath.handleHitAllowed(this.gizmoHandlesAllowed(), viewport.isInside(context), this.insideHud(context))
            ? hitTestGizmo(rayCamera(), viewport, context.mouseX, context.mouseY) : 0;
    }

    public boolean tryStartGizmo(UIContext context, Area viewport)
    {
        if (this.closed || this.inputGuard.isDragging() || context.mouseButton != 0
            || !GizmoMath.handleHitAllowed(this.gizmoHandlesAllowed(), viewport.isInside(context), this.insideHud(context)))
        {
            return false;
        }

        Camera cam = rayCamera();
        int hit = hitTestGizmo(cam, viewport, context.mouseX, context.mouseY);

        if (hit == 0)
        {
            return false;
        }

        Vector3f offset = new Vector3f();
        Vector3f direction = cam.getMouseRay(context.mouseX, context.mouseY, viewport.x, viewport.y, viewport.w, viewport.h, offset);
        Vec3 rayOrigin = new Vec3(cam.position.x + offset.x, cam.position.y + offset.y, cam.position.z + offset.z);
        Vec3 rayDir = new Vec3(direction.x, direction.y, direction.z);
        Vec3 g = this.gizmoOrigin();
        Vec3 base = this.placement;

        if (!this.inputGuard.beginDrag(com.movablecamera.core.PlacementInputGuard.OWNER_GIZMO, context.mouseButton))
        {
            return false;
        }

        /* Initialise every drag field before any write: no stale state from previous drags. */
        this.viewDragMode = 0;
        this.viewDragButton = -1;
        this.dragMode = hit;
        this.hoverMode = hit;
        this.dragButton = context.mouseButton;
        this.dragStartMouseX = context.mouseX;
        this.dragStartMouseY = context.mouseY;
        this.dragMoved = false;
        this.dragBasePlacement = new Vec3(base.x, base.y, base.z);
        this.dragAxisOrigin = new Vec3(g.x, g.y, g.z);
        this.dragStartParam = 0D;
        this.dragStartHit = null;
        this.dragHintText = "";

        if (hit >= 1 && hit <= 3)
        {
            double[] axis = axisVector(hit);
            Vec3 axisVec = new Vec3(axis[0], axis[1], axis[2]);

            this.dragStartParam = PlacementMath.rayAxisParameter(g, axisVec, rayOrigin, rayDir);
        }
        else
        {
            Vec3 hitPoint = PlacementMath.rayHorizontalPlane(rayOrigin, rayDir, g.y);

            if (hitPoint == null)
            {
                this.endDragsInternal();
                return false;
            }

            this.dragStartHit = hitPoint;
        }

        this.lastMouseX = context.mouseX;
        this.lastMouseY = context.mouseY;

        return true;
    }

    /** Orbit view for left-drag on empty space (0) or right-drag (1); pan view for middle-drag (2). */
    public boolean tryStartViewDrag(UIContext context, Area viewport)
    {
        if (this.closed || this.inputGuard.isDragging() || !viewport.isInside(context) || this.insideHud(context))
        {
            return false;
        }

        if (context.mouseButton != 0 && context.mouseButton != 1 && context.mouseButton != 2)
        {
            return false;
        }

        if (!this.inputGuard.beginDrag(com.movablecamera.core.PlacementInputGuard.OWNER_VIEW, context.mouseButton))
        {
            return false;
        }

        this.dragMode = 0;
        this.dragButton = -1;
        this.viewDragMode = context.mouseButton == 2 ? 2 : 1;
        this.viewDragButton = context.mouseButton;
        this.lastMouseX = context.mouseX;
        this.lastMouseY = context.mouseY;

        return true;
    }

    /** Shared HUD layout resolution: the exact same method is used by overlay drawing and click gating. */
    public PlacementMath.HudLayout resolveHudLayout(Area viewport)
    {
        double[] parts = this.computeGizmoFootprint(viewport);
        int key = (((viewport.x * 31 + viewport.y) * 31 + viewport.w) * 31 + viewport.h) * 31 + this.hudState;
        key = key * 31 + (this.hudPage % 3);

        long partsHash = 1125899906842597L;

        for (double v : parts)
        {
            partsHash = partsHash * 31L + Math.round(v * 2D);
        }

        int combined = (int) (partsHash ^ (partsHash >>> 32)) ^ key;

        if (this.cachedHudLayout != null && this.cachedHudLayoutHash == combined)
        {
            return this.cachedHudLayout;
        }

        PlacementMath.HudLayout layout = PlacementMath.hudLayout(viewport.x, viewport.y, viewport.w, viewport.h, this.hudState, this.hudPage, parts);

        this.cachedHudLayout = layout;
        this.cachedHudLayoutHash = combined;

        return layout;
    }

    /** Exact 2D Gizmo footprint (center, shafts, arrowheads, plane bounds, labels + pick tolerances). */
    public double[] computeGizmoFootprint(Area viewport)
    {
        if (viewport == null || viewport.w <= 0 || viewport.h <= 0 || !this.gizmoHandlesAllowed())
        {
            return new double[0];
        }

        Camera cam = rayCamera();
        Vec3 origin = this.gizmoOrigin();
        Vector2d center2 = new Vector2d();

        if (!WorldOverlayDraw.project(origin.x, origin.y, origin.z, cam, viewport, center2))
        {
            return new double[0];
        }

        double ppw = WorldOverlayDraw.worldPerPixelAt(cam, origin, viewport);

        if (!(ppw > 0D))
        {
            return new double[0];
        }

        double scale = GizmoMath.effectiveScale(MovableCameraSettings.gizmoScale(), viewport.w, viewport.h);
        double axisLen = GizmoMath.axisLength(scale);
        double arrowLen = GizmoMath.arrowLength(scale);

        double[] tipX = new double[3], tipY = new double[3], baseX = new double[3], baseY = new double[3];
        boolean[] tipOk = new boolean[3];
        double[][] dirs = {{1D, 0D, 0D}, {0D, 1D, 0D}, {0D, 0D, 1D}};
        Vector2d p = new Vector2d();

        for (int i = 0; i < 3; i++)
        {
            double[] u = dirs[i];

            if (WorldOverlayDraw.project(origin.x + u[0] * ppw * axisLen, origin.y + u[1] * ppw * axisLen, origin.z + u[2] * ppw * axisLen, cam, viewport, p))
            {
                tipX[i] = p.x;
                tipY[i] = p.y;

                if (WorldOverlayDraw.project(origin.x + u[0] * ppw * (axisLen - arrowLen), origin.y + u[1] * ppw * (axisLen - arrowLen), origin.z + u[2] * ppw * (axisLen - arrowLen), cam, viewport, p))
                {
                    baseX[i] = p.x;
                    baseY[i] = p.y;
                    tipOk[i] = true;
                }
            }
        }

        double pr = ppw * GizmoMath.PLANE_TWO_AXIS_PX * scale;
        double[][] corners = {
            {origin.x + pr, origin.z},
            {origin.x, origin.z - pr},
            {origin.x - pr, origin.z},
            {origin.x, origin.z + pr}
        };
        double[] dx = new double[4], dy = new double[4];
        boolean diamondOk = true;

        for (int i = 0; i < 4; i++)
        {
            if (!WorldOverlayDraw.project(corners[i][0], origin.y, corners[i][1], cam, viewport, p))
            {
                diamondOk = false;
                break;
            }

            dx[i] = p.x;
            dy[i] = p.y;
        }

        return GizmoMath.footprintParts(center2.x, center2.y, tipX, tipY, tipOk, baseX, baseY, dx, dy, 4, diamondOk,
            scale, MovableCameraSettings.showGizmoLabels(), viewport.w, viewport.h);
    }

    private PlacementMath.HudLayout currentHudLayout(Area viewport)
    {
        return this.resolveHudLayout(viewport);
    }

    private boolean insideHud(UIContext context)
    {
        /* Placement controls live in the right properties dock, never over the viewport. */
        return false;
    }

    /** Unified click routing called first from MovableCameraTool (before BBS actor pickers). */
    public boolean handleToolClick(UIContext context)
    {
        if (this.closed || this.filmPanel.getData() != this.targetFilm)
        {
            return false;
        }

        Area viewport = this.filmPanel.preview.getViewport();

        if (viewport == null)
        {
            return false;
        }

        /* A pointer outside the preview and not part of an active drag belongs to the right dock
         * (placement panel) or the rest of the editor: never consume it here. */
        if (!viewport.isInside(context) && !this.inputGuard.isDragging())
        {
            return false;
        }

        /* While a drag is active, secondary button presses never start new drags. */
        if (this.dragMode != 0 || this.viewDragMode != 0 || this.inputGuard.isDragging())
        {
            return true;
        }

        this.tryStartGizmo(context, viewport);

        if (this.dragMode == 0)
        {
            this.tryStartViewDrag(context, viewport);
        }

        /* Consume every remaining click during placement so film actor picking never fires. */
        return true;
    }

    public boolean handleToolRelease(UIContext context)
    {
        if (this.closed || this.filmPanel.getData() != this.targetFilm)
        {
            return false;
        }

        Area viewport = this.filmPanel.preview.getViewport();

        /* Never swallow releases that started on the right dock or elsewhere outside the preview. */
        if (!this.inputGuard.isDragging() && this.dragMode == 0 && this.viewDragMode == 0
            && (viewport == null || !viewport.isInside(context)))
        {
            return false;
        }

        if (this.inputGuard.releaseButton(context.mouseButton))
        {
            this.clearDragFields();
        }

        if (this.hudPressActive && context.mouseButton == this.hudPressButton)
        {
            if (this.hudCard != null)
            {
                this.hudCard.mouseReleased(context);
            }

            this.hudPressActive = false;
            this.hudPressButton = -1;
        }

        return true;
    }

    /**
     * Single Enter / Escape handling entry point for the placement stage. Focus state is captured
     * here (before child inputs run), so an Enter that starts inside a coordinate input only finishes
     * and unfocuses that input and is consumed; a later Enter (not editing) confirms once.
     */
    public boolean handleToolKey(UIContext context)
    {
        if (this.closed)
        {
            return false;
        }

        int key = context.getKeyCode();
        boolean isEnter = key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER;
        boolean isEscape = key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
        mchorse.bbs_mod.ui.utils.keys.KeyAction ka = context.getKeyAction();
        int action = ka == mchorse.bbs_mod.ui.utils.keys.KeyAction.PRESSED
            ? com.movablecamera.core.PlacementInputGuard.KEY_PRESS
            : ka == mchorse.bbs_mod.ui.utils.keys.KeyAction.REPEAT
                ? com.movablecamera.core.PlacementInputGuard.KEY_REPEAT
                : com.movablecamera.core.PlacementInputGuard.KEY_RELEASE;

        int decision = this.inputGuard.onKey(isEnter, isEscape, action, context.isFocused());

        switch (decision)
        {
            case com.movablecamera.core.PlacementInputGuard.DECISION_CONFIRM:
                this.confirm(false);
                return true;
            case com.movablecamera.core.PlacementInputGuard.DECISION_FINISH_EDIT:
            case com.movablecamera.core.PlacementInputGuard.DECISION_UNFOCUS:
                context.unfocus();
                return true;
            case com.movablecamera.core.PlacementInputGuard.DECISION_CONSUME:
                return true;
            default:
                if (isEscape && action == com.movablecamera.core.PlacementInputGuard.KEY_PRESS)
                {
                    this.cancel(true);
                    return true;
                }

                return false;
        }
    }

    public boolean endDrags()
    {
        if (!this.inputGuard.isDragging() && this.dragMode == 0 && this.viewDragMode == 0)
        {
            return false;
        }

        this.endDragsInternal();

        return true;
    }

    private void endDragsInternal()
    {
        this.inputGuard.resetDrag();
        this.clearDragFields();
    }

    private void clearDragFields()
    {
        this.dragMode = 0;
        this.dragButton = -1;
        this.viewDragMode = 0;
        this.viewDragButton = -1;
        this.dragMoved = false;
        this.dragStartHit = null;
        this.dragBasePlacement = null;
        this.dragAxisOrigin = null;
        this.dragHintText = "";
    }

    public boolean scrollZoom(UIContext context, Area viewport)
    {
        if (this.closed || viewport == null || !viewport.isInside(context))
        {
            return false;
        }

        double factor = Math.exp(-context.mouseWheel * 0.12D);

        this.orbitDistance = Math.max(4D, Math.min(600D, this.orbitDistance * factor));

        return true;
    }

    private void updateActiveDrags(UIContext context, Area viewport)
    {
        if (this.dragMode != 0)
        {
            if (!this.dragMoved)
            {
                if (!GizmoMath.exceedsDragThreshold(this.dragStartMouseX, this.dragStartMouseY, context.mouseX, context.mouseY))
                {
                    return;
                }

                this.dragMoved = true;
            }

            Camera cam = rayCamera();
            Vector3f offset = new Vector3f();
            Vector3f direction = cam.getMouseRay(context.mouseX, context.mouseY, viewport.x, viewport.y, viewport.w, viewport.h, offset);
            Vec3 rayOrigin = new Vec3(cam.position.x + offset.x, cam.position.y + offset.y, cam.position.z + offset.z);
            Vec3 rayDir = new Vec3(direction.x, direction.y, direction.z);
            double snap = MovableCameraSettings.moveSnap();
            Vec3 base = this.dragBasePlacement;
            Vec3 next = base;

            if (this.dragMode >= 1 && this.dragMode <= 3)
            {
                double[] axis = axisVector(this.dragMode);
                double nowParam = PlacementMath.rayAxisParameter(this.dragAxisOrigin, new Vec3(axis[0], axis[1], axis[2]), rayOrigin, rayDir);
                double delta = nowParam - this.dragStartParam;
                double snapped = PlacementMath.applySnap(delta, snap);

                next = new Vec3(base.x + axis[0] * snapped, base.y + axis[1] * snapped, base.z + axis[2] * snapped);
                this.dragHintText = String.format(Locale.ROOT, MCKeys.GIZMO_DRAG_MOVE_FMT.get(),
                    next.x - base.x, next.y - base.y, next.z - base.z);
            }
            else if (this.dragMode == 4)
            {
                Vec3 hitPoint = PlacementMath.rayHorizontalPlane(rayOrigin, rayDir, this.dragAxisOrigin.y);

                if (hitPoint != null && this.dragStartHit != null)
                {
                    Vec3 target = GizmoMath.horizontalDrag(base, this.dragStartHit, hitPoint, snap);

                    next = target;
                    this.dragHintText = String.format(Locale.ROOT, MCKeys.GIZMO_DRAG_MOVE_FMT.get(), next.x - base.x, 0D, next.z - base.z);
                }
            }

            this.setPlacement(next.x, next.y, next.z);
        }

        if (this.viewDragMode != 0)
        {
            double dx = context.mouseX - this.lastMouseX;
            double dy = context.mouseY - this.lastMouseY;

            if (this.viewDragMode == 1)
            {
                this.orbitYaw += dx * 0.45D;
                /* Free observation pitch: full side/top/low-angle range, never locked to the
                 * former 20..88 degree bird's-eye band. */
                this.orbitPitch = Math.max(-89D, Math.min(89D, this.orbitPitch + dy * 0.4D));
            }
            else
            {
                Rig orientation = new Rig(0D, 0D, 0D, this.orbitYaw, this.orbitPitch, 0D);
                Vec3 right = RigMath.vector(orientation, new Vec3(1D, 0D, 0D));
                Vec3 up = RigMath.vector(orientation, new Vec3(0D, 1D, 0D));
                double scale = this.orbitDistance * 0.0024D;

                this.viewCenterX += (-right.x * dx + up.x * dy) * scale;
                this.viewCenterY += up.y * dy * scale;
                this.viewCenterZ += (-right.z * dx + up.z * dy) * scale;
            }

            this.lastMouseX = context.mouseX;
            this.lastMouseY = context.mouseY;
        }
    }

    private static double[] axisVector(int mode)
    {
        if (mode == 1)
        {
            return new double[] {1D, 0D, 0D};
        }
        if (mode == 2)
        {
            return new double[] {0D, 1D, 0D};
        }

        return new double[] {0D, 0D, 1D};
    }

    /* ------------------------------------------------------------ world rendering */

    public void renderWorld(WorldRenderContext context)
    {
        if (this.closed || mchorse.bbs_mod.client.BBSRendering.isIrisShadowPass() || ExportGuard.suppressesEditingOverlays())
        {
            return;
        }

        Area viewport = this.filmPanel.preview.getViewport();

        if (viewport == null || viewport.w <= 0 || viewport.h <= 0)
        {
            return;
        }

        this.ensureDisplayPathsFresh();

        WorldOverlayDraw.Batch batch = new WorldOverlayDraw.Batch(context, viewport, this.rayCamera());

        try
        {
            int index = 0;

            for (PathCache cache : this.pathCaches)
            {
                MovableCameraClip mc = cache.clip;

                if (!mc.enabled.get())
                {
                    continue;
                }

                double[] color = COLORS[index % COLORS.length];
                index += 1;

                Vec3 baseDelta = this.groupDelta();
                Vec3 prev = null;

                for (Vec3 cur : cache.samples)
                {
                    if (prev != null)
                    {
                        batch.line(prev.x + baseDelta.x, prev.y + baseDelta.y, prev.z + baseDelta.z,
                            cur.x + baseDelta.x, cur.y + baseDelta.y, cur.z + baseDelta.z, 2.4F, (float) color[0], (float) color[1], (float) color[2], 0.9F);
                    }

                    prev = cur;
                }

                Rig start = cache.start;
                Rig end = cache.end;

                batch.box(start.x + baseDelta.x, start.y + baseDelta.y, start.z + baseDelta.z, 8F, 0.3F, 1F, 0.45F, 1F);
                batch.box(end.x + baseDelta.x, end.y + baseDelta.y, end.z + baseDelta.z, 8F, 1F, 0.35F, 0.3F, 1F);

                for (Vec3 k : cache.keyPoses)
                {
                    batch.box(k.x + baseDelta.x, k.y + baseDelta.y, k.z + baseDelta.z, 5F, 0.95F, 0.88F, 0.35F, 0.95F);
                }

                float localNow = this.previewLocalTime(mc);
                Rig now = this.previewCameraPose(mc, localNow);
                Vec3 forward = RigMath.vector(now, new Vec3(0D, 0D, -1D));

                batch.box(now.x, now.y, now.z, 11F, 1F, 1F, 1F, 1F);
                batch.line(now.x, now.y, now.z, now.x + forward.x * 2.4D, now.y + forward.y * 2.4D, now.z + forward.z * 2.4D, 3.0F, (float) color[0], (float) color[1], (float) color[2], 1F);
            }

            if (this.gizmoHandlesAllowed())
            {
                this.renderGizmo(batch, viewport);
            }
        }
        catch (RuntimeException e)
        {
            MovableCameraClientAddon.LOGGER.error("Placement world render failed", e);
        }
        finally
        {
            batch.finish();
        }
    }

    private void renderGizmo(WorldOverlayDraw.Batch batch, Area viewport)
    {
        Camera cam = this.rayCamera();
        Vec3 origin = this.gizmoOrigin();
        double ppw = WorldOverlayDraw.worldPerPixelAt(cam, origin, viewport);

        if (!(ppw > 0D))
        {
            return;
        }

        double scale = GizmoMath.effectiveScale(MovableCameraSettings.gizmoScale(), viewport.w, viewport.h);
        double axisLen = ppw * GizmoMath.axisLength(scale);
        double arrowLen = ppw * GizmoMath.arrowLength(scale);
        double arrowRadius = ppw * GizmoMath.arrowRadius(scale);
        double centerRadiusWorld = ppw * GizmoMath.centerRadius(scale);

        /* Reference line from initial center to current center so the move vector is visible. */
        batch.line(this.initialGroupCenter.x, this.initialGroupCenter.y, this.initialGroupCenter.z, origin.x, origin.y, origin.z, 2F, 0.75F, 0.78F, 0.82F, 0.7F);

        int active = this.dragMode != 0 ? this.dragMode : this.hoverMode;
        double[][] axes = {{1D, 0D, 0D}, {0D, 1D, 0D}, {0D, 0D, 1D}};
        float[][] axisColors = {GizmoMath.COLOR_X, GizmoMath.COLOR_Y, GizmoMath.COLOR_Z};

        /* Yellow XZ diamond plane (drawn first, below axes). */
        double planeRadius = ppw * GizmoMath.PLANE_TWO_AXIS_PX * scale;
        boolean planeActive = active == 4;
        float[] planeColor = planeActive ? GizmoMath.COLOR_HIGHLIGHT : GizmoMath.COLOR_XZ_PLANE;
        double[][] ring = {
            {origin.x + planeRadius, origin.z},
            {origin.x, origin.z - planeRadius},
            {origin.x - planeRadius, origin.z},
            {origin.x, origin.z + planeRadius}
        };

        batch.quad(
            ring[0][0], origin.y, ring[0][1],
            ring[1][0], origin.y, ring[1][1],
            ring[2][0], origin.y, ring[2][1],
            ring[3][0], origin.y, ring[3][1],
            planeColor[0], planeColor[1], planeColor[2], planeActive ? 0.22F : 0.10F
        );

        for (int i = 0; i < 4; i++)
        {
            double[] a = ring[i];
            double[] b = ring[(i + 1) % 4];

            batch.line(a[0], origin.y, a[1], b[0], origin.y, b[1], planeActive ? 3.0F * (float) scale : 2.2F * (float) scale,
                0.09F, 0.125F, 0.165F, 0.55F);
            batch.line(a[0], origin.y, a[1], b[0], origin.y, b[1], planeActive ? 2.2F * (float) scale : 1.6F * (float) scale,
                planeColor[0], planeColor[1], planeColor[2], planeActive ? 1F : 0.85F);
        }

        /* Axis shafts + cones. During a drag the other axes dim to about 30%. */
        for (int i = 0; i < 3; i++)
        {
            double[] u = axes[i];
            boolean dragging = this.dragMode != 0;
            boolean highlight = active == i + 1;
            float alpha = dragging && !highlight ? 0.3F : highlight ? 1F : 0.95F;
            float[] baseColor = highlight ? GizmoMath.COLOR_HIGHLIGHT : axisColors[i];
            float r = baseColor[0], g = baseColor[1], b = baseColor[2];
            float width = (float) ((highlight ? GizmoMath.HIGHLIGHT_LINE_WIDTH_PX : GizmoMath.LINE_WIDTH_PX) * scale);
            double baseX = origin.x + u[0] * (axisLen - arrowLen);
            double baseY = origin.y + u[1] * (axisLen - arrowLen);
            double baseZ = origin.z + u[2] * (axisLen - arrowLen);
            double tipX = origin.x + u[0] * axisLen;
            double tipY = origin.y + u[1] * axisLen;
            double tipZ = origin.z + u[2] * axisLen;
            float outlineA = alpha * 0.85F;

            batch.line(origin.x, origin.y, origin.z, baseX, baseY, baseZ, width + 2F * (float) scale, 0.09F, 0.125F, 0.165F, outlineA);
            batch.line(origin.x, origin.y, origin.z, baseX, baseY, baseZ, width, r, g, b, alpha);

            batch.cone(tipX, tipY, tipZ, baseX, baseY, baseZ, arrowRadius * 1.22D, 12, 0.09F, 0.125F, 0.165F, outlineA);
            batch.cone(tipX, tipY, tipZ, baseX, baseY, baseZ, arrowRadius, 12, r, g, b, alpha);
        }

        /* Center handle: white normally, yellow when hovered/dragged. */
        boolean centerHighlight = active == 4;
        float[] centerColor = centerHighlight ? GizmoMath.COLOR_HIGHLIGHT : GizmoMath.COLOR_CENTER;

        batch.disc(origin, centerRadiusWorld * 1.22D, 20, 0.09F, 0.125F, 0.165F, 0.9F);
        batch.disc(origin, centerRadiusWorld, 20, centerColor[0], centerColor[1], centerColor[2], 1F);
    }

    /** GUI-pass overlay: drag value hint and axis letters (never draws over an active HUD card). */
    public void renderGuiOverlay(UIContext context)
    {
        if (this.closed || context == null)
        {
            return;
        }

        Area viewport = this.filmPanel.preview.getViewport();

        if (viewport == null || viewport.w <= 0 || viewport.h <= 0 || !this.gizmoHandlesAllowed())
        {
            return;
        }

        if (MovableCameraSettings.showGizmoDragValues() && !this.dragHintText.isEmpty() && this.dragMode != 0)
        {
            if (MovableCameraSettings.showGizmoDragValues())
            {
                context.batcher.textShadow(this.dragHintText, context.mouseX + 14, context.mouseY - 12, 0xFFFFFFFF);
            }
        }

        if (!MovableCameraSettings.showGizmoLabels() || viewport.w < 280 || viewport.h < 160)
        {
            return;
        }

        Camera cam = this.rayCamera();
        Vec3 origin = this.gizmoOrigin();
        double ppw = WorldOverlayDraw.worldPerPixelAt(cam, origin, viewport);

        if (!(ppw > 0D))
        {
            return;
        }

        double scale = GizmoMath.effectiveScale(MovableCameraSettings.gizmoScale(), viewport.w, viewport.h);
        double axisLen = GizmoMath.axisLength(scale);
        double[][] axes = {{1D, 0D, 0D}, {0D, 1D, 0D}, {0D, 0D, 1D}};
        String[] labels = {MCKeys.GIZMO_LABEL_X.get(), MCKeys.GIZMO_LABEL_Y.get(), MCKeys.GIZMO_LABEL_Z.get()};
        int[] colors = {0xFFFF5252, 0xFF58D86B, 0xFF4285FF};
        Vector2d p = new Vector2d();
        double[] lx = new double[3];
        double[] ly = new double[3];
        boolean[] ok = new boolean[3];
        int shown = 0;

        for (int i = 0; i < 3; i++)
        {
            double[] u = axes[i];

            if (!WorldOverlayDraw.project(origin.x + u[0] * ppw * axisLen, origin.y + u[1] * ppw * axisLen, origin.z + u[2] * ppw * axisLen, cam, viewport, p))
            {
                continue;
            }

            double x = p.x + 5D;
            double y = p.y - 4D;

            if (x < viewport.x + 2 || x > viewport.x + viewport.w - 12 || y < viewport.y + 2 || y > viewport.y + viewport.h - 12)
            {
                continue;
            }

            boolean overlaps = false;

            for (int j = 0; j < 3; j++)
            {
                if (ok[j] && Math.hypot(x - lx[j], y - ly[j]) < 14D)
                {
                    overlaps = true;
                    break;
                }
            }

            if (overlaps)
            {
                continue;
            }

            lx[i] = x;
            ly[i] = y;
            ok[i] = true;

            context.batcher.textShadow(labels[i], (float) x, (float) y, colors[i]);

            if (++shown >= 3)
            {
                break;
            }
        }
    }

    private static final class PathCache
    {
        MovableCameraClip clip;
        float duration;
        final List<Vec3> samples = new ArrayList<>();
        final List<Vec3> keyPoses = new ArrayList<>();
        final List<Float> keyLocalTicks = new ArrayList<>();
        Rig start;
        Rig end;

        List<Float> keyTicks(MovableCameraClip mc)
        {
            java.util.TreeSet<Float> ticks = new java.util.TreeSet<>();

            collect(ticks, mc.x);
            collect(ticks, mc.y);
            collect(ticks, mc.z);
            collect(ticks, mc.yaw);
            collect(ticks, mc.pitch);
            collect(ticks, mc.roll);
            collect(ticks, mc.fov);
            collect(ticks, mc.distance);

            return new ArrayList<>(ticks);
        }

        private static void collect(java.util.TreeSet<Float> ticks, mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> channel)
        {
            for (int i = 0; i < channel.getKeyframes().size(); i++)
            {
                ticks.add(channel.getKeyframes().get(i).getTick());
            }
        }
    }

    /* ------------------------------------------------------------ nested controllers */

    /** Visual-only preview controller: renders StubEntity models from keyframes at the fractional
     * preview time, never drives actors, actions, item-use particles, sounds or commands. */
    private static final class StageFilmController extends BaseFilmController
    {
        private final PlacementStage owner;

        StageFilmController(Film film, PlacementStage owner)
        {
            super(film);
            this.owner = owner;
            createEntities();
        }

        @Override
        public java.util.Map<String, Integer> getActors()
        {
            return null;
        }

        @Override
        public void createEntities()
        {
            super.createEntities();

            if (this.owner != null)
            {
                /* Overwrite integer-tick initial positions with the fractional preview sample. */
                this.updateVisualEntities();
            }
        }

        @Override
        public int getTick()
        {
            return (int) Math.floor(this.owner.previewFilmTime);
        }

        @Override
        public boolean hasFinished()
        {
            return false;
        }

        @Override
        protected void updateEntities(int ticks)
        {
            this.updateVisualEntities();
        }

        private void updateVisualEntities()
        {
            List<Replay> replays = this.film == null ? java.util.Collections.emptyList() : this.film.replays.getList();

            for (Replay replay : replays)
            {
                IEntity entity = this.entities.get(replay.getId());

                if (entity == null || !replay.enabled.get())
                {
                    continue;
                }

                /* Animation simulation runs separately from render pose sampling, so limb/physics
                 * state keeps its normal velocity and is never replayed from action tracks. */
                if (this.owner.previewPlaying)
                {
                    if (entity.getForm() != null)
                    {
                        entity.update();
                        entity.getForm().update(entity);
                    }
                }

                this.sampleEntityAtPreviewTime(replay, entity);
            }
        }

        /** Samples spatial and non-spatial curves at the unified preview time and syncs prev = cur. */
        private float sampleEntityAtPreviewTime(Replay replay, IEntity entity)
        {
            float sample = this.owner.sampleTickFor(replay);

            replay.keyframes.apply(sample, entity);
            com.movablecamera.clip.StagePoseSampler.applySpatialAndSync(
                com.movablecamera.clip.StagePoseSampler.channelsOf(replay), sample, entity, this.owner.groupDelta());

            return sample;
        }

        @Override
        public void startRenderFrame(float transition)
        {
            List<Replay> replays = this.film == null ? java.util.Collections.emptyList() : this.film.replays.getList();

            for (Replay replay : replays)
            {
                IEntity entity = this.entities.get(replay.getId());

                if (entity == null || !replay.enabled.get())
                {
                    continue;
                }

                /* Re-sample every render frame so fractional previewFilmTime and continuous camera
                 * trajectories are sampled at the exact same instant. */
                float sample = this.sampleEntityAtPreviewTime(replay, entity);

                if (entity.getForm() != null)
                {
                    this.applyTracks(replay, entity.getForm(), sample, 0F);
                }
            }
        }

        @Override
        protected float getTransition(IEntity entity, float transition)
        {
            /* prev == cur is maintained at sample time, so any transition yields the exact pose. */
            return 0F;
        }
    }

    /** Fractional preview tick for a replay, wrapping modulo its loop length exactly like curveFrames. */
    private float sampleTickFor(Replay replay)
    {
        return MovableCameraClip.wrapLoopTick(this.previewFilmTime, replay.looping.get());
    }

    /** High-priority bird's-eye camera controller; removing it restores whatever controller BBS used before. */
    private static final class StageCameraController implements ICameraController
    {
        private final PlacementStage owner;

        StageCameraController(PlacementStage owner)
        {
            this.owner = owner;
        }

        @Override
        public void setup(Camera camera, float transition)
        {
            Rig pose = PlacementMath.birdEyePose(
                this.owner.viewCenterX, this.owner.viewCenterY, this.owner.viewCenterZ,
                this.owner.orbitYaw, this.owner.orbitPitch, this.owner.orbitDistance
            );

            camera.position.set(pose.x, pose.y, pose.z);
            camera.rotation.set(mchorse.bbs_mod.utils.MathUtils.toRad((float) pose.pitch), mchorse.bbs_mod.utils.MathUtils.toRad((float) pose.yaw), 0F);
            camera.fov = BBSSettings.getFov();
            camera.updateView();
        }

        @Override
        public int getPriority()
        {
            return 500;
        }
    }
}
