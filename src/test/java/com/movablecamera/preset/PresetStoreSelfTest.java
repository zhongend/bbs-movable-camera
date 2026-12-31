package com.movablecamera.preset;

import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.data.types.StringType;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * Plain-JVM self test for the preset library (no Minecraft client, no Fabric Loader). Run with
 * {@code gradlew storeTest}. Uses only the BBS data classes, which are plain Java.
 */
public final class PresetStoreSelfTest
{
    private static int passed;
    private static int failed;

    public static void main(String[] args)
    {
        test("createSaveReload", PresetStoreSelfTest::createSaveReload);
        test("historyKeepsRevisions", PresetStoreSelfTest::historyKeepsRevisions);
        test("duplicateDeleteImportExport", PresetStoreSelfTest::duplicateDeleteImportExport);
        test("searchAndFilters", PresetStoreSelfTest::searchAndFilters);
        test("malformedFilesAreSkipped", PresetStoreSelfTest::malformedFilesAreSkipped);
        test("payloadRoundTripIsExact", PresetStoreSelfTest::payloadRoundTripIsExact);
        test("sceneBindingMetadata", PresetStoreSelfTest::sceneBindingMetadata);
        test("legacyV1PayloadsMigrate", PresetStoreSelfTest::legacyV1PayloadsMigrate);
        test("bbsReplayPresetImportExport", PresetStoreSelfTest::bbsReplayPresetImportExport);
        test("dependencyAnalysisAndFixes", PresetStoreSelfTest::dependencyAnalysisAndFixes);
        test("anchorScheduleSegments", PresetStoreSelfTest::anchorScheduleSegments);

        System.out.println();
        System.out.println("PresetStore self-test: " + passed + " passed, " + failed + " failed.");

        if (failed > 0)
        {
            System.exit(1);
        }
    }

    private interface Check
    {
        void run() throws Exception;
    }

    private static void test(String name, Check check)
    {
        try
        {
            check.run();
            passed += 1;
            System.out.println("  PASS  " + name);
        }
        catch (Throwable t)
        {
            failed += 1;
            System.out.println("  FAIL  " + name + ": " + t);
            t.printStackTrace(System.out);
        }
    }

    private static void check(boolean condition, String message)
    {
        if (!condition)
        {
            throw new AssertionError(message);
        }
    }

    private static File freshDir(String name)
    {
        File dir = new File("build/tmp/preset-store-test", name);

        deleteRecursively(dir);
        dir.mkdirs();

        return dir;
    }

