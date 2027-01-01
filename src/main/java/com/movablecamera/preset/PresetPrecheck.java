package com.movablecamera.preset;

import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;

import java.util.TreeSet;

/**
 * Zero-IO, pure-data precheck of a stored preset for immediate UI feedback before applying.
 *
 * <p>Distinguishes the two cases {@link PresetEntry#needsEntity()} lumps together: a legacy
 * camera-only preset whose character was never bundled (solvable by picking a target replay in
 * the current film) versus a scene preset with out-of-range {@code bind}/{@code slot} indices
 * (not solvable by a target replay; needs slot repair).</p>
 */
public final class PresetPrecheck
{
    private static final String[] CAMERA_CHANNELS = {"x", "y", "z", "yaw", "pitch", "roll", "fov", "distance"};

    public static final class Result
    {
        public boolean structureError;
        /** Valid shape but contains no cameras and no characters. */
        public boolean emptyPreset;
        public boolean legacyNeedsEntity;
        public boolean invalidSlotBinding;
        public boolean additiveCamera;
        public boolean staticCamera;
        /** Locally keyed camera is constant but may move because of a character binding or switches. */
        public boolean characterDrivenMotion;
        public int cameraCount;
        public int characterCount;
        public int cameraKeyframes;
        public int replayKeyframes;
        public int durationTicks;

        public boolean blockingWithoutFilmTarget()
        {
            return this.structureError || this.invalidSlotBinding || (this.cameraCount == 0 && this.characterCount == 0);
        }
    }

    private PresetPrecheck()
    {}

    public static Result check(PresetEntry entry)
    {
        Result result = new Result();

        if (entry == null || entry.payload == null)
        {
            result.structureError = true;

            return result;
        }

        MapType payload = entry.payload;
        PresetStructure.Shape shape;

        try
        {
            shape = PresetStructure.validate(entry.kind, payload);
        }
        catch (IllegalArgumentException e)
        {
            result.structureError = true;

            return result;
        }

        if (shape == PresetStructure.Shape.SINGLE_CAMERA)
        {

            MapType camera = payload.getMap("camera");

            result.cameraCount = 1;
            result.legacyNeedsEntity = camera.getInt("anchor_mode", 0) == 1;
            result.additiveCamera = camera.getBool("additive", false);
            result.staticCamera = isStaticCamera(camera);

            if (result.staticCamera && cameraCanMove(camera))
            {
                result.staticCamera = false;
                result.characterDrivenMotion = false;
            }
            result.durationTicks = entry.duration();

            for (String channel : CAMERA_CHANNELS)
            {
                result.cameraKeyframes += channelKeyframes(camera, channel);
            }

            return result;
        }

        ListType replays = payload.getList("replays");
        ListType cameras = payload.getList("cameras");

        result.characterCount = replays.size();

        for (int i = 0; i < replays.size(); i++)
        {
            BaseType item = replays.get(i);

            if (!item.isMap())
            {
                result.structureError = true;
                continue;
            }

            result.replayKeyframes += replayKeyframes(item.asMap());
        }

        for (BaseType type : cameras)
        {
            if (!type.isMap() || !type.asMap().has("clip", BaseType.TYPE_MAP))
            {
                result.structureError = true;
                continue;
            }

            MapType entryMap = type.asMap();
            MapType clip = entryMap.getMap("clip");
            int bind = entryMap.getInt("bind", -1);

            result.cameraCount += 1;
            result.additiveCamera = result.additiveCamera || clip.getBool("additive", false);

            if (clip.getInt("anchor_mode", 0) == 1 && (bind < 0 || bind >= replays.size()))
            {
                result.invalidSlotBinding = true;
            }

            if (clip.has("segments", BaseType.TYPE_LIST))
            {
                for (BaseType segType : clip.getList("segments"))
                {
                    if (!segType.isMap())
                    {
                        continue;
                    }

                    MapType segment = segType.asMap();

                    if (segment.getInt("mode", 1) == 1)
                    {
                        int slot = segment.getInt("slot", -1);

                        if (slot < 0 || slot >= replays.size())
                        {
                            result.invalidSlotBinding = true;
                        }
                    }
                }
            }

            for (String channel : CAMERA_CHANNELS)
            {
                result.cameraKeyframes += channelKeyframes(clip, channel);
            }
        }

        result.staticCamera = result.cameraCount > 0 && allCamerasStatic(cameras);
        /* Imported presets freeze character references into fixed world anchors, so a character
         * binding never makes an otherwise static camera move during playback. */
        result.characterDrivenMotion = false;
        result.emptyPreset = !result.structureError && result.cameraCount == 0 && result.characterCount == 0;
        result.durationTicks = entry.duration();

        return result;
    }

