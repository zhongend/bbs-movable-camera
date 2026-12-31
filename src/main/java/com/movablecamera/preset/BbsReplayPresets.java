package com.movablecamera.preset;

import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;

import java.util.ArrayList;
import java.util.List;

/**
 * Bridge to BBS's own replay presets / copy-paste data, so characters can move between BBS and this
 * addon's library without retyping anything.
 *
 * <p>BBS stores a replay preset (replay list context menu → Presets, saved under
 * {@code config/bbs/settings/presets/replays}) and its {@code _CopyReplay} clipboard as
 * {@code {"replays": [replay.toData(), ...]}}. A replay's data is the same shape this addon embeds
 * in scene payloads, so an imported BBS preset becomes a <b>character preset</b> (a scene payload
 * with no cameras): replays are copied as-is and their {@code x/y/z} keyframe values are shifted so
 * the first character's position at tick 0 sits at the preset origin — the same rule as
 * {@link ScenePresets#captureCharacters}. Replay folders ({@code category}) travel inside each
 * replay's data and are restored into the film's folder tree on apply.</p>
 *
 * <p>The conversion works purely on the data tree (no live {@code Replay} object), which keeps it
 * lossless for fields this addon does not know about and testable without bootstrapping Minecraft.
 * Positional action clips inside a replay's {@code actions} are not shifted; BBS's own replay
 * presets rarely carry them and all visual/kinematic data is preserved.</p>
 */
public final class BbsReplayPresets
{
    public static final String TAG = "bbs-replay";

    private BbsReplayPresets()
    {}

    /** True for BBS's replay-preset / clipboard payload: a {@code replays} list without our format marker. */
    public static boolean isBbsReplayPreset(MapType data)
    {
        return data != null
            && !PresetEntry.FORMAT.equals(data.getString("format", ""))
            && data.has("replays", BaseType.TYPE_LIST);
    }

    /**
     * Converts a BBS replay preset payload into a preset entry (character preset, world-rooted,
     * origin at the first replay's tick-0 position, matching {@link ScenePresets#replayOrigin}).
     *
     * @param fallbackName name used when the source file carries none
     */
    public static PresetEntry toCharacterPreset(MapType bbsData, String fallbackName)
    {
        ListType source = bbsData.getList("replays");
        List<MapType> replays = new ArrayList<>();

        for (BaseType type : source)
        {
            if (type.isMap())
            {
                replays.add((MapType) type.copy());
            }
        }

        if (replays.isEmpty())
        {
            throw new IllegalArgumentException("The BBS replay preset contains no replay.");
        }

        /* Sort every channel's keys by tick before computing the origin: BBS replay presets can
         * arrive from external tools or hand-edited JSON with keys out of order. */
        for (MapType replay : replays)
        {
            sortSpatialKeys(replay);
        }

        MapType first = replays.get(0);
        double rx = valueAtTickZero(first, "x");
        double ry = valueAtTickZero(first, "y");
        double rz = valueAtTickZero(first, "z");

        ListType normalized = new ListType();

        for (MapType replay : replays)
        {
            shiftChannel(replay, "x", -rx);
            shiftChannel(replay, "y", -ry);
            shiftChannel(replay, "z", -rz);
            normalized.add(replay);
        }

        MapType payload = new MapType();

        payload.put("replays", normalized);
        payload.put("cameras", new ListType());
        payload.putString("reference", ScenePresets.REFERENCE_WORLD);
        payload.putFloat("time_origin", ScenePresets.packageTimeOrigin(normalized));

        PresetEntry entry = new PresetEntry();

        entry.kind = PresetKind.SCENE;
        entry.payload = payload;
        entry.name = fallbackName == null || fallbackName.trim().isEmpty() ? "BBS Character" : fallbackName.trim();
        entry.tags.add(TAG);
        entry.source = "BBS replay preset";

        return entry;
    }

    /**
     * Re-exports a scene payload's bundled replays as a plain BBS replay preset payload
     * ({@code {"replays": [...]}}), positioned in the preset's relative coordinates (preset origin
     * at 0,0,0). The result can be dropped into {@code config/bbs/settings/presets/replays} or
     * loaded by BBS's preset overlay for replays.
     */
    public static MapType exportReplayPreset(PresetEntry entry)
    {
        if (entry == null || entry.kind != PresetKind.SCENE || !entry.payload.has("replays", BaseType.TYPE_LIST))
        {
            return null;
        }

        MapType out = new MapType();

        out.put("replays", entry.payload.getList("replays").copy());

        return out;
    }

