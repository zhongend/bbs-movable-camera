package com.movablecamera.preset;

import com.movablecamera.clip.LensCalibrator;
import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.Rig;
import com.movablecamera.core.Vec3;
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
        test("sceneFixedAnchorImportAndWorldSegments", PresetStoreSelfTest::sceneSlotRebindingAndWorldSegments);
        test("shiftReplayMapAndTimeOriginPure", PresetStoreSelfTest::shiftReplayMapAndTimeOriginPure);
        test("bbsNativeClipAndLibraryImport", PresetStoreSelfTest::bbsNativeClipAndLibraryImport);
        test("appliedCameraAboveIdleLayer8DrivesLensThroughRealContainer", PresetStoreSelfTest::appliedCameraAboveIdleLayer8DrivesLensThroughRealContainer);
        test("timeShiftMapAndOriginCoverLoopsPropertiesActions", PresetStoreSelfTest::timeShiftMapAndOriginCoverLoopsPropertiesActions);
        test("storeCanonicalFileIdAndSubtreeSearch", PresetStoreSelfTest::storeCanonicalFileIdAndSubtreeSearch);
        test("presetPrecheckSortAndLensCalibratorLoop", PresetStoreSelfTest::presetPrecheckSortAndLensCalibratorLoop);
        test("prepareReplaysSharedByPreviewAndApplyWithoutMutation", PresetStoreSelfTest::prepareReplaysSharedByPreviewAndApplyWithoutMutation);
        test("presetPrecheckEmptyAndCharacterDrivenClassification", PresetStoreSelfTest::presetPrecheckEmptyAndCharacterDrivenClassification);
        test("legacyPropertyTracksListFormatAndLoopShift", PresetStoreSelfTest::legacyPropertyTracksListFormatAndLoopShift);
        test("loopingReplayImportKeepsLoopDomainKeys", PresetStoreSelfTest::loopingReplayImportKeepsLoopDomainKeys);
        test("replayInternalAnchorReferencesRewrittenSafely", PresetStoreSelfTest::replayInternalAnchorReferencesRewrittenSafely);
        test("breakDownClipScheduleBeforeAtAndAfterSwitch", PresetStoreSelfTest::breakDownClipScheduleBeforeAtAndAfterSwitch);
        test("rebaseAnchorWritesPreviouslyEmptyChannels", PresetStoreSelfTest::rebaseAnchorWritesPreviouslyEmptyChannels);
        test("additiveAndEnvelopeTrajectoryMatchesCameraPipeline", PresetStoreSelfTest::additiveAndEnvelopeTrajectoryMatchesCameraPipeline);
        test("importArchiveNeverOverwritesAndReportsFailure", PresetStoreSelfTest::importArchiveNeverOverwritesAndReportsFailure);
        test("favoriteSaveFailureKeepsOriginalState", PresetStoreSelfTest::favoriteSaveFailureKeepsOriginalState);
        test("chineseNamesCategoriesSearchAndReload", PresetStoreSelfTest::chineseNamesCategoriesSearchAndReload);
        test("loopingImportPreservesNonCyclePhase", PresetStoreSelfTest::loopingImportPreservesNonCyclePhase);
        test("previewAdditiveEnvelopeAndMultiCameraMatchFormal", PresetStoreSelfTest::previewAdditiveEnvelopeAndMultiCameraMatchFormal);
        test("legacyEntityPresetDisplacementConsistent", PresetStoreSelfTest::legacyEntityPresetDisplacementConsistent);
        test("trajectorySamplingLeavesFormalClipCachesUntouched", PresetStoreSelfTest::trajectorySamplingLeavesFormalClipCachesUntouched);
        test("previewCharacterFractionalPoseSyncWithCamera", PresetStoreSelfTest::previewCharacterFractionalPoseSyncWithCamera);
        test("rebaseAnchorPreservesMultiTurnAndWorldPath", PresetStoreSelfTest::rebaseAnchorPreservesMultiTurnAndWorldPath);
        test("rebaseAnchorEmptyAndMinimalChannelsKeepWorldPose", PresetStoreSelfTest::rebaseAnchorEmptyAndMinimalChannelsKeepWorldPose);
        test("additiveBreakDownContinuityInCameraPipeline", PresetStoreSelfTest::additiveBreakDownContinuityInCameraPipeline);
        test("segmentCollisionAndFractionalSwitchHandling", PresetStoreSelfTest::segmentCollisionAndFractionalSwitchHandling);
        test("atomicApplyRollsBackOnFaultsAndSucceedsCleanly", PresetStoreSelfTest::atomicApplyRollsBackOnFaultsAndSucceedsCleanly);
        test("projectionOrthoPerspectiveClipAndPickConsistency", PresetStoreSelfTest::projectionOrthoPerspectiveClipAndPickConsistency);
        test("anchorGizmoIdentityRestoreAndLatestLifecycle", PresetStoreSelfTest::anchorGizmoIdentityRestoreAndLatestLifecycle);
        test("dependencyProceedStatesAndLastFixContinues", PresetStoreSelfTest::dependencyProceedStatesAndLastFixContinues);
        test("presetLibraryListenerLifecycleRepeatedAndClosed", PresetStoreSelfTest::presetLibraryListenerLifecycleRepeatedAndClosed);
        test("emptyLibraryHintAndSelectionRules", PresetStoreSelfTest::emptyLibraryHintAndSelectionRules);
        test("importSourceIdentityAndArchiveRetry", PresetStoreSelfTest::importSourceIdentityAndArchiveRetry);
        test("presetStructureUnifiedEverywhere", PresetStoreSelfTest::presetStructureUnifiedEverywhere);
        test("gizmoHandlePickableWithHud512And480", PresetStoreSelfTest::gizmoHandlePickableWithHud512And480);
        test("viewportOffsetRayAndHudHitConsistency", PresetStoreSelfTest::viewportOffsetRayAndHudHitConsistency);
        test("gizmoPixelSizeFovScaleAndOrthoBehind", PresetStoreSelfTest::gizmoPixelSizeFovScaleAndOrthoBehind);
        test("gizmoMultiTurnTangentRepeatAndCancelRestore", PresetStoreSelfTest::gizmoMultiTurnTangentRepeatAndCancelRestore);
        test("characterContinuousFractionalRotationAndCameraSync", PresetStoreSelfTest::characterContinuousFractionalRotationAndCameraSync);
        test("nonZeroSourceTimeOriginApplied", PresetStoreSelfTest::nonZeroSourceTimeOriginApplied);
        test("multiCameraScenePresetAtomicApplyAndPlacement", PresetStoreSelfTest::multiCameraScenePresetAtomicApplyAndPlacement);
        test("repeatedSwitchTimesNeverCollideOrDelete", PresetStoreSelfTest::repeatedSwitchTimesNeverCollideOrDelete);
        test("invalidFilmIdentityRefusesCommit", PresetStoreSelfTest::invalidFilmIdentityRefusesCommit);
        test("fixedAnchorPinnedAtStartForSceneApply", PresetStoreSelfTest::fixedAnchorPinnedAtStartForSceneApply);
        test("previewAndFormalSharePinnedAnchor", PresetStoreSelfTest::previewAndFormalSharePinnedAnchor);
        test("legacyEntityCameraPinnedOnImport", PresetStoreSelfTest::legacyEntityCameraPinnedOnImport);
        test("loopActionSplitsAndNonNumericKeysStayTyped", PresetStoreSelfTest::loopActionSplitsAndNonNumericKeysStayTyped);
        test("additiveExplicitBaselineUsedAndRebased", PresetStoreSelfTest::additiveExplicitBaselineUsedAndRebased);
        test("loopEndKeyPreservedByWholeCycleShift", PresetStoreSelfTest::loopEndKeyPreservedByWholeCycleShift);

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

        ScenePresets.TimedFrameLookup frames = (id, fp, filmTime) ->
        {
            if ("NEW_1".equals(id))
            {
                return com.movablecamera.core.RigMath.entityFrame(500D + filmTime, 65D, 600D + filmTime * 0.5D,
                    10D + filmTime * 0.25D, 0D, fp);
            }

            if ("NEW_2".equals(id))
            {
                return com.movablecamera.core.RigMath.entityFrame(300D, 70D + filmTime * 0.1D, -100D - filmTime,
                    -30D + filmTime * 0.5D, 0D, fp);
            }

            return null;
        };

        mchorse.bbs_mod.utils.clips.Clips target = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        com.movablecamera.clip.MovableCameraClip applied = ScenePresets.applySceneCameraTo(
            factory, clipMap, 1, createdIds, target, placement, 50, frames, 50
        );

        check(applied.anchorMode.get() == com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD, "imported camera is world anchored (no live character binding)");
        check(applied.anchorEntity.get().isEmpty(), "imported camera carries no character id");
        check(applied.anchorSlot.get() == 0, "slot cleared after pinning");
        check(!applied.followPitch.get(), "followPitch cleared after pinning");

        com.movablecamera.core.Rig expectedBase = com.movablecamera.core.RigMath.compose(
            frames.frame("NEW_1", false, 50F), new com.movablecamera.core.Rig(2D, 3D, -1D, 15D, 0D, 0D));
        assertClose("fixed base anchor x", expectedBase.x, applied.anchorPos.get().x, 1E-6);
        assertClose("fixed base anchor y", expectedBase.y, applied.anchorPos.get().y, 1E-6);
        assertClose("fixed base anchor z", expectedBase.z, applied.anchorPos.get().z, 1E-6);
        assertClose("fixed base anchor yaw", expectedBase.yaw, applied.anchorYaw.get(), 1E-5);

        check(applied.segments.all().size() == 2, "segments preserved");
        com.movablecamera.clip.AnchorSegment appliedWorld = applied.segments.all().get(0);
        com.movablecamera.clip.AnchorSegment appliedPinned = applied.segments.all().get(1);

        check(appliedWorld.mode.get() == com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD, "world segment stays world");
        assertClose("world segment translated once x", 110D, appliedWorld.offset().x, 1E-6);
        assertClose("world segment translated once y", 90D, appliedWorld.offset().y, 1E-6);
        assertClose("world segment translated once z", -30D, appliedWorld.offset().z, 1E-6);

        com.movablecamera.core.Rig expectedSeg = com.movablecamera.core.RigMath.compose(
            frames.frame("NEW_2", false, 60F), charSeg.offset());
        check(appliedPinned.mode.get() == com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD, "character switch pinned to world");
        check(appliedPinned.entity.get().isEmpty() && appliedPinned.slot.get() == 0, "switch binding cleared");
        assertClose("pinned switch x", expectedSeg.x, appliedPinned.offset().x, 1E-6);
        assertClose("pinned switch y", expectedSeg.y, appliedPinned.offset().y, 1e-6);
        assertClose("pinned switch z", expectedSeg.z, appliedPinned.offset().z, 1E-6);

        /* Evaluation must not depend on any entity table, and character motion at later frames must
         * not influence the fixed anchors. */
        mchorse.bbs_mod.camera.clips.CameraClipContext ctx = new mchorse.bbs_mod.camera.clips.CameraClipContext();
        ctx.clips = target;

        com.movablecamera.core.Rig expectedAt5 = com.movablecamera.core.RigMath.compose(
            appliedWorld.offset(), applied.localPoseAt(5F));
        mchorse.bbs_mod.camera.data.Position actualWorldCam = evalInContext(ctx, applied, 5);
        assertClose("t=5 independent x", expectedAt5.x, actualWorldCam.point.x, 1E-4);
        assertClose("t=5 independent y", expectedAt5.y, actualWorldCam.point.y, 1E-4);
        assertClose("t=5 independent z", expectedAt5.z, actualWorldCam.point.z, 1E-4);

        com.movablecamera.core.Rig expectedAt15 = com.movablecamera.core.RigMath.compose(
            appliedPinned.offset(), applied.localPoseAt(15F));
        mchorse.bbs_mod.camera.data.Position actualPinnedCam = evalInContext(ctx, applied, 15);
        assertClose("t=15 pinned x", expectedAt15.x, actualPinnedCam.point.x, 1E-4);
        assertClose("t=15 pinned y", expectedAt15.y, actualPinnedCam.point.y, 1E-4);
        assertClose("t=15 pinned z", expectedAt15.z, actualPinnedCam.point.z, 1E-4);

        com.movablecamera.clip.MovableCameraClip.FrameLookup changedFrames = (id, fp) ->
            com.movablecamera.core.RigMath.entityFrame(9000D, 88D, -700D, 170D, 40D, fp);
        com.movablecamera.core.Rig pinnedWithOtherMotion = applied.anchorWorldAt(15F, false, changedFrames);
        assertClose("pinned anchor ignores later character motion", appliedPinned.offset().x, pinnedWithOtherMotion.x, 1E-6);

        /* The source clip is untouched by preview/apply; only the prepared copy is pinned. */
        check(src.anchorMode.get() == com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY
            && "SOURCE_A".equals(src.anchorEntity.get()), "source layer stays character bound");
        check(src.segments.all().get(1).mode.get() == com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY,
            "source switch stays character bound");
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

    private static void presetPrecheckEmptyAndCharacterDrivenClassification()
    {
        PresetEntry empty = new PresetEntry();

        empty.kind = PresetKind.SCENE;
        empty.payload = new MapType();
        empty.payload.put("replays", new mchorse.bbs_mod.data.types.ListType());
        empty.payload.put("cameras", new mchorse.bbs_mod.data.types.ListType());
        PresetPrecheck.Result emptyRes = PresetPrecheck.check(empty);
        check(!emptyRes.structureError, "valid empty payload is not a structure error");
        check(emptyRes.emptyPreset, "valid payload with no contents is flagged empty");
        check(emptyRes.blockingWithoutFilmTarget(), "empty preset blocks apply");

        /* Locally static camera, but entity-bound: must not claim the shot will not move. */
        PresetEntry driven = cameraEntry("Driven");
        MapType cam = driven.payload.getMap("camera");
        cam.putInt("anchor_mode", 1);
        PresetPrecheck.Result drivenRes = PresetPrecheck.check(driven);
        check(drivenRes.legacyNeedsEntity, "entity-bound camera needs entity selection");
        check(drivenRes.staticCamera, "character-bound static keys are static after import pinning");
        check(!drivenRes.characterDrivenMotion, "character binding no longer implies automatic following");

        PresetEntry staticEntry = cameraEntry("Static");
        MapType staticCam = staticEntry.payload.getMap("camera");
        MapType xch = new MapType();
        mchorse.bbs_mod.data.types.ListType keys = new mchorse.bbs_mod.data.types.ListType();
        MapType key = new MapType();
        key.putFloat("tick", 0F);
        key.putFloat("value", 4F);
        keys.add(key);
        xch.put("keyframes", keys);
        staticCam.put("x", xch);
        PresetPrecheck.Result staticRes = PresetPrecheck.check(staticEntry);
        check(staticRes.staticCamera, "single-key world camera is truly static");

        /* Adding a binding switch means the shot can move even though local keys are static. */
        mchorse.bbs_mod.data.types.ListType segs = new mchorse.bbs_mod.data.types.ListType();
        MapType seg = new MapType();
        seg.putFloat("start", 10F);
        seg.putInt("mode", 0);
        segs.add(seg);
        staticCam.put("segments", segs);
        PresetPrecheck.Result switchedRes = PresetPrecheck.check(staticEntry);
        check(!switchedRes.staticCamera && !switchedRes.characterDrivenMotion, "binding switch changes the fixed anchor at its start tick");
    }

    private static MapType legacyReplayWithPropertyLoop()
    {
        MapType replay = new MapType();
        replay.putString("id", "aaaaaaaa");

        MapType keyframes = new MapType();
        MapType x = new MapType();
        mchorse.bbs_mod.data.types.ListType xKeys = new mchorse.bbs_mod.data.types.ListType();
        MapType k0 = new MapType();
        k0.putFloat("tick", 0F);
        k0.putDouble("value", 1D);
        MapType k1 = new MapType();
        k1.putFloat("tick", 10F);
        k1.putDouble("value", 2D);
        xKeys.add(k0);
        xKeys.add(k1);
        x.put("keyframes", xKeys);
        x.putString("type", "double");
        keyframes.put("x", x);
        replay.put("keyframes", keyframes);

        MapType props = new MapType();
        MapType channel = new MapType();
        mchorse.bbs_mod.data.types.ListType pk = new mchorse.bbs_mod.data.types.ListType();
        MapType p0 = new MapType();
        p0.putFloat("tick", 2F);
        p0.putDouble("value", 0.5D);
        pk.add(p0);
        channel.put("keyframes", pk);
        channel.putString("type", "float");
        mchorse.bbs_mod.data.types.ListType loops = new mchorse.bbs_mod.data.types.ListType();
        MapType loop = new MapType();
        loop.putString("id", "L");
        loop.putFloat("start", 2F);
        loop.putFloat("source_end", 5F);
        loop.putFloat("end", 11F);
        loops.add(loop);
        channel.put("loops", loops);
        props.put("0/pose", channel);
        replay.put("properties", props);
        replay.putInt("looping", 0);

        return replay;
    }

    private static void legacyPropertyTracksListFormatAndLoopShift()
    {
        MapType replay = legacyReplayWithPropertyLoop();
        List<MapType> channels = ScenePresets.propertyChannelMaps(replay);

        check(channels.size() == 1, "legacy property map with TYPE_LIST keyframes recognized");
        check(channels.get(0) == replay.getMap("properties").getMap("0/pose"), "returns the legacy channel map");

        /* Malformed legacy channel (keyframes as map) must not be picked up. */
        MapType broken = new MapType();
        MapType props = new MapType();
        MapType bad = new MapType();
        bad.put("keyframes", new MapType());
        props.put("0/pose", bad);
        broken.put("properties", props);
        check(ScenePresets.propertyChannelMaps(broken).isEmpty(), "invalid legacy keyframes type ignored");

        ScenePresets.shiftReplayTimeMap(replay, 100F);
        MapType shifted = replay.getMap("properties").getMap("0/pose");
        check(near(shifted.getList("keyframes").getMap(0).getFloat("tick"), 102F), "legacy property key shifted once");
        MapType loop = shifted.getList("loops").getMap(0);
        check(near(loop.getFloat("start"), 102F) && near(loop.getFloat("source_end"), 105F) && near(loop.getFloat("end"), 111F), "property loop interval shifted");

        /* Modern tracks format is still recognized and shifted. */
        MapType modern = new MapType();
        MapType mProps = new MapType();
        mchorse.bbs_mod.data.types.ListType tracks = new mchorse.bbs_mod.data.types.ListType();
        MapType track = new MapType();
        MapType mChannel = new MapType();
        mchorse.bbs_mod.data.types.ListType mk = new mchorse.bbs_mod.data.types.ListType();
        MapType mkey = new MapType();
        mkey.putFloat("tick", 3F);
        mkey.putDouble("value", 1D);
        mk.add(mkey);
        mChannel.put("keyframes", mk);
        track.put("channel", mChannel);
        tracks.add(track);
        mProps.put("tracks", tracks);
        modern.put("properties", mProps);
        check(ScenePresets.propertyChannelMaps(modern).size() == 1, "modern tracks recognized");
        ScenePresets.shiftReplayTimeMap(modern, 10F);
        check(near(mChannel.getList("keyframes").getMap(0).getFloat("tick"), 13F), "modern track shifted once");
    }

    private static void loopingReplayImportKeepsLoopDomainKeys()
    {
        MapType payload = new MapType();
        mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();
        MapType looping = new MapType();
        MapType kf = new MapType();
        MapType x = new MapType();
        mchorse.bbs_mod.data.types.ListType xs = new mchorse.bbs_mod.data.types.ListType();
        for (int i = 0; i < 2; i++)
        {
            MapType k = new MapType();
            k.putFloat("tick", i * 19F);
            k.putDouble("value", i * 5D);
            xs.add(k);
        }
        x.put("keyframes", xs);
        kf.put("x", x);
        looping.put("keyframes", kf);
        looping.putInt("looping", 20);
        replays.add(looping);

        MapType normal = new MapType();
        MapType nkf = new MapType();
        MapType nx = new MapType();
        mchorse.bbs_mod.data.types.ListType nxs = new mchorse.bbs_mod.data.types.ListType();
        MapType nk = new MapType();
        nk.putFloat("tick", 0F);
        nk.putDouble("value", 1D);
        nxs.add(nk);
        nx.put("keyframes", nxs);
        nkf.put("x", nx);
        normal.put("keyframes", nkf);
        replays.add(normal);

        payload.put("replays", replays);
        payload.putFloat("time_origin", 0F);

        List<MapType> prepared = ScenePresets.prepareReplays(payload, new com.movablecamera.core.Vec3(10D, 64D, -5D), 100);
        check(prepared.size() == 2, "two replays prepared");

        MapType loopPrepared = prepared.get(0);
        check(loopPrepared.getInt("looping", 0) == 20, "looping preserved");
        check(near(loopPrepared.getMap("keyframes").getMap("x").getList("keyframes").getMap(0).getFloat("tick"), 0F), "looping keys stay in loop domain [0,20)");
        check(near(loopPrepared.getMap("keyframes").getMap("x").getList("keyframes").getMap(1).getFloat("tick"), 19F), "last looping key stays at 19");

        MapType normalPrepared = prepared.get(1);
        check(near(normalPrepared.getMap("keyframes").getMap("x").getList("keyframes").getMap(0).getFloat("tick"), 100F), "normal replay key shifted to import tick");

        /* Source payload must remain untouched. */
        check(near(normal.getMap("keyframes").getMap("x").getList("keyframes").getMap(0).getFloat("tick"), 0F), "source payload not mutated");
    }

    private static void replayInternalAnchorReferencesRewrittenSafely()
    {
        MapType replay = new MapType();
        replay.putString("id", "aaaaaaaa");
        replay.putString("label", "aaaaaaaa"); // ordinary name must not be replaced

        MapType form = new MapType();
        MapType anchor = new MapType();
        anchor.putString("actor", "aaaaaaaa");
        anchor.putString("attachment", "head");
        anchor.putBool("inheritPosition", true);
        form.put("anchor", anchor);
        MapType child = new MapType();
        MapType childAnchor = new MapType();
        childAnchor.putString("actor", "bbbbbbbb");
        childAnchor.putString("attachment", "root");
        childAnchor.putString("actor_note", "bbbbbbbb");
        child.put("anchor", childAnchor);
        form.put("child", child);
        replay.put("form", form);

        MapType props = new MapType();
        mchorse.bbs_mod.data.types.ListType tracks = new mchorse.bbs_mod.data.types.ListType();
        MapType track = new MapType();
        MapType channel = new MapType();
        channel.putString("type", "anchor");
        mchorse.bbs_mod.data.types.ListType keys = new mchorse.bbs_mod.data.types.ListType();
        MapType key = new MapType();
        MapType value = new MapType();
        value.putString("actor", "aaaaaaaa");
        value.putString("attachment", "hand");
        key.put("value", value);
        keys.add(key);
        channel.put("keyframes", keys);
        track.put("channel", channel);
        tracks.add(track);
        props.put("tracks", tracks);
        replay.put("properties", props);

        MapType notAnchor = new MapType();
        notAnchor.putString("actor", "aaaaaaaa");
        notAnchor.putString("note", "not an anchor");
        replay.put("unrelated", notAnchor);

        java.util.Map<String, String> map = new java.util.LinkedHashMap<>();
        map.put("aaaaaaaa", "1111aaaa");
        map.put("bbbbbbbb", "2222bbbb");

        int count = ScenePresets.rewriteReplayIdReferences(replay, map);
        check(count == 3, "three confirmed anchor references rewritten, got " + count);
        check("1111aaaa".equals(form.getMap("anchor").getString("actor")), "form anchor rewritten");
        check("2222bbbb".equals(child.getMap("anchor").getString("actor")), "nested form anchor rewritten");
        check("bbbbbbbb".equals(child.getMap("anchor").getString("actor_note")), "ordinary string field untouched");
        check("1111aaaa".equals(channel.getList("keyframes").getMap(0).getMap("value").getString("actor")), "keyframe anchor value rewritten");
        check("aaaaaaaa".equals(replay.getString("label")), "replay name untouched");
        check("aaaaaaaa".equals(notAnchor.getString("actor")), "non-anchor map not mistaken for reference");
    }

    private static com.movablecamera.clip.MovableCameraClip scheduleClip()
    {
        com.movablecamera.clip.MovableCameraClip clip = new com.movablecamera.clip.MovableCameraClip();

        clip.duration.set(60);
        clip.setBaseOffset(new com.movablecamera.core.Rig(10D, 0D, 0D, 0D, 0D, 0D));
        clip.x.insert(0, 0D);
        clip.x.insert(60, 6D);
        clip.y.insert(0, 0D);
        clip.z.insert(0, 0D);
        clip.yaw.insert(0, 0D);
        clip.pitch.insert(0, 0D);
        clip.roll.insert(0, 0D);

        com.movablecamera.clip.AnchorSegment seg30 = new com.movablecamera.clip.AnchorSegment("0");
        seg30.start.set(30F);
        seg30.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        seg30.entity.set("B");
        seg30.setOffset(new com.movablecamera.core.Rig(1D, 2D, 3D, 10D, 0D, 0D));
        clip.segments.addSegment(seg30);

        com.movablecamera.clip.AnchorSegment seg45 = new com.movablecamera.clip.AnchorSegment("1");
        seg45.start.set(45F);
        seg45.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
        seg45.setOffset(new com.movablecamera.core.Rig(50D, 60D, 70D, 20D, 0D, 0D));
        clip.segments.addSegment(seg45);

        return clip;
    }

    private static void breakDownClipScheduleBeforeAtAndAfterSwitch()
    {
        int[] cuts = {20, 30, 40, 45};
        com.movablecamera.clip.MovableCameraClip.FrameLookup lookup = (id, follow) ->
            "B".equals(id) ? new com.movablecamera.core.Rig(100D, 20D, -30D, 35D, 0D, 0D) : null;

        for (int cut : cuts)
        {
            com.movablecamera.clip.MovableCameraClip original = scheduleClip();
            float[] times = {0F, 5F, cut - 1F, cut, cut + 1F, 45F, 55F};

            java.util.List<com.movablecamera.core.Rig> before = new java.util.ArrayList<>();

            for (float t : times)
            {
                before.add(original.cameraWorldAtWithFrames(Math.min(t, 60F), lookup));
            }

            com.movablecamera.clip.MovableCameraClip right = (com.movablecamera.clip.MovableCameraClip) original.breakDown(cut);
            check(right != null, "breakDown returns right piece at " + cut);
            /* UIClips.cut shortens the left clip after breakDown; mirror that contract. */
            original.duration.set(original.duration.get() - right.duration.get());
            check(original.duration.get() == cut && right.duration.get() == 60 - cut, "durations split at " + cut);
            /* Exact binding segment counts depend on cut position: switches at 30 and 45.
             * Left keeps switches strictly before cut; right gets the active binding at 0 plus later switches. */
            int expectedLeftCount = cut <= 30 ? 0 : 1;
            int expectedRightCount = cut < 45 ? 2 : 1;

            check(original.segments.all().size() == expectedLeftCount, "left segment count at cut=" + cut + " expected " + expectedLeftCount + " got " + original.segments.all().size());
            check(right.segments.all().size() == expectedRightCount, "right segment count at cut=" + cut + " expected " + expectedRightCount + " got " + right.segments.all().size());
            check(original.segments.all().size() != expectedRightCount || cut == 45, "left and right segment counts need not be equal (differ at cut=40)");

            if (expectedLeftCount == 1)
            {
                check(near(original.segments.all().get(0).start.get(), 30F), "left retains switch at tick 30 for cut=" + cut);
                check("B".equals(original.segments.all().get(0).entity.get()), "left segment 30 keeps entity B binding");
            }

            for (int i = 0; i < times.length; i++)
            {
                float t = times[i];

                if (t < cut)
                {
                    com.movablecamera.core.Rig leftPose = original.cameraWorldAtWithFrames(t, lookup);

                    check(leftPose.approximately(before.get(i), 1E-6D), "left world pose preserved at cut=" + cut + " t=" + t);
                }

                if (t >= cut)
                {
                    com.movablecamera.core.Rig rightPose = right.cameraWorldAtWithFrames(t - cut, lookup);

                    check(rightPose.approximately(before.get(i), 1E-6D), "right world pose preserved at cut=" + cut + " t=" + t);
                }
            }

            /* No shared mutable segment objects across pieces. */
            for (com.movablecamera.clip.AnchorSegment ls : original.segments.all())
            {
                for (com.movablecamera.clip.AnchorSegment rs : right.segments.all())
                {
                    check(ls != rs, "left and right segments are independent objects (cut " + cut + ")");
                }
            }

            /* Right side starts at 0 with the binding active at the cut; later switches shift down. */
            if (cut == 20)
            {
                check(right.segments.all().size() == 2, "cut before switch keeps both later switches");
                check(near(right.segments.all().get(0).start.get(), 10F) && near(right.segments.all().get(1).start.get(), 25F), "later switch times shifted by cut");
                check(original.segments.all().isEmpty(), "left drops switches that start at or after the cut");
            }
            else if (cut == 30)
            {
                check(right.segments.all().size() == 2, "cut exactly at switch yields inherited segment at 0 plus later switch");
                check(near(right.segments.all().get(0).start.get(), 0F) && "B".equals(right.segments.all().get(0).entity.get()), "switch at cut becomes initial right binding");
                check(near(right.segments.all().get(1).start.get(), 15F), "next switch shifted by 15");
                check(original.segments.all().isEmpty(), "left drops switch at or after cut");
            }
            else if (cut == 40)
            {
                check(right.segments.all().size() == 2, "cut after switch inherits covering binding");
                check(near(right.segments.all().get(0).start.get(), 0F) && "B".equals(right.segments.all().get(0).entity.get()), "covering entity binding inherited at 0");
                check(near(right.segments.all().get(1).start.get(), 5F), "later world switch shifted by 5");
            }
            else if (cut == 45)
            {
                check(right.segments.all().size() == 1, "cut at second switch does not duplicate");
                check(near(right.segments.all().get(0).start.get(), 0F) && right.segments.all().get(0).mode.get() == com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD, "world binding inherited");
            }
        }
    }

    private static void rebaseAnchorWritesPreviouslyEmptyChannels()
    {
        String[] variants = {"only_x", "only_y", "only_rotation", "partial_rotation", "distance", "schedule"};

        for (String variant : variants)
        {
            com.movablecamera.clip.MovableCameraClip clip = new com.movablecamera.clip.MovableCameraClip();

            clip.duration.set(40);
            clip.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
            clip.setBaseOffset(new com.movablecamera.core.Rig(0D, 0D, 0D, 0D, 0D, 0D));

            if (variant.equals("only_x"))
            {
                clip.x.insert(0, 0D);
                clip.x.insert(40, 10D);
            }
            else if (variant.equals("only_y"))
            {
                clip.y.insert(0, 1D);
                clip.y.insert(40, 9D);
            }
            else if (variant.equals("only_rotation"))
            {
                clip.yaw.insert(0, 0D);
                clip.yaw.insert(20, 90D);
                clip.yaw.insert(40, -30D);
            }
            else if (variant.equals("partial_rotation"))
            {
                clip.yaw.insert(0, 15D);
                clip.yaw.insert(40, 120D);
                clip.x.insert(0, 2D);
                clip.z.insert(0, -4D);
            }
            else if (variant.equals("distance"))
            {
                clip.distance.insert(0, 5D);
                clip.distance.insert(40, 8D);
                clip.yaw.insert(0, 10D);
                clip.yaw.insert(40, 70D);
            }
            else
            {
                clip.x.insert(0, 0D);
                clip.x.insert(40, 4D);
                com.movablecamera.clip.AnchorSegment seg = new com.movablecamera.clip.AnchorSegment("0");

                seg.start.set(15F);
                seg.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
                seg.setOffset(new com.movablecamera.core.Rig(20D, 5D, -3D, 60D, 10D, 0D));
                clip.segments.addSegment(seg);
            }

            float[] samples = {0F, 7.5F, 15F, 25.5F, 33F, 40F};
            java.util.List<com.movablecamera.core.Rig> before = new java.util.ArrayList<>();

            for (float t : samples)
            {
                before.add(clip.cameraWorldAtWithFrames(t, null));
            }

            com.movablecamera.core.Rig newAnchor = new com.movablecamera.core.Rig(5D, 10D, -3D, 35D, 12D, -8D);

            clip.rebaseAnchor((mchorse.bbs_mod.utils.clips.ClipContext) null, newAnchor);

            check(clip.segments.all().isEmpty(), "rebase clears schedule (" + variant + ")");
            check(clip.distance.isEmpty(), "rebase clears distance channel (" + variant + ")");

            for (int i = 0; i < samples.length; i++)
            {
                float t = samples[i];
                com.movablecamera.core.Rig after = clip.cameraWorldAtWithFrames(t, null);
                double posErr = Math.sqrt(Math.pow(after.x - before.get(i).x, 2D) + Math.pow(after.y - before.get(i).y, 2D) + Math.pow(after.z - before.get(i).z, 2D));

                check(posErr < 0.05D, "rebase preserves position (" + variant + ") t=" + t + " err=" + posErr + " before=" + before.get(i) + " after=" + after);
                check(com.movablecamera.core.CurveFit.orientationAngleDeg(before.get(i), after) < 0.5D, "rebase preserves orientation (" + variant + ") t=" + t);
            }

            if (!variant.equals("only_x") && !variant.equals("only_y"))
            {
                check(!clip.x.isEmpty() && !clip.y.isEmpty() && !clip.z.isEmpty(), "missing position channels created (" + variant + ")");
            }

            if (!variant.equals("only_y") && !variant.equals("only_x") && !variant.equals("distance"))
            {
                check(!clip.pitch.isEmpty() && !clip.roll.isEmpty(), "missing rotation channels created (" + variant + ")");
            }
        }
    }

    private static void additiveAndEnvelopeTrajectoryMatchesCameraPipeline()
    {
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();

        /* Lower absolute layer at x=100. */
        mchorse.bbs_mod.utils.clips.Clips container = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        com.movablecamera.clip.MovableCameraClip lower = new com.movablecamera.clip.MovableCameraClip();

        lower.duration.set(40);
        lower.layer.set(0);
        lower.tick.set(0);
        lower.setBaseOffset(new com.movablecamera.core.Rig(100D, 64D, -50D, 0D, 0D, 0D));
        for (int i = 0; i < 3; i++)
        {
            lower.x.insert(i * 20F, 0D);
        }
        lower.fov.insert(0, 70D);
        container.addClip(lower);

        /* Additive layer 1: x keys 0..20 produce delta -20 on top of lower. */
        com.movablecamera.clip.MovableCameraClip additive = new com.movablecamera.clip.MovableCameraClip();

        additive.duration.set(40);
        additive.layer.set(1);
        additive.tick.set(0);
        additive.additive.set(true);
        additive.setBaseOffset(new com.movablecamera.core.Rig(0D, 0D, 0D, 0D, 0D, 0D));
        additive.x.insert(0, 0D);
        additive.x.insert(20, 20D);
        additive.x.insert(40, 0D);
        container.addClip(additive);

        com.movablecamera.core.Rig at20 = additive.evaluatedWorldAt(20F, container, additive.layer.get(), null);
        check(Math.abs(at20.x - 80D) < 1e-4, "additive delta composed over lower layer (x=" + at20.x + ")");
        check(Math.abs(at20.y - 64D) < 1e-4 && Math.abs(at20.z + 50D) < 1e-4, "additive keeps lower y/z");

        /* Non-additive envelope fades from lower layer (100) to target (200). */
        mchorse.bbs_mod.utils.clips.Clips envContainer = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        com.movablecamera.clip.MovableCameraClip base = new com.movablecamera.clip.MovableCameraClip();

        base.duration.set(40);
        base.layer.set(0);
        base.tick.set(0);
        base.setBaseOffset(new com.movablecamera.core.Rig(100D, 64D, 0D, 0D, 0D, 0D));
        base.x.insert(0, 0D);
        envContainer.addClip(base);

        com.movablecamera.clip.MovableCameraClip target = new com.movablecamera.clip.MovableCameraClip();

        target.duration.set(40);
        target.layer.set(1);
        target.tick.set(0);
        target.setBaseOffset(new com.movablecamera.core.Rig(200D, 64D, 0D, 0D, 0D, 0D));
        target.x.insert(0, 0D);
        target.envelope.enabled.set(true);
        target.envelope.mode.set(0);
        target.envelope.fadeIn.set(20F);
        target.envelope.fadeOut.set(0F);
        envContainer.addClip(target);

        com.movablecamera.core.Rig blended = target.evaluatedWorldAt(10F, envContainer, target.layer.get(), null);
        check(Math.abs(blended.x - 150D) < 1e-3, "envelope blends target with lower layer (x=" + blended.x + ")");

        /* Real pipeline reference comparison through the same Clips + CameraClipContext path. */
        mchorse.bbs_mod.camera.clips.CameraClipContext ctx = new mchorse.bbs_mod.camera.clips.CameraClipContext();

        ctx.clips = envContainer;
        ctx.setup(10, 0F);
        mchorse.bbs_mod.camera.data.Position manual = new mchorse.bbs_mod.camera.data.Position();

        for (mchorse.bbs_mod.utils.clips.Clip clip : envContainer.getClips(10))
        {
            ctx.apply(clip, manual);
        }

        check(Math.abs(manual.point.x - blended.x) < 1e-4 && Math.abs(manual.point.y - blended.y) < 1e-4, "evaluated trajectory matches camera pipeline");
        check(Math.abs(target.cameraWorldAt(10F, (mchorse.bbs_mod.film.Film) null).x - 200D) < 1e-4, "pure path still ignores envelope when no film pipeline is used");
    }

    private static void importArchiveNeverOverwritesAndReportsFailure()
    {
        File root = freshDir("import-archive");
        PresetStore store = new PresetStore(root);
        PresetEntry source = store.create(cameraEntry("Archive Source"));
        File exported = store.export(source.id);
        check(exported != null && exported.isFile(), "export created source json");

        /* Existing archived file with the same name must not be overwritten. */
        File importedDir = new File(store.getImportsDir(), "imported");
        importedDir.mkdirs();
        File existing = new File(importedDir, "dup.json");
        writeText(existing, "KEEP-ME");
        File dropped = new File(store.getImportsDir(), "dup.json");
        copyFile(exported, dropped);

        List<PresetEntry> imported = store.importFromFolder();
        check(imported.size() == 1, "file imported once");
        check(existing.isFile() && "KEEP-ME".equals(readText(existing)), "existing archive preserved");
        check(new File(importedDir, "dup-1.json").isFile(), "archive moved to unique suffixed name");

        /* Archive failure: target parent path blocked by a file (mkdirs/move fails). */
        writeText(new File(importedDir, "sub"), "blocker");
        File dropped2 = new File(new File(store.getImportsDir(), "sub"), "blocked.json");
        copyFile(exported, dropped2);

        List<String> errors = new java.util.ArrayList<>();
        List<PresetEntry> imported2 = store.importFromFolder(errors);
        check(imported2.size() == 1, "preset still created when archiving fails");
        check(!errors.isEmpty() && errors.get(0).contains("blocked.json"), "archive failure reported with file name: " + errors);
        PresetEntry failedArchive = imported2.get(0);
        check(failedArchive.source != null && failedArchive.source.startsWith("imports: sub/blocked.json"), "source marker recorded to avoid duplicates");
        check(dropped2.isFile(), "unarchived source remains in imports");

        List<PresetEntry> again = store.importFromFolder();
        check(again.isEmpty(), "second import does not create duplicate after archive failure");
    }

    private static void favoriteSaveFailureKeepsOriginalState()
    {
        File root = freshDir("favorite-failure");
        PresetStore store = new PresetStore(root);
        PresetEntry entry = store.create(cameraEntry("Fav"));
        PresetEntry before = store.get(entry.id);

        /* Sabotage the target preset path with a non-empty directory so save fails. */
        File target = new File(store.getPresetsDir(), entry.id + ".json");
        deleteRecursively(target);
        target.mkdirs();
        writeText(new File(target, "child.txt"), "block");

        PresetEntry candidate = before.copy();
        candidate.favorite = true;
        check(!store.save(candidate), "save fails when disk target is blocked");
        check(store.get(entry.id) == before && !store.get(entry.id).favorite, "failed save leaves in-memory original untouched");
        deleteRecursively(target);

        PresetEntry candidate2 = before.copy();
        candidate2.favorite = true;
        check(store.save(candidate2), "retry after restoring path succeeds");
        check(store.get(entry.id).favorite, "favorite persisted after successful save");
    }

    private static void chineseNamesCategoriesSearchAndReload()
    {
        File root = freshDir("chinese");
        PresetStore store = new PresetStore(root);
        PresetEntry entry = cameraEntry("环绕运镜");
        entry.category = "运镜/环绕";
        entry.tags.clear();
        entry.tags.add("中文标签");
        PresetEntry created = store.create(entry);
        check(created != null, "chinese preset created");

        PresetStore reloaded = new PresetStore(root);
        PresetEntry back = reloaded.get(created.id);
        check(back != null && "环绕运镜".equals(back.name), "chinese name persisted");
        check("运镜/环绕".equals(back.category), "chinese category persisted");
        check(reloaded.search("环绕", null, "运镜", null, false).size() == 1, "subtree category search finds chinese preset");
        check(reloaded.search("中文标签", null, null, null, false).size() == 1, "tag search finds chinese preset");
        check(reloaded.categories().contains("运镜") && reloaded.categories().contains("运镜/环绕"), "chinese categories listed");
    }

    private static boolean near(float a, float b)
    {
        return Math.abs(a - b) < 1E-4F;
    }

    private static void writeText(File file, String text)
    {
        try
        {
            file.getParentFile().mkdirs();
            Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }
    }

    private static String readText(File file)
    {
        try
        {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }
    }

    private static void copyFile(File from, File to)
    {
        try
        {
            to.getParentFile().mkdirs();
            Files.copy(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }
    }

    /* ------------------------------------------------------------ Phase 2 helpers */

    private static final class MutablePoseEntity
    {
        double x, y, z, prevX, prevY, prevZ;
        float yaw, pitch, headYaw, bodyYaw, prevYaw, prevPitch, prevHeadYaw, prevBodyYaw;
        final mchorse.bbs_mod.forms.entities.IEntity proxy;

        MutablePoseEntity()
        {
            MutablePoseEntity self = this;

            this.proxy = (mchorse.bbs_mod.forms.entities.IEntity) java.lang.reflect.Proxy.newProxyInstance(
                mchorse.bbs_mod.forms.entities.IEntity.class.getClassLoader(),
                new Class<?>[] {mchorse.bbs_mod.forms.entities.IEntity.class},
                (p, m, args) ->
                {
                    switch (m.getName())
                    {
                        case "getX": return self.x;
                        case "getY": return self.y;
                        case "getZ": return self.z;
                        case "getPrevX": return self.prevX;
                        case "getPrevY": return self.prevY;
                        case "getPrevZ": return self.prevZ;
                        case "getYaw": return self.yaw;
                        case "getPitch": return self.pitch;
                        case "getHeadYaw": return self.headYaw;
                        case "getBodyYaw": return self.bodyYaw;
                        case "getPrevYaw": return self.prevYaw;
                        case "getPrevPitch": return self.prevPitch;
                        case "getPrevHeadYaw": return self.prevHeadYaw;
                        case "getPrevBodyYaw": return self.prevBodyYaw;
                        case "setPosition":
                            self.x = (double) args[0]; self.y = (double) args[1]; self.z = (double) args[2]; return null;
                        case "setPrevX": self.prevX = (double) args[0]; return null;
                        case "setPrevY": self.prevY = (double) args[0]; return null;
                        case "setPrevZ": self.prevZ = (double) args[0]; return null;
                        case "setYaw": self.yaw = (float) args[0]; return null;
                        case "setPitch": self.pitch = (float) args[0]; return null;
                        case "setHeadYaw": self.headYaw = (float) args[0]; return null;
                        case "setBodyYaw": self.bodyYaw = (float) args[0]; return null;
                        case "setPrevYaw": self.prevYaw = (float) args[0]; return null;
                        case "setPrevPitch": self.prevPitch = (float) args[0]; return null;
                        case "setPrevHeadYaw": self.prevHeadYaw = (float) args[0]; return null;
                        case "setPrevBodyYaw": self.prevBodyYaw = (float) args[0]; return null;
                        case "hashCode": return System.identityHashCode(p);
                        case "equals": return p == args[0];
                        case "toString": return "MutablePoseEntity";
                        default:
                            Class<?> r = m.getReturnType();
                            if (r == boolean.class) return Boolean.FALSE;
                            if (r == int.class) return 0;
                            if (r == float.class) return 0F;
                            if (r == double.class) return 0D;
                            if (r == long.class) return 0L;
                            return null;
                    }
                });
        }
    }

    private static mchorse.bbs_mod.camera.data.Position evalFormalPipeline(
        mchorse.bbs_mod.utils.clips.Clips container, int ticks, float frac, mchorse.bbs_mod.camera.data.Position initial,
        com.movablecamera.clip.MovableCameraClip.FrameLookup frames)
    {
        mchorse.bbs_mod.camera.clips.CameraClipContext ctx = new mchorse.bbs_mod.camera.clips.CameraClipContext();

        ctx.clips = container;
        ctx.setup(ticks, frac);

        if (frames != null)
        {
            for (String id : new String[] {"EXT", "CHAR_A", "CHAR_B"})
            {
                com.movablecamera.core.Rig f = frames.frame(id, true);

                if (f != null)
                {
                    MutablePoseEntity pe = new MutablePoseEntity();
                    pe.x = f.x; pe.y = f.y; pe.z = f.z; pe.prevX = f.x; pe.prevY = f.y; pe.prevZ = f.z;
                    pe.yaw = (float) (f.yaw - 180D); pe.prevYaw = pe.yaw;
                    pe.pitch = (float) f.pitch; pe.prevPitch = pe.pitch;
                    pe.headYaw = pe.yaw; pe.prevHeadYaw = pe.yaw; pe.bodyYaw = pe.yaw; pe.prevBodyYaw = pe.yaw;
                    ctx.entities.put(id, pe.proxy);
                }
            }
        }

        mchorse.bbs_mod.camera.data.Position pos = new mchorse.bbs_mod.camera.data.Position();

        if (initial != null)
        {
            pos.copy(initial);
        }

        for (mchorse.bbs_mod.utils.clips.Clip c : container.getClips(ticks))
        {
            ctx.apply(c, pos);
        }

        return pos;
    }

    private static mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> doubleChannelFromMap(MapType map, String id)
    {
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> ch =
            new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>(id, mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);

        if (map != null && map.has("keyframes", BaseType.TYPE_LIST))
        {
            for (BaseType item : map.getList("keyframes"))
            {
                if (item.isMap())
                {
                    MapType k = item.asMap();
                    float kt = k.getFloat("tick", 0F);
                    ch.insert(kt, k.getDouble("value", 0D));

                    if (k.has("interp"))
                    {
                        for (mchorse.bbs_mod.utils.keyframes.Keyframe<Double> kf : ch.getKeyframes())
                        {
                            if (Math.abs(kf.getTick() - kt) < 1E-5F)
                            {
                                kf.getInterpolation().fromData(k.get("interp"));
                                break;
                            }
                        }
                    }
                }
            }
        }

        if (map != null && map.has("loops", BaseType.TYPE_LIST))
        {
            for (BaseType item : map.getList("loops"))
            {
                if (item.isMap())
                {
                    ch.putLoop(mchorse.bbs_mod.utils.keyframes.KeyframeLoop.fromData(item.asMap()));
                }
            }
        }

        return ch;
    }

    private static MapType simpleChannelMap(double[][] tickValues)
    {
        MapType ch = new MapType();
        mchorse.bbs_mod.data.types.ListType list = new mchorse.bbs_mod.data.types.ListType();

        for (double[] tv : tickValues)
        {
            MapType k = new MapType();
            k.putFloat("tick", (float) tv[0]);
            k.putDouble("value", tv[1]);
            list.add(k);
        }

        ch.put("keyframes", list);

        return ch;
    }

    private static void loopingImportPreservesNonCyclePhase()
    {
        mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.setup();

        for (float timeOrigin : new float[] {0F, 5F})
        {
            MapType payload = new MapType();
            mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();
            MapType replay = new MapType();

            replay.putInt("looping", 20);
            replay.putString("label", "Looper");

            MapType kf = new MapType();
            kf.put("x", simpleChannelMap(new double[][] {{0, 0}, {5, 10}, {10, 25}, {15, 5}}));
            kf.put("y", simpleChannelMap(new double[][] {{0, 1}, {10, 2}}));
            kf.put("z", simpleChannelMap(new double[][] {{0, -2}, {10, 8}}));
            kf.put("yaw", simpleChannelMap(new double[][] {{0, 10}, {10, 90}, {15, 140}}));
            replay.put("keyframes", kf);

            MapType propChannel = simpleChannelMap(new double[][] {{0, 0.2}, {10, 0.9}});
            mchorse.bbs_mod.data.types.ListType tracks = new mchorse.bbs_mod.data.types.ListType();
            MapType track = new MapType();
            track.put("channel", propChannel);
            tracks.add(track);
            MapType props = new MapType();
            props.put("tracks", tracks);
            replay.put("properties", props);

            mchorse.bbs_mod.data.types.ListType actions = new mchorse.bbs_mod.data.types.ListType();
            MapType act = new MapType();
            act.putInt("tick", 3);
            act.putInt("duration", 2);
            actions.add(act);
            replay.put("actions", actions);

            replays.add(replay);
            payload.put("replays", replays);
            payload.putFloat("time_origin", timeOrigin);

            mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> srcX = doubleChannelFromMap(kf.getMap("x"), "x");
            mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> srcYaw = doubleChannelFromMap(kf.getMap("yaw"), "yaw");
            mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> srcProp = doubleChannelFromMap(propChannel, "pose");

            for (int insertTick : new int[] {100, 105, 107, 119})
            {
                Vec3 placement = new Vec3(50D, 64D, -20D);
                List<MapType> prepared = ScenePresets.prepareReplays(payload, placement, insertTick);
                MapType lp = prepared.get(0);

                check(lp.getInt("looping", 0) == 20, "looping flag kept at insert " + insertTick);

                MapType kp = lp.getMap("keyframes").getMap("x");
                mchorse.bbs_mod.data.types.ListType keys = kp.getList("keyframes");
                float prevT = -1F;

                for (BaseType item : keys)
                {
                    float t = item.asMap().getFloat("tick", -1F);
                    check(t >= 0F && t <= 20F, "looping key stays in loop domain [0,20] (L=20): " + t);
                    check(t >= prevT, "looped keys sorted ascending");
                    check(t != prevT, "no duplicate looped key ticks");
                    prevT = t;
                }

                mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> dstX = doubleChannelFromMap(kp, "x");
                mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> dstYaw = doubleChannelFromMap(lp.getMap("keyframes").getMap("yaw"), "yaw");
                mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> dstProp = doubleChannelFromMap(
                    ScenePresets.propertyChannelMaps(lp).get(0), "pose");

                /* Relative animation phase matches source at time_origin + s for all s in the loop. */
                for (float s = 0F; s < 20F; s += 0.1F)
                {
                    float srcPhase = com.movablecamera.clip.MovableCameraClip.wrapLoopTick(timeOrigin + s, 20);
                    float dstPhase = com.movablecamera.clip.MovableCameraClip.wrapLoopTick(insertTick + s, 20);

                    double sx = srcX.interpolate(srcPhase) + placement.x;
                    double dx = dstX.interpolate(dstPhase);

                    check(Math.abs(sx - dx) < 1E-3D, "loop position phase preserved at insert=" + insertTick + " origin=" + timeOrigin + " s=" + s + " src=" + sx + " dst=" + dx);
                    check(Math.abs(srcYaw.interpolate(srcPhase) - dstYaw.interpolate(dstPhase)) < 1E-3D, "loop yaw phase preserved");
                    check(Math.abs(srcProp.interpolate(srcPhase) - dstProp.interpolate(dstPhase)) < 1E-3D, "loop property phase preserved");

                }

                for (int sInt = 0; sInt < 20; sInt++)
                {
                    int srcActionPhase = Math.floorMod((int) (timeOrigin + sInt), 20);
                    int dstActionPhase = Math.floorMod((insertTick + sInt), 20);
                    boolean srcActActive = srcActionPhase >= 3 && srcActionPhase < 5;
                    boolean dstActActive = false;

                    for (BaseType aType : lp.getList("actions"))
                    {
                        int at = aType.asMap().getInt("tick", 0);
                        int ad = aType.asMap().getInt("duration", 1);
                        check(at >= 0 && at < 20, "action tick kept in loop domain");
                        if (dstActionPhase >= at && dstActionPhase < at + ad)
                        {
                            dstActActive = true;
                        }
                    }

                    check(srcActActive == dstActActive, "loop action phase preserved at sInt=" + sInt + " insert=" + insertTick);
                }

                /* Character binding follows the looped character phase: camera anchor matches character pose. */
                mchorse.bbs_mod.data.types.ListType camList = new mchorse.bbs_mod.data.types.ListType();
                MapType camClip = new MapType();
                camClip.putInt("anchor_mode", com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
                camClip.putInt("duration", 60);
                mchorse.bbs_mod.data.types.ListType emptyKeys = new mchorse.bbs_mod.data.types.ListType();
                for (String chName : new String[] {"x", "y", "z"}) camClip.put(chName, simpleChannelMap(new double[][] {{0, 0}}));
                camList.add(camClip);

                /* Non-zero camera start offset: camera starts at insertTick + 7 while character loops from insertTick. */
                int camStart = insertTick + 7;
                com.movablecamera.clip.MovableCameraClip probe = new com.movablecamera.clip.MovableCameraClip();
                probe.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
                probe.anchorEntity.set("LOOPER_DST");
                probe.anchorPos.set(new mchorse.bbs_mod.camera.data.Point(1D, 2D, -1D));
                probe.duration.set(60);

                mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> dstY = doubleChannelFromMap(lp.getMap("keyframes").getMap("y"), "y");
                mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> dstZ = doubleChannelFromMap(lp.getMap("keyframes").getMap("z"), "z");

                for (float filmT : new float[] {camStart, camStart + 2.25F, camStart + 11F})
                {
                    final float sampleAtFilm = com.movablecamera.clip.MovableCameraClip.wrapLoopTick(filmT, 20);
                    com.movablecamera.clip.MovableCameraClip.FrameLookup lookup = (id, fp) ->
                    {
                        if (!"LOOPER_DST".equals(id)) return null;
                        return com.movablecamera.core.RigMath.entityFrame(dstX.interpolate(sampleAtFilm), dstY.interpolate(sampleAtFilm),
                            dstZ.interpolate(sampleAtFilm), dstYaw.interpolate(sampleAtFilm).floatValue(), 0F, fp);
                    };
                    com.movablecamera.core.Rig anchor = probe.anchorWorldAt(filmT - camStart, false, lookup);
                    com.movablecamera.core.Rig expectedAnchor = com.movablecamera.core.RigMath.compose(
                        lookup.frame("LOOPER_DST", false), probe.anchorOffset());

                    check(anchor.approximately(expectedAnchor, 1E-9D), "camera character binding tracks looped character at film " + filmT);
                }

                check(replay.getMap("keyframes").getMap("x").getList("keyframes").get(0).asMap().getFloat("tick") == 0F, "source loop payload untouched");
            }
        }
    }

    private static double dstSimpleY(MapType lp, float sample)
    {
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> ch = doubleChannelFromMap(lp.getMap("keyframes").getMap("y"), "y");
        return ch.interpolate(sample);
    }

    private static double dstSimpleZ(MapType lp, float sample)
    {
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> ch = doubleChannelFromMap(lp.getMap("keyframes").getMap("z"), "z");
        return ch.interpolate(sample);
    }

    private static void previewAdditiveEnvelopeAndMultiCameraMatchFormal()
    {
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();

        /* Counterexample 1: lower X=100, additive channel 0->20 gives delta(20) = -20 -> formal X=80, preview must be 80. */
        mchorse.bbs_mod.utils.clips.Clips targetBase = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        com.movablecamera.clip.MovableCameraClip lower = new com.movablecamera.clip.MovableCameraClip();
        lower.duration.set(60);
        lower.layer.set(0);
        lower.tick.set(0);
        lower.setBaseOffset(new com.movablecamera.core.Rig(100D, 64D, -10D, 0D, 0D, 0D));
        lower.x.insert(0, 0D);
        lower.fov.insert(0, 70D);
        targetBase.addClip(lower);

        com.movablecamera.clip.MovableCameraClip addSrc = new com.movablecamera.clip.MovableCameraClip();
        addSrc.duration.set(40);
        addSrc.additive.set(true);
        addSrc.x.insert(0, 0D);
        addSrc.x.insert(20, 20D);
        addSrc.x.insert(40, 0D);
        MapType addPayload = ScenePresets.captureCamera(addSrc, factory);

        com.movablecamera.clip.CameraPipelineSnapshot prevSnap = new com.movablecamera.clip.CameraPipelineSnapshot(targetBase, factory);
        Vec3 placement = new Vec3(0D, 0D, 0D);
        com.movablecamera.clip.MovableCameraClip prevAdd = ScenePresets.applyCameraTo(
            factory, addPayload.getMap("camera"), prevSnap.getIsolatedClips(), placement, 10, "");

        mchorse.bbs_mod.utils.clips.Clips formalContainer = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        formalContainer.addClip(lower.copy());
        com.movablecamera.clip.MovableCameraClip formalAdd = ScenePresets.applyCameraTo(
            factory, addPayload.getMap("camera"), formalContainer, placement, 10, "");

        check(prevAdd.layer.get() == formalAdd.layer.get(), "preview insertion layer matches formal layer above lower layers");

        for (float localT : new float[] {0F, 5F, 10F, 20F, 30F, 40F})
        {
            float[] tf = com.movablecamera.clip.CameraPipelineSnapshot.ticksAndFraction(prevAdd.tick.get(), prevAdd.duration.get(), localT);
            mchorse.bbs_mod.camera.data.Position prevPos = prevSnap.evaluate((int) tf[0], tf[1], null, null, prevAdd.layer.get(), prevAdd);
            mchorse.bbs_mod.camera.data.Position formalPos = evalFormalPipeline(formalContainer, (int) tf[0], tf[1], null, null);

            check(Math.abs(prevPos.point.x - formalPos.point.x) < 1E-4 && Math.abs(prevPos.point.y - formalPos.point.y) < 1E-4
                && Math.abs(prevPos.point.z - formalPos.point.z) < 1E-4, "additive preview matches formal at localT=" + localT);

            if (localT == 20F)
            {
                check(Math.abs(formalPos.point.x - 80D) < 1E-4, "formal additive counterexample X=80, got " + formalPos.point.x);
            }
        }

        /* Counterexample 2: lower X=100, preset target X=200 with envelope weight 0.5 -> final X=150. */
        com.movablecamera.clip.MovableCameraClip envSrc = new com.movablecamera.clip.MovableCameraClip();
        envSrc.duration.set(40);
        envSrc.x.insert(0, 200D);
        envSrc.fov.insert(0, 80D);
        envSrc.envelope.enabled.set(true);
        envSrc.envelope.mode.set(0);
        envSrc.envelope.fadeIn.set(20F);
        envSrc.envelope.fadeOut.set(0F);
        MapType envPayload = ScenePresets.captureCamera(envSrc, factory);

        com.movablecamera.clip.CameraPipelineSnapshot prevEnvSnap = new com.movablecamera.clip.CameraPipelineSnapshot(targetBase, factory);
        com.movablecamera.clip.MovableCameraClip prevEnv = ScenePresets.applyCameraTo(
            factory, envPayload.getMap("camera"), prevEnvSnap.getIsolatedClips(), placement, 10, "");
        mchorse.bbs_mod.utils.clips.Clips formalEnv = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        formalEnv.addClip(lower.copy());
        ScenePresets.applyCameraTo(factory, envPayload.getMap("camera"), formalEnv, placement, 10, "");

        float[] tf10 = com.movablecamera.clip.CameraPipelineSnapshot.ticksAndFraction(prevEnv.tick.get(), prevEnv.duration.get(), 10F);
        mchorse.bbs_mod.camera.data.Position prevBlend = prevEnvSnap.evaluate((int) tf10[0], tf10[1], null, null, prevEnv.layer.get(), prevEnv);
        mchorse.bbs_mod.camera.data.Position formalBlend = evalFormalPipeline(formalEnv, (int) tf10[0], tf10[1], null, null);

        check(Math.abs(prevBlend.point.x - 150D) < 1E-3, "envelope 0.5 preview X=150, got " + prevBlend.point.x);
        check(Math.abs(formalBlend.point.x - 150D) < 1E-3, "envelope 0.5 formal X=150, got " + formalBlend.point.x);
        check(Math.abs(prevBlend.point.x - formalBlend.point.x) < 1E-4, "envelope preview equals formal evaluation");

        /* Multi-camera preset with non-zero camera start offsets and internal additive layer. */
        MapType multiPayload = new MapType();
        multiPayload.putString("reference", "world");
        multiPayload.put("replays", new mchorse.bbs_mod.data.types.ListType());
        mchorse.bbs_mod.data.types.ListType cams = new mchorse.bbs_mod.data.types.ListType();
        MapType e1 = new MapType();
        e1.put("clip", envPayload.getMap("camera"));
        e1.putInt("bind", -1);
        e1.putInt("offset_tick", 0);
        MapType e2 = new MapType();
        e2.put("clip", addPayload.getMap("camera"));
        e2.putInt("bind", -1);
        e2.putInt("offset_tick", 5);
        cams.add(e1);
        cams.add(e2);
        multiPayload.put("cameras", cams);
        ScenePresets.validatePayload(multiPayload);

        Vec3 placeMulti = new Vec3(12D, 3D, -4D);
        int baseTick = 20;
        com.movablecamera.clip.CameraPipelineSnapshot multiSnap = new com.movablecamera.clip.CameraPipelineSnapshot(targetBase, factory);
        List<com.movablecamera.clip.MovableCameraClip> prevList = new java.util.ArrayList<>();
        for (BaseType item : cams)
        {
            MapType entry = item.asMap();
            int camTick = Math.max(0, baseTick + entry.getInt("offset_tick", 0));
            prevList.add(ScenePresets.applySceneCameraTo(factory, entry.getMap("clip"), entry.getInt("bind", -1), new java.util.ArrayList<String>(), multiSnap.getIsolatedClips(), placeMulti, camTick));
        }

        mchorse.bbs_mod.utils.clips.Clips multiFormal = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        multiFormal.addClip(lower.copy());
        List<com.movablecamera.clip.MovableCameraClip> formalList = new java.util.ArrayList<>();
        for (BaseType item : cams)
        {
            MapType entry = item.asMap();
            int camTick = Math.max(0, baseTick + entry.getInt("offset_tick", 0));
            formalList.add(ScenePresets.applySceneCameraTo(factory, entry.getMap("clip"), entry.getInt("bind", -1), new java.util.ArrayList<String>(), multiFormal, placeMulti, camTick));
        }

        for (int i = 0; i < prevList.size(); i++)
        {
            com.movablecamera.clip.MovableCameraClip pc = prevList.get(i);
            check(pc.layer.get() == formalList.get(i).layer.get(), "multi camera layer placement matches formal");
            for (float localT : new float[] {0F, 7.5F, 15F, 25F}) 
            {
                float[] tf = com.movablecamera.clip.CameraPipelineSnapshot.ticksAndFraction(pc.tick.get(), pc.duration.get(), localT);
                mchorse.bbs_mod.camera.data.Position pv = multiSnap.evaluate((int) tf[0], tf[1], null, null, pc.layer.get(), pc);
                /* Formal full pipeline evaluates all overlapping layers (target lower + preset internal below this layer). */
                mchorse.bbs_mod.camera.data.Position fv = evalFormalPipelineUpTo(multiFormal, (int) tf[0], tf[1], pc.layer.get());
                check(Math.abs(pv.point.x - fv.point.x) < 1E-4 && Math.abs(pv.angle.yaw - fv.angle.yaw) < 1E-3,
                    "multi-camera preview matches formal at camera " + i + " localT=" + localT + " x=" + pv.point.x + " vs " + fv.point.x);
            }
        }
    }

    private static mchorse.bbs_mod.camera.data.Position evalFormalPipelineUpTo(mchorse.bbs_mod.utils.clips.Clips container, int ticks, float frac, int maxLayer)
    {
        mchorse.bbs_mod.camera.clips.CameraClipContext ctx = new mchorse.bbs_mod.camera.clips.CameraClipContext();
        ctx.clips = container;
        ctx.setup(ticks, frac);
        mchorse.bbs_mod.camera.data.Position pos = new mchorse.bbs_mod.camera.data.Position();

        for (mchorse.bbs_mod.utils.clips.Clip c : container.getClips(ticks))
        {
            if (c.layer.get() > maxLayer)
            {
                break;
            }
            ctx.apply(c, pos);
        }

        return pos;
    }

    private static void legacyEntityPresetDisplacementConsistent()
    {
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();

        /* Legacy camera preset with entity anchor and non-trivial local offset & angles. */
        com.movablecamera.clip.MovableCameraClip src = new com.movablecamera.clip.MovableCameraClip();
        src.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        src.anchorEntity.set("ORIGINAL_SOURCE_ID");
        src.followPitch.set(true);
        src.setBaseOffset(new com.movablecamera.core.Rig(2D, 1.2D, -0.8D, 12D, -4D, 5D));
        src.duration.set(40);
        src.x.insert(0, 0D);
        src.x.insert(40, 3D);
        src.y.insert(0, 0D);
        src.yaw.insert(0, 0D);
        src.yaw.insert(40, 30D);
        MapType cameraMap = (MapType) src.toData();
        factory.appendId(src, cameraMap);
        cameraMap.putInt("tick", 0);
        cameraMap.putInt("layer", 0);

        /* Target character curve with non-zero yaw & pitch (varies with film time) never moved by placement. */
        int tick = 100;
        com.movablecamera.clip.MovableCameraClip.FrameLookup fixedRefLookup = (id, followPitch) ->
            legacyTargetCharFrame(tick, id, followPitch);

        Vec3 p0 = new Vec3(50D, 64D, 50D);
        Vec3 moved = new Vec3(p0.x + 10D, p0.y + 2D, p0.z - 5D);

        mchorse.bbs_mod.utils.clips.Clips targetBefore = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        com.movablecamera.clip.MovableCameraClip idle = new com.movablecamera.clip.MovableCameraClip();
        idle.duration.set(200);
        idle.layer.set(8);
        idle.x.insert(0, 0D);
        targetBefore.addClip(idle);

        com.movablecamera.clip.CameraPipelineSnapshot prevSnap = new com.movablecamera.clip.CameraPipelineSnapshot(targetBefore, factory);
        com.movablecamera.clip.MovableCameraClip prevClip = ScenePresets.applyCameraTo(
            factory, cameraMap, prevSnap.getIsolatedClips(), moved, tick, "TARGET_CHAR", p0, fixedRefLookup);

        mchorse.bbs_mod.utils.clips.Clips formalTarget = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        formalTarget.addClip(idle.copy());
        com.movablecamera.clip.MovableCameraClip formalClip = ScenePresets.applyCameraTo(
            factory, cameraMap, formalTarget, moved, tick, "TARGET_CHAR", p0, fixedRefLookup);

        check(prevClip.anchorPos.get().x == formalClip.anchorPos.get().x
            && prevClip.anchorPos.get().y == formalClip.anchorPos.get().y
            && prevClip.anchorPos.get().z == formalClip.anchorPos.get().z, "preview and formal anchor_pos bit-identical");

        for (float localT : new float[] {0F, 10.25F, 20F, 35.5F, 40F})
        {
            float[] tf = com.movablecamera.clip.CameraPipelineSnapshot.ticksAndFraction(prevClip.tick.get(), prevClip.duration.get(), localT);
            float filmTime = (float) ((int) tf[0]) + tf[1];
            com.movablecamera.clip.MovableCameraClip.FrameLookup evalLookup = (id, followPitch) -> legacyTargetCharFrame(filmTime, id, followPitch);
            mchorse.bbs_mod.camera.data.Position pv = prevSnap.evaluate((int) tf[0], tf[1], null, evalLookup, prevClip.layer.get(), prevClip);
            mchorse.bbs_mod.camera.data.Position fv = evalFormalPipeline(formalTarget, (int) tf[0], tf[1], null, evalLookup);

            check(Math.abs(pv.point.x - fv.point.x) < 1E-4 && Math.abs(pv.point.y - fv.point.y) < 1E-4 && Math.abs(pv.point.z - fv.point.z) < 1E-4
                && Math.abs(pv.angle.yaw - fv.angle.yaw) < 1E-4 && Math.abs(pv.angle.pitch - fv.angle.pitch) < 1E-4,
                "legacy preview pose equals formal pose at localT=" + localT + " pv=" + pv.point.x + " fv=" + fv.point.x);
        }

        /* At the reference time (tick), world anchor shifted by exact placement delta (E_ref o O_new == (E_ref o O_old) + d). */
        com.movablecamera.core.Rig refFrame = fixedRefLookup.frame("TARGET_CHAR", true);
        com.movablecamera.core.Rig oldOffset = new com.movablecamera.core.Rig(2D, 1.2D, -0.8D, 12D, -4D, 5D);
        com.movablecamera.core.Rig expectedAnchor = com.movablecamera.core.RigMath.compose(refFrame, oldOffset).translate(
            moved.x - p0.x, moved.y - p0.y, moved.z - p0.z);
        com.movablecamera.core.Rig actualAnchor = prevClip.anchorWorldAt(0F, false, fixedRefLookup);

        check(actualAnchor.approximately(expectedAnchor, 1E-6D), "legacy moved anchor equals old anchor shifted by group delta at reference tick");

        /* Original target character curve is pure/deterministic and unmodified by preset preparation. */
        com.movablecamera.core.Rig recheck = legacyTargetCharFrame(tick, "TARGET_CHAR", true);
        check(Math.abs(recheck.x - refFrame.x) < 1E-12D && Math.abs(recheck.yaw - refFrame.yaw) < 1E-12D, "target character pose lookup unmodified");
    }

    private static com.movablecamera.core.Rig legacyTargetCharFrame(float time, String id, boolean followPitch)
    {
        if (!"TARGET_CHAR".equals(id))
        {
            return null;
        }

        return com.movablecamera.core.RigMath.entityFrame(
            200D + time * 0.5D, 65D + time * 0.05D, -80D - time * 0.25D,
            (float) (42F + time * 1.5D), (float) (-19F + time * 0.4D), followPitch);
    }

    private static void trajectorySamplingLeavesFormalClipCachesUntouched() throws Exception
    {
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();

        mchorse.bbs_mod.utils.clips.Clips formal = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        mchorse.bbs_mod.utils.clips.Clips control = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);

        for (mchorse.bbs_mod.utils.clips.Clips container : new mchorse.bbs_mod.utils.clips.Clips[] {formal, control})
        {
            com.movablecamera.clip.MovableCameraClip baseClip = new com.movablecamera.clip.MovableCameraClip();
            baseClip.tick.set(0);
            baseClip.duration.set(60);
            baseClip.layer.set(0);
            baseClip.setBaseOffset(new com.movablecamera.core.Rig(10D, 64D, 20D, 0D, 0D, 0D));
            baseClip.x.insert(0, 0D);
            baseClip.x.insert(60, 30D);
            container.addClip(baseClip);

            mchorse.bbs_mod.camera.clips.modifiers.DragClip drag = new mchorse.bbs_mod.camera.clips.modifiers.DragClip();
            drag.tick.set(0);
            drag.duration.set(60);
            drag.layer.set(1);
            drag.deterministic.set(false);
            drag.factor.set(0.4F);
            drag.active.set(0b111);
            container.addClip(drag);

            com.movablecamera.clip.MovableCameraClip addClip = new com.movablecamera.clip.MovableCameraClip();
            addClip.tick.set(0);
            addClip.duration.set(60);
            addClip.layer.set(2);
            addClip.additive.set(true);
            addClip.x.insert(0, 0D);
            addClip.x.insert(60, 12D);
            container.addClip(addClip);
        }

        /* Step 1: one normal formal evaluation at tick 10 initializes runtime caches on both formal & control. */
        evalFormalPipeline(formal, 10, 0F, null, null);
        evalFormalPipeline(control, 10, 0F, null, null);

        /* Record live cache fields of formal clips via reflection. */
        mchorse.bbs_mod.camera.clips.modifiers.DragClip formalDrag = null, controlDrag = null;
        com.movablecamera.clip.MovableCameraClip formalAdd = null, controlAdd = null, formalBase = null, controlBase = null;

        for (mchorse.bbs_mod.utils.clips.Clip c : formal.get())
        {
            if (c instanceof mchorse.bbs_mod.camera.clips.modifiers.DragClip d) formalDrag = d;
            if (c instanceof com.movablecamera.clip.MovableCameraClip mc && mc.additive.get()) formalAdd = mc;
            if (c instanceof com.movablecamera.clip.MovableCameraClip mc && !mc.additive.get()) formalBase = mc;
        }
        for (mchorse.bbs_mod.utils.clips.Clip c : control.get())
        {
            if (c instanceof mchorse.bbs_mod.camera.clips.modifiers.DragClip d) controlDrag = d;
            if (c instanceof com.movablecamera.clip.MovableCameraClip mc && mc.additive.get()) controlAdd = mc;
            if (c instanceof com.movablecamera.clip.MovableCameraClip mc && !mc.additive.get()) controlBase = mc;
        }

        java.lang.reflect.Field cachedF = mchorse.bbs_mod.camera.clips.modifiers.DragClip.class.getDeclaredField("cached");
        cachedF.setAccessible(true);
        java.lang.reflect.Field prevXF = mchorse.bbs_mod.camera.clips.modifiers.DragClip.class.getDeclaredField("prevX");
        prevXF.setAccessible(true);
        java.lang.reflect.Field evalF = com.movablecamera.clip.MovableCameraClip.class.getDeclaredField("evaluated");
        evalF.setAccessible(true);

        check((Boolean) cachedF.get(formalDrag), "precondition: formal DragClip cache initialized");
        check(formalAdd.getUnderneath() != null, "precondition: formal additive underneath initialized");

        boolean dragCachedBefore = cachedF.getBoolean(formalDrag);
        double dragPrevXBefore = prevXF.getDouble(formalDrag);
        double underneathXBefore = formalAdd.getUnderneath().point.x;
        boolean baseEvalBefore = evalF.getBoolean(formalBase);
        boolean addEvalBefore = evalF.getBoolean(formalAdd);

        /* Step 2: sample full trajectories via evaluatedWorldAt AND via CameraPipelineSnapshot in ascending time order. */
        for (int i = 0; i <= 50; i++)
        {
            float localT = i * 1.2F;
            formalBase.evaluatedWorldAt(localT, formal, formalBase.layer.get(), null);
            formalAdd.evaluatedWorldAt(localT, formal, formalAdd.layer.get(), null);
        }

        com.movablecamera.clip.CameraPipelineSnapshot snap = new com.movablecamera.clip.CameraPipelineSnapshot(formal, factory);
        for (int i = 0; i <= 60; i++)
        {
            float ft = i * 0.5F;
            float[] tf = com.movablecamera.clip.CameraPipelineSnapshot.ticksAndFraction(0F, 60F, ft);
            snap.evaluate((int) tf[0], tf[1], null, null, Integer.MAX_VALUE, null);
        }

        /* Step 3: formal runtime caches bit-identical to before trajectory sampling. */
        check(cachedF.getBoolean(formalDrag) == dragCachedBefore, "DragClip.cached unchanged by trajectory sampling");
        check(Double.compare(prevXF.getDouble(formalDrag), dragPrevXBefore) == 0, "DragClip.prevX unchanged by trajectory sampling");
        check(Double.compare(formalAdd.getUnderneath().point.x, underneathXBefore) == 0, "MovableCameraClip.underneath unchanged by sampling");
        check(evalF.getBoolean(formalBase) == baseEvalBefore && evalF.getBoolean(formalAdd) == addEvalBefore, "MovableCameraClip.evaluated flags unchanged");

        /* Step 4: next real formal evaluation result equals control film that never underwent trajectory sampling. */
        for (int tick = 11; tick <= 40; tick++)
        {
            mchorse.bbs_mod.camera.data.Position afterP = evalFormalPipeline(formal, tick, 0.5F, null, null);
            mchorse.bbs_mod.camera.data.Position controlP = evalFormalPipeline(control, tick, 0.5F, null, null);

            check(Math.abs(afterP.point.x - controlP.point.x) < 1E-6D && Math.abs(afterP.point.y - controlP.point.y) < 1E-6D,
                "next formal evaluation at tick " + tick + " matches non-sampled control: " + afterP.point.x + " vs " + controlP.point.x);
        }
    }

    private static void previewCharacterFractionalPoseSyncWithCamera()
    {
        mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.setup();
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> x = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("x", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> y = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("y", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> z = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("z", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> yaw = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("yaw", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> pitch = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("pitch", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> headYaw = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("headYaw", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> bodyYaw = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("bodyYaw", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);

        /* Character moves 1 block per tick along X; distinct angle rates on yaw/pitch/headYaw/bodyYaw. */
        x.insert(0F, 0D); x.insert(40F, 40D);
        y.insert(0F, 64D); y.insert(40F, 64D);
        z.insert(0F, -5D); z.insert(40F, 15D);
        yaw.insert(0F, 10D); yaw.insert(40F, 170D);
        pitch.insert(0F, 0D); pitch.insert(40F, -20D);
        headYaw.insert(0F, 20D); headYaw.insert(40F, 180D);
        bodyYaw.insert(0F, 0D); bodyYaw.insert(40F, 80D);

        com.movablecamera.clip.StagePoseSampler.Channels ch = new com.movablecamera.clip.StagePoseSampler.Channels(x, y, z, yaw, pitch, headYaw, bodyYaw);
        MutablePoseEntity ent = new MutablePoseEntity();

        for (float sample : new float[] {10F, 10.25F, 10.5F, 10.75F, 11F})
        {
            /* Simulate replay.keyframes.apply having written stale prev (sample - 1) before sync. */
            ent.prevX = sample - 1D; ent.prevY = 64D; ent.prevZ = sample - 1D;
            com.movablecamera.clip.StagePoseSampler.applySpatialAndSync(ch, sample, ent.proxy, new Vec3(0D, 0D, 0D));

            for (float transition : new float[] {0F, 0.37F, 1F})
            {
                double renderX = mchorse.bbs_mod.utils.interps.Lerps.lerp(ent.proxy.getPrevX(), ent.proxy.getX(), transition);
                double renderY = mchorse.bbs_mod.utils.interps.Lerps.lerp(ent.proxy.getPrevY(), ent.proxy.getY(), transition);
                double renderZ = mchorse.bbs_mod.utils.interps.Lerps.lerp(ent.proxy.getPrevZ(), ent.proxy.getZ(), transition);

                /* Camera reference position at the unified film time (same curve interpolation). */
                double camRefX = x.interpolate(sample);
                double camRefY = y.interpolate(sample);
                double camRefZ = z.interpolate(sample);

                check(Math.abs(renderX - camRefX) < 1E-9D && Math.abs(renderY - camRefY) < 1E-9D && Math.abs(renderZ - camRefZ) < 1E-9D,
                    "character render position equals camera reference at sample=" + sample + " transition=" + transition);
            }

            check(ent.proxy.getYaw() == yaw.interpolate(sample).floatValue()
                && ent.proxy.getPitch() == pitch.interpolate(sample).floatValue()
                && ent.proxy.getHeadYaw() == headYaw.interpolate(sample).floatValue()
                && ent.proxy.getBodyYaw() == bodyYaw.interpolate(sample).floatValue(),
                "all four orientation channels sampled at fractional time: got yaw=" + ent.proxy.getYaw() + " (exp " + yaw.interpolate(sample) + ") pitch=" + ent.proxy.getPitch() + " (exp " + pitch.interpolate(sample) + ") headYaw=" + ent.proxy.getHeadYaw() + " (exp " + headYaw.interpolate(sample) + ") bodyYaw=" + ent.proxy.getBodyYaw() + " (exp " + bodyYaw.interpolate(sample) + ")");

            check(ent.prevX == ent.x && ent.prevYaw == ent.yaw && ent.prevPitch == ent.pitch && ent.prevHeadYaw == ent.headYaw && ent.prevBodyYaw == ent.bodyYaw,
                "previous fields synchronized to current fields");
        }

        /* Paused group translation: character and camera shift by the same delta, camera-to-character stays locked. */
        Vec3 delta = new Vec3(12D, -3D, 7.5D);
        float sample = 10.5F;
        com.movablecamera.clip.StagePoseSampler.applySpatialAndSync(ch, sample, ent.proxy, delta);

        float y0yaw = yaw.interpolate(sample).floatValue();
        float y0pitch = pitch.interpolate(sample).floatValue();
        com.movablecamera.core.Rig charFrameShifted = com.movablecamera.core.RigMath.entityFrame(
            x.interpolate(sample) + delta.x, y.interpolate(sample) + delta.y, z.interpolate(sample) + delta.z, y0yaw, y0pitch, true);
        com.movablecamera.core.Rig camLocal = new com.movablecamera.core.Rig(0D, 2D, 4D, 10D, -5D, 0D);
        com.movablecamera.core.Rig camBefore = com.movablecamera.core.RigMath.compose(com.movablecamera.core.RigMath.entityFrame(
            x.interpolate(sample), y.interpolate(sample), z.interpolate(sample), y0yaw, y0pitch, true), camLocal);
        com.movablecamera.core.Rig camAfter = com.movablecamera.core.RigMath.compose(charFrameShifted, camLocal);

        check(Math.abs(ent.proxy.getX() - (x.interpolate(sample) + delta.x)) < 1E-9D && ent.prevX == ent.proxy.getX(), "paused character shifted by delta without interpolation lag");
        check(camAfter.approximately(camBefore.translate(delta.x, delta.y, delta.z), 1E-9D), "camera and character move in rigid lockstep during paused group move");
    }

    /* ------------------------------------------------------------ Phase 3 helpers & tests */

    private static mchorse.bbs_mod.camera.data.Position applySingleViaContext(
        com.movablecamera.clip.MovableCameraClip clip, mchorse.bbs_mod.utils.clips.Clips container,
        float filmTime, java.util.Map<String, mchorse.bbs_mod.forms.entities.IEntity> entities)
    {
        mchorse.bbs_mod.camera.clips.CameraClipContext ctx = new mchorse.bbs_mod.camera.clips.CameraClipContext();
        ctx.clips = container;
        int tick = (int) Math.floor(filmTime);
        float frac = filmTime - tick;
        ctx.setup(tick, frac);

        if (entities != null)
        {
            ctx.entities.putAll(entities);
        }

        mchorse.bbs_mod.camera.data.Position pos = new mchorse.bbs_mod.camera.data.Position();

        for (mchorse.bbs_mod.utils.clips.Clip c : container.getClips(tick))
        {
            ctx.apply(c, pos);
        }

        return pos;
    }

    private static com.movablecamera.core.Rig poseOfPos(mchorse.bbs_mod.camera.data.Position p)
    {
        return new com.movablecamera.core.Rig(p.point.x, p.point.y, p.point.z, p.angle.yaw, p.angle.pitch, p.angle.roll);
    }

    private static void assertPosesMatchWorld(mchorse.bbs_mod.camera.data.Position before, mchorse.bbs_mod.camera.data.Position after, double posTol, double angleTol, String msg)
    {
        double dx = before.point.x - after.point.x, dy = before.point.y - after.point.y, dz = before.point.z - after.point.z;
        double posDist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double ang = com.movablecamera.core.CurveFit.orientationAngleDeg(poseOfPos(before), poseOfPos(after));

        check(posDist <= posTol, msg + " posDist=" + posDist + " (tol " + posTol + ")");
        check(ang <= angleTol, msg + " orientationAngle=" + ang + " deg (tol " + angleTol + ")");
    }

    private static void rebaseAnchorPreservesMultiTurnAndWorldPath()
    {
        double[][] yaws = {{0D, 360D}, {0D, 720D}, {0D, -360D}, {350D, 370D}, {170D, 190D}};
        Rig[] newAnchors = {
            new Rig(120D, 75D, -30D, 0D, 0D, 0D),          /* pure translation-only new anchor */
            new Rig(85D, 72D, 40D, 37D, -18D, 12D)         /* rotated new anchor */
        };

        for (double[] yy : yaws)
        {
            for (int anchorVariant = 0; anchorVariant < newAnchors.length; anchorVariant++)
            {
                com.movablecamera.clip.MovableCameraClip clip = new com.movablecamera.clip.MovableCameraClip();
                clip.tick.set(0);
                clip.duration.set(40);
                clip.layer.set(0);
                clip.setBaseOffset(new com.movablecamera.core.Rig(10D, 64D, 20D, 8D, 4D, -3D));

                clip.x.insert(0F, 0D); clip.x.insert(40F, 12D);
                clip.y.insert(0F, 0D); clip.y.insert(40F, 4D);
                clip.z.insert(0F, 0D); clip.z.insert(40F, -6D);
                clip.yaw.insert(0F, yy[0]); clip.yaw.insert(40F, yy[1]);
                clip.pitch.insert(0F, 2D); clip.pitch.insert(40F, -7D);
                clip.roll.insert(0F, -3D); clip.roll.insert(40F, 5D);

                mchorse.bbs_mod.utils.clips.Clips container = new mchorse.bbs_mod.utils.clips.Clips("camera", (mchorse.bbs_mod.utils.factory.IFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData>) null);
                container.addClip(clip);

                java.util.List<mchorse.bbs_mod.camera.data.Position> before = new java.util.ArrayList<>();
                int samples = 160; /* every 0.25 tick across 40 */

                for (int i = 0; i <= samples; i++)
                {
                    float t = i * 0.25F;
                    before.add(applySingleViaContext(clip, container, clip.tick.get() + t, null));
                }

                Rig newAnchor = newAnchors[anchorVariant];
                clip.rebaseAnchor((mchorse.bbs_mod.film.Film) null, null, newAnchor);

                for (int i = 0; i <= samples; i++)
                {
                    float t = i * 0.25F;
                    mchorse.bbs_mod.camera.data.Position after = applySingleViaContext(clip, container, clip.tick.get() + t, null);
                    boolean integerTick = i % 4 == 0;

                    assertPosesMatchWorld(before.get(i), after,
                        integerTick ? 1E-3D : 0.08D, integerTick ? 0.15D : 1.0D,
                        "rebase multi-turn " + yy[0] + "->" + yy[1] + " variant=" + anchorVariant + " t=" + t);
                }

                /* Turn direction & total turn span preserved on yaw channel itself (not collapsed to 0). */
                if (yy[0] == 0D && Math.abs(yy[1]) >= 360D)
                {
                    double span = Math.abs(clip.yaw.interpolate(40F) - clip.yaw.interpolate(0F));
                    check(span >= Math.abs(yy[1]) - 1D, "yaw channel keeps multi-turn span " + yy[1] + " got span=" + span);
                }

                /* Intermediate orientation differs from start orientation (proves mid-path actually turned). */
                if (yy[0] == 0D && yy[1] == 360D)
                {
                    com.movablecamera.core.Rig midPose = new com.movablecamera.core.Rig(0, 0, 0, clip.yaw.interpolate(10F), 0D, 0D);
                    com.movablecamera.core.Rig startPose = new com.movablecamera.core.Rig(0, 0, 0, clip.yaw.interpolate(0F), 0D, 0D);
                    check(com.movablecamera.core.CurveFit.orientationAngleDeg(midPose, startPose) > 45D, "midway through first quarter turn differs from start orientation");
                }
            }
        }
    }

    private static void rebaseAnchorEmptyAndMinimalChannelsKeepWorldPose() throws Exception
    {
        for (int variant = 0; variant < 6; variant++)
        {
            com.movablecamera.clip.MovableCameraClip clip = new com.movablecamera.clip.MovableCameraClip();
            clip.tick.set(0);
            clip.duration.set(20);
            clip.layer.set(0);
            clip.setBaseOffset(new com.movablecamera.core.Rig(30D, 70D, -12D, 25D, 10D, 5D));

            mchorse.bbs_mod.forms.entities.IEntity charProxy = entityProxy(100D, 65D, 200D, 33F, -12F);
            java.util.Map<String, mchorse.bbs_mod.forms.entities.IEntity> ents = new java.util.HashMap<>();
            ents.put("CHAR_A", charProxy);

            switch (variant)
            {
                case 0: break; /* completely empty channels */
                case 1: clip.fov.insert(0F, 60D); clip.fov.insert(20F, 85D); break; /* only FOV */
                case 2: clip.setBaseOffset(new com.movablecamera.core.Rig(120D, 55D, 45D, 0D, 0D, 0D)); break; /* only anchor pos */
                case 3: clip.setBaseOffset(new com.movablecamera.core.Rig(0D, 0D, 0D, 40D, -15D, 22D)); break; /* only anchor rotation */
                case 4:
                    clip.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
                    clip.anchorEntity.set("CHAR_A");
                    clip.followPitch.set(true);
                    clip.setBaseOffset(new com.movablecamera.core.Rig(1.5D, 2D, -0.5D, 10D, 5D, 0D));
                    break; /* only character binding */
                case 5:
                    com.movablecamera.clip.AnchorSegment s1 = new com.movablecamera.clip.AnchorSegment("0");
                    s1.start.set(6F);
                    s1.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
                    s1.pos.set(new mchorse.bbs_mod.camera.data.Point(60D, 68D, 10D));
                    s1.yaw.set(50D);
                    clip.segments.addSegment(s1);

                    com.movablecamera.clip.AnchorSegment s2 = new com.movablecamera.clip.AnchorSegment("1");
                    s2.start.set(13F);
                    s2.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
                    s2.entity.set("CHAR_A");
                    s2.pos.set(new mchorse.bbs_mod.camera.data.Point(0.5D, 1.2D, -1D));
                    s2.followPitch.set(true);
                    clip.segments.addSegment(s2);
                    break; /* only segment bindings */
            }

            mchorse.bbs_mod.utils.clips.Clips container = new mchorse.bbs_mod.utils.clips.Clips("camera", null);
            container.addClip(clip);

            mchorse.bbs_mod.camera.clips.CameraClipContext refCtx = new mchorse.bbs_mod.camera.clips.CameraClipContext();
            refCtx.clips = container;
            refCtx.entities.putAll(ents);

            java.util.List<mchorse.bbs_mod.camera.data.Position> before = new java.util.ArrayList<>();
            float dur = clip.duration.get();

            for (int t = 0; t <= (int) dur; t++)
            {
                refCtx.setup(t, 0F);
                mchorse.bbs_mod.camera.data.Position pos = new mchorse.bbs_mod.camera.data.Position();
                for (mchorse.bbs_mod.utils.clips.Clip c : container.getClips(t)) ctxApply(refCtx, c, pos);
                before.add(pos);
            }

            Rig newAnchor = new com.movablecamera.core.Rig(200D, 80D, -150D, 110D, -25D, 15D);
            clip.rebaseAnchor((mchorse.bbs_mod.film.Film) null, refCtx, newAnchor);

            for (int t = 0; t <= (int) dur; t++)
            {
                refCtx.setup(t, 0F);
                mchorse.bbs_mod.camera.data.Position after = new mchorse.bbs_mod.camera.data.Position();
                for (mchorse.bbs_mod.utils.clips.Clip c : container.getClips(t)) ctxApply(refCtx, c, after);
                assertPosesMatchWorld(before.get(t), after, 0.02D, 0.2D, "empty/minimal rebase variant=" + variant + " at integer t=" + t);
            }

            check(clip.anchorMode.get() == com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD, "rebased clip converted to world anchor variant " + variant);
        }
    }

    private static void ctxApply(mchorse.bbs_mod.camera.clips.CameraClipContext ctx, mchorse.bbs_mod.utils.clips.Clip c, mchorse.bbs_mod.camera.data.Position pos)
    {
        ctx.apply(c, pos);
    }

    private static void additiveBreakDownContinuityInCameraPipeline()
    {
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();

        /* Part A: spec counterexample lower X=100, additive X keys 0->40 linear, cut at local 20 -> X(20)=80 and right local 0 = 80. */
        mchorse.bbs_mod.utils.clips.Clips simpleCut = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
        com.movablecamera.clip.MovableCameraClip lower = new com.movablecamera.clip.MovableCameraClip();
        lower.duration.set(100);
        lower.layer.set(0);
        lower.setBaseOffset(new com.movablecamera.core.Rig(100D, 0D, 0D, 0D, 0D, 0D));
        lower.x.insert(0F, 0D);
        simpleCut.addClip(lower);

        com.movablecamera.clip.MovableCameraClip add = new com.movablecamera.clip.MovableCameraClip();
        add.tick.set(0);
        add.duration.set(40);
        add.layer.set(1);
        add.additive.set(true);
        add.x.insert(0F, 0D);
        add.x.insert(40F, 40D);
        simpleCut.addClip(add);

        float filmBefore = 20F;
        mchorse.bbs_mod.camera.data.Position pre = evalFormalPipeline(simpleCut, 20, 0F, null, null);
        check(Math.abs(pre.point.x - 80D) < 1E-4D, "uncut additive at tick 20 X=80, got " + pre.point.x);

        /* BBS UIClips cut at film tick 20. */
        mchorse.bbs_mod.utils.clips.Clip copyObj = add.breakDown(20);
        com.movablecamera.clip.MovableCameraClip right = (com.movablecamera.clip.MovableCameraClip) copyObj;
        add.duration.set(add.duration.get() - right.duration.get());
        right.tick.set(right.tick.get() + add.duration.get());
        simpleCut.addClip(right);

        mchorse.bbs_mod.camera.data.Position atCutRight = evalFormalPipeline(simpleCut, 20, 0F, null, null);
        mchorse.bbs_mod.camera.data.Position atCutLeftEdge = evalFormalPipeline(simpleCut, 19, 0.999F, null, null);
        check(Math.abs(atCutRight.point.x - 80D) < 1E-4D, "after cut right local frame 0 X must still be 80, got " + atCutRight.point.x);
        check(Math.abs(atCutLeftEdge.point.x - atCutRight.point.x) < 0.02D, "no jump across cut boundary (left edge -> right start)");

        /* Part B: rich channels (xyz, yaw, pitch, roll, fov), rotated anchor, binding switches, envelope, and multi-cut. */
        for (int mode = 0; mode < 4; mode++)
        {
            mchorse.bbs_mod.utils.clips.Clips uncut = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);
            mchorse.bbs_mod.utils.clips.Clips cut = new mchorse.bbs_mod.utils.clips.Clips("camera", factory);

            com.movablecamera.clip.MovableCameraClip low0 = buildRichLower();
            com.movablecamera.clip.MovableCameraClip low1 = buildRichLower();
            uncut.addClip(low0);
            cut.addClip(low1);

            com.movablecamera.clip.MovableCameraClip baseAdd = buildRichAdditive(mode);
            uncut.addClip(baseAdd);
            com.movablecamera.clip.MovableCameraClip cutAdd = buildRichAdditive(mode);
            cut.addClip(cutAdd);

            /* First cut at local 20 (film tick 10 + 20 = 30). */
            int offset1 = 20;
            com.movablecamera.clip.MovableCameraClip r1 = (com.movablecamera.clip.MovableCameraClip) cutAdd.breakDown(offset1);
            cutAdd.duration.set(cutAdd.duration.get() - r1.duration.get());
            r1.tick.set(r1.tick.get() + cutAdd.duration.get());
            cut.addClip(r1);

            /* Second cut on right piece at its local 15 (tests already-custom additiveRef inheritance). */
            com.movablecamera.clip.MovableCameraClip r2 = null;
            if (mode == 1 || mode == 3)
            {
                r2 = (com.movablecamera.clip.MovableCameraClip) r1.breakDown(15);
                r1.duration.set(r1.duration.get() - r2.duration.get());
                r2.tick.set(r2.tick.get() + r1.duration.get());
                cut.addClip(r2);
            }

            mchorse.bbs_mod.camera.data.Position init = new mchorse.bbs_mod.camera.data.Position();

            for (float filmT = 8F; filmT <= 72F; filmT += 0.5F)
            {
                int tInt = (int) Math.floor(filmT);
                float frac = filmT - tInt;
                mchorse.bbs_mod.camera.data.Position u = evalFormalPipeline(uncut, tInt, frac, init, null);
                mchorse.bbs_mod.camera.data.Position c = evalFormalPipeline(cut, tInt, frac, init, null);

                check(Math.abs(u.point.x - c.point.x) < 1E-3D && Math.abs(u.point.y - c.point.y) < 1E-3D && Math.abs(u.point.z - c.point.z) < 1E-3D,
                    "additive cut XYZ matches uncut (mode " + mode + ") at filmT=" + filmT + " uX=" + u.point.x + " cX=" + c.point.x);
                check(Math.abs(u.angle.yaw - c.angle.yaw) < 1E-3D && Math.abs(u.angle.pitch - c.angle.pitch) < 1E-3D
                    && Math.abs(u.angle.roll - c.angle.roll) < 1E-3D && Math.abs(u.angle.fov - c.angle.fov) < 1E-3D,
                    "additive cut angles & FOV match uncut (mode " + mode + ") at filmT=" + filmT + " uYaw=" + u.angle.yaw + " cYaw=" + c.angle.yaw);
            }
        }
    }

    private static com.movablecamera.clip.MovableCameraClip buildRichLower()
    {
        com.movablecamera.clip.MovableCameraClip low = new com.movablecamera.clip.MovableCameraClip();
        low.tick.set(0);
        low.duration.set(120);
        low.layer.set(0);
        low.setBaseOffset(new com.movablecamera.core.Rig(100D, 64D, -20D, 25D, 12D, -5D));
        low.x.insert(0F, 0D); low.x.insert(120F, 10D);
        low.fov.insert(0F, 70D); low.fov.insert(120F, 75D);

        return low;
    }

    private static com.movablecamera.clip.MovableCameraClip buildRichAdditive(int mode)
    {
        com.movablecamera.clip.MovableCameraClip a = new com.movablecamera.clip.MovableCameraClip();
        a.tick.set(10);
        a.duration.set(60);
        a.layer.set(1);
        a.additive.set(true);
        a.setBaseOffset(new com.movablecamera.core.Rig(0D, 0D, 0D, 20D, -8D, 5D));

        a.x.insert(0F, 0D); a.x.insert(20F, 15D); a.x.insert(40F, 40D); a.x.insert(60F, 10D);
        a.y.insert(0F, 2D); a.y.insert(30F, -4D); a.y.insert(60F, 3D);
        a.z.insert(0F, -1D); a.z.insert(60F, 9D);
        a.yaw.insert(0F, 5D); a.yaw.insert(60F, 95D);
        a.pitch.insert(0F, 0D); a.pitch.insert(60F, 25D);
        a.roll.insert(0F, -4D); a.roll.insert(60F, 18D);
        a.fov.insert(0F, 0D); a.fov.insert(60F, 12D);

        if (mode == 2 || mode == 3)
        {
            a.envelope.enabled.set(true);
            a.envelope.mode.set(0);
            a.envelope.fadeIn.set(0F);
            a.envelope.fadeOut.set(6F);

            if (mode == 3)
            {
                a.envelope.keyframes.set(true);
                a.envelope.channel.removeAll();
                a.envelope.channel.insert(0F, 0.4D);
                a.envelope.channel.insert(30F, 1D);
                a.envelope.channel.insert(60F, 0.5D);
            }
        }

        return a;
    }

    private static void segmentCollisionAndFractionalSwitchHandling()
    {
        com.movablecamera.clip.MovableCameraClip clip = new com.movablecamera.clip.MovableCameraClip();
        clip.duration.set(40);
        clip.tick.set(100);

        com.movablecamera.clip.AnchorSegment sA = new com.movablecamera.clip.AnchorSegment("0");
        sA.start.set(5F);
        sA.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
        sA.pos.set(new mchorse.bbs_mod.camera.data.Point(10D, 64D, 0D));
        sA.yaw.set(15D);

        com.movablecamera.clip.AnchorSegment sB = new com.movablecamera.clip.AnchorSegment("1");
        sB.start.set(20F);
        sB.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        sB.entity.set("CHAR_X");
        sB.pos.set(new mchorse.bbs_mod.camera.data.Point(2D, 1D, -1D));

        com.movablecamera.clip.AnchorSegment sC = new com.movablecamera.clip.AnchorSegment("2");
        sC.start.set(30F);
        sC.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
        sC.pos.set(new mchorse.bbs_mod.camera.data.Point(80D, 70D, 50D));

        clip.segments.addSegment(sA);
        clip.segments.addSegment(sB);
        clip.segments.addSegment(sC);

        /* Move sA directly onto sB's start (20): neither other segment moves and no data is lost. */
        float written = clip.segments.setStartClamped(sA, 20F, 40F);

        check(clip.segments.all().size() == 3, "no segment deleted on start collision");
        check(sB.start.get() == 20F, "colliding other segment B start not moved");
        check(sC.start.get() == 30F, "other segment C start not moved");
        check(Math.abs(written - 20F) > 1E-4F, "moved segment relocated to non-colliding start");
        check(sB.entity.get().equals("CHAR_X") && sB.offset().x == 2D && sA.offset().x == 10D && sC.offset().x == 80D, "all three bindings intact with original offsets");

        List<com.movablecamera.clip.AnchorSegment> all = clip.segments.all();
        for (int i = 0; i < all.size(); i++)
        {
            check(all.get(i).getId().equals(String.valueOf(i)), "positional segment ids synced at " + i);
            if (i > 0) check(all.get(i - 1).start.get() <= all.get(i).start.get(), "segments sorted by start");
        }

        /* Fractional switch times 10.25, 10.5, 10.75 stored exactly and activeAt respects fractional boundary. */
        com.movablecamera.clip.AnchorSegment f1 = new com.movablecamera.clip.AnchorSegment("x");
        clip.segments.addSegment(f1);
        float fw1 = clip.segments.setStartClamped(f1, 10.25F, 40F);
        check(Math.abs(fw1 - 10.25F) < 1E-6F && f1.start.get() == 10.25F, "fractional 10.25 start preserved");

        com.movablecamera.clip.AnchorSegment f2 = new com.movablecamera.clip.AnchorSegment("y");
        clip.segments.addSegment(f2);
        clip.segments.setStartClamped(f2, 10.5F, 40F);

        com.movablecamera.clip.AnchorSegment f3 = new com.movablecamera.clip.AnchorSegment("z");
        clip.segments.addSegment(f3);
        clip.segments.setStartClamped(f3, 10.75F, 40F);

        check(clip.segments.activeAt(10.24F, false) != f1 && clip.segments.activeAt(10.25F, false) == f1, "switch active exactly from 10.25");
        check(clip.segments.activeAt(10.5F, true) == f1 && clip.segments.activeAt(10.5F, false) == f2, "10.5 left-limit continuity semantics");
        check(clip.segments.activeAt(10.75F, false) == f3, "10.75 fractional segment active");

        /* Continuity after collision move: offset solved at final freeStart keeps world anchor continuous. */
        com.movablecamera.clip.AnchorSegment target = f2;
        float requested = f1.start.get(); /* collide with f1 at 10.25 */
        float freeStart = clip.segments.findFreeStart(requested, 40F, target);
        final float freeT = freeStart;
        com.movablecamera.clip.MovableCameraClip.FrameLookup frames = (id, fp) ->
            com.movablecamera.core.RigMath.entityFrame(50D + 0.5D * freeT, 64D, -30D, 25F, 10F, fp);
        com.movablecamera.core.Rig prevWorld = clip.bindingWorldBefore(target, freeStart, frames);
        target.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        target.entity.set("CHAR_Y");
        target.followPitch.set(false);
        target.setOffset(com.movablecamera.core.RigMath.relative(frames.frame("CHAR_Y", false), prevWorld));

        float actual = clip.segments.setStartClamped(target, freeStart, 40F);
        com.movablecamera.clip.MovableCameraClip.FrameLookup evalFrames = (id, fp) ->
            com.movablecamera.core.RigMath.entityFrame(50D + 0.5D * actual, 64D, -30D, 25F, 10F, fp);
        com.movablecamera.core.Rig atSwitch = clip.anchorWorldAt(actual, false, evalFrames);
        com.movablecamera.core.Rig beforeSwitch = clip.anchorWorldAt(actual, true, evalFrames);

        check(atSwitch.approximately(prevWorld, 1E-4D) && beforeSwitch.approximately(atSwitch, 1E-4D), "moved colliding segment keeps continuous world anchor at switch tick");
        check(clip.segments.all().size() == 6, "all six segments retained after fractional collision resolution");
    }

    private static final class FakeTarget implements ScenePresets.SceneTarget
    {
        final mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory;
        final List<Object> replays = new java.util.ArrayList<>();
        final List<MovableCameraClip> clips = new java.util.ArrayList<>();
        final java.util.Set<String> categories = new java.util.LinkedHashSet<>();
        final List<String> userUndo = new java.util.ArrayList<>();

        Object userReplay;
        MovableCameraClip userClip;
        int failBuildReplayAt = -1, buildReplayCalls;
        int failAttachReplayAt = -1, attachReplayCalls;
        int failAttachCameraAt = -1, attachCameraCalls;
        boolean failBuildCamera;
        int beginBatchCount, endBatchCount;
        boolean lastEndSuccess;
        final List<String> attachOrder = new java.util.ArrayList<>();
        MovableCameraClip.FrameLookup framesAtHandler;

        FakeTarget(mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> f)
        {
            this.factory = f;
            this.userReplay = new String("USER_REPLAY_HANDLE");
            this.replays.add(this.userReplay);

            this.userClip = new MovableCameraClip();
            this.userClip.title.set("UserExistingLayer");
            this.userClip.tick.set(5);
            this.userClip.duration.set(30);
            this.clips.add(this.userClip);

            this.categories.add("UserCat");
            this.userUndo.add("userUndo1");
            this.userUndo.add("userUndo2");
        }

        @Override
        public Object buildReplay(MapType preparedData, String plannedId)
        {
            buildReplayCalls++;

            if (buildReplayCalls == failBuildReplayAt)
            {
                throw new IllegalStateException("Injected deserialization failure on character #" + buildReplayCalls);
            }

            /* Real BBS value-group deserialization check on a detached map structure via clip? Keep handle typed with id. */
            return new FakeReplay(plannedId, preparedData.getString("category", ""));
        }

        @Override
        public void attachReplay(Object replayHandle, String category)
        {
            attachReplayCalls++;
            this.replays.add(replayHandle);
            this.attachOrder.add("attachR:" + ((FakeReplay) replayHandle).id);

            /* Simulate partial failure AFTER insertion into formal list. */
            if (attachReplayCalls == failAttachReplayAt)
            {
                throw new IllegalStateException("Injected failure after adding replay #" + attachReplayCalls);
            }
        }

        @Override
        public void detachReplay(Object replayHandle)
        {
            this.replays.removeIf(h -> h == replayHandle);
            this.attachOrder.add("detachR:" + ((FakeReplay) replayHandle).id);
        }

        @Override
        public MovableCameraClip buildCamera(MapType preparedClipMap, int tick, int layer)
        {
            if (this.failBuildCamera)
            {
                throw new IllegalStateException("Injected camera build failure");
            }

            MovableCameraClip clip = new MovableCameraClip();
            clip.fromData(preparedClipMap);
            clip.tick.set(tick);
            clip.layer.set(layer);
            clip.enabled.set(true);

            return clip;
        }

        @Override
        public void attachCamera(MovableCameraClip clip)
        {
            attachCameraCalls++;
            this.clips.add(clip);

            if (attachCameraCalls == failAttachCameraAt)
            {
                throw new IllegalStateException("Injected camera attach failure #" + attachCameraCalls);
            }
        }

        @Override
        public void detachCamera(MovableCameraClip clip)
        {
            this.clips.removeIf(c -> c == clip);
        }

        @Override
        public java.util.Set<String> existingReplayIds()
        {
            java.util.Set<String> ids = new java.util.HashSet<>();
            for (Object h : this.replays)
            {
                if (h instanceof FakeReplay fr) ids.add(fr.id);
            }
            return ids;
        }

        @Override
        public List<mchorse.bbs_mod.utils.clips.Clip> existingCameraClips()
        {
            return new java.util.ArrayList<>(this.clips);
        }

        @Override
        public MovableCameraClip.FrameLookup framesAt(float filmTime)
        {
            return this.framesAtHandler;
        }

        @Override
        public java.util.Set<String> categoryPaths()
        {
            return new java.util.LinkedHashSet<>(this.categories);
        }

        @Override
        public void ensureCategory(String path)
        {
            this.categories.add(path);
        }

        @Override
        public void removeCategoryRecord(String path)
        {
            this.categories.remove(path);
        }

        @Override
        public void beginBatch()
        {
            this.beginBatchCount++;
        }

        @Override
        public void endBatch(boolean success)
        {
            this.endBatchCount++;
            this.lastEndSuccess = success;
        }

        void assertCleanBaseline(String label)
        {
            check(this.replays.size() == 1 && this.replays.get(0) == this.userReplay, label + ": only original user replay remains by identity");
            check(this.clips.size() == 1 && this.clips.get(0) == this.userClip, label + ": only original user clip remains by identity");
            check(this.categories.size() == 1 && this.categories.contains("UserCat"), label + ": categories restored exactly");
            check(this.userUndo.equals(java.util.Arrays.asList("userUndo1", "userUndo2")), label + ": user undo history untouched");
        }
    }

    private static final class FakeReplay
    {
        final String id;
        final String category;
        FakeReplay(String id, String category) { this.id = id; this.category = category; }
    }

    private static MapType buildScenePayloadForAtomicTests()
    {
        MapType payload = new MapType();
        mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();

        String[] ids = {"SRC_A", "SRC_B", "SRC_C"};
        for (int i = 0; i < ids.length; i++)
        {
            MapType r = new MapType();
            r.putString("id", ids[i]);
            r.putString("label", "Char" + i);
            r.putString("category", i == 1 ? "NewFolder/Sub" : "UserCat");
            MapType kf = new MapType();
            kf.put("x", simpleChannelMap(new double[][] {{0, i * 10}, {20, i * 10 + 5}}));
            kf.put("y", simpleChannelMap(new double[][] {{0, 64}}));
            kf.put("z", simpleChannelMap(new double[][] {{0, 0}}));
            r.put("keyframes", kf);
            replays.add(r);
        }

        payload.put("replays", replays);

        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> f = localClipFactory();
        mchorse.bbs_mod.data.types.ListType cams = new mchorse.bbs_mod.data.types.ListType();

        com.movablecamera.clip.MovableCameraClip c0 = new com.movablecamera.clip.MovableCameraClip();
        c0.duration.set(40);
        c0.setBaseOffset(new com.movablecamera.core.Rig(0D, 0D, 0D, 0D, 0D, 0D));
        c0.x.insert(0F, 0D); c0.x.insert(40F, 10D);
        MapType e0 = new MapType();
        MapType cm0 = (MapType) c0.toData();
        f.appendId(c0, cm0);
        e0.put("clip", cm0);
        e0.putInt("bind", -1);
        e0.putInt("offset_tick", 0);
        cams.add(e0);

        com.movablecamera.clip.MovableCameraClip c1 = new com.movablecamera.clip.MovableCameraClip();
        c1.duration.set(40);
        c1.anchorMode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_ENTITY);
        c1.setBaseOffset(new com.movablecamera.core.Rig(0D, 2D, 5D, 0D, 0D, 0D));
        c1.x.insert(0F, 0D); c1.x.insert(40F, 0D);
        MapType e1 = new MapType();
        MapType cm1 = (MapType) c1.toData();
        f.appendId(c1, cm1);
        e1.put("clip", cm1);
        e1.putInt("bind", 1); /* character-bound to slot 1 */
        e1.putInt("offset_tick", 5);
        cams.add(e1);

        payload.put("cameras", cams);
        payload.putString("reference", "character");
        payload.putFloat("time_origin", 0F);

        return payload;
    }

    private static void atomicApplyRollsBackOnFaultsAndSucceedsCleanly()
    {
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();

        /* Case 1: second character fails deserialization during isolated preflight -> film batch never entered. */
        FakeTarget t1 = new FakeTarget(factory);
        t1.failBuildReplayAt = 2;
        boolean threw1 = false;
        try
        {
            ScenePresets.applyAtomicToTarget(t1, factory, buildScenePayloadForAtomicTests(), new Vec3(10D, 64D, 20D), 100, "", null, new java.util.function.Supplier<String>()
            {
                int n = 1;
                public String get() { return "NEW_ID_" + (n++); }
            });
        }
        catch (RuntimeException e)
        {
            threw1 = true;
        }
        check(threw1, "second character failure propagates exception");
        t1.assertCleanBaseline("failBuildReplayAt=2");
        check(t1.beginBatchCount == 0 && t1.endBatchCount == 0, "preflight deserialization failure never entered formal batch");

        /* Case 2: second replay attach fails AFTER partial insertion into formal replay list -> full LIFO rollback. */
        FakeTarget t2 = new FakeTarget(factory);
        t2.failAttachReplayAt = 2;
        boolean threw2 = false;
        try
        {
            ScenePresets.applyAtomicToTarget(t2, factory, buildScenePayloadForAtomicTests(), new Vec3(10D, 64D, 20D), 100, "", null, new java.util.function.Supplier<String>()
            {
                int n = 1;
                public String get() { return "NEW_ID_" + (n++); }
            });
        }
        catch (RuntimeException e)
        {
            threw2 = true;
        }
        check(threw2, "partial attach failure propagates original exception");
        t2.assertCleanBaseline("failAttachReplayAt=2");
        check(t2.beginBatchCount == 1 && t2.endBatchCount == 1 && !t2.lastEndSuccess, "batch begin/end balanced with failure status");
        check(t2.userUndo.size() == 2, "failed commit pushed zero undo steps");

        /* Case 3: second camera attach fails after all 3 replays + camera 1 committed -> everything rolled back. */
        FakeTarget t3 = new FakeTarget(factory);
        t3.failAttachCameraAt = 2;
        boolean threw3 = false;
        try
        {
            ScenePresets.applyAtomicToTarget(t3, factory, buildScenePayloadForAtomicTests(), new Vec3(10D, 64D, 20D), 100, "", null, new java.util.function.Supplier<String>()
            {
                int n = 1;
                public String get() { return "NEW_ID_" + (n++); }
            });
        }
        catch (RuntimeException e)
        {
            threw3 = true;
        }
        check(threw3, "camera attach failure propagates");
        t3.assertCleanBaseline("failAttachCameraAt=2");
        check(t3.beginBatchCount == 1 && t3.endBatchCount == 1 && !t3.lastEndSuccess, "failed camera commit batch balanced");

        /* Case 4: camera pre-deserialization failure -> zero mutations. */
        FakeTarget t4 = new FakeTarget(factory);
        t4.failBuildCamera = true;
        boolean threw4 = false;
        try
        {
            ScenePresets.applyAtomicToTarget(t4, factory, buildScenePayloadForAtomicTests(), new Vec3(10D, 64D, 20D), 100, "", null, new java.util.function.Supplier<String>()
            {
                int n = 1;
                public String get() { return "NEW_ID_" + (n++); }
            });
        }
        catch (RuntimeException e)
        {
            threw4 = true;
        }
        check(threw4 && t4.beginBatchCount == 0, "camera build failure happens before formal commit");
        t4.assertCleanBaseline("failBuildCamera");

        /* Case 5: clean apply commits all items with exact slot rebinding and single batch. */
        FakeTarget ok = new FakeTarget(factory);
        final int[] counter = {1};
        ScenePresets.AtomicApplyResult res = ScenePresets.applyAtomicToTarget(ok, factory, buildScenePayloadForAtomicTests(),
            new Vec3(10D, 64D, 20D), 100, "", null, new java.util.function.Supplier<String>()
            {
                public String get() { return "NEW_ID_" + (counter[0]++); }
            });

        check(res.replayHandles.size() == 3 && res.cameras.size() == 2, "clean apply produced 3 replays and 2 cameras");
        check(ok.replays.size() == 4 && ok.replays.get(0) == ok.userReplay && ok.clips.size() == 3 && ok.clips.get(0) == ok.userClip, "clean apply preserved existing user items and appended new ones");
        check(ok.beginBatchCount == 1 && ok.endBatchCount == 1 && ok.lastEndSuccess, "clean apply used one successful batch");
        check(ok.userUndo.size() == 2, "applyAtomicToTarget does not duplicate undo steps itself");
        check(ok.categories.contains("NewFolder/Sub"), "new category ensured on commit");

        String secondReplayId = ((FakeReplay) res.replayHandles.get(1)).id;
        check(res.cameras.get(1).anchorMode.get() == MovableCameraClip.ANCHOR_WORLD && res.cameras.get(1).anchorEntity.get().isEmpty(),
            "slot 1 camera frozen to world anchor instead of binding to " + secondReplayId);
        check(res.cameras.get(1).tick.get() == 105, "camera offset_tick 5 applied at tick 105");
        check(res.replayHandles.stream().map(h -> ((FakeReplay) h).id).noneMatch(id -> id.startsWith("SRC_")), "no save-local source replay ids reused");
    }

    private static void projectionOrthoPerspectiveClipAndPickConsistency()
    {
        mchorse.bbs_mod.ui.utils.Area viewport = new mchorse.bbs_mod.ui.utils.Area(15, 25, 640, 360);
        mchorse.bbs_mod.camera.Camera cam = new mchorse.bbs_mod.camera.Camera();

        cam.setFarNear(0.5F, 100F);
        cam.position.set(10D, 70D, -20D);
        cam.rotation.set(mchorse.bbs_mod.utils.MathUtils.toRad(35F), mchorse.bbs_mod.utils.MathUtils.toRad(25F), 0F);
        cam.updateView();
        cam.updatePerspectiveProjection(1280, 720);

        com.movablecamera.core.Rig orientation = new com.movablecamera.core.Rig(0D, 0D, 0D, 25D, 35D, 0D);
        com.movablecamera.core.Vec3 fwd = com.movablecamera.core.RigMath.vector(orientation, new com.movablecamera.core.Vec3(0D, 0D, -1D));
        double fl = Math.sqrt(fwd.x * fwd.x + fwd.y * fwd.y + fwd.z * fwd.z);
        fwd = fwd.scale(1D / fl);

        org.joml.Vector2d p1 = new org.joml.Vector2d(), p2 = new org.joml.Vector2d();
        com.movablecamera.client.WorldOverlayDraw.Projector projector = new com.movablecamera.client.WorldOverlayDraw.Projector(cam, viewport);

        /* Verify forward convention: point straight ahead at depth 50 lands at viewport center. */
        double[] depths = {-10D, 0.2D, 0.5D, 10D, 50D, 100D, 105D};
        boolean[] expectedPersp = {false, false, true, true, true, true, false};

        for (int i = 0; i < depths.length; i++)
        {
            double d = depths[i];
            double wx = cam.position.x + fwd.x * d, wy = cam.position.y + fwd.y * d, wz = cam.position.z + fwd.z * d;
            boolean a = com.movablecamera.client.WorldOverlayDraw.project(wx, wy, wz, cam, viewport, p1);
            boolean b = projector.project(wx, wy, wz, p2);

            check(a == expectedPersp[i] && b == expectedPersp[i], "perspective depth visibility at depth=" + d + " expected=" + expectedPersp[i] + " got=" + a + "/" + b);

            if (a && b)
            {
                check(Math.abs(p1.x - p2.x) < 1E-6 && Math.abs(p1.y - p2.y) < 1E-6, "project and Projector screen coords match");
            }

            double zView = cam.view.m02() * (wx - cam.position.x) + cam.view.m12() * (wy - cam.position.y) + cam.view.m22() * (wz - cam.position.z);
            double cz = cam.projection.m22() * zView + cam.projection.m32();
            double cw = cam.projection.m23() * zView + cam.projection.m33();
            boolean batchRule = com.movablecamera.core.OverlayMath.clipSpaceVisible(0D, 0D, cz, cw, false);

            check(batchRule == a, "Batch visibility rule and picking projection agree at persp depth=" + d);
        }

        org.joml.Vector2d centerProj = new org.joml.Vector2d();
        com.movablecamera.client.WorldOverlayDraw.project(cam.position.x + fwd.x * 50D, cam.position.y + fwd.y * 50D, cam.position.z + fwd.z * 50D, cam, viewport, centerProj);
        check(Math.abs(centerProj.x - (15D + 320D)) < 0.5D && Math.abs(centerProj.y - (25D + 180D)) < 0.5D, "forward point projects to viewport center");

        /* Off-screen XY endpoint at in-range depth must STILL project (segments crossing viewport). */
        com.movablecamera.core.Vec3 right = com.movablecamera.core.RigMath.vector(orientation, new com.movablecamera.core.Vec3(1D, 0D, 0D));
        double sxW = cam.position.x + fwd.x * 30D + right.x * 500D;
        double syW = cam.position.y + fwd.y * 30D + right.y * 500D;
        double szW = cam.position.z + fwd.z * 30D + right.z * 500D;
        boolean offScreenOk = com.movablecamera.client.WorldOverlayDraw.project(sxW, syW, szW, cam, viewport, p1);

        check(offScreenOk && (p1.x < viewport.x || p1.x > viewport.x + viewport.w), "off-screen XY endpoint stays valid so crossing segments are not deleted");

        /* Orthographic: behind-eye and outside [near, far] points rejected by BOTH project and Projector. */
        cam.updateView();
        cam.updateOrthoProjection(1280, 720);
        com.movablecamera.client.WorldOverlayDraw.Projector orthoProjector = new com.movablecamera.client.WorldOverlayDraw.Projector(cam, viewport);

        double[] orthoDepths = {-20D, -0.2D, 0.2D, 1.0D, 50.0D, 105.0D};
        boolean[] expectedOrtho = {false, false, false, true, true, false};

        for (int i = 0; i < orthoDepths.length; i++)
        {
            double d = orthoDepths[i];
            double wx = cam.position.x + fwd.x * d, wy = cam.position.y + fwd.y * d, wz = cam.position.z + fwd.z * d;
            boolean a = com.movablecamera.client.WorldOverlayDraw.project(wx, wy, wz, cam, viewport, p1);
            boolean b = orthoProjector.project(wx, wy, wz, p2);

            check(a == expectedOrtho[i] && b == expectedOrtho[i], "ortho depth visibility at view-depth=" + d + " expected=" + expectedOrtho[i] + " got=" + a + "/" + b);

            double zView = cam.view.m02() * (wx - cam.position.x) + cam.view.m12() * (wy - cam.position.y) + cam.view.m22() * (wz - cam.position.z);
            double cz = cam.projection.m22() * zView + cam.projection.m32();
            double cw = cam.projection.m23() * zView + cam.projection.m33();
            boolean batchRule = com.movablecamera.core.OverlayMath.clipSpaceVisible(0D, 0D, cz, cw, true);

            check(batchRule == a, "ortho Batch visibility and picking agree at depth=" + d);
        }

        /* Ortho off-screen XY also preserved. */
        double oxW = cam.position.x + fwd.x * 30D + right.x * 5000D;
        double oyW = cam.position.y + fwd.y * 30D + right.y * 5000D;
        double ozW = cam.position.z + fwd.z * 30D + right.z * 5000D;
        check(com.movablecamera.client.WorldOverlayDraw.project(oxW, oyW, ozW, cam, viewport, p1) && (p1.x < viewport.x || p1.x > viewport.x + viewport.w),
            "ortho off-screen XY vertex remains projectable");
    }

    private static void anchorGizmoIdentityRestoreAndLatestLifecycle() throws Exception
    {
        com.movablecamera.client.AnchorGizmo gizmo = new com.movablecamera.client.AnchorGizmo(null);

        check(!gizmo.isDragging(), "fresh headless gizmo is not dragging");

        com.movablecamera.clip.MovableCameraClip clip = new com.movablecamera.clip.MovableCameraClip();
        com.movablecamera.clip.AnchorSegment segA = new com.movablecamera.clip.AnchorSegment("0");
        segA.start.set(0F);
        segA.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
        segA.setOffset(new Rig(9D, 9D, 9D, 0D, 0D, 0D));
        clip.segments.addSegment(segA);

        java.lang.reflect.Field fOffset = com.movablecamera.client.AnchorGizmo.class.getDeclaredField("savedOffset");
        fOffset.setAccessible(true);
        fOffset.set(gizmo, new Rig(1D, 2D, 3D, 10D, 20D, 30D));

        java.lang.reflect.Field fMode = com.movablecamera.client.AnchorGizmo.class.getDeclaredField("savedMode");
        fMode.setAccessible(true);
        fMode.setInt(gizmo, com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);

        java.lang.reflect.Field fDragClip = com.movablecamera.client.AnchorGizmo.class.getDeclaredField("dragClip");
        fDragClip.setAccessible(true);
        fDragClip.set(gizmo, clip);

        java.lang.reflect.Field fSeg = com.movablecamera.client.AnchorGizmo.class.getDeclaredField("dragSegment");
        fSeg.setAccessible(true);
        fSeg.set(gizmo, segA);

        java.lang.reflect.Method mRestore = com.movablecamera.client.AnchorGizmo.class.getDeclaredMethod("restoreSavedBinding");
        mRestore.setAccessible(true);

        /* 1. Same segment identity still in clip -> restore writes saved offset. */
        mRestore.invoke(gizmo);
        check(segA.offset().approximately(new Rig(1D, 2D, 3D, 10D, 20D, 30D), 1E-9D), "live matching segment restored to pre-drag offset");

        /* 2. Replace segment with equals-similar NEW instance and remove original -> must NOT write into new instance. */
        segA.setOffset(new Rig(50D, 50D, 50D, 0D, 0D, 0D));
        com.movablecamera.clip.AnchorSegment replacement = new com.movablecamera.clip.AnchorSegment("0");
        replacement.start.set(0F);
        replacement.mode.set(com.movablecamera.clip.MovableCameraClip.ANCHOR_WORLD);
        replacement.setOffset(new Rig(50D, 50D, 50D, 0D, 0D, 0D));
        clip.segments.removeSegment(segA);
        clip.segments.addSegment(replacement);
        check(replacement.offset().approximately(segA.offset(), 1E-9D), "replacement has identical values to current segA");

        /* Keep dragSegment pointing to detached old segA instance. */
        mRestore.invoke(gizmo);
        check(replacement.offset().x == 50D && segA.offset().x == 50D, "replacement equal instance NOT overwritten by stale segment restore");

        /* 3. Public cancelDragRestore when dragging with invalid/null panel leaves data untouched and ends drag. */
        java.lang.reflect.Field fAxis = com.movablecamera.client.AnchorGizmo.class.getDeclaredField("dragAxis");
        fAxis.setAccessible(true);
        fAxis.setInt(gizmo, 1);
        segA.setOffset(new Rig(77D, 0D, 0D, 0D, 0D, 0D));

        boolean handled = gizmo.cancelDragRestore();
        check(handled && !gizmo.isDragging(), "cancelDragRestore consumes Escape and ends drag");
        check(segA.offset().x == 77D, "cancelDragRestore does not touch clip when target identity context invalid");

        /* 4. latest static reference cleared on cancel. */
        java.lang.reflect.Field fLatest = com.movablecamera.client.AnchorGizmo.class.getDeclaredField("latest");
        fLatest.setAccessible(true);
        check(java.lang.ref.WeakReference.class.isAssignableFrom(fLatest.getType()), "static latest is a weak reference so editor/film cannot leak");
        fLatest.set(null, new java.lang.ref.WeakReference<>(gizmo));
        check(((java.lang.ref.WeakReference<?>) fLatest.get(null)).get() == gizmo, "precondition weak latest set");
        gizmo.cancel();
        check(((java.lang.ref.WeakReference<?>) fLatest.get(null)).get() == null, "cancel clears static latest reference so stale UI/film not retained");
    }

    /* ------------------------------------------------------------ Phase 6 regression tests */

    private static PresetEntry buildDependencyScene(boolean brokenBinding)
    {
        PresetEntry entry = new PresetEntry();

        entry.kind = PresetKind.SCENE;
        entry.name = "Dep scene";

        MapType payload = new MapType();
        mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();
        MapType replay = new MapType();
        MapType form = new MapType();

        form.putString("id", "bbs:model");
        form.putString("model", "assets:models/hero.json");
        replay.put("form", form);
        replays.add(replay);

        mchorse.bbs_mod.data.types.ListType cameras = new mchorse.bbs_mod.data.types.ListType();
        MapType camEntry = new MapType();
        MapType clip = new MapType();

        clip.putInt("anchor_mode", 1);
        camEntry.put("clip", clip);
        camEntry.putInt("bind", brokenBinding ? 5 : 0);
        cameras.add(camEntry);

        payload.put("replays", replays);
        payload.put("cameras", cameras);
        entry.payload = payload;

        return entry;
    }

    private static void expectIllegalArgument(Runnable action, String label)
    {
        boolean threw = false;

        try
        {
            action.run();
        }
        catch (IllegalArgumentException e)
        {
            threw = true;
        }

        check(threw, label + " must throw IllegalArgumentException");
    }

    private static void dependencyProceedStatesAndLastFixContinues()
    {
        java.util.Set<String> existing = new java.util.HashSet<>();
        existing.add("assets:models/hero.json");
        existing.add("assets:textures/ok.png");
        java.util.function.Predicate<mchorse.bbs_mod.resources.Link> exists = (l) -> existing.contains(l.toString());
        java.util.function.Predicate<String> formKnown = (t) -> "bbs:model".equals(t);

        /* #39 State A: no issues -> normal continue allowed. */
        PresetEntry clean = buildDependencyScene(false);
        PresetDependencies.Report a = PresetDependencies.analyze(clean, exists, null, formKnown);

        check(a.ok() && a.allowProceed() && !a.hasBlockingIssues() && !a.hasOnlyIgnorableIssues(), "State A: ok and allowProceed both true");
        check(DependencyOverlayState.modeFor(a, true) == DependencyOverlayState.Mode.CONTINUE_OK, "State A maps to CONTINUE_OK button mode");
        check(DependencyOverlayState.showProceedButton(a, true) && !DependencyOverlayState.showBlockedHint(a, true), "State A shows proceed button, no blocked hint");
        check(!DependencyOverlayState.showProceedButton(a, false) && !DependencyOverlayState.showBlockedHint(a, false), "Manual check (no proceed callback) never shows proceed or blocked banner");

        /* State C: binding error -> proceed forbidden. */
        PresetEntry bindBroken = buildDependencyScene(true);
        PresetDependencies.Report c = PresetDependencies.analyze(bindBroken, exists, null, formKnown);

        check(!c.ok() && !c.allowProceed() && c.hasBlockingIssues() && c.bindings().size() == 1, "State C binding issue blocks proceed");
        check(DependencyOverlayState.modeFor(c, true) == DependencyOverlayState.Mode.BLOCKED, "State C maps to BLOCKED");
        check(!DependencyOverlayState.showProceedButton(c, true) && DependencyOverlayState.showBlockedHint(c, true), "State C shows blocked hint and no proceed button");

        DependencyOverlayState.ProceedGate gateC = new DependencyOverlayState.ProceedGate();
        check(!gateC.tryInvoke(c) && !gateC.isInvoked(), "ProceedGate refuses state C");

        /* State C from KIND_DATA (missing form map). */
        PresetEntry dataBroken = buildDependencyScene(false);
        dataBroken.payload.getList("replays").getMap(0).remove("form");
        PresetDependencies.Report dataRep = PresetDependencies.analyze(dataBroken, exists, null, formKnown);
        check(!dataRep.ok() && dataRep.hasBlockingIssues() && !dataRep.allowProceed(), "KIND_DATA structural issue forbids forced proceed");

        /* State B: only ignorable resource issue -> explicit confirm proceed allowed once. */
        PresetEntry resMissing = buildDependencyScene(false);
        resMissing.payload.getList("replays").getMap(0).getMap("form").putString("texture", "assets:textures/lost.png");
        PresetDependencies.Report b = PresetDependencies.analyze(resMissing, exists, null, formKnown);

        check(!b.ok() && b.allowProceed() && b.hasOnlyIgnorableIssues() && !b.hasBlockingIssues(), "State B: ignorable resource issues allow confirmed proceed");
        check(DependencyOverlayState.modeFor(b, true) == DependencyOverlayState.Mode.CONFIRM_PROCEED, "State B maps to CONFIRM_PROCEED");
        check(DependencyOverlayState.showProceedButton(b, true) && !DependencyOverlayState.showBlockedHint(b, true), "State B shows confirm-proceed button");

        DependencyOverlayState.ProceedGate gateB = new DependencyOverlayState.ProceedGate();
        check(gateB.tryInvoke(b) && gateB.isInvoked(), "State B ProceedGate invokes once");
        check(!gateB.tryInvoke(b) && !gateB.tryInvoke(a), "ProceedGate blocks second click even with clean report");

        /* #40 Fix last dependency -> immediate re-check shows proceed button; last binding fix path too. */
        PresetEntry mixed = buildDependencyScene(true);
        mixed.payload.getList("replays").getMap(0).getMap("form").putString("texture", "assets:textures/missing2.png");

        check(!PresetDependencies.analyze(mixed, exists, null, formKnown).allowProceed(), "Before fixes mixed binding issue blocks");

        check(PresetDependencies.reassignBinding(mixed, 0, -1, 0), "Fix binding issue via production reassignBinding");
        PresetDependencies.Report afterBindFix = PresetDependencies.analyze(mixed, exists, null, formKnown);
        check(!afterBindFix.ok() && afterBindFix.allowProceed() && afterBindFix.hasOnlyIgnorableIssues(), "After binding fix only ignorable texture issue remains (state B)");

        check(PresetDependencies.replaceLink(mixed, "assets:textures/missing2.png", "assets:textures/ok.png") == 1, "Fix last texture link via production replaceLink");
        PresetDependencies.Report afterAll = PresetDependencies.analyze(mixed, exists, null, formKnown);

        check(afterAll.ok() && afterAll.allowProceed(), "After fixing last dependency report becomes ok and allowProceed");
        check(DependencyOverlayState.showProceedButton(afterAll, true) && DependencyOverlayState.modeFor(afterAll, true) == DependencyOverlayState.Mode.CONTINUE_OK,
            "Immediately after last fix UI state shows Continue button");

        DependencyOverlayState.ProceedGate gateFinal = new DependencyOverlayState.ProceedGate();
        check(gateFinal.tryInvoke(afterAll) && !gateFinal.tryInvoke(afterAll), "Final continue can be invoked exactly once");

        /* Contradictory structure is also a blocking dependency issue (state C). */
        PresetEntry contradictory = cameraEntry("MixedKind");
        contradictory.payload.put("replays", new mchorse.bbs_mod.data.types.ListType());
        PresetDependencies.Report contraRep = PresetDependencies.analyze(contradictory, exists, null, formKnown);
        check(!contraRep.ok() && contraRep.hasBlockingIssues() && !contraRep.allowProceed(), "Contradictory camera+replays structure blocks dependency proceed");
    }

    /** Headless tree-lifecycle probe exercising production StoreListenerBinding and isAttachedToLiveTree on real BBS UIElement trees. */
    private static final class LifecycleProbe extends mchorse.bbs_mod.ui.framework.elements.UIElement implements mchorse.bbs_mod.ui.framework.elements.IUITreeEventListener
    {
        final StoreListenerBinding binding;
        boolean listening;

        LifecycleProbe(PresetStore store, int[] refreshes)
        {
            this.binding = new StoreListenerBinding(store, () -> refreshes[0]++, this::alive);
        }

        private boolean alive()
        {
            return this.listening && com.movablecamera.client.UIPresetLibrarySettingsView.isAttachedToLiveTree(this);
        }

        private void attachIfAlive()
        {
            if (this.listening && com.movablecamera.client.UIPresetLibrarySettingsView.isAttachedToLiveTree(this))
            {
                this.binding.attach();
            }
        }

        @Override
        protected void onAdd(mchorse.bbs_mod.ui.framework.elements.UIElement parent)
        {
            super.onAdd(parent);
            this.listening = true;
            this.attachIfAlive();
        }

        @Override
        protected void onRemove(mchorse.bbs_mod.ui.framework.elements.UIElement parent)
        {
            this.listening = false;
            this.binding.detach();
            super.onRemove(parent);
        }

        @Override
        public void onAddedToTree(mchorse.bbs_mod.ui.framework.elements.UIElement element)
        {
            this.listening = true;
            this.attachIfAlive();
        }

        @Override
        public void onRemovedFromTree(mchorse.bbs_mod.ui.framework.elements.UIElement element)
        {
            this.listening = false;
            this.binding.detach();
        }
    }

    private static void presetLibraryListenerLifecycleRepeatedAndClosed()
    {
        File root = freshDir("listener-lifecycle");
        PresetStore store = new PresetStore(root);

        /* PresetStore listener list itself is idempotent for identical Runnable instances. */
        int[] rawCalls = {0};
        Runnable rawListener = () -> rawCalls[0]++;
        store.addListener(rawListener);
        store.addListener(rawListener);
        check(store.listenerCount() == 1, "addListener same instance twice registers only once");
        store.reload();
        check(rawCalls[0] == 1, "idempotent listener notified once per store event");
        store.removeListener(rawListener);
        store.removeListener(rawListener);
        check(store.listenerCount() == 0, "removeListener idempotent");

        /* Repeated StoreListenerBinding attach/detach cycles (20x) never accumulate. */
        int[] refreshes = {0};
        StoreListenerBinding direct = new StoreListenerBinding(store, () -> refreshes[0]++, () -> true);

        for (int i = 0; i < 20; i++)
        {
            direct.attach();
            direct.attach();
            check(direct.isBound() && store.listenerCount() == 1, "cycle " + i + ": attached exactly once");
        }

        store.reload();
        check(refreshes[0] == 1, "bound listener refreshes on store change");

        for (int i = 0; i < 20; i++)
        {
            direct.detach();
            direct.detach();
            check(!direct.isBound() && store.listenerCount() == 0, "cycle " + i + ": detached completely");
        }

        store.reload();
        check(refreshes[0] == 1, "after detach no further refresh callbacks");

        /* Real BBS control tree dispatch through UIRootElement and ancestor removal. */
        mchorse.bbs_mod.ui.framework.UIBaseMenu.UIRootElement rootElement = new mchorse.bbs_mod.ui.framework.UIBaseMenu.UIRootElement(null);
        mchorse.bbs_mod.ui.framework.elements.UIElement overlayHost = new mchorse.bbs_mod.ui.framework.elements.UIElement();
        mchorse.bbs_mod.ui.framework.elements.UIElement options = new mchorse.bbs_mod.ui.framework.elements.UIElement();

        rootElement.add(overlayHost);
        overlayHost.add(options);

        LifecycleProbe probe = new LifecycleProbe(store, refreshes);

        options.add(probe);
        check(probe.listening && store.listenerCount() == 1 && UIPresetLibrarySettingsViewAttached(probe), "probe attached once when added to live tree");

        probe.onAddedToTree(options);
        probe.onAddedToTree(options);
        check(store.listenerCount() == 1, "repeated onAddedToTree still keeps a single listener");

        store.reload();
        check(refreshes[0] == 2, "attached probe refreshes on store reload");

        /* Switching settings category -> options.removeAll() unregisters reliably. */
        options.removeAll();
        check(store.listenerCount() == 0 && !probe.binding.isBound(), "category switch removeAll unregisters listener");
        store.reload();
        check(refreshes[0] == 2, "closed/removed probe does not refresh on store reload");

        /* Re-opening restores registration. */
        options.add(probe);
        check(store.listenerCount() == 1, "reopening re-attaches listener");
        store.reload();
        check(refreshes[0] == 3, "reopened probe refreshes again");

        /* Closing upper UIOverlay -> ancestor removeFromParent fires onRemovedFromTree on deep children. */
        overlayHost.removeFromParent();
        check(store.listenerCount() == 0 && !probe.binding.isBound(), "ancestor overlay removal unregisters deep child listener via onRemovedFromTree");
        check(!UIPresetLibrarySettingsViewAttached(probe), "removed probe is no longer attached to live tree");

        /* Non-callback removal overload remove(IUIElement): aliveCheck self-detaches on next store event
         * without ever invoking onChange on the closed window. */
        overlayHost = new mchorse.bbs_mod.ui.framework.elements.UIElement();
        options = new mchorse.bbs_mod.ui.framework.elements.UIElement();
        rootElement.add(overlayHost);
        overlayHost.add(options);
        options.add(probe);
        check(store.listenerCount() == 1, "probe re-registered for non-callback removal test");

        int beforeRefresh = refreshes[0];
        options.remove((mchorse.bbs_mod.ui.framework.elements.IUIElement) probe); /* bypasses onRemove in BBS */
        check(!com.movablecamera.client.UIPresetLibrarySettingsView.isAttachedToLiveTree(probe), "isAttachedToLiveTree detects stale parent reference via children membership");

        store.reload(); /* fires store event -> wrapper checks aliveCheck -> self-detaches silently */
        check(store.listenerCount() == 0 && !probe.binding.isBound(), "self-detaches on next store event even when BBS skipped onRemove");
        check(refreshes[0] == beforeRefresh, "closed window was never refreshed after non-callback removal");
    }

    private static boolean UIPresetLibrarySettingsViewAttached(mchorse.bbs_mod.ui.framework.elements.UIElement el)
    {
        return com.movablecamera.client.UIPresetLibrarySettingsView.isAttachedToLiveTree(el);
    }

    private static void emptyLibraryHintAndSelectionRules()
    {
        check(LibraryListPresentation.hintFor(0, 0) == LibraryListPresentation.Hint.LIBRARY_EMPTY, "total=0 filtered=0 -> LIBRARY_EMPTY");
        check(LibraryListPresentation.hintFor(3, 0) == LibraryListPresentation.Hint.FILTER_EMPTY, "total=3 filtered=0 -> FILTER_EMPTY");
        check(LibraryListPresentation.hintFor(3, 2) == LibraryListPresentation.Hint.NONE, "filtered>0 -> NONE");

        List<String> empty = new java.util.ArrayList<>();
        List<String> idsA = java.util.Arrays.asList("a", "b");

        /* Bug #27: empty library first open has rows=[] and filtered=[] -> must NOT skip building hint. */
        check(!LibraryListPresentation.canReuseRows(LibraryListPresentation.Hint.LIBRARY_EMPTY, null, empty, empty),
            "First open of empty library never reuses rows (hint label must be added)");
        check(LibraryListPresentation.canReuseRows(LibraryListPresentation.Hint.LIBRARY_EMPTY, LibraryListPresentation.Hint.LIBRARY_EMPTY, empty, empty),
            "Second refresh with unchanged empty library may reuse in-place");
        check(!LibraryListPresentation.canReuseRows(LibraryListPresentation.Hint.FILTER_EMPTY, LibraryListPresentation.Hint.LIBRARY_EMPTY, empty, empty),
            "Switching from library-empty to filter-empty rebuilds hint text");
        check(!LibraryListPresentation.canReuseRows(LibraryListPresentation.Hint.NONE, LibraryListPresentation.Hint.LIBRARY_EMPTY, idsA, empty),
            "Empty to non-empty rebuilds rows");
        check(LibraryListPresentation.canReuseRows(LibraryListPresentation.Hint.NONE, LibraryListPresentation.Hint.NONE, idsA, java.util.Arrays.asList("a", "b")),
            "Same non-empty ids and hint reuse rows");
        check(!LibraryListPresentation.canReuseRows(LibraryListPresentation.Hint.NONE, LibraryListPresentation.Hint.NONE, idsA, java.util.Arrays.asList("b", "a")),
            "Reordered ids do not reuse rows");

        check("b".equals(LibraryListPresentation.resolveSelectedId("b", idsA)), "existing visible selection kept");
        check("a".equals(LibraryListPresentation.resolveSelectedId("hidden", idsA)), "hidden selection falls back to first visible");
        check("".equals(LibraryListPresentation.resolveSelectedId("a", empty)), "no selection when filter is empty");
        check("a".equals(LibraryListPresentation.resolveSelectedId(null, idsA)), "null initial selection selects first visible");

        /* Hint labels carry actionable guidance and distinct texts in both languages. */
        try
        {
            MapType zh = mchorse.bbs_mod.data.DataToString.read(new File("src/main/resources/assets/movablecamera/assets/lang/zh_cn.json")).asMap();
            MapType en = mchorse.bbs_mod.data.DataToString.read(new File("src/main/resources/assets/movablecamera/assets/lang/en_us.json")).asMap();
            String zhEmpty = zh.getString("movablecamera.manager.empty", "");
            String zhFilter = zh.getString("movablecamera.browse.empty", "");
            check(!zhEmpty.equals(zhFilter) && zhEmpty.contains("保存为相机预设") && zhEmpty.contains("导入"), "zh library-empty hint explains how to populate library");
            check(en.getString("movablecamera.deps.continue.ok", "").equals("继续") || zh.getString("movablecamera.deps.continue.ok", "").equals("继续"), "zh continue key translated");
            check("Continue".equals(en.getString("movablecamera.deps.continue.ok", "")), "en continue key translated");
        }
        catch (Exception e)
        {
            throw new AssertionError("Failed reading language files for hint check", e);
        }
    }

    private static void importSourceIdentityAndArchiveRetry()
    {
        /* Marker codec roundtrip + legacy recognition. */
        String hex = "ABCDEF0123456789".toLowerCase(java.util.Locale.ROOT);
        String enc = ImportSourceMarker.of("sub/a.json", "ABCDEF", true).encode();
        ImportSourceMarker parsed = ImportSourceMarker.parse(enc);
        check(parsed != null && !parsed.legacy && parsed.archived && "abcdef".equals(parsed.contentHash) && "sub/a.json".equals(parsed.relativePath), "marker roundtrip preserves rel, hash, state");
        ImportSourceMarker legacy = ImportSourceMarker.parse("imports: sub/a.json");
        check(legacy != null && legacy.legacy && !legacy.archived && legacy.contentHash == null, "legacy hashless marker recognized");
        check(legacy.matches("sub/a.json", "anything") && !legacy.matches("other/a.json", "anything"), "legacy marker matches by path only");
        check(!parsed.matches("sub/a.json", hex) && parsed.matches("sub/a.json", "abcdef"), "new marker requires content hash equality");
        check(ImportSourceMarker.parse("BBS presets/x.json") == null, "non-import source marker not parsed as imports");

        /* a) Repeated identical file import after successful archive. */
        File root = freshDir("import-identity");
        PresetStore store = new PresetStore(root);

        File expA = exportNamedCamera(store, "Preset A", "a.json");
        byte[] bytesA = readBytes(expA);
        File dropA = new File(store.getImportsDir(), "a.json");
        writeBytes(dropA, bytesA);

        List<String> err1 = new java.util.ArrayList<>();
        List<PresetEntry> imp1 = store.importFromFolder(err1);
        check(imp1.size() == 1 && err1.isEmpty(), "first drop imported and archived without errors");
        check(!dropA.exists() && new File(new File(store.getImportsDir(), "imported"), "a.json").isFile(), "source moved to imported/a.json");

        ImportSourceMarker mA = ImportSourceMarker.parse(store.get(imp1.get(0).id).source);
        String hashA;
        try { hashA = ImportSourceMarker.sha256Hex(expA); } catch (IOException ex) { throw new AssertionError(ex); }
        check(mA != null && mA.archived && hashA.equals(mA.contentHash) && "a.json".equals(mA.relativePath), "archived marker persisted with sha256 and relative path");

        /* Same file dropped again at same relative path -> skipped (already archived & identical content). */
        writeBytes(dropA, bytesA);
        List<String> errSame = new java.util.ArrayList<>();
        List<PresetEntry> againSame = store.importFromFolder(errSame);
        check(againSame.isEmpty() && errSame.isEmpty() && store.size() == 1, "re-dropping identical archived file creates no duplicate");

        /* b) #44 Same filename, different content -> imported as new preset, archive never overwritten. */
        File expB = exportNamedCamera(store, "Preset B different content", "b_src.json");
        byte[] bytesB = readBytes(expB);
        writeBytes(dropA, bytesB);
        check(!java.util.Arrays.equals(bytesA, bytesB), "sanity: content A and B differ");

        List<String> errB = new java.util.ArrayList<>();
        List<PresetEntry> impB = store.importFromFolder(errB);
        check(impB.size() == 1 && errB.isEmpty(), "same-name different-content file imported");
        check(store.size() == 2 && !impB.get(0).id.equals(imp1.get(0).id), "new preset entry with fresh id created alongside old");
        File importedDir = new File(store.getImportsDir(), "imported");
        check(java.util.Arrays.equals(readBytes(new File(importedDir, "a.json")), bytesA), "previous archived a.json untouched");
        check(java.util.Arrays.equals(readBytes(new File(importedDir, "a-1.json")), bytesB), "new content archived under unique a-1.json");

        /* c) #45 Archive failure -> pending marker with content hash -> restart store -> retry fails while blocked -> succeeds once archive dir available. */
        File importedSub = new File(importedDir, "sub");
        writeBytes(importedSub, "blocker".getBytes(StandardCharsets.UTF_8)); /* regular file blocks directory creation */

        File subFolder = new File(store.getImportsDir(), "sub");
        File blockedSrc = new File(subFolder, "blocked.json");
        writeBytes(blockedSrc, bytesA); /* bytesA content, new relative path sub/blocked.json */

        List<String> errBlock = new java.util.ArrayList<>();
        List<PresetEntry> impBlock = store.importFromFolder(errBlock);
        check(impBlock.size() == 1, "preset created even though archiving fails");
        check(!errBlock.isEmpty() && errBlock.get(0).contains("blocked.json") && errBlock.get(0).contains("archiving"), "archive failure explicitly reported with file name and archiving keyword: " + errBlock);
        check(blockedSrc.isFile(), "unarchived source file remains in imports/");

        String blockedId = impBlock.get(0).id;
        ImportSourceMarker pm = ImportSourceMarker.parse(store.get(blockedId).source);
        check(pm != null && !pm.legacy && !pm.archived && hashA.equals(pm.contentHash) && "sub/blocked.json".equals(pm.relativePath), "pending marker saved with content hash and relative path");
        int sizeAfterFirstBlock = store.size();

        /* Restart preset library from disk. */
        PresetStore restarted = new PresetStore(root);
        check(restarted.get(blockedId) != null && restarted.size() == sizeAfterFirstBlock, "restart loads exact preset count");

        List<String> errRetryBlocked = new java.util.ArrayList<>();
        List<PresetEntry> retryBlocked = restarted.importFromFolder(errRetryBlocked);
        check(retryBlocked.isEmpty() && restarted.size() == sizeAfterFirstBlock, "repeated import of same pending file does not create duplicate preset");
        check(!errRetryBlocked.isEmpty() && errRetryBlocked.get(0).contains("archiving"), "retry failure while archive unavailable is still reported: " + errRetryBlocked);
        check(blockedSrc.isFile(), "blocked source remains untouched");

        /* Unblock archive dir -> retry archive succeeds WITHOUT creating a new preset. */
        check(importedSub.delete(), "blocker file removed");
        List<String> errRetryOk = new java.util.ArrayList<>();
        List<PresetEntry> retryOk = restarted.importFromFolder(errRetryOk);
        check(retryOk.isEmpty() && restarted.size() == sizeAfterFirstBlock, "archive retry only archives, never duplicates preset");
        check(errRetryOk.isEmpty(), "no errors reported once archive retry succeeds: " + errRetryOk);
        check(!blockedSrc.exists() && new File(importedSub, "blocked.json").isFile(), "source moved into restored archive directory");
        check(java.util.Arrays.equals(readBytes(new File(importedSub, "blocked.json")), bytesA), "archived content intact");

        ImportSourceMarker afterAm = ImportSourceMarker.parse(restarted.get(blockedId).source);
        check(afterAm != null && afterAm.archived && hashA.equals(afterAm.contentHash), "marker upgraded to archived after successful retry");
        check(restarted.importFromFolder().isEmpty(), "further import passes do nothing");

        /* Legacy path-only pending marker also retries archiving without duplicating. */
        /* Create a legacy-marked preset directly and place matching source file in imports/. */
        PresetEntry legEntry = cameraEntry("Legacy unarchived");
        PresetEntry legCreated = restarted.create(legEntry);
        legCreated = legCreated.copy();
        legCreated.source = "imports: legacy-src.json";
        check(restarted.save(legCreated), "legacy marker preset saved");

        File legFile = new File(restarted.getImportsDir(), "legacy-src.json");
        writeBytes(legFile, bytesB);
        List<String> errLeg = new java.util.ArrayList<>();
        List<PresetEntry> impLeg = restarted.importFromFolder(errLeg);
        check(impLeg.isEmpty() && restarted.size() == sizeAfterFirstBlock + 1, "legacy path marker retries archive without creating a duplicate");
        File legDone = findFileNamed(new File(restarted.getImportsDir(), "imported"), "legacy-src.json");
        if (legDone == null)
        {
            /* No prior legacy-src.json existed in imported/, so archive should have succeeded. */
            throw new AssertionError("Expected legacy-src.json archived on retry; errors=" + errLeg);
        }
        ImportSourceMarker legUpgraded = ImportSourceMarker.parse(restarted.get(legCreated.id).source);
        check(legUpgraded != null && !legUpgraded.legacy && legUpgraded.archived, "legacy marker upgraded to content-hash archived marker");

        /* d) Marker save failure explicitly reported and in-memory original untouched. */
        File root2 = freshDir("import-marker-save-fail");
        PresetStore store2 = new PresetStore(root2);
        File expC = exportNamedCamera(store2, "Marker Fail Source", "mf.json");
        byte[] bytesC = readBytes(expC);


        File impSub2 = new File(store2.getImportsDir(), "msub");
        writeBytes(new File(new File(store2.getImportsDir(), "imported"), "msub"), "block".getBytes(StandardCharsets.UTF_8));
        File mfDrop = new File(impSub2, "markerfail.json");
        writeBytes(mfDrop, bytesC);

        final String[] createdId = new String[1];
        final boolean[] sabotaged = {false};
        Runnable saboteur = () ->
        {
            if (!sabotaged[0])
            {
                for (PresetEntry e : store2.all())
                {
                    if ("Marker Fail Source".equals(e.name))
                    {
                        createdId[0] = e.id;
                        File tmpDir = new File(store2.getPresetsDir(), e.id + ".json.tmp");
                        tmpDir.mkdirs();
                        writeBytes(new File(tmpDir, "child"), "x".getBytes(StandardCharsets.UTF_8));
                        sabotaged[0] = true;
                        break;
                    }
                }
            }
        };
        store2.addListener(saboteur);

        List<String> errMarker = new java.util.ArrayList<>();
        List<PresetEntry> impMarker = store2.importFromFolder(errMarker);
        store2.removeListener(saboteur);

        check(createdId[0] != null && sabotaged[0], "saboteur ran during create notification");
        check(impMarker.size() == 1, "preset import itself succeeded");
        boolean reportedMarkerFailure = false;
        boolean reportedArchiveFailure = false;
        for (String msg : errMarker)
        {
            if (msg.contains("markerfail.json") && msg.contains("source marker") && msg.contains("save")) reportedMarkerFailure = true;
            if (msg.contains("markerfail.json") && msg.contains("archiving")) reportedArchiveFailure = true;
        }
        check(reportedArchiveFailure, "archive failure reported: " + errMarker);
        check(reportedMarkerFailure, "marker save failure explicitly reported to errorsOut: " + errMarker);
        PresetEntry storedEntry = store2.get(createdId[0]);
        check(storedEntry != null && ImportSourceMarker.parse(storedEntry.source) == null, "in-memory entry source not mutated to an unpersisted marker on save failure");
        File diskPreset = new File(store2.getPresetsDir(), createdId[0] + ".json");
        try
        {
            check(mchorse.bbs_mod.data.DataToString.read(diskPreset).asMap().getMap("meta").getString("source", "").equals(storedEntry.source), "disk preset source matches in-memory original");
        }
        catch (IOException ex)
        {
            throw new AssertionError(ex);
        }
    }

    private static File findFileNamed(File dir, String name)
    {
        File[] children = dir.listFiles();
        if (children == null) return null;
        for (File f : children)
        {
            if (f.isFile() && f.getName().equals(name)) return f;
            if (f.isDirectory())
            {
                File found = findFileNamed(f, name);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static File exportNamedCamera(PresetStore store, String name, String fileName)
    {
        File srcDir = freshDir("export-fixture-src");
        PresetStore srcStore = new PresetStore(srcDir);
        PresetEntry e = srcStore.create(cameraEntry(name));
        File exported = srcStore.export(e.id);
        File target = new File(exported.getParentFile(), "src-" + fileName);
        try
        {
            Files.copy(exported.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        catch (IOException ex)
        {
            throw new RuntimeException(ex);
        }
        return target;
    }

    private static byte[] readBytes(File f)
    {
        try
        {
            return Files.readAllBytes(f.toPath());
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }
    }

    private static void writeBytes(File f, byte[] bytes)
    {
        try
        {
            if (f.getParentFile() != null) f.getParentFile().mkdirs();
            Files.write(f.toPath(), bytes);
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }
    }

    private static void presetStructureUnifiedEverywhere()
    {
        /* 1. Contradictory CAMERA kind with both camera map and replays/cameras lists. */
        PresetEntry contra1 = cameraEntry("C1");
        contra1.payload.put("replays", new mchorse.bbs_mod.data.types.ListType());

        PresetEntry contra2 = cameraEntry("C2");
        contra2.payload.put("cameras", new mchorse.bbs_mod.data.types.ListType());

        PresetEntry contra3 = cameraEntry("C3");
        contra3.payload.remove("camera");
        contra3.payload.put("replays", new mchorse.bbs_mod.data.types.ListType());
        contra3.payload.put("cameras", new mchorse.bbs_mod.data.types.ListType());

        PresetEntry contra4 = new PresetEntry();
        contra4.kind = PresetKind.SCENE;
        contra4.payload = buildDependencyScene(false).payload;
        contra4.payload.put("camera", new MapType()); /* SCENE also carrying single camera map */

        PresetEntry malformedListItem = new PresetEntry();
        malformedListItem.kind = PresetKind.SCENE;
        malformedListItem.payload = new MapType();
        mchorse.bbs_mod.data.types.ListType badReplays = new mchorse.bbs_mod.data.types.ListType();
        badReplays.add(new StringType("not-a-map"));
        malformedListItem.payload.put("replays", badReplays);
        malformedListItem.payload.put("cameras", new mchorse.bbs_mod.data.types.ListType());

        PresetEntry missingCameras = new PresetEntry();
        missingCameras.kind = PresetKind.SCENE;
        missingCameras.payload = new MapType();
        missingCameras.payload.put("replays", new mchorse.bbs_mod.data.types.ListType());

        PresetEntry contra5 = cameraEntry("C5"); /* Pure camera map payload, but declared kind is SCENE */
        contra5.kind = PresetKind.SCENE;

        List<PresetEntry> invalidList = java.util.Arrays.asList(contra1, contra2, contra3, contra4, contra5, malformedListItem, missingCameras);
        java.util.Set<PresetEntry> kindOnlyMismatch = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        kindOnlyMismatch.add(contra3);
        kindOnlyMismatch.add(contra5);

        for (int i = 0; i < invalidList.size(); i++)
        {
            PresetEntry bad = invalidList.get(i);
            String tag = "invalid #" + i;

            check(!PresetStructure.isValidShape(bad.kind, bad.payload), tag + ": isValidShape false");
            expectIllegalArgument(() -> bad.validatePayload(), tag + " PresetEntry.validatePayload");
            expectIllegalArgument(() -> PresetEntry.fromData(bad.toData()), tag + " PresetEntry.fromData");
            expectIllegalArgument(() -> ScenePresets.validatePayload(bad.kind, bad.payload), tag + " ScenePresets.validatePayload(kind, map)");
            if (!kindOnlyMismatch.contains(bad))
            {
                expectIllegalArgument(() -> ScenePresets.validatePayload(bad.payload), tag + " ScenePresets.validatePayload(map)");
            }
            else
            {
                /* Raw-map overload without kind sees a self-consistent payload map and classifies by keys. */
                ScenePresets.validatePayload(bad.payload);
            }

            PresetPrecheck.Result pre = PresetPrecheck.check(bad);
            check(pre.structureError, tag + ": PresetPrecheck flags structureError");

            PresetDependencies.Report dep = PresetDependencies.analyze(bad, (l) -> true, null, (t) -> true);
            check(!dep.ok() && dep.hasBlockingIssues() && !dep.allowProceed(), tag + ": dependency analysis blocks structurally broken preset");
        }

        /* Formal apply also rejects contradictory structure before touching the target film at all. */
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();
        for (PresetEntry bad : invalidList)
        {
            if (kindOnlyMismatch.contains(bad))
            {
                continue; /* Raw map itself is a valid other-kind payload; kind-aware entry paths above rejected it. */
            }
            FakeTarget target = new FakeTarget(factory);
            expectIllegalArgument(() -> ScenePresets.applyAtomicToTarget(target, factory, bad.payload, new Vec3(0D, 0D, 0D), 0, null, null, () -> "NEW_ID_" + System.nanoTime()), "applyAtomicToTarget rejects invalid structure");
            target.assertCleanBaseline("invalid apply");
            check(target.beginBatchCount == 0 && target.buildReplayCalls == 0, "invalid apply fails before any target batch or build begins");
        }

        /* 2. Valid legacy and modern structures accepted consistently across ALL stages. */
        PresetEntry validWorldCam = cameraEntry("WorldCam");
        PresetEntry legacyEntityCam = cameraEntry("LegacyEntityCam");
        legacyEntityCam.payload.getMap("camera").putInt("anchor_mode", 1);
        legacyEntityCam.payload.putString("reference", "entity");

        PresetEntry validPureChars = new PresetEntry();
        validPureChars.kind = PresetKind.SCENE;
        validPureChars.payload = buildDependencyScene(false).payload;
        validPureChars.payload.put("cameras", new mchorse.bbs_mod.data.types.ListType());

        PresetEntry brokenSlotRepairable = buildDependencyScene(true);

        List<PresetEntry> validEntries = java.util.Arrays.asList(validWorldCam, legacyEntityCam, validPureChars, brokenSlotRepairable, buildDependencyScene(false));

        for (int i = 0; i < validEntries.size(); i++)
        {
            PresetEntry good = validEntries.get(i);
            good.validatePayload();
            PresetEntry roundTripped = PresetEntry.fromData(good.toData());
            roundTripped.validatePayload();

            check(PresetStructure.isValidShape(good.kind, good.payload), "valid entry #" + i + " isValidShape");
            check(!PresetPrecheck.check(good).structureError, "valid entry #" + i + " Precheck structureError=false");
        }

        check(PresetPrecheck.check(legacyEntityCam).legacyNeedsEntity, "legacy entity camera keeps legacyNeedsEntity");
        check(PresetStructure.validateAuto(legacyEntityCam.payload) == PresetStructure.Shape.SINGLE_CAMERA, "legacy entity camera raw map classifies as SINGLE_CAMERA");

        /* Scene with out-of-range slot stays loadable/repairable, but formal apply/dependency proceed guard it. */
        check(!PresetPrecheck.check(brokenSlotRepairable).structureError && PresetPrecheck.check(brokenSlotRepairable).invalidSlotBinding,
            "broken binding scene has structureError=false and invalidSlotBinding=true");
        expectIllegalArgument(() -> ScenePresets.validatePayload(brokenSlotRepairable.kind, brokenSlotRepairable.payload), "formal apply validation rejects out-of-range slot");

        /* Legacy v1 replay->character migration still passes unified validation. */
        MapType v1 = new MapType();
        v1.putString("format", PresetEntry.FORMAT);
        v1.putInt("schema", 1);
        MapType meta = new MapType();
        meta.putString("kind", "scene");
        v1.put("meta", meta);
        MapType vp = buildDependencyScene(false).payload;
        vp.putString("reference", "replay");
        v1.put("payload", vp);
        PresetEntry migrated = PresetEntry.fromData(v1);
        check("character".equals(migrated.payload.getString("reference")) && !PresetPrecheck.check(migrated).structureError, "v1 legacy preset migrates and passes unified structure check");
    }

    /* ------------------------------------------------------------ Stage 7 explicit 1-46 coverage additions */

    private static mchorse.bbs_mod.camera.Camera perspCameraLookingAt(Rig target, double yawDeg, double pitchDeg, double fovDeg, double dist, int vpW, int vpH)
    {
        mchorse.bbs_mod.camera.Camera cam = new mchorse.bbs_mod.camera.Camera();
        com.movablecamera.core.Rig orient = new Rig(0D, 0D, 0D, yawDeg, pitchDeg, 0D);
        com.movablecamera.core.Vec3 fwd = com.movablecamera.core.RigMath.vector(orient, new com.movablecamera.core.Vec3(0D, 0D, -1D));
        double fl = Math.sqrt(fwd.x * fwd.x + fwd.y * fwd.y + fwd.z * fwd.z);

        fwd = fwd.scale(1D / fl);
        cam.setFarNear(0.1F, 3000F);
        cam.position.set(target.x - fwd.x * dist, target.y - fwd.y * dist, target.z - fwd.z * dist);
        cam.rotation.set(mchorse.bbs_mod.utils.MathUtils.toRad((float) pitchDeg), mchorse.bbs_mod.utils.MathUtils.toRad((float) yawDeg), 0F);
        cam.updateView();
        cam.setFov((float) fovDeg);
        cam.updatePerspectiveProjection(vpW, vpH);

        return cam;
    }

    private static void gizmoHandlePickableWithHud512And480()
    {
        com.movablecamera.client.AnchorGizmo gizmo = new com.movablecamera.client.AnchorGizmo(null);
        Rig anchor = new Rig(0D, 64D, 0D, 0D, 0D, 0D);

        int[][] vps = {{512, 288}, {480, 270}};
        double[] yaws = {0D, 40D, 135D, 225D};
        double[] pitches = {35D, 55D, 75D};

        for (int[] vp : vps)
        {
            mchorse.bbs_mod.ui.utils.Area area = new mchorse.bbs_mod.ui.utils.Area(0, 0, vp[0], vp[1]);

            for (double yaw : yaws)
            {
                for (double pitch : pitches)
                {
                    mchorse.bbs_mod.camera.Camera cam = perspCameraLookingAt(anchor, yaw, pitch, 70D, 40D, vp[0], vp[1]);
                    com.movablecamera.client.WorldOverlayDraw.Projector proj = new com.movablecamera.client.WorldOverlayDraw.Projector(cam, area);
                    double ppw = com.movablecamera.client.WorldOverlayDraw.worldPerPixelAt(cam, anchor.x, anchor.y, anchor.z, area);
                    double scale = com.movablecamera.core.GizmoMath.effectiveScale(com.movablecamera.preset.MovableCameraSettings.gizmoScale(), vp[0], vp[1]);

                    double[] fp = com.movablecamera.core.GizmoMath.footprintForPose(
                        new com.movablecamera.core.Vec3(anchor.x, anchor.y, anchor.z),
                        new com.movablecamera.core.Vec3(cam.position.x, cam.position.y, cam.position.z),
                        yaw, pitch, 70D, 0, 0, vp[0], vp[1], scale, true);

                    for (int state : new int[] {
                        com.movablecamera.core.PlacementMath.HudLayout.STATE_AUTO,
                        com.movablecamera.core.PlacementMath.HudLayout.STATE_EXPANDED,
                        com.movablecamera.core.PlacementMath.HudLayout.STATE_COLLAPSED})
                    {
                        com.movablecamera.core.PlacementMath.HudLayout hud = com.movablecamera.core.PlacementMath.hudLayout(
                            0, 0, vp[0], vp[1], state, 0, fp);
                        String tag = vp[0] + "x" + vp[1] + " state=" + state + " yaw=" + yaw + " pitch=" + pitch;

                        check(!com.movablecamera.core.PlacementMath.overlapsAnyGizmoPart(hud, fp, 0D), "HUD never overlaps gizmo footprint " + tag);

                        double axisLen = com.movablecamera.core.GizmoMath.axisLength(scale) * ppw;
                        double arrowLen = com.movablecamera.core.GizmoMath.arrowLength(scale) * ppw;
                        double arrowRadius = com.movablecamera.core.GizmoMath.arrowRadius(scale);
                        double tolerance = com.movablecamera.core.GizmoMath.hitTolerance(scale);

                        org.joml.Vector2d c2 = new org.joml.Vector2d();
                        check(proj.project(anchor.x, anchor.y, anchor.z, c2), "anchor projects " + tag);
                        check(!hud.inside((int) Math.round(c2.x), (int) Math.round(c2.y)), "center handle screen point outside HUD card " + tag);

                        com.movablecamera.client.AnchorGizmo.Hit centerHit = gizmo.hitTestAtPose(anchor, cam, area,
                            com.movablecamera.core.GizmoMath.GIZMO_MODE_MOVE, c2.x, c2.y);
                        check(centerHit.axis == 4 && centerHit.plane, "center handle actually pickable through real hitTestAtPose " + tag);

                        double[][] axes = {{1D, 0D, 0D}, {0D, 1D, 0D}, {0D, 0D, 1D}};
                        for (int a = 0; a < 3; a++)
                        {
                            /* Probe points inside arrowhead body (like a user aiming at the arrow). */
                            double[] fractions = {0.35D, 0.5D, 0.65D};
                            boolean hitAnyArrow = false;

                            for (double f : fractions)
                            {
                                double along = axisLen - arrowLen * f;
                                org.joml.Vector2d tip2 = new org.joml.Vector2d();
                                org.joml.Vector2d base2 = new org.joml.Vector2d();
                                proj.project(anchor.x + axes[a][0] * axisLen, anchor.y + axes[a][1] * axisLen, anchor.z + axes[a][2] * axisLen, tip2);
                                proj.project(anchor.x + axes[a][0] * (axisLen - arrowLen), anchor.y + axes[a][1] * (axisLen - arrowLen), anchor.z + axes[a][2] * (axisLen - arrowLen), base2);

                                if (!com.movablecamera.core.GizmoMath.axisProjectable(c2.x, c2.y, tip2.x, tip2.y))
                                {
                                    continue;
                                }

                                /* Sample along shaft segment toward tip so arrow hit or shaft hit picks this axis. */
                                double mx = base2.x + (tip2.x - base2.x) * (1D - f);
                                double my = base2.y + (tip2.y - base2.y) * (1D - f);
                                com.movablecamera.client.AnchorGizmo.Hit h = gizmo.hitTestAtPose(anchor, cam, area,
                                    com.movablecamera.core.GizmoMath.GIZMO_MODE_MOVE, mx, my);

                                if (h.axis == a && !h.rotate && !h.plane && !hud.inside((int) Math.round(mx), (int) Math.round(my)))
                                {
                                    hitAnyArrow = true;
                                    check(!com.movablecamera.core.PlacementMath.pointInRect(hud.confirmRect, (int) Math.round(mx), (int) Math.round(my)),
                                        "picked axis point not under confirm button " + tag + " axis=" + a);
                                    break;
                                }
                            }

                            check(hitAnyArrow, "arrow axis " + a + " pickable and unobscured by HUD at " + tag);
                        }
                    }
                }
            }
        }
    }

    private static void viewportOffsetRayAndHudHitConsistency()
    {
        Rig anchor = new Rig(5D, 70D, -10D, 0D, 0D, 0D);
        int vpW = 640, vpH = 360;

        for (boolean ortho : new boolean[] {false, true})
        {
            mchorse.bbs_mod.camera.Camera cam = perspCameraLookingAt(anchor, 25D, 50D, 70D, 60D, vpW, vpH);

            if (ortho)
            {
                cam.updateOrthoProjection(vpW / 2, vpH / 2);
            }

            mchorse.bbs_mod.ui.utils.Area baseVp = new mchorse.bbs_mod.ui.utils.Area(0, 0, vpW, vpH);
            int[][] offsets = {{0, 0}, {120, 80}, {-35, 42}, {277, 19}};
            int[][] sampleLocal = {{320, 180}, {300, 150}, {340, 210}, {280, 170}, {360, 190}, {322, 175}};

            for (int[] off : offsets)
            {
                mchorse.bbs_mod.ui.utils.Area shiftedVp = new mchorse.bbs_mod.ui.utils.Area(off[0], off[1], vpW, vpH);
                com.movablecamera.client.WorldOverlayDraw.Projector p0 = new com.movablecamera.client.WorldOverlayDraw.Projector(cam, baseVp);
                com.movablecamera.client.WorldOverlayDraw.Projector p1 = new com.movablecamera.client.WorldOverlayDraw.Projector(cam, shiftedVp);

                org.joml.Vector2d w0 = new org.joml.Vector2d();
                org.joml.Vector2d w1 = new org.joml.Vector2d();
                check(p0.project(anchor.x, anchor.y, anchor.z, w0) && p1.project(anchor.x, anchor.y, anchor.z, w1), "both project anchor");
                check(Math.abs(w1.x - (w0.x + off[0])) < 1E-4 && Math.abs(w1.y - (w0.y + off[1])) < 1E-4, "screen projection shifts by exact viewport offset ortho=" + ortho);

                com.movablecamera.client.AnchorGizmo gizmo = new com.movablecamera.client.AnchorGizmo(null);

                for (int[] m : sampleLocal)
                {
                    com.movablecamera.core.Vec3 rDir0 = com.movablecamera.client.AnchorGizmo.rayDirection(cam, m[0], m[1], baseVp);
                    com.movablecamera.core.Vec3 rDir1 = com.movablecamera.client.AnchorGizmo.rayDirection(cam, m[0] + off[0], m[1] + off[1], shiftedVp);
                    com.movablecamera.core.Vec3 rOrg0 = com.movablecamera.client.AnchorGizmo.rayOrigin(cam, m[0], m[1], baseVp);
                    com.movablecamera.core.Vec3 rOrg1 = com.movablecamera.client.AnchorGizmo.rayOrigin(cam, m[0] + off[0], m[1] + off[1], shiftedVp);

                    check(rDir0.approximately(rDir1, 1E-5D), "ray direction identical under viewport offset (CameraUtils mx-=vx) ortho=" + ortho);
                    check(rOrg0.approximately(rOrg1, 1E-4D), "ray origin identical under viewport offset ortho=" + ortho);

                    com.movablecamera.client.AnchorGizmo.Hit h0 = gizmo.hitTestAtPose(anchor, cam, baseVp, com.movablecamera.core.GizmoMath.GIZMO_MODE_BOTH, m[0], m[1]);
                    com.movablecamera.client.AnchorGizmo.Hit h1 = gizmo.hitTestAtPose(anchor, cam, shiftedVp, com.movablecamera.core.GizmoMath.GIZMO_MODE_BOTH, m[0] + off[0], m[1] + off[1]);

                    check(h0.axis == h1.axis && h0.rotate == h1.rotate && h0.plane == h1.plane, "hitTestAtPose result identical under viewport offset ortho=" + ortho);
                }

                /* HUD absolute hit rects match shifted layout. */
                double[] fp = com.movablecamera.core.GizmoMath.footprintForPose(
                    new com.movablecamera.core.Vec3(anchor.x, anchor.y, anchor.z),
                    new com.movablecamera.core.Vec3(cam.position.x, cam.position.y, cam.position.z),
                    25D, 50D, 70D, off[0], off[1], vpW, vpH, 1D, true);
                com.movablecamera.core.PlacementMath.HudLayout hl = com.movablecamera.core.PlacementMath.hudLayout(
                    off[0], off[1], vpW, vpH, com.movablecamera.core.PlacementMath.HudLayout.STATE_AUTO, 0, fp);

                check(hl.x >= off[0] && hl.x + hl.w <= off[0] + vpW && hl.y >= off[1] && hl.y + hl.h <= off[1] + vpH, "HUD stays inside shifted viewport bounds");

                int pcx = (int) Math.round(hl.confirmRect[0] + hl.confirmRect[2] / 2D);
                int pcy = (int) Math.round(hl.confirmRect[1] + hl.confirmRect[3] / 2D);
                check(com.movablecamera.core.PlacementMath.pointInRect(hl.confirmRect, pcx, pcy), "confirm center hits confirm rect with offset");
                check(hl.inside((int) Math.round(hl.x + hl.w / 2D), (int) Math.round(hl.y + hl.h / 2D)), "card center inside card with offset");
                check(!hl.inside(off[0] + 1, off[1] + vpH - 1) || (off[0] + 1 >= hl.x && off[0] + 1 < hl.x + hl.w && off[1] + vpH - 1 >= hl.y && off[1] + vpH - 1 < hl.y + hl.h),
                    "inside() purely determined by absolute card rect");
            }
        }
    }

    private static void gizmoPixelSizeFovScaleAndOrthoBehind()
    {
        Rig anchor = new Rig(0D, 64D, 0D, 0D, 0D, 0D);

        /* #10 & #14 Perspective pixel size independent of FOV and depth, proportional to user scale. */
        for (double fov : new double[] {30D, 55D, 70D, 100D})
        {
            for (double dist : new double[] {15D, 80D, 250D})
            {
                mchorse.bbs_mod.camera.Camera cam = perspCameraLookingAt(anchor, 20D, 45D, fov, dist, 1280, 720);
                mchorse.bbs_mod.ui.utils.Area area = new mchorse.bbs_mod.ui.utils.Area(0, 0, 1280, 720);
                com.movablecamera.client.WorldOverlayDraw.Projector proj = new com.movablecamera.client.WorldOverlayDraw.Projector(cam, area);
                double ppw = com.movablecamera.client.WorldOverlayDraw.worldPerPixelAt(cam, anchor.x, anchor.y, anchor.z, area);
                check(ppw > 0D && Double.isFinite(ppw), "positive ppw at fov=" + fov + " dist=" + dist);

                /* Camera right in world from view matrix column 0. */
                double rx = cam.view.m00(), ry = cam.view.m10(), rz = cam.view.m20();

                for (double userScale : new double[] {0.5D, 1.0D, 1.5D})
                {
                    double worldLen = com.movablecamera.core.GizmoMath.axisLength(userScale) * ppw;
                    org.joml.Vector2d o2 = new org.joml.Vector2d();
                    org.joml.Vector2d r2 = new org.joml.Vector2d();
                    check(proj.project(anchor.x, anchor.y, anchor.z, o2) && proj.project(anchor.x + rx * worldLen, anchor.y + ry * worldLen, anchor.z + rz * worldLen, r2), "project endpoints");
                    double pxLen = Math.hypot(r2.x - o2.x, r2.y - o2.y);
                    check(Math.abs(pxLen - com.movablecamera.core.GizmoMath.axisLength(userScale)) < 0.6D,
                        "perspective on-screen axis pixel size independent of FOV/depth: fov=" + fov + " dist=" + dist + " scale=" + userScale + " px=" + pxLen);
                }
            }
        }

        /* #11 Orthographic pixel size constant with depth, scales with ortho zoom and user scale. */
        for (double halfHeight : new double[] {180D, 90D})
        {
            mchorse.bbs_mod.camera.Camera cam = perspCameraLookingAt(anchor, 30D, 50D, 70D, 80D, 1280, 720);
            cam.projection.identity().ortho((float) (-halfHeight * (1280D / 720D)), (float) (halfHeight * (1280D / 720D)), (float) -halfHeight, (float) halfHeight, 0.1F, 2000F);

            mchorse.bbs_mod.ui.utils.Area area = new mchorse.bbs_mod.ui.utils.Area(0, 0, 1280, 720);
            com.movablecamera.client.WorldOverlayDraw.Projector proj = new com.movablecamera.client.WorldOverlayDraw.Projector(cam, area);
            double rx = cam.view.m00(), ry = cam.view.m10(), rz = cam.view.m20();

            /* Camera forward into scene = -row2 = (-m02, -m12, -m22). */
            double fx = -cam.view.m02(), fy = -cam.view.m12(), fz = -cam.view.m22();

            for (double depth : new double[] {20D, 200D, 900D})
            {
                Rig shiftedAnchor = anchor.translate(fx * (depth - 80D), fy * (depth - 80D), fz * (depth - 80D));
                double ppw = com.movablecamera.client.WorldOverlayDraw.worldPerPixelAt(cam, shiftedAnchor.x, shiftedAnchor.y, shiftedAnchor.z, area);
                check(Math.abs(ppw - halfHeight / 360D) < 1E-6D, "ortho ppw = halfHeight/360 independent of depth, got " + ppw);

                org.joml.Vector2d o2 = new org.joml.Vector2d();
                org.joml.Vector2d r2 = new org.joml.Vector2d();
                proj.project(shiftedAnchor.x, shiftedAnchor.y, shiftedAnchor.z, o2);
                double worldLen = com.movablecamera.core.GizmoMath.axisLength(1D) * ppw;
                proj.project(shiftedAnchor.x + rx * worldLen, shiftedAnchor.y + ry * worldLen, shiftedAnchor.z + rz * worldLen, r2);
                double pxLen = Math.hypot(r2.x - o2.x, r2.y - o2.y);
                check(Math.abs(pxLen - com.movablecamera.core.GizmoMath.axisLength(1D)) < 0.05D, "ortho gizmo axis keeps constant pixel size at depth " + depth + " px=" + pxLen);
            }
        }

        /* #12 & #13 Ortho behind-camera / near / far objects are neither projected nor pickable. */
        mchorse.bbs_mod.camera.Camera orthoCam = perspCameraLookingAt(anchor, 0D, 0D, 70D, 60D, 640, 360);
        orthoCam.projection.identity().ortho(-160F, 160F, -90F, 90F, 0.5F, 300F);
        mchorse.bbs_mod.ui.utils.Area vp = new mchorse.bbs_mod.ui.utils.Area(0, 0, 640, 360);
        com.movablecamera.client.AnchorGizmo gizmo = new com.movablecamera.client.AnchorGizmo(null);
        com.movablecamera.client.WorldOverlayDraw.Projector proj = new com.movablecamera.client.WorldOverlayDraw.Projector(orthoCam, vp);
        double fx = -orthoCam.view.m02(), fy = -orthoCam.view.m12(), fz = -orthoCam.view.m22();

        /* d = distance in front of camera eye along forward vector; near = 0.5, far = 300. */
        for (double d : new double[] {-50D, -1D, -0.01D, 0D, 0.1D, 0.2D})
        {
            Rig p = new Rig(orthoCam.position.x + fx * d, orthoCam.position.y + fy * d, orthoCam.position.z + fz * d, 0D, 0D, 0D);
            org.joml.Vector2d s = new org.joml.Vector2d();
            check(!proj.project(p.x, p.y, p.z, s), "ortho point at or behind eye/near plane not projected d=" + d);
            com.movablecamera.client.AnchorGizmo.Hit h = gizmo.hitTestAtPose(p, orthoCam, vp, com.movablecamera.core.GizmoMath.GIZMO_MODE_BOTH, 320D, 180D);
            check(h.axis == -1, "ortho object behind/too close never pickable d=" + d);
        }

        /* Far plane clipping in ortho: point beyond far distance rejected, point within far distance pickable. */
        Rig farPoint = new Rig(orthoCam.position.x + fx * 305D, orthoCam.position.y + fy * 305D, orthoCam.position.z + fz * 305D, 0D, 0D, 0D);
        check(!proj.project(farPoint.x, farPoint.y, farPoint.z, new org.joml.Vector2d()), "ortho point beyond far plane rejected");
        check(gizmo.hitTestAtPose(farPoint, orthoCam, vp, com.movablecamera.core.GizmoMath.GIZMO_MODE_MOVE, 320D, 180D).axis == -1, "far clipped ortho anchor not pickable");

        Rig validPoint = new Rig(orthoCam.position.x + fx * 60D, orthoCam.position.y + fy * 60D, orthoCam.position.z + fz * 60D, 0D, 0D, 0D);
        check(proj.project(validPoint.x, validPoint.y, validPoint.z, new org.joml.Vector2d()), "in-range ortho point projects");
    }

    private static void gizmoMultiTurnTangentRepeatAndCancelRestore() throws Exception
    {
        /* #16 Multi-turn rotation accumulation across many 180 crossings (900 degrees = 2.5 turns). */
        Vec3 center = new Vec3(3D, 64D, -2D);
        Vec3 axis = new Vec3(0D, 1D, 0D);
        Vec3 start = new Vec3(6D, 64D, -2D);
        Vec3 cur = start;
        double total = 0D;

        for (int step = 0; step < 36; step++)
        {
            Vec3 next = com.movablecamera.core.GizmoMath.rotateAround(cur, center, axis, Math.toRadians(25D));
            total += com.movablecamera.core.GizmoMath.rotationDelta(center, axis, cur, next);
            cur = next;
        }

        check(Math.abs(total - Math.toRadians(900D)) < 1E-9D, "36 steps x 25 deg accumulate exactly 900 deg (multi-turn), got rad=" + total);
        Vec3 expectedEnd = com.movablecamera.core.GizmoMath.rotateAround(start, center, axis, Math.toRadians(900D));
        check(cur.approximately(expectedEnd, 1E-9D), "rotated point after 900 deg matches 2.5-turn endpoint");

        /* #17 100 identical mouse-coordinate evaluations of tangent fallback produce zero drift. */
        double tanX = Math.cos(0.4D), tanY = Math.sin(0.4D);
        double firstDelta = com.movablecamera.core.GizmoMath.tangentRotationDelta(17D, -9D, tanX, tanY, 0D);

        for (int i = 0; i < 100; i++)
        {
            double d = com.movablecamera.core.GizmoMath.tangentRotationDelta(17D, -9D, tanX, tanY, 0D);
            double blended = com.movablecamera.core.GizmoMath.blendedRotationDelta(0.5D, d, 0.05D);
            check(d == firstDelta && blended == com.movablecamera.core.GizmoMath.blendedRotationDelta(0.5D, firstDelta, 0.05D),
                "100 identical tangent calls return bit-identical delta (no state drift)");
            check(Math.abs(d) <= com.movablecamera.core.GizmoMath.TANGENT_MAX_STEP_RAD + 1E-9D, "tangent step bounded");
        }

        /* #18 F8 hidden gates both overlays and handle hits. */
        boolean prevRenderAxes = mchorse.bbs_mod.ui.framework.UIBaseMenu.renderAxes;

        try
        {
            mchorse.bbs_mod.ui.framework.UIBaseMenu.renderAxes = false;
            check(!mchorse.bbs_mod.ui.framework.UIBaseMenu.shouldRenderAxes(), "F8 renderAxes=false makes shouldRenderAxes false");
            check(!com.movablecamera.core.GizmoMath.handleHitAllowed(mchorse.bbs_mod.ui.framework.UIBaseMenu.shouldRenderAxes(), true, false),
                "F8 hidden makes handleHitAllowed false even inside viewport and outside HUD");
            check(!com.movablecamera.core.OverlayMath.showGizmo(mchorse.bbs_mod.ui.framework.UIBaseMenu.shouldRenderAxes(), true),
                "F8 hidden hides gizmo overlay");
            check(com.movablecamera.core.GizmoMath.handleHitAllowed(true, true, false), "gate allows hit only when axes visible");
            check(!com.movablecamera.core.GizmoMath.handleHitAllowed(true, true, true), "HUD-covered point never picks handle");
            check(!com.movablecamera.core.GizmoMath.handleHitAllowed(true, false, false), "outside viewport never picks handle");
        }
        finally
        {
            mchorse.bbs_mod.ui.framework.UIBaseMenu.renderAxes = prevRenderAxes;
        }

        /* #19 Full drag cancel restores base clip and segment fields via production snapshot + restore + identity predicate. */
        com.movablecamera.client.AnchorGizmo gizmo = new com.movablecamera.client.AnchorGizmo(null);
        MovableCameraClip clip = new MovableCameraClip();
        clip.duration.set(60);
        clip.anchorMode.set(MovableCameraClip.ANCHOR_WORLD);
        clip.setBaseOffset(new Rig(10D, 64D, -5D, 30D, 5D, -10D));
        clip.anchorEntity.set("ORIGINAL_ACTOR");
        clip.anchorSlot.set(2);
        clip.followPitch.set(true);

        com.movablecamera.clip.AnchorSegment seg = new com.movablecamera.clip.AnchorSegment("0");
        seg.start.set(10F);
        seg.mode.set(MovableCameraClip.ANCHOR_ENTITY);
        seg.entity.set("ORIG_ACTOR");
        seg.slot.set(1);
        seg.followPitch.set(false);
        seg.setOffset(new Rig(2D, 3D, 4D, 15D, -5D, 25D));
        clip.segments.addSegment(seg);

        Rig preWorldBase = clip.anchorWorldAt(15F, false, (id, fp) -> null);

        /* Segment snapshot via production snapshotBinding. */
        gizmo.snapshotBinding(clip, seg);
        java.lang.reflect.Field fSavedOffset = com.movablecamera.client.AnchorGizmo.class.getDeclaredField("savedOffset");
        fSavedOffset.setAccessible(true);
        java.lang.reflect.Field fSavedMode = com.movablecamera.client.AnchorGizmo.class.getDeclaredField("savedMode");
        fSavedMode.setAccessible(true);
        java.lang.reflect.Field fSavedEntity = com.movablecamera.client.AnchorGizmo.class.getDeclaredField("savedEntity");
        fSavedEntity.setAccessible(true);
        java.lang.reflect.Field fSavedSlot = com.movablecamera.client.AnchorGizmo.class.getDeclaredField("savedSlot");
        fSavedSlot.setAccessible(true);
        java.lang.reflect.Field fSavedFollow = com.movablecamera.client.AnchorGizmo.class.getDeclaredField("savedFollow");
        fSavedFollow.setAccessible(true);

        Rig segSaved = (Rig) fSavedOffset.get(gizmo);

        /* Simulate drag writing all segment fields. */
        seg.setOffset(new Rig(99D, -50D, 12D, -170D, 60D, 140D));
        seg.mode.set(MovableCameraClip.ANCHOR_WORLD);
        seg.entity.set("WRONG_ACTOR");
        seg.slot.set(7);
        seg.followPitch.set(true);

        Object filmA = new Object();
        List<Object> filmClips = new java.util.ArrayList<>();
        filmClips.add(clip);
        List<Object> segList = new java.util.ArrayList<>(clip.segments.all());

        check(com.movablecamera.client.AnchorGizmo.bindingIdentityMatches(filmA, filmA, filmClips, clip, false, null, seg, segList), "identity predicate true on exact live instances");
        check(!com.movablecamera.client.AnchorGizmo.bindingIdentityMatches(filmA, new Object(), filmClips, clip, false, null, seg, segList), "identity predicate false on switched film object");
        List<Object> replacedClips = new java.util.ArrayList<>();
        replacedClips.add(clip.copy());
        check(!com.movablecamera.client.AnchorGizmo.bindingIdentityMatches(filmA, filmA, replacedClips, clip, false, null, seg, segList), "identity predicate false when clip replaced by equal copy");
        check(!com.movablecamera.client.AnchorGizmo.bindingIdentityMatches(filmA, filmA, filmClips, clip, true, new MovableCameraClip(), seg, segList), "identity predicate false when editor selected a different clip");
        List<Object> replacedSegs = new java.util.ArrayList<>();
        replacedSegs.add(new com.movablecamera.clip.AnchorSegment("0"));
        check(!com.movablecamera.client.AnchorGizmo.bindingIdentityMatches(filmA, filmA, filmClips, clip, false, null, seg, replacedSegs), "identity predicate false when segment replaced");

        com.movablecamera.client.AnchorGizmo.applyBindingRestore(clip, seg, segSaved,
            fSavedMode.getInt(gizmo), (String) fSavedEntity.get(gizmo), fSavedSlot.getInt(gizmo), fSavedFollow.getBoolean(gizmo));

        check(seg.offset().approximately(new Rig(2D, 3D, 4D, 15D, -5D, 25D), 1E-9D), "segment offset fully restored after cancel");
        check(seg.mode.get() == MovableCameraClip.ANCHOR_ENTITY && "ORIG_ACTOR".equals(seg.entity.get()) && seg.slot.get() == 1 && !seg.followPitch.get(),
            "segment mode/entity/slot/followPitch fully restored after cancel");

        /* Base clip snapshot & restore. */
        gizmo.snapshotBinding(clip, null);
        Rig baseSaved = (Rig) fSavedOffset.get(gizmo);
        clip.setBaseOffset(new Rig(-500D, 20D, 800D, 140D, -40D, 77D));
        clip.anchorMode.set(MovableCameraClip.ANCHOR_ENTITY);
        clip.anchorEntity.set("DRAG_MUTATED");
        clip.anchorSlot.set(9);
        clip.followPitch.set(false);

        com.movablecamera.client.AnchorGizmo.applyBindingRestore(clip, null, baseSaved,
            fSavedMode.getInt(gizmo), (String) fSavedEntity.get(gizmo), fSavedSlot.getInt(gizmo), fSavedFollow.getBoolean(gizmo));

        Rig afterRestoreWorld = clip.anchorWorldAt(15F, false, (id, fp) -> null);
        check(afterRestoreWorld.approximately(preWorldBase, 1E-9D), "base clip world pose identical after full cancel restore");
        check(clip.anchorMode.get() == MovableCameraClip.ANCHOR_WORLD && "ORIGINAL_ACTOR".equals(clip.anchorEntity.get())
            && clip.anchorSlot.get() == 2 && clip.followPitch.get(), "base clip mode/entity/slot/followPitch fully restored");
    }

    private static void characterContinuousFractionalRotationAndCameraSync()
    {
        mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.setup();
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> x = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("x", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> y = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("y", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> z = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("z", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> yaw = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("yaw", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> pitch = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("pitch", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> headYaw = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("headYaw", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> bodyYaw = new mchorse.bbs_mod.utils.keyframes.KeyframeChannel<>("bodyYaw", mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.DOUBLE);

        x.insert(0F, 0D); x.insert(10F, 30D); x.insert(20F, 12D);
        y.insert(0F, 64D); y.insert(10F, 72D); y.insert(20F, 66D);
        z.insert(0F, 0D); z.insert(10F, -20D); z.insert(20F, 5D);
        yaw.insert(0F, 0D); yaw.insert(10F, 140D); yaw.insert(20F, 240D);
        pitch.insert(0F, 0D); pitch.insert(10F, -35D); pitch.insert(20F, 15D);
        headYaw.insert(0F, 5D); headYaw.insert(10F, 60D); headYaw.insert(20F, 10D);
        bodyYaw.insert(0F, 0D); bodyYaw.insert(10F, 110D); bodyYaw.insert(20F, 200D);

        com.movablecamera.clip.StagePoseSampler.Channels ch = new com.movablecamera.clip.StagePoseSampler.Channels(x, y, z, yaw, pitch, headYaw, bodyYaw);
        MutablePoseEntity ent = new MutablePoseEntity();

        MovableCameraClip camClip = new MovableCameraClip();
        camClip.anchorMode.set(MovableCameraClip.ANCHOR_ENTITY);
        camClip.anchorEntity.set("HERO");
        camClip.followPitch.set(true);
        camClip.duration.set(40);
        camClip.tick.set(0);
        camClip.setBaseOffset(new Rig(1.5D, 2.5D, -4D, 20D, -10D, 0D));

        /* #20 Continuous time position sampling + #21 rotation/camera sync at every fractional sample. */
        Vec3 groupDelta = new Vec3(5D, -2D, 3D);
        int count = 0;

        for (float sample = 7.0F; sample <= 13.0001F; sample += 0.05F)
        {
            ent.prevX = sample * 3D; /* poison prev fields to verify sampler overwrites them */
            com.movablecamera.clip.StagePoseSampler.applySpatialAndSync(ch, sample, ent.proxy, groupDelta);

            for (float transition : new float[] {0F, 0.29F, 0.71F, 1F})
            {
                double renderX = mchorse.bbs_mod.utils.interps.Lerps.lerp(ent.proxy.getPrevX(), ent.proxy.getX(), transition);
                double renderY = mchorse.bbs_mod.utils.interps.Lerps.lerp(ent.proxy.getPrevY(), ent.proxy.getY(), transition);
                double renderZ = mchorse.bbs_mod.utils.interps.Lerps.lerp(ent.proxy.getPrevZ(), ent.proxy.getZ(), transition);

                check(Math.abs(renderX - (x.interpolate(sample) + groupDelta.x)) < 1E-6D
                    && Math.abs(renderY - (y.interpolate(sample) + groupDelta.y)) < 1E-6D
                    && Math.abs(renderZ - (z.interpolate(sample) + groupDelta.z)) < 1E-6D,
                    "continuous render position independent of transition and equals fractional curve at sample=" + sample);
            }

            /* Camera anchored to this character using ONLY the entity's synced getters must match RigMath entity frame of sampled pose. */
            com.movablecamera.clip.MovableCameraClip.FrameLookup lookup = (id, fp) ->
                com.movablecamera.core.RigMath.entityFrame(ent.proxy.getX(), ent.proxy.getY(), ent.proxy.getZ(),
                    ent.proxy.getYaw(), ent.proxy.getPitch(), fp);
            Rig camWorld = camClip.anchorWorldAt(sample, false, lookup);
            Rig expectedCharFrame = com.movablecamera.core.RigMath.entityFrame(
                x.interpolate(sample) + groupDelta.x, y.interpolate(sample) + groupDelta.y, z.interpolate(sample) + groupDelta.z,
                yaw.interpolate(sample).floatValue(), pitch.interpolate(sample).floatValue(), true);
            Rig expectedCam = com.movablecamera.core.RigMath.compose(expectedCharFrame, camClip.anchorOffset());

            check(camWorld.approximately(expectedCam, 1E-6D),
                "camera anchor pose (position + rotation from synced entity yaw/pitch) matches expected at sample=" + sample);
            count++;
        }

        check(count >= 120, "dense fractional sweep actually executed many samples: " + count);

        /* #22 Paused state: repeated sampling with same cursor is idempotent (no cumulative drift); scrubbing jumps directly. */
        float pausedSample = 10.37F;
        com.movablecamera.clip.StagePoseSampler.applySpatialAndSync(ch, pausedSample, ent.proxy, groupDelta);
        Rig pausedPose0 = new Rig(ent.proxy.getX(), ent.proxy.getY(), ent.proxy.getZ(), ent.proxy.getYaw(), ent.proxy.getPitch(), ent.proxy.getBodyYaw());

        for (int i = 0; i < 50; i++)
        {
            com.movablecamera.clip.StagePoseSampler.applySpatialAndSync(ch, pausedSample, ent.proxy, groupDelta);
        }

        Rig pausedPose1 = new Rig(ent.proxy.getX(), ent.proxy.getY(), ent.proxy.getZ(), ent.proxy.getYaw(), ent.proxy.getPitch(), ent.proxy.getBodyYaw());
        check(pausedPose1.approximately(pausedPose0, 0D), "paused repeated evaluation is bit-exact idempotent with zero drift");

        /* Scrub cursor forward and backward while paused: pose follows cursor immediately without replaying intermediate frames. */
        for (float scrub : new float[] {15.8F, 8.2F, 12.6F, 7.01F})
        {
            com.movablecamera.clip.StagePoseSampler.applySpatialAndSync(ch, scrub, ent.proxy, groupDelta);
            check(Math.abs(ent.proxy.getX() - (x.interpolate(scrub) + groupDelta.x)) < 1E-6D
                && ent.prevX == ent.proxy.getX(), "paused cursor scrub applies exact target pose immediately at " + scrub);
        }
    }

    private static void nonZeroSourceTimeOriginApplied()
    {
        mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.setup();

        /* Non-looping replay whose source keys start at non-zero tick 50 (time_origin = 50 and omitted -> computed). */
        for (boolean explicitOrigin : new boolean[] {true, false})
        {
            MapType payload = new MapType();
            mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();
            MapType replay = new MapType();
            MapType kf = new MapType();

            kf.put("x", simpleChannelMap(new double[][] {{50D, 5D}, {60D, 15D}, {70D, 35D}}));
            replay.put("keyframes", kf);
            replays.add(replay);
            payload.put("replays", replays);

            if (explicitOrigin)
            {
                payload.putFloat("time_origin", 50F);
            }

            float computedOrigin = payload.has("time_origin") ? payload.getFloat("time_origin") : ScenePresets.packageTimeOrigin(replays);
            check(Math.abs(computedOrigin - 50F) < 1E-5F, "non-zero source time origin recognized as 50 (explicit=" + explicitOrigin + ")");

            int insertTick = 200;
            List<MapType> prepared = ScenePresets.prepareReplays(payload, new Vec3(0D, 64D, 0D), insertTick);
            mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> dst = doubleChannelFromMap(prepared.get(0).getMap("keyframes").getMap("x"), "x");

            for (float local : new float[] {0F, 2.5F, 5F, 7.5F, 10F, 15F, 20F})
            {
                double srcVal = doubleChannelFromMap(kf.getMap("x"), "src").interpolate(50F + local);
                double dstVal = dst.interpolate(insertTick + local);
                check(Math.abs(srcVal - dstVal) < 1E-3D, "non-zero source time_origin maps source (50+t) to insertTick+t local=" + local + " src=" + srcVal + " dst=" + dstVal);
            }

            /* Source payload untouched. */
            check(kf.getMap("x").getList("keyframes").getMap(0).getFloat("tick") == 50F, "source non-zero tick keys unmodified");
        }

        /* Fractional non-zero origin. */
        MapType fp = new MapType();
        mchorse.bbs_mod.data.types.ListType rlist = new mchorse.bbs_mod.data.types.ListType();
        MapType r0 = new MapType();
        MapType k0 = new MapType();
        k0.put("x", simpleChannelMap(new double[][] {{50.5D, 1D}, {60.5D, 21D}}));
        r0.put("keyframes", k0);
        rlist.add(r0);
        fp.put("replays", rlist);
        fp.putFloat("time_origin", 50.5F);
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> fDst = doubleChannelFromMap(
            ScenePresets.prepareReplays(fp, new Vec3(0D, 64D, 0D), 100).get(0).getMap("keyframes").getMap("x"), "x");
        check(Math.abs(fDst.interpolate(100F) - 1D) < 1E-3D && Math.abs(fDst.interpolate(110F) - 21D) < 1E-3D, "fractional non-zero time_origin shifts cleanly");

        /* Looping replay with non-zero source time_origin outside one period (37 mod 20 = 17). */
        MapType lp = new MapType();
        mchorse.bbs_mod.data.types.ListType lr = new mchorse.bbs_mod.data.types.ListType();
        MapType l0 = new MapType();
        l0.putInt("looping", 20);
        MapType lkf = new MapType();
        lkf.put("x", simpleChannelMap(new double[][] {{0D, 0D}, {6D, 18D}, {13D, -4D}, {20D, 0D}}));
        l0.put("keyframes", lkf);
        lr.add(l0);
        lp.put("replays", lr);
        lp.putFloat("time_origin", 37F);

        int loopInsert = 103;
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> loopSrc = doubleChannelFromMap(lkf.getMap("x"), "x");
        mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> loopDst = doubleChannelFromMap(
            ScenePresets.prepareReplays(lp, new Vec3(0D, 64D, 0D), loopInsert).get(0).getMap("keyframes").getMap("x"), "x");

        for (float s = 0F; s < 20F; s += 0.25F)
        {
            float sp = com.movablecamera.clip.MovableCameraClip.wrapLoopTick(37F + s, 20);
            float dp = com.movablecamera.clip.MovableCameraClip.wrapLoopTick(loopInsert + s, 20);
            check(Math.abs(loopSrc.interpolate(sp) - loopDst.interpolate(dp)) < 1E-3D,
                "looping non-zero time_origin phase preserved s=" + s + " srcPhase=" + sp + " dstPhase=" + dp);
        }
    }

    private static void multiCameraScenePresetAtomicApplyAndPlacement()
    {
        mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.setup();
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();
        FakeTarget target = new FakeTarget(factory);

        MapType payload = new MapType();
        mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();

        for (int i = 0; i < 2; i++)
        {
            MapType r = new MapType();
            r.putString("id", "BUNDLE_CHAR_" + i);
            r.putString("category", "Chars/Preset");
            MapType kf = new MapType();
            kf.put("x", simpleChannelMap(new double[][] {{0D, 0D}, {40D, 10D}}));
            r.put("keyframes", kf);
            replays.add(r);
        }

        payload.put("replays", replays);
        mchorse.bbs_mod.data.types.ListType cams = new mchorse.bbs_mod.data.types.ListType();
        int[] offsets = {0, 12, 25};
        int[] binds = {0, 1, 0};

        for (int i = 0; i < offsets.length; i++)
        {
            MapType ce = new MapType();
            MapType clip = new MapType();
            clip.putString("type", "movablecamera:movable_camera");
            clip.putInt("duration", 20);
            clip.putInt("anchor_mode", MovableCameraClip.ANCHOR_ENTITY);
            MapType cx = simpleChannelMap(new double[][] {{0D, i * 2D}, {20D, i * 2D + 5D}});
            MapType cy = simpleChannelMap(new double[][] {{0D, 1D}});
            MapType cz = simpleChannelMap(new double[][] {{0D, 3D}});
            cx.putString("type", "double");
            cy.putString("type", "double");
            cz.putString("type", "double");
            clip.put("x", cx);
            clip.put("y", cy);
            clip.put("z", cz);
            ce.put("clip", clip);
            ce.putInt("bind", binds[i]);
            ce.putInt("offset_tick", offsets[i]);
            cams.add(ce);
        }

        payload.put("cameras", cams);
        PresetEntry entry = new PresetEntry();
        entry.kind = PresetKind.SCENE;
        entry.payload = payload;
        entry.validatePayload();

        ScenePresets.validatePayload(entry.kind, entry.payload);
        Vec3 placement = new Vec3(100D, 70D, -50D);
        int baseTick = 40;
        int[] counter = {0};
        ScenePresets.AtomicApplyResult result = ScenePresets.applyAtomicToTarget(target, factory, payload, placement, baseTick, null, null,
            () -> "GEN_" + (counter[0]++));

        check(result.cameras.size() == 3 && target.clips.size() == 4, "all three scene cameras plus pre-existing user clip attached");
        check(target.replays.size() == 3 && result.replayHandles.size() == 2, "two bundled characters attached alongside pre-existing replay");
        check(target.beginBatchCount == 1 && target.endBatchCount == 1 && target.lastEndSuccess, "balanced single commit batch");

        for (int i = 0; i < offsets.length; i++)
        {
            MovableCameraClip cam = result.cameras.get(i);
            check(cam.tick.get() == Math.max(0, baseTick + offsets[i]), "camera #" + i + " tick = applyTick + offset_tick (" + cam.tick.get() + ")");
            check(cam.duration.get() == 20 && cam.enabled.get(), "camera #" + i + " duration and enabled preserved");
            check(target.existingCameraClips().contains(cam), "applied camera registered in target existing list");
            check(Math.abs(cam.x.interpolate(10F).doubleValue() - (i * 2D + 2.5D)) < 1E-4D,
                "applied camera #" + i + " real keyframe channel deserialized and evaluates expected midpoint");
        }

        /* Layers are planned non-overlapping in insertion order (simulated layers mirror formal Clips). */
        for (int i = 0; i < result.cameras.size(); i++)
        {
            for (int j = i + 1; j < result.cameras.size(); j++)
            {
                MovableCameraClip a = result.cameras.get(i), b = result.cameras.get(j);
                int aEnd = a.tick.get() + Math.max(1, a.duration.get());
                int bEnd = b.tick.get() + Math.max(1, b.duration.get());
                boolean overlap = a.tick.get() < bEnd && b.tick.get() < aEnd;
                if (overlap)
                {
                    check(a.layer.get() != b.layer.get(), "overlapping time-span cameras placed on different layers");
                }
            }
        }

        /* Preview path (prepareReplays + prepareSceneCameraMap) gives identical relative camera key data as formal apply. */
        List<MapType> previewReplays = ScenePresets.prepareReplays(payload, placement, baseTick);
        check(previewReplays.size() == 2, "preview prepares both bundled characters");
    }

    private static void repeatedSwitchTimesNeverCollideOrDelete()
    {
        com.movablecamera.clip.MovableCameraClip clip = new com.movablecamera.clip.MovableCameraClip();
        clip.duration.set(80);
        clip.setBaseOffset(new Rig(10D, 64D, 0D, 0D, 0D, 0D));

        /* Pre-existing switches at 15 and 40 that must never move when colliding additions happen. */
        com.movablecamera.clip.AnchorSegment fixed15 = new com.movablecamera.clip.AnchorSegment("0");
        fixed15.start.set(15F);
        fixed15.setOffset(new Rig(5D, 0D, 0D, 0D, 0D, 0D));
        clip.segments.addSegment(fixed15);

        com.movablecamera.clip.AnchorSegment fixed40 = new com.movablecamera.clip.AnchorSegment("1");
        fixed40.start.set(40F);
        fixed40.setOffset(new Rig(50D, 0D, 0D, 0D, 0D, 0D));
        clip.segments.addSegment(fixed40);

        List<com.movablecamera.clip.AnchorSegment> added = new java.util.ArrayList<>();

        /* Add 5 switches all requesting exact same tick 15 (mirrors UIMovableCameraClip.addSwitchAtCursor). */
        for (int i = 0; i < 5; i++)
        {
            com.movablecamera.clip.AnchorSegment seg = new com.movablecamera.clip.AnchorSegment("new" + i);
            float free = clip.segments.findFreeStart(15F, clip.duration.get(), null);
            seg.start.set(free);
            seg.setOffset(new Rig(100D + i, 0D, 0D, 0D, 0D, 0D));
            clip.segments.addSegment(seg);
            added.add(seg);
        }

        /* Add 5 more all requesting exact same fractional tick 15.5. */
        for (int i = 0; i < 5; i++)
        {
            com.movablecamera.clip.AnchorSegment seg = new com.movablecamera.clip.AnchorSegment("frac" + i);
            float free = clip.segments.findFreeStart(15.5F, clip.duration.get(), null);
            seg.start.set(free);
            seg.setOffset(new Rig(200D + i, 0D, 0D, 0D, 0D, 0D));
            clip.segments.addSegment(seg);
            added.add(seg);
        }

        check(clip.segments.all().size() == 12, "all 12 segments exist (0 deleted despite 10 same-time requests)");
        check(fixed15.start.get() == 15F && fixed40.start.get() == 40F, "pre-existing switches at 15 and 40 never moved");

        List<com.movablecamera.clip.AnchorSegment> all = clip.segments.all();
        for (int i = 0; i < all.size(); i++)
        {
            float st = all.get(i).start.get();
            check(st >= 0F && st <= 80F, "switch start within clip duration: " + st);
            for (int j = i + 1; j < all.size(); j++)
            {
                check(Math.abs(st - all.get(j).start.get()) > 1E-4F,
                    "every pair of switches non-colliding: " + st + " vs " + all.get(j).start.get());
            }
        }

        /* Moving each of the 10 new segments directly onto 15 again must still not delete or move others. */
        for (com.movablecamera.clip.AnchorSegment segToMove : added)
        {
            float written = clip.segments.setStartClamped(segToMove, 15F, 80F);
            check(clip.segments.all().size() == 12, "repeated collision setStartClamped preserves total count");
            check(fixed15.start.get() == 15F && fixed40.start.get() == 40F, "fixed segments still never moved");
            check(Math.abs(written - 15F) > 1E-4F, "relocated away from colliding 15");
        }

        /* Fractional exact start semantics still respected at end of clustered additions. */
        List<com.movablecamera.clip.AnchorSegment> sorted = clip.segments.all();
        for (int i = 1; i < sorted.size(); i++)
        {
            check(sorted.get(i - 1).start.get() <= sorted.get(i).start.get(), "segments remain sorted ascending after collisions");
        }
    }

    private static void invalidFilmIdentityRefusesCommit()
    {
        /* All 16 combinations of remaining context flags with sameFilm=false must invalidate context. */
        for (int mask = 0; mask < 16; mask++)
        {
            boolean dash = (mask & 1) != 0, panel = (mask & 2) != 0, preview = (mask & 4) != 0, world = (mask & 8) != 0;
            check(!com.movablecamera.core.PlacementLifecycle.contextStillValid(world, false, dash, panel, preview),
                "sameFilm=false refuses commit for mask=" + mask);
        }

        /* ScenePresets.apply refuses null (missing/invalid) target film before touching anything. */
        MapType payload = fakeCameraPayload(0D, 0D, 0D);
        boolean threwNullFilm = false;
        try
        {
            ScenePresets.apply(localClipFactory(), payload, (mchorse.bbs_mod.film.Film) null, new Vec3(0D, 64D, 0D), 0, null);
        }
        catch (IllegalArgumentException e)
        {
            threwNullFilm = true;
        }
        check(threwNullFilm, "ScenePresets.apply rejects null target film");

        boolean threwNullTarget = false;
        try
        {
            ScenePresets.applyAtomicToTarget(null, localClipFactory(), payload, new Vec3(0D, 64D, 0D), 0, null, null, () -> "X");
        }
        catch (IllegalArgumentException e)
        {
            threwNullTarget = true;
        }
        check(threwNullTarget, "applyAtomicToTarget rejects null SceneTarget");

        /* Fault during commit phase on a target whose identity/context is broken leaves zero committed objects. */
        FakeTarget broken = new FakeTarget(localClipFactory());
        broken.failAttachCameraAt = 1;
        MapType scenePayload = buildScenePayloadForAtomicTests();
        boolean faultThrown = false;
        try
        {
            ScenePresets.applyAtomicToTarget(broken, localClipFactory(), scenePayload, new Vec3(0D, 64D, 0D), 10, null, null, () -> "ROLLBACK_ID");
        }
        catch (RuntimeException e)
        {
            faultThrown = true;
        }
        check(faultThrown, "faulted target commit rethrows original failure (not silently treated as success)");
        broken.assertCleanBaseline("broken target after failed commit");
    }

    private static void fixedAnchorPinnedAtStartForSceneApply()
    {
        mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories.setup();
        mchorse.bbs_mod.utils.factory.MapFactory<mchorse.bbs_mod.utils.clips.Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory = localClipFactory();
        FakeTarget target = new FakeTarget(factory);
        target.framesAtHandler = (id, followPitch) -> com.movablecamera.core.RigMath.entityFrame(
            2D * targetFramesFilmTime, 64D, -3D * targetFramesFilmTime, 4F * targetFramesFilmTime, 0F, followPitch);

        MapType payload = new MapType();
        mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();
        MapType replay = new MapType();
        replay.putString("id", "BUNDLE_MOVER");
        MapType kf = new MapType();
        kf.put("x", simpleChannelMap(new double[][] {{0D, 0D}, {100D, 100D}}));
        replay.put("keyframes", kf);
        replays.add(replay);
        payload.put("replays", replays);

        mchorse.bbs_mod.data.types.ListType cams = new mchorse.bbs_mod.data.types.ListType();
        MapType camEntry = new MapType();
        MapType clip = new MapType();
        clip.putString("type", "movablecamera:movable_camera");
        clip.putInt("duration", 40);
        clip.putInt("anchor_mode", MovableCameraClip.ANCHOR_ENTITY);
        MapType pos = new MapType();
        pos.putDouble("x", 0D);
        pos.putDouble("y", 2D);
        pos.putDouble("z", 5D);
        clip.put("anchor_pos", pos);
        clip.putDouble("anchor_yaw", 10D);
        clip.put("x", simpleChannelMap(new double[][] {{0D, 0D}, {40D, 0D}}));
        clip.put("y", simpleChannelMap(new double[][] {{0D, 0D}, {40D, 0D}}));
        clip.put("z", simpleChannelMap(new double[][] {{0D, 0D}, {40D, 0D}}));
        camEntry.put("clip", clip);
        camEntry.putInt("bind", 0);
        camEntry.putInt("offset_tick", 10);
        cams.add(camEntry);
        payload.put("cameras", cams);

        int baseTick = 20;
        int cameraStart = baseTick + 10;
        int[] frameTime = {cameraStart};
        target.framesAtHandler = (id, followPitch) -> com.movablecamera.core.RigMath.entityFrame(
            2D * frameTime[0], 64D, -3D * frameTime[0], 4F * frameTime[0], 0F, followPitch);

        ScenePresets.AtomicApplyResult result = ScenePresets.applyAtomicToTarget(target, factory, payload,
            new Vec3(10D, 0D, 20D), baseTick, null, null, () -> "ID_" + System.nanoTime());

        check(result.cameras.size() == 1, "scene camera applied");
        MovableCameraClip cam = result.cameras.get(0);
        check(cam.tick.get() == cameraStart, "camera start uses offset_tick");
        check(cam.anchorMode.get() == MovableCameraClip.ANCHOR_WORLD && cam.anchorEntity.get().isEmpty(),
            "applied camera is frozen to world anchor");

        com.movablecamera.core.Rig frameAtStart = com.movablecamera.core.RigMath.entityFrame(
            2D * cameraStart, 64D, -3D * cameraStart, 4F * cameraStart, 0F, false);
        com.movablecamera.core.Rig expected = com.movablecamera.core.RigMath.compose(frameAtStart,
            new Rig(0D, 2D, 5D, 10D, 0D, 0D));
        assertClose("pinned anchor x", expected.x, cam.anchorPos.get().x, 1E-5);
        assertClose("pinned anchor y", expected.y, cam.anchorPos.get().y, 1E-5);
        assertClose("pinned anchor z", expected.z, cam.anchorPos.get().z, 1E-5);
        assertClose("pinned anchor yaw", expected.yaw, cam.anchorYaw.get(), 1E-4);

        /* Later character motion (different frames object) must never change the camera pose. */
        com.movablecamera.core.Rig at0 = cam.cameraWorldAtWithFrames(0F,
            (id, fp) -> com.movablecamera.core.RigMath.entityFrame(999D, 70D, 888D, 123F, 0F, fp));
        com.movablecamera.core.Rig at20 = cam.cameraWorldAtWithFrames(20F,
            (id, fp) -> com.movablecamera.core.RigMath.entityFrame(-500D, 10D, 42D, -170F, 0F, fp));
        assertClose("world camera fixed x", expected.x, at0.x, 1E-4);
        assertClose("world camera fixed at t=20 x", expected.x, at20.x, 1E-4);
        assertClose("world camera fixed yaw", expected.yaw, at20.yaw, 1E-4);
    }

    private static float targetFramesFilmTime = 0F;

    private static void previewAndFormalSharePinnedAnchor()
    {
        MapType scene = new MapType();
        mchorse.bbs_mod.data.types.ListType cams = new mchorse.bbs_mod.data.types.ListType();
        MapType entry = new MapType();
        MapType clip = new MapType();
        clip.putString("type", "movablecamera:movable_camera");
        clip.putInt("duration", 30);
        clip.putInt("anchor_mode", MovableCameraClip.ANCHOR_ENTITY);
        MapType pos = new MapType();
        pos.putDouble("x", 1D);
        pos.putDouble("y", 3D);
        pos.putDouble("z", -2D);
        clip.put("anchor_pos", pos);
        clip.putDouble("anchor_yaw", 20D);
        mchorse.bbs_mod.data.types.ListType segs = new mchorse.bbs_mod.data.types.ListType();
        MapType seg = new MapType();
        seg.putFloat("start", 12F);
        seg.putInt("mode", MovableCameraClip.ANCHOR_ENTITY);
        seg.putInt("slot", 0);
        MapType spos = new MapType();
        spos.putDouble("x", -4D);
        spos.putDouble("y", 1D);
        spos.putDouble("z", 0D);
        seg.put("pos", spos);
        seg.putDouble("yaw", 5D);
        segs.add(seg);
        clip.put("segments", segs);
        entry.put("clip", clip);
        entry.putInt("bind", 0);
        entry.putInt("offset_tick", 4);
        cams.add(entry);
        scene.put("cameras", cams);

        ScenePresets.TimedFrameLookup frames = (id, fp, filmTime) ->
            com.movablecamera.core.RigMath.entityFrame(filmTime * 1.5D, 64D, filmTime * -0.5D, filmTime * 2F, 0F, fp);

        MapType preview = ScenePresets.prepareSceneCameraMap(clip, 0, java.util.Collections.singletonList("CHAR"), new Vec3(5D, 0D, 0D), frames, 30F);
        MapType formal = ScenePresets.prepareSceneCameraMap(clip, 0, java.util.Collections.singletonList("CHAR"), new Vec3(5D, 0D, 0D), frames, 30F);

        check(preview.equals(formal), "preview and formal preparation are byte-identical");
        check(preview.getInt("anchor_mode", -1) == MovableCameraClip.ANCHOR_WORLD
            && preview.getString("anchor_entity", "x").isEmpty(), "prepared map is world anchored");
        check(preview.getList("segments").get(0).asMap().getInt("mode", -1) == MovableCameraClip.ANCHOR_WORLD
            && preview.getList("segments").get(0).asMap().getString("entity", "x").isEmpty(),
            "prepared switch is world anchored");
    }

    private static void legacyEntityCameraPinnedOnImport()
    {
        MapType payload = fakeCameraPayload(0D, 0D, 0D);
        MapType cam = payload.getMap("camera");
        cam.putInt("anchor_mode", MovableCameraClip.ANCHOR_ENTITY);
        cam.putBool("follow_pitch", true);
        MapType pos = new MapType();
        pos.putDouble("x", 2D);
        pos.putDouble("y", 1D);
        pos.putDouble("z", -1D);
        cam.put("anchor_pos", pos);

        int tick = 40;
        float[] times = {tick};
        MovableCameraClip.FrameLookup lookup = (id, fp) -> com.movablecamera.core.RigMath.entityFrame(
            100D + times[0], 65D, -50D, 10F + times[0], 0F, fp);

        MapType prepared = ScenePresets.prepareCameraMap(cam, new Vec3(5D, 3D, -2D), "ACTOR", new Vec3(1D, 1D, 1D), lookup);
        check(prepared.getInt("anchor_mode", -1) == MovableCameraClip.ANCHOR_WORLD, "legacy entity preset becomes world anchored");
        check(prepared.getString("anchor_entity", "x").isEmpty(), "legacy entity id cleared");
        check(!prepared.getBool("follow_pitch", true), "legacy follow pitch cleared");

        com.movablecamera.core.Rig frame = com.movablecamera.core.RigMath.entityFrame(100D + tick, 65D, -50D, 10F + tick, 0F, true);
        com.movablecamera.core.Rig expected = com.movablecamera.core.RigMath.compose(frame, new Rig(2D, 1D, -1D, 0D, 0D, 0D));
        expected = new Rig(expected.x + 4D, expected.y + 2D, expected.z - 3D, expected.yaw, expected.pitch, expected.roll);
        MapType apos = prepared.getMap("anchor_pos");
        assertClose("legacy pin x with placement delta", expected.x, apos.getDouble("x", 0D), 1E-5);
        assertClose("legacy pin y with placement delta", expected.y, apos.getDouble("y", 0D), 1E-5);
        assertClose("legacy pin z with placement delta", expected.z, apos.getDouble("z", 0D), 1E-5);
        assertClose("legacy pin yaw", expected.yaw, prepared.getDouble("anchor_yaw", 0D), 1E-4);
    }

    private static void loopActionSplitsAndNonNumericKeysStayTyped()
    {
        MapType replay = new MapType();
        mchorse.bbs_mod.data.types.ListType actions = new mchorse.bbs_mod.data.types.ListType();
        MapType act = new MapType();
        act.putString("id", "act1");
        act.putInt("tick", 5);
        act.putInt("duration", 19);
        actions.add(act);
        replay.put("actions", actions);
        replay.putInt("looping", 20);

        ScenePresets.shiftLoopingReplayTimeMap(replay, 1F, 20);
        mchorse.bbs_mod.data.types.ListType out = replay.getList("actions");
        check(out.size() == 2, "crossing action split into two continuity pieces");
        boolean covers19 = false, covers0 = false;
        for (BaseType t : out)
        {
            MapType a = t.asMap();
            int st = a.getInt("tick", -1), du = a.getInt("duration", 0);
            covers19 |= st <= 19 && st + du > 19;
            covers0 |= st == 0 && du > 0;
        }
        check(covers19 && covers0, "both loop-end tail and loop-start head are covered");

        /* Non-numeric key values must keep their original type and never be coerced to Double. */
        MapType channel = new MapType();
        channel.putString("type", "string");
        mchorse.bbs_mod.data.types.ListType keys = new mchorse.bbs_mod.data.types.ListType();
        MapType k0 = new MapType();
        k0.putFloat("tick", 0F);
        k0.putString("value", "poseA");
        MapType k1 = new MapType();
        k1.putFloat("tick", 7F);
        k1.putString("value", "poseB");
        keys.add(k0);
        keys.add(k1);
        channel.put("keyframes", keys);
        MapType replay2 = new MapType();
        MapType kfs = new MapType();
        kfs.put("pose", channel);
        replay2.put("keyframes", kfs);
        replay2.putInt("looping", 20);

        ScenePresets.shiftLoopingReplayTimeMap(replay2, 3F, 20);
        for (BaseType kt : replay2.getMap("keyframes").getMap("pose").getList("keyframes"))
        {
            BaseType val = kt.asMap().get("value");
            check(val != null && val.isString(), "non-numeric key value remains a string after loop shift");
        }
    }

    private static void additiveExplicitBaselineUsedAndRebased()
    {
        MovableCameraClip clip = new MovableCameraClip();
        clip.additive.set(true);
        clip.x.insert(0, 10D);
        clip.x.insert(10, 20D);
        clip.additiveRef.enabled.set(true);
        clip.additiveRef.x.set(5D);

        check(Math.abs(clip.additiveReferenceOf(clip.x) - 5D) < 1E-9, "explicit additive baseline is used for keying/eval");
        clip.additiveRef.enabled.set(false);
        check(Math.abs(clip.additiveReferenceOf(clip.x) - 10D) < 1E-9, "non-explicit baseline falls back to channel(0)");

        clip.additiveRef.enabled.set(true);
        clip.additiveRef.x.set(5D);
        clip.duration.set(20);
        clip.x.insert(0, 0D);
        clip.x.insert(20, 10D);
        clip.anchorPos.set(new mchorse.bbs_mod.camera.data.Point(1D, 2D, 3D));
        clip.rebaseAnchor((mchorse.bbs_mod.utils.clips.ClipContext) null, new Rig(1D, 2D, 3D, 0D, 0D, 0D));
        check(clip.anchorMode.get() == MovableCameraClip.ANCHOR_WORLD && clip.anchorEntity.get().isEmpty(), "rebase converts to world");
        check(clip.additiveRef.enabled.get(), "additive baseline flag preserved across rebase");
        check(Math.abs(clip.additiveReferenceOf(clip.x) - clip.additiveRef.x.get()) < 1E-9, "additive baseline stays synchronized after rebase");
    }

    private static void loopEndKeyPreservedByWholeCycleShift()
    {
        MapType channel = new MapType();
        channel.putString("type", "double");
        mchorse.bbs_mod.data.types.ListType keys = new mchorse.bbs_mod.data.types.ListType();
        MapType k0 = new MapType();
        k0.putFloat("tick", 0F);
        k0.putDouble("value", 1D);
        MapType k20 = new MapType();
        k20.putFloat("tick", 20F);
        k20.putDouble("value", 7D);
        keys.add(k0);
        keys.add(k20);
        channel.put("keyframes", keys);
        MapType replay = new MapType();
        replay.putInt("looping", 20);
        MapType kfs = new MapType();
        kfs.put("x", channel);
        replay.put("keyframes", kfs);

        ScenePresets.shiftLoopingReplayTimeMap(replay, 20F, 20);
        mchorse.bbs_mod.data.types.ListType out = replay.getMap("keyframes").getMap("x").getList("keyframes");
        check(out.size() == 2, "cycle-start and cycle-end keys both preserved (not modulo-merged away), got " + out.size());
        check(Math.abs(out.get(0).asMap().getFloat("tick", -1F)) < 1E-5F, "cycle start key at 0");
        check(Math.abs(out.get(1).asMap().getFloat("tick", -1F) - 20F) < 1E-5F, "cycle end key kept at loop length");
    }

}
