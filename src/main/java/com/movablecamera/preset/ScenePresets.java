package com.movablecamera.preset;

import com.movablecamera.clip.AnchorSegment;
import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.Vec3;
import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.camera.data.Point;
import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.utils.keyframes.Keyframe;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;

import java.util.ArrayList;
import java.util.List;

/**
 * Capture and apply logic turning live film objects into relative-coordinate preset payloads and
 * back.
 *
 * <h2>What a preset is</h2>
 * A preset is a self-contained, placement-independent package:
 * <ul>
 *   <li><b>Camera preset</b> ({@code kind = camera}): one movable camera layer anchored in the
 *       world frame. It never references a character.</li>
 *   <li><b>Character-camera preset</b> ({@code kind = scene}): zero or more character replays plus
 *       zero or more movable camera layers. A camera layer that references a character
 *       ({@code anchor_mode = 1}) always lives in this package <b>together with the character it
 *       references</b>; the binding is stored as a slot index ({@code bind}), never as a replay id
 *       from the source save. A scene with no cameras is a pure character preset.</li>
 * </ul>
 *
 * <h2>Coordinate contract</h2>
 * Everything in {@code payload} is expressed relative to the <b>preset origin</b>. Applying the
 * preset at a world placement {@code P} adds {@code P} and nothing else:
 * <ul>
 *   <li><b>Origin</b>: for a world-rooted package it is the primary camera's anchor position (or,
 *       for a character-only preset, the first character's position at tick 0); for a
 *       character-rooted package it is the referenced character's position at tick 0. Character
 *       keys are stored as {@code key - origin}; world camera anchors are stored at
 *       {@code (0, 0, 0)} with their rotation kept.</li>
 *   <li><b>Character-bound camera layers</b> keep their entity-frame offset and local keys
 *       untouched — those numbers are already relative to the bundled character.</li>
 *   <li>Capture and apply are pure translations of whole channel curves. A constant added to every
 *       key of a channel commutes with every keyframe interpolation, so relative curves are
 *       preserved exactly, and camera angles are never recomputed (bit-identical across saves).</li>
 * </ul>
 */
public final class ScenePresets
{
    public static final String REFERENCE_WORLD = "world";
    /** v2: the package origin is the bundled character that the primary camera references. */
    public static final String REFERENCE_CHARACTER = "character";
    /** v1 legacy strings, still understood on load. */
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

