package com.movablecamera.preset;

import com.movablecamera.clip.AnchorSegment;
import com.movablecamera.clip.MovableCameraClip;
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
        Vec3 root = characterRooted ? replayOrigin(baseBound) : anchorPosition(clip);
        ListType replayList = new ListType();

        for (Replay replay : replays)
        {
            MapType copy = (MapType) replay.toData().copy();

            shiftReplayMap(copy, -root.x, -root.y, -root.z);
            replayList.add(copy);
        }

        MapType clipData = (MapType) captureMap(clip, factory).copy();

        if (characterRooted)
        {
            clipData.putString("anchor_entity", "");
            clipData.putInt("anchor_slot", referenceSlot);
        }
        else
        {
            zeroAnchorPosition(clipData);
            clipData.putInt("anchor_mode", MovableCameraClip.ANCHOR_WORLD);
            clipData.putString("anchor_entity", "");
            clipData.putInt("anchor_slot", 0);
        }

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
                boolean entityBound = source.mode.get() == MovableCameraClip.ANCHOR_ENTITY
                    && source.entity.get() != null && !source.entity.get().isEmpty();

                target.putString("entity", "");

                if (entityBound)
                {
                    Replay replay = film.replays.getById(source.entity.get());
                    int slot = replay == null ? -1 : replays.indexOf(replay);

                    if (slot < 0)
                    {
                        throw new IllegalStateException("A binding switch references a character replay that is not bundled.");
                    }

                    target.putInt("mode", MovableCameraClip.ANCHOR_ENTITY);
                    target.putInt("slot", slot);
                }
                else
                {
                    target.putInt("mode", MovableCameraClip.ANCHOR_WORLD);
                    target.putInt("slot", 0);
                    translatePosition(target, "pos", -root.x, -root.y, -root.z);
                }
            }
        }

        clipData.putInt("tick", 0);
        clipData.putInt("layer", 0);

        MapType cameraEntry = new MapType();

        cameraEntry.put("clip", clipData);
        cameraEntry.putInt("bind", referenceSlot);

        ListType cameraList = new ListType();

        cameraList.add(cameraEntry);

        MapType payload = new MapType();

        payload.put("replays", replayList);
        payload.put("cameras", cameraList);
        payload.putString("reference", characterRooted ? REFERENCE_CHARACTER : REFERENCE_WORLD);
        payload.putFloat("time_origin", clip.tick.get());

        return payload;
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

    public static ApplyResult apply(MapType payload, Film film, Vec3 placement, int tick, String entityId)
    {
        return apply(defaultFactory(), payload, film, placement, tick, entityId);
    }

    public static ApplyResult apply(IFactory<Clip, ClipFactoryData> factory, MapType payload, Film film, Vec3 placement, int tick, String entityId)
    {
        if (payload == null || film == null)
        {
            throw new IllegalArgumentException("Missing preset payload or target film.");
        }

        Vec3 safePlacement = placement == null ? new Vec3(0D, 0D, 0D) : placement;

        validatePayload(payload);

        if (!payload.has("replays", BaseType.TYPE_LIST)
            && payload.getMap("camera").getInt("anchor_mode", MovableCameraClip.ANCHOR_WORLD) == MovableCameraClip.ANCHOR_ENTITY
            && (entityId == null || entityId.isEmpty()))
        {
            throw new IllegalStateException("This legacy preset references a character but does not bundle it; pick a target replay in the current film.");
        }

        /* Preflight-deserialize every camera layer before touching the film so an unreadable layer
         * rejects the whole apply instead of leaving half-created characters or cameras behind. */
        preflightClips(factory, payload, safePlacement);

        final Vec3 targetPlacement = safePlacement;
        ApplyResult result = new ApplyResult();

        film.preNotify(IValueListener.FLAG_UNMERGEABLE);

        try
        {
            if (payload.has("replays", BaseType.TYPE_LIST))
            {
                applyScene(factory, payload, film, targetPlacement, tick, result);
            }
            else
            {
                applyCamera(factory, payload, film, targetPlacement, tick, entityId, result);
            }
        }
        finally
        {
            film.postNotify(IValueListener.FLAG_UNMERGEABLE);
        }

        return result;
    }

    /** Shape, binding-slot and reference validation that mutates nothing. */
    public static void validatePayload(MapType payload)
    {
        if (payload == null)
        {
            throw new IllegalArgumentException("Empty preset payload.");
        }

        boolean scene = payload.has("replays", BaseType.TYPE_LIST) && payload.has("cameras", BaseType.TYPE_LIST);

        if (scene)
        {
            validateScene(payload);
        }
        else if (payload.has("camera", BaseType.TYPE_MAP))
        {
            /* Shape verified by has("camera", MAP); createClip enforces the movable camera type. */
        }
        else
        {
            throw new IllegalArgumentException("Unknown preset payload.");
        }
    }

    private static void preflightClips(IFactory<Clip, ClipFactoryData> factory, MapType payload, Vec3 placement)
    {
        if (!payload.has("replays", BaseType.TYPE_LIST))
        {
            createClip(factory, prepareCameraMap(payload.getMap("camera"), placement, "preflight"));

            return;
        }

        List<String> dummyIds = new ArrayList<>();
        int replayCount = payload.getList("replays").size();

        for (int i = 0; i < replayCount; i++)
        {
            dummyIds.add("preflight_slot");
        }

        for (BaseType type : payload.getList("cameras"))
        {
            MapType entry = type.asMap();

            createClip(factory, prepareSceneCameraMap(entry.getMap("clip"), entry.getInt("bind", -1), dummyIds, placement));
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

    private static void applyCamera(IFactory<Clip, ClipFactoryData> factory, MapType payload, Film film, Vec3 placement, int tick, String entityId, ApplyResult result)
    {
        result.cameras.add(applyCameraTo(factory, payload.getMap("camera"), film.camera, placement, tick, entityId));
    }

    public static MovableCameraClip applyCameraTo(IFactory<Clip, ClipFactoryData> factory, MapType cameraMap, Clips target, Vec3 placement, int tick, String entityId)
    {
        if (cameraMap == null || target == null)
        {
            throw new IllegalArgumentException("Missing camera map or target clip container.");
        }

        Vec3 safePlacement = placement == null ? new Vec3(0D, 0D, 0D) : placement;
        MapType map = prepareCameraMap(cameraMap, safePlacement, entityId);
        MovableCameraClip clip = createClip(factory, map);

        addClip(target, clip, tick);

        return clip;
    }

    private static MapType prepareCameraMap(MapType cameraMap, Vec3 placement, String entityId)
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
            map.putString("anchor_entity", entityId == null ? "" : entityId);
            map.putInt("anchor_slot", 0);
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

            if (timeShift != 0F)
            {
                shiftReplayTimeMap(data, timeShift);
            }

            data.putString("category", Replay.normalizeCategory(data.getString("category", "")));
            out.add(data);
        }

        return out;
    }

    private static void applyScene(IFactory<Clip, ClipFactoryData> factory, MapType payload, Film film, Vec3 placement, int tick, ApplyResult result)
    {
        ListType cameraList = payload.getList("cameras");
        List<String> createdIds = new ArrayList<>();

        for (MapType data : prepareReplays(payload, placement, tick))
        {
            Replay replay = film.replays.addReplay();

            replay.fromData(data);

            String category = replay.category.get();

            if (category != null && !category.isEmpty())
            {
                film.replayCategories.ensure(category);
            }

            createdIds.add(replay.getId());
            result.replays.add(replay);
        }

        for (BaseType type : cameraList)
        {
            MapType entry = type.asMap();
            int cameraTick = Math.max(0, tick + entry.getInt("offset_tick", 0));
            MovableCameraClip clip = applySceneCameraTo(factory, entry.getMap("clip"), entry.getInt("bind", -1), createdIds, film.camera, placement, cameraTick);

            result.cameras.add(clip);
        }
    }

    public static MovableCameraClip applySceneCameraTo(IFactory<Clip, ClipFactoryData> factory, MapType clipMap, int bind, List<String> createdIds, Clips target, Vec3 placement, int tick)
    {
        if (clipMap == null || target == null)
        {
            throw new IllegalArgumentException("Missing scene camera map or target clip container.");
        }

        MapType prepared = prepareSceneCameraMap(clipMap, bind, createdIds, placement == null ? new Vec3(0D, 0D, 0D) : placement);
        MovableCameraClip clip = createClip(factory, prepared);

        addClip(target, clip, tick);

        return clip;
    }

    public static MapType prepareSceneCameraMap(MapType clipMap, int bind, List<String> createdIds, Vec3 placement)
    {
        Vec3 safePlacement = placement == null ? new Vec3(0D, 0D, 0D) : placement;
        MapType map = (MapType) clipMap.copy();
        boolean characterBound = map.getInt("anchor_mode", MovableCameraClip.ANCHOR_WORLD) == MovableCameraClip.ANCHOR_ENTITY;

        map.putBool("enabled", true);

        if (characterBound)
        {
            String id = bind >= 0 && createdIds != null && bind < createdIds.size() ? createdIds.get(bind) : null;

            map.putString("anchor_entity", id == null ? "" : id);
            map.putInt("anchor_slot", id == null ? 0 : bind);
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

                if (segment.getInt("mode", MovableCameraClip.ANCHOR_ENTITY) == MovableCameraClip.ANCHOR_ENTITY)
                {
                    int slot = segment.getInt("slot", -1);
                    String id = slot >= 0 && createdIds != null && slot < createdIds.size() ? createdIds.get(slot) : null;

                    segment.putString("entity", id == null ? "" : id);
                }
                else
                {
                    translatePosition(segment, "pos", safePlacement.x, safePlacement.y, safePlacement.z);
                }
            }
        }

        return map;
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
    public static void shiftReplayTimeMap(MapType replayMap, float delta)
    {
        if (replayMap == null || delta == 0F)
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
                    && entry.getValue().asMap().has("keyframes", BaseType.TYPE_MAP))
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
            replay.shift(delta);

            for (KeyframeChannel<?> channel : replay.keyframes.getChannels())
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
