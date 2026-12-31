package com.movablecamera.preset;

import com.movablecamera.clip.LensCalibrator;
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
 * {@code gradlew storeTest}. Uses BBS data/camera-value classes that work on a plain JVM (never
 * instantiates Replay or bootstraps Minecraft registries).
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
        test("jomlDepthIndicesAcrossAngles", PresetStoreSelfTest::jomlDepthIndicesAcrossAngles);
        test("rebaseDistanceBakedClearedAndNotifiedOnce", PresetStoreSelfTest::rebaseDistanceBakedClearedAndNotifiedOnce);
        test("characterRebindKeepsWorldAnchorContinuous", PresetStoreSelfTest::characterRebindKeepsWorldAnchorContinuous);
        test("fromCameraUsesSuppliedLookupAndContext", PresetStoreSelfTest::fromCameraUsesSuppliedLookupAndContext);
        test("removeAtNotifiesAndSyncsOnce", PresetStoreSelfTest::removeAtNotifiesAndSyncsOnce);
        test("presetDependenciesEdgeCases", PresetStoreSelfTest::presetDependenciesEdgeCases);
        test("bbsReplayOriginSortedAtTickZero", PresetStoreSelfTest::bbsReplayOriginSortedAtTickZero);
        test("presetStoreWriteFirstAndListenerSafety", PresetStoreSelfTest::presetStoreWriteFirstAndListenerSafety);
        test("defaultFromCameraUsesLiveContextHook", PresetStoreSelfTest::defaultFromCameraUsesLiveContextHook);
        test("segmentReferenceTimeSelection", PresetStoreSelfTest::segmentReferenceTimeSelection);
        test("commonEntrypointRegistersCameraClipType", PresetStoreSelfTest::commonEntrypointRegistersCameraClipType);
        test("cameraPresetDiskRoundTripKeepsTrajectoryAndAngles", PresetStoreSelfTest::cameraPresetDiskRoundTripKeepsTrajectoryAndAngles);
        test("sceneSlotRebindingAndWorldSegments", PresetStoreSelfTest::sceneSlotRebindingAndWorldSegments);
        test("shiftReplayMapAndTimeOriginPure", PresetStoreSelfTest::shiftReplayMapAndTimeOriginPure);
        test("bbsNativeClipAndLibraryImport", PresetStoreSelfTest::bbsNativeClipAndLibraryImport);
        test("appliedCameraAboveIdleLayer8DrivesLensThroughRealContainer", PresetStoreSelfTest::appliedCameraAboveIdleLayer8DrivesLensThroughRealContainer);
        test("timeShiftMapAndOriginCoverLoopsPropertiesActions", PresetStoreSelfTest::timeShiftMapAndOriginCoverLoopsPropertiesActions);
        test("storeCanonicalFileIdAndSubtreeSearch", PresetStoreSelfTest::storeCanonicalFileIdAndSubtreeSearch);
        test("presetPrecheckSortAndLensCalibratorLoop", PresetStoreSelfTest::presetPrecheckSortAndLensCalibratorLoop);
        test("prepareReplaysSharedByPreviewAndApplyWithoutMutation", PresetStoreSelfTest::prepareReplaysSharedByPreviewAndApplyWithoutMutation);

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

    private static void assertClose(String what, double expected, double actual, double eps)
    {
        check(Math.abs(expected - actual) <= eps, what + ": expected " + expected + " but got " + actual);
    }

    private static void assertRigClose(String what, com.movablecamera.core.Rig expected, com.movablecamera.core.Rig actual)
    {
        check(expected != null && expected.approximately(actual, 1E-5D), what + ": expected " + expected + " but got " + actual);
    }

    private static mchorse.bbs_mod.camera.Camera cameraForRig(com.movablecamera.core.Rig rig)
    {
        mchorse.bbs_mod.camera.data.Position pos = new mchorse.bbs_mod.camera.data.Position();

        pos.point.set(rig.x, rig.y, rig.z);
        pos.angle.set((float) rig.yaw, (float) rig.pitch, (float) rig.roll, 70F);

        mchorse.bbs_mod.camera.Camera cam = new mchorse.bbs_mod.camera.Camera();
        pos.apply(cam);

        return cam;
    }

    private static void bbsReplayOriginSortedAtTickZero()
    {
        MapType k1 = new MapType();
        k1.put("x", channel(key(10F, 130D), key(0F, 100D), key(-5F, 90D)));
        k1.put("y", channel(key(10F, 50D), key(0F, 40D)));
        k1.put("z", channel(key(5F, -8D), key(0F, -10D)));

        MapType r1 = new MapType();
        r1.put("keyframes", k1);
        r1.putString("label", "First");

        MapType k2 = new MapType();
        k2.put("x", channel(key(10F, 17D), key(0F, 7D)));
        MapType r2 = new MapType();
        r2.put("keyframes", k2);
        r2.putString("label", "Second");

        MapType bbs = new MapType();
        mchorse.bbs_mod.data.types.ListType list = new mchorse.bbs_mod.data.types.ListType();
        list.add(r1);
        list.add(r2);
        bbs.put("replays", list);

        PresetEntry entry = BbsReplayPresets.toCharacterPreset(bbs, "Origin");
        mchorse.bbs_mod.data.types.ListType stored = entry.payload.getList("replays");

        mchorse.bbs_mod.data.types.ListType sx = stored.get(0).asMap().getMap("keyframes").getMap("x").getList("keyframes");
        check(sx.size() == 3, "first x keeps all 3 keys");
        check(sx.get(0).asMap().getFloat("tick") == -5F && sx.get(1).asMap().getFloat("tick") == 0F && sx.get(2).asMap().getFloat("tick") == 10F,
            "stored keys sorted by tick ascending");
        assertClose("key at tick -5 shifted by origin x=100", -10D, sx.get(0).asMap().getDouble("value"), 1E-9D);
        assertClose("key at tick 0 sits at origin (value 0)", 0D, sx.get(1).asMap().getDouble("value"), 1E-9D);
        assertClose("key at tick 10 shifted by origin x=100 (not list[0]=130)", 30D, sx.get(2).asMap().getDouble("value"), 1E-9D);

        mchorse.bbs_mod.data.types.ListType sy = stored.get(0).asMap().getMap("keyframes").getMap("y").getList("keyframes");
        assertClose("y origin at tick 0 = 40", 0D, sy.get(0).asMap().getDouble("value"), 1E-9D);
        assertClose("y at tick 10 = 10 relative", 10D, sy.get(1).asMap().getDouble("value"), 1E-9D);

        mchorse.bbs_mod.data.types.ListType sz = stored.get(0).asMap().getMap("keyframes").getMap("z").getList("keyframes");
        assertClose("z origin at tick 0 = -10", 0D, sz.get(0).asMap().getDouble("value"), 1E-9D);
        assertClose("z at tick 5 relative = 2", 2D, sz.get(1).asMap().getDouble("value"), 1E-9D);

        mchorse.bbs_mod.data.types.ListType secondX = stored.get(1).asMap().getMap("keyframes").getMap("x").getList("keyframes");
        assertClose("second character shifted by first character's tick-0 origin", 7D - 100D, secondX.get(0).asMap().getDouble("value"), 1E-9D);

        /* Straddling tick 0 with no key at 0: interpolates at 0 (20), not list[0] value 30. */
        MapType sk = new MapType();
        sk.put("x", channel(key(10F, 30D), key(-10F, 10D)));
        MapType sr = new MapType();
        sr.put("keyframes", sk);
        MapType bbs2 = new MapType();
        mchorse.bbs_mod.data.types.ListType l2 = new mchorse.bbs_mod.data.types.ListType();
        l2.add(sr);
        bbs2.put("replays", l2);

        PresetEntry entry2 = BbsReplayPresets.toCharacterPreset(bbs2, "Straddle");
        mchorse.bbs_mod.data.types.ListType kOut = entry2.payload.getList("replays").get(0).asMap().getMap("keyframes").getMap("x").getList("keyframes");
        check(kOut.size() == 2 && kOut.get(0).asMap().getFloat("tick") == -10F, "straddling keys sorted");
        assertClose("straddling left key = 10 - 20 = -10", -10D, kOut.get(0).asMap().getDouble("value"), 1E-9D);
        assertClose("straddling right key = 30 - 20 = 10", 10D, kOut.get(1).asMap().getDouble("value"), 1E-9D);
    }

    private static void characterRebindKeepsWorldAnchorContinuous()
    {
        com.movablecamera.clip.MovableCameraClip clip = new com.movablecamera.clip.MovableCameraClip();

        clip.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        clip.anchorEntity.set("A");
        clip.followPitch.set(false);
        clip.setBaseOffset(new com.movablecamera.core.Rig(3D, 1D, -2D, 15D, 0D, 0D));

        java.util.Map<String, com.movablecamera.core.Rig> framesMap = new java.util.HashMap<>();
        framesMap.put("A", new com.movablecamera.core.Rig(10D, 64D, 20D, 35D, 0D, 0D));
        framesMap.put("B", new com.movablecamera.core.Rig(-40D, 70D, 90D, -110D, 12D, 0D));
        framesMap.put("C", new com.movablecamera.core.Rig(130D, 50D, -15D, 170D, 20D, 0D));

        com.movablecamera.clip.MovableCameraClip.FrameLookup lookup = (id, follow) -> framesMap.get(id);

        com.movablecamera.core.Rig baseWorldBefore = clip.baseAnchorWorldAt(lookup);

        check(clip.rebindBaseToCharacter("B", lookup, false), "base rebind to B succeeds");
        check("B".equals(clip.anchorEntity.get()), "base binding now points to B");
        check(clip.anchorMode.get() == com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY, "base mode stays entity");
        assertRigClose("base world anchor unchanged after switching A -> B", baseWorldBefore, clip.baseAnchorWorldAt(lookup));

        check(!clip.rebindBaseToCharacter("missing", lookup, false), "missing base character rejected");
        check("B".equals(clip.anchorEntity.get()), "failed base rebind leaves entity untouched");

        com.movablecamera.clip.AnchorSegment seg = new com.movablecamera.clip.AnchorSegment("0");
        seg.start.set(0F);
        seg.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        seg.entity.set("B");
        seg.followPitch.set(false);
        seg.setOffset(new com.movablecamera.core.Rig(4D, -1D, 5D, 8D, 0D, 0D));
        clip.segments.addSegment(seg);

        com.movablecamera.core.Rig segWorldBefore = clip.segmentWorldAnchor(seg, lookup);

        check(clip.rebindSegmentToCharacter(seg, "C", lookup, false), "segment character rebind B -> C succeeds");
        check("C".equals(seg.entity.get()), "segment entity updated to C");
        assertRigClose("segment world anchor unchanged after B -> C", segWorldBefore, clip.segmentWorldAnchor(seg, lookup));
        assertRigClose("active schedule world anchor at cursor unchanged", segWorldBefore, clip.anchorWorldAt(5F, false, lookup));

        check(!clip.rebindSegmentToCharacter(seg, "nope", lookup, false), "missing segment character rejected");
        check("C".equals(seg.entity.get()), "failed segment rebind leaves entity untouched");

        /* Also cover world-anchored segment -> character. */
        com.movablecamera.clip.AnchorSegment wSeg = new com.movablecamera.clip.AnchorSegment("1");
        wSeg.start.set(20F);
        wSeg.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
        wSeg.setOffset(new com.movablecamera.core.Rig(5D, 80D, -3D, 0D, 0D, 0D));
        clip.segments.addSegment(wSeg);

        com.movablecamera.core.Rig wBefore = clip.segmentWorldAnchor(wSeg, lookup);

        check(clip.rebindSegmentToCharacter(wSeg, "A", lookup, false), "world segment -> character succeeds");
        assertRigClose("world segment anchor unchanged after world -> A", wBefore, clip.segmentWorldAnchor(wSeg, lookup));

        clip.showGizmo.set(false);
        check(clip.showPath.get(), "showPath stays true when showGizmo turned off");
        clip.showGizmo.set(true);
        clip.showPath.set(false);
        check(clip.showGizmo.get(), "showGizmo stays true when showPath turned off");
    }

    private static void fromCameraUsesSuppliedLookupAndContext() throws Exception
    {
        com.movablecamera.core.Rig camRig = new com.movablecamera.core.Rig(33D, 72D, -4D, 12D, 25D, 5D);
        mchorse.bbs_mod.camera.Camera cam = cameraForRig(camRig);
        com.movablecamera.core.Rig capturedPose = com.movablecamera.clip.MovableCameraClip.poseOf(new mchorse.bbs_mod.camera.data.Position(cam));

        com.movablecamera.core.Rig frameA = new com.movablecamera.core.Rig(20D, 65D, -10D, 40D, 10D, 0D);
        com.movablecamera.clip.MovableCameraClip.FrameLookup lookup = (id, follow) -> "A".equals(id) ? frameA : null;

        com.movablecamera.clip.MovableCameraClip clip = new com.movablecamera.clip.MovableCameraClip();
        clip.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        clip.anchorEntity.set("A");
        clip.setBaseOffset(new com.movablecamera.core.Rig(2D, 1D, 3D, 10D, 5D, 0D));

        clip.fromCamera(cam, lookup);

        assertRigClose("fromCamera(camera, FrameLookup) stores local = Anchor^-1 o Camera",
            com.movablecamera.core.RigMath.relative(clip.baseAnchorWorldAt(lookup), capturedPose), clip.localPoseAt(0F));
        assertRigClose("fromCamera with FrameLookup reproduces camera world pose",
            capturedPose, com.movablecamera.core.RigMath.compose(clip.baseAnchorWorldAt(lookup), clip.localPoseAt(0F)));

        /* Old default overload (null lookup) miscomputes in character reference: prove test catches it. */
        com.movablecamera.clip.MovableCameraClip legacy = new com.movablecamera.clip.MovableCameraClip();
        legacy.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        legacy.anchorEntity.set("A");
        legacy.setBaseOffset(new com.movablecamera.core.Rig(2D, 1D, 3D, 10D, 5D, 0D));
        legacy.fromCamera(cam);

        check(!capturedPose.approximately(
            com.movablecamera.core.RigMath.compose(legacy.baseAnchorWorldAt(lookup), legacy.localPoseAt(0F)), 1E-5D),
            "null FrameLookup in character mode is expected to misplace camera (test discriminates bug)");

        /* ClipContext overload backed by live entity proxies (no Minecraft bootstrap needed). */
        final double ex = 20D, ey = 65D, ez = -10D;
        final float eyaw = -140F, epitch = 10F;
        mchorse.bbs_mod.forms.entities.IEntity entityProxy = (mchorse.bbs_mod.forms.entities.IEntity) java.lang.reflect.Proxy.newProxyInstance(
            mchorse.bbs_mod.forms.entities.IEntity.class.getClassLoader(),
            new Class<?>[] {mchorse.bbs_mod.forms.entities.IEntity.class},
            (proxy, method, args) ->
            {
                switch (method.getName())
                {
                    case "getX": return ex;
                    case "getY": return ey;
                    case "getZ": return ez;
                    case "getYaw": return eyaw;
                    case "getPitch": return epitch;
                    case "hashCode": return 42;
                    case "equals": return proxy == args[0];
                    case "toString": return "EntityProxy";
                    default:
                        Class<?> rt = method.getReturnType();
                        if (rt == boolean.class) return false;
                        if (rt == double.class) return 0D;
                        if (rt == float.class) return 0F;
                        if (rt == int.class) return 0;
                        if (rt == long.class) return 0L;
                        return null;
                }
            }
        );

        mchorse.bbs_mod.camera.clips.CameraClipContext context = new mchorse.bbs_mod.camera.clips.CameraClipContext();
        context.setup(0, 0, 0F, 0);
        context.entities.put("A", entityProxy);

        com.movablecamera.clip.MovableCameraClip ctxClip = new com.movablecamera.clip.MovableCameraClip();
        ctxClip.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        ctxClip.anchorEntity.set("A");
        ctxClip.setBaseOffset(new com.movablecamera.core.Rig(2D, 1D, 3D, 10D, 5D, 0D));

        ctxClip.fromCamera(cam, (mchorse.bbs_mod.utils.clips.ClipContext) context);

        com.movablecamera.clip.MovableCameraClip.FrameLookup ctxLookup = com.movablecamera.clip.MovableCameraClip.contextLookup(context);
        check(ctxLookup.frame("A", false) != null, "context lookup resolves proxy entity");
        assertRigClose("fromCamera(camera, ClipContext) reproduces camera world pose",
            capturedPose, com.movablecamera.core.RigMath.compose(ctxClip.anchorWorldAt(0F, false, ctxLookup), ctxClip.localPoseAt(0F)));
    }

    private static void jomlDepthIndicesAcrossAngles()
    {
        double[][] angles = {
            {0D, 0D, 0D},
            {33D, 0D, 0D},
            {67D, 38D, 0D},
            {-129D, -24D, 41D},
            {215D, 63D, -17D}
        };

        for (int i = 0; i < angles.length; i++)
        {
            double yaw = angles[i][0];
            double pitch = angles[i][1];
            double roll = angles[i][2];
            org.joml.Matrix4f view = new org.joml.Matrix4f().identity()
                .rotateZ((float) Math.toRadians(roll))
                .rotateX((float) Math.toRadians(pitch))
                .rotateY((float) Math.toRadians(yaw));

            for (int k = 0; k < 4; k++)
            {
                float dx = (float) (3D + k * 4.5D - 6D);
                float dy = (float) (-2D + k * 3D);
                float dz = (float) (-5D - k * 7D);

                org.joml.Vector4f transformed = new org.joml.Vector4f(dx, dy, dz, 1F);
                view.transform(transformed);

                double expectedDepth = -transformed.z;
                double actualDepth = com.movablecamera.core.OverlayMath.viewDepth(
                    view.m02(), view.m12(), view.m22(), dx, dy, dz
                );

                assertClose("JOML transform depth angle #" + i + " sample #" + k, expectedDepth, actualDepth, 1E-5D);

                if (i > 0)
                {
                    double oldWrong = com.movablecamera.core.OverlayMath.viewDepth(
                        view.m20(), view.m21(), view.m22(), dx, dy, dz
                    );
                    check(Math.abs(oldWrong - expectedDepth) > 1E-3D, "rotated view must expose old wrong-column formula");
                }
            }
        }
    }

    private static void presetDependenciesEdgeCases()
    {
        MapType payload = new MapType();
        mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();
        MapType replay = new MapType();
        MapType form = new MapType();

        /* id present but empty must fall back to "type". */
        form.putString("id", "");
        form.putString("type", "bbs:model");
        form.putString("title", "assets:models/hero.json");
        form.putString("model", "assets:models/hero.json");

        mchorse.bbs_mod.data.types.ListType parts = new mchorse.bbs_mod.data.types.ListType();
        MapType part = new MapType();
        MapType childA = new MapType();
        childA.putString("id", "bbs:missing_part");
        childA.putString("model", "assets:models/hero.json");
        part.putString("bone", "arm");
        part.putString("stable_part_key", "aB3k9xYz");
        part.put("transform", new MapType());
        part.put("form", childA);
        parts.add(part);
        form.put("parts", parts);

        mchorse.bbs_mod.data.types.ListType bodyParts = new mchorse.bbs_mod.data.types.ListType();
        MapType bareChild = new MapType();
        bareChild.putString("type", "bbs:missing_bare");
        bodyParts.add(bareChild);
        form.put("body_parts", bodyParts);

        replay.put("form", form);
        replay.putString("label", "assets:models/hero.json");
        replays.add(replay);
        payload.put("replays", replays);

        mchorse.bbs_mod.data.types.ListType cameras = new mchorse.bbs_mod.data.types.ListType();
        MapType camEntry = new MapType();
        MapType clip = new MapType();
        clip.putString("title", "assets:models/hero.json");
        clip.putInt("anchor_mode", 1);
        camEntry.put("clip", clip);
        camEntry.putInt("bind", 0);
        cameras.add(camEntry);
        payload.put("cameras", cameras);

        PresetEntry preset = new PresetEntry();
        preset.kind = PresetKind.SCENE;
        preset.name = "assets:models/hero.json";
        preset.payload = payload;

        java.util.function.Predicate<String> known = (type) -> "bbs:model".equals(type);
        PresetDependencies.Report report = PresetDependencies.analyze(preset, (link) -> true, (link) -> null, known);

        java.util.Set<String> formIssueLinks = new java.util.HashSet<>();
        for (PresetDependencies.Issue issue : report.issues)
        {
            if (PresetDependencies.KIND_FORM.equals(issue.kind))
            {
                formIssueLinks.add(issue.link);
            }
        }

        check(formIssueLinks.size() == 2 && formIssueLinks.contains("bbs:missing_part") && formIssueLinks.contains("bbs:missing_bare"),
            "child forms (body_parts / parts) type checked while root empty id falls back to type; got " + formIssueLinks);
        check(!formIssueLinks.contains("aB3k9xYz") && !formIssueLinks.contains("") && !formIssueLinks.contains("arm"),
            "part stable id / bone / empty type never misreported as form type");

        int replaced = PresetDependencies.replaceLink(preset, "assets:models/hero.json", "assets:models/fixed.json");
        check(replaced == 2, "replaceLink replaces form links (including nested form) only, replaced=" + replaced);
        check("assets:models/hero.json".equals(preset.name), "replaceLink does not touch preset name");
        check("assets:models/hero.json".equals(replay.getString("label")), "replaceLink does not touch replay label");
        check("assets:models/hero.json".equals(form.getString("title")), "replaceLink does not touch form title");
        check("assets:models/hero.json".equals(clip.getString("title")), "replaceLink does not touch camera clip title");
        check("assets:models/fixed.json".equals(form.getString("model")), "form model replaced");
        check("assets:models/fixed.json".equals(childA.getString("model")), "nested child form model replaced");

        /* reassignBinding newSlot bounds and segmentIndex guards. */
        check(!PresetDependencies.reassignBinding(preset, 0, -1, 1), "newSlot >= character count rejected for base binding");
        check(camEntry.getInt("bind", -1) == 0, "invalid base reassign leaves bind unchanged");
        check(!PresetDependencies.reassignBinding(preset, 0, -1, -1), "negative newSlot rejected");
        check(!PresetDependencies.reassignBinding(preset, 0, -2, 0), "segmentIndex < -1 rejected");
        check(PresetDependencies.reassignBinding(preset, 0, -1, 0), "valid base reassign accepted");

        mchorse.bbs_mod.data.types.ListType segs = new mchorse.bbs_mod.data.types.ListType();
        MapType segData = new MapType();
        segData.putInt("mode", 1);
        segData.putInt("slot", 0);
        segs.add(segData);
        clip.put("segments", segs);
        check(!PresetDependencies.reassignBinding(preset, 0, 0, 5), "segment newSlot out of bounds rejected");
        check(segData.getInt("slot", -1) == 0, "failed segment reassign leaves slot unchanged");
        check(!PresetDependencies.reassignBinding(preset, 0, 5, 0), "segmentIndex out of range rejected");
        check(PresetDependencies.reassignBinding(preset, 0, 0, 0), "valid segment reassign accepted");
    }

    private static void presetStoreWriteFirstAndListenerSafety()
    {
        File root = freshDir("store-write-first");
        PresetStore store = new PresetStore(root);

        /* 1. Listener removes itself and adds a listener mid-callback: must not throw CME and must
         * not visit the newly added listener until the next notification. */
        int[] calls = {0, 0, 0};
        final Runnable[] selfRef = new Runnable[1];
        selfRef[0] = () ->
        {
            calls[0]++;
            store.removeListener(selfRef[0]);
            store.addListener(() -> calls[2]++);
        };
        Runnable second = () -> calls[1]++;

        store.addListener(selfRef[0]);
        store.addListener(second);
        store.reload();
        check(calls[0] == 1 && calls[1] == 1 && calls[2] == 0, "listener copy iteration: first round calls A,B but not newly added C");
        store.reload();
        check(calls[0] == 1 && calls[1] == 2 && calls[2] == 1, "listener self-removal took effect and C runs on second round");
        store.removeListener(second);

        int[] notified = {0};
        Runnable counter = () -> notified[0]++;
        store.addListener(counter);

        /* 2. create(): force failure without triggering create()'s id-collision branch:
         * occupy the <id>.json.tmp path with a non-empty directory (leave <id>.json absent). */
        PresetEntry blocked = cameraEntry("Blocked");
        blocked.id = "blockedCreate";
        File tmpBlock = new File(store.getPresetsDir(), "blockedCreate.json.tmp");
        tmpBlock.mkdirs();

        try
        {
            Files.write(new File(tmpBlock, "block.txt").toPath(), "x".getBytes(StandardCharsets.UTF_8));
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }

        int sizeBefore = store.size();
        notified[0] = 0;
        PresetEntry failedCreate = store.create(blocked);

        check(failedCreate == null, "create returns null when write fails");
        check(store.size() == sizeBefore && store.get("blockedCreate") == null, "failed create does not enter in-memory entries");
        check(notified[0] == 0, "failed create does not notify listeners");
        check(blocked.createdAt == 0L && blocked.updatedAt == 0L && blocked.usageCount == 0, "failed create restores mutated fields");

        deleteRecursively(tmpBlock);

        /* Failed Files.move after tmp written (Windows file lock on target, no delete sharing). */
        /* 3. save() and touch(): force failure writing tmp file. */
        PresetEntry saved = store.create(cameraEntry("Saved"));
        check(saved != null, "baseline preset created");

        File tmpDir = new File(store.getPresetsDir(), saved.id + ".json.tmp");
        tmpDir.mkdirs();
        try
        {
            Files.write(new File(tmpDir, "block").toPath(), new byte[] {1});
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }

        PresetEntry candidate = saved.copy();
        candidate.name = "Should not publish";
        long candidateOldUpdated = candidate.updatedAt;
        notified[0] = 0;

        check(!store.save(candidate), "save returns false when write fails");
        check("Saved".equals(store.get(candidate.id).name), "failed save leaves in-memory preset unchanged");
        check(candidate.updatedAt == candidateOldUpdated, "failed save restores candidate.updatedAt");
        check(notified[0] == 0, "failed save does not notify listeners");

        store.touch(saved.id);
        check(store.get(saved.id).usageCount == 0, "failed touch rolls back usageCount in memory");

        deleteRecursively(tmpDir);

        new File(store.getPresetsDir(), saved.id + ".json.tmp.tmp").delete();
        File targetFile = new File(store.getPresetsDir(), saved.id + ".json");
        byte[] savedBytes;

        try
        {
            savedBytes = Files.readAllBytes(targetFile.toPath());
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }

        check(targetFile.delete(), "temporarily remove target file for move-failure simulation");
        targetFile.mkdirs();

        try
        {
            Files.write(new File(targetFile, "keep.txt").toPath(), new byte[] {1});

            PresetEntry moveCand = saved.copy();
            moveCand.name = "Blocked move";
            long moveUpdated = moveCand.updatedAt;
            notified[0] = 0;

            boolean moveResult = store.save(moveCand);

            check(!moveResult, "save returns false when Files.move fails on non-empty target directory");
            check(new File(store.getPresetsDir(), saved.id + ".json.tmp").isFile(), "tmp file was written before Files.move failed");
            check("Saved".equals(store.get(saved.id).name), "failed Files.move leaves in-memory entry unchanged");
            check(moveCand.updatedAt == moveUpdated, "failed Files.move restores candidate.updatedAt");
            check(notified[0] == 0, "failed Files.move does not notify listeners");
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }
        finally
        {
            new File(store.getPresetsDir(), saved.id + ".json.tmp").delete();
            deleteRecursively(targetFile);
            try
            {
                Files.write(targetFile.toPath(), savedBytes);
            }
            catch (IOException e)
            {
                throw new RuntimeException(e);
            }
        }

        store.removeListener(counter);

        /* 4. History filename helper never returns an existing name for the same millisecond stamp. */
        File histDir = new File(store.getRootDir(), "hist-collision");
        histDir.mkdirs();

        try
        {
            long stamp = 1735689600000L;
            File f1 = PresetStore.nextHistoryFile(histDir, stamp);
            Files.write(f1.toPath(), new byte[] {1});
            File f2 = PresetStore.nextHistoryFile(histDir, stamp);
            Files.write(f2.toPath(), new byte[] {2});
            File f3 = PresetStore.nextHistoryFile(histDir, stamp);

            check(f1.isFile() && f2.isFile(), "two same-millisecond backups created distinct files");
            check(!f1.getName().equals(f2.getName()) && !f2.getName().equals(f3.getName()), "history file names unique for same millisecond");
            check(Files.readAllBytes(f1.toPath())[0] == 1 && Files.readAllBytes(f2.toPath())[0] == 2, "earlier same-ms backup was not overwritten");
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }

        for (int i = 0; i < PresetStore.MAX_HISTORY + 2; i++)
        {
            PresetEntry live = store.get(saved.id);
            live.name = "Rev " + i;
            check(store.save(live), "rapid consecutive save #" + i + " succeeds");
        }

        File realHistDir = new File(store.getPresetsDir(), ".history/" + saved.id);
        String[] names = realHistDir.list((dir, name) -> name.endsWith(".json"));
        check(names != null && names.length == PresetStore.MAX_HISTORY, "history pruned to MAX_HISTORY distinct json files");
        check(store.historyCount(saved.id) == PresetStore.MAX_HISTORY, "historyCount reports MAX_HISTORY");
    

    }
    private static void rebaseDistanceBakedClearedAndNotifiedOnce()
    {
        com.movablecamera.clip.MovableCameraClip clip = new com.movablecamera.clip.MovableCameraClip();

        clip.setAnchor(new com.movablecamera.core.Rig(10D, 20D, 30D, 0D, 0D, 0D));
        clip.x.insert(0F, 1D);
        clip.x.insert(10F, 11D);
        clip.y.insert(0F, 2D);
        clip.y.insert(10F, 6D);
        clip.z.insert(0F, 3D);
        clip.z.insert(10F, 15D);

        /* Non-aligned distance keys: tick 4 has no position key of its own. */
        clip.distance.insert(0F, 4D);
        clip.distance.insert(4F, 9D);
        clip.distance.insert(10F, 2D);

        /* Continuous world-anchored switch (same anchor pose as base, so curve has no step). */
        com.movablecamera.clip.AnchorSegment seg = new com.movablecamera.clip.AnchorSegment("0");
        seg.start.set(5F);
        seg.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
        seg.setOffset(new com.movablecamera.core.Rig(10D, 20D, 30D, 0D, 0D, 0D));
        clip.segments.addSegment(seg);

        float[] samples = {0F, 2.5F, 4F, 5F, 7.5F, 10F};
        java.util.Map<Float, com.movablecamera.core.Rig> before = new java.util.HashMap<>();

        for (float t : samples)
        {
            before.put(t, clip.cameraWorldAt(t, null));
        }

        int[] selfPre = {0};
        int[] selfPost = {0};
        int[] unmergeablePre = {0};

        clip.preCallback((value, flag) ->
        {
            if (value == clip)
            {
                selfPre[0]++;

                if ((flag & mchorse.bbs_mod.settings.values.IValueListener.FLAG_UNMERGEABLE) != 0)
                {
                    unmergeablePre[0]++;
                }
            }
        });
        clip.postCallback((value, flag) ->
        {
            if (value == clip)
            {
                selfPost[0]++;
            }
        });

        com.movablecamera.core.Rig newAnchor = new com.movablecamera.core.Rig(-5D, 70D, 12D, 0D, 0D, 0D);
        clip.rebaseAnchor(null, null, newAnchor);

        check(clip.distance.isEmpty(), "distance channel must be cleared after rebase");
        check(clip.anchorMode.get() == com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD, "anchor mode reset to world");
        check(clip.anchorEntity.get().isEmpty() && clip.anchorSlot.get() == 0, "entity binding cleared on rebase");
        check(clip.segments.all().isEmpty(), "schedule segments cleared on rebase");
        check(selfPre[0] == 1 && selfPost[0] == 1 && unmergeablePre[0] == 1,
            "rebase must emit exactly one outer unmergeable notification pair, got pre=" + selfPre[0] + " post=" + selfPost[0]);

        for (float t : samples)
        {
            assertRigClose("world camera pose preserved at local t=" + t, before.get(t), clip.cameraWorldAt(t, null));
        }
    }

    private static void removeAtNotifiesAndSyncsOnce()
    {
        com.movablecamera.clip.AnchorSegments segments = new com.movablecamera.clip.AnchorSegments("segments");
        com.movablecamera.clip.AnchorSegment a = new com.movablecamera.clip.AnchorSegment("0");
        com.movablecamera.clip.AnchorSegment b = new com.movablecamera.clip.AnchorSegment("1");
        com.movablecamera.clip.AnchorSegment c = new com.movablecamera.clip.AnchorSegment("2");

        a.start.set(10F);
        b.start.set(10F);
        c.start.set(20F);

        segments.addSegment(a);
        segments.addSegment(b);
        segments.addSegment(c);

        int[] pre = {0};
        int[] post = {0};
        int[] flags = {0};

        segments.preCallback((value, flag) ->
        {
            if (value == segments)
            {
                pre[0]++;
            }
        });
        segments.postCallback((value, flag) ->
        {
            if (value == segments)
            {
                post[0]++;
                flags[0] = flag;
            }
        });

        segments.removeAt(99F);
        check(pre[0] == 0 && post[0] == 0, "removeAt with no matching segment emits no notifications");

        segments.removeAt(10F);

        check(pre[0] == 1 && post[0] == 1, "removeAt removes batch in one pre/post notification, got pre=" + pre[0] + " post=" + post[0]);
        check(segments.all().size() == 1 && segments.all().get(0) == c, "both segments at tick 10 removed, tick 20 kept");
        check("0".equals(c.getId()), "remaining child id re-synced to index 0 after removeAt");
        check(c.getParent() == segments, "remaining child parent is the list");
        check(segments.toData().asList().size() == 1, "serialized list matches removed size");
    }

    private static void defaultFromCameraUsesLiveContextHook()
    {
        final double ex = 15D, ey = 64D, ez = -30D;
        final float yaw = 25F, pitch = -10F;
        mchorse.bbs_mod.forms.entities.IEntity proxy = (mchorse.bbs_mod.forms.entities.IEntity) java.lang.reflect.Proxy.newProxyInstance(
            mchorse.bbs_mod.forms.entities.IEntity.class.getClassLoader(),
            new Class<?>[] {mchorse.bbs_mod.forms.entities.IEntity.class},
            (p, m, args) ->
            {
                switch (m.getName())
                {
                    case "getX": return ex;
                    case "getY": return ey;
                    case "getZ": return ez;
                    case "getYaw": return yaw;
                    case "getPitch": return pitch;
                    case "hashCode": return 7;
                    case "equals": return p == args[0];
                    default: return m.getReturnType() == boolean.class ? false : null;
                }
            }
        );
        mchorse.bbs_mod.camera.clips.CameraClipContext context = new mchorse.bbs_mod.camera.clips.CameraClipContext();
        context.setup(20, 20, 0F, 0);
        context.entities.put("A", proxy);
        mchorse.bbs_mod.camera.Camera cam = cameraForRig(new com.movablecamera.core.Rig(30D, 80D, 10D, 20D, 15D, 0D));
        com.movablecamera.clip.MovableCameraClip clip = new com.movablecamera.clip.MovableCameraClip();
        clip.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        clip.anchorEntity.set("A");
        clip.setBaseOffset(new com.movablecamera.core.Rig(2D, 1D, 3D, 0D, 0D, 0D));
        com.movablecamera.clip.MovableCameraClip.setLiveContextProvider(() -> context);
        try
        {
            clip.fromCamera(cam);
        }
        finally
        {
            com.movablecamera.clip.MovableCameraClip.setLiveContextProvider(null);
        }
        com.movablecamera.clip.MovableCameraClip.FrameLookup ctxLookup = com.movablecamera.clip.MovableCameraClip.contextLookup(context);
        com.movablecamera.core.Rig expectedCam = com.movablecamera.clip.MovableCameraClip.poseOf(new mchorse.bbs_mod.camera.data.Position(cam));
        assertRigClose("BBS default fromCamera(Camera) resolves live entity frame via hook", expectedCam, com.movablecamera.core.RigMath.compose(clip.anchorWorldAt(0F, false, ctxLookup), clip.localPoseAt(0F)));
    }

    private static void segmentReferenceTimeSelection()
    {
        com.movablecamera.clip.MovableCameraClip clip = new com.movablecamera.clip.MovableCameraClip();
        com.movablecamera.clip.AnchorSegment seg1 = new com.movablecamera.clip.AnchorSegment("0");
        com.movablecamera.clip.AnchorSegment seg2 = new com.movablecamera.clip.AnchorSegment("1");
        seg1.start.set(10F);
        seg2.start.set(30F);
        seg1.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        seg1.entity.set("A");
        seg1.setOffset(new com.movablecamera.core.Rig(1D, 0D, 0D, 0D, 0D, 0D));
        clip.segments.addSegment(seg2);
        clip.segments.addSegment(seg1);
        clip.duration.set(60);
        check(clip.segmentReferenceTime(seg1, -5F) == 10F, "cursor before clip falls back to segment start");
        check(clip.segmentReferenceTime(seg1, 5F) == 10F, "cursor outside segment falls back to segment start");
        check(clip.segmentReferenceTime(seg1, 15F) == 15F, "cursor inside segment uses cursor local time");
        check(clip.segmentReferenceTime(seg1, 30F) == 10F, "at next switch tick old segment is no longer active");
        check(clip.segmentReferenceTime(seg2, 30F) == 30F, "new segment active at exact boundary uses cursor");
        check(clip.segmentReferenceTime(seg2, 45F) == 45F, "cursor inside second segment uses cursor");
        check(clip.segmentReferenceTime(null, 12F) == 12F, "null segment is safe");
    }
    private static void commonEntrypointRegistersCameraClipType() throws Exception
    {
        int count = 0;
        java.lang.reflect.Method handler = null;
        for (java.lang.reflect.Method m : com.movablecamera.MovableCameraAddon.class.getMethods())
        {
            if (m.getAnnotation(mchorse.bbs_mod.api.Subscribe.class) != null && m.getParameterCount() == 1 && m.getParameterTypes()[0] == mchorse.bbs_mod.api.events.RegisterCameraClipsEvent.class)
            {
                count++;
                handler = m;
            }
        }
        check(count == 1 && handler != null, "common bbs-addon entrypoint subscribes RegisterCameraClipsEvent exactly once");
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> f = new mchorse.bbs_mod.utils.factory.MapFactory<>();
        handler.invoke(new com.movablecamera.MovableCameraAddon(), new mchorse.bbs_mod.api.events.RegisterCameraClipsEvent(f));
        check(f.getKeys().contains(com.movablecamera.clip.MovableCameraClip.LINK), "factory contains clip link after event");
        check(f.getData(com.movablecamera.clip.MovableCameraClip.LINK) != null && f.getData(com.movablecamera.clip.MovableCameraClip.LINK).icon != null, "ClipFactoryData icon/color registered");
        check(f.create(com.movablecamera.clip.MovableCameraClip.LINK) instanceof com.movablecamera.clip.MovableCameraClip, "factory creates MovableCameraClip instances");
        for (String lang : new String[] {"en_us", "zh_cn"})
        {
            java.io.File lf = new File("src/main/resources/assets/movablecamera/assets/lang/" + lang + ".json");
            mchorse.bbs_mod.data.types.MapType lm = mchorse.bbs_mod.data.DataToString.read(lf).asMap();
            check(!lm.getString("bbs.ui.camera.clips." + com.movablecamera.clip.MovableCameraClip.LINK.toString(), "").isEmpty(), lang + " has context menu label for movable clip type");
        }
    }
    private static mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> localClipFactory()
    {
        mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.setup();
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> f = new mchorse.bbs_mod.utils.factory.MapFactory<>();

        f.register(com.movablecamera.clip.MovableCameraClip.LINK, com.movablecamera.clip.MovableCameraClip.class);
        f.register(new mchorse.bbs_mod.resources.Link("bbs", "keyframes"), mchorse.bbs_mod.camera.clips.overwrite.KeyframeClip.class);

        return f;
    }

    private static mchorse.bbs_mod.camera.data.Position evalLocal(
        com.movablecamera.clip.MovableCameraClip clip, int localTick, float transition)
    {
        mchorse.bbs_mod.camera.clips.CameraClipContext ctx = new mchorse.bbs_mod.camera.clips.CameraClipContext();

        ctx.setup(clip.tick.get() + localTick, localTick, transition, 0);

        mchorse.bbs_mod.camera.data.Position pos = new mchorse.bbs_mod.camera.data.Position();

        pos.point.set(9999D, 9999D, 9999D);
        ctx.apply(clip, pos);

        return pos;
    }

    private static mchorse.bbs_mod.camera.data.Position evalInContext(
        mchorse.bbs_mod.camera.clips.CameraClipContext ctx, com.movablecamera.clip.MovableCameraClip clip, int localTick)
    {
        ctx.setup(clip.tick.get() + localTick, localTick, 0F, clip.layer.get());

        mchorse.bbs_mod.camera.data.Position pos = new mchorse.bbs_mod.camera.data.Position();

        ctx.apply(clip, pos);

        return pos;
    }

    private static void cameraPresetDiskRoundTripKeepsTrajectoryAndAngles()
    {
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();
        com.movablecamera.clip.MovableCameraClip src = new com.movablecamera.clip.MovableCameraClip();

        src.duration.set(40);
        src.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
        src.setBaseOffset(new com.movablecamera.core.Rig(120D, 70D, -35D, 25D, -10D, 5D));
        src.x.insert(0, 0D);
        src.x.insert(20, 4D);
        src.x.insert(40, -3D);
        src.y.insert(0, 0D);
        src.y.insert(20, 2D);
        src.y.insert(40, 1D);
        src.z.insert(0, 0D);
        src.z.insert(20, -6D);
        src.z.insert(40, 8D);
        src.yaw.insert(0, 0D);
        src.yaw.insert(20, 35D);
        src.yaw.insert(40, -20D);
        src.pitch.insert(0, 0D);
        src.pitch.insert(20, -15D);
        src.pitch.insert(40, 10D);
        src.roll.insert(0, 0D);
        src.roll.insert(20, 12D);
        src.roll.insert(40, -8D);
        src.fov.insert(0, 70D);
        src.fov.insert(20, 60D);
        src.fov.insert(40, 80D);

        PresetEntry entry = new PresetEntry();

        entry.kind = PresetKind.CAMERA;
        entry.name = "WorldCam";
        entry.payload = ScenePresets.captureCamera(src, factory);

        File dir = freshDir("cam-roundtrip");
        PresetStore store = new PresetStore(dir);
        PresetEntry saved = store.create(entry);

        check(saved != null, "camera preset written to disk");

        PresetStore reloadedStore = new PresetStore(dir);
        PresetEntry reloaded = reloadedStore.get(saved.id);

        check(reloaded != null && reloaded.payload.has("camera", BaseType.TYPE_MAP), "reloaded camera map present");

        mchorse.bbs_mod.utils.clips.Clips target = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        com.movablecamera.core.Vec3 placement = new com.movablecamera.core.Vec3(500D, 64D, -200D);
        com.movablecamera.clip.MovableCameraClip applied = ScenePresets.applyCameraTo(
            factory, reloaded.payload.getMap("camera"), target, placement, 100, ""
        );

        check(target.get().size() == 1, "applied clip added to target Clips container");
        check(applied.tick.get() == 100, "applied clip starts at apply cursor tick");
        check(applied.anchorMode.get() == com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD, "world anchor mode restored");
        check(applied.anchorEntity.get().isEmpty(), "world preset carries no character id");

        double dx = placement.x - 120D;
        double dy = placement.y - 70D;
        double dz = placement.z - (-35D);
        float[] samples = {0F, 0.5F, 7.25F, 20F, 33.75F, 40F};

        for (float localT : samples)
        {
            int base = (int) Math.floor(localT);
            float frac = localT - base;
            mchorse.bbs_mod.camera.data.Position expected = evalLocal(src, base, frac);

            /* Evaluate applied through the real container + context path like CameraWorkCameraController. */
            mchorse.bbs_mod.camera.clips.CameraClipContext ctx = new mchorse.bbs_mod.camera.clips.CameraClipContext();
            ctx.clips = target;
            ctx.setup(100 + base, base, frac, applied.layer.get());
            mchorse.bbs_mod.camera.data.Position actual = new mchorse.bbs_mod.camera.data.Position();
            ctx.apply(applied, actual);

            String tag = "t=" + localT;

            assertClose(tag + " world x translated", expected.point.x + dx, actual.point.x, 1E-4);
            assertClose(tag + " world y translated", expected.point.y + dy, actual.point.y, 1E-4);
            assertClose(tag + " world z translated", expected.point.z + dz, actual.point.z, 1E-4);
            assertClose(tag + " yaw exact", expected.angle.yaw, actual.angle.yaw, 1E-3);
            assertClose(tag + " pitch exact", expected.angle.pitch, actual.angle.pitch, 1E-3);
            assertClose(tag + " roll exact", expected.angle.roll, actual.angle.roll, 1E-3);
            assertClose(tag + " fov exact", expected.angle.fov, actual.angle.fov, 1E-3);
        }
    }

    private static void sceneSlotRebindingAndWorldSegments()
    {
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();
        com.movablecamera.clip.MovableCameraClip src = new com.movablecamera.clip.MovableCameraClip();

        src.duration.set(60);
        src.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        src.anchorEntity.set("SOURCE_A");
        src.anchorSlot.set(0);
        src.setBaseOffset(new com.movablecamera.core.Rig(2D, 3D, -1D, 15D, 0D, 0D));
        src.x.insert(0, 0D);
        src.x.insert(30, 6D);
        src.y.insert(0, 1D);
        src.y.insert(30, 2D);
        src.z.insert(0, 0D);
        src.z.insert(30, 3D);
        src.yaw.insert(0, 0D);
        src.yaw.insert(30, 30D);
        src.pitch.insert(0, 0D);
        src.roll.insert(0, 0D);

        com.movablecamera.clip.AnchorSegment worldSeg = new com.movablecamera.clip.AnchorSegment("0");

        worldSeg.start.set(0F);
        worldSeg.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
        worldSeg.setOffset(new com.movablecamera.core.Rig(10D, 80D, 20D, 5D, 0D, 0D));

        com.movablecamera.clip.AnchorSegment charSeg = new com.movablecamera.clip.AnchorSegment("1");

        charSeg.start.set(10F);
        charSeg.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        charSeg.entity.set("SOURCE_C");
        charSeg.slot.set(2);
        charSeg.setOffset(new com.movablecamera.core.Rig(0D, 2D, 4D, -20D, 0D, 0D));

        src.segments.addSegment(worldSeg);
        src.segments.addSegment(charSeg);

        MapType clipMap = factory.toData(src);
        com.movablecamera.core.Vec3 placement = new com.movablecamera.core.Vec3(100D, 10D, -50D);
        java.util.List<String> createdIds = java.util.Arrays.asList("NEW_0", "NEW_1", "NEW_2");

        mchorse.bbs_mod.utils.clips.Clips target = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        com.movablecamera.clip.MovableCameraClip applied = ScenePresets.applySceneCameraTo(
            factory, clipMap, 1, createdIds, target, placement, 50
        );

        check("NEW_1".equals(applied.anchorEntity.get()), "base binding rebound to bind slot 1's new id");
        check(applied.anchorSlot.get() == 1, "anchor_slot updated to bind slot");
        check("NEW_2".equals(applied.segments.all().get(1).entity.get()), "segment binding uses its own slot 2 new id");
        check(applied.anchorPos.get().x == 2D, "character-relative base offset position preserved");

        /* Live evaluation through contextLookup (requires NEW_1 / NEW_2 present in ctx.entities,
         * which PresetUi.applyToEditor guarantees via restartActions -> createEntities). */
        mchorse.bbs_mod.camera.clips.CameraClipContext ctx = new mchorse.bbs_mod.camera.clips.CameraClipContext();
        ctx.clips = target;
        ctx.entities.put("NEW_1", entityProxy(500D, 65D, 600D, 10F, 0F));
        ctx.entities.put("NEW_2", entityProxy(300D, 70D, -100D, -30F, 0F));

        /* t=5: world segment active, its world pos was shifted by placement -> (110, 90, -30), yaw 5. */
        com.movablecamera.core.Rig expectedWorldAnchor = new com.movablecamera.core.Rig(110D, 90D, -30D, 5D, 0D, 0D);
        com.movablecamera.core.Rig expectedWorldCam = com.movablecamera.core.RigMath.compose(expectedWorldAnchor, applied.localPoseAt(5F));
        mchorse.bbs_mod.camera.data.Position actualWorldCam = evalInContext(ctx, applied, 5);

        check(expectedWorldCam.approximately(com.movablecamera.clip.MovableCameraClip.poseOf(actualWorldCam), 1E-3),
            "world segment evaluates at translated world pos, got " + com.movablecamera.clip.MovableCameraClip.poseOf(actualWorldCam));

        /* t=15: character segment bound to NEW_2 -> entity frame (entityYaw + 180) o offset o local. */
        com.movablecamera.core.Rig frameB = com.movablecamera.core.RigMath.entityFrame(300D, 70D, -100D, -30D, 0D, false);
        com.movablecamera.core.Rig expectedCharAnchor = com.movablecamera.core.RigMath.compose(
            frameB, applied.segments.all().get(1).offset()
        );
        com.movablecamera.core.Rig expectedCharCam = com.movablecamera.core.RigMath.compose(expectedCharAnchor, applied.localPoseAt(15F));
        mchorse.bbs_mod.camera.data.Position actualCharCam = evalInContext(ctx, applied, 15);

        assertClose("char segment world x", expectedCharCam.x, actualCharCam.point.x, 1E-3);
        assertClose("char segment world y", expectedCharCam.y, actualCharCam.point.y, 1E-3);
        assertClose("char segment world z", expectedCharCam.z, actualCharCam.point.z, 1E-3);
        assertClose("char segment world yaw", expectedCharCam.yaw, actualCharCam.angle.yaw, 1E-3);
        assertClose("char segment world pitch", expectedCharCam.pitch, actualCharCam.angle.pitch, 1E-3);
        assertClose("char segment world roll", expectedCharCam.roll, actualCharCam.angle.roll, 1E-3);
    }

    private static mchorse.bbs_mod.forms.entities.IEntity entityProxy(double x, double y, double z, float yaw, float pitch)
    {
        return (mchorse.bbs_mod.forms.entities.IEntity) java.lang.reflect.Proxy.newProxyInstance(
            mchorse.bbs_mod.forms.entities.IEntity.class.getClassLoader(),
            new Class<?>[] {mchorse.bbs_mod.forms.entities.IEntity.class},
            (proxy, method, args) ->
            {
                switch (method.getName())
                {
                    case "getX": return x;
                    case "getY": return y;
                    case "getZ": return z;
                    case "getYaw": return yaw;
                    case "getPitch": return pitch;
                    default:
                        Class<?> rt = method.getReturnType();
                        if (rt == boolean.class) return Boolean.FALSE;
                        if (rt == float.class) return 0F;
                        if (rt == double.class) return 0D;
                        if (rt == long.class) return 0L;
                        if (rt == int.class || rt == short.class || rt == byte.class) return 0;
                        return null;
                }
            }
        );
    }

    private static void shiftReplayMapAndTimeOriginPure()
    {
        mchorse.bbs_mod.data.types.MapType keyframes = new mchorse.bbs_mod.data.types.MapType();

        keyframes.put("x", channel(key(200F, 100D), key(220F, 110D)));
        keyframes.put("y", channel(key(210F, 60D)));
        keyframes.put("z", channel(key(205F, -30D)));
        keyframes.put("yaw", channel(key(140F, 45D), key(230F, 90D)));

        MapType replay = new MapType();

        replay.put("keyframes", keyframes);
        replay.putString("form_marker", "untouched");

        MapType copy = (MapType) replay.copy();

        ScenePresets.shiftReplayMap(copy, -10D, 5D, 20D);

        assertClose("original x untouched", 100D, replay.getMap("keyframes").getMap("x").getList("keyframes").get(0).asMap().getDouble("value"), 1E-9);
        assertClose("x shifted", 90D, copy.getMap("keyframes").getMap("x").getList("keyframes").get(0).asMap().getDouble("value"), 1E-9);
        assertClose("y shifted", 65D, copy.getMap("keyframes").getMap("y").getList("keyframes").get(0).asMap().getDouble("value"), 1E-9);
        assertClose("z shifted", -10D, copy.getMap("keyframes").getMap("z").getList("keyframes").get(0).asMap().getDouble("value"), 1E-9);
        assertClose("yaw untouched", 45D, copy.getMap("keyframes").getMap("yaw").getList("keyframes").get(0).asMap().getDouble("value"), 1E-9);
        assertClose("tick untouched", 200D, copy.getMap("keyframes").getMap("x").getList("keyframes").get(0).asMap().getFloat("tick"), 1E-6);
        check("untouched".equals(copy.getString("form_marker")), "non-keyframe field untouched");

        mchorse.bbs_mod.data.types.ListType list = new mchorse.bbs_mod.data.types.ListType();

        list.add(replay);
        check(Math.abs(ScenePresets.packageTimeOrigin(list) - 140F) < 1E-6, "time origin takes earliest tick across all channels, got " + ScenePresets.packageTimeOrigin(list));
        check(ScenePresets.packageTimeOrigin(new mchorse.bbs_mod.data.types.ListType()) == 0F, "empty list time origin is 0");

        mchorse.bbs_mod.data.types.MapType bbsPreset = new MapType();
        mchorse.bbs_mod.data.types.ListType bbsReplays = new mchorse.bbs_mod.data.types.ListType();

        bbsReplays.add(replay);
        bbsPreset.put("replays", bbsReplays);
        PresetEntry converted = BbsReplayPresets.toCharacterPreset(bbsPreset, "Walk");

        check(Math.abs(converted.payload.getFloat("time_origin") - 140F) < 1E-6, "imported BBS replay preset stores relative time origin");
    }

    private static void bbsNativeClipAndLibraryImport() throws Exception
    {
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();

        com.movablecamera.clip.MovableCameraClip camA = new com.movablecamera.clip.MovableCameraClip();
        camA.duration.set(30);
        camA.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
        camA.setBaseOffset(new com.movablecamera.core.Rig(50D, 65D, 20D, 0D, 0D, 0D));
        camA.x.insert(0, 0D);
        camA.x.insert(20, 3D);
        camA.tick.set(0);

        com.movablecamera.clip.MovableCameraClip camB = new com.movablecamera.clip.MovableCameraClip();
        camB.duration.set(30);
        camB.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
        camB.setBaseOffset(new com.movablecamera.core.Rig(70D, 66D, 30D, 0D, 0D, 0D));
        camB.z.insert(0, 1D);
        camB.z.insert(20, 9D);
        camB.tick.set(12);

        File bbsRoot = freshDir("bbs-native");
        File replaysDir = new File(bbsRoot, "replays");
        File clipsDir = new File(bbsRoot, "clips");
        File subDir = new File(replaysDir, "sub");

        subDir.mkdirs();
        clipsDir.mkdirs();

        /* BBS native replay preset (keys at source film ticks 100..120). */
        MapType kf = new MapType();
        kf.put("x", channel(key(100F, 30D), key(120F, 50D)));
        kf.put("y", channel(key(100F, 64D)));
        kf.put("z", channel(key(100F, -10D)));
        MapType repMap = new MapType();
        repMap.put("keyframes", kf);
        MapType bbsReplayData = new MapType();
        mchorse.bbs_mod.data.types.ListType rList = new mchorse.bbs_mod.data.types.ListType();
        rList.add(repMap);
        bbsReplayData.put("replays", rList);

        File walkFile = new File(subDir, "walk.json");
        check(mchorse.bbs_mod.data.DataToString.writeSilently(walkFile, bbsReplayData, true), "write fake BBS replay preset");

        MapType singleClips = new MapType();
        mchorse.bbs_mod.data.types.ListType cList1 = new mchorse.bbs_mod.data.types.ListType();
        cList1.add(factory.toData(camA));
        singleClips.put("clips", cList1);
        File shotFile = new File(clipsDir, "shot.json");
        check(mchorse.bbs_mod.data.DataToString.writeSilently(shotFile, singleClips, true), "write fake BBS clip preset");

        MapType stockClips = new MapType();
        mchorse.bbs_mod.data.types.ListType sList = new mchorse.bbs_mod.data.types.ListType();
        sList.add(factory.toData(new mchorse.bbs_mod.camera.clips.overwrite.KeyframeClip()));
        stockClips.put("clips", sList);
        File stockFile = new File(clipsDir, "stock.json");
        check(mchorse.bbs_mod.data.DataToString.writeSilently(stockFile, stockClips, true), "write stock BBS clip preset");

        PresetStore store = new PresetStore(freshDir("bbs-import-lib"));
        int[] skipped = new int[1];
        List<PresetEntry> imported = store.importBbsPresets(replaysDir, clipsDir, factory, skipped);

        check(imported.size() == 2, "imported 1 replay preset + 1 movable clip preset, got " + imported.size());
        check(skipped[0] == 1, "stock non-movable clip preset skipped with reason counted");
        check(walkFile.isFile() && shotFile.isFile() && stockFile.isFile(), "BBS source files never moved or deleted");

        PresetEntry charEntry = null;
        PresetEntry camEntry = null;

        for (PresetEntry e : imported)
        {
            if (e.isCharacterOnly()) charEntry = e;
            else if (e.kind == PresetKind.CAMERA) camEntry = e;
        }

        check(charEntry != null && "sub".equals(charEntry.category), "BBS replay preset becomes character preset in subfolder category");
        check(Math.abs(charEntry.payload.getFloat("time_origin") - 100F) < 1E-5, "BBS character preset time origin is first key tick 100");
        check(camEntry != null && camEntry.payload.has("camera", BaseType.TYPE_MAP), "BBS movable clip preset becomes camera preset");

        int[] skippedAgain = new int[1];
        List<PresetEntry> second = store.importBbsPresets(replaysDir, clipsDir, factory, skippedAgain);

        check(second.isEmpty() && skippedAgain[0] == 1, "second import skips already-imported sources without re-counting them; unconvertible stock file still skipped");

        /* Multiple world cameras in one BBS clip preset -> multi-camera scene payload with offsets. */
        MapType twoClips = new MapType();
        mchorse.bbs_mod.data.types.ListType twoList = new mchorse.bbs_mod.data.types.ListType();
        twoList.add(factory.toData(camA));
        twoList.add(factory.toData(camB));
        twoClips.put("clips", twoList);
        File twoFile = new File(store.getImportsDir(), "two.json");
        check(mchorse.bbs_mod.data.DataToString.writeSilently(twoFile, twoClips, true), "write multi-clip preset to imports");

        PresetEntry multi = store.importFile(twoFile, "shots", factory);

        check(multi.kind == PresetKind.SCENE && multi.cameraCount() == 2 && multi.characterCount() == 0, "multi-camera clip preset has 2 cameras and 0 replays");
        MapType secondEntry = multi.payload.getList("cameras").get(1).asMap();
        check(secondEntry.getInt("offset_tick", -1) == 12, "second camera keeps 12-tick offset");

        mchorse.bbs_mod.utils.clips.Clips container = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        com.movablecamera.clip.MovableCameraClip appliedB = ScenePresets.applySceneCameraTo(
            factory, secondEntry.getMap("clip"), -1, java.util.Collections.emptyList(), container,
            new com.movablecamera.core.Vec3(200D, 0D, 0D), 40 + secondEntry.getInt("offset_tick", 0)
        );

        check(appliedB.tick.get() == 52, "second camera starts at cursor 40 + offset 12 = 52");
        assertClose("relative anchor x preserved + placed", 220D, appliedB.anchorPos.get().x, 1E-5);
        assertClose("relative anchor y preserved + placed", 1D, appliedB.anchorPos.get().y, 1E-5);
        assertClose("relative anchor z preserved + placed", 10D, appliedB.anchorPos.get().z, 1E-5);
    }

    private static void prepareReplaysSharedByPreviewAndApplyWithoutMutation()
    {
        MapType xChannel = channel(key(20F, 10D), key(40F, 30D));
        mchorse.bbs_mod.data.types.ListType loops = new mchorse.bbs_mod.data.types.ListType();
        MapType loop = new MapType();

        loop.putString("id", "loopA");
        loop.putFloat("start", 20F);
        loop.putFloat("source_end", 40F);
        loop.putFloat("end", 60F);
        loops.add(loop);
        xChannel.put("loops", loops);

        MapType kf = new MapType();

        kf.put("x", xChannel);

        MapType replayMap = new MapType();

        replayMap.put("keyframes", kf);
        replayMap.putString("label", "Hero");

        mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();

        replays.add(replayMap);

        MapType payload = new MapType();

        payload.put("replays", replays);
        payload.put("cameras", new mchorse.bbs_mod.data.types.ListType());
        payload.putFloat("time_origin", 20F);

        List<MapType> prepared = ScenePresets.prepareReplays(payload, new com.movablecamera.core.Vec3(100D, 50D, -30D), 200);

        check(prepared.size() == 1, "one prepared replay map");
        MapType px = prepared.get(0).getMap("keyframes").getMap("x");

        check(px.getList("keyframes").get(0).asMap().getDouble("value", 0D) == 110D, "prepared key shifted by placement x");
        check(px.getList("keyframes").get(0).asMap().getFloat("tick") == 200F, "prepared key shifted from origin tick 20 to start 200");
        check(px.getList("loops").get(0).asMap().getFloat("start") == 200F && px.getList("loops").get(0).asMap().getFloat("end") == 240F, "prepared loop interval shifted with keys");

        /* Source payload must stay untouched (placing the preview never mutates the stored preset). */
        MapType sourceX = replayMap.getMap("keyframes").getMap("x");

        check(sourceX.getList("keyframes").get(0).asMap().getDouble("value", 0D) == 10D, "source payload x value untouched");
        check(sourceX.getList("keyframes").get(0).asMap().getFloat("tick") == 20F, "source payload tick untouched");
        check(sourceX.getList("loops").get(0).asMap().getFloat("start") == 20F, "source loop untouched");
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

    private static void appliedCameraAboveIdleLayer8DrivesLensThroughRealContainer()
    {
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();
        mchorse.bbs_mod.utils.clips.Clips target = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);

        /* BBS's default film layout puts an IdleClip on layer 8 covering 0..200. */
        mchorse.bbs_mod.camera.clips.overwrite.KeyframeClip idle = new mchorse.bbs_mod.camera.clips.overwrite.KeyframeClip();

        idle.layer.set(8);
        idle.tick.set(0);
        idle.duration.set(200);
        idle.x.insert(0, 555D);
        idle.y.insert(0, 64D);
        idle.z.insert(0, 555D);
        target.addClip(idle);

        com.movablecamera.clip.MovableCameraClip src = new com.movablecamera.clip.MovableCameraClip();

        src.duration.set(60);
        src.enabled.set(false); /* source disabled on purpose: applied instance must be active */
        src.setBaseOffset(new com.movablecamera.core.Rig(100D, 64D, 50D, 0D, 0D, 0D));
        src.x.insert(0, 0D);
        src.x.insert(60, 30D);
        src.z.insert(0, 0D);
        src.z.insert(60, -12D);
        src.yaw.insert(0, 0D);
        src.yaw.insert(60, 90D);

        MapType payload = ScenePresets.captureCamera(src, factory);

        src.enabled.set(true); /* reference curve evaluated from an enabled source (payload already carries enabled=false) */

        com.movablecamera.core.Vec3 placement = new com.movablecamera.core.Vec3(300D, 70D, -40D);
        com.movablecamera.clip.MovableCameraClip applied = ScenePresets.applyCameraTo(factory, payload.getMap("camera"), target, placement, 20, "");

        check(applied.layer.get() > idle.layer.get(), "applied preset layer must sit above overlapping layer-8 IdleClip, got " + applied.layer.get());
        check(applied.enabled.get(), "applied preset layer is enabled even when source clip was disabled");

        float[] localTicks = {0F, 15.25F, 30F, 59F};

        for (float localT : localTicks)
        {
            int base = (int) Math.floor(localT);
            float frac = localT - base;
            int filmTick = applied.tick.get() + base;
            mchorse.bbs_mod.camera.data.Position expected = evalLocal(src, base, frac);

            mchorse.bbs_mod.camera.clips.CameraClipContext ctx = new mchorse.bbs_mod.camera.clips.CameraClipContext();

            ctx.clips = target;
            ctx.setup(filmTick, base, frac, 0);

            mchorse.bbs_mod.camera.data.Position actual = new mchorse.bbs_mod.camera.data.Position();

            for (mchorse.bbs_mod.utils.clips.Clip c : target.getClips(filmTick))
            {
                ctx.apply(c, actual);
            }

            double dx = placement.x - 100D;
            double dy = placement.y - 64D;
            double dz = placement.z - 50D;

            assertClose("container arbitration t=" + localT + " x (not IdleClip 555)", expected.point.x + dx, actual.point.x, 1E-4);
            assertClose("container arbitration t=" + localT + " y", expected.point.y + dy, actual.point.y, 1E-4);
            assertClose("container arbitration t=" + localT + " z", expected.point.z + dz, actual.point.z, 1E-4);
            assertClose("container arbitration yaw", expected.angle.yaw, actual.angle.yaw, 1E-3);
        }

        /* Non-overlapping higher-layer clip does not inflate the applied layer unnecessarily. */
        mchorse.bbs_mod.utils.clips.Clips sparse = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        mchorse.bbs_mod.camera.clips.overwrite.KeyframeClip farClip = new mchorse.bbs_mod.camera.clips.overwrite.KeyframeClip();

        farClip.layer.set(8);
        farClip.tick.set(500);
        farClip.duration.set(20);
        sparse.addClip(farClip);

        com.movablecamera.clip.MovableCameraClip early = new com.movablecamera.clip.MovableCameraClip();

        early.duration.set(40);
        early.tick.set(20);

        check(ScenePresets.findFreeLayerAboveOverlap(sparse, early) == 0, "non-overlapping layer-8 clip does not force layer 9");

        /* Partially keyed non-additive clip: applyClip must equal trajectory formula compose(anchor, localPoseAt). */
        com.movablecamera.clip.MovableCameraClip partial = new com.movablecamera.clip.MovableCameraClip();

        partial.duration.set(40);
        partial.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
        partial.setBaseOffset(new com.movablecamera.core.Rig(10D, 20D, 30D, 40D, -15D, 8D));
        partial.x.insert(0, 0D);
        partial.x.insert(40, 20D); /* y, z, yaw, pitch, roll intentionally left empty */

        for (float localT : new float[] {0F, 7.5F, 21.3F, 40F})
        {
            int base = (int) Math.floor(localT);
            float frac = localT - base;
            mchorse.bbs_mod.camera.data.Position viaApply = evalLocal(partial, base, frac);
            com.movablecamera.core.Rig viaTrajectory = com.movablecamera.core.RigMath.compose(
                partial.anchorWorldAt(localT, false, null), partial.localPoseAt(localT)
            );

            check(viaTrajectory.approximately(com.movablecamera.clip.MovableCameraClip.poseOf(viaApply), 1E-4D),
                "applyClip matches trajectory formula on empty channels at t=" + localT + ": " + viaApply.point.x + " vs " + viaTrajectory.x);
        }
    }

    private static void timeShiftMapAndOriginCoverLoopsPropertiesActions()
    {
        MapType xChannel = channel(key(10F, 100D), key(20F, 110D));
        mchorse.bbs_mod.data.types.ListType loops = new mchorse.bbs_mod.data.types.ListType();
        MapType loop = new MapType();

        loop.putString("id", "L1");
        loop.putFloat("start", 10F);
        loop.putFloat("source_end", 20F);
        loop.putFloat("end", 40F);
        loops.add(loop);
        xChannel.put("loops", loops);

        MapType keyframes = new MapType();

        keyframes.put("x", xChannel);

        MapType propChannel = channel(key(12F, 1D), key(22F, 2D));
        MapType track = new MapType();

        track.put("channel", propChannel);
        mchorse.bbs_mod.data.types.ListType tracks = new mchorse.bbs_mod.data.types.ListType();

        tracks.add(track);

        MapType props = new MapType();

        props.put("tracks", tracks);

        MapType action = new MapType();

        action.putInt("tick", 14);
        action.putInt("duration", 4);

        mchorse.bbs_mod.data.types.ListType actions = new mchorse.bbs_mod.data.types.ListType();

        actions.add(action);

        MapType replayMap = new MapType();

        replayMap.put("keyframes", keyframes);
        replayMap.put("properties", props);
        replayMap.put("actions", actions);

        ScenePresets.shiftReplayTimeMap(replayMap, 100F);

        check(xChannel.getList("keyframes").get(0).asMap().getFloat("tick") == 110F, "keyframe tick shifted");
        MapType shiftedLoop = xChannel.getList("loops").get(0).asMap();

        check(shiftedLoop.getFloat("start") == 110F && shiftedLoop.getFloat("source_end") == 120F && shiftedLoop.getFloat("end") == 140F, "KeyframeLoop interval shifted with keys");
        check(propChannel.getList("keyframes").get(0).asMap().getFloat("tick") == 112F, "property track tick shifted");
        check(action.getInt("tick") == 114, "action clip tick shifted");

        ScenePresets.shiftReplayTimeMap(replayMap, -200F);

        check(action.getInt("tick") == 0, "action tick clamps at 0 under negative shift");
        check(xChannel.getList("loops").get(0).asMap().getFloat("start") == -90F, "loop start shifts without being dropped");

        MapType originProbe = new MapType();
        MapType kf = new MapType();

        kf.put("x", channel(key(10F, 0D)));
        originProbe.put("keyframes", kf);

        MapType propOnly = new MapType();
        MapType trackOnly = new MapType();
        MapType propsOnly = new MapType();
        mchorse.bbs_mod.data.types.ListType tracksOnly = new mchorse.bbs_mod.data.types.ListType();

        trackOnly.put("channel", channel(key(3F, 1D)));
        tracksOnly.add(trackOnly);
        propsOnly.put("tracks", tracksOnly);
        propOnly.put("properties", propsOnly);

        MapType actionOnly = new MapType();
        MapType act = new MapType();
        mchorse.bbs_mod.data.types.ListType acts = new mchorse.bbs_mod.data.types.ListType();

        act.putInt("tick", 7);
        acts.add(act);
        actionOnly.put("actions", acts);

        mchorse.bbs_mod.data.types.ListType list = new mchorse.bbs_mod.data.types.ListType();

        list.add(originProbe);
        list.add(propOnly);
        list.add(actionOnly);

        check(ScenePresets.packageTimeOrigin(list) == 3F, "packageTimeOrigin includes property tracks, got " + ScenePresets.packageTimeOrigin(list));

        MapType maxProbe = (MapType) propOnly.copy();
        mchorse.bbs_mod.data.types.ListType lateTracks = new mchorse.bbs_mod.data.types.ListType();
        MapType lateTrack = new MapType();

        lateTrack.put("channel", channel(key(250F, 1D)));
        lateTracks.add(lateTrack);
        maxProbe.getMap("properties").put("tracks", lateTracks);

        check(ScenePresets.packageMaxTick(maxProbe) == 250F, "packageMaxTick reads property track max tick");
    }

    private static void storeCanonicalFileIdAndSubtreeSearch() throws Exception
    {
        File dir = freshDir("store-canonical-id");
        PresetStore store = new PresetStore(dir);

        PresetEntry seed = new PresetEntry();

        seed.name = "镜头A";
        seed.kind = PresetKind.CAMERA;
        seed.category = "Moves/Orbit";
        seed.payload = new MapType();
        seed.payload.put("camera", new MapType());
        seed.id = "inside_id";

        File nonAsciiFile = new File(store.getPresetsDir(), "镜头.json");

        check(mchorse.bbs_mod.data.DataToString.writeSilently(nonAsciiFile, seed.toData(), true), "wrote seed preset with non-ASCII filename");

        store.reload();

        check(store.size() == 1, "one preset loaded after canonicalization");
        check(!nonAsciiFile.exists(), "non-ASCII filename migrated away");

        PresetEntry loaded = store.all().get(0);
        File canonicalFile = new File(store.getPresetsDir(), loaded.id + ".json");

        check(canonicalFile.isFile(), "canonical file exists for loaded id " + loaded.id);
        check(store.save(loaded), "saving canonicalized preset succeeds");

        File[] jsonFiles = store.getPresetsDir().listFiles((d, n) -> n.endsWith(".json"));

        check(jsonFiles != null && jsonFiles.length == 1, "save after reload never spawns a duplicate file");

        PresetStore reloaded = new PresetStore(dir);

        check(reloaded.size() == 1 && reloaded.get(loaded.id) != null, "id stable across second reload");

        PresetEntry root = new PresetEntry();

        root.name = "RootItem";
        root.category = "";
        root.payload = new MapType();
        root.payload.put("camera", new MapType());
        check(store.create(root) != null, "root preset created");

        PresetEntry parentOnly = new PresetEntry();

        parentOnly.name = "ParentItem";
        parentOnly.category = "Moves";
        parentOnly.payload = new MapType();
        parentOnly.payload.put("camera", new MapType());
        check(store.create(parentOnly) != null, "parent category preset created");

        check(store.search("", null, "Moves", null, false).size() == 2, "parent category filter matches subtree items");
        check(store.search("", null, "", null, false).size() == 1, "empty category filter matches root items only");
        check(store.countInCategoryTree("Moves") == 2 && store.countInCategory("Moves") == 1, "subtree vs exact category counts");

        PresetEntry copy = store.duplicate(loaded.id, " copy");

        check(copy != null && copy.name.endsWith(" copy"), "localized duplicate suffix applied");
    }

    private static void presetPrecheckSortAndLensCalibratorLoop()
    {
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();

        com.movablecamera.clip.MovableCameraClip staticSrc = new com.movablecamera.clip.MovableCameraClip();

        staticSrc.x.insert(0, 3D);
        staticSrc.y.insert(0, 1D);

        MapType staticPayload = ScenePresets.captureCamera(staticSrc, factory);
        PresetEntry staticEntry = new PresetEntry();

        staticEntry.kind = PresetKind.CAMERA;
        staticEntry.payload = staticPayload;

        PresetPrecheck.Result pre1 = PresetPrecheck.check(staticEntry);

        check(pre1.staticCamera, "single-key camera preset flagged static");
        check(pre1.cameraCount == 1 && !pre1.legacyNeedsEntity, "camera precheck basics");

        staticEntry.kind = PresetKind.SCENE;
        staticEntry.payload = new MapType();
        staticEntry.payload.put("replays", new mchorse.bbs_mod.data.types.ListType());
        mchorse.bbs_mod.data.types.ListType camList = new mchorse.bbs_mod.data.types.ListType();
        MapType entryMap = new MapType();
        MapType badClip = (MapType) factory.toData(staticSrc).copy();

        badClip.putInt("anchor_mode", 1);
        entryMap.put("clip", badClip);
        entryMap.putInt("bind", 4);
        camList.add(entryMap);
        staticEntry.payload.put("cameras", camList);

        PresetPrecheck.Result badSlot = PresetPrecheck.check(staticEntry);

        check(badSlot.invalidSlotBinding && !badSlot.legacyNeedsEntity && badSlot.blockingWithoutFilmTarget(), "scene invalid slot flagged as slot error, not legacy target picker");

        staticEntry.kind = PresetKind.CAMERA;
        staticEntry.payload = ScenePresets.captureCamera(staticSrc, factory);
        staticEntry.payload.getMap("camera").putInt("anchor_mode", 1);

        PresetPrecheck.Result legacy = PresetPrecheck.check(staticEntry);

        check(legacy.legacyNeedsEntity && !legacy.invalidSlotBinding, "legacy camera preset needs target entity and is solvable in film");

        List<PresetEntry> sortInput = new java.util.ArrayList<>();
        PresetEntry eA = new PresetEntry();

        eA.name = "Beta";
        eA.updatedAt = 200L;
        eA.favorite = false;

        PresetEntry eB = new PresetEntry();

        eB.name = "Alpha";
        eB.updatedAt = 100L;
        eB.favorite = true;

        PresetEntry eC = new PresetEntry();

        eC.name = "Gamma";
        eC.updatedAt = 300L;
        eC.lastUsedAt = 500L;
        eC.favorite = false;

        sortInput.add(eA);
        sortInput.add(eB);
        sortInput.add(eC);

        check(PresetSort.DEFAULT.sorted(sortInput).get(0).name.equals("Alpha"), "DEFAULT sort puts favorites first");
        check(PresetSort.RECENTLY_UPDATED.sorted(sortInput).get(0).name.equals("Gamma"), "RECENTLY_UPDATED sort orders by updatedAt desc");
        check(PresetSort.RECENTLY_USED.sorted(sortInput).get(0).name.equals("Gamma"), "RECENTLY_USED sort orders by lastUsedAt desc");
        check(PresetSort.NAME.sorted(sortInput).get(0).name.equals("Alpha") && sortInput.get(0).name.equals("Beta"), "NAME sort alphabetical and never mutates input list");

        /* LensCalibrator end-to-end inspect -> apply -> verify on real clip + Clips. */
        mchorse.bbs_mod.utils.clips.Clips container = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        mchorse.bbs_mod.camera.clips.overwrite.KeyframeClip blocker = new mchorse.bbs_mod.camera.clips.overwrite.KeyframeClip();

        blocker.layer.set(8);
        blocker.tick.set(0);
        blocker.duration.set(200);
        blocker.x.insert(0, 999D);
        container.addClip(blocker);

        com.movablecamera.clip.MovableCameraClip clip = new com.movablecamera.clip.MovableCameraClip();

        clip.duration.set(60);
        clip.tick.set(10);
        clip.layer.set(1);
        clip.enabled.set(false);
        clip.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        clip.anchorEntity.set("missing_char");
        clip.setBaseOffset(new com.movablecamera.core.Rig(2D, 3D, -1D, 0D, 0D, 0D));
        clip.x.insert(0, 0D);
        clip.x.insert(60, 12D);
        clip.y.insert(0, 0D);
        clip.y.insert(60, 3D);

        container.addClip(clip);

        LensCalibrator.EntityFrameAt frames = (id, filmTime, follow) ->
            "hero".equals(id) ? com.movablecamera.core.RigMath.entityFrame(50D + filmTime, 64D, 100D, 30F, 0F, follow) : null;

        LensCalibrator.Session session = new LensCalibrator.Session();

        session.clip = clip;
        session.cameraClips = container;
        session.entityFrames = frames;
        session.cursorFilmTick = 20F; /* local time 10 inside clip */

        com.movablecamera.core.LensCalibration.Report initial = LensCalibrator.inspect(session);

        check(initial.has(com.movablecamera.core.LensCalibration.Code.LAYER_DISABLED), "disabled layer detected by LensCalibrator");
        check(initial.has(com.movablecamera.core.LensCalibration.Code.HIGHER_LAYER_OCCLUSION), "layer-8 blocker detected by LensCalibrator");
        check(initial.has(com.movablecamera.core.LensCalibration.Code.BROKEN_BASE_BINDING), "missing character binding detected");

        com.movablecamera.core.LensCalibration.Plan plan = com.movablecamera.core.LensCalibration.Plan.recommended(
            LensCalibrator.inspectInput(session), initial
        );
        LensCalibrator.ApplyResult applied = LensCalibrator.apply(session, plan);

        check(!applied.rejected, "recommended calibration not rejected");
        check(clip.enabled.get() && clip.layer.get() > 8, "layer enabled and lifted above blocker");
        check(clip.anchorMode.get() == com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD && clip.anchorEntity.get().isEmpty(), "broken base binding converted to world anchor");
        check(!applied.afterReport.has(com.movablecamera.core.LensCalibration.Code.LAYER_DISABLED)
            && !applied.afterReport.has(com.movablecamera.core.LensCalibration.Code.HIGHER_LAYER_OCCLUSION), "post-calibration report cleared state blockers");

        /* Real container arbitration moves the camera after calibration. */
        mchorse.bbs_mod.camera.data.Position pA = evalContainerAt(container, clip, 11, 0F);
        mchorse.bbs_mod.camera.data.Position pB = evalContainerAt(container, clip, 61, 0F);

        check(Math.abs(pB.point.x - pA.point.x) > 5D, "camera position changes over time through real Clips + CameraClipContext path");

        /* Idempotency: running the exact same plan again makes zero changes. */
        LensCalibrator.ApplyResult second = LensCalibrator.apply(session, plan);

        check(second.changes.isEmpty(), "state calibration is idempotent (second run has empty change list), got " + second.changes);

        /* Anchor position calibration to target XYZ with closed-loop verification. */
        com.movablecamera.core.LensCalibration.Plan posPlan = new com.movablecamera.core.LensCalibration.Plan();

        posPlan.alignAnchorPosition = true;
        posPlan.targetX = 123.5D;
        posPlan.targetY = 80.25D;
        posPlan.targetZ = -45.75D;

        LensCalibrator.ApplyResult posResult = LensCalibrator.apply(session, posPlan);

        check(!posResult.rejected && posResult.verification.passed && posResult.verification.positionError <= 1E-4D, "anchor position aligned with verified error <= 1e-4");
        check(Math.abs(clip.anchorPos.get().x - 123.5D) < 1E-6D && Math.abs(clip.anchorPos.get().z - (-45.75D)) < 1E-6D, "anchorPos value equals requested XYZ");

        /* Counterexample 1: NaN target is rejected with zero partial writes. */
        com.movablecamera.core.Rig snapshotAnchor = clip.anchorOffset();
        com.movablecamera.core.LensCalibration.Plan badPlan = new com.movablecamera.core.LensCalibration.Plan();

        badPlan.enableLayer = false;
        badPlan.liftAboveOccluders = false;
        badPlan.repairBrokenBindingsToWorld = false;
        badPlan.alignAnchorPosition = true;
        badPlan.targetX = Double.NaN;
        badPlan.targetY = 80D;
        badPlan.targetZ = 10D;

        LensCalibrator.ApplyResult badResult = LensCalibrator.apply(session, badPlan);

        check(badResult.rejected && clip.anchorOffset().approximately(snapshotAnchor, 1E-9D), "NaN target rejected and anchor untouched");

        /* Counterexample 2: entity binding with missing frame and repair disabled -> rejected cleanly. */
        com.movablecamera.clip.MovableCameraClip charClip = new com.movablecamera.clip.MovableCameraClip();

        charClip.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        charClip.anchorEntity.set("ghost");
        charClip.setBaseOffset(new com.movablecamera.core.Rig(1D, 2D, 3D, 0D, 0D, 0D));

        LensCalibrator.Session ghostSession = new LensCalibrator.Session();

        ghostSession.clip = charClip;
        ghostSession.entityFrames = (id, t, fp) -> null;
        ghostSession.cursorFilmTick = 0F;

        com.movablecamera.core.LensCalibration.Plan ghostPlan = new com.movablecamera.core.LensCalibration.Plan();

        ghostPlan.alignAnchorPosition = true;
        ghostPlan.repairBrokenBindingsToWorld = false;
        ghostPlan.targetX = 10D;
        ghostPlan.targetY = 70D;
        ghostPlan.targetZ = 10D;

        LensCalibrator.ApplyResult ghostResult = LensCalibrator.apply(ghostSession, ghostPlan);

        check(ghostResult.rejected && "ghost".equals(charClip.anchorEntity.get()) && charClip.anchorMode.get() == 1, "unresolvable character binding rejected without mutating mode or entity");

        /* Character-relative position calibration: offset solved in moving character frame. */
        LensCalibrator.Session charOkSession = new LensCalibrator.Session();

        charOkSession.clip = charClip;
        charOkSession.entityFrames = frames;
        charOkSession.cursorFilmTick = 5F;

        charClip.anchorEntity.set("hero"); /* switch to the character id the test lookup resolves */

        LensCalibrator.ApplyResult charPosResult = LensCalibrator.apply(charOkSession, charAlignPlan(frames, 500D, 90D, -200D));

        check(!charPosResult.rejected && charPosResult.verification.passed, "character-bound anchor position calibrated in entity frame with verified residual");

        /* Bake viewport pose at cursor with yaw wrap near 350 -> small positive target yaw (no 350-deg spin). */
        com.movablecamera.clip.MovableCameraClip yawClip = new com.movablecamera.clip.MovableCameraClip();

        yawClip.duration.set(100);
        yawClip.yaw.insert(0, 348D);
        yawClip.yaw.insert(100, 352D);
        yawClip.x.insert(0, 0D);
        yawClip.x.insert(100, 20D);

        LensCalibrator.Session bakeSession = new LensCalibrator.Session();

        bakeSession.clip = yawClip;
        bakeSession.cursorFilmTick = 50F;
        bakeSession.viewportPose = new com.movablecamera.core.Rig(5D, 70D, -3D, 6D, -12D, 0D);

        com.movablecamera.core.LensCalibration.Plan bakePlan = new com.movablecamera.core.LensCalibration.Plan();

        bakePlan.bakePoseAtCursor = true;

        LensCalibrator.ApplyResult bakeResult = LensCalibrator.apply(bakeSession, bakePlan);

        check(!bakeResult.rejected && bakeResult.verification.passed && bakeResult.verification.positionError <= 1E-4D && bakeResult.verification.angleErrorDeg <= 0.05D, "baked pose at cursor verified");
        check(yawClip.yaw.interpolate(50F) > 350D && yawClip.yaw.interpolate(50F) < 370D, "baked yaw unwrapped near curve instead of jumping 350->6, got " + yawClip.yaw.interpolate(50F));

        /* Baking on an additive layer turns additive off automatically and drives applyClip to target. */
        com.movablecamera.clip.MovableCameraClip addClip = new com.movablecamera.clip.MovableCameraClip();

        addClip.duration.set(40);
        addClip.additive.set(true);
        addClip.x.insert(0, 0D);
        addClip.x.insert(40, 10D);

        LensCalibrator.Session addSession = new LensCalibrator.Session();

        addSession.clip = addClip;
        addSession.cursorFilmTick = 12F;
        addSession.viewportPose = new com.movablecamera.core.Rig(42D, 75D, -19D, 33D, -8D, 0D);

        com.movablecamera.core.LensCalibration.Plan addBake = new com.movablecamera.core.LensCalibration.Plan();

        addBake.bakePoseAtCursor = true;
        LensCalibrator.ApplyResult addRes = LensCalibrator.apply(addSession, addBake);

        check(!addRes.rejected && !addClip.additive.get() && addClip.getUnderneath() == null, "bake on additive turns additive off");

        /* Evaluate through real CameraClip.apply -> applyClip non-additive path (no below clip -> identity underneath). */
        mchorse.bbs_mod.camera.clips.CameraClipContext bakeCtx = new mchorse.bbs_mod.camera.clips.CameraClipContext();

        bakeCtx.setup(addClip.tick.get() + 12, 12, 0F, 0);
        mchorse.bbs_mod.camera.data.Position bakedActual = new mchorse.bbs_mod.camera.data.Position();

        bakeCtx.apply(addClip, bakedActual);

        com.movablecamera.core.Rig evaluatedPose = com.movablecamera.clip.MovableCameraClip.poseOf(bakedActual);

        check(com.movablecamera.core.LensCalibration.verifyTarget(addSession.viewportPose, evaluatedPose).passed, "real applyClip evaluates to baked target pose after additive disable");

        /* Character time alignment: overlap reported, align shifts span once, idempotent second run. */
        final float[] spanBox = {200F, 260F};
        com.movablecamera.clip.MovableCameraClip timed = new com.movablecamera.clip.MovableCameraClip();

        timed.tick.set(50);
        timed.duration.set(60);
        timed.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        timed.anchorEntity.set("hero");

        LensCalibrator.Session timeSession = new LensCalibrator.Session();

        timeSession.clip = timed;
        timeSession.entityFrames = frames;
        timeSession.cursorFilmTick = 50F;
        timeSession.replayTickSpan = (id) -> spanBox.clone();
        timeSession.characterTimeShifter = (id, delta) ->
        {
            spanBox[0] += delta;
            spanBox[1] += delta;
            return true;
        };

        check(LensCalibrator.inspect(timeSession).has(com.movablecamera.core.LensCalibration.Code.CHARACTER_TIME_MISALIGN), "zero-overlap character timing flagged");

        com.movablecamera.core.LensCalibration.Plan timePlan = new com.movablecamera.core.LensCalibration.Plan();

        timePlan.alignCharacterTime = true;

        LensCalibrator.ApplyResult timeResult = LensCalibrator.apply(timeSession, timePlan);

        check(!timeResult.rejected && timeResult.changes.contains("character_time") && Math.abs(spanBox[0] - 50F) < 1E-4F, "character track shifted so its start matches clip start");

        LensCalibrator.ApplyResult timeSecond = LensCalibrator.apply(timeSession, timePlan);

        check(!timeSecond.changes.contains("character_time"), "character time alignment idempotent when already aligned");
    }

    private static com.movablecamera.core.LensCalibration.Plan charAlignPlan(LensCalibrator.EntityFrameAt frames, double x, double y, double z)
    {
        com.movablecamera.core.LensCalibration.Plan plan = new com.movablecamera.core.LensCalibration.Plan();

        plan.alignAnchorPosition = true;
        plan.repairBrokenBindingsToWorld = false;
        plan.targetX = x;
        plan.targetY = y;
        plan.targetZ = z;

        return plan;
    }

    private static mchorse.bbs_mod.camera.data.Position evalContainerAt(mchorse.bbs_mod.utils.clips.Clips container, com.movablecamera.clip.MovableCameraClip clip, int filmTick, float transition)
    {
        mchorse.bbs_mod.camera.clips.CameraClipContext ctx = new mchorse.bbs_mod.camera.clips.CameraClipContext();

        ctx.clips = container;
        ctx.setup(filmTick, filmTick - clip.tick.get(), transition, 0);

        mchorse.bbs_mod.camera.data.Position pos = new mchorse.bbs_mod.camera.data.Position();

        for (mchorse.bbs_mod.utils.clips.Clip c : container.getClips(filmTick))
        {
            ctx.apply(c, pos);
        }

        return pos;
    }
}
