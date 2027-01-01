package com.movablecamera.preset;

import com.movablecamera.clip.AnchorSegment;
import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.Rig;
import com.movablecamera.core.RigMath;
import com.movablecamera.core.Vec3;
import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.clips.ClipFactoryData;
import mchorse.bbs_mod.camera.data.Point;
import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.settings.values.IValueListener;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.Clips;
import mchorse.bbs_mod.utils.factory.IFactory;
import mchorse.bbs_mod.utils.keyframes.Keyframe;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Capture and apply logic turning live film objects into relative-coordinate preset payloads and back.
 *
 * <h2>What a preset is</h2>
 * <ul>
 *   <li><b>Camera preset</b> ({@code kind = camera}): one world-anchored movable camera layer.</li>
 *   <li><b>Character-camera preset</b> ({@code kind = scene}): bundled character replays plus movable
 *       camera layers. Character bindings are stored as slot indices ({@code bind}, segment {@code slot}),
 *       never as save-local replay ids. A scene with no cameras is a pure character preset.</li>
 * </ul>
 *
 * <h2>Coordinate &amp; timing contract</h2>
 * Everything in {@code payload} is relative to the preset origin: applying at world placement {@code P}
 * adds {@code P} to positions only (never recomputes angles), rebinds slots to freshly instantiated
 * replay ids, and shifts replay key/property/action ticks and keyframe loops by {@code tick - time_origin}
 * so characters and the applied camera start together at the requested film tick.
 */
public final class ScenePresets
{
    public static final String REFERENCE_WORLD = "world";
    public static final String REFERENCE_CHARACTER = "character";
    public static final String REFERENCE_LEGACY_REPLAY = "replay";
    public static final String REFERENCE_LEGACY_ENTITY = "entity";

    /**
     * Time-aware character frame source used by the shared placement transform. Character
     * binding is resolved ONCE at the start of the camera layer (or of a binding switch) and
     * converted into a fixed world pose; later character motion never drives an imported camera.
     */
    public interface TimedFrameLookup
    {
        Rig frame(String entityId, boolean followPitch, float filmTime);
    }

    private ScenePresets()
    {}

    public static final class ApplyResult
    {
        public final List<Replay> replays = new ArrayList<>();
        public final List<MovableCameraClip> cameras = new ArrayList<>();
    }

    /* ------------------------------------------------------------ capture */

    public static MapType captureCamera(MovableCameraClip clip)
    {
        return captureCamera(clip, defaultFactory());
    }

    public static MapType captureCamera(MovableCameraClip clip, IFactory<Clip, ClipFactoryData> factory)
    {
        if (clip.anchorMode.get() != MovableCameraClip.ANCHOR_WORLD || clip.referencesCharacter())
        {
            throw new IllegalStateException("A character-referenced camera layer must be saved together with its characters (use a character-camera preset).");
        }

        MapType map = captureMap(clip, factory);
        Point origin = clip.anchorPos.get();

        zeroAnchorPosition(map);
        translateSegments(map, -origin.x, -origin.y, -origin.z);
        map.putString("anchor_entity", "");
        map.putInt("anchor_slot", 0);
        map.putInt("tick", 0);
        map.putInt("layer", 0);

        MapType payload = new MapType();

        payload.put("camera", map);
        payload.putString("reference", REFERENCE_WORLD);

        return payload;
    }

    private static MapType captureMap(MovableCameraClip clip, IFactory<Clip, ClipFactoryData> factory)
    {
        MapType data = factory != null ? factory.toData(clip) : (MapType) clip.toData();

        if (!data.has("type") && factory != null)
        {
            data = (MapType) data.copy();
            factory.appendId(clip, data);
        }

        return data;
    }

    public static MapType captureScene(Film film, MovableCameraClip clip, List<Replay> chosen)
    {
        return captureScene(film, clip, chosen, defaultFactory());
    }

    public static MapType captureScene(Film film, MovableCameraClip clip, List<Replay> chosen, IFactory<Clip, ClipFactoryData> factory)
    {
        if (film == null || clip == null)
        {
            throw new IllegalArgumentException("Missing film or camera layer to capture.");
        }

        List<Replay> replays = dedupe(chosen);
        List<Replay> referenced = new ArrayList<>();

        for (String id : clip.referencedCharacterIds())
        {
            Replay replay = film.replays.getById(id);

            if (replay == null)
            {
                throw new IllegalStateException("The layer references a character replay that does not exist in this film.");
            }

            if (!referenced.contains(replay))
            {
                referenced.add(replay);
            }
        }

        for (int i = referenced.size() - 1; i >= 0; i--)
        {
            Replay replay = referenced.get(i);

            if (!replays.contains(replay))
            {
                replays.add(0, replay);
            }
        }

        Replay baseBound = boundReplay(film, clip);
        int referenceSlot = baseBound == null ? -1 : replays.indexOf(baseBound);
        boolean characterRooted = referenceSlot >= 0;
        TimedFrameLookup sourceFrames = filmTimedFrames(film);

        /* v1.6: a saved combination is always an independent camera. Character references are
         * frozen at the shot start (fixed world anchor), never stored for per-frame following. */
        Rig pinnedBase = resolveClipBaseAt(clip, sourceFrames, clip.tick.get());
        Vec3 root = characterRooted ? replayOrigin(baseBound) : new Vec3(pinnedBase.x, pinnedBase.y, pinnedBase.z);
        ListType replayList = new ListType();

        for (Replay replay : replays)
        {
            MapType copy = (MapType) replay.toData().copy();

            /* Preserve the source stable id so internal character references (anchors / target
             * tracks inside forms) can be remapped to the freshly assigned ids on apply. */
            copy.putString("id", replay.getId());
            shiftReplayMap(copy, -root.x, -root.y, -root.z);
            replayList.add(copy);
        }

        MapType clipData = (MapType) captureMap(clip, factory).copy();

        writeAnchorPose(clipData, new Rig(
            pinnedBase.x - root.x, pinnedBase.y - root.y, pinnedBase.z - root.z,
            pinnedBase.yaw, pinnedBase.pitch, pinnedBase.roll
        ));
        clipData.putInt("anchor_mode", MovableCameraClip.ANCHOR_WORLD);
        clipData.putString("anchor_entity", "");
        clipData.putInt("anchor_slot", 0);
        clipData.putBool("follow_pitch", false);

        if (clipData.has("segments", BaseType.TYPE_LIST))
        {
            ListType segmentData = clipData.getList("segments");
            List<AnchorSegment> live = clip.segments.all();

            for (int i = 0; i < segmentData.size() && i < live.size(); i++)
            {
                if (!segmentData.get(i).isMap())
                {
                    continue;
                }

                AnchorSegment source = live.get(i);
                MapType target = segmentData.get(i).asMap();
                float start = source.start.get();
                Rig pinnedSegment = resolveSegmentWorld(clip, source, sourceFrames, clip.tick.get() + start);

                writeSegmentPose(target, new Rig(
                    pinnedSegment.x - root.x, pinnedSegment.y - root.y, pinnedSegment.z - root.z,
                    pinnedSegment.yaw, pinnedSegment.pitch, pinnedSegment.roll
                ));
                target.putInt("mode", MovableCameraClip.ANCHOR_WORLD);
                target.putString("entity", "");
                target.putInt("slot", 0);
                target.putBool("follow_pitch", false);
            }
        }

        clipData.putInt("tick", 0);
        clipData.putInt("layer", 0);

        MapType cameraEntry = new MapType();

        cameraEntry.put("clip", clipData);
        /* bind = -1: the saved camera is world-anchored; no live character binding exists. */
        cameraEntry.putInt("bind", -1);

        ListType cameraList = new ListType();

        cameraList.add(cameraEntry);

        MapType payload = new MapType();

        payload.put("replays", replayList);
        payload.put("cameras", cameraList);
        payload.putString("reference", characterRooted ? REFERENCE_CHARACTER : REFERENCE_WORLD);
        payload.putFloat("time_origin", clip.tick.get());

        return payload;
    }

    /* ------------------------------------------------------------ fixed-anchor resolution */

    public static TimedFrameLookup filmTimedFrames(Film film)
    {
        return (entityId, followPitch, filmTime) ->
        {
            if (film == null || entityId == null || entityId.isEmpty())
            {
                return null;
            }

            Replay replay = film.replays.getById(entityId);

            return replay == null ? null : MovableCameraClip.replayEntityFrame(replay, filmTime, followPitch);
        };
    }

    /** Character-curve lookup over already-built (detached) replays keyed by their planned ids. */
    public static TimedFrameLookup replayTimedFrames(Map<String, Replay> replaysById)
    {
        return (entityId, followPitch, filmTime) ->
        {
            Replay replay = replaysById == null || entityId == null ? null : replaysById.get(entityId);

            return replay == null ? null : MovableCameraClip.replayEntityFrame(replay, filmTime, followPitch);
        };
    }

    public static Rig resolveBindingWorld(int mode, String entityId, Rig offset, boolean followPitch,
        TimedFrameLookup frames, float filmTime, Vec3 fallbackPlacement)
    {
        if (mode == MovableCameraClip.ANCHOR_ENTITY && entityId != null && !entityId.isEmpty() && frames != null)
        {
            Rig frame = frames.frame(entityId, followPitch, filmTime);

            if (frame != null)
            {
                return RigMath.compose(frame, offset);
            }
        }

        /* World binding, or an unresolvable character reference: keep the offset as the fixed world
         * anchor. For a missing reference in a placed preset the placement translation is added once
         * so the layer still lands near the placed group rather than at the world origin. */
        if (mode == MovableCameraClip.ANCHOR_ENTITY && fallbackPlacement != null)
        {
            return new Rig(offset.x + fallbackPlacement.x, offset.y + fallbackPlacement.y, offset.z + fallbackPlacement.z,
                offset.yaw, offset.pitch, offset.roll);
        }

        return offset;
    }

