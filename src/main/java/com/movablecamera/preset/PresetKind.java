package com.movablecamera.preset;

/** What a preset stores. */
public enum PresetKind
{
    /** A single movable camera layer: its local keys + anchor, relative to wherever it is applied. */
    CAMERA("camera"),
    /** A camera layer merged with one or more replay entities as one portable scene. */
    SCENE("scene");

    public final String id;

    PresetKind(String id)
    {
        this.id = id;
    }

    public static PresetKind byId(String id)
    {
        for (PresetKind kind : values())
        {
            if (kind.id.equalsIgnoreCase(id))
            {
                return kind;
            }
        }

        return CAMERA;
    }
}
