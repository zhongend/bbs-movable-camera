package com.movablecamera.preset;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.camera.clips.ClipFactoryData;
import mchorse.bbs_mod.data.DataToString;
import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.factory.IFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The addon's own preset library, stored outside every film save so presets are shared by all
 * worlds. Nothing here touches BBS's built-in preset managers: this is a separate
 * {@code <config>/movable-camera/} library with its own management features.
 *
 * <pre>
 * &lt;config&gt;/movable-camera/
 *   presets/&lt;id&gt;.json          one self-contained file per preset
 *   presets/.history/&lt;id&gt;/      previous revisions kept on overwrite (last {@value #MAX_HISTORY})
 *   trash/&lt;id&gt;-&lt;time&gt;.json     deleted presets, recoverable by hand
 *   imports/                  drop exported files here, then press "Import" — they are added and moved to imports/imported/
 *   exports/                  files written by "Export"
 * </pre>
 */
public final class PresetStore
{
    public static final int MAX_HISTORY = 5;

    private static final Logger LOGGER = LoggerFactory.getLogger("movablecamera");

    private final File root;
    private final File presetsDir;
    private final File historyDir;
    private final File trashDir;
    private final File importsDir;
    private final File exportsDir;

    private final Map<String, PresetEntry> entries = new LinkedHashMap<>();
    private final List<Runnable> listeners = new ArrayList<>();

    private long idCounter;

    public PresetStore(File root)
    {
        this.root = root;
        this.presetsDir = new File(root, "presets");
        this.historyDir = new File(this.presetsDir, ".history");
        this.trashDir = new File(root, "trash");
        this.importsDir = new File(root, "imports");
        this.exportsDir = new File(root, "exports");

        this.presetsDir.mkdirs();
        this.historyDir.mkdirs();
        this.trashDir.mkdirs();
        this.importsDir.mkdirs();
        this.exportsDir.mkdirs();

        this.reload();
    }

    /* ------------------------------------------------------------ paths */

    public File getRootDir()
    {
        return this.root;
    }

    public File getPresetsDir()
    {
        return this.presetsDir;
    }

    public File getImportsDir()
    {
        return this.importsDir;
    }

    public File getExportsDir()
    {
        return this.exportsDir;
    }

    public File getTrashDir()
    {
        return this.trashDir;
    }

    /** Idempotent registration: adding the same listener instance twice never double-registers it. */
    public void addListener(Runnable listener)
    {
        if (listener != null && !this.listeners.contains(listener))
        {
            this.listeners.add(listener);
        }
    }

    public void removeListener(Runnable listener)
    {
        this.listeners.remove(listener);
    }

    /** Number of currently registered listeners (diagnostics and lifecycle verification). */
    public int listenerCount()
    {
        return this.listeners.size();
    }

    private void notifyListeners()
    {
        for (Runnable listener : new ArrayList<>(this.listeners))
        {
            try
            {
                listener.run();
            }
            catch (Exception e)
            {
                LOGGER.warn("Preset listener failed", e);
            }
        }
    }

    private File fileOf(String id)
    {
        return new File(this.presetsDir, id + ".json");
    }

    private static boolean validId(String id)
    {
        return id != null && id.matches("[A-Za-z0-9_-]{1,64}");
    }

    public String newId()
    {
        String id;

        do
        {
            id = "p" + Long.toHexString(System.currentTimeMillis()) + Integer.toHexString((int) (this.idCounter++ & 0xFFF));
        }
        while (this.entries.containsKey(id) || this.fileOf(id).exists());

        return id;
    }

    /* ------------------------------------------------------------ load / save */

    /**
     * Re-reads every preset file from disk; the file stem is the canonical id so reloading or
     * saving never renames an entry in memory or spawns a second file. Files with non-ASCII/invalid
     * stems or mismatched embedded ids are migrated onto their canonical file name and rewritten.
     */
    public void reload()
    {
        this.entries.clear();

        File[] files = this.presetsDir.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".json"));

        if (files != null)
        {
            java.util.Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));

            for (File file : files)
            {
                if (!file.isFile())
                {
                    continue;
                }

                try
                {
                    PresetEntry entry = this.canonicalizeFile(file);

                    if (!this.entries.containsKey(entry.id))
                    {
                        this.entries.put(entry.id, entry);
                    }
                }
                catch (Exception e)
                {
                    LOGGER.warn("Skipping unreadable preset file {}: {}", file.getName(), e.getMessage());
                }
            }
        }

        this.notifyListeners();
    }

    private PresetEntry canonicalizeFile(File file) throws IOException
    {
        PresetEntry entry = this.readFile(file);
        String name = file.getName();
        String stem = name.substring(0, name.length() - 5);
        String originalId = entry.id == null ? "" : entry.id;
        String targetId;

        if (validId(stem) && !this.entries.containsKey(stem))
        {
            targetId = stem;
        }
        else if (validId(originalId) && !this.entries.containsKey(originalId) && !this.fileOf(originalId).exists())
        {
            targetId = originalId;
        }
        else
        {
            targetId = this.newId();
        }

        entry.id = targetId;
        File canonical = this.fileOf(targetId);
        boolean moved = !canonical.equals(file);

        if (moved)
        {
            Files.move(file.toPath(), canonical.toPath());
        }

        if (moved || !targetId.equals(originalId))
        {
            this.write(entry, false);
        }

        return entry;
    }

    private PresetEntry readFile(File file) throws IOException
    {
        BaseType type = DataToString.read(file);

        if (type == null || !type.isMap())
        {
            throw new IOException("not a map");
        }

        return PresetEntry.fromData(type.asMap());
    }

    /** Adds a new preset. A fresh id and timestamps are assigned; returns null if writing fails. */
    public PresetEntry create(PresetEntry entry)
    {
        if (entry == null)
        {
            return null;
        }

        String oldId = entry.id;
        long oldCreated = entry.createdAt;
        long oldUpdated = entry.updatedAt;
        int oldUsage = entry.usageCount;
        long oldLastUsed = entry.lastUsedAt;

        if (entry.id == null || !validId(entry.id) || this.entries.containsKey(entry.id) || this.fileOf(entry.id).exists())
        {
            entry.id = this.newId();
        }

        long now = System.currentTimeMillis();

        entry.createdAt = now;
        entry.updatedAt = now;
        entry.usageCount = 0;
        entry.lastUsedAt = 0L;

        /* Disk first: do not publish into entries or fire listeners until the file exists. */
        if (!this.write(entry, false))
        {
            entry.id = oldId;
            entry.createdAt = oldCreated;
            entry.updatedAt = oldUpdated;
            entry.usageCount = oldUsage;
            entry.lastUsedAt = oldLastUsed;

            return null;
        }

        this.entries.put(entry.id, entry);
        this.notifyListeners();

        return entry;
    }

    /** Saves edits to an existing preset, keeping the previous revision in the history folder. */
    public boolean save(PresetEntry entry)
    {
        if (entry == null || !validId(entry.id))
        {
            return false;
        }

        long previousUpdated = entry.updatedAt;

        entry.updatedAt = System.currentTimeMillis();

        if (!this.write(entry, true))
        {
            entry.updatedAt = previousUpdated;

            return false;
        }

        this.entries.put(entry.id, entry);
        this.notifyListeners();

        return true;
    }

    private boolean write(PresetEntry entry, boolean keepHistory)
    {
        File target = this.fileOf(entry.id);

        try
        {
            if (keepHistory && target.isFile() && !this.backup(target, entry.id))
            {
                return false;
            }

            File tmp = new File(this.presetsDir, entry.id + ".json.tmp");

            if (!DataToString.writeSilently(tmp, entry.toData(), true))
            {
                return false;
            }

            try
            {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            catch (IOException atomicFailed)
            {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }

            return true;
        }
        catch (Exception e)
        {
            LOGGER.error("Failed to write preset {}", entry.id, e);

            return false;
        }
    }

    private boolean backup(File target, String id)
    {
        File dir = new File(this.historyDir, id);

        dir.mkdirs();

        long stamp = System.currentTimeMillis();

        try
        {
            /* Never REPLACE_EXISTING: same-millisecond revisions get a numeric suffix instead of
             * overwriting each other. */
            for (int attempt = 0; ; attempt++)
            {
                File backup = nextHistoryFile(dir, stamp);

                try
                {
                    Files.copy(target.toPath(), backup.toPath());

                    break;
                }
                catch (java.nio.file.FileAlreadyExistsException sameName)
                {
                    /* Pick the next suffix. */
                }
            }
        }
        catch (IOException e)
        {
            LOGGER.warn("Could not back up preset {} before overwrite", id, e);

            return false;
        }

        File[] history = dir.listFiles();

        if (history != null)
        {
            List<File> sorted = new ArrayList<>();

            for (File file : history)
            {
                if (file.isFile() && file.getName().toLowerCase(Locale.ROOT).endsWith(".json"))
                {
                    sorted.add(file);
                }
            }

            if (sorted.size() > MAX_HISTORY)
            {
                sorted.sort((a, b) ->
                {
                    long ta = historyTimestamp(a);
                    long tb = historyTimestamp(b);

                    if (ta != tb)
                    {
                        return Long.compare(ta, tb);
                    }

                    return Integer.compare(historySequence(a), historySequence(b));
                });

                for (int i = 0; i < sorted.size() - MAX_HISTORY; i++)
                {
                    File old = sorted.get(i);

                    if (!old.delete())
                    {
                        LOGGER.warn("Could not prune old history revision {}", old.getName());
                    }
                }
            }
        }

        return true;
    }

    /** Next free history revision file for {@code stamp}; never collides with an existing file. */
    static File nextHistoryFile(File dir, long stamp)
    {
        for (int seq = 0; ; seq++)
        {
            String name = seq == 0
                ? Long.toString(stamp) + ".json"
                : String.format(Locale.ROOT, "%d-%04d.json", stamp, seq);
            File candidate = new File(dir, name);

            if (!candidate.exists())
            {
                return candidate;
            }
        }
    }

    private static long historyTimestamp(File file)
    {
        String stem = stemOf(file);

        int dash = stem.indexOf('-');

        try
        {
            return Long.parseLong(dash >= 0 ? stem.substring(0, dash) : stem);
        }
        catch (NumberFormatException e)
        {
            return 0L;
        }
    }

    private static int historySequence(File file)
    {
        String stem = stemOf(file);
        int dash = stem.indexOf('-');

        if (dash < 0)
        {
            return 0;
        }

        try
        {
            return Integer.parseInt(stem.substring(dash + 1));
        }
        catch (NumberFormatException e)
        {
            return 0;
        }
    }

    private static String stemOf(File file)
    {
        String name = file.getName();
        int dot = name.lastIndexOf('.');

        return dot >= 0 ? name.substring(0, dot) : name;
    }

    /* ------------------------------------------------------------ read / search */

    public List<PresetEntry> all()
    {
        return new ArrayList<>(this.entries.values());
    }

    public int size()
    {
        return this.entries.size();
    }

    public PresetEntry get(String id)
    {
        return id == null ? null : this.entries.get(id);
    }

    /**
     * @param query        free text matched against name, description, category, tags and id
     * @param kind         {@code null} for all kinds
     * @param category     {@code null} for all; {@code ""} for the library root only; a non-empty folder matches its whole subtree
     * @param tag          {@code null} for all tags
     * @param favoritesOnly only favourites
     */
    public List<PresetEntry> search(String query, PresetKind kind, String category, String tag, boolean favoritesOnly)
    {
        List<PresetEntry> out = new ArrayList<>();

        for (PresetEntry entry : this.entries.values())
        {
            if (kind != null && entry.kind != kind)
            {
                continue;
            }

            if (category != null && !matchesCategory(entry.category, category))
            {
                continue;
            }

            if (tag != null && !entry.tags.contains(tag))
            {
                continue;
            }

            if (favoritesOnly && !entry.favorite)
            {
                continue;
            }

            if (!entry.matches(query))
            {
                continue;
            }

            out.add(entry);
        }

        return out;
    }

    /** Distinct categories in use, sorted; includes parent folders of nested categories. */
    public List<String> categories()
    {
        Set<String> out = new LinkedHashSet<>();

        for (PresetEntry entry : this.entries.values())
        {
            if (entry.category.isEmpty())
            {
                continue;
            }

            String[] parts = entry.category.split("/");

            for (int i = 0; i < parts.length; i++)
            {
                String path = "";

                for (int j = 0; j <= i; j++)
                {
                    path = j == 0 ? parts[j] : path + "/" + parts[j];
                }

                out.add(path);
            }
        }

        List<String> sorted = new ArrayList<>(out);

        Collections.sort(sorted);

        return sorted;
    }

    public List<String> tags()
    {
        Set<String> out = new LinkedHashSet<>();

        for (PresetEntry entry : this.entries.values())
        {
            out.addAll(entry.tags);
        }

        List<String> sorted = new ArrayList<>(out);

        Collections.sort(sorted);

        return sorted;
    }

    private static boolean matchesCategory(String entryCategory, String filterCategory)
    {
        if (filterCategory.isEmpty())
        {
            return entryCategory == null || entryCategory.isEmpty();
        }

        return filterCategory.equals(entryCategory) || (entryCategory != null && entryCategory.startsWith(filterCategory + "/"));
    }

    /** Counts presets in a category subtree (or root only when category is empty). */
    public int countInCategoryTree(String category)
    {
        if (category == null)
        {
            return 0;
        }

        int count = 0;

        for (PresetEntry entry : this.entries.values())
        {
            if (matchesCategory(entry.category, category))
            {
                count += 1;
            }
        }

        return count;
    }

    /** Counts presets that use the given category exactly. */
    public int countInCategory(String category)
    {
        int count = 0;

        for (PresetEntry entry : this.entries.values())
        {
            if (entry.category.equals(category))
            {
                count += 1;
            }
        }

        return count;
    }

    /* ------------------------------------------------------------ modify / remove */

    public PresetEntry duplicate(String id)
    {
        return this.duplicate(id, " (副本)");
    }

    /** Duplicate with a caller-localized suffix. */
    public PresetEntry duplicate(String id, String copySuffix)
    {
        PresetEntry source = this.entries.get(id);

        if (source == null)
        {
            return null;
        }

        PresetEntry copy = source.copy();

        copy.id = "";
        copy.name = source.name + (copySuffix == null ? "" : copySuffix);
        copy.usageCount = 0;
        copy.lastUsedAt = 0L;

        return this.create(copy);
    }

    /** Removes a preset from the library, keeping the file in the trash folder. */
    public boolean delete(String id)
    {
        PresetEntry entry = this.entries.get(id);

        if (entry == null)
        {
            return false;
        }

        File file = this.fileOf(id);

        if (file.isFile())
        {
            long stamp = System.currentTimeMillis();

            try
            {
                for (int seq = 0; ; seq++)
                {
                    String name = seq == 0
                        ? id + "-" + stamp + ".json"
                        : id + "-" + stamp + "-" + seq + ".json";
                    File trash = new File(this.trashDir, name);

                    try
                    {
                        Files.move(file.toPath(), trash.toPath());

                        break;
                    }
                    catch (java.nio.file.FileAlreadyExistsException collision)
                    {
                        /* Next suffix. */
                    }
                }
            }
            catch (IOException e)
            {
                LOGGER.warn("Could not move preset {} to trash; keeping it in the library", id, e);

                return false;
            }
        }

        this.entries.remove(id);
        this.notifyListeners();

        return true;
    }

    /** Records a successful apply; does not create a history revision. */
    public void touch(String id)
    {
        PresetEntry entry = this.entries.get(id);

        if (entry == null)
        {
            return;
        }

        int oldUsage = entry.usageCount;
        long oldLastUsed = entry.lastUsedAt;

        entry.usageCount += 1;
        entry.lastUsedAt = System.currentTimeMillis();

        /* Write without bumping updatedAt, so "recently edited" sorting stays about edits. */
        long updated = entry.updatedAt;

        if (this.write(entry, false))
        {
            entry.updatedAt = updated;
        }
        else
        {
            entry.usageCount = oldUsage;
            entry.lastUsedAt = oldLastUsed;
            entry.updatedAt = updated;
        }
    }

    /** Number of earlier revisions kept for a preset. */
    public int historyCount(String id)
    {
        File dir = new File(this.historyDir, id);
        File[] files = dir.listFiles();

        return files == null ? 0 : files.length;
    }

    /* ------------------------------------------------------------ import / export */

    /**
     * Reads one exported file and adds it under a fresh id. Accepts both this addon's preset files
     * and BBS's own replay presets ({@code {"replays": [...]}}, as saved by the replay list's
     * "Presets" action or copied via "Copy replay"); the latter become character presets.
     */
    public PresetEntry importFile(File file) throws IOException
    {
        return this.importFile(file, "");
    }

    /**
     * @param folder relative folder inside the imports directory the file was found in; becomes the
     *               preset's category when it has none (BBS replay presets keep their folders, so
     *               copying a whole BBS {@code presets/replays} tree keeps its structure)
     */
    public PresetEntry importFile(File file, String folder) throws IOException
    {
        /* Resolve BBS's clip factory lazily inside the BBS-clip branch so importing replay or addon
         * presets never initializes BBSMod (and works on a plain JVM). */
        return this.importFile(file, folder, null);
    }

    /** Factory-injected overload of {@link #importFile(File, String)} (headless tests). */
    public PresetEntry importFile(File file, String folder, IFactory<Clip, ClipFactoryData> clipFactory) throws IOException
    {
        BaseType type = DataToString.read(file);

        if (type == null || !type.isMap())
        {
            throw new IOException("not a map");
        }

        MapType map = type.asMap();
        String baseName = file.getName().replaceFirst("(?i)\\.json$", "");
        PresetEntry entry;

        if (PresetEntry.FORMAT.equals(map.getString("format", "")))
        {
            entry = PresetEntry.fromData(map);
        }
        else if (BbsReplayPresets.isBbsReplayPreset(map))
        {
            entry = BbsReplayPresets.toCharacterPreset(map, baseName);
        }
        else if (BbsClipPresets.isBbsClipsPreset(map))
        {
            entry = BbsClipPresets.toPresetEntry(map, baseName, clipFactory != null ? clipFactory : BBSMod.getFactoryCameraClips());
        }
        else
        {
            throw new IllegalArgumentException("Not a Movable Camera preset, a BBS replay preset or a BBS clip preset.");
        }

        entry.id = "";
        entry.usageCount = 0;
        entry.lastUsedAt = 0L;

        if (entry.name.isEmpty())
        {
            entry.name = baseName;
        }

        if (entry.category.isEmpty() && folder != null && !folder.isEmpty())
        {
            entry.category = folder;
        }

        PresetEntry created = this.create(entry);

        if (created == null)
        {
            throw new IOException("Failed to write imported preset to disk: " + entry.name);
        }

        return created;
    }

    /**
     * Pulls presets saved by BBS's own dialogs ({@code presets/replays/*.json} from the replay
     * list's Presets dialog and {@code presets/clips/*.json} from the camera timeline's Presets
     * dialog) into this addon's library. Source files in BBS's folders are never moved or deleted,
     * sub-folders become categories, and files already imported once (tracked by {@code source})
     * are skipped so pressing the button twice does not create duplicates. Files that cannot be
     * converted (e.g. a character-referenced camera layer saved without its characters) are counted
     * in {@code skippedCount[0]} if provided, and skipped without aborting the batch.
     */
    public List<PresetEntry> importBbsPresets(File replaysDir, File clipsDir, IFactory<Clip, ClipFactoryData> clipFactory, int[] skippedCount)
    {
        return this.importBbsPresets(replaysDir, clipsDir, clipFactory, skippedCount, null);
    }

    /** Overload reporting concrete skip reasons (file: reason) for UI feedback instead of a bare count. */
    public List<PresetEntry> importBbsPresets(File replaysDir, File clipsDir, IFactory<Clip, ClipFactoryData> clipFactory, int[] skippedCount, List<String> failureReasonsOut)
    {
        List<PresetEntry> imported = new ArrayList<>();
        int[] skipped = skippedCount != null ? skippedCount : new int[1];

        skipped[0] = 0;

        this.collectBbsNative(replaysDir, replaysDir, true, clipFactory, imported, skipped, failureReasonsOut);
        this.collectBbsNative(clipsDir, clipsDir, false, clipFactory, imported, skipped, failureReasonsOut);

        return imported;
    }

    private void collectBbsNative(File root, File dir, boolean replays, IFactory<Clip, ClipFactoryData> clipFactory, List<PresetEntry> imported, int[] skipped, List<String> failureReasonsOut)
    {
        if (root == null || dir == null || !dir.isDirectory())
        {
            return;
        }

        File[] files = dir.listFiles();

        if (files == null)
        {
            return;
        }

        java.util.Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));

        for (File file : files)
        {
            if (file.getName().startsWith("."))
            {
                continue;
            }

            if (file.isDirectory())
            {
                this.collectBbsNative(root, file, replays, clipFactory, imported, skipped, failureReasonsOut);
                continue;
            }

            if (!file.isFile() || !file.getName().toLowerCase(Locale.ROOT).endsWith(".json"))
            {
                continue;
            }

            String relPath = root.toURI().relativize(file.toURI()).getPath();
            String sourceKey = "BBS preset: " + (replays ? "replays/" : "clips/") + relPath;

            if (this.hasSource(sourceKey))
            {
                continue;
            }

            String folder = root.toURI().relativize(file.getParentFile().toURI()).getPath().replaceAll("/$", "");
            String baseName = file.getName().replaceFirst("(?i)\\.json$", "");

            try
            {
                BaseType type = DataToString.read(file);

                if (type == null || !type.isMap())
                {
                    skipped[0] += 1;
                    noteBbsFailure(failureReasonsOut, file.getName(), "not a data map");
                    continue;
                }

                MapType map = type.asMap();
                PresetEntry entry;

                if (replays && BbsReplayPresets.isBbsReplayPreset(map))
                {
                    entry = BbsReplayPresets.toCharacterPreset(map, baseName);
                }
                else if (!replays && BbsClipPresets.isBbsClipsPreset(map))
                {
                    entry = BbsClipPresets.toPresetEntry(map, baseName, clipFactory);
                }
                else
                {
                    skipped[0] += 1;
                    noteBbsFailure(failureReasonsOut, file.getName(), "unrecognized preset format");
                    continue;
                }

                entry.source = sourceKey;

                if (entry.category.isEmpty() && !folder.isEmpty())
                {
                    entry.category = folder;
                }

                PresetEntry created = this.create(entry);

                if (created == null)
                {
                    skipped[0] += 1;
                    noteBbsFailure(failureReasonsOut, file.getName(), "disk write failed");
                }
                else
                {
                    imported.add(created);
                }
            }
            catch (Exception e)
            {
                skipped[0] += 1;
                noteBbsFailure(failureReasonsOut, file.getName(), e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                LOGGER.warn("Skipping BBS preset {}: {}", file.getName(), e.getMessage());
            }
        }
    }

    private static void noteBbsFailure(List<String> sink, String fileName, String reason)
    {
        if (sink != null)
        {
            sink.add(fileName + ": " + reason);
        }
    }

    private boolean hasSource(String sourceKey)
    {
        for (PresetEntry entry : this.entries.values())
        {
            if (sourceKey.equals(entry.source))
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Imports every {@code *.json} file sitting in the imports folder (recursively; sub-folders
     * become categories) and moves the consumed files into {@code imports/imported/}.
     */
    public List<PresetEntry> importFromFolder()
    {
        return this.importFromFolder(null);
    }

    /** Imports from imports/ and appends per-file failure messages (file: reason) to errorsOut when non-null. */
    public List<PresetEntry> importFromFolder(List<String> errorsOut)
    {
        List<PresetEntry> imported = new ArrayList<>();

        this.collectImports(this.importsDir, "", new File(this.importsDir, "imported"), imported, errorsOut);

        if (!imported.isEmpty())
        {
            this.notifyListeners();
        }

        return imported;
    }

    private void collectImports(File dir, String relative, File doneRoot, List<PresetEntry> imported, List<String> errorsOut)
    {
        File[] files = dir.listFiles();

        if (files == null)
        {
            return;
        }

        for (File file : files)
        {
            if (file.isDirectory())
            {
                if (relative.isEmpty() && "imported".equals(file.getName()))
                {
                    continue;
                }

                this.collectImports(file, relative.isEmpty() ? file.getName() : relative + "/" + file.getName(), doneRoot, imported, errorsOut);

                continue;
            }

            if (!file.isFile() || !file.getName().toLowerCase(Locale.ROOT).endsWith(".json"))
            {
                continue;
            }

            String relKey = relative.isEmpty() ? file.getName() : relative + "/" + file.getName();
            String fileHash;

            try
            {
                fileHash = ImportSourceMarker.sha256Hex(file);
            }
            catch (Exception hashFailed)
            {
                LOGGER.warn("Could not read source file {} for import identity: {}", file.getName(), hashFailed.toString());

                if (errorsOut != null)
                {
                    errorsOut.add(file.getName() + ": could not read source file for import identity (" + hashFailed.getMessage() + ")");
                }

                continue;
            }

            PresetEntry existingMatch = this.findImportMarkerEntry(relKey, fileHash, true);

            if (existingMatch != null)
            {
                ImportSourceMarker marker = ImportSourceMarker.parse(existingMatch.source);

                if (marker != null && marker.archived && !marker.legacy)
                {
                    /* Already archived & imported with identical path and content. */
                    continue;
                }

                /* Same file still awaiting archive: retry archiving only, never create a duplicate preset. */
                this.retryArchiveOnly(existingMatch, file, relKey, relative, doneRoot, fileHash, errorsOut);

                continue;
            }

            try
            {
                PresetEntry entry = this.importFile(file, relative);

                File done = this.moveToArchive(file, doneRoot, relative);

                if (done != null)
                {
                    PresetEntry marked = entry.copy();

                    marked.source = ImportSourceMarker.of(relKey, fileHash, true).encode();

                    if (this.save(marked))
                    {
                        imported.add(marked);
                    }
                    else
                    {
                        imported.add(entry);

                        if (errorsOut != null)
                        {
                            errorsOut.add(file.getName() + ": imported and archived, but saving the source marker failed (save returned false)");
                        }
                    }
                }
                else
                {
                    /* Preset created, archive failed: persist a content-hash pending marker on a copy so
                     * disk and memory stay consistent only if the marker save actually succeeded. */
                    PresetEntry marked = entry.copy();

                    marked.source = ImportSourceMarker.of(relKey, fileHash, false).encode();

                    String reason = "imported, but archiving the source failed (archiving failed; source kept for retry)";

                    if (!this.save(marked))
                    {
                        if (errorsOut != null)
                        {
                            errorsOut.add(file.getName() + ": " + reason + "; additionally saving the source marker failed (save returned false)");
                        }

                        imported.add(entry);
                    }
                    else
                    {
                        if (errorsOut != null)
                        {
                            errorsOut.add(file.getName() + ": " + reason);
                        }

                        imported.add(marked);
                    }
                }
            }
            catch (Exception e)
            {
                LOGGER.warn("Could not import {}: {}", file.getName(), e.getMessage());

                if (errorsOut != null)
                {
                    errorsOut.add(file.getName() + ": " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                }
            }
        }
    }

    /**
     * Finds an existing entry tracking {@code relKey}: exact non-legacy content-hash match first,
     * then (when {@code allowLegacy} is true) a legacy path-only marker for upgrade.
     */
    private PresetEntry findImportMarkerEntry(String relKey, String fileHash, boolean allowLegacy)
    {
        PresetEntry legacyFallback = null;

        for (PresetEntry entry : this.entries.values())
        {
            ImportSourceMarker marker = ImportSourceMarker.parse(entry.source);

            if (marker == null || !relKey.equals(marker.relativePath))
            {
                continue;
            }

            if (marker.legacy)
            {
                if (allowLegacy && legacyFallback == null)
                {
                    legacyFallback = entry;
                }

                continue;
            }

            if (marker.matches(relKey, fileHash))
            {
                return entry;
            }
        }

        return legacyFallback;
    }

    /** Retries archiving a previously unarchived source file without creating another preset. */
    private void retryArchiveOnly(PresetEntry existing, File file, String relKey, String relative, File doneRoot, String fileHash, List<String> errorsOut)
    {
        File done = this.moveToArchive(file, doneRoot, relative);

        PresetEntry marked = existing.copy();

        marked.source = ImportSourceMarker.of(relKey, fileHash, done != null).encode();

        if (done != null)
        {
            if (!this.save(marked) && errorsOut != null)
            {
                errorsOut.add(file.getName() + ": archived on retry, but saving the updated source marker failed (save returned false)");
            }

            return;
        }

        if (!this.save(marked) && errorsOut != null)
        {
            errorsOut.add(file.getName() + ": archiving retry failed, and saving the source marker also failed (save returned false)");
        }

        if (errorsOut != null)
        {
            errorsOut.add(file.getName() + ": still pending archive (archiving retry failed; will retry on next import)");
        }
    }

    /**
     * Moves a consumed source file into a unique (never overwriting) location under {@code doneRoot}.
     * Returns the target file on success, or null on any failure (mkdir/move), leaving source untouched.
     */
    private File moveToArchive(File source, File doneRoot, String relative)
    {
        try
        {
            File done = uniqueArchiveTarget(doneRoot, relative, source.getName());
            File parent = done.getParentFile();

            if (parent != null && !parent.isDirectory() && !parent.mkdirs())
            {
                return null;
            }

            Files.move(source.toPath(), done.toPath());

            return done.isFile() ? done : null;
        }
        catch (Exception archiveFailed)
        {
            LOGGER.warn("Could not archive source file {}: {}", source.getName(), archiveFailed.toString());

            return null;
        }
    }

    /** First free archive path under {@code doneRoot}, adding -1, -2, ... before the extension. */
    static File uniqueArchiveTarget(File doneRoot, String relative, String fileName)
    {
        File dir = relative.isEmpty() ? doneRoot : new File(doneRoot, relative);
        File candidate = new File(dir, fileName);

        if (!candidate.exists())
        {
            return candidate;
        }

        String stem = fileName;
        String ext = "";

        if (fileName.toLowerCase(Locale.ROOT).endsWith(".json"))
        {
            stem = fileName.substring(0, fileName.length() - 5);
            ext = ".json";
        }

        for (int i = 1; ; i++)
        {
            File next = new File(dir, stem + "-" + i + ext);

            if (!next.exists())
            {
                return next;
            }
        }
    }

    /** Writes a preset to {@code exports/<name>-<id>.json} and returns the file. */
    public File export(String id)
    {
        PresetEntry entry = this.entries.get(id);

        if (entry == null)
        {
            return null;
        }

        return this.writeExport(entry, entry.toData(), "");
    }

    /**
     * Writes the bundled characters of a preset to {@code exports/<name>-<id>.replay.json} as a
     * plain BBS replay preset ({@code {"replays": [...]}}) that BBS's own replay list can paste.
     * Positions are the preset's relative coordinates (preset origin at 0,0,0).
     */
    public File exportBbsReplay(String id)
    {
        PresetEntry entry = this.entries.get(id);

        if (entry == null)
        {
            return null;
        }

        MapType data = BbsReplayPresets.exportReplayPreset(entry);

        if (data == null)
        {
            return null;
        }

        return this.writeExport(entry, data, ".replay");
    }

    private File writeExport(PresetEntry entry, MapType data, String suffix)
    {
        this.exportsDir.mkdirs();

        String safeName = entry.name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();

        if (safeName.isEmpty())
        {
            safeName = "preset";
        }

        if (safeName.length() > 48)
        {
            safeName = safeName.substring(0, 48);
        }

        File file = new File(this.exportsDir, safeName + "-" + entry.id + suffix + ".json");

        if (!DataToString.writeSilently(file, data, true))
        {
            return null;
        }

        return file;
    }
}
