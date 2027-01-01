package com.movablecamera.preset;

import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.MapType;

/**
 * Single source of truth for preset payload structure classification and shape validation.
 *
 * <ul>
 *   <li>{@code CAMERA} (single movable camera): {@code camera} map present, and NO {@code replays}
 *       or {@code cameras} key at all (a {@code reference} string is fine for legacy entity presets).</li>
 *   <li>{@code SCENE} (character bundle, multi-camera or pure character preset): {@code replays} list
 *       AND {@code cameras} list present, and NO top-level {@code camera} map/key at all.</li>
 * </ul>
 *
 * <p>Any mix (e.g. kind CAMERA with camera map and replays list, or a replays key with wrong type)
 * is rejected identically by file load, precheck, preview and formal apply. Slot-index bounds are
 * deliberately NOT rejected here so broken bindings can still be loaded and repaired in the
 * dependency overlay; pre-apply validation adds slot checks separately.</p>
 */
public final class PresetStructure
{
    public enum Shape
    {
        SINGLE_CAMERA,
        SCENE
    }

    private PresetStructure()
    {}

    public static boolean isValidShape(PresetKind kind, MapType payload)
    {
        if (kind == null || payload == null)
        {
            return false;
        }

        if (kind == PresetKind.CAMERA)
        {
            return payload.has("camera", BaseType.TYPE_MAP) && !payload.has("replays") && !payload.has("cameras");
        }

        if (!payload.has("replays", BaseType.TYPE_LIST) || !payload.has("cameras", BaseType.TYPE_LIST)
            || payload.has("camera"))
        {
            return false;
        }

        return itemsValid(payload);
    }

    private static boolean itemsValid(MapType payload)
    {
        for (BaseType replayType : payload.getList("replays"))
        {
            if (!replayType.isMap())
            {
                return false;
            }
        }

        for (BaseType camType : payload.getList("cameras"))
        {
            if (!camType.isMap() || !camType.asMap().has("clip", BaseType.TYPE_MAP))
            {
                return false;
            }
        }

        return true;
    }

    public static Shape classifyShape(PresetKind kind, MapType payload)
    {
        if (!isValidShape(kind, payload))
        {
            throw new IllegalArgumentException("Contradictory or invalid preset structure for kind "
                + (kind == null ? "null" : kind.id));
        }

        return kind == PresetKind.CAMERA ? Shape.SINGLE_CAMERA : Shape.SCENE;
    }

    /** Strict shape inference when only a raw payload map is available (no kind field). */
    public static Shape classifyAuto(MapType payload)
    {
        if (payload == null)
        {
            throw new IllegalArgumentException("Empty preset payload.");
        }

        boolean hasCamera = payload.has("camera");
        boolean hasReplays = payload.has("replays");
        boolean hasCameras = payload.has("cameras");

        if (hasCamera && (hasReplays || hasCameras))
        {
            throw new IllegalArgumentException("Contradictory preset structure: camera map and scene lists both present.");
        }

        if (hasCamera)
        {
            return classifyShape(PresetKind.CAMERA, payload);
        }

        if (hasReplays || hasCameras)
        {
            return classifyShape(PresetKind.SCENE, payload);
        }

        throw new IllegalArgumentException("Unknown preset payload structure.");
    }

    /** Validates kind-specific shape plus structural item map sanity (mutates nothing). */
    public static Shape validate(PresetKind kind, MapType payload)
    {
        Shape shape = classifyShape(kind, payload);

        if (shape == Shape.SCENE && !itemsValid(payload))
        {
            throw new IllegalArgumentException("Scene preset contains a malformed character or camera entry.");
        }

        return shape;
    }

    public static Shape validateAuto(MapType payload)
    {
        Shape shape = classifyAuto(payload);

        if (shape == Shape.SCENE && !itemsValid(payload))
        {
            throw new IllegalArgumentException("Scene preset contains a malformed character or camera entry.");
        }

        return shape;
    }
}