    private static Rig resolveClipBaseAt(MovableCameraClip clip, TimedFrameLookup frames, float filmTime)
    {
        return resolveBindingWorld(clip.anchorMode.get(), clip.anchorEntity.get(), clip.anchorOffset(),
            clip.followPitch.get(), frames, filmTime, null);
    }

    private static Rig resolveSegmentWorld(MovableCameraClip clip, AnchorSegment segment, TimedFrameLookup frames, float filmTime)
    {
        return resolveBindingWorld(segment.mode.get(), segment.entity.get(), segment.offset(),
            segment.followPitch.get(), frames, filmTime, null);
    }

    public static Rig rigFromClipMap(MapType map)
    {
        MapType pos = map != null && map.has("anchor_pos", BaseType.TYPE_MAP) ? map.getMap("anchor_pos") : null;

        return new Rig(
            pos == null ? 0D : pos.getDouble("x", 0D),
            pos == null ? 0D : pos.getDouble("y", 0D),
            pos == null ? 0D : pos.getDouble("z", 0D),
            map == null ? 0D : map.getDouble("anchor_yaw", 0D),
            map == null ? 0D : map.getDouble("anchor_pitch", 0D),
            map == null ? 0D : map.getDouble("anchor_roll", 0D)
        );
    }

    public static Rig rigFromSegmentMap(MapType segment)
    {
        MapType pos = segment != null && segment.has("pos", BaseType.TYPE_MAP) ? segment.getMap("pos") : null;

        return new Rig(
            pos == null ? 0D : pos.getDouble("x", 0D),
            pos == null ? 0D : pos.getDouble("y", 0D),
            pos == null ? 0D : pos.getDouble("z", 0D),
            segment == null ? 0D : segment.getDouble("yaw", 0D),
            segment == null ? 0D : segment.getDouble("pitch", 0D),
            segment == null ? 0D : segment.getDouble("roll", 0D)
        );
    }

    private static void writeAnchorPose(MapType map, Rig rig)
    {
        MapType pos = new MapType();

        pos.putDouble("x", rig.x);
        pos.putDouble("y", rig.y);
        pos.putDouble("z", rig.z);
        map.put("anchor_pos", pos);
        map.putDouble("anchor_yaw", rig.yaw);
        map.putDouble("anchor_pitch", rig.pitch);
        map.putDouble("anchor_roll", rig.roll);
    }

    private static void writeSegmentPose(MapType segment, Rig rig)
    {
        MapType pos = new MapType();

        pos.putDouble("x", rig.x);
        pos.putDouble("y", rig.y);
        pos.putDouble("z", rig.z);
        segment.put("pos", pos);
        segment.putDouble("yaw", rig.yaw);
        segment.putDouble("pitch", rig.pitch);
        segment.putDouble("roll", rig.roll);
    }

    private static void translateSegments(MapType clipData, double dx, double dy, double dz)
    {
        if (!clipData.has("segments", BaseType.TYPE_LIST))
        {
            return;
        }

        for (BaseType type : clipData.getList("segments"))
        {
            if (type.isMap())
            {
                MapType segment = type.asMap();

                segment.putString("entity", "");
                segment.putInt("mode", MovableCameraClip.ANCHOR_WORLD);
                segment.putInt("slot", 0);
                translatePosition(segment, "pos", dx, dy, dz);
            }
        }
    }

    private static void translatePosition(MapType holder, String key, double dx, double dy, double dz)
    {
        if (dx == 0D && dy == 0D && dz == 0D)
        {
            return;
        }

        if (holder.has(key, BaseType.TYPE_MAP))
        {
            MapType pos = holder.getMap(key);

            pos.putDouble("x", pos.getDouble("x", 0D) + dx);
            pos.putDouble("y", pos.getDouble("y", 0D) + dy);
            pos.putDouble("z", pos.getDouble("z", 0D) + dz);
        }
    }

    public static MapType captureCharacters(List<Replay> chosen)
    {
        List<Replay> replays = dedupe(chosen);

        if (replays.isEmpty())
        {
            throw new IllegalStateException("Pick at least one character replay.");
        }

        Vec3 root = replayOrigin(replays.get(0));
        ListType replayList = new ListType();

        for (Replay replay : replays)
        {
            MapType copy = (MapType) replay.toData().copy();

            copy.putString("id", replay.getId());
            shiftReplayMap(copy, -root.x, -root.y, -root.z);
            replayList.add(copy);
        }

        MapType payload = new MapType();

        payload.put("replays", replayList);
        payload.put("cameras", new ListType());
        payload.putString("reference", REFERENCE_WORLD);
        payload.putFloat("time_origin", packageTimeOrigin(replayList));

        return payload;
    }

    /* ------------------------------------------------------------ apply */

    /**
     * Abstract target for atomic preset commit. Implementations must build replay and camera objects
     * detached from the film in build* methods (throwing on deserialization failure without touching
     * the film) and only mutate film containers in attach* methods. detach* and removeCategoryRecord
     * must be idempotent so transaction rollback can safely clean partial steps.
     */
    public interface SceneTarget
    {
        Object buildReplay(MapType preparedData, String plannedId);

        void attachReplay(Object replayHandle, String category);

        void detachReplay(Object replayHandle);

        MovableCameraClip buildCamera(MapType preparedClipMap, int tick, int layer);

        void attachCamera(MovableCameraClip clip);

        void detachCamera(MovableCameraClip clip);

        java.util.Set<String> existingReplayIds();

        List<Clip> existingCameraClips();

        MovableCameraClip.FrameLookup framesAt(float filmTime);

        java.util.Set<String> categoryPaths();

        void ensureCategory(String path);

        void removeCategoryRecord(String path);

        void beginBatch();

        void endBatch(boolean success);
    }

    /** Result of the target-agnostic atomic apply (replay handles are Object for headless testing). */
    public static final class AtomicApplyResult
    {
        public final List<Object> replayHandles = new ArrayList<>();
        public final List<MovableCameraClip> cameras = new ArrayList<>();
    }

    public static ApplyResult apply(MapType payload, Film film, Vec3 placement, int tick, String entityId)
    {
        return apply(defaultFactory(), payload, film, placement, tick, entityId, null);
    }

    public static ApplyResult apply(MapType payload, Film film, Vec3 placement, int tick, String entityId, Vec3 referencePlacement)
    {
        return apply(defaultFactory(), payload, film, placement, tick, entityId, referencePlacement);
    }

    /** Applies preset reusing {@code reuseCamera} in place as the main camera layer (when preset has cameras). */
    public static ApplyResult apply(MapType payload, Film film, Vec3 placement, int tick, String entityId, Vec3 referencePlacement,
        MovableCameraClip reuseCamera)
    {
        return apply(defaultFactory(), payload, film, placement, tick, entityId, referencePlacement, reuseCamera);
    }

    public static ApplyResult apply(IFactory<Clip, ClipFactoryData> factory, MapType payload, Film film, Vec3 placement, int tick, String entityId)
    {
        return apply(factory, payload, film, placement, tick, entityId, null);
    }

    public static ApplyResult apply(IFactory<Clip, ClipFactoryData> factory, MapType payload, Film film, Vec3 placement, int tick, String entityId, Vec3 referencePlacement)
    {
        return apply(factory, payload, film, placement, tick, entityId, referencePlacement, null);
    }

    public static ApplyResult apply(IFactory<Clip, ClipFactoryData> factory, MapType payload, Film film, Vec3 placement, int tick, String entityId,
        Vec3 referencePlacement, MovableCameraClip reuseCamera)
    {
        if (film == null)
        {
            throw new IllegalArgumentException("Missing target film.");
        }

        AtomicApplyResult atomic = applyAtomicToTarget(new FilmSceneTarget(film, factory), factory, payload, placement, tick, entityId,
            referencePlacement, mchorse.bbs_mod.settings.values.core.StableIds::generate, reuseCamera);

        ApplyResult result = new ApplyResult();

        for (Object handle : atomic.replayHandles)
        {
            result.replays.add((Replay) handle);
        }

        result.cameras.addAll(atomic.cameras);

        return result;
    }

    /**
     * Atomic preset load: every replay and camera layer is deserialized and validated in isolation
     * BEFORE touching the target film. Only after all objects exist are they attached inside one
     * balanced batch guarded by {@link com.movablecamera.core.AtomicTransaction}: any commit failure
     * runs all compensations in reverse order, restoring pre-apply replay/camera/category state and
     * rethrowing the original failure. Returns normally only when the full apply committed.
     */
    public static AtomicApplyResult applyAtomicToTarget(SceneTarget target, IFactory<Clip, ClipFactoryData> factory,
        MapType payload, Vec3 placement, int tick, String entityId, Vec3 referencePlacement,
        java.util.function.Supplier<String> idSupplier)
    {
        return applyAtomicToTarget(target, factory, payload, placement, tick, entityId, referencePlacement, idSupplier, null);
    }

