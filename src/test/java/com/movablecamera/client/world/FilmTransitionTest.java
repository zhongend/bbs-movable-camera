package com.movablecamera.client.world;

import com.movablecamera.client.HeadlessBbsEnvironment;
import mchorse.bbs_mod.data.migration.SaveVersion;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.utils.manager.storage.CompressedDataStorage;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Disposable files and real BBS storage, with no login, GL, or game process. */
public final class FilmTransitionTest
{
    /** Called inside the UI test loader so factories and the real BBS data codec are populated. */
    public static void realFilm(mchorse.bbs_mod.film.Film film) throws Exception
    {
        // This loader has the vanilla registries used by ThreadedAnvilChunkStorage.
        check(ExportFrames.required(12, -4, 12, true) && !ExportFrames.required(12, 12, 12, true),
            "default includes the watched fringe without demanding unsent corners");
        for (int distance = 2; distance <= 32; distance++)
        {
            check(ExportFrames.required(distance, 0, distance, true)
                && ExportFrames.required(-distance, 0, distance, true), "view edge " + distance);
            check(!ExportFrames.required(distance + 1, 0, distance, true)
                && !ExportFrames.required(0, -distance - 1, distance, true), "outside ticket square " + distance);
        }
        roundTripRoute();
        entryPicker();
        var selected = new java.util.ArrayList<String>();
        var preloads = new java.util.ArrayList<String>();
        var picker = new UIWorldSwitchClip.WorldList(selected::addAll, preloads::add);
        picker.area.set(20, 20, 370, 160);
        picker.add(List.of("City_A", "City_B", "City_B_backup"));
        picker.filter("city_b");
        var context = HeadlessBbsEnvironment.filmPanel().dashboard.context;
        context.setMouse(350, 38, 0);
        check(picker.subMouseClicked(context) && preloads.equals(List.of("City_B")) && selected.isEmpty(),
            "preload the filtered folder without changing the clip or closing the list");
        context.setMouse(350, 76, 0);
        check(picker.subMouseClicked(context) && preloads.equals(List.of("City_B", "City_B_backup")),
            "preload a different row by folder ID");
        context.setMouse(100, 38, 0);
        check(picker.subMouseClicked(context) && selected.equals(List.of("City_B")) && preloads.size() == 2,
            "normal row selection remains independent of preload");
        var data = film.toData().asMap();
        check(FilmCatalog.contains(data, 123) && !FilmCatalog.contains(data, 131), "real BBS cue timeline");
        Path root = Files.createTempDirectory("world-cue-bbs-").toRealPath();
        Path file = root.resolve("scene.dat");
        try
        {
            SaveVersion.stamp(data);
            new CompressedDataStorage().save(file.toFile(), data);
            WorldSlot slot = new WorldSlot();
            try (var receipt = new FilmWriteReceipt(slot, "scene"))
            {
                FilmWriteReceipt.report(slot, "scene", data, true);
                receipt.verify(root);
            }
            var loaded = new mchorse.bbs_mod.film.Film();
            loaded.fromData(FilmCatalog.read(root, "scene"));
            var cue = loaded.camera.getClips(com.movablecamera.clip.WorldSwitchClip.class).get(0);
            check(cue.world.get().equals("City_B") && cue.start.get() == 51, "real compressed payload");
            var createdAt = new java.util.ArrayList<Integer>();
            mchorse.bbs_mod.api.client.events.FilmEvents.CREATED.register(controller ->
            {
                if (controller.film == loaded) createdAt.add(controller.getTick());
            });
            var arriving = new FilmPlayback.ArrivingFilm(loaded, cue.start.get());
            check(createdAt.equals(List.of(51)), "create the arriving film once, at its real tick");
            check(arriving.paused && !arriving.getContext().playing, "hold first shot for compositing");
            arriving.togglePause();
            check(!arriving.paused && arriving.getContext().playing, "resume arriving film");
            cancellation(root, TransitionPlan.from(cue, false), arriving);
            arriving.shutdown();
            check(ExportShot.next(loaded, 123, 131, false) == cue, "export starts at cue");
            check(ExportShot.next(loaded, 123, 131, true) == null, "do not jump again at a landing");
            check(ExportShot.next(loaded, 0, 123, false) == null, "export respects loop end");
            var duplicate = (com.movablecamera.clip.WorldSwitchClip) cue.copy();
            loaded.camera.addClip(duplicate);
            fails(() -> ExportShot.next(loaded, 0, 131, false));
            duplicate.enabled.set(false);
            check(ExportShot.next(loaded, 0, 131, false) == cue, "disabled duplicates are inert");
            var edit = TransitionPlan.from(cue, true);
            check(!edit.autoplay() && edit.out() == 0 && edit.hold() == 250 && edit.in() == 800, "freeze timing");
            cue.autoplay.set(true);
            check(!TransitionPlan.from(cue, true).autoplay() && TransitionPlan.from(cue, false).autoplay(), "editing pauses");
        }
        finally
        {
            Files.deleteIfExists(file);
            Files.deleteIfExists(root);
        }
    }

