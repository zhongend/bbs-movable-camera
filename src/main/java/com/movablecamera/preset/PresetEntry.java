package com.movablecamera.preset;

import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.data.types.StringType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * One entry of the addon's own preset library: management metadata plus a self-contained,
 * relative-coordinate payload.
 *
 * <p>The payload holds only relative data:
 * <ul>
 *   <li>camera layers keep their local keyframes and their anchor offset; world anchors are stored
 *       with their position folded into the scene root, so a stored camera anchor always sits at
 *       {@code (0, 0, 0)} with its rotation preserved;</li>
 *   <li>scene replays keep their keyframes relative to the scene root (or untouched when the scene
 *       is rooted at the bound replay entity);</li>
 *   <li>references to replays are stored as slot indices, never as save-specific stable ids.</li>
 * </ul>
 * Applying a preset only ever adds the placement point, so the same stored numbers go through the
 * same code path in every save.</p>
 */
public final class PresetEntry
{
    public static final String FORMAT = "movablecamera_preset";
    /** Schema 2: character-referenced cameras always travel bundled with their character (slot bindings). */
    public static final int SCHEMA = 2;

    public String id = "";
    public String name = "";
    public String description = "";
    /** Virtual folder, e.g. {@code "运镜/环绕"}. Empty means the library root. */
    public String category = "";
    public final List<String> tags = new ArrayList<>();
    public boolean favorite;
    public PresetKind kind = PresetKind.CAMERA;
    public long createdAt;
    public long updatedAt;
    public long lastUsedAt;
    public int usageCount;
    /** Informational only: where the preset was captured. Never used for placement. */
    public String source = "";

    /** Relative-coordinate payload; see {@link ScenePresets}. */
    public MapType payload = new MapType();

    public PresetEntry copy()
    {
        PresetEntry copy = new PresetEntry();

        copy.id = this.id;
        copy.name = this.name;
        copy.description = this.description;
        copy.category = this.category;
        copy.tags.addAll(this.tags);
        copy.favorite = this.favorite;
        copy.kind = this.kind;
        copy.createdAt = this.createdAt;
        copy.updatedAt = this.updatedAt;
        copy.lastUsedAt = this.lastUsedAt;
        copy.usageCount = this.usageCount;
        copy.source = this.source;
        copy.payload = (MapType) this.payload.copy();

        return copy;
    }

    /* ------------------------------------------------------------ derived facts for the UI */

    public List<MapType> cameraPayloads()
    {
        List<MapType> out = new ArrayList<>();

        if (this.kind == PresetKind.SCENE)
        {
            if (this.payload.has("cameras", BaseType.TYPE_LIST))
            {
                for (BaseType type : this.payload.getList("cameras"))
                {
                    if (type.isMap() && type.asMap().has("clip", BaseType.TYPE_MAP))
                    {
                        out.add(type.asMap().getMap("clip"));
                    }
                }
            }
        }
        else if (this.payload.has("camera", BaseType.TYPE_MAP))
        {
            out.add(this.payload.getMap("camera"));
        }

        return out;
    }

    public int replayCount()
    {
        return this.kind == PresetKind.SCENE && this.payload.has("replays", BaseType.TYPE_LIST)
            ? this.payload.getList("replays").size()
            : 0;
    }

    public int cameraCount()
    {
        return this.cameraPayloads().size();
    }

    public int duration()
    {
        int duration = 0;

        if (this.kind == PresetKind.SCENE && this.payload.has("cameras", BaseType.TYPE_LIST))
        {
            for (BaseType type : this.payload.getList("cameras"))
            {
                if (type.isMap() && type.asMap().has("clip", BaseType.TYPE_MAP))
                {
                    MapType map = type.asMap();
                    int end = Math.max(1, map.getMap("clip").getInt("duration", 1)) + Math.max(0, map.getInt("offset_tick", 0));

                    duration = Math.max(duration, end);
                }
            }
        }
        else
        {
            for (MapType camera : this.cameraPayloads())
            {
                duration = Math.max(duration, camera.getInt("duration", 0));
            }
        }

        if (this.kind == PresetKind.SCENE && this.payload.has("replays", BaseType.TYPE_LIST))
        {
            float originTick = this.payload.has("time_origin") && this.payload.get("time_origin").isNumeric()
                ? this.payload.getFloat("time_origin")
                : ScenePresets.packageTimeOrigin(this.payload.getList("replays"));

            for (BaseType type : this.payload.getList("replays"))
            {
                if (type.isMap())
                {
                    float relativeEnd = ScenePresets.packageMaxTick(type.asMap()) - originTick;

                    if (relativeEnd > 0F)
                    {
                        duration = Math.max(duration, (int) Math.ceil(relativeEnd));
                    }
                }
            }
        }

        return duration;
    }