    /**
     * Same atomic apply with optional in-place main-layer reuse: {@code reuseCamera} (verified by instance
     * identity inside target's existing camera list, and only when the preset actually contains cameras)
     * is overwritten in place from the detached built main camera without calling addClip/detach, keeping
     * its instance, list position and {@code layer} number. Extra preset cameras are attached normally.
     */
    public static AtomicApplyResult applyAtomicToTarget(SceneTarget target, IFactory<Clip, ClipFactoryData> factory,
        MapType payload, Vec3 placement, int tick, String entityId, Vec3 referencePlacement,
        java.util.function.Supplier<String> idSupplier, MovableCameraClip reuseCamera)
    {
        if (target == null || payload == null)
        {
            throw new IllegalArgumentException("Missing target or preset payload.");
        }

        Vec3 safePlacement = placement == null ? new Vec3(0D, 0D, 0D) : placement;

        PresetStructure.Shape shape = PresetStructure.validateAuto(payload);

        if (shape == PresetStructure.Shape.SCENE)
        {
            validateScene(payload);
        }

        boolean scene = shape == PresetStructure.Shape.SCENE;
        MovableCameraClip effectiveReuse = resolveReuseCamera(target, payload, scene, reuseCamera);

        if (!scene
            && payload.getMap("camera").getInt("anchor_mode", MovableCameraClip.ANCHOR_WORLD) == MovableCameraClip.ANCHOR_ENTITY
            && (entityId == null || entityId.isEmpty()))
        {
            throw new IllegalStateException("This legacy preset references a character but does not bundle it; pick a target replay in the current film.");
        }

        /* Phase 1 (isolated): prepare replay maps, plan fresh IDs, rewrite cross-references, deserialize all replays. */
        List<MapType> preparedReplayMaps = scene ? prepareReplays(payload, safePlacement, tick) : new ArrayList<>();
        List<String> plannedIds = new ArrayList<>();
        java.util.Set<String> usedIds = new java.util.HashSet<>(target.existingReplayIds());
        Map<String, String> idMap = new java.util.LinkedHashMap<>();

        for (MapType data : preparedReplayMaps)
        {
            String plannedId = null;

            for (int attempt = 0; attempt < 10000; attempt++)
            {
                String candidate = idSupplier.get();

                if (candidate != null && !candidate.isEmpty() && !usedIds.contains(candidate))
                {
                    plannedId = candidate;
                    break;
                }
            }

            if (plannedId == null)
            {
                throw new IllegalStateException("Could not allocate a unique replay id for preset apply.");
            }

            usedIds.add(plannedId);
            plannedIds.add(plannedId);

            String oldId = data.getString("id", "");

            if (oldId != null && !oldId.isEmpty() && !idMap.containsKey(oldId))
            {
                idMap.put(oldId, plannedId);
            }
        }

        List<Object> builtReplays = new ArrayList<>();
        List<String> replayCategories = new ArrayList<>();

        for (int i = 0; i < preparedReplayMaps.size(); i++)
        {
            MapType data = (MapType) preparedReplayMaps.get(i).copy();

            if (!idMap.isEmpty())
            {
                rewriteReplayIdReferences(data, idMap);
            }

            data.putString("id", plannedIds.get(i));
            String cat = Replay.normalizeCategory(data.getString("category", ""));
            data.putString("category", cat);

            Object handle = target.buildReplay(data, plannedIds.get(i));

            if (handle == null)
            {
                throw new IllegalStateException("Failed to deserialize bundled replay " + i + ".");
            }

            builtReplays.add(handle);
            replayCategories.add(cat);
        }

        /* Phase 1b (isolated): pre-plan exact layer/tick of every camera and deserialize all clips detached. */
        Clips simLayers = new Clips("mc_plan_layers", factory);

        for (Clip existing : target.existingCameraClips())
        {
            if (existing instanceof CameraClip)
            {
                MovableCameraClip span = new MovableCameraClip();
                span.tick.set(existing.tick.get());
                span.duration.set(Math.max(1, existing.duration.get()));
                span.layer.set(existing.layer.get());
                simLayers.addClip(span);
            }
        }

        List<MovableCameraClip> builtCameras = new ArrayList<>();

        if (!scene)
        {
            MapType prepared = prepareCameraMap(payload.getMap("camera"), safePlacement, entityId, referencePlacement, target.framesAt(tick));
            int cameraTick = Math.max(0, tick);
            int plannedLayer = effectiveReuse != null ? effectiveReuse.layer.get() : planLayerOn(simLayers, prepared, cameraTick);
            MovableCameraClip clip = target.buildCamera(prepared, cameraTick, plannedLayer);

            if (clip == null)
            {
                throw new IllegalStateException("Failed to deserialize preset camera layer.");
            }

            registerSimSpan(simLayers, clip);
            builtCameras.add(clip);
        }
        else
        {
            Map<String, Replay> builtReplayById = new java.util.LinkedHashMap<>();

            for (int i = 0; i < builtReplays.size() && i < plannedIds.size(); i++)
            {
                if (builtReplays.get(i) instanceof Replay replay)
                {
                    builtReplayById.put(plannedIds.get(i), replay);
                }
            }

            TimedFrameLookup replayFrames = replayTimedFrames(builtReplayById);
            TimedFrameLookup frames = (id, followPitch, filmTime) ->
            {
                Rig rig = replayFrames.frame(id, followPitch, filmTime);

                if (rig == null)
                {
                    MovableCameraClip.FrameLookup targetLookup = target.framesAt(filmTime);
                    rig = targetLookup == null ? null : targetLookup.frame(id, followPitch);
                }

                return rig;
            };

            for (BaseType type : payload.getList("cameras"))
            {
                MapType entry = type.asMap();
                int cameraTick = Math.max(0, tick + entry.getInt("offset_tick", 0));
                MapType prepared = prepareSceneCameraMap(entry.getMap("clip"), entry.getInt("bind", -1), plannedIds,
                    safePlacement, frames, cameraTick);
                int plannedLayer = effectiveReuse != null && builtCameras.isEmpty()
                    ? effectiveReuse.layer.get() : planLayerOn(simLayers, prepared, cameraTick);
                MovableCameraClip clip = target.buildCamera(prepared, cameraTick, plannedLayer);

                if (clip == null)
                {
                    throw new IllegalStateException("Failed to deserialize preset scene camera layer.");
                }

                registerSimSpan(simLayers, clip);
                builtCameras.add(clip);
            }
        }

        /* Phase 2 (commit): attach pre-built objects under atomic LIFO rollback protection. */
        final MapType reuseBackupData = effectiveReuse != null ? (MapType) effectiveReuse.toData() : null;
        java.util.Set<String> priorCategories = new java.util.HashSet<>(target.categoryPaths());
        java.util.Set<String> ensuredNew = new java.util.HashSet<>();
        com.movablecamera.core.AtomicTransaction tx = new com.movablecamera.core.AtomicTransaction();
        AtomicApplyResult out = new AtomicApplyResult();

        target.beginBatch();
        boolean success = false;

        try
        {
            for (int i = 0; i < builtReplays.size(); i++)
            {
                Object handle = builtReplays.get(i);
                String cat = replayCategories.get(i);

                tx.onRollback(() -> target.detachReplay(handle));
                target.attachReplay(handle, cat);
                out.replayHandles.add(handle);

                if (cat != null && !cat.isEmpty() && !priorCategories.contains(cat))
                {
                    java.util.List<String> createdPrefixes = new java.util.ArrayList<>();
                    StringBuilder prefix = new StringBuilder();

                    for (String part : cat.split("/"))
                    {
                        if (part == null || part.isEmpty())
                        {
                            continue;
                        }

                        if (prefix.length() > 0)
                        {
                            prefix.append('/');
                        }

                        prefix.append(part);
                        String path = prefix.toString();

                        if (!priorCategories.contains(path) && !createdPrefixes.contains(path))
                        {
                            createdPrefixes.add(path);
                        }
                    }

                    for (String path : createdPrefixes)
                    {
                        if (!ensuredNew.add(path))
                        {
                            continue;
                        }

                        tx.onRollback(() -> target.removeCategoryRecord(path));
                        target.ensureCategory(path);
                    }
                }
            }

            for (int ci = 0; ci < builtCameras.size(); ci++)
            {
                MovableCameraClip clip = builtCameras.get(ci);

                if (effectiveReuse != null && ci == 0)
                {
                    final MovableCameraClip reuseRef = effectiveReuse;
                    final MapType restoreData = reuseBackupData;
                    final int originalLayer = effectiveReuse.layer.get();

                    tx.onRollback(() -> writeClipInPlace(reuseRef, restoreData, originalLayer));
                    writeClipInPlace(effectiveReuse, (MapType) clip.toData(), originalLayer);
                    out.cameras.add(effectiveReuse);
                }
                else
                {
                    tx.onRollback(() -> target.detachCamera(clip));
                    target.attachCamera(clip);
                    out.cameras.add(clip);
                }
            }

            tx.commit();
            success = true;

            return out;
        }
        catch (RuntimeException e)
        {
            tx.rollback(e);
            throw e;
        }
        finally
        {
            target.endBatch(success);
        }
    }

    private static MovableCameraClip resolveReuseCamera(SceneTarget target, MapType payload, boolean scene, MovableCameraClip candidate)
    {
        if (candidate == null || target == null)
        {
            return null;
        }

        int cameraCount;

        if (scene)
        {
            cameraCount = payload.has("cameras", BaseType.TYPE_LIST) ? payload.getList("cameras").size() : 0;
        }
        else
        {
            cameraCount = payload.has("camera", BaseType.TYPE_MAP) ? 1 : 0;
        }

        /* Pure character preset (zero camera layers) never modifies any camera layer. */
        if (cameraCount <= 0)
        {
            return null;
        }

        for (Clip existing : target.existingCameraClips())
        {
            if (existing == candidate)
            {
                return candidate;
            }
        }

        return null;
    }