    private static void entryPicker()
    {
        var target = source("other", "A", 12);
        var runway = new mchorse.bbs_mod.camera.clips.overwrite.IdleClip();
        runway.tick.set(100);
        runway.duration.set(80);
        target.camera.addClip(runway);
        var shot = new mchorse.bbs_mod.camera.clips.overwrite.IdleClip();
        shot.layer.set(3);
        shot.duration.set(100);
        shot.title.set("远景");
        shot.enabled.set(false);
        target.camera.addClip(shot);
        target.markers.addMarker(63).title.set("换景");
        var actor = target.replays.addReplay();
        actor.label.set("夏");
        actor.keyframes.x.insert(15.25F, 1D);
        actor.keyframes.x.insert(40.75F, 2D);
        actor.keyframes.x.putLoop(new mchorse.bbs_mod.utils.keyframes.KeyframeLoop(
            "timeline-loop", 30.25F, 40.75F, 150.75F));
        var action = new mchorse.bbs_mod.actions.types.SwipeActionClip();
        action.tick.set(17);
        actor.actions.addClip(action);
        var fractional = target.replays.addReplay();
        fractional.label.set("小数帧");
        fractional.keyframes.x.insert(70.25F, 1D);
        fractional.keyframes.x.insert(80.75F, 2D);
        var before = target.toData();
        var film = FilmTimeline.read(before.asMap());
        check(film.duration() == target.camera.calculateDuration() && film.duration() == 180 && film.tracks().size() == 5,
            "saved camera and actor tracks");
        var layer = film.tracks().get(0);
        var block = layer.blocks().get(0);
        check(layer.layer() == 3 && block.title().equals("远景") && !block.enabled() && block.end() == 100,
            "sparse camera layers ordered like BBS, with authored title and disabled state");
        check(film.tracks().get(1).blocks().get(0).type().equals("movablecamera:world_switch")
            && film.markers().get(0).title().equals("换景") && film.stops().higher(20) == 63, "cue and marker");
        var actorRow = film.tracks().get(2);
        check(actorRow.actor().contains("夏") && actorRow.blocks().get(0).start() == 15
            && actorRow.blocks().get(0).end() == 152 && film.tracks().get(3).blocks().get(0).start() == 17,
            "fractional keyframes and repeated channel extent appear on the actor timeline");
        var fractionalRow = film.tracks().get(4);
        check(fractionalRow.blocks().get(0).start() == 70 && fractionalRow.blocks().get(0).end() == 82,
            "fractional keyframes cover every intersecting integer tick");
        var panel = HeadlessBbsEnvironment.filmPanel();
        var ctx = panel.dashboard.context;
        int original = panel.getCursor();
        var edits = new java.util.ArrayList<Integer>();
        var pending = new CompletableFuture<FilmTimeline>();
        var picker = new UIEntryPoint("City_B", "other", pending, 25, edits::add);
        UIOverlay.addOverlay(ctx, picker, 510, 240);
        picker.resolve();
        picker.confirm();
        check(edits.isEmpty() && picker.hasParent(), "cannot commit until loaded");
        pending.complete(film);
        picker.resolve();
        picker.tracks.area.set(0, 0, 507, 110); // graph x=102..502
        int rulerX = picker.tracks.area.x + 150;
        ctx.setMouse(rulerX, picker.tracks.area.y + 4, 0);
        check(picker.tracks.subMouseClicked(ctx), "click the ruler");
        ctx.setMouse(rulerX + 160, picker.tracks.area.my(), 0);
        check(picker.tracks.subMouseReleased(ctx) && edits.isEmpty(), "drag across rows is provisional");
        ctx.setKeyEvent(GLFW.GLFW_KEY_RIGHT, 0, GLFW.GLFW_PRESS);
        check(picker.subKeyPressed(ctx), "step one tick");
        ctx.setKeyEvent(GLFW.GLFW_KEY_ENTER, 0, GLFW.GLFW_PRESS);
        check(picker.subKeyPressed(ctx) && edits.equals(List.of(95)) && !picker.hasParent(), "Enter commits exactly once");
        picker.confirm();
        check(edits.size() == 1 && panel.getCursor() == original && before.equals(target.toData()), "no source seek or target mutation");
        for (boolean cancel : new boolean[]{true, false})
        {
            var again = new UIEntryPoint("City_B", "other", pending, 25, edits::add);
            UIOverlay.addOverlay(ctx, again, 510, 240);
            again.resolve();
            again.tracks.area.set(0, 0, 507, 110);
            ctx.setMouse(130, 36, 0);
            again.tracks.subMouseClicked(ctx);
            ctx.setMouse(900, 60, 0);
            again.tracks.subMouseReleased(ctx);
            if (cancel)
            {
                ctx.setKeyEvent(GLFW.GLFW_KEY_ESCAPE, 0, GLFW.GLFW_PRESS);
                again.subKeyPressed(ctx);
                check(edits.size() == 1 && !again.hasParent(), "escape discards drag");
            }
            else again.confirm();
        }
        check(edits.equals(List.of(95, 179)), "right edge stops at last legal tick");
        var late = new CompletableFuture<FilmTimeline>();
        var cancelled = new UIEntryPoint("X", "late", late, 7, edits::add);
        UIOverlay.addOverlay(ctx, cancelled, 510, 240);
        cancelled.close();
        late.complete(film);
        cancelled.resolve();
        cancelled.confirm();
        check(edits.size() == 2 && late.isCancelled(), "discard late loads");
        ctx.setKeyEvent(GLFW.GLFW_KEY_ESCAPE, 0, GLFW.GLFW_RELEASE);
        System.out.println("Target timeline: real camera layers, actor actions, markers, drag, step, confirm and Esc passed.");
    }

