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
 * the first character's first key sits at the preset origin — the same rule as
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
     * origin at the first replay's first keyframe position).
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

        MapType first = replays.get(0);
        double rx = firstValue(first, "x");
        double ry = firstValue(first, "y");
        double rz = firstValue(first, "z");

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

    /** Value of the channel's first keyframe (the replay's start), 0 when there is none. */
    private static double firstValue(MapType replay, String channel)
    {
        MapType data = channelData(replay, channel);

        if (data == null || !data.has("keyframes", BaseType.TYPE_LIST))
        {
            return 0D;
        }

        ListType keys = data.getList("keyframes");

        if (keys.isEmpty() || !keys.get(0).isMap())
        {
            return 0D;
        }

        BaseType value = keys.get(0).asMap().get("value");

        return value != null && value.isNumeric() ? value.asNumeric().doubleValue() : 0D;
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