    /** Total keyframes across every camera layer's x/y/z/yaw/pitch/roll/fov/distance channels. */
    public int keyframeCount()
    {
        int count = 0;

        for (MapType camera : this.cameraPayloads())
        {
            for (String channel : new String[] {"x", "y", "z", "yaw", "pitch", "roll", "fov", "distance"})
            {
                MapType ch = camera.has(channel, BaseType.TYPE_MAP) ? camera.getMap(channel) : null;

                if (ch != null && ch.has("keyframes", BaseType.TYPE_LIST))
                {
                    count += ch.getList("keyframes").size();
                }
            }
        }

        return count;
    }

    /** True when the preset's camera is anchored to a replay entity and therefore needs one at apply. */
    public boolean needsEntity()
    {
        if (this.kind == PresetKind.SCENE)
        {
            int replayCount = this.payload.has("replays", BaseType.TYPE_LIST) ? this.payload.getList("replays").size() : 0;

            for (BaseType type : this.payload.getList("cameras"))
            {
                if (!type.isMap())
                {
                    continue;
                }

                MapType camera = type.asMap();
                MapType clip = camera.getMap("clip", null);

                if (clip == null)
                {
                    continue;
                }

                /* Base binding: character-referenced with an invalid/absent bundled slot. */
                if (clip.getInt("anchor_mode", 0) == 1)
                {
                    int bind = camera.getInt("bind", -1);

                    if (bind < 0 || bind >= replayCount)
                    {
                        return true;
                    }
                }

                /* Binding switches: same rule for every character-referenced segment. */
                if (clip.has("segments", BaseType.TYPE_LIST))
                {
                    for (BaseType segmentType : clip.getList("segments"))
                    {
                        if (!segmentType.isMap())
                        {
                            continue;
                        }

                        MapType segment = segmentType.asMap();

                        if (segment.getInt("mode", 1) == 1)
                        {
                            int slot = segment.getInt("slot", -1);

                            if (slot < 0 || slot >= replayCount)
                            {
                                return true;
                            }
                        }
                    }
                }
            }

            return false;
        }

        MapType clip = this.payload.getMap("camera", null);

        return clip != null && clip.getInt("anchor_mode", 0) == 1;
    }

    /**
     * True when the package origin is a bundled character (the primary camera references a
     * character that travels inside the payload), so the character's own start becomes the
     * placement point. Accepts the v1 name {@code "replay"} for migrated payloads.
     */
    public boolean isEntityRooted()
    {
        if (this.kind != PresetKind.SCENE)
        {
            return false;
        }

        String reference = this.payload.getString("reference", "world");

        return "character".equals(reference) || "replay".equals(reference);
    }

    /** Number of bundled character replays in a scene preset. */
    public int characterCount()
    {
        return this.replayCount();
    }

    /** A scene preset with characters but no camera layers: a pure character preset. */
    public boolean isCharacterOnly()
    {
        return this.kind == PresetKind.SCENE && this.cameraCount() == 0;
    }

    /**
     * Display label of a bundled character slot, taken from the replay data inside the payload
     * ({@code label}), or {@code null} when it has none.
     */
    public String characterLabel(int slot)
    {
        if (this.kind != PresetKind.SCENE || slot < 0 || !this.payload.has("replays", BaseType.TYPE_LIST))
        {
            return null;
        }

        ListType replays = this.payload.getList("replays");

        if (slot >= replays.size() || !replays.get(slot).isMap())
        {
            return null;
        }

        String label = replays.get(slot).asMap().getString("label", "");

        return label == null || label.isEmpty() ? null : label;
    }

    /**
     * For a scene preset: index of the bundled character the first camera layer references, or
     * {@code -1} when it is world-anchored. Used for human-readable details in the UI.
     */
    public int primaryBoundSlot()
    {
        if (this.kind != PresetKind.SCENE || !this.payload.has("cameras", BaseType.TYPE_LIST))
        {
            return -1;
        }

        ListType cameras = this.payload.getList("cameras");

        if (cameras.size() == 0 || !cameras.get(0).isMap())
        {
            return -1;
        }

        return cameras.get(0).asMap().getInt("bind", -1);
    }

    public List<String> tagsList()
    {
        return Collections.unmodifiableList(this.tags);
    }

    /* ------------------------------------------------------------ serialization */

