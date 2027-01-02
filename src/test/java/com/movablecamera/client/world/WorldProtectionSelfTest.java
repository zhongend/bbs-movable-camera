package com.movablecamera.client.world;

import com.mojang.datafixers.DSL;
import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;
import com.sun.nio.file.ExtendedOpenOption;
import net.minecraft.SharedConstants;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.search.ReloadableSearchProvider;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtDouble;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtString;
import net.minecraft.util.Util;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.level.storage.LevelStorage;
import net.minecraft.world.level.storage.SessionLock;
import net.minecraft.world.storage.StorageIoWorker;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntConsumer;
import java.util.zip.ZipFile;

/** Real vanilla NBT and session locks in an isolated temporary saves tree. No game launch. */
public final class WorldProtectionSelfTest
{
    private static final IntConsumer IGNORE = percent -> {};

    public static void main(String[] args) throws Exception
    {
        SharedConstants.createGameVersion();
        Path temp = Files.createTempDirectory("world-switch-test-").toRealPath();
        try
        {
            preloadWrites(temp);
            preloadPacks(temp);
            CheckpointWritesTest.run(temp);
            FilmTransitionTest.run(temp);
            selectionAndLanding(temp);
            directKeys(temp);
            landingOrderAndPause();
            hotClientWork();
            stableRecovery();
            pauseCheckpoint(temp);
            parallelReadback(temp);
            WorldSlot live = new WorldSlot();
            live.observe(CompletableFuture.completedFuture(null));
            live.checkStorage();
            live.observe(CompletableFuture.failedFuture(new IOException("simulated asynchronous region write failure")));
            rejected(live::checkStorage);
            Path saves = temp.resolve("saves");
            Path backups = temp.resolve("backups");
            LevelStorage storage = new LevelStorage(saves, backups, LevelStorage.createSymlinkFinder(temp.resolve("allowed")), null);
            Path current = world(saves, "A");
            Path target = world(saves, "B 场景");
            Path broken = Files.createDirectory(saves.resolve("broken"));
            Files.writeString(broken.resolve("level.dat"), "damaged");
            Files.copy(target.resolve("level.dat"), broken.resolve("level.dat_old"));
            var entries = WorldProtection.list(storage, current, Set.of());
            require(entries.size() == 2 && entries.stream().noneMatch(e -> e.id().equals("A")), "exclude current");
            require(entries.stream().filter(e -> e.issue() == null).map(WorldProtection.Entry::id).toList().equals(java.util.List.of("B 场景")), "read-only list");
            require(Files.readString(broken.resolve("level.dat")).equals("damaged"), "never restore over broken save");
            rejected(() -> WorldBackup.resolve(saves, "../saves/A"));
            rejected(() -> WorldBackup.resolve(saves, target.toString()));
            rejected(() -> WorldBackup.resolve(saves, "missing"));
            rejected(() -> WorldBackup.create(target, current, IGNORE));
            rejected(() -> WorldBackup.create(target, saves.resolve("unintended"), IGNORE));
            require(!Files.exists(saves.resolve("unintended")), "invalid destination must not create a save");
            Path film = Files.createDirectories(target.resolve("bbs/films/第一幕")).resolve("shot.dat");
            Files.writeString(film, "original project");
            try (SessionLock lock = SessionLock.create(target))
            {
                require(WorldProtection.list(storage, current, Set.of()).stream().noneMatch(e -> e.issue() == null), "respect lock");
                require(WorldProtection.list(storage, current, Set.of("B 场景")).stream().anyMatch(e -> e.issue() == null), "show owned server");
                voxyBackup(target, backups, film);
                Path first = WorldBackup.create(target, backups, IGNORE);
                Files.writeString(film, "new version");
                Path second = WorldBackup.create(target, backups, IGNORE);
                require(!first.equals(second) && lock.isValid(), "keep snapshots and lock");
                try (ZipFile zip = new ZipFile(first.toFile()))
                {
                    require(zip.getEntry("B 场景/session.lock") == null, "exclude session lock");
                    var entry = zip.getEntry("B 场景/bbs/films/第一幕/shot.dat");
                    require(Arrays.equals(zip.getInputStream(entry).readAllBytes(), "original project".getBytes()), "preserve nested film");
                }
                Files.write(second, new byte[] { 0, 1 });
                rejected(() -> WorldBackup.verify(second, "B 场景", IGNORE, 1));
                require(Files.readString(film).equals("new version"), "backup failure cannot change source");
                snapshots(target, backups, film);
            }
            require(!SessionLock.isLocked(target), "released session");
            Files.move(target.resolve("level.dat"), target.resolve("level.dat_old"));
            rejected(() -> WorldBackup.create(target, backups, IGNORE));
            try (var files = Files.list(backups))
            {
                require(files.noneMatch(file -> file.toString().endsWith(".part")), "temporary archive leaked");
            }
            System.out.println("World protection checks passed.");
        }
        finally
        {
            Util.shutdownExecutors();
            try (var paths = Files.walk(temp))
            {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private static void preloadPacks(Path temp) throws Exception
    {
        Path saves = temp.resolve("pack-saves");
        Path backups = Files.createDirectory(temp.resolve("pack-backups"));
        // Same-version fixtures: use the real summary reader without initializing all game migrations.
        LevelStorage storage = new LevelStorage(saves, backups, LevelStorage.createSymlinkFinder(temp.resolve("allowed")), new DataFixer()
        {
            public <T> Dynamic<T> update(DSL.TypeReference type, Dynamic<T> input, int from, int to)
            {
                require(from == to, "only current-version levels in pack fixtures");
                return input;
            }

            public Schema getSchema(int versionKey) { throw new AssertionError("unexpected migration"); }
        });
        Path current = world(saves, "source");
        Set<String> active = Set.of("vanilla", "fabric");
        for (String id : List.of("external", "resources", "subset"))
        {
            Path path = world(saves, id);
            Path file = path.resolve("level.dat");
            NbtCompound root = NbtIo.readCompressed(file.toFile());
            NbtCompound data = root.getCompound("Data");
            data.putInt("version", 19133);
            NbtList enabled = new NbtList();
            enabled.add(NbtString.of("vanilla"));
            if (id.equals("external")) enabled.add(NbtString.of("file/custom.zip"));
            NbtCompound packs = new NbtCompound();
            packs.put("Enabled", enabled);
            packs.put("Disabled", new NbtList());
            data.put("DataPacks", packs);
            NbtIo.writeCompressed(root, file.toFile());
            if (id.equals("resources")) Files.createFile(path.resolve("resources.zip"));
            byte[] original = Files.readAllBytes(file);
            if (!id.equals("subset"))
            {
                try (var unexpected = new WorldProtection.Target(storage, current, id, active,
                    p -> { throw new AssertionError("started incompatible backup"); }))
                {
                    throw new AssertionError("accepted incompatible preload: " + id);
                }
                catch (WorldProtection.Blocked blocked) { require("packs".equals(blocked.getMessage()), "pack rejection reason"); }
                require(!SessionLock.isLocked(path), "rejected preload releases session");
                try (var children = Files.list(backups)) { require(children.findAny().isEmpty(), "rejected preload wrote backup"); }
            }
            try (var target = new WorldProtection.Target(storage, current, id, id.equals("subset") ? active : null, IGNORE))
            {
                require(WorldBackup.available(target.backup), "cold load and possible subset must retain backup");
                Files.delete(target.backup);
            }
            require(!SessionLock.isLocked(path) && Arrays.equals(original, Files.readAllBytes(file)), "pack preflight leaves save intact");
        }
        System.out.println("Preload pack preflight, lock release and cold backup checks passed.");
    }

    private static void voxyBackup(Path world, Path backups, Path film) throws IOException
    {
        String storage = "voxy/0123456789abcdef0123456789abcdef/storage";
        Path database = Files.createDirectories(world.resolve(storage));
        Path lock = Files.writeString(database.resolve("LOCK"), "owned by Voxy");
        Files.writeString(database.resolve("CURRENT"), "MANIFEST-000001");
        Files.writeString(database.resolve("000001.sst"), "live data");
        Files.writeString(world.resolve("voxy/config.json"), "{}");
        Files.writeString(Files.createDirectories(world.resolve("bbs/films").resolve(storage)).resolve("LOCK"), "project");
        Files.writeString(Files.createDirectories(world.resolve("region")).resolve("r.0.0.mca"), "region");

        boolean windows = System.getProperty("os.name").startsWith("Windows");
        try (FileChannel held = windows
            ? FileChannel.open(lock, StandardOpenOption.WRITE, ExtendedOpenOption.NOSHARE_READ)
            : FileChannel.open(lock, StandardOpenOption.WRITE))
        {
            if (windows) rejected(() -> Files.readAllBytes(lock));
            try (ZipFile zip = new ZipFile(WorldBackup.create(world, backups, IGNORE).toFile()))
            {
                String root = world.getFileName() + "/";
                require(zip.stream().noneMatch(entry -> entry.getName().startsWith(root + storage + "/")), "partial Voxy database");
                require(zip.getEntry(root + "voxy/config.json") != null, "keep Voxy settings");
                require(zip.getEntry(root + "bbs/films/" + storage + "/LOCK") != null, "keep same-named BBS files");
                require(zip.getEntry(root + "region/r.0.0.mca") != null, "keep world regions");
            }
            require(held.isOpen(), "Voxy still owns its lock");
        }
        require(Files.readString(lock).equals("owned by Voxy"), "preserve Voxy lock");
        if (windows)
        {
            try (FileChannel held = FileChannel.open(film, StandardOpenOption.WRITE, ExtendedOpenOption.NOSHARE_READ))
            {
                rejected(() -> WorldBackup.create(world, backups, IGNORE));
            }
            require(Files.readString(film).equals("original project"), "preserve locked film");
        }
    }

    private static void selectionAndLanding(Path temp) throws IOException
    {
        Path file = temp.resolve("config/worlds.json");
        WorldSelections choices = new WorldSelections(file);
        choices.toggle("场景 A");
        choices.toggle("B");
        WorldSelections reopened = new WorldSelections(file);
        reopened.read();
        require(reopened.ids().equals(Set.of("场景 A", "B")), "remember multiple saves");
        reopened.toggle("B");
        rejected(() -> reopened.toggle("../outside"));
        choices.read();
        require(choices.ids().equals(Set.of("场景 A")), "persist deselection");
        Files.writeString(file, "[\"旧世界\",\"../outside\",\"B\"]");
        choices.read();
        require(choices.automatic() && choices.autoVoxy() && choices.ids().equals(Set.of("旧世界", "B")), "upgrade 1.8 preferences safely");
        Files.writeString(file, "{\"automatic\":true,\"worlds\":[\"旧世界\",\"B\"]}");
        choices.read();
        require(choices.autoVoxy(), "enable automatic Voxy recovery on upgrade from 1.11");
        choices.setAutoVoxy(false);
        choices.setAutomatic(false);
        choices.toggle("C");
        reopened.read();
        require(!reopened.automatic() && reopened.ids().equals(Set.of("旧世界", "B", "C")), "disabled keeps the hot list");
        reopened.setAutomatic(true);
        choices.read();
        require(choices.automatic() && choices.ids().size() == 3, "restore remembered selection");
        require(!choices.autoVoxy(), "manual Voxy preference remains independent");
        choices.setAutoVoxy(true);
        reopened.read();
        require(reopened.autoVoxy() && reopened.ids().equals(choices.ids()), "Voxy recovery preserves selected worlds");
        require(WorldSelections.retainSpawn(2, 2048L << 20), "retain recent spawn with a third world");
        require(!WorldSelections.retainSpawn(2, 900L << 20), "avoid retention under memory pressure");
        require(WorldSelections.warn(3, 8096L << 20) && WorldSelections.warn(1, 500L << 20), "memory warning");
        require(!WorldSelections.warn(1, 4096L << 20), "normal memory budget");
        require(WorldSelections.radius(12, 700L << 20) == 2 && WorldSelections.radius(12, 4096L << 20) == 4, "adaptive radius");

        var position = new NbtList();
        position.add(NbtDouble.of(-0.2));
        position.add(NbtDouble.of(66));
        position.add(NbtDouble.of(32.5));
        var player = new NbtCompound();
        player.put("Pos", position);
        player.putString("Dimension", "minecraft:the_nether");
        var landing = LandingArea.location(player, 1234, 994);
        require(landing.equals(new LandingArea.Location("minecraft:the_nether", -1, 2)), "dimension and negative chunk");
        require(LandingArea.location(null, -17, 16).x() == -2, "new player spawn");
        var controller = new WorldSwitcher();
        WorldJob ready = new WorldJob("ready", false);
        ready.state = WorldJob.State.READY;
        ready.preview = new WorldProtection.Entry("ready", "World", 0, null, null);
        controller.jobs.put(ready.id, ready);
        controller.jobs.put("B", new WorldJob("B", false));
        controller.jobs.put("C", new WorldJob("C", false));
        require(controller.readyCount() == 1 && controller.pendingCount() == 2, "queue summary");
        require(controller.readyJobs().equals(java.util.List.of(ready)), "quick menu only exposes ready previews");
        controller.cancelAll();
        require(controller.jobs.size() == 1 && controller.jobs.containsKey(ready.id), "cancel pending jobs independently");
    }

    private static void directKeys(Path temp) throws IOException
    {
        Path file = temp.resolve("direct/worlds.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"automatic\":false,\"autoVoxy\":true,\"worlds\":[\"场景 A\",\"B\"]}");
        WorldSelections keys = new WorldSelections(file);
        keys.read();
        require(keys.hotkeys().isEmpty(), "existing and new saves get no default key");
        WorldKey j = WorldKey.fromEvent(GLFW.GLFW_KEY_J, 0);
        WorldKey shiftJ = WorldKey.fromEvent(GLFW.GLFW_KEY_J, GLFW.GLFW_MOD_SHIFT);
        require(j != null && !j.equals(shiftJ), "exact modifier matching");
        require(j.equals(WorldKey.fromEvent(GLFW.GLFW_KEY_J, GLFW.GLFW_MOD_CAPS_LOCK)), "ignore lock flags");
        require(WorldKey.fromEvent(GLFW.GLFW_KEY_ESCAPE, 0) == null, "keep escape available");
        require(WorldKey.fromEvent(GLFW.GLFW_KEY_LEFT_ALT, 0) == null, "no modifier-only shortcut");
        require(WorldKey.isModifier(GLFW.GLFW_KEY_RIGHT_CONTROL) && WorldKey.isModifier(GLFW.GLFW_KEY_LEFT_ALT)
            && WorldKey.isModifier(GLFW.GLFW_KEY_RIGHT_SHIFT) && !WorldKey.isModifier(GLFW.GLFW_KEY_1), "wait for the main key");
        require(WorldKey.fromEvent(GLFW.GLFW_KEY_B, GLFW.GLFW_MOD_CONTROL) == null, "keep narrator shortcut");
        require(WorldKey.fromEvent(GLFW.GLFW_KEY_1, GLFW.GLFW_MOD_SUPER) == null, "do not drop a system modifier");
        require(WorldKey.fromEvent(GLFW.GLFW_KEY_F4, GLFW.GLFW_MOD_ALT) == null, "reserve window controls");
        keys.bind("场景 A", j);
        keys.bind("B", shiftJ);
        rejected(() -> keys.bind("C", j));
        rejected(() -> keys.bind("../outside", shiftJ));
        require("场景 A".equals(keys.target(j)) && "B".equals(keys.target(shiftJ)), "conflicts leave bindings intact");
        require(keys.primeSpawn("B", 2, 4096L << 20) && !keys.primeSpawn("B", 2, 600L << 20)
            && !keys.primeSpawn("C", 1, 4096L << 20), "only prime bound saves with spare memory");
        keys.setAutoVoxy(false);
        keys.toggle("其他");
        WorldSelections read = new WorldSelections(file);
        read.read();
        require(read.hotkeys().equals(keys.hotkeys()) && !read.automatic() && !read.autoVoxy(), "shortcuts survive settings changes");
        read.bind("场景 A", null);
        read.bind("B", j);
        keys.read();
        require(keys.target(shiftJ) == null && "B".equals(keys.target(j)) && keys.hotkeys().size() == 1, "clear and reassign");
        KeyBinding[] controls = {
            new KeyBinding("key.hotbar.1", GLFW.GLFW_KEY_1, KeyBinding.INVENTORY_CATEGORY),
            new KeyBinding("key.movablecamera.quick_world", GLFW.GLFW_KEY_V, KeyBinding.GAMEPLAY_CATEGORY)
        };
        WorldKey one = WorldKey.fromEvent(GLFW.GLFW_KEY_1, 0);
        WorldKey ctrl = WorldKey.fromEvent(GLFW.GLFW_KEY_1, GLFW.GLFW_MOD_CONTROL);
        WorldKey alt = WorldKey.fromEvent(GLFW.GLFW_KEY_1, GLFW.GLFW_MOD_ALT);
        WorldKey both = WorldKey.fromEvent(GLFW.GLFW_KEY_1, GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SHIFT);
        require(one.conflict(controls, 0) != null && ctrl.conflict(controls, 0) == null && alt.conflict(controls, 0) == null
            && both.conflict(controls, 0) == null, "modified shortcuts coexist with the vanilla hotbar");
        require(WorldKey.fromEvent(GLFW.GLFW_KEY_V, GLFW.GLFW_MOD_CONTROL).conflict(controls, 0) == null
            && WorldKey.fromEvent(GLFW.GLFW_KEY_V, 0).conflict(controls, 0) != null, "plain V still opens the chooser");
        keys.bind("Ctrl", ctrl);
        keys.bind("Alt", alt);
        keys.bind("Both", both);
        rejected(() -> keys.bind("Alt", ctrl));
        read.read();
        require("Ctrl".equals(read.target(ctrl)) && "Alt".equals(read.target(alt)) && read.target(one) == null
            && "Both".equals(read.target(WorldKey.fromEvent(GLFW.GLFW_KEY_1, both.modifiers() | GLFW.GLFW_MOD_NUM_LOCK))),
            "only a complete chord selects the bound save after reload");
        require("Ctrl+Shift+".equals(WorldKey.prefix(both.modifiers())), "modifier preview");
        read.resetBindings();
        keys.read();
        require(keys.hotkeys().isEmpty() && keys.target(ctrl) == null && keys.ids().equals(Set.of("场景 A", "B", "其他"))
            && !keys.automatic() && !keys.autoVoxy() && controls[0].matchesKey(GLFW.GLFW_KEY_1, 0)
            && controls[1].matchesKey(GLFW.GLFW_KEY_V, 0), "reset only world bindings, never preferences or game controls");
        Files.writeString(file, "{\"worlds\":[],\"hotkeys\":{\"A\":{\"code\":74,\"modifiers\":0},"
            + "\"B\":{\"code\":74,\"modifiers\":0},\"../outside\":{\"code\":75,\"modifiers\":0}}}");
        read.read();
        require(read.target(j) == null && read.hotkeys().size() == 2, "never guess ambiguous or unsafe targets");

        WorldSlot slot = new WorldSlot();
        var tasks = new java.util.ArrayDeque<Runnable>();
        var hold = slot.holdForSwitch(tasks::add);
        require(!hold.isDone(), "press must reach source thread before save");
        tasks.remove().run();
        require(hold.isDone() && slot.idleTick(null, () -> false), "freeze between ticks without a pause tick");
        try
        {
            slot.holdForSwitch(Runnable::run);
            throw new AssertionError("overlapping direct hold");
        }
        catch (IllegalStateException expected) {}
        slot.releaseHold();
        require(!slot.idleTick(null, () -> false), "failure releases source simulation");
        var duringTick = slot.holdForSwitch(Runnable::run);
        require(!duringTick.isDone(), "never checkpoint half a simulation tick");
        slot.finishedTick(false);
        require(duringTick.isDone() && slot.idleTick(null, () -> false), "completed tick can hand off safely");
        slot.releaseHold();
        var cancelled = slot.holdForSwitch(tasks::add);
        slot.releaseHold();
        tasks.remove().run();
        require(cancelled.isCancelled() && !slot.idleTick(null, () -> false), "stale work cannot freeze a cancelled switch");
        System.out.println("Direct shortcuts, manual assignment, conflict and server hold checks passed.");
    }

    private static void landingOrderAndPause()
    {
        ChunkPos center = new ChunkPos(-19, 47);
        for (int radius : new int[] { 0, 2, 4, 8, 16 })
        {
            ChunkPos first = new ChunkPos(center.x - radius, center.z - radius);
            Set<ChunkPos> sent = new java.util.HashSet<>();
            for (int x = -radius; x <= radius; x++)
            {
                for (int z = -radius; z <= radius; z++)
                {
                    var original = new ChunkPos(center.x + x, center.z + z);
                    var actual = LandingArea.centerFirst(first, center, original);
                    if (sent.isEmpty()) require(actual.equals(center), "landing is the first watch packet");
                    require(sent.add(actual), "chunk sent twice");
                }
            }
            require(sent.contains(first) && sent.size() == (radius * 2 + 1) * (radius * 2 + 1), "no lost chunk");
        }

        WorldSlot slot = new WorldSlot();
        slot.armPause();
        var earlyClick = slot.holdForSwitch(Runnable::run);
        require(slot.ownsHold(earlyClick) && slot.idleTick(null, () -> false), "early menu click does not wait a tick");
        slot.releaseHold();
        require(!slot.idleTick(null, () -> false), "cancelled click resumes normal pause handling");
        var duringPause = slot.holdForSwitch(Runnable::run);
        require(!duringPause.isDone() && !slot.needsPauseCatchup(true), "wait for active save, do not start a second one");
        slot.finishedTick(true);
        require(slot.ownsHold(duringPause) && !slot.ownsHold(earlyClick), "only current hold survives pause");
        slot.releaseHold();

        int[] landed = {0};
        slot.suspend();
        slot.beginLogin(false);
        slot.onLanding(() -> landed[0]++);
        slot.landed();
        require(!slot.arrivalReady() && landed[0] == 0, "chunk before position cannot finish login");
        slot.receivedPosition();
        require(!slot.arrivalReady(), "position alone cannot finish login");
        slot.landed();
        slot.landed();
        require(slot.arrivalReady() && landed[0] == 1, "only one landing event");
        slot.receivedPosition();
        require(!slot.arrivalReady(), "teleport requires a fresh collision chunk");
        System.out.println("Landing order, collision guard and fast-click pause checks passed.");
    }

    private static void hotClientWork()
    {
        WorldSlot ordinary = new WorldSlot();
        require(!ordinary.deferDistantView() && !ordinary.viewDeferred(), "ordinary sessions keep Voxy");
        WorldSlot rollback = new WorldSlot();
        rollback.suspend();
        rollback.beginLogin(true);
        require(!rollback.deferDistantView(), "rollback keeps the original rendering policy");

        WorldSlot hot = new WorldSlot();
        hot.suspend();
        hot.beginLogin(false);
        require(hot.deferDistantView() && !hot.resumeDistantView(), "no distant renderer during login");
        hot.receivedPosition();
        hot.landed();
        hot.entered();
        require(hot.viewDeferred() && !ordinary.viewDeferred(), "distant terrain state stays with its own server");
        require(hot.resumeDistantView() && !hot.resumeDistantView(), "restore exactly once");
        hot.deferViewAgain();
        require(hot.resumeDistantView() && !hot.viewDeferred(), "failed restoration can be retried");

        for (int target = 2; target <= 32; target++)
        {
            int current = 2;
            for (int step = 0; step < 9 && current < target; step++)
            {
                int next = LandingArea.nextDistance(current, target);
                require(current < next && next <= target, "monotonic chunk streaming");
                current = next;
            }
            require(current == target, "restore requested distance before ticket release");
        }

        int[] builds = {0};
        var items = new java.util.ArrayList<>(List.of("oak", "stone"));
        var provider = new HotSearchProvider<String>(values ->
        {
            builds[0]++;
            return (ReloadableSearchProvider<String>) query -> values.stream().filter(v -> v.contains(query)).toList();
        }, items);
        items.clear();
        provider.reload();
        require(builds[0] == 0, "world entry does not build tooltip indexes");
        require(provider.findAll("oa").equals(List.of("oak")), "first search uses captured entries");
        require(provider.findAll("stone").size() == 1 && builds[0] == 1, "reuse search index");
        provider.reload();
        require(provider.findAll("").size() == 2 && builds[0] == 2, "rebuild after resource reload");
        System.out.println("Deferred distant terrain, staged view distance and lazy search checks passed.");
    }

    private static void stableRecovery()
    {
        StableFrames frames = new StableFrames();
        require(!frames.ready(10000, true), "elapsed time alone cannot trigger renderer creation");
        frames.reset();
        for (long ms = 0; ms < 3000; ms += 20)
        {
            frames.rendered(ms);
            require(!frames.ready(ms, true), "do not restore during the initial frame window");
        }
        frames.rendered(3000);
        require(frames.ready(3000, true), "stable world automatically restores Voxy");
        require(!frames.renderedAfter(3000), "worker and renderer creation require separate frames");
        frames.rendered(3020);
        require(frames.renderedAfter(3000), "rendering can start on a later frame");
        frames.rendered(3520);
        require(!frames.ready(3520, true), "a long frame breaks stability");
        for (long ms = 3540; ms <= 4520; ms += 20) frames.rendered(ms);
        require(!frames.ready(4520, false), "do not contend with active chunk builds");
        require(!frames.ready(4520, true), "one quiet sample is insufficient");
        for (long ms = 4540; ms <= 4920; ms += 20) frames.rendered(ms);
        require(frames.ready(4920, true), "return to stability after a slow frame");
        require(!frames.ready(6200, true), "a stale frame cannot authorize recovery");
        frames.reset();
        frames.rendered(6500);
        require(!frames.ready(6500, true), "new world cannot consume the previous world's wait");
        for (long ms = 6520; ms <= 14500; ms += 20) frames.rendered(ms);
        require(frames.ready(14500, false), "continuous movement does not starve recovery");
        frames.reset();
        for (long ms = 0; ms <= 10000; ms += 250) frames.rendered(ms);
        require(!frames.ready(10000, false), "motion fallback still requires healthy frames");
        System.out.println("Stable-frame recovery, interruption and continuous movement checks passed.");
    }

    private static void pauseCheckpoint(Path temp) throws IOException
    {
        Path root = world(temp, "paused");
        Path file = Files.createDirectories(root.resolve("playerdata")).resolve("player.dat");
        NbtCompound player = new NbtCompound();
        player.putString("Dimension", "minecraft:overworld");
        player.putInt("XpLevel", 12);
        NbtIo.writeCompressed(player, file.toFile());
        WorldSlot slot = new WorldSlot();
        var proof = new WorldProtection.PausedSave(10, player.copy(),
            WorldBackup.Stamp.read(root.resolve("level.dat")), WorldBackup.Stamp.read(file));
        require(proof.matches(10, player, root, file), "unmodified paused checkpoint reused");
        require(!proof.matches(11, player, root, file), "resuming invalidates the checkpoint");
        player.putInt("XpLevel", 13);
        require(!proof.matches(10, player, root, file), "in-memory player mutation invalidates the checkpoint");
        player.putInt("XpLevel", 12);
        long revision = slot.startVerification();
        slot.stage(null, new ChunkPos(0, 0), null);
        rejected(() -> slot.verified(revision, proof));
        rejected(() -> slot.beginLogout(false));
        var write = new CompletableFuture<Void>();
        slot.observe(write, true);
        rejected(() -> slot.verified(slot.startVerification(), proof));
        write.complete(null);
        slot.verified(slot.startVerification(), proof);
        require(!slot.stage(null, new ChunkPos(0, 0), null) && slot.pausedSave == null, "region write invalidates the checkpoint");
        rejected(() -> slot.beginLogout(false));
        slot.verified(slot.startVerification(), proof);
        slot.beginLogout(false);
        require(slot.pausedSave == null, "never reuse an earlier login");
        rejected(() -> slot.beginLogout(false));
        WorldSlot failed = new WorldSlot();
        failed.verified(failed.startVerification(), proof);
        failed.storageFailure();
        rejected(() -> failed.beginLogout(false));
        rejected(() -> failed.verified(failed.startVerification(), proof));
        Files.writeString(file, "partial");
        require(!proof.matches(10, player, root, file), "changed on-disk player invalidates the checkpoint");
        rejected(() -> proof.matches(10, player, root, root.resolve("missing.dat")));
    }

    private static void parallelReadback(Path temp) throws IOException
    {
        Path root = world(temp, "verify");
        Path file = Files.createDirectories(root.resolve("playerdata")).resolve("player.dat");
        Path level = root.resolve("level.dat");
        NbtCompound player = new NbtCompound();
        player.putUuid("UUID", java.util.UUID.randomUUID());
        player.putInt("XpLevel", 7);
        player.putByteArray("InventoryPayload", new byte[32768]);
        NbtCompound data = NbtIo.readCompressed(level.toFile());
        data.getCompound("Data").put("Player", player.copy());
        data.getCompound("Data").putLong("LastPlayed", 1000L);
        NbtIo.writeCompressed(data, level.toFile());
        NbtIo.writeCompressed(player, file.toFile());
        var executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        try
        {
            var proof = WorldProtection.verifyFiles(root, file, 999, 16, player, executor);
            require(proof.matches(16, player, root, file), "parallel verification");
            rejected(() -> WorldProtection.verifyFiles(root, file, 1001, 16, player, executor));
            rejected(() -> WorldProtection.verifyFiles(root, file, 999, 16, null, executor));
            // Saturated executor: the caller must claim the read and a later task must do nothing.
            var queue = new java.util.ArrayDeque<Runnable>();
            require(WorldProtection.verifyFiles(root, file, 999, 16, player, queue::add).equals(proof), "inline read fallback");
            queue.remove().run();
            try
            {
                rejected(() -> WorldProtection.verifyFiles(root, file, 999, 16, player, task -> {
                    task.run();
                    Thread.currentThread().interrupt();
                }));
            }
            finally { require(Thread.interrupted(), "failed verification preserves interruption"); }
            NbtCompound altered = player.copy();
            altered.putInt("XpLevel", 8);
            NbtIo.writeCompressed(altered, file.toFile());
            rejected(() -> WorldProtection.verifyFiles(root, file, 999, 16, player, executor));
            rejected(() -> WorldProtection.verifyFiles(root, file, 999, 16, altered, executor));
            NbtCompound wrongId = player.copy();
            wrongId.putUuid("UUID", java.util.UUID.randomUUID());
            NbtIo.writeCompressed(wrongId, file.toFile());
            rejected(() -> WorldProtection.verifyFiles(root, file, 999, 16, player, executor));
            wrongId.remove("UUID");
            NbtIo.writeCompressed(wrongId, file.toFile());
            rejected(() -> WorldProtection.verifyFiles(root, file, 999, 16, player, executor));
            NbtIo.writeCompressed(player, file.toFile());
            for (Path changed : List.of(file, level))
            {
                rejected(() -> WorldProtection.verifyFiles(root, file, 999, 16, player, task ->
                {
                    task.run();
                    try
                    {
                        var stamp = Files.getLastModifiedTime(changed);
                        Files.setLastModifiedTime(changed, java.nio.file.attribute.FileTime.fromMillis(stamp.toMillis() + 5000));
                    }
                    catch (IOException failure) { throw new AssertionError(failure); }
                }));
            }
            Files.writeString(file, "broken");
            rejected(() -> WorldProtection.verifyFiles(root, file, 999, 16, player, executor));
            Files.writeString(level, "broken");
            try
            {
                WorldProtection.verifyFiles(root, file, 999, 16, player, executor);
                throw new AssertionError("accepted two corrupted files");
            }
            catch (IOException problem) { require(problem.getSuppressed().length == 1, "both failures recorded"); }
            NbtIo.writeCompressed(player, file.toFile());
            rejected(() -> WorldProtection.verifyFiles(root, file, 999, 16, player, executor));
            NbtIo.writeCompressed(data, level.toFile());
        }
        finally { executor.shutdownNow(); }
        require(WorldProtection.verifyFiles(root, file, 999, 16, player, executor).matches(16, player, root, file),
            "rejected executor cannot skip verification");
        System.out.println("Parallel player/level checks, file replacement, bad gzip and executor fallback passed.");
    }

    private static void snapshots(Path world, Path backups, Path film) throws IOException
    {
        Path region = world.resolve("region/r.0.0.mca");
        try (var data = FileChannel.open(region, StandardOpenOption.WRITE))
        {
            data.position(65L << 20);
            data.write(java.nio.ByteBuffer.wrap(new byte[] { 42 }));
        }
        int[] maxProgress = {0};
        Path first = WorldBackup.create(world, backups, percent -> maxProgress[0] = Math.max(maxProgress[0], percent));
        require(maxProgress[0] == 100, "large backup progress");
        Path relative = world.relativize(region);
        require(Files.isDirectory(first) && Files.mismatch(region, first.resolve(relative)) == -1, "large world snapshot");
        require(!Files.isSameFile(region, first.resolve(relative)), "live region is never linked");
        Path removed = Files.writeString(world.resolve("temporary.dat"), "old");
        Path openRegion = Files.writeString(world.resolve("region/r.1.-1.mca"), "old");
        var regionTime = Files.getLastModifiedTime(openRegion);
        var filmTime = Files.getLastModifiedTime(film);
        Path second;
        try (var stage = new WorldBackup.Stage(world, backups, IGNORE))
        {
            stage.seed();
            Files.writeString(film, "final draft");
            Files.setLastModifiedTime(film, filmTime);
            stage.changed(new ChunkPos(32, -1));
            Files.writeString(openRegion, "new");
            Files.setLastModifiedTime(openRegion, regionTime);
            Files.delete(removed);
            second = stage.publish();
        }
        require(Files.readString(second.resolve(world.relativize(film))).equals("final draft"), "seal same-size film");
        require(Files.readString(second.resolve(world.relativize(openRegion))).equals("new"), "seal open region with delayed timestamp");
        require(!Files.exists(second.resolve("temporary.dat")), "remove stale seed files");
        require(Files.readString(first.resolve(world.relativize(film))).equals("new version"), "snapshot immutability");
        require(Files.mismatch(first.resolve(relative), second.resolve(relative)) == -1, "unchanged region preserved");
        System.out.println("Large save region reused via backup-only link: " + Files.isSameFile(first.resolve(relative), second.resolve(relative)));
        Files.writeString(region, "changed after both backups");
        require(Files.size(second.resolve(relative)) > (64L << 20), "no alias with restored/live region");
        int[] calls = {0};
        try (var stage = new WorldBackup.Stage(world, backups, p ->
        {
            if (++calls[0] == 5) throw new CancellationException();
        }))
        {
            stage.seed();
            throw new AssertionError("cancel ignored");
        }
        catch (CancellationException expected) {}
        try (var paths = Files.walk(backups))
        {
            require(paths.noneMatch(p -> p.getFileName().toString().startsWith(".part-")), "cancelled snapshot leaked");
        }
        Path icon = Files.writeString(world.resolve("icon.png"), "broken image");
        require(WorldProtection.icon(world) == null, "invalid icon fallback");
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_RGB), "PNG", icon.toFile());
        require(Arrays.equals(WorldProtection.icon(world), Files.readAllBytes(icon)), "vanilla thumbnail");
    }

    private static void preloadWrites(Path temp) throws IOException
    {
        ChunkPos pos = new ChunkPos(1, -2);
        NbtCompound original = new NbtCompound();
        original.putString("snapshot", "original");
        NbtCompound changed = new NbtCompound();
        changed.putString("snapshot", "preloaded");
        try (var chunks = new StorageIoWorker(temp.resolve("region"), false, "test-chunks") {};
             var entities = new StorageIoWorker(temp.resolve("entities"), false, "test-entities") {})
        {
            chunks.setResult(pos, original).join();
            entities.setResult(pos, original).join();
            WorldSlot cancelled = new WorldSlot();
            cancelled.suspend();
            require(cancelled.stage(chunks, pos, changed), "defer chunk update");
            require(cancelled.stage(entities, pos, null), "defer entity deletion");
            require(cancelled.staged(chunks, pos).orElseThrow().equals(changed), "read pending data");
            require(cancelled.staged(entities, pos).isEmpty(), "separate region and entity data");
            cancelled.beginLogin(false);
            cancelled.discardUnvisited();
            require(cancelled.stage(chunks, pos, null) && cancelled.staged(chunks, pos) == null, "discard shutdown writes");
            require(chunks.readChunkData(pos).join().orElseThrow().equals(original), "failed join kept chunk");
            require(entities.readChunkData(pos).join().orElseThrow().equals(original), "failed join kept entities");

            WorldSlot joined = new WorldSlot();
            joined.suspend();
            joined.stage(chunks, pos, changed);
            joined.beginLogin(false);
            try
            {
                joined.entered();
                throw new AssertionError("premature write before player landed");
            }
            catch (IllegalStateException expected) {}
            require(chunks.readChunkData(pos).join().orElseThrow().equals(original), "premature commit left region intact");
            joined.receivedPosition();
            joined.landed();
            joined.entered();
            chunks.completeAll(true).join();
            require(chunks.readChunkData(pos).join().orElseThrow().equals(changed), "successful join flushed chunk");
            joined.discardUnvisited();
            require(!joined.stage(chunks, pos, original), "visited world keeps vanilla writes");
        }
    }

    private static Path world(Path saves, String id) throws IOException
    {
        Path world = Files.createDirectory(saves.resolve(id));
        NbtCompound root = new NbtCompound();
        NbtCompound data = new NbtCompound();
        int version = SharedConstants.getGameVersion().getSaveVersion().getId();
        NbtCompound info = new NbtCompound();
        info.putInt("Id", version);
        data.put("Version", info);
        data.putInt("DataVersion", version);
        data.putBoolean("initialized", true);
        data.putString("LevelName", "Same display name");
        data.put("WorldGenSettings", info.copy());
        root.put("Data", data);
        NbtIo.writeCompressed(root, world.resolve("level.dat").toFile());
        return world;
    }

    private interface Operation { void run() throws IOException; }

    private static void rejected(Operation op) throws IOException
    {
        try { op.run(); }
        catch (IOException expected) { return; }
        throw new AssertionError("Unsafe operation accepted");
    }

    private static void require(boolean value, String message)
    {
        if (!value) throw new AssertionError(message);
    }
}