    /* ------------------------------------------------------------ data helpers */

    private static MapType channelData(MapType replay, String channel)
    {
        if (!replay.has("keyframes", BaseType.TYPE_MAP))
        {
            return null;
        }

        MapType keyframes = replay.getMap("keyframes");

        return keyframes.has(channel, BaseType.TYPE_MAP) ? keyframes.getMap(channel) : null;
    }

    private static void sortSpatialKeys(MapType replay)
    {
        if (!replay.has("keyframes", BaseType.TYPE_MAP))
        {
            return;
        }

        MapType keyframes = replay.getMap("keyframes");

        for (String channel : new String[] {"x", "y", "z"})
        {
            MapType data = channelDataIn(keyframes, channel);

            if (data == null || !data.has("keyframes", BaseType.TYPE_LIST))
            {
                continue;
            }

            List<BaseType> keys = new ArrayList<>();

            for (BaseType key : data.getList("keyframes"))
            {
                keys.add(key);
            }

            /* Stable insertion sort on tick (float), matching KeyframeChannel.sort(). */
            keys.sort((a, b) -> Float.compare(keyTick(a), keyTick(b)));

            ListType sorted = new ListType();

            for (BaseType key : keys)
            {
                sorted.add(key);
            }

            data.put("keyframes", sorted);
        }
    }

    private static MapType channelDataIn(MapType keyframes, String channel)
    {
        return keyframes.has(channel, BaseType.TYPE_MAP) ? keyframes.getMap(channel) : null;
    }

    private static float keyTick(BaseType key)
    {
        if (key == null || !key.isMap())
        {
            return 0F;
        }

        BaseType tick = key.asMap().get("tick");

        return tick != null && tick.isNumeric() ? tick.asNumeric().floatValue() : 0F;
    }

    private static double keyValue(MapType key)
    {
        BaseType value = key.get("value");

        return value != null && value.isNumeric() ? value.asNumeric().doubleValue() : 0D;
    }

    /**
     * Position at tick 0 of a tick-sorted channel, following BBS's KeyframeChannel segment lookup
     * (before the first key -> first value; at/after the last key -> last value; exact tick 0 -> its
     * key value; otherwise interpolation between the neighbouring keys). Pure data, no Replay.
     */
    private static double valueAtTickZero(MapType replay, String channel)
    {
        MapType data = channelData(replay, channel);

        if (data == null || !data.has("keyframes", BaseType.TYPE_LIST))
        {
            return 0D;
        }

        List<MapType> keys = new ArrayList<>();

        for (BaseType key : data.getList("keyframes"))
        {
            if (key != null && key.isMap())
            {
                keys.add(key.asMap());
            }
        }

        int size = keys.size();

        if (size == 0)
        {
            return 0D;
        }

        final float t = 0F;

        if (size == 1 || t < keyTick(keys.get(0)))
        {
            return keyValue(keys.get(0));
        }

        if (t >= keyTick(keys.get(size - 1)))
        {
            return keyValue(keys.get(size - 1));
        }

        int low = 0;
        int high = size - 1;

        while (low <= high)
        {
            int mid = (low + high) >>> 1;

            if (keyTick(keys.get(mid)) < t)
            {
                low = mid + 1;
            }
            else
            {
                high = mid - 1;
            }
        }

        if (low < size - 1 && keyTick(keys.get(low)) == t)
        {
            low += 1;
        }

        MapType a = keys.get(Math.max(0, low - 1));
        MapType b = keys.get(Math.min(size - 1, Math.max(low, 0)));
        double ta = keyTick(a);
        double tb = keyTick(b);
        double va = keyValue(a);
        double vb = keyValue(b);

        if (tb == ta)
        {
            return va;
        }

        double factor = (t - ta) / (tb - ta);

        return va + (vb - va) * factor;
    }

    private static void shiftChannel(MapType replay, String channel, double delta)
    {
        if (delta == 0D)
        {
            return;
        }

        MapType data = channelData(replay, channel);

        if (data == null || !data.has("keyframes", BaseType.TYPE_LIST))
        {
            return;
        }

        for (BaseType key : data.getList("keyframes"))
        {
            if (!key.isMap())
            {
                continue;
            }

            MapType map = key.asMap();
            BaseType value = map.get("value");

            if (value != null && value.isNumeric())
            {
                map.putDouble("value", value.asNumeric().doubleValue() + delta);
            }
        }
    }
}