    /** Replaces clip values in place on the SAME instance (never touches container membership or layer number). */
    private static void writeClipInPlace(MovableCameraClip dst, MapType sourceMap, int keepLayer)
    {
        dst.fromData((MapType) sourceMap.copy());
        dst.layer.set(keepLayer);
    }

    private static int planLayerOn(Clips simLayers, MapType preparedMap, int cameraTick)
    {
        MovableCameraClip probe = new MovableCameraClip();
        probe.tick.set(cameraTick);
        probe.duration.set(Math.max(1, preparedMap.getInt("duration", 1)));
        probe.layer.set(0);

        return findFreeLayerAboveOverlap(simLayers, probe);
    }

    private static void registerSimSpan(Clips simLayers, MovableCameraClip built)
    {
        MovableCameraClip span = new MovableCameraClip();
        span.tick.set(built.tick.get());
        span.duration.set(Math.max(1, built.duration.get()));
        span.layer.set(built.layer.get());
        simLayers.addClip(span);
    }

    /** Production Film adapter for atomic apply. */
    private static final class FilmSceneTarget implements SceneTarget
    {
        private final Film film;
        private final IFactory<Clip, ClipFactoryData> factory;

        FilmSceneTarget(Film film, IFactory<Clip, ClipFactoryData> factory)
        {
            this.film = film;
            this.factory = factory;
        }

        @Override
        public Object buildReplay(MapType preparedData, String plannedId)
        {
            Replay replay = new Replay(plannedId);

            replay.fromData(preparedData);
            replay.setId(plannedId);

            return replay;
        }

        @Override
        public void attachReplay(Object replayHandle, String category)
        {
            Replay replay = (Replay) replayHandle;

            this.film.replays.preNotify();

            try
            {
                this.film.replays.add(replay);
            }
            finally
            {
                this.film.replays.postNotify();
            }
        }

        @Override
        public void detachReplay(Object replayHandle)
        {
            for (Replay r : this.film.replays.getList())
            {
                if (r == replayHandle)
                {
                    this.film.replays.remove(r);
                    return;
                }
            }
        }

        @Override
        public MovableCameraClip buildCamera(MapType preparedClipMap, int tick, int layer)
        {
            MovableCameraClip clip = createClip(this.factory, preparedClipMap);

            clip.tick.set(tick);
            clip.layer.set(layer);
            clip.enabled.set(true);

            return clip;
        }

        @Override
        public void attachCamera(MovableCameraClip clip)
        {
            this.film.camera.addClip(clip);
        }

        @Override
        public void detachCamera(MovableCameraClip clip)
        {
            for (Clip c : this.film.camera.get())
            {
                if (c == clip)
                {
                    this.film.camera.remove(c);
                    return;
                }
            }
        }

        @Override
        public java.util.Set<String> existingReplayIds()
        {
            java.util.Set<String> ids = new java.util.HashSet<>();

            for (Replay r : this.film.replays.getList())
            {
                ids.add(r.getId());
            }

            return ids;
        }

        @Override
        public List<Clip> existingCameraClips()
        {
            return new ArrayList<>(this.film.camera.get());
        }

        @Override
        public MovableCameraClip.FrameLookup framesAt(float filmTime)
        {
            return MovableCameraClip.curveFrames(this.film, filmTime);
        }

        @Override
        public java.util.Set<String> categoryPaths()
        {
            return new java.util.HashSet<>(this.film.replayCategories.getPaths());
        }

        @Override
        public void ensureCategory(String path)
        {
            this.film.replayCategories.ensure(path);
        }

        @Override
        public void removeCategoryRecord(String path)
        {
            this.film.replayCategories.removeRecord(path);
        }

        @Override
        public void beginBatch()
        {
            this.film.preNotify(IValueListener.FLAG_UNMERGEABLE);
        }

        @Override
        public void endBatch(boolean success)
        {
            this.film.postNotify(IValueListener.FLAG_UNMERGEABLE);
        }
    }

    /** Shape, binding-slot and reference validation that mutates nothing (shape inferred from map keys). */
    public static void validatePayload(MapType payload)
    {
        PresetStructure.Shape shape = PresetStructure.validateAuto(payload);

        if (shape == PresetStructure.Shape.SCENE)
        {
            validateScene(payload);
        }
        /* SINGLE_CAMERA shape verified by PresetStructure; createClip enforces the movable camera type. */
    }

    /** Kind-aware validation so an entry's declared kind and payload shape can never disagree. */
    public static void validatePayload(PresetKind kind, MapType payload)
    {
        PresetStructure.Shape shape = PresetStructure.validate(kind, payload);

        if (shape == PresetStructure.Shape.SCENE)
        {
            validateScene(payload);
        }
    }

    private static void validateScene(MapType payload)
    {
        ListType replaysList = payload.getList("replays");
        int replayCount = replaysList.size();
        ListType cameras = payload.getList("cameras");

        for (BaseType replayType : replaysList)
        {
            if (!replayType.isMap())
            {
                throw new IllegalArgumentException("Scene preset contains a malformed character entry.");
            }
        }

        for (BaseType type : cameras)
        {
            if (!type.isMap() || !type.asMap().has("clip", BaseType.TYPE_MAP))
            {
                throw new IllegalArgumentException("Scene preset contains a malformed camera entry.");
            }

            MapType entry = type.asMap();
            MapType clip = entry.getMap("clip");
            int bind = entry.getInt("bind", -1);
            boolean characterBound = clip.getInt("anchor_mode", MovableCameraClip.ANCHOR_WORLD) == MovableCameraClip.ANCHOR_ENTITY;

            if (characterBound && (bind < 0 || bind >= replayCount))
            {
                throw new IllegalArgumentException("A character-referenced camera layer does not point at a bundled character (slot " + bind + ").");
            }

            if (clip.has("segments", BaseType.TYPE_LIST))
            {
                for (BaseType segmentType : clip.getList("segments"))
                {
                    if (!segmentType.isMap())
                    {
                        continue;
                    }

                    MapType segment = segmentType.asMap();

                    if (segment.getInt("mode", MovableCameraClip.ANCHOR_ENTITY) == MovableCameraClip.ANCHOR_ENTITY)
                    {
                        int slot = segment.getInt("slot", -1);

                        if (slot < 0 || slot >= replayCount)
                        {
                            throw new IllegalArgumentException("A character-referenced binding switch does not point at a bundled character (slot " + slot + ").");
                        }
                    }
                }
            }
        }
    }

    public static MovableCameraClip applyCameraTo(IFactory<Clip, ClipFactoryData> factory, MapType cameraMap, Clips target, Vec3 placement, int tick, String entityId)
    {
        return applyCameraTo(factory, cameraMap, target, placement, tick, entityId, null, null);
    }

    public static MovableCameraClip applyCameraTo(IFactory<Clip, ClipFactoryData> factory, MapType cameraMap, Clips target, Vec3 placement, int tick, String entityId, Vec3 referencePlacement, MovableCameraClip.FrameLookup refFrames)
    {
        if (cameraMap == null || target == null)
        {
            throw new IllegalArgumentException("Missing camera map or target clip container.");
        }

        Vec3 safePlacement = placement == null ? new Vec3(0D, 0D, 0D) : placement;
        MapType map = prepareCameraMap(cameraMap, safePlacement, entityId, referencePlacement, refFrames);
        MovableCameraClip clip = createClip(factory, map);

        addClip(target, clip, tick);

        return clip;
    }

    public static MovableCameraClip applySceneCameraTo(IFactory<Clip, ClipFactoryData> factory, MapType clipMap, int bind,
        List<String> createdIds, Clips target, Vec3 placement, int tick, TimedFrameLookup frames, float cameraStartFilmTime)
    {
        if (clipMap == null || target == null)
        {
            throw new IllegalArgumentException("Missing scene camera map or target clip container.");
        }

        MapType prepared = prepareSceneCameraMap(clipMap, bind, createdIds,
            placement == null ? new Vec3(0D, 0D, 0D) : placement, frames, cameraStartFilmTime);
        MovableCameraClip clip = createClip(factory, prepared);

        addClip(target, clip, tick);

        return clip;
    }

    public static MapType prepareCameraMap(MapType cameraMap, Vec3 placement, String entityId)
    {
        return prepareCameraMap(cameraMap, placement, entityId, null, null);
    }