    public MapType toData()
    {
        MapType data = new MapType();

        data.putString("format", FORMAT);
        data.putInt("schema", SCHEMA);

        MapType meta = new MapType();

        meta.putString("id", this.id == null ? "" : this.id);
        meta.putString("name", this.name == null ? "" : this.name);
        meta.putString("description", this.description == null ? "" : this.description);
        meta.putString("category", this.category == null ? "" : this.category);

        ListType tags = new ListType();

        for (String tag : this.tags)
        {
            if (tag != null && !tag.isEmpty())
            {
                tags.add(new StringType(tag));
            }
        }

        meta.put("tags", tags);
        meta.putBool("favorite", this.favorite);
        meta.putString("kind", this.kind.id);
        meta.putLong("created_at", this.createdAt);
        meta.putLong("updated_at", this.updatedAt);
        meta.putLong("last_used_at", this.lastUsedAt);
        meta.putInt("usage_count", this.usageCount);
        meta.putString("source", this.source == null ? "" : this.source);

        data.put("meta", meta);
        data.put("payload", this.payload.copy());

        return data;
    }

    public static PresetEntry fromData(MapType data)
    {
        if (data == null || !FORMAT.equals(data.getString("format", "")))
        {
            throw new IllegalArgumentException("Not a Movable Camera preset file.");
        }

        int schema = data.getInt("schema", 0);

        if (schema < 1 || schema > SCHEMA)
        {
            throw new IllegalArgumentException("Unsupported preset schema version: " + schema);
        }

        MapType meta = data.has("meta", BaseType.TYPE_MAP) ? data.getMap("meta") : new MapType();
        PresetEntry entry = new PresetEntry();

        entry.id = meta.getString("id", "");
        entry.name = meta.getString("name", "");
        entry.description = meta.getString("description", "");
        entry.category = meta.getString("category", "");
        entry.favorite = meta.getBool("favorite", false);
        entry.kind = PresetKind.byId(meta.getString("kind", "camera"));
        entry.createdAt = meta.getLong("created_at", 0L);
        entry.updatedAt = meta.getLong("updated_at", 0L);
        entry.lastUsedAt = meta.getLong("last_used_at", 0L);
        entry.usageCount = meta.getInt("usage_count", 0);
        entry.source = meta.getString("source", "");

        if (meta.has("tags", BaseType.TYPE_LIST))
        {
            for (BaseType type : meta.getList("tags"))
            {
                if (type.isString())
                {
                    entry.tags.add(type.asString());
                }
            }
        }

        if (data.has("payload", BaseType.TYPE_MAP))
        {
            entry.payload = data.getMap("payload");
        }

        if (schema < 2)
        {
            migrateV1(entry);
        }

        entry.validatePayload();

        return entry;
    }

    /**
     * Schema 1 stored character-rooted scenes with {@code reference = "replay"}; schema 2 calls the
     * same relation {@code "character"} (the character is bundled in the payload). Schema 1 camera
     * presets that referenced an unbundled entity ({@code reference = "entity"}) are kept as legacy
     * entries: {@link #needsEntity()} still reports them and applying them asks for a target replay.
     */
    private static void migrateV1(PresetEntry entry)
    {
        if (entry.kind == PresetKind.SCENE && "replay".equals(entry.payload.getString("reference", "")))
        {
            entry.payload.putString("reference", "character");
        }
    }

    private void validatePayload()
    {
        if (this.kind == PresetKind.SCENE)
        {
            if (!this.payload.has("replays", BaseType.TYPE_LIST) || !this.payload.has("cameras", BaseType.TYPE_LIST))
            {
                throw new IllegalArgumentException("Scene preset is missing its replay or camera list.");
            }
        }
        else if (!this.payload.has("camera", BaseType.TYPE_MAP))
        {
            throw new IllegalArgumentException("Camera preset is missing its camera layer.");
        }
    }

    public static List<String> parseTags(String raw)
    {
        List<String> out = new ArrayList<>();

        if (raw == null)
        {
            return out;
        }

        for (String part : raw.split("[,，;；]"))
        {
            String tag = part.trim();

            if (!tag.isEmpty() && !out.contains(tag))
            {
                out.add(tag);
            }
        }

        return out;
    }

    public boolean matches(String query)
    {
        if (query == null || query.trim().isEmpty())
        {
            return true;
        }

        String q = query.trim().toLowerCase();

        if (this.name.toLowerCase().contains(q) || this.description.toLowerCase().contains(q)
            || this.category.toLowerCase().contains(q) || this.id.toLowerCase().contains(q))
        {
            return true;
        }

        for (String tag : this.tags)
        {
            if (tag.toLowerCase().contains(q))
            {
                return true;
            }
        }

        return false;
    }

    public boolean sameContent(PresetEntry other)
    {
        return other != null && Objects.equals(this.kind, other.kind) && this.payload.equals(other.payload);
    }
}
