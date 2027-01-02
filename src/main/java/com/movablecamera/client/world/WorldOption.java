package com.movablecamera.client.world;

/** Persist only explicit overrides, so pre-1.20 configurations retain their defaults. */
enum WorldOption
{
    SYSTEM, BACKGROUND, HOT, QUICK, DIRECT, RECOVER, EARLY,
    TRANSITIONS, EDITOR, PLAYBACK, JUMP, EXPORT,
    EXPORT_RADIUS(0, 0, 1, 2, 3, 4, 6, 8), EXPORT_STABLE(8, 3, 5, 8, 12, 20, 40),
    EXPORT_SETTLE(750, 250, 500, 750, 1000, 1500, 2000, 3000, 5000),
    EXPORT_WAIT(120, 30, 60, 120, 180, 300, 600), NOTICES, LOGGING,
    EFFECT(0, 0, 1, 2), OUT(10, 0, 5, 10, 15, 20, 30, 40, 60),
    IN(10, 0, 5, 10, 15, 20, 30, 40, 60), TIMEOUT(30, 10, 15, 30, 60, 90, 120);

    final int initial;
    private final int[] values;

    WorldOption() { this(1); }

    WorldOption(int initial, int... values)
    {
        this.initial = initial;
        this.values = values.length == 0 ? new int[]{0, 1} : values;
    }

    int next(int value)
    {
        for (int i = 0; i < values.length; i++)
            if (values[i] == value) return values[(i + 1) % values.length];
        return initial;
    }

    boolean accepts(int value)
    {
        for (int option : values) if (value == option) return true;
        return false;
    }

    String key() { return "option." + name().toLowerCase(java.util.Locale.ROOT); }
    String display(int value)
    {
        if (this == EFFECT) return WorldSwitchScreen.text("effect." + value).getString();
        if (this == EXPORT_RADIUS) return value == 0 ? WorldSwitchScreen.text("full_view").getString() : String.valueOf(value);
        if (this == EXPORT_SETTLE) return value + " ms";
        if (this == EXPORT_STABLE) return String.valueOf(value);
        if (this == TIMEOUT || this == EXPORT_WAIT) return value + " s";
        if (this == IN || this == OUT) return value + " tick";
        return WorldSwitchScreen.text(value == 0 ? "off" : "on").getString();
    }
}