    /**
     * Whether a locally static camera can still move in the world: an entity reference follows a
     * moving character, a binding switch changes the reference pose, and additive mode composes
     * with lower layers. Such presets must not claim "the camera will not move".
     */
    private static boolean cameraCanMove(MapType clip)
    {
        if (clip == null)
        {
            return false;
        }

        /* Character bindings are frozen at import, so only binding switches (which change the
         * fixed world anchor at their start tick) and additive composition can move a locally
         * static camera. */
        if (clip.has("segments", BaseType.TYPE_LIST) && clip.getList("segments").size() > 0)
        {
            return true;
        }

        return clip.getBool("additive", false);
    }

    private static boolean allCamerasLocallyStaticButDriven(ListType cameras)
    {
        boolean any = false;

        for (BaseType type : cameras)
        {
            if (type.isMap() && type.asMap().has("clip", BaseType.TYPE_MAP))
            {
                MapType clip = type.asMap().getMap("clip");
                any = true;

                if (!isStaticCamera(clip) || !cameraCanMove(clip))
                {
                    return false;
                }
            }
        }

        return any;
    }

    private static boolean allCamerasStatic(ListType cameras)
    {
        boolean any = false;

        for (BaseType type : cameras)
        {
            if (type.isMap() && type.asMap().has("clip", BaseType.TYPE_MAP))
            {
                any = true;
                MapType clip = type.asMap().getMap("clip");

                if (!isStaticCamera(clip) || cameraCanMove(clip))
                {
                    return false;
                }
            }
        }

        return any;
    }

    /**
     * True when no camera channel changes value across its keys or distinct ticks never exceed one.
     * Such a preset can only produce a fixed camera, never motion.
     */
    public static boolean isStaticCamera(MapType clip)
    {
        if (clip == null)
        {
            return true;
        }

        TreeSet<Float> ticks = new TreeSet<>();
        double largestRange = 0D;

        for (String channel : CAMERA_CHANNELS)
        {
            MapType ch = clip.has(channel, BaseType.TYPE_MAP) ? clip.getMap(channel) : null;

            if (ch == null || !ch.has("keyframes", BaseType.TYPE_LIST))
            {
                continue;
            }

            double min = Double.MAX_VALUE;
            double max = -Double.MAX_VALUE;
            ListType keys = ch.getList("keyframes");

            for (BaseType keyType : keys)
            {
                if (!keyType.isMap())
                {
                    continue;
                }

                MapType key = keyType.asMap();
                BaseType tick = key.get("tick");
                BaseType value = key.get("value");

                if (tick != null && tick.isNumeric())
                {
                    ticks.add(tick.asNumeric().floatValue());
                }

                if (value != null && value.isNumeric())
                {
                    double v = value.asNumeric().doubleValue();

                    min = Math.min(min, v);
                    max = Math.max(max, v);
                }
            }

            if (min <= max)
            {
                largestRange = Math.max(largestRange, max - min);
            }
        }

        if (ticks.size() <= 1)
        {
            return true;
        }

        return largestRange < 1E-4D;
    }

    public static int replayKeyframes(MapType replay)
    {
        if (replay == null)
        {
            return 0;
        }

        int count = 0;

        if (replay.has("keyframes", BaseType.TYPE_MAP))
        {
            MapType keyframes = replay.getMap("keyframes");

            for (java.util.Map.Entry<String, BaseType> entry : keyframes)
            {
                count += channelKeyframes(entry.getValue());
            }
        }

        for (MapType channel : ScenePresets.propertyChannelMaps(replay))
        {
            count += channelKeyframes(channel);
        }

        return count;
    }

    private static int channelKeyframes(MapType owner, String name)
    {
        return owner.has(name, BaseType.TYPE_MAP) ? channelKeyframes(owner.getMap(name)) : 0;
    }

    private static int channelKeyframes(BaseType type)
    {
        if (type == null || !type.isMap())
        {
            return 0;
        }

        ListType keys = type.asMap().getList("keyframes", null);

        return keys == null ? 0 : keys.size();
    }
}