    private static mchorse.bbs_mod.film.Film source(String id, String destination, int... at)
    {
        var film = new mchorse.bbs_mod.film.Film();
        film.setId(id);
        for (int tick : at)
        {
            var cue = new com.movablecamera.clip.WorldSwitchClip();
            cue.tick.set(tick);
            cue.duration.set(20 - tick);
            cue.world.set(destination);
            cue.film.set("shared");
            cue.start.set(0);
            cue.out.set(0);
            cue.in.set(0);
            film.camera.addClip(cue);
        }
        return film;
    }

    private static void roundTripRoute() throws Exception
    {
        // Both saves use the same film ID and switch at the same tick. Crucially,
        // the return jumps to the exact place at which the export was started.
        var a = source("shared", "B", 5);
        var b = source("shared", "A", 5);
        var before = a.toData().copy();
        var route = new ExportShot.Route();
        var first = route.plan("A", a, 0, 20, 20, null);
        var second = route.plan("B", b, 0, 20, 20, first.outgoing());
        var loaded = new mchorse.bbs_mod.film.Film();
        loaded.fromData(a.toData());
        loaded.setId("shared");
        var last = route.plan("A", loaded, 0, 20, 20, second.outgoing());
        check(first.total() == 5 && second.total() == 5 && last.total() == 20 && last.outgoing() == null,
            "A0 to B0 to A0 exports the last film to its end");
        check(route.number() == 3 && before.equals(a.toData()), "no clip mutation");
        MovieExportTest.encodeRoundTrip(first, second, last);
        check(new ExportShot.Route().plan("A", a, 0, 20, 20, null).outgoing() != null, "rerun is independent");
        var multi = new ExportShot.Route();
        var c = source("shared", "B", 14, 5);
        var d = source("shared", "A", 5);
        first = multi.plan("A", c, 0, 8, 20, null);
        second = multi.plan("B", d, 0, 20, 20, first.outgoing());
        var third = multi.plan("A", c, 0, 20, 20, second.outgoing());
        var fourth = multi.plan("B", d, 0, 20, 20, third.outgoing());
        check(first.total() == 5 && third.total() == 14 && fourth.outgoing() == null && multi.number() == 4,
            "later unused cue survives return to source and second trip to B");
        var back = new TransitionPlan("A", "shared", 3, true, 0, 0, 0, 0, false);
        check(multi.plan("A", c, 3, 20, 20, back).total() == 17, "different start still skips spent cues");
        var otherFilm = source("other", "B", 5);
        check(multi.plan("A", otherFilm, 0, 20, 20, null).total() == 5, "same tick in a different film");
        fails(() -> multi.plan("B", c, 3, 20, 20, back));
        var conflict = source("shared", "B", 5, 5);
        var retry = new ExportShot.Route();
        fails(() -> retry.plan("A", conflict, 0, 20, 20, null));
        check(retry.number() == 0 && retry.plan("A", a, 0, 20, 20, null).total() == 5,
            "ambiguous cues fail without spending a cue");
        System.out.println("Movie route A0 / B0 / A0: 30 frames, same names, same tick, repeated destinations and rerun passed.");
    }