    /**
     * Captures a world-anchored movable camera layer as a camera-only payload. Schedule switches
     * are allowed only if every one of them is world-anchored too; their world poses are stored
     * relative to the layer's origin (the base anchor position).
     *
     * @throws IllegalStateException when the layer (or any of its switches) references a character
     *                               — such a layer must be bundled with its characters via
     *                               {@link #captureScene}
     */
    public static MapType captureCamera(MovableCameraClip clip)
    {
        if (clip.anchorMode.get() != MovableCameraClip.ANCHOR_WORLD || clip.referencesCharacter())
        {
            throw new IllegalStateException("A character-referenced camera layer must be saved together with its characters (use a character-camera preset).");
        }

        MapType data = BBSMod.getFactoryCameraClips().toData(clip);
        MapType map = (MapType) data.copy();

        /* The base anchor position becomes the preset origin; rotation (the pivot orientation) and
         * the local keys stay untouched. */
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

    /**
     * Bundles a movable camera layer with the chosen character replays into one
     * character-camera preset payload. Every character referenced by the layer's base binding or
     * by any schedule switch is included automatically and its binding is stored as a slot index
     * (the base one in {@code bind}, switch ones in each segment's {@code slot}).
     *
     * @throws IllegalStateException when the layer references a character that does not exist in
     *                               {@code film}
     */
    public static MapType captureScene(Film film, MovableCameraClip clip, List<Replay> chosen)
    {
        List<Replay> replays = dedupe(chosen);

        /* Every character referenced anywhere in the binding schedule (base + switches). */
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

        /* Characters the layer depends on are added at the front so they always travel along. */
        for (int i = referenced.size() - 1; i >= 0; i--)
        {
            Replay replay = referenced.get(i);

            if (!replays.contains(replay))
            {
                replays.add(0, replay);
            }
        }

        Replay baseBound = null;

        if (clip.anchorMode.get() == MovableCameraClip.ANCHOR_ENTITY)
        {
            String id = clip.anchorEntity.get();

            if (id != null && !id.isEmpty())
            {
                baseBound = film.replays.getById(id);
            }
        }

        int referenceSlot = baseBound == null ? -1 : replays.indexOf(baseBound);
        boolean characterRooted = referenceSlot >= 0;

        /* Origin: the base binding's character start position, or the camera anchor's position. */
        Vec3 root = characterRooted ? replayOrigin(baseBound) : anchorPosition(clip);

        ListType replayList = new ListType();

        for (Replay replay : replays)
        {
            Replay copy = new Replay("");

            copy.fromData(replay.toData());
            shiftReplay(copy, -root.x, -root.y, -root.z);
            replayList.add(copy.toData());
        }

        MapType clipData = BBSMod.getFactoryCameraClips().toData(clip);

        if (characterRooted)
        {
            /* Relative to the character already: keep offset and local keys as they are, drop the
             * save-local replay id and remember only the slot. */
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

        /* Binding switches: character-bound ones drop the save-local replay id and keep only their
         * bundled slot (their offset is already relative to that character); world-anchored ones
         * are stored relative to the preset origin. */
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

    /** Adds deltas to an {@code {"x","y","z"}} map stored under {@code key} in {@code holder}. */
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

    /**
     * Captures chosen replays without any camera as a pure character preset (a scene payload with
     * an empty camera list). The origin is the first character's position at tick 0.
     */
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
            Replay copy = new Replay("");

            copy.fromData(replay.toData());
            shiftReplay(copy, -root.x, -root.y, -root.z);
            replayList.add(copy.toData());
        }

        MapType payload = new MapType();

        payload.put("replays", replayList);
        payload.put("cameras", new ListType());
        payload.putString("reference", REFERENCE_WORLD);

        return payload;
    }

    /* ------------------------------------------------------------ apply */

    /**
     * Applies a payload to a film at a world placement. The whole operation is one batched edit on
     * the film; payload shape is validated before any change is made.
     *
     * @param entityId only for v1 legacy camera presets that reference a character without bundling
     *                 it: the stable id of the replay in {@code film} to ride. Ignored otherwise.
     */
    public static ApplyResult apply(MapType payload, Film film, Vec3 placement, int tick, String entityId)
    {
        if (payload == null)
        {
            throw new IllegalArgumentException("Empty preset payload.");
        }

        ApplyResult result = new ApplyResult();
        boolean scene = payload.has("replays", BaseType.TYPE_LIST) && payload.has("cameras", BaseType.TYPE_LIST);

        /* Validate before entering the batched edit, so a rejected apply never leaves the film
         * inside an unbalanced preNotify/postNotify pair. */
        if (scene)
        {
            validateScene(payload);
        }
        else if (payload.has("camera", BaseType.TYPE_MAP))
        {
            MapType camera = payload.getMap("camera");

            if (camera.getInt("anchor_mode", MovableCameraClip.ANCHOR_WORLD) == MovableCameraClip.ANCHOR_ENTITY
                && (entityId == null || entityId.isEmpty()))
            {
                throw new IllegalStateException("This legacy preset references a character but does not bundle it; pick a target replay in the current film.");
            }
        }
        else
        {
            throw new IllegalArgumentException("Unknown preset payload.");
        }

        /* One batched edit on the film: listeners (replay list, timeline, undo bookkeeping) see a
         * single change instead of one per inserted replay and clip. */
        BaseValue.edit(film, (f) ->
        {
            if (scene)
            {
                applyScene(payload, film, placement, tick, result);
            }
            else
            {
                applyCamera(payload, film, placement, tick, entityId, result);
            }
        });

        return result;
    }

    private static void validateScene(MapType payload)
    {
        int replayCount = payload.getList("replays").size();
        ListType cameras = payload.getList("cameras");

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

            /* A character-referenced layer must point at a bundled character slot. World-anchored
             * layers ignore "bind" entirely (it is always -1 in payloads we write). */
            if (characterBound && (bind < 0 || bind >= replayCount))
            {
                throw new IllegalArgumentException("A character-referenced camera layer does not point at a bundled character (slot " + bind + ").");
            }

            /* Character-referenced binding switches must point at a bundled character too. */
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

    private static void applyCamera(MapType payload, Film film, Vec3 placement, int tick, String entityId, ApplyResult result)
    {
        MapType map = (MapType) payload.getMap("camera").copy();
        MovableCameraClip clip = createClip(map);

        if (clip.anchorMode.get() == MovableCameraClip.ANCHOR_WORLD)
        {
            Point anchor = clip.anchorPos.get();

            clip.anchorPos.set(new Point(anchor.x + placement.x, anchor.y + placement.y, anchor.z + placement.z));

            /* World-anchored switches were stored relative to the same origin: shift them too. */
            for (AnchorSegment segment : clip.segments.all())
            {
                if (segment.mode.get() == MovableCameraClip.ANCHOR_WORLD)
                {
                    Point p = segment.pos.get();

                    segment.pos.set(new Point(p.x + placement.x, p.y + placement.y, p.z + placement.z));
                }
            }
        }
        else
        {
            /* Legacy camera-only preset (schema 1): its character was not bundled. */
            clip.anchorEntity.set(entityId);
            clip.anchorSlot.set(0);
        }

        addClip(film, clip, tick);
        result.cameras.add(clip);
    }

    private static void applyScene(MapType payload, Film film, Vec3 placement, int tick, ApplyResult result)
    {
        ListType replayList = payload.getList("replays");
        ListType cameraList = payload.getList("cameras");
        final List<Replay> created = new ArrayList<>();

        BaseValue.edit(film.replays, (replays) ->
        {
            for (BaseType type : replayList)
            {
                if (!type.isMap())
                {
                    continue;
                }

                Replay replay = new Replay("");

                replay.fromData(type.copy());

                if (!placement.isZero())
                {
                    shiftReplay(replay, placement.x, placement.y, placement.z);
                }

                /* Borrowed from BBS's own replay preset paste: the folder travels inside the
                 * replay's data, so make sure this film knows the folder before listing it. */
                String category = Replay.normalizeCategory(replay.category.get());

                replay.category.set(category);
                replays.add(replay);
                created.add(replay);

                if (!category.isEmpty())
                {
                    film.replayCategories.ensure(category);
                }
            }
        });

        result.replays.addAll(created);

        for (BaseType type : cameraList)
        {
            if (!type.isMap() || !type.asMap().has("clip", BaseType.TYPE_MAP))
            {
                continue;
            }

            MapType entry = type.asMap();
            MapType clipMap = (MapType) entry.getMap("clip").copy();
            MovableCameraClip clip = createClip(clipMap);
            int bind = entry.getInt("bind", -1);
            boolean characterBound = clip.anchorMode.get() == MovableCameraClip.ANCHOR_ENTITY;

            if (characterBound && bind >= 0 && bind < created.size())
            {
                /* Re-bind the layer to the freshly instantiated bundled character. */
                clip.anchorEntity.set(created.get(bind).getId());
                clip.anchorSlot.set(bind);
            }
            else if (!characterBound)
            {
                clip.anchorMode.set(MovableCameraClip.ANCHOR_WORLD);
                clip.anchorSlot.set(0);

                Point anchor = clip.anchorPos.get();

                clip.anchorPos.set(new Point(anchor.x + placement.x, anchor.y + placement.y, anchor.z + placement.z));
            }

            /* Binding switches: character-bound ones rebind to the freshly created character in
             * their slot; world-anchored ones were stored relative to the origin and shift by P. */
            for (AnchorSegment segment : clip.segments.all())
            {
                if (segment.mode.get() == MovableCameraClip.ANCHOR_ENTITY)
                {
                    int slot = segment.slot.get();

                    if (slot >= 0 && slot < created.size())
                    {
                        segment.entity.set(created.get(slot).getId());
                    }
                }
                else
                {
                    Point p = segment.pos.get();

                    segment.pos.set(new Point(p.x + placement.x, p.y + placement.y, p.z + placement.z));
                }
            }

            addClip(film, clip, tick);
            result.cameras.add(clip);
        }
    }

    private static MovableCameraClip createClip(MapType clipMap)
    {
        mchorse.bbs_mod.utils.clips.Clip created = BBSMod.getFactoryCameraClips().fromData(clipMap);

        if (!(created instanceof MovableCameraClip clip))
        {
            throw new IllegalStateException("Preset camera layer has an unexpected type.");
        }

        return clip;
    }

    private static void addClip(Film film, MovableCameraClip clip, int tick)
    {
        clip.tick.set(Math.max(0, tick));
        clip.layer.set(film.camera.findFreeLayer(clip));
        film.camera.addClip(clip);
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

    /** A replay's position at tick 0 — the value used as the origin of character-rooted presets. */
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
