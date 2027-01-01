package com.movablecamera.client.world;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Only direct children of this instance's saves directory are eligible for automatic loading. */
final class WorldSelections
{
    private static final Gson JSON = new Gson();
    private static final long MIB = 1L << 20;
    private final Path file;
    private final Set<String> selected = new LinkedHashSet<>();
    private Map<String, WorldKey> hotkeys = Map.of();
    private final Map<WorldKey, String> targets = new HashMap<>();
    private boolean automatic = true;
    private boolean autoVoxy = true;

    private record Preferences(boolean automatic, boolean autoVoxy, Set<String> worlds, Map<String, WorldKey> hotkeys) {}

    WorldSelections(Path file)
    {
        this.file = file;
    }

    static boolean valid(String id)
    {
        if (id == null || id.isBlank() || id.equals(".") || id.equals("..") || id.contains("/") || id.contains("\\") || id.contains(":"))
            return false;
        try
        {
            Path path = Path.of(id);
            return !path.isAbsolute() && path.getNameCount() == 1 && id.equals(path.toString());
        }
        catch (InvalidPathException invalid) { return false; }
    }

    void read() throws IOException
    {
        if (Files.notExists(this.file)) return;
        try
        {
            var value = JsonParser.parseString(Files.readString(this.file));
            // 1.8 stored the selected folder names as a bare JSON array.
            var data = value.isJsonObject() ? value.getAsJsonObject() : null;
            String[] ids = JSON.fromJson(data == null ? value : data.get("worlds"), String[].class);
            if (ids == null) throw new IOException("Invalid automatic world selection");
            boolean automatic = data == null || !data.has("automatic") || data.get("automatic").getAsBoolean();
            Map<String, WorldKey> keys = new LinkedHashMap<>();
            if (data != null && data.has("hotkeys") && data.get("hotkeys").isJsonObject())
            {
                for (var entry : data.getAsJsonObject("hotkeys").entrySet())
                {
                    if (!valid(entry.getKey()) || !entry.getValue().isJsonObject()) continue;
                    try
                    {
                        var valueKey = entry.getValue().getAsJsonObject();
                        if (!valueKey.has("code") || !valueKey.has("modifiers")) continue;
                        WorldKey key = JSON.fromJson(valueKey, WorldKey.class);
                        if (key.valid()) keys.put(entry.getKey(), key);
                    }
                    catch (JsonParseException | IllegalArgumentException ignored) { /* Keep unrelated preferences. */ }
                }
            }
            this.autoVoxy = data == null || !data.has("autoVoxy") || data.get("autoVoxy").getAsBoolean();
            this.automatic = automatic;
            this.selected.clear();
            for (String id : ids) if (valid(id)) this.selected.add(id);
            this.index(keys);
        }
        catch (JsonParseException | IllegalStateException | UnsupportedOperationException error)
        {
            throw new IOException("Invalid automatic world selection", error);
        }
    }

    Set<String> ids()
    {
        return java.util.Collections.unmodifiableSet(this.selected);
    }

    private void index(Map<String, WorldKey> keys)
    {
        this.hotkeys = Map.copyOf(keys);
        this.targets.clear();
        // Ambiguous mappings in a manually edited file stay visible but cannot initiate a transfer.
        keys.forEach((id, key) -> this.targets.merge(key, id, (first, duplicate) -> ""));
    }

    Map<String, WorldKey> hotkeys()
    {
        return this.hotkeys;
    }

    String target(WorldKey key)
    {
        String id = this.targets.get(key);
        return id == null || id.isEmpty() ? null : id;
    }

    String conflict(String id, WorldKey key)
    {
        for (var entry : this.hotkeys.entrySet())
            if (!entry.getKey().equals(id) && entry.getValue().equals(key)) return entry.getKey();
        return null;
    }

    void bind(String id, WorldKey key) throws IOException
    {
        if (!valid(id) || key != null && (!key.valid() || this.conflict(id, key) != null))
            throw new IOException("Invalid or conflicting shortcut");
        var keys = new LinkedHashMap<>(this.hotkeys);
        if (key == null) keys.remove(id);
        else keys.put(id, key);
        this.write(new LinkedHashSet<>(this.selected), this.automatic, this.autoVoxy, keys);
    }

    void resetBindings() throws IOException
    {
        if (!this.hotkeys.isEmpty())
            this.write(new LinkedHashSet<>(this.selected), this.automatic, this.autoVoxy, Map.of());
    }

    boolean automatic()
    {
        return this.automatic;
    }

    void setAutomatic(boolean enabled) throws IOException
    {
        this.write(new LinkedHashSet<>(this.selected), enabled, this.autoVoxy, this.hotkeys);
    }

    boolean autoVoxy()
    {
        return this.autoVoxy;
    }

    void setAutoVoxy(boolean enabled) throws IOException
    {
        this.write(new LinkedHashSet<>(this.selected), this.automatic, enabled, this.hotkeys);
    }

    void toggle(String id) throws IOException
    {
        if (!valid(id)) throw new IOException("Invalid world name");
        Set<String> next = new LinkedHashSet<>(this.selected);
        if (!next.remove(id)) next.add(id);
        this.write(next, this.automatic, this.autoVoxy, this.hotkeys);
    }

    private void write(Set<String> next, boolean automatic, boolean autoVoxy, Map<String, WorldKey> keys) throws IOException
    {
        Files.createDirectories(this.file.getParent());
        Path temp = Files.createTempFile(this.file.getParent(), "worlds-", ".tmp");
        try
        {
            Files.writeString(temp, JSON.toJson(new Preferences(automatic, autoVoxy, next, keys)));
            Files.move(temp, this.file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            this.automatic = automatic;
            this.autoVoxy = autoVoxy;
            this.selected.clear();
            this.selected.addAll(next);
            this.index(keys);
        }
        finally { Files.deleteIfExists(temp); }
    }

    static long headroom()
    {
        Runtime vm = Runtime.getRuntime();
        return vm.maxMemory() - vm.totalMemory() + vm.freeMemory();
    }

    static boolean warn(int count, long headroom)
    {
        return count >= 3 || headroom < (384L + count * 384L) * MIB;
    }

    static int radius(int viewDistance, long headroom)
    {
        int budget = headroom >= 2048 * MIB ? 4 : headroom >= 1024 * MIB ? 3 : 2;
        return Math.max(1, Math.min(viewDistance, budget));
    }

    static boolean retainSpawn(int otherWorlds, long headroom)
    {
        // Increase the reserve as the queue grows, instead of dropping spawn outright
        // as soon as the user adds a third save.
        return headroom >= (1536L + Math.max(0, otherWorlds - 1) * 256L) * MIB;
    }

    boolean primeSpawn(String id, int otherWorlds, long headroom)
    {
        return otherWorlds <= 2 && headroom >= (2048L << 20) && this.hotkeys.containsKey(id);
    }
}