    /** Exercise actual cancellation at every handoff boundary. The headless loader provides
     * an inert client shell. No network, renderer, game loop or save is opened here. */
    private static void cancellation(Path temp, TransitionPlan plan, FilmPlayback.ArrivingFilm actor) throws Exception
    {
        // Initialize statics before the headless fixture reads them by field offset.
        check(!FilmTransitionCoordinator.active(), "headless test starts without a transition");
        Class<FilmTransitionCoordinator> type = FilmTransitionCoordinator.class;
        var owner = new WorldSwitcher();
        owner.selections = new WorldSelections(temp.resolve("unused.json"));
        HeadlessBbsEnvironment.set(owner.selections, "options", java.util.Map.of("NOTICES", 0, "LOGGING", 0));
        var previous = HeadlessBbsEnvironment.get(type, "worlds");
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        var ctor = type.getDeclaredConstructor(net.minecraft.client.MinecraftClient.class, TransitionPlan.class,
            boolean.class, boolean.class, net.minecraft.server.integrated.IntegratedServer.class,
            mchorse.bbs_mod.ui.film.UIFilmPanel.class, mchorse.bbs_mod.film.FirstPersonFilmController.class);
        ctor.setAccessible(true);
        var deadline = type.getDeclaredField("deadline");
        deadline.setAccessible(true);
        var gate = (PlaybackGate) HeadlessBbsEnvironment.get(type, "gate");
        HeadlessBbsEnvironment.set(type, "worlds", owner);
        try
        {
            for (Object step : type.getDeclaredField("step").getType().getEnumConstants())
            {
                var request = ctor.newInstance(mc, plan, false, false, null, null, actor);
                var bridge = new FilmBridgeScreen();
                HeadlessBbsEnvironment.set(request, "bridge", bridge);
                HeadlessBbsEnvironment.set(request, "step", step);
                HeadlessBbsEnvironment.set(type, "active", request);
                gate.arm(actor, actor.film, actor.tick);
                check(FilmTransitionCoordinator.permits(bridge) == step.toString().equals("SWITCH"), "commit only at SWITCH");
                check(!FilmTransitionCoordinator.permits(new FilmBridgeScreen()), "stale bridge cannot commit");
                check(FilmTransitionCoordinator.escape(), "Esc handled during " + step);
                FilmTransitionCoordinator.arrived(bridge, null, null);
                check(!FilmTransitionCoordinator.active() && !FilmTransitionCoordinator.permits(bridge)
                    && !gate.owns(actor) && !FilmTransitionCoordinator.escape(), "cancel disarms late arrival " + step);
            }
            var expired = ctor.newInstance(mc, plan, false, false, null, null, actor);
            deadline.setLong(expired, -1L);
            HeadlessBbsEnvironment.set(type, "active", expired);
            FilmTransitionCoordinator.finalFrame(mc);
            check(!FilmTransitionCoordinator.active(), "render timeout releases cover without a client tick");
        }
        finally
        {
            FilmTransitionCoordinator.clear();
            HeadlessBbsEnvironment.set(type, "worlds", previous);
        }
    }

    private static int checks;
    private static void check(boolean ok, String detail)
    {
        if (!ok) throw new AssertionError(detail);
        checks++;
    }

    private interface Work { void run() throws IOException; }
    private static void fails(Work work) throws IOException
    {
        try { work.run(); throw new AssertionError("Unexpectedly accepted invalid film"); }
        catch (IOException expected) { checks++; }
    }