    /**
     * Shared placement transform for camera presets (used identically by placement preview and formal apply).
     * World-anchored clips translate anchor_pos and world segments by placement. Legacy external-character
     * presets bind to targetEntityId without moving that character: relative to referencePlacement the
     * requested world delta is solved into the character's local frame at the reference tick
     * ({@code localDelta = E_ref^-1 * worldDelta}, added to offset position, angles unchanged), so
     * {@code E_ref o O_new == (E_ref o O_old) + worldDelta} exactly at the reference pose (and at all times
     * when both preview and formal apply evaluate with this same O_new).
     */
    public static MapType prepareCameraMap(MapType cameraMap, Vec3 placement, String entityId, Vec3 referencePlacement, MovableCameraClip.FrameLookup refFrames)
    {
        MapType map = (MapType) cameraMap.copy();
        boolean world = map.getInt("anchor_mode", MovableCameraClip.ANCHOR_WORLD) == MovableCameraClip.ANCHOR_WORLD;

        map.putBool("enabled", true);

        if (world)
        {
            translatePosition(map, "anchor_pos", placement.x, placement.y, placement.z);
            translateWorldSegments(map, placement.x, placement.y, placement.z);
        }
        else
        {
            /* Legacy unbundled character preset: borrow the target character pose ONCE at the
             * import/reference tick and store a fixed world anchor. Never keep a live entity
             * reference on the applied clip. */
            boolean followPitch = map.getBool("follow_pitch", false);
            String targetId = entityId == null ? "" : entityId;
            Rig refFrame = refFrames != null && !targetId.isEmpty() ? refFrames.frame(targetId, followPitch) : null;
            Rig oldOffset = rigFromClipMap(map);
            Rig pinned = refFrame != null ? RigMath.compose(refFrame, oldOffset)
                : new Rig(oldOffset.x, oldOffset.y, oldOffset.z, oldOffset.yaw, oldOffset.pitch, oldOffset.roll);

            if (referencePlacement != null)
            {
                pinned = new Rig(pinned.x + placement.x - referencePlacement.x, pinned.y + placement.y - referencePlacement.y,
                    pinned.z + placement.z - referencePlacement.z, pinned.yaw, pinned.pitch, pinned.roll);
            }

            writeAnchorPose(map, pinned);
            map.putInt("anchor_mode", MovableCameraClip.ANCHOR_WORLD);
            map.putString("anchor_entity", "");
            map.putInt("anchor_slot", 0);
            map.putBool("follow_pitch", false);

            if (referencePlacement != null)
            {
                translateWorldSegments(map, placement.x - referencePlacement.x, placement.y - referencePlacement.y, placement.z - referencePlacement.z);
            }

            /* Any character switch in a legacy clip is likewise frozen into a world pose. */
            if (map.has("segments", BaseType.TYPE_LIST))
            {
                for (BaseType segType : map.getList("segments"))
                {
                    if (segType.isMap())
                    {
                        MapType segment = segType.asMap();

                        if (segment.getInt("mode", MovableCameraClip.ANCHOR_ENTITY) == MovableCameraClip.ANCHOR_ENTITY)
                        {
                            Rig segOffset = rigFromSegmentMap(segment);
                            Rig segWorld = refFrame != null ? RigMath.compose(refFrame, segOffset) : segOffset;

                            if (referencePlacement != null)
                            {
                                segWorld = new Rig(segWorld.x + placement.x - referencePlacement.x, segWorld.y + placement.y - referencePlacement.y,
                                    segWorld.z + placement.z - referencePlacement.z, segWorld.yaw, segWorld.pitch, segWorld.roll);
                            }

                            writeSegmentPose(segment, segWorld);
                            segment.putInt("mode", MovableCameraClip.ANCHOR_WORLD);
                            segment.putString("entity", "");
                            segment.putInt("slot", 0);
                            segment.putBool("follow_pitch", false);
                        }
                    }
                }
            }
        }

        return map;
    }

    /**
     * Pure data-tree transformation of bundled replays for placement/apply at {@code placement} and
     * start tick {@code tick}: spatial translation, tick shift (keyframes, loops, properties, actions)
     * and normalized categories. Shared by the placement preview and the real apply so what you
     * position on screen is byte-for-byte what gets loaded on confirm.
     */
    public static List<MapType> prepareReplays(MapType payload, Vec3 placement, int tick)
    {
        List<MapType> out = new ArrayList<>();

        if (payload == null || !payload.has("replays", BaseType.TYPE_LIST))
        {
            return out;
        }

        Vec3 safePlacement = placement == null ? new Vec3(0D, 0D, 0D) : placement;
        ListType replayList = payload.getList("replays");
        float originTick = payload.has("time_origin") && payload.get("time_origin").isNumeric()
            ? payload.getFloat("time_origin")
            : packageTimeOrigin(replayList);
        float timeShift = (float) tick - originTick;

        for (BaseType type : replayList)
        {
            if (!type.isMap())
            {
                throw new IllegalArgumentException("Scene preset contains a malformed character entry.");
            }

            MapType data = (MapType) type.copy();

            shiftReplayMap(data, safePlacement.x, safePlacement.y, safePlacement.z);

            /* Looping replays evaluate at tick modulo loop length, so shifting keys by timeShift and
             * wrapping each key modulo loop length back into [0, looping) preserves the exact relative
             * animation phase at the import tick (for whole-cycle shifts keys stay unchanged). */
            int looping = data.getInt("looping", 0);

            if (timeShift != 0F)
            {
                if (looping <= 0)
                {
                    shiftReplayTimeMap(data, timeShift);
                }
                else
                {
                    shiftLoopingReplayTimeMap(data, timeShift, looping);
                }
            }

            data.putString("category", Replay.normalizeCategory(data.getString("category", "")));
            out.add(data);
        }

        return out;
    }

    /**
     * Instantiates prepared replay data maps into {@code film}, rebuilding cross-references:
     * bundled replays carry their original stable ids, BBS assigns fresh ids on insertion, and any
     * anchor ("actor") pointing at a bundled replay is rewritten to the new id so character
     * internal anchors / target tracks keep working across saves. Returns the created replays in
     * the same order as the data list.
     */
    public static List<Replay> instantiateReplays(Film film, List<MapType> dataList)
    {
        List<Replay> created = new ArrayList<>();
        Map<String, String> idMap = new java.util.LinkedHashMap<>();

        for (MapType data : dataList)
        {
            Replay replay = film.replays.addReplay();
            String oldId = data.getString("id", "");

            if (oldId != null && !oldId.isEmpty())
            {
                idMap.put(oldId, replay.getId());
            }

            created.add(replay);
        }

        for (int i = 0; i < dataList.size(); i++)
        {
            Replay replay = created.get(i);
            MapType data = dataList.get(i);

            if (!idMap.isEmpty())
            {
                rewriteReplayIdReferences(data, idMap);
            }

            replay.fromData(data);

            String category = replay.category.get();

            if (category != null && !category.isEmpty())
            {
                film.replayCategories.ensure(category);
            }
        }

        return created;
    }

    /**
     * Walks a replay data map and rewrites only confirmed character references: anchor maps
     * ({@code actor} plus anchor fields) and camera selector targets pointing at a bundled replay.
     * Names, resource paths and unrelated strings are never touched.
     */
    public static int rewriteReplayIdReferences(MapType replayData, Map<String, String> idMap)
    {
        if (replayData == null || idMap == null || idMap.isEmpty())
        {
            return 0;
        }

        int[] count = {0};

        rewriteReferencesNode(replayData, idMap, count);

        return count[0];
    }

    private static void rewriteReferencesNode(BaseType node, Map<String, String> idMap, int[] count)
    {
        if (node == null)
        {
            return;
        }

        if (node.isMap())
        {
            MapType map = node.asMap();

            if (looksLikeAnchorMap(map))
            {
                String actor = map.getString("actor", "");
                String mapped = idMap.get(actor);

                if (mapped != null && !mapped.equals(actor))
                {
                    map.putString("actor", mapped);
                    count[0] += 1;
                }
            }

            if (map.has("selector", BaseType.TYPE_MAP))
            {
                MapType selector = map.getMap("selector");
                String replayId = selector.getString("replay", "");
                String mapped = idMap.get(replayId);

                if (mapped != null && !mapped.equals(replayId))
                {
                    selector.putString("replay", mapped);
                    count[0] += 1;
                }
            }

            for (Map.Entry<String, BaseType> entry : map)
            {
                rewriteReferencesNode(entry.getValue(), idMap, count);
            }
        }
        else if (node.isList())
        {
            for (BaseType item : node.asList())
            {
                rewriteReferencesNode(item, idMap, count);
            }
        }
    }

    private static boolean looksLikeAnchorMap(MapType map)
    {
        if (!map.has("actor", BaseType.TYPE_STRING))
        {
            return false;
        }

        return map.has("attachment")
            || map.has("inheritPosition")
            || map.has("inheritRotation")
            || map.has("inheritScale")
            || map.has("translate")
            || map.has("scale")
            || map.has("transform");
    }

    public static MovableCameraClip applySceneCameraTo(IFactory<Clip, ClipFactoryData> factory, MapType clipMap, int bind, List<String> createdIds, Clips target, Vec3 placement, int tick)
    {
        if (clipMap == null || target == null)
        {
            throw new IllegalArgumentException("Missing scene camera map or target clip container.");
        }

        MapType prepared = prepareSceneCameraMap(clipMap, bind, createdIds, placement == null ? new Vec3(0D, 0D, 0D) : placement, null, tick);
        MovableCameraClip clip = createClip(factory, prepared);

        addClip(target, clip, tick);

        return clip;
    }

    public static MapType prepareSceneCameraMap(MapType clipMap, int bind, List<String> createdIds, Vec3 placement)
    {
        return prepareSceneCameraMap(clipMap, bind, createdIds, placement, null, 0F);
    }

