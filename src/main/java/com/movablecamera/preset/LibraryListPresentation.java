package com.movablecamera.preset;

import java.util.List;

/**
 * Pure presentation state for the embedded preset library list: distinguishes a completely empty
 * library from a non-empty library whose filter matches nothing, and computes row/hint reuse and
 * selection state. Never skips rendering the initial empty-state hint.
 */
public final class LibraryListPresentation
{
    public enum Hint
    {
        NONE,
        LIBRARY_EMPTY,
        FILTER_EMPTY
    }

    private LibraryListPresentation()
    {}

    public static Hint hintFor(int totalLibraryCount, int filteredCount)
    {
        if (filteredCount > 0)
        {
            return Hint.NONE;
        }

        return totalLibraryCount == 0 ? Hint.LIBRARY_EMPTY : Hint.FILTER_EMPTY;
    }

    /** Keeps a still-visible selection, selects first visible entry, or clears selection when empty. */
    public static String resolveSelectedId(String currentSelectedId, List<String> filteredIds)
    {
        if (filteredIds == null || filteredIds.isEmpty())
        {
            return "";
        }

        if (currentSelectedId != null && filteredIds.contains(currentSelectedId))
        {
            return currentSelectedId;
        }

        return filteredIds.get(0);
    }

    /**
     * Whether the list view may skip rebuilding DOM children. Only true when filtered ids and row
     * count/order match AND the rendered hint state matches (so an empty library's first render —
     * where renderedHint is still null — always adds the hint label, and switching from library-empty
     * to filter-empty updates the hint text).
     */
    public static boolean canReuseRows(Hint currentHint, Hint renderedHint, List<String> filteredIds, List<String> rowIds)
    {
        if (currentHint != renderedHint || filteredIds == null || rowIds == null || filteredIds.size() != rowIds.size())
        {
            return false;
        }

        for (int i = 0; i < filteredIds.size(); i++)
        {
            String a = filteredIds.get(i), b = rowIds.get(i);

            if (a == null ? b != null : !a.equals(b))
            {
                return false;
            }
        }

        return true;
    }
}