    static void run(Path temp) throws Exception
    {
        var gate = new PlaybackGate();
        Object runner = new Object(), film = new Object(), another = new Object();
        check(!gate.advance(runner, film, 20, true), "unarmed export");
        gate.arm(runner, film, 19);
        check(!gate.advance(another, film, 20, true), "foreign player");
        check(gate.advance(runner, film, 20, true), "natural play");
        check(!gate.advance(runner, film, 20, true), "same tick");
        check(!gate.advance(runner, film, 30, true) && !gate.owns(runner), "jump");
        gate.arm(runner, film, 19);
        gate.stop(runner);
        check(!gate.advance(runner, film, 20, true), "one tick scrub");
        gate.arm(runner, film, 19);
        check(!gate.advance(runner, another, 20, true), "film changed");
        gate.arm(runner, film, 19);
        check(!gate.advance(runner, film, 18, true), "rewind");
        gate.arm(runner, film, 19);
        check(!gate.advance(runner, film, 20, false), "pause");
        check(!PlaybackGate.wouldRewind(18, 20, -1, -1), "keep playing during fade");
        check(PlaybackGate.wouldRewind(19, 20, -1, -1), "hold last camera frame");
        check(PlaybackGate.wouldRewind(0, 1, -1, -1), "single tick film");
        check(PlaybackGate.wouldRewind(19, 80, 8, 20), "hold loop boundary");
        check(!PlaybackGate.wouldRewind(8, 80, 8, 20), "loop start remains live");
        check(PlaybackGate.wouldRewind(7, 80, 8, 20), "outside loop");
        var plan = new TransitionPlan("B", "shot", 0, true, 0, 500, 0, 1000, true);
        check(plan.alpha(0, false) == 0 && plan.alpha(0, true) == 1, "cover endpoints");
        check(plan.alpha(250, false) == 0.5 && plan.alpha(500, true) == 0.5, "two durations");
        check(plan.alpha(9999, false) == 1 && plan.alpha(9999, true) == 0, "no overshoot");
        var instant = new TransitionPlan("B", "shot", 0, false, 2, 0, 0, 0, false);
        check(instant.alpha(0, false) == 1 && instant.alpha(0, true) == 0, "zero fade");

        var arrival = new ArrivalFrames();
        arrival.worldEnd(film);
        arrival.composite(film, true);
        check(!arrival.ready(), "world frame alone is not a film");
        arrival.film(film, false);
        arrival.worldEnd(film);
        arrival.composite(film, true);
        check(!arrival.ready(), "missing camera chunk");
        arrival.film(film, true);
        arrival.worldEnd(another);
        arrival.composite(film, true);
        check(!arrival.ready(), "other world rendered");
        arrival.film(film, true);
        arrival.worldEnd(film);
        arrival.composite(film, false);
        check(!arrival.ready(), "wrong connection or overlay");
        arrival.worldEnd(film);
        arrival.composite(film, true);
        check(!arrival.ready(), "no stale render flags");
        arrival.film(film, true);
        arrival.worldEnd(film);
        arrival.composite(film, true);
        check(arrival.ready(), "film, terrain and final frame agree");

        Path file = temp.resolve("cues/preferences.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "[\"洞穴\",\"城市\"]");
        var config = new WorldSelections(file);
        config.read();
        check(config.hot() && config.transitions() && config.export() && config.ids().contains("城市"), "defaults");
        config.cycle(WorldOption.TRANSITIONS);
        var disabled = new WorldSelections(file);
        disabled.read();
        check(!disabled.transitions() && !disabled.export(), "preserve explicit off");
        config.cycle(WorldOption.TRANSITIONS);
        config.cycle(WorldOption.EXPORT);
        check(config.transitions() && !config.export(), "independent movie export switch");
        config.cycle(WorldOption.EXPORT);
        config.cycle(WorldOption.EXPORT_RADIUS);
        config.cycle(WorldOption.EXPORT_STABLE);
        check(config.value(WorldOption.EXPORT_SETTLE) == 750, "first frame waits for real time");
        config.cycle(WorldOption.EXPORT_SETTLE);
        config.cycle(WorldOption.EXPORT_WAIT);
        config.cycle(WorldOption.OUT);
        config.setAutomatic(false);
        config.setAutoVoxy(false);
        config.cycle(WorldOption.SYSTEM);
        var next = new WorldSelections(file);
        next.read();
        check(!next.hot() && !next.transitions() && !next.background(), "master disables all");
        next.cycle(WorldOption.SYSTEM);
        check(next.transitions() && !next.autoVoxy() && !next.automatic() && next.ids().size() == 2
            && next.value(WorldOption.OUT) == 15, "remember independent choices");
        check(next.export() && next.value(WorldOption.EXPORT_RADIUS) == 1 && next.value(WorldOption.EXPORT_STABLE) == 12
            && next.value(WorldOption.EXPORT_SETTLE) == 1000 && next.value(WorldOption.EXPORT_WAIT) == 180, "restore export settings");
        next.cycle(WorldOption.HOT);
        check(!next.transitions() && next.background(), "disable hot");
        next.cycle(WorldOption.HOT);
        next.cycle(WorldOption.BACKGROUND);
        check(!next.transitions() && !next.hot(), "disable standby");

        Path saves = Files.createDirectory(temp.resolve("catalog"));
        for (String name : List.of("City-A", "City-B"))
        {
            var world = Files.createDirectory(saves.resolve(name));
            Files.writeString(world.resolve("level.dat"), "same display name");
            check(FilmCatalog.list(saves, name).isEmpty() && !Files.exists(world.resolve("bbs")), "read only");
            Path films = Files.createDirectories(world.resolve("bbs/films"));
            Files.createDirectories(films.resolve("第二幕/_shot"));
            Files.writeString(films.resolve("第二幕/_shot/shot.backup.dat"), "backup");
            Files.writeString(films.resolve("second.txt"), "ignore");
            var data = new MapType();
            var clip = new MapType();
            var camera = new ListType();
            clip.putInt("tick", 10);
            clip.putInt("duration", 20);
            camera.add(clip);
            data.put("camera", camera);
            data.putString("name", name);
            SaveVersion.stamp(data);
            new CompressedDataStorage().save(films.resolve("第二幕/shot.dat").toFile(), data);
            check(FilmCatalog.list(saves, name).equals(List.of("第二幕/shot")), "filter backups");
        }
        Path a = FilmCatalog.root(saves, "City-A"), b = FilmCatalog.root(saves, "City-B");
        check(!Files.exists(FilmCatalog.editable(a, "第二幕/untitled")), "check new editor path without writing");
        fails(() -> FilmCatalog.file(a, "第二幕/untitled"));
        fails(() -> FilmCatalog.editable(a, "../bad"));
        String id = "第二幕/shot";
        MapType data = FilmCatalog.read(b, id);
        check(!FilmCatalog.read(a, id).equals(data) && "City-B".equals(data.getString("name")), "same film name");
        check(FilmCatalog.contains(data, 29) && !FilmCatalog.contains(data, 30) && !FilmCatalog.contains(data, -1), "range");
        for (String invalid : List.of("", ".", "../file", "x/../../a", "a//file", "/file", "C:/file", "_shot/file", "x\\y", "dir./id"))
            check(!FilmCatalog.valid(invalid), "invalid " + invalid);
        fails(() -> FilmCatalog.root(saves, "../City-B"));
        var slot = new WorldSlot();
        try (var receipt = new FilmWriteReceipt(slot, id))
        {
            fails(() -> receipt.verify(b));
            FilmWriteReceipt.report(new WorldSlot(), id, data, true);
            fails(() -> receipt.verify(b));
            FilmWriteReceipt.report(slot, id, data, true);
            receipt.verify(b);
            fails(() -> receipt.verify(a));
            FilmWriteReceipt.report(slot, id, data, false);
            fails(() -> receipt.verify(b));
        }
        Path shot = FilmCatalog.file(b, id);
        data.putInt(SaveVersion.KEY, SaveVersion.CURRENT + 1);
        new CompressedDataStorage().save(shot.toFile(), data);
        fails(() -> FilmCatalog.read(b, id));
        SaveVersion.stamp(data);
        new CompressedDataStorage().save(shot.toFile(), data);
        var compressed = Files.readAllBytes(shot);
        Files.write(shot, java.util.Arrays.copyOf(compressed, compressed.length - 3));
        fails(() -> FilmCatalog.read(b, id));
        Files.writeString(shot, "bad gzip");
        fails(() -> FilmCatalog.read(b, id));
        Files.delete(shot);
        fails(() -> FilmCatalog.read(b, id));
        check(FilmCatalog.list(saves, "City-B").isEmpty(), "deleted target");
        System.out.println("Film transition checks passed: " + checks);
        MovieExportTest.run(temp);
    }
}