    /**
     * Shared scene-camera placement transform for preview and formal apply. Character-referenced
     * base/switch bindings are resolved ONCE at the binding start film time into a fixed world
     * anchor ({@code FixedAnchor = Character(start) o Offset}); no live character reference is
     * kept, so later character motion never drives the camera. Local keyframe channels are never
     * rewritten. World anchors/segments translate once by {@code placement}.
     */
    public static MapType prepareSceneCameraMap(MapType clipMap, int bind, List<String> createdIds, Vec3 placement,
        TimedFrameLookup frames, float cameraStartFilmTime)
    {
        Vec3 safePlacement = placement == null ? new Vec3(0D, 0D, 0D) : placement;
        MapType map = (MapType) clipMap.copy();
        boolean characterBound = map.getInt("anchor_mode", MovableCameraClip.ANCHOR_WORLD) == MovableCameraClip.ANCHOR_ENTITY;

        map.putBool("enabled", true);

        if (characterBound)
        {
            String id = resolveCharacterId(map, bind, createdIds);
            Rig offset = rigFromClipMap(map);
            Rig world = resolveBindingWorld(MovableCameraClip.ANCHOR_ENTITY, id, offset,
                map.getBool("follow_pitch", false), frames, cameraStartFilmTime, safePlacement);

            writeAnchorPose(map, world);
            map.putInt("anchor_mode", MovableCameraClip.ANCHOR_WORLD);
            map.putString("anchor_entity", "");
            map.putInt("anchor_slot", 0);
            map.putBool("follow_pitch", false);
        }
        else
        {
            map.putInt("anchor_mode", MovableCameraClip.ANCHOR_WORLD);
            map.putString("anchor_entity", "");
            map.putInt("anchor_slot", 0);
            translatePosition(map, "anchor_pos", safePlacement.x, safePlacement.y, safePlacement.z);
        }

        if (map.has("segments", BaseType.TYPE_LIST))
        {
            for (BaseType segType : map.getList("segments"))
            {
                if (!segType.isMap())
                {
                    continue;
                }

                MapType segment = segType.asMap();
                boolean entitySegment = segment.getInt("mode", MovableCameraClip.ANCHOR_ENTITY) == MovableCameraClip.ANCHOR_ENTITY;

                if (entitySegment)
                {
                    int slot = segment.getInt("slot", -1);
                    String id = slot >= 0 && createdIds != null && slot < createdIds.size() ? createdIds.get(slot)
                        : segment.getString("entity", "");
                    float start = segment.has("start") && segment.get("start").isNumeric() ? segment.getFloat("start", 0F) : 0F;
                    Rig offset = rigFromSegmentMap(segment);
                    Rig world = resolveBindingWorld(MovableCameraClip.ANCHOR_ENTITY, id, offset,
                        segment.getBool("follow_pitch", false), frames, cameraStartFilmTime + start, safePlacement);

                    writeSegmentPose(segment, world);
                    segment.putInt("mode", MovableCameraClip.ANCHOR_WORLD);
                    segment.putString("entity", "");
                    segment.putInt("slot", 0);
                    segment.putBool("follow_pitch", false);
                }
                else
                {
                    segment.putInt("mode", MovableCameraClip.ANCHOR_WORLD);
                    segment.putString("entity", "");
                    segment.putInt("slot", 0);
                    translatePosition(segment, "pos", safePlacement.x, safePlacement.y, safePlacement.z);
                }
            }
        }

        return map;
    }

    private static String resolveCharacterId(MapType map, int bind, List<String> createdIds)
    {
        if (bind >= 0 && createdIds != null && bind < createdIds.size())
        {
            return createdIds.get(bind);
        }

        String existing = map.getString("anchor_entity", "");

        return existing == null ? "" : existing;
    }

    private static void translateWorldSegments(MapType clipMap, double dx, double dy, double dz)
    {
        if (!clipMap.has("segments", BaseType.TYPE_LIST))
        {
            return;
        }

        for (BaseType segType : clipMap.getList("segments"))
        {
            if (!segType.isMap())
            {
                continue;
            }

            MapType segment = segType.asMap();

            if (segment.getInt("mode", MovableCameraClip.ANCHOR_ENTITY) == MovableCameraClip.ANCHOR_WORLD)
            {
                translatePosition(segment, "pos", dx, dy, dz);
            }
        }
    }

    private static IFactory<Clip, ClipFactoryData> defaultFactory()
    {
        return BBSMod.getFactoryCameraClips();
    }

    private static MovableCameraClip createClip(IFactory<Clip, ClipFactoryData> factory, MapType clipMap)
    {
        MapType map = (MapType) clipMap.copy();

        map.putString(factory != null ? factory.getTypeKey() : "type", MovableCameraClip.LINK.toString());

        if (factory != null)
        {
            try
            {
                Clip created = factory.fromData(map);

                if (created instanceof MovableCameraClip clip)
                {
                    return clip;
                }
            }
            catch (Exception ignored)
            {
                /* Fall through to direct deserialization so factory registration quirks never block apply. */
            }
        }

        MovableCameraClip clip = new MovableCameraClip();

        clip.fromData(map);

        return clip;
    }

    /**
     * Places an applied layer above every camera clip overlapping its active window: BBS evaluates
     * layers in ascending order and later non-additive layers overwrite earlier ones, while a film's
     * default IdleClip commonly sits on layer 8. Starting findFreeLayer at that top avoids landing
     * in a lower gap where an existing camera completely masks the applied preset.
     */
    private static void addClip(Clips target, MovableCameraClip clip, int tick)
    {
        clip.tick.set(Math.max(0, tick));
        clip.enabled.set(true);
        clip.layer.set(findFreeLayerAboveOverlap(target, clip));
        target.addClip(clip);
    }

    /** Starting layer above overlapping camera clips, then the first non-overlapping slot from there. */
    public static int findFreeLayerAboveOverlap(Clips target, Clip clip)
    {
        if (target == null)
        {
            return 0;
        }

        float a1 = clip.tick.get();
        float a2 = a1 + Math.max(1, clip.duration.get());
        int topOverlap = -1;

        for (Clip other : target.get())
        {
            if (other == clip || !(other instanceof CameraClip))
            {
                continue;
            }

            float b1 = other.tick.get();
            float b2 = b1 + Math.max(1, other.duration.get());

            if (a1 < b2 && b1 < a2)
            {
                topOverlap = Math.max(topOverlap, other.layer.get());
            }
        }

        clip.layer.set(Math.max(0, topOverlap + 1));

        return Math.max(0, target.findFreeLayer(clip));
    }

    /* ------------------------------------------------------------ helpers */

    private static List<Replay> dedupe(List<Replay> input)
    {
        List<Replay> out = new ArrayList<>();

        if (input != null)
        {
            for (Replay replay : input)
            {
                if (replay != null && !out.contains(replay))
                {
                    out.add(replay);
                }
            }
        }

        return out;
    }

    private static Replay boundReplay(Film film, MovableCameraClip clip)
    {
        if (clip.anchorMode.get() != MovableCameraClip.ANCHOR_ENTITY)
        {
            return null;
        }

        String id = clip.anchorEntity.get();

        return id == null || id.isEmpty() ? null : film.replays.getById(id);
    }

    public static Vec3 replayOrigin(Replay replay)
    {
        return new Vec3(
            replay.keyframes.x.interpolate(0F),
            replay.keyframes.y.interpolate(0F),
            replay.keyframes.z.interpolate(0F)
        );
    }

    private static Vec3 anchorPosition(MovableCameraClip clip)
    {
        Point anchor = clip.anchorPos.get();

        return new Vec3(anchor.x, anchor.y, anchor.z);
    }

    private static void zeroAnchorPosition(MapType clipData)
    {
        MapType pos = new MapType();

        pos.putDouble("x", 0D);
        pos.putDouble("y", 0D);
        pos.putDouble("z", 0D);
        clipData.put("anchor_pos", pos);
    }

    public static void shiftReplayMap(MapType replayMap, double dx, double dy, double dz)
    {
        if (replayMap == null || !replayMap.has("keyframes", BaseType.TYPE_MAP))
        {
            return;
        }

        MapType keyframes = replayMap.getMap("keyframes");

        for (String channelName : new String[] {"x", "y", "z"})
        {
            double delta = channelName.equals("x") ? dx : channelName.equals("y") ? dy : dz;

            if (delta == 0D || !keyframes.has(channelName, BaseType.TYPE_MAP))
            {
                continue;
            }

            MapType channel = keyframes.getMap(channelName);

            if (!channel.has("keyframes", BaseType.TYPE_LIST))
            {
                continue;
            }

            for (BaseType keyType : channel.getList("keyframes"))
            {
                if (!keyType.isMap())
                {
                    continue;
                }

                MapType key = keyType.asMap();
                BaseType value = key.get("value");

                if (value != null && value.isNumeric())
                {
                    key.putDouble("value", value.asNumeric().doubleValue() + delta);
                }
            }
        }
    }

    /**
     * Shifts keyframe ticks, keyframe loop intervals, property track ticks/loops and action clip
     * start ticks on a replay data map. BBS's Replay.shift omits KeyframeLoop intervals; handling
     * them here keeps loops aligned with their shifted keys and runs before fromData in one pass.
     */
    /**
     * Phase-preserving time shift for a looping replay: keyframe ticks (position, rotation, FOV and
     * property tracks) shift by {@code delta} and wrap modulo {@code looping} into {@code [0, looping)},
     * sorted and deduplicated by tick. Action start ticks wrap into {@code [0, looping)} as well so
     * actions fire at the same loop-relative phase as the character's keys. Looping flag is untouched.
     */
    public static void shiftLoopingReplayTimeMap(MapType replayMap, float delta, int looping)
    {
        if (replayMap == null || looping <= 0 || delta == 0F)
        {
            return;
        }

        if (replayMap.has("keyframes", BaseType.TYPE_MAP))
        {
            for (Map.Entry<String, BaseType> entry : replayMap.getMap("keyframes"))
            {
                if (entry.getValue() != null && entry.getValue().isMap())
                {
                    shiftChannelMapLoopWrapped(entry.getValue().asMap(), delta, looping);
                }
            }
        }

        for (MapType channel : propertyChannelMaps(replayMap))
        {
            shiftChannelMapLoopWrapped(channel, delta, looping);
        }

        if (replayMap.has("actions", BaseType.TYPE_LIST))
        {
            ListType actions = replayMap.getList("actions");
            List<MapType> shiftedActions = new ArrayList<>();

            for (BaseType actionType : actions)
            {
                if (!actionType.isMap())
                {
                    continue;
                }

                MapType action = (MapType) actionType.copy();
                long shifted = Math.round(num(action, "tick", 0F) + delta);
                int wrapped = (int) Math.floorMod(shifted, (long) looping);
                int duration = Math.max(0, action.getInt("duration", 0));

                action.putInt("tick", wrapped);

                /* Continuous actions crossing the loop end are split into [wrapped, L) and
                 * [0, remainder) so the tail is never truncated at the boundary. */
                if (duration > 0 && wrapped + duration > looping)
                {
                    int tail = looping - wrapped;
                    MapType head = (MapType) action.copy();

                    action.putInt("duration", Math.max(0, tail));

                    if (head.has("id", BaseType.TYPE_STRING))
                    {
                        head.putString("id", head.getString("id", "") + "_wraptail");
                    }

                    head.putInt("tick", 0);
                    head.putInt("duration", duration - tail);
                    shiftedActions.add(action);
                    shiftedActions.add(head);
                }
                else
                {
                    shiftedActions.add(action);
                }
            }

            ListType replaced = new ListType();

            for (MapType action : shiftedActions)
            {
                replaced.add(action);
            }

            replayMap.put("actions", replaced);
        }
    }