    private static void deleteRecursively(File file)
    {
        if (file.isDirectory())
        {
            File[] children = file.listFiles();

            if (children != null)
            {
                for (File child : children)
                {
                    deleteRecursively(child);
                }
            }
        }

        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    private static PresetEntry cameraEntry(String name)
    {
        PresetEntry entry = new PresetEntry();

        entry.name = name;
        entry.kind = PresetKind.CAMERA;
        entry.category = "Moves/Orbit";
        entry.tags.add("orbit");
        entry.tags.add("test");
        entry.payload = fakeCameraPayload(0.0D, 1.5D, 2.0D);

        return entry;
    }

    /** A tiny payload shaped like a real camera payload, enough to exercise metadata helpers. */
    private static MapType fakeCameraPayload(double anchorX, double anchorY, double anchorZ)
    {
        MapType payload = new MapType();
        MapType camera = new MapType();

        camera.putString("type", "movablecamera:movable_camera");
        camera.putInt("duration", 80);
        camera.putInt("anchor_mode", 0);

        MapType pos = new MapType();

        pos.putDouble("x", anchorX);
        pos.putDouble("y", anchorY);
        pos.putDouble("z", anchorZ);
        camera.put("anchor_pos", pos);

        MapType x = new MapType();
        mchorse.bbs_mod.data.types.ListType xKeys = new mchorse.bbs_mod.data.types.ListType();

        xKeys.add(new MapType());
        xKeys.add(new MapType());
        x.put("keyframes", xKeys);
        camera.put("x", x);

        payload.put("camera", camera);
        payload.putString("reference", "world");

        return payload;
    }

    private static void createSaveReload()
    {
        File root = freshDir("reload");
        PresetStore store = new PresetStore(root);

        check(store.size() == 0, "new store is empty");
        check(new File(root, "presets").isDirectory(), "presets dir created");
        check(new File(root, "imports").isDirectory(), "imports dir created");
        check(new File(root, "exports").isDirectory(), "exports dir created");

        PresetEntry entry = store.create(cameraEntry("Orbit 01"));

        check(!entry.id.isEmpty(), "id assigned");
        check(entry.createdAt > 0 && entry.updatedAt > 0, "timestamps assigned");
        check(new File(store.getPresetsDir(), entry.id + ".json").isFile(), "file written");
        check(entry.keyframeCount() == 2, "keyframe count derived from payload");
        check(entry.duration() == 80, "duration derived from payload");
        check(entry.cameraCount() == 1, "camera count");

        /* Edit and reload from a brand new store instance: simulates a game restart. */
        entry.name = "Orbit 01 (edited)";
        entry.description = "环绕镜头";
        entry.favorite = true;
        check(store.save(entry), "save returns true");

        PresetStore reloaded = new PresetStore(root);

        check(reloaded.size() == 1, "reloaded size");
        PresetEntry back = reloaded.get(entry.id);

        check(back != null, "entry found by id");
        check("Orbit 01 (edited)".equals(back.name), "name persisted");
        check("环绕镜头".equals(back.description), "description persisted");
        check(back.favorite, "favorite persisted");
        check(back.tags.size() == 2 && back.tags.contains("orbit"), "tags persisted");
        check(back.kind == PresetKind.CAMERA, "kind persisted");
        check(back.payload.equals(entry.payload), "payload persisted exactly");
    }

    private static void historyKeepsRevisions()
    {
        File root = freshDir("history");
        PresetStore store = new PresetStore(root);
        PresetEntry entry = store.create(cameraEntry("History"));

        check(store.historyCount(entry.id) == 0, "no history on create");

        for (int i = 0; i < PresetStore.MAX_HISTORY + 3; i++)
        {
            entry.name = "History v" + i;
            store.save(entry);
        }

        check(store.historyCount(entry.id) == PresetStore.MAX_HISTORY, "history capped at MAX_HISTORY");
        check(("History v" + (PresetStore.MAX_HISTORY + 2)).equals(store.get(entry.id).name), "latest value kept");
    }

    private static void duplicateDeleteImportExport()
    {
        File root = freshDir("crud");
        PresetStore store = new PresetStore(root);
        PresetEntry original = store.create(cameraEntry("Original"));

        PresetEntry copy = store.duplicate(original.id);

        check(copy != null && !copy.id.equals(original.id), "duplicate gets a fresh id");
        check(copy.name.startsWith("Original") && copy.usageCount == 0, "duplicate metadata");
        check(store.size() == 2, "two entries after duplicate");

        File exported = store.export(original.id);

        check(exported != null && exported.isFile(), "export file written");
        check(exported.getParentFile().equals(store.getExportsDir()), "export lands in exports dir");

        /* Drop the exported file into imports/ and import it like a user would. */
        File dropped = new File(store.getImportsDir(), "from-another-save.json");

        try
        {
            Files.copy(exported.toPath(), dropped.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }

        List<PresetEntry> imported = store.importFromFolder();

        check(imported.size() == 1, "one file imported");
        check(!imported.get(0).id.equals(original.id), "import always creates a fresh id");
        check(imported.get(0).payload.equals(original.payload), "imported payload identical");
        check(!dropped.exists(), "consumed import file is moved away");
        check(store.size() == 3, "three entries after import");

        check(store.delete(original.id), "delete returns true");
        check(store.get(original.id) == null, "deleted entry gone from library");
        check(!new File(store.getPresetsDir(), original.id + ".json").exists(), "preset file removed");

        File[] trash = store.getTrashDir().listFiles();

        check(trash != null && trash.length == 1, "deleted file kept in trash");

        PresetStore reloaded = new PresetStore(root);

        check(reloaded.size() == 2, "reload after delete sees remaining entries");
    }

    private static void searchAndFilters()
    {
        File root = freshDir("search");
        PresetStore store = new PresetStore(root);
        PresetEntry a = cameraEntry("Dolly Zoom");

        a.favorite = true;
        store.create(a);

        PresetEntry b = new PresetEntry();

        b.name = "Roof Jump Scene";
        b.kind = PresetKind.SCENE;
        b.category = "Scenes/Action";
        b.tags.add("parkour");
        b.payload.put("replays", new mchorse.bbs_mod.data.types.ListType());
        b.payload.put("cameras", new mchorse.bbs_mod.data.types.ListType());
        b.payload.putString("reference", "character");
        store.create(b);

        check(store.search("", null, null, null, false).size() == 2, "all");
        check(store.search("orbit", null, null, null, false).size() == 1, "query matches tag");
        check(store.search("roof", null, null, null, false).size() == 1, "query matches name, case-insensitive");
        check(store.search("", PresetKind.SCENE, null, null, false).size() == 1, "kind filter");
        check(store.search("", null, "Moves/Orbit", null, false).size() == 1, "category filter");
        check(store.search("", null, null, "parkour", false).size() == 1, "tag filter");
        check(store.search("", null, null, null, true).size() == 1, "favorites only");
        check(store.categories().contains("Moves") && store.categories().contains("Moves/Orbit") && store.categories().contains("Scenes/Action"), "categories include parents");
        check(store.tags().size() == 3, "distinct tags");
        check(store.get(store.all().get(1).id) != null, "all() entries resolvable");
    }

    private static void malformedFilesAreSkipped()
    {
        File root = freshDir("malformed");
        PresetStore store = new PresetStore(root);

        store.create(cameraEntry("Good"));

        try
        {
            Files.write(new File(store.getPresetsDir(), "broken.json").toPath(), "{ not valid data".getBytes(StandardCharsets.UTF_8));
            Files.write(new File(store.getPresetsDir(), "notours.json").toPath(), "{\"format\": \"something_else\"}".getBytes(StandardCharsets.UTF_8));
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }

        PresetStore reloaded = new PresetStore(root);

        check(reloaded.size() == 1, "only valid preset loaded");
        check("Good".equals(reloaded.all().get(0).name), "good entry intact");
    }

    private static void payloadRoundTripIsExact()
    {
        PresetEntry entry = cameraEntry("Exact");

        entry.payload.putString("note", "中文 & symbols ✓");

        MapType data = entry.toData();
        PresetEntry back = PresetEntry.fromData(data);

        check(back.payload.equals(entry.payload), "payload equals after toData/fromData");
        check(back.name.equals(entry.name), "name after round trip");
        check(back.kind == entry.kind, "kind after round trip");

        /* Deep copy safety: copy() must not share payload with the original. */
        PresetEntry copy = entry.copy();

        copy.payload.putString("note", "changed");

        check(!"changed".equals(entry.payload.getString("note")), "copy is deep");

        boolean threw = false;

        try
        {
            MapType wrong = new MapType();

            wrong.putString("format", "other");
            PresetEntry.fromData(wrong);
        }
        catch (IllegalArgumentException e)
        {
            threw = true;
        }

        check(threw, "foreign format rejected");

        MapType badScene = new MapType();

        badScene.putString("format", PresetEntry.FORMAT);
        badScene.putInt("schema", PresetEntry.SCHEMA);

        MapType meta = new MapType();

        meta.putString("kind", "scene");
        meta.putString("name", "broken");
        badScene.put("meta", meta);
        badScene.put("payload", new MapType());

        threw = false;

        try
        {
            PresetEntry.fromData(badScene);
        }
        catch (IllegalArgumentException e)
        {
            threw = true;
        }

        check(threw, "scene without replays/cameras rejected");

        /* BaseType sanity for StringType import usage. */
        BaseType s = new StringType("x");

        check(s.isString() && "x".equals(s.asString()), "string type sanity");
    }

    private static void sceneBindingMetadata()
    {
        MapType payload = new MapType();
        mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();
        MapType alice = new MapType();

        alice.putString("label", "Alice");
        replays.add(alice);

        MapType bob = new MapType();

        bob.putString("label", "");
        replays.add(bob);

        payload.put("replays", replays);

        mchorse.bbs_mod.data.types.ListType cameras = new mchorse.bbs_mod.data.types.ListType();
        MapType entry = new MapType();
        MapType clip = new MapType();

        clip.putInt("anchor_mode", 1);
        clip.putString("anchor_entity", "");
        clip.putInt("anchor_slot", 0);
        entry.put("clip", clip);
        entry.putInt("bind", 0);
        cameras.add(entry);
        payload.put("cameras", cameras);
        payload.putString("reference", "character");

        PresetEntry preset = new PresetEntry();

        preset.name = "Alice cam";
        preset.kind = PresetKind.SCENE;
        preset.payload = payload;

        check(preset.isEntityRooted(), "character-referenced scene is character-rooted");
        check(preset.characterCount() == 2, "two bundled characters");
        check("Alice".equals(preset.characterLabel(0)), "character label read from payload");
        check(preset.characterLabel(1) == null, "empty label falls back to null");
        check(preset.characterLabel(5) == null, "out of range label is null");
        check(preset.primaryBoundSlot() == 0, "primary camera is bound to slot 0");
        check(!preset.needsEntity(), "self-contained bundle never needs a film entity");

        /* Round trip through the file format keeps the binding metadata intact. */
        PresetEntry back = PresetEntry.fromData(preset.toData());

        check(back.isEntityRooted(), "root type survives serialization");
        check(back.characterCount() == 2, "character count survives serialization");
        check("Alice".equals(back.characterLabel(0)), "label survives serialization");
        check(back.primaryBoundSlot() == 0, "binding survives serialization");
        check(back.cameraCount() == 1, "camera count survives serialization");

        /* A pure character preset (no cameras) is world-rooted and still valid. */
        PresetEntry characters = new PresetEntry();

        characters.name = "Alice only";
        characters.kind = PresetKind.SCENE;
        characters.payload = new MapType();
        characters.payload.put("replays", replays);
        characters.payload.put("cameras", new mchorse.bbs_mod.data.types.ListType());
        characters.payload.putString("reference", "world");

        check(!characters.isEntityRooted(), "character-only preset is world-rooted");
        check(characters.primaryBoundSlot() == -1, "no camera means no bound slot");
        check(characters.cameraCount() == 0, "character-only preset has no cameras");
        check(PresetEntry.fromData(characters.toData()).characterCount() == 2, "character-only preset round trips");
    }

    private static void legacyV1PayloadsMigrate()
    {
        /* Schema 1 stored character-rooted scenes as reference = "replay". */
        MapType scene = new MapType();

        scene.putString("format", PresetEntry.FORMAT);
        scene.putInt("schema", 1);

        MapType meta = new MapType();

        meta.putString("name", "Old scene");
        meta.putString("kind", "scene");
        scene.put("meta", meta);

        MapType payload = new MapType();
        mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();

        replays.add(new MapType());
        payload.put("replays", replays);

        mchorse.bbs_mod.data.types.ListType cameras = new mchorse.bbs_mod.data.types.ListType();
        MapType entry = new MapType();
        MapType clip = new MapType();

        clip.putInt("anchor_mode", 1);
        entry.put("clip", clip);
        entry.putInt("bind", 0);
        cameras.add(entry);
        payload.put("cameras", cameras);
        payload.putString("reference", "replay");
        scene.put("payload", payload);

        PresetEntry migrated = PresetEntry.fromData(scene);

        check("character".equals(migrated.payload.getString("reference")), "v1 'replay' migrates to 'character'");
        check(migrated.isEntityRooted(), "migrated scene is character-rooted");
        check(migrated.primaryBoundSlot() == 0, "migrated binding stays on slot 0");
        check(!migrated.needsEntity(), "migrated scene is self-contained");

        /* Schema 1 camera-only preset that referenced an unbundled entity stays legacy. */
        MapType cameraPreset = new MapType();

        cameraPreset.putString("format", PresetEntry.FORMAT);
        cameraPreset.putInt("schema", 1);

        MapType cameraMeta = new MapType();

        cameraMeta.putString("name", "Old tracker-ish camera");
        cameraMeta.putString("kind", "camera");
        cameraPreset.put("meta", cameraMeta);

        MapType cameraPayload = new MapType();
        MapType cameraClip = new MapType();

        cameraClip.putInt("anchor_mode", 1);
        cameraPayload.put("camera", cameraClip);
        cameraPayload.putString("reference", "entity");
        cameraPreset.put("payload", cameraPayload);

        PresetEntry legacy = PresetEntry.fromData(cameraPreset);

        check(legacy.kind == PresetKind.CAMERA, "legacy camera kind kept");
        check(legacy.needsEntity(), "legacy entity-referenced camera still asks for a target replay");
        check(!legacy.isEntityRooted(), "camera-only preset is not a rooted scene");

        /* Future schema versions are rejected rather than misread. */
        boolean threw = false;

        try
        {
            MapType future = new MapType();

            future.putString("format", PresetEntry.FORMAT);
            future.putInt("schema", PresetEntry.SCHEMA + 1);
            future.put("meta", new MapType());
            future.put("payload", new MapType());
            PresetEntry.fromData(future);
        }
        catch (IllegalArgumentException e)
        {
            threw = true;
        }

        check(threw, "newer schema rejected");
    }

    private static void bbsReplayPresetImportExport() throws Exception
    {
        /* Borrowed from BBS's own replay preset: {"replays": [replay.toData(), ...]} saved under
         * BBS's presets/replays folder (or its _CopyReplay clipboard). Importing it must yield a
         * character preset (scene, no cameras) normalised to the first character's start. */
        File root = freshDir("bbsreplay");
        PresetStore store = new PresetStore(root);

        /* BBS's replay.toData() shape: values grouped by id; keyframes -> channel -> keyframes[] with
         * numeric "value" entries. Built by hand so the test needs no bootstrapped Minecraft. */
        MapType keyframes = new MapType();

        keyframes.put("x", channel(key(0F, 100.0D), key(10F, 104.0D)));
        keyframes.put("y", channel(key(0F, 64.0D), key(10F, 65.0D)));
        keyframes.put("z", channel(key(0F, -20.0D), key(10F, -18.0D)));

        MapType replay = new MapType();

        replay.put("keyframes", keyframes);
        replay.putString("label", "Hero");
        replay.putString("category", "Actors/Heroes");

        MapType bbs = new MapType();
        mchorse.bbs_mod.data.types.ListType list = new mchorse.bbs_mod.data.types.ListType();

        list.add(replay);
        bbs.put("replays", list);

        File file = new File(store.getImportsDir(), "BBS Hero.json");

        check(mchorse.bbs_mod.data.DataToString.writeSilently(file, bbs, true), "write BBS replay preset file");

        List<PresetEntry> imported = store.importFromFolder();

        check(imported.size() == 1, "BBS replay preset imported");
        PresetEntry entry = imported.get(0);

        check(entry.kind == PresetKind.SCENE, "imported as scene kind");
        check(entry.isCharacterOnly(), "imported as pure character preset");
        check(entry.characterCount() == 1, "one bundled character");
        check("Hero".equals(entry.characterLabel(0)), "character label kept");
        check("BBS Hero".equals(entry.name), "name comes from the file name");
        check(entry.tags.contains(BbsReplayPresets.TAG), "tagged as imported BBS replay preset");
        check(!entry.needsEntity(), "self-contained character preset");

        MapType stored = entry.payload.getList("replays").get(0).asMap();
        MapType kx = stored.getMap("keyframes").getMap("x");
        double x0 = kx.getList("keyframes").get(0).asMap().getDouble("value");
        double x1 = kx.getList("keyframes").get(1).asMap().getDouble("value");
        double y0 = stored.getMap("keyframes").getMap("y").getList("keyframes").get(0).asMap().getDouble("value");
        double z0 = stored.getMap("keyframes").getMap("z").getList("keyframes").get(0).asMap().getDouble("value");

        check(Math.abs(x0) < 1E-9D && Math.abs(y0) < 1E-9D && Math.abs(z0) < 1E-9D, "position normalised to the first character's start");
        check(Math.abs(x1 - 4.0D) < 1E-9D, "relative motion between keys preserved");
        check("Actors/Heroes".equals(stored.getString("category")), "replay folder travels inside the data");

        /* Export back to a plain BBS replay preset payload. */
        File exported = store.exportBbsReplay(entry.id);

        check(exported != null && exported.isFile(), "exported BBS replay preset file");
        check(exported.getName().endsWith(".replay.json"), "BBS export file suffix");

        BaseType back = mchorse.bbs_mod.data.DataToString.read(exported);

        check(back != null && back.isMap() && back.asMap().has("replays", BaseType.TYPE_LIST), "BBS export shape is {\"replays\": [...]}");

        MapType exportedReplay = back.asMap().getList("replays").get(0).asMap();

        check("Hero".equals(exportedReplay.getString("label")), "label survives the round trip");
        check(Math.abs(exportedReplay.getMap("keyframes").getMap("x").getList("keyframes").get(0).asMap().getDouble("value")) < 1E-9D, "exported positions are relative to the preset origin");

        /* Sub-folders inside imports/ become categories (BBS's replay preset folders travel). */
        File nestedDir = new File(store.getImportsDir(), "Actors/Nested");

        nestedDir.mkdirs();

        File nested = new File(nestedDir, "BBS Nested.json");

        check(mchorse.bbs_mod.data.DataToString.writeSilently(nested, bbs, true), "write nested BBS preset file");

        List<PresetEntry> nestedImported = store.importFromFolder();

        check(nestedImported.size() == 1, "nested BBS preset imported");
        check("Actors/Nested".equals(nestedImported.get(0).category), "import folder becomes the preset category");
        check(!nested.exists(), "nested import file moved to imported/Actors/Nested");
        check(new File(store.getImportsDir(), "imported/Actors/Nested/BBS Nested.json").isFile(), "consumed nested file kept under imported/");

        /* Camera-only presets carry no characters, so there is nothing to export to BBS. */
        PresetEntry cam = store.create(cameraEntry("Cam only"));

        check(store.exportBbsReplay(cam.id) == null, "camera-only preset has no BBS replay export");
    }

    private static void dependencyAnalysisAndFixes()
    {
        /* Scene preset with one character whose model references a missing texture, plus a base
         * binding and a binding switch pointing at character slots that are not bundled. */
        MapType payload = new MapType();
        mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();
        MapType replay = new MapType();
        MapType form = new MapType();

        form.putString("id", "bbs:model");
        form.putString("model", "assets:models/hero.json");
        form.putString("texture", "assets:textures/hero.png");
        replay.put("form", form);
        replay.putString("label", "Hero");
        replays.add(replay);
        payload.put("replays", replays);

        mchorse.bbs_mod.data.types.ListType cameras = new mchorse.bbs_mod.data.types.ListType();
        MapType cameraEntry = new MapType();
        MapType clip = new MapType();

        clip.putInt("anchor_mode", 1);

        mchorse.bbs_mod.data.types.ListType segments = new mchorse.bbs_mod.data.types.ListType();
        MapType segment = new MapType();

        segment.putInt("mode", 1);
        segment.putInt("slot", 5);
        segments.add(segment);
        clip.put("segments", segments);
        cameraEntry.put("clip", clip);
        cameraEntry.putInt("bind", 2);
        cameras.add(cameraEntry);
        payload.put("cameras", cameras);
        payload.putString("reference", "character");

        PresetEntry preset = new PresetEntry();

        preset.name = "Dependent scene";
        preset.kind = PresetKind.SCENE;
        preset.payload = payload;

        java.util.Set<String> existing = new java.util.HashSet<>();
        java.util.Map<String, String> texts = new java.util.HashMap<>();

        existing.add("assets:models/hero.json");
        existing.add("assets:textures/hero.png");
        texts.put("assets:models/hero.json", "{ \"textures\": { \"0\": \"assets:textures/missing.png\" } }");

        java.util.function.Predicate<mchorse.bbs_mod.resources.Link> exists = (link) -> existing.contains(link.toString());
        java.util.function.Function<mchorse.bbs_mod.resources.Link, String> reader = (link) -> texts.get(link.toString());
        java.util.function.Predicate<String> formKnown = (type) -> "bbs:model".equals(type);

        check(preset.needsEntity(), "invalid base/segment bindings are reported as needing a character");
        check(preset.primaryBoundSlot() == 2, "primary bound slot read from payload");

        PresetDependencies.Report report = PresetDependencies.analyze(preset, exists, reader, formKnown);

        check(!report.ok(), "missing dependencies detected");
        check(report.links().size() == 1, "one missing link (texture referenced inside the model): " + report.links().size());
        check("assets:textures/missing.png".equals(report.links().get(0).link), "missing link is the model's texture");
        check("assets:models/hero.json".equals(report.links().get(0).parent), "missing link knows its parent model");
        check("assets:models/hero.json".equals(report.links().get(0).replaceTarget()), "fix replaces the parent model reference");
        check(report.bindings().size() == 2, "two broken bindings (base + one switch)");

        PresetDependencies.Issue baseBind = report.bindings().get(0);
        PresetDependencies.Issue segBind = report.bindings().get(1);

        check(baseBind.segmentIndex == -1 && baseBind.cameraIndex == 0 && baseBind.slot == 2, "base binding issue located");
        check(segBind.segmentIndex == 0 && segBind.cameraIndex == 0 && segBind.slot == 5, "switch binding issue located");
        check(PresetDependencies.validSlots(preset).size() == 1 && PresetDependencies.validSlots(preset).get(0) == 0, "valid slots are 0..characterCount-1");

        /* Fix 1: re-point both bindings at the bundled character slot 0. */
        check(PresetDependencies.reassignBinding(preset, 0, -1, 0), "base binding reassigned");
        check(PresetDependencies.reassignBinding(preset, 0, 0, 0), "switch binding reassigned");
        check(!preset.needsEntity(), "bindings valid after reassignment");
        check(preset.payload.getList("cameras").get(0).asMap().getInt("bind", -1) == 0, "bind updated in payload");
        check(preset.payload.getList("cameras").get(0).asMap().getMap("clip").getList("segments").get(0).asMap().getInt("slot", -1) == 0, "segment slot updated in payload");

        /* Fix 2: replace the parent model (the inner missing texture cannot be edited in the preset). */
        int replaced = PresetDependencies.replaceLink(preset, "assets:models/hero.json", "assets:models/hero_fixed.json");

        check(replaced == 1, "model reference replaced once in payload");

        existing.add("assets:models/hero_fixed.json");
        texts.put("assets:models/hero_fixed.json", "{ \"textures\": { \"0\": \"assets:textures/hero.png\" } }");

        PresetDependencies.Report afterFix = PresetDependencies.analyze(preset, exists, reader, formKnown);

        check(afterFix.ok(), "everything resolves after rebinding: " + afterFix.issues.size());

        /* Payload-level missing texture: detected as texture with no parent, fixed by replacing the link itself. */
        form.putString("texture", "assets:textures/gone.png");

        PresetDependencies.Report missingTexture = PresetDependencies.analyze(preset, exists, reader, formKnown);

        check(missingTexture.links().size() == 1, "payload texture missing detected");
        check(PresetDependencies.KIND_TEXTURE.equals(missingTexture.links().get(0).kind), "classified as texture");
        check(missingTexture.links().get(0).parent == null, "payload-level link has no parent model");
        check(PresetDependencies.replaceLink(preset, "assets:textures/gone.png", "assets:textures/hero.png") == 1, "payload texture replaced");
        check(PresetDependencies.analyze(preset, exists, reader, formKnown).ok(), "texture rebind resolves the report");

        /* Unknown form type is reported as a form issue with the type id as its link. */
        MapType formType = new MapType();

        formType.putString("id", "bbs:not_installed_form");
        replay.put("form", formType);

        PresetDependencies.Report unknownForm = PresetDependencies.analyze(preset, exists, reader, formKnown);

        check(unknownForm.links().size() == 1 && PresetDependencies.KIND_FORM.equals(unknownForm.links().get(0).kind), "unknown form type detected");
        check("bbs:not_installed_form".equals(unknownForm.links().get(0).link), "form type id is the reported link");

        /* Structural damage is reported as data issues and not treated as a link. */
        MapType broken = new MapType();

        broken.put("replays", new mchorse.bbs_mod.data.types.ListType());
        broken.put("cameras", new mchorse.bbs_mod.data.types.ListType());

        PresetEntry empty = new PresetEntry();

        empty.kind = PresetKind.SCENE;
        empty.payload = broken;

        check(PresetDependencies.analyze(empty, exists, reader, formKnown).ok(), "empty scene preset has nothing broken in its bindings");
    }

    private static void anchorScheduleSegments()
    {
        /* Binding schedule semantics: segments stay sorted by start, activeAt picks the last one
         * with start <= time, and leftLimit returns the binding in effect just before a switch. */
        com.movablecamera.clip.AnchorSegments segments = new com.movablecamera.clip.AnchorSegments("segments");
        com.movablecamera.clip.AnchorSegment first = new com.movablecamera.clip.AnchorSegment("0");
        com.movablecamera.clip.AnchorSegment second = new com.movablecamera.clip.AnchorSegment("1");

        first.start.set(10F);
        first.mode.set(1);
        first.entity.set("replay-a");
        first.slot.set(1);
        second.start.set(20F);
        second.mode.set(0);
        second.setOffset(new com.movablecamera.core.Rig(1D, 2D, 3D, 4D, 5D, 6D));

        segments.addSegment(second);
        segments.addSegment(first);

        check(segments.all().size() == 2, "two segments stored");
        check(segments.all().get(0) == first && segments.all().get(1) == second, "segments sorted by start tick");

        check(segments.activeAt(5F, false) == null, "before first switch: base binding");
        check(segments.activeAt(10F, false) == first, "at switch tick the new binding is active");
        check(segments.activeAt(10F, true) == null, "left limit at switch tick returns the binding before it");
        check(segments.activeAt(19.9F, true) == first, "inside first switch with left limit");
        check(segments.activeAt(20F, true) == first, "left limit at second switch is the first switch");
        check(segments.activeAt(20F, false) == second, "at second switch the second segment takes over");
        check(segments.activeAt(100F, false) == second, "last switch covers to the end");
        check(segments.nextAfter(10F) == second, "nextAfter finds the following switch");

        /* Persistence round trip. */
        BaseType data = segments.toData();
        com.movablecamera.clip.AnchorSegments copy = new com.movablecamera.clip.AnchorSegments("segments");

        copy.fromData(data);

        check(copy.all().size() == 2, "segments survive serialization");
        check(copy.all().get(0).start.get() == 10F && "replay-a".equals(copy.all().get(0).entity.get()) && copy.all().get(0).slot.get() == 1, "first segment persists");
        check(copy.all().get(1).mode.get() == 0 && copy.all().get(1).offset().y == 2D, "second segment persists with its offset");
        check(copy.activeAt(25F, false) == copy.all().get(1), "deserialized schedule evaluates the same");

        /* replace at same start & remove. */
        com.movablecamera.clip.AnchorSegment replacement = new com.movablecamera.clip.AnchorSegment("2");

        replacement.start.set(20F);
        replacement.mode.set(1);
        replacement.entity.set("replay-b");
        segments.removeAt(20F);
        segments.addSegment(replacement);

        check(segments.all().size() == 2 && segments.activeAt(20F, false) == replacement, "switch at the same tick is replaced");
        segments.removeSegment(replacement);
        check(segments.all().size() == 1 && segments.activeAt(20F, false) == first, "removed switch falls back to the previous one");

        segments.clearSegments();
        check(segments.all().isEmpty(), "clearSegments empties the schedule");
    }

    private static MapType key(float tick, double value)
    {
        MapType key = new MapType();

        key.putFloat("tick", tick);
        key.putDouble("value", value);

        return key;
    }

    private static MapType channel(MapType... keys)
    {
        MapType channel = new MapType();
        mchorse.bbs_mod.data.types.ListType list = new mchorse.bbs_mod.data.types.ListType();

        for (MapType key : keys)
        {
            list.add(key);
        }

        channel.put("keyframes", list);

        return channel;
    }
}
