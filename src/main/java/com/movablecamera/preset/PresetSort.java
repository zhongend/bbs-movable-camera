package com.movablecamera.preset;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Sort orders offered by the preset browser and manager. Pure Java, never mutates the store list. */
public enum PresetSort
{
    DEFAULT(0),
    RECENTLY_USED(1),
    RECENTLY_UPDATED(2),
    NAME(3);

    public final int index;

    PresetSort(int index)
    {
        this.index = index;
    }

    public static PresetSort byIndex(int index)
    {
        for (PresetSort sort : values())
        {
            if (sort.index == index)
            {
                return sort;
            }
        }

        return DEFAULT;
    }

    public List<PresetEntry> sorted(List<PresetEntry> input)
    {
        List<PresetEntry> out = input == null ? new ArrayList<>() : new ArrayList<>(input);
        Comparator<PresetEntry> comparator;

        if (this == RECENTLY_USED)
        {
            comparator = Comparator.comparingLong((PresetEntry e) -> e.lastUsedAt).reversed()
                .thenComparing(Comparator.comparingInt((PresetEntry e) -> e.usageCount).reversed())
                .thenComparing(Comparator.comparingLong((PresetEntry e) -> e.updatedAt).reversed())
                .thenComparing(e -> nameKey(e));
        }
        else if (this == RECENTLY_UPDATED)
        {
            comparator = Comparator.comparingLong((PresetEntry e) -> e.updatedAt).reversed()
                .thenComparing(Comparator.comparingLong((PresetEntry e) -> e.createdAt).reversed())
                .thenComparing(e -> nameKey(e));
        }
        else if (this == NAME)
        {
            comparator = Comparator.comparing((PresetEntry e) -> nameKey(e));
        }
        else
        {
            comparator = Comparator.comparing((PresetEntry e) -> !e.favorite)
                .thenComparing(Comparator.comparingLong((PresetEntry e) -> Math.max(e.updatedAt, e.createdAt)).reversed())
                .thenComparing(e -> nameKey(e));
        }

        out.sort(comparator);

        return out;
    }

    private static String nameKey(PresetEntry entry)
    {
        return entry.name == null ? "" : entry.name.toLowerCase(Locale.ROOT);
    }
}
