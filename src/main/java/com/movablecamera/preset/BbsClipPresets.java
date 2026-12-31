package com.movablecamera.preset;

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.Vec3;
import mchorse.bbs_mod.camera.clips.ClipFactoryData;
import mchorse.bbs_mod.camera.data.Point;
import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.factory.IFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Bridge for BBS's own camera clip presets ({@code PresetManager.CLIPS}, saved by the camera
 * timeline's right-click → Presets dialog into {@code config/bbs/settings/presets/clips}) and BBS's
 * {@code _CopyClips} clipboard format: both are {@code {"clips": [factory.toData(clip), ...]}}.
 *
 * <p>BBS clip presets contain camera layers only (never replay characters). A bundle of one
 * world-anchored movable camera layer becomes a {@link PresetKind#CAMERA} preset; several
 * world-anchored movable layers become a {@link PresetKind#SCENE} payload with an empty replay list
 * and one camera entry per layer, keeping their relative anchor offsets and start-tick offsets
 * relative to the first camera. Character-referenced layers cannot be reconstructed from a bare
 * clip preset (their characters are not in it) and are rejected with a clear message instead of
 * being silently placed at broken positions.</p>
 */
public final class BbsClipPresets
{
    public static final String TAG = "bbs-clip";

    private BbsClipPresets()
    {}

    public static boolean isBbsClipsPreset(MapType data)
    {
        return data != null
            && !PresetEntry.FORMAT.equals(data.getString("format", ""))
            && data.has("clips", BaseType.TYPE_LIST);
    }

    public static PresetEntry toPresetEntry(MapType bbsData, String fallbackName, IFactory<Clip, ClipFactoryData> factory)
    {
        if (!isBbsClipsPreset(bbsData) || factory == null)
        {
            throw new IllegalArgumentException("Not a BBS camera clip preset.");
        }

        ListType clips = bbsData.getList("clips");
        List<MovableCameraClip> layers = new ArrayList<>();

        for (BaseType type : clips)
        {
            if (!type.isMap())
            {
                continue;
            }

            Clip created = factory.fromData(type.asMap());

            if (!(created instanceof MovableCameraClip movable))
            {
                throw new IllegalArgumentException("BBS clip preset contains a non-movable camera layer; save it from a Movable Camera layer instead.");
            }

            if (movable.anchorMode.get() != MovableCameraClip.ANCHOR_WORLD || movable.referencesCharacter())
            {
                throw new IllegalArgumentException("BBS clip preset contains a character-referenced layer without its characters; use the layer's preset capture button to bundle them.");
            }

            layers.add(movable);
        }

        if (layers.isEmpty())
        {
            throw new IllegalArgumentException("The BBS clip preset contains no camera layers.");
        }

        String name = fallbackName == null || fallbackName.trim().isEmpty() ? "Camera" : fallbackName.trim();
        PresetEntry entry = new PresetEntry();

        entry.name = name;
        entry.source = "BBS clip preset";

        if (layers.size() == 1)
        {
            entry.kind = PresetKind.CAMERA;
            entry.payload = ScenePresets.captureCamera(layers.get(0), factory);

            return entry;
        }

        Point firstAnchor = layers.get(0).anchorPos.get();
        Vec3 origin = new Vec3(firstAnchor.x, firstAnchor.y, firstAnchor.z);
        int minTick = Integer.MAX_VALUE;

        for (MovableCameraClip layer : layers)
        {
            minTick = Math.min(minTick, layer.tick.get());
        }

        ListType cameraEntries = new ListType();

        for (MovableCameraClip layer : layers)
        {
            MapType clipMap = (MapType) factory.toData(layer).copy();

            translatePoint(clipMap, "anchor_pos", -origin.x, -origin.y, -origin.z);
            translateWorldSegments(clipMap, -origin.x, -origin.y, -origin.z);
            clipMap.putInt("tick", 0);
            clipMap.putInt("layer", 0);

            MapType cameraEntry = new MapType();

            cameraEntry.put("clip", clipMap);
            cameraEntry.putInt("bind", -1);
            cameraEntry.putInt("offset_tick", layer.tick.get() - minTick);
            cameraEntries.add(cameraEntry);
        }

        MapType payload = new MapType();

        payload.put("replays", new ListType());
        payload.put("cameras", cameraEntries);
        payload.putString("reference", ScenePresets.REFERENCE_WORLD);
        payload.putFloat("time_origin", 0F);

        entry.kind = PresetKind.SCENE;
        entry.payload = payload;
        entry.tags.add(TAG);

        return entry;
    }

    private static void translatePoint(MapType holder, String key, double dx, double dy, double dz)
    {
        if (dx == 0D && dy == 0D && dz == 0D || !holder.has(key, BaseType.TYPE_MAP))
        {
            return;
        }

        MapType pos = holder.getMap(key);

        pos.putDouble("x", pos.getDouble("x", 0D) + dx);
        pos.putDouble("y", pos.getDouble("y", 0D) + dy);
        pos.putDouble("z", pos.getDouble("z", 0D) + dz);
    }

    private static void translateWorldSegments(MapType clipMap, double dx, double dy, double dz)
    {
        if (clipMap.has("segments", BaseType.TYPE_LIST))
        {
            for (BaseType segType : clipMap.getList("segments"))
            {
                if (segType.isMap() && segType.asMap().getInt("mode", MovableCameraClip.ANCHOR_ENTITY) == MovableCameraClip.ANCHOR_WORLD)
                {
                    translatePoint(segType.asMap(), "pos", dx, dy, dz);
                }
            }
        }
    }
}