    private static float wrapModulo(float value, int modulus)
    {
        float r = value % modulus;

        if (r < 0F)
        {
            r += modulus;
        }

        if (r >= modulus)
        {
            r = 0F;
        }

        return r;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void shiftChannelMapLoopWrapped(MapType channelMap, float delta, int looping)
    {
        if (!channelMap.has("keyframes", BaseType.TYPE_LIST))
        {
            return;
        }

        ListType originalList = channelMap.getList("keyframes");
        List<MapType> orig = new ArrayList<>();

        for (BaseType keyType : originalList)
        {
            if (keyType.isMap())
            {
                orig.add((MapType) keyType.copy());
            }
        }

        if (orig.isEmpty())
        {
            return;
        }

        orig.sort((a, b) -> Float.compare(num(a, "tick", 0F), num(b, "tick", 0F)));

        float uWrap = wrapModulo(delta, looping);
        boolean numericValues = numericKeyValue(orig.get(0));

        if (uWrap < 1E-5F)
        {
            /* Whole-cycle phase shift: wrapped ticks equal original in-domain ticks. */
            List<MapType> wrapped = new ArrayList<>();

            for (MapType key : orig)
            {
                MapType copy = (MapType) key.copy();
                float tick = num(key, "tick", 0F);

                /* A key exactly at the loop end is the cycle-closing endpoint, not a duplicate of
                 * a key at 0: keep it at looping instead of modulo-merging it away. */
                if (Math.abs(tick - looping) < 1E-5F)
                {
                    copy.putFloat("tick", (float) looping);
                }
                else
                {
                    copy.putFloat("tick", wrapModulo(tick + delta, looping));
                }

                wrapped.add(copy);
            }

            channelMap.put("keyframes", sortedUniqueKeyList(wrapped));

            shiftChannelLoopIntervals(channelMap, delta, looping);

            return;
        }

        /* Non-whole-cycle shift: keys wrap modulo loop length, then exact segment continuation across
         * the wrap is anchored so BBS's non-periodic interpolate evaluates the phase-shifted source
         * curve on [0, looping) without clamping away cross-wrap segments. */
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel srcChannel = numericChannelOrNull(channelMap);
        float pStart = looping - uWrap;

        List<MapType> moved = new ArrayList<>();

        for (MapType key : orig)
        {
            float k = wrapModulo(num(key, "tick", 0F), looping);
            MapType copy = (MapType) key.copy();

            copy.putFloat("tick", wrapModulo(k + uWrap, looping));
            moved.add(copy);
        }

        /* Ensure destination key at u = uWrap (source phase 0). Non-numeric channels carry values
         * that cannot be synthesized numerically; wrap their ticks as-is without injecting keys. */
        if (numericValues)
        {
            float srcAtZero = evalSourceCurve(srcChannel, orig, 0F);

            if (!hasKeyNearTick(moved, uWrap))
            {
                MapType k0 = syntheticKeyLike(orig.get(0), uWrap, srcAtZero);
                moved.add(k0);
            }

            /* Ensure destination key at u = 0 (source phase pStart). */
            float srcAtPStart = evalSourceCurve(srcChannel, orig, pStart);

            if (!hasKeyNearTick(moved, 0F))
            {
                moved.add(syntheticKeyLike(orig.get(0), 0F, srcAtPStart));
            }
        }

        moved.sort((a, b) -> Float.compare(num(a, "tick", 0F), num(b, "tick", 0F)));

        /* Find largest key strictly below uWrap: segment from there to uWrap corresponds to source [sLastB, L]. */
        int lastB = -1;

        for (int i = 0; i < moved.size(); i++)
        {
            if (moved.get(i).get("tick") != null && num(moved.get(i), "tick", 0F) < uWrap - 1E-5F)
            {
                lastB = i;
            }
        }

        if (lastB >= 0)
        {
            MapType kb = moved.get(lastB);
            float kbTick = num(kb, "tick", 0F);
            float sLastB = pStart + kbTick;
            float v1 = valueOfKey(kb);
            float vEnd = evalSourceCurve(srcChannel, orig, (float) looping);
            float vMid = evalSourceCurve(srcChannel, orig, sLastB + (looping - sLastB) * 0.5F);

            boolean flatTail = Math.abs(vEnd - v1) < 1E-4D && Math.abs(vMid - v1) < 1E-4D;

            if (flatTail)
            {
                kb.putString("interp", "constant");
            }
        }

        /* Deduplicate by tick after insertions, keeping exact values. */
        ListType sorted = sortedUniqueKeyList(moved);

        /* Anchor at loop end u = L (equal to key at u = 0; never evaluated directly since phase < L,
         * but prevents interpolate from clamping the final segment [uMax, L)). */
        if (numericValues && sorted.size() > 0 && !hasKeyNearTick(moved, (float) looping))
        {
            for (int i = 0; i < sorted.size(); i++)
            {
                MapType first = sorted.get(i).asMap();

                if (Math.abs(num(first, "tick", 0F)) < 1E-5F)
                {
                    MapType anchor = (MapType) first.copy();
                    anchor.putFloat("tick", (float) looping);
                    sorted.add(anchor);
                    break;
                }
            }
        }

        channelMap.put("keyframes", sorted);
        shiftChannelLoopIntervals(channelMap, delta, looping);
    }

    private static void shiftChannelLoopIntervals(MapType channelMap, float delta, int looping)
    {
        if (!channelMap.has("loops", BaseType.TYPE_LIST))
        {
            return;
        }

        for (BaseType loopType : channelMap.getList("loops"))
        {
            if (!loopType.isMap())
            {
                continue;
            }

            MapType loop = loopType.asMap();
            float s = num(loop, "start", 0F);
            float se = num(loop, "source_end", s);
            float e = num(loop, "end", s);
            float lenSource = Math.max(0F, se - s);
            float lenEnd = Math.max(lenSource, e - s);
            float ns = wrapModulo(s + delta, looping);

            loop.putFloat("start", ns);
            loop.putFloat("source_end", ns + lenSource);
            loop.putFloat("end", ns + lenEnd);
        }
    }

    private static ListType sortedUniqueKeyList(List<MapType> keys)
    {
        keys.sort((a, b) -> Float.compare(num(a, "tick", 0F), num(b, "tick", 0F)));

        ListType out = new ListType();
        float last = Float.NaN;

        for (MapType key : keys)
        {
            float t = num(key, "tick", 0F);

            if (!Float.isNaN(last) && Float.compare(last, t) == 0)
            {
                continue;
            }

            out.add(key);
            last = t;
        }

        return out;
    }

    private static boolean hasKeyNearTick(List<MapType> keys, float tick)
    {
        for (MapType key : keys)
        {
            if (Math.abs(num(key, "tick", 0F) - tick) < 1E-5F)
            {
                return true;
            }
        }

        return false;
    }

    private static float valueOfKey(MapType key)
    {
        return num(key, "value", 0F);
    }

    private static boolean numericKeyValue(MapType key)
    {
        BaseType value = key == null ? null : key.get("value");

        return value == null || value.isNumeric();
    }

    private static MapType syntheticKeyLike(MapType template, float tick, float value)
    {
        MapType key = (MapType) template.copy();

        key.putFloat("tick", tick);

        BaseType existing = key.get("value");

        /* Never coerce a non-numeric key value (pose/string/etc.) into a Double. */
        if (existing == null || existing.isNumeric())
        {
            key.putDouble("value", (double) value);
        }

        return key;
    }

    private static mchorse.bbs_mod.utils.keyframes.KeyframeChannel numericChannelOrNull(MapType channelMap)
    {
        String type = channelMap.getString("type", "");

        mchorse.bbs_mod.utils.keyframes.factories.IKeyframeFactory<?> factory =
            type.isEmpty() ? mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE
                : mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.FACTORIES.get(type);

        if (factory != mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE
            && factory != mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.FLOAT)
        {
            return null;
        }

        mchorse.bbs_mod.utils.keyframes.KeyframeChannel ch =
            new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("phase_probe", factory);

        if (!type.isEmpty())
        {
            ch.fromData(channelMap);
        }
        else if (channelMap.has("keyframes", BaseType.TYPE_LIST))
        {
            /* Plain numeric test maps without serialized channel type: populate directly, no log errors. */
            for (BaseType item : channelMap.getList("keyframes"))
            {
                if (item.isMap())
                {
                    MapType k = item.asMap();
                    ch.insert(k.getFloat("tick", 0F), k.getDouble("value", 0D));
                }
            }
        }

        return ch.getKeyframes().isEmpty() ? null : ch;
    }

    private static float evalSourceCurve(mchorse.bbs_mod.utils.keyframes.KeyframeChannel ch, List<MapType> orig, float sourceTick)
    {
        if (ch != null)
        {
            Object v = ch.interpolate(sourceTick);

            if (v instanceof Number n)
            {
                return n.floatValue();
            }
        }

        /* Linear fallback over numeric key map values (used for plain test maps without channel type). */
        if (orig.isEmpty())
        {
            return 0F;
        }

        float t = sourceTick;
        float firstT = num(orig.get(0), "tick", 0F);

        if (t <= firstT)
        {
            return valueOfKey(orig.get(0));
        }

        for (int i = 0; i < orig.size() - 1; i++)
        {
            MapType a = orig.get(i);
            MapType b = orig.get(i + 1);
            float ta = num(a, "tick", 0F), tb = num(b, "tick", 0F);

            if (t >= ta && t <= tb)
            {
                if (tb - ta < 1E-6F)
                {
                    return valueOfKey(b);
                }

                float f = (t - ta) / (tb - ta);

                return valueOfKey(a) + (valueOfKey(b) - valueOfKey(a)) * f;
            }
        }

        return valueOfKey(orig.get(orig.size() - 1));
    }

    public static void shiftReplayTimeMap(MapType replayMap, float delta)
    {
        if (replayMap == null || delta == 0F)
        {
            return;
        }

        /* Looping replays evaluate ticks modulo the loop length; their keys stay in the loop
         * domain, just like prepareReplays. */
        if (replayMap.getInt("looping", 0) > 0)
        {
            return;
        }

        if (replayMap.has("keyframes", BaseType.TYPE_MAP))
        {
            for (Map.Entry<String, BaseType> entry : replayMap.getMap("keyframes"))
            {
                if (entry.getValue() != null && entry.getValue().isMap())
                {
                    shiftChannelMapTime(entry.getValue().asMap(), delta);
                }
            }
        }

        for (MapType channel : propertyChannelMaps(replayMap))
        {
            shiftChannelMapTime(channel, delta);
        }

        if (replayMap.has("actions", BaseType.TYPE_LIST))
        {
            for (BaseType actionType : replayMap.getList("actions"))
            {
                if (!actionType.isMap())
                {
                    continue;
                }

                MapType action = actionType.asMap();
                long shifted = Math.round(num(action, "tick", 0F) + delta);

                action.putInt("tick", (int) Math.max(0L, Math.min(Integer.MAX_VALUE, shifted)));
            }
        }
    }

    private static void shiftChannelMapTime(MapType channelMap, float delta)
    {
        if (channelMap.has("keyframes", BaseType.TYPE_LIST))
        {
            for (BaseType keyType : channelMap.getList("keyframes"))
            {
                if (keyType.isMap())
                {
                    MapType key = keyType.asMap();

                    key.putFloat("tick", num(key, "tick", 0F) + delta);
                }
            }
        }

        if (channelMap.has("loops", BaseType.TYPE_LIST))
        {
            for (BaseType loopType : channelMap.getList("loops"))
            {
                if (!loopType.isMap())
                {
                    continue;
                }

                MapType loop = loopType.asMap();

                loop.putFloat("start", num(loop, "start", 0F) + delta);
                loop.putFloat("source_end", num(loop, "source_end", 0F) + delta);
                loop.putFloat("end", num(loop, "end", 0F) + delta);
            }
        }
    }

    /** All serialized KeyframeChannel maps of a replay's property tracks (modern "tracks" and legacy map forms). */
    public static List<MapType> propertyChannelMaps(MapType replay)
    {
        List<MapType> out = new ArrayList<>();

        if (replay == null || !replay.has("properties", BaseType.TYPE_MAP))
        {
            return out;
        }

        MapType props = replay.getMap("properties");

        if (props.has("tracks", BaseType.TYPE_LIST))
        {
            for (BaseType item : props.getList("tracks"))
            {
                if (item.isMap() && item.asMap().has("channel", BaseType.TYPE_MAP))
                {
                    out.add(item.asMap().getMap("channel"));
                }
            }
        }
        else
        {
            for (Map.Entry<String, BaseType> entry : props)
            {
                if (!"tracks".equals(entry.getKey()) && entry.getValue() != null && entry.getValue().isMap()
                    && entry.getValue().asMap().has("keyframes", BaseType.TYPE_LIST))
                {
                    out.add(entry.getValue().asMap());
                }
            }
        }

        return out;
    }

    /**
     * Earliest tick across bundled keyframes, property tracks and action clips (0 when none).
     * Fallback package time origin for payloads saved before {@code time_origin}.
     */
    public static float packageTimeOrigin(ListType replays)
    {
        float min = Float.MAX_VALUE;

        if (replays != null)
        {
            for (BaseType item : replays)
            {
                if (!item.isMap())
                {
                    continue;
                }

                float[] bounds = {Float.MAX_VALUE, -Float.MAX_VALUE};

                collectReplayTickBounds(item.asMap(), bounds);

                min = Math.min(min, bounds[0]);
            }
        }

        return min == Float.MAX_VALUE ? 0F : min;
    }

    /** Latest key/action tick of one replay map (film-relative ticks as stored), or 0 when keyless. */
    public static float packageMaxTick(MapType replay)
    {
        if (replay == null)
        {
            return 0F;
        }

        float[] bounds = {Float.MAX_VALUE, -Float.MAX_VALUE};

        collectReplayTickBounds(replay, bounds);

        return bounds[1] == -Float.MAX_VALUE ? 0F : bounds[1];
    }

    private static void collectReplayTickBounds(MapType replay, float[] bounds)
    {
        if (replay.has("keyframes", BaseType.TYPE_MAP))
        {
            for (Map.Entry<String, BaseType> entry : replay.getMap("keyframes"))
            {
                if (entry.getValue() != null && entry.getValue().isMap())
                {
                    collectChannelTickBounds(entry.getValue().asMap(), bounds);
                }
            }
        }

        for (MapType channel : propertyChannelMaps(replay))
        {
            collectChannelTickBounds(channel, bounds);
        }

        if (replay.has("actions", BaseType.TYPE_LIST))
        {
            for (BaseType actionType : replay.getList("actions"))
            {
                if (actionType.isMap())
                {
                    float start = num(actionType.asMap(), "tick", 0F);

                    bounds[0] = Math.min(bounds[0], start);
                    bounds[1] = Math.max(bounds[1], start);
                }
            }
        }
    }

    private static void collectChannelTickBounds(MapType channel, float[] bounds)
    {
        if (!channel.has("keyframes", BaseType.TYPE_LIST))
        {
            return;
        }

        for (BaseType keyType : channel.getList("keyframes"))
        {
            if (keyType.isMap())
            {
                float tick = num(keyType.asMap(), "tick", 0F);

                bounds[0] = Math.min(bounds[0], tick);
                bounds[1] = Math.max(bounds[1], tick);
            }
        }
    }

    private static float num(MapType map, String key, float fallback)
    {
        BaseType value = map.get(key);

        return value != null && value.isNumeric() ? value.asNumeric().floatValue() : fallback;
    }

    /** Live Replay time shift (via BBS Replay.shift) that also moves KeyframeLoop intervals to match. */
    public static void shiftReplayTimeWithLoops(Replay replay, float delta)
    {
        if (replay == null || delta == 0F)
        {
            return;
        }

        replay.preNotify(IValueListener.FLAG_UNMERGEABLE);

        try
        {
            int looping = replay.looping.get();

            if (looping > 0)
            {
                /* Looping replays evaluate keys modulo the loop length; a raw Replay.shift moves
                 * keys outside [0, L) so the character freezes. Shift phase-preservingly instead. */
                String id = replay.getId();
                MapType data = (MapType) replay.toData().copy();

                shiftLoopingReplayTimeMap(data, delta, looping);
                data.putString("id", id);
                replay.fromData(data);
                replay.setId(id);

                return;
            }

            replay.shift(delta);

            /* BBS Replay.shift moves keys (including property tracks) but not KeyframeLoop blocks;
             * shift loops on both position channels and property tracks so repetitions stay aligned. */
            java.util.List<KeyframeChannel<?>> channels = new ArrayList<>(replay.keyframes.getChannels());

            if (replay.properties != null && replay.properties.tracks != null)
            {
                for (KeyframeChannel<?> channel : replay.properties.tracks.values())
                {
                    if (channel != null && !channels.contains(channel))
                    {
                        channels.add(channel);
                    }
                }
            }

            for (KeyframeChannel<?> channel : channels)
            {
                List<mchorse.bbs_mod.utils.keyframes.KeyframeLoop> loops =
                    new ArrayList<>(channel.getLoops());

                for (mchorse.bbs_mod.utils.keyframes.KeyframeLoop loop : loops)
                {
                    channel.removeLoop(loop.id());
                    channel.putLoop(loop.move(delta));
                }
            }
        }
        finally
        {
            replay.postNotify(IValueListener.FLAG_UNMERGEABLE);
        }
    }

    /** Adds a delta to every spatial keyframe of a replay (pure translation). */
    public static void shiftReplay(Replay replay, double dx, double dy, double dz)
    {
        if (dx == 0D && dy == 0D && dz == 0D)
        {
            return;
        }

        shiftChannel(replay.keyframes.x, dx);
        shiftChannel(replay.keyframes.y, dy);
        shiftChannel(replay.keyframes.z, dz);
        replay.actions.shift(dx, dy, dz);
    }

    private static void shiftChannel(KeyframeChannel<Double> channel, double delta)
    {
        if (delta == 0D)
        {
            return;
        }

        for (Keyframe<Double> keyframe : channel.getKeyframes())
        {
            keyframe.setValue(keyframe.getValue() + delta);
        }
    }
}
