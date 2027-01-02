package com.movablecamera.client;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import com.movablecamera.clip.AnchorSegment;
import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.Vec3;
import com.movablecamera.preset.PresetEntry;
import com.movablecamera.preset.PresetKind;
import com.movablecamera.preset.PresetStore;
import com.movablecamera.preset.ScenePresets;
import com.movablecamera.preset.PresetPrecheck;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.data.DataToString;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.ui.EditorLayoutNode;
import mchorse.bbs_mod.settings.values.ui.ValueEditorLayout;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.film.UIClipsPanel;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.film.controller.UIFilmController;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.UIBaseMenu;
import mchorse.bbs_mod.ui.framework.elements.IUIElement;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.UISection;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.utils.EventPropagation;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.utils.clips.Clip;
import net.minecraft.client.MinecraftClient;

/**
 * Headless regression tests for Movable Camera v1.6.0's broken right properties panel and broken
 * placement preview. Runs the real production classes (UIClipsPanel.pickClip, UIClip.createPanel,
 * UIMovableCameraClip, UIDashboard/UIDockLayout, UIPlacementDockPanel, UIFilmController,
 * MovableCameraTool, PlacementStage, UIPresetLibrarySettingsView, UIPresetBrowserOverlay) inside
 * BBS's real registered addon factories. Never launches a Minecraft client or server.
 */
public final class MovableCameraUiSelfTest
{
    private static int passed;
    private static int failed;

    private interface Check
    {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception
    {
        HeadlessBbsEnvironment.ensureInitialized();

        test("worldSwitchClipRoundTrip", MovableCameraUiSelfTest::worldSwitchClipRoundTrip);
        test("clipPanelConstructsThroughPickClipWithAllSections", MovableCameraUiSelfTest::clipPanelConstructsThroughPickClipWithAllSections);
        test("layerAnchorInputsFollowSwitchAndRejectStaleEdits", MovableCameraUiSelfTest::layerAnchorInputsFollowSwitchAndRejectStaleEdits);
        test("anchorPrecisionAndSnap", MovableCameraUiSelfTest::anchorPrecisionAndSnap);
        test("anchorDraftReleaseCancelAndUndo", MovableCameraUiSelfTest::anchorDraftReleaseCancelAndUndo);
        test("layerEntrySurvivesReleaseAndButtonsAndConfirmsOnce", MovableCameraUiSelfTest::layerEntrySurvivesReleaseAndButtonsAndConfirmsOnce);
        test("cancelAndEscRestoreFilmLayoutAndPropertiesPanel", MovableCameraUiSelfTest::cancelAndEscRestoreFilmLayoutAndPropertiesPanel);
        test("dockHiddenOrInactiveStillShowsDockAndRestores", MovableCameraUiSelfTest::dockHiddenOrInactiveStillShowsDockAndRestores);
        test("settingsEntryWithoutSelectedLayerWorks", MovableCameraUiSelfTest::settingsEntryWithoutSelectedLayerWorks);
        test("settingsLaunchFailureKeepsSettingsOpenWithError", MovableCameraUiSelfTest::settingsLaunchFailureKeepsSettingsOpenWithError);
        test("largeBrowserFailureKeepsBrowserOpenAndSuccessWorks", MovableCameraUiSelfTest::largeBrowserFailureKeepsBrowserOpenAndSuccessWorks);
        test("contextWorldFilmAndEditorClosureExitPreviewSafely", MovableCameraUiSelfTest::contextWorldFilmAndEditorClosureExitPreviewSafely);
        test("freeViewRotationFullMouseDispatchAndFinalCamera", MovableCameraUiSelfTest::freeViewRotationFullMouseDispatchAndFinalCamera);
        test("layerEntryReuseMultiCharacterCancelUndoAndIdentity", MovableCameraUiSelfTest::layerEntryReuseMultiCharacterCancelUndoAndIdentity);
        test("scenePresetConfirmKeepsCameraAndCharactersIndependent", MovableCameraUiSelfTest::scenePresetConfirmKeepsCameraAndCharactersIndependent);
        test("compiledBytecodeContractsHold", MovableCameraUiSelfTest::compiledBytecodeContractsHold);

        System.out.println();
        System.out.println("MovableCamera UI self-test: " + passed + " passed, " + failed + " failed.");

        if (failed > 0)
        {
            System.exit(1);
        }
    }

    private static void test(String name, Check check)
    {
        try
        {
            PlacementStage.cancelCurrent(false);
            check.run();
            passed += 1;
            System.out.println("  PASS  " + name);
        }
        catch (Throwable t)
        {
            failed += 1;
            System.out.println("  FAIL  " + name + ": " + t);
            t.printStackTrace(System.out);
            try
            {
                PlacementStage.cancelCurrent(false);
            }
            catch (Throwable ignored)
            {}
        }
    }

    private static void check(boolean condition, String message)
    {
        if (!condition)
        {
            throw new AssertionError(message);
        }
    }

    private static Object invoke(Object target, String name, Class<?>[] types, Object... args) throws Exception
    {
        Method m = target.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);

        try
        {
            return m.invoke(target, args);
        }
        catch (InvocationTargetException e)
        {
            Throwable cause = e.getCause();

            if (cause instanceof Exception exception)
            {
                throw exception;
            }
            if (cause instanceof Error error)
            {
                throw error;
            }

            throw e;
        }
    }

    private static Object invokeStatic(Class<?> cls, String name, Class<?>[] types, Object... args) throws Exception
    {
        Method m = cls.getDeclaredMethod(name, types);
        m.setAccessible(true);

        try
        {
            return m.invoke(null, args);
        }
        catch (InvocationTargetException e)
        {
            Throwable cause = e.getCause();

            if (cause instanceof Exception exception)
            {
                throw exception;
            }
            if (cause instanceof Error error)
            {
                throw error;
            }

            throw e;
        }
    }

    private static PresetStore store()
    {
        return MovableCameraStore.get();
    }

    private static PresetEntry makeCameraPreset(String name, String filmId) throws Exception
    {
        Film film = new Film();
        film.setId(filmId);

        MovableCameraClip source = new MovableCameraClip();
        source.title.set(name + "_clip");
        source.anchorMode.set(MovableCameraClip.ANCHOR_WORLD);
        source.duration.set(40);
        source.x.insert(0F, 0D);
        source.x.insert(20F, 5D);
        source.x.insert(40F, 10D);
        source.y.insert(0F, 1D);
        source.z.insert(0F, 2D);

        PresetEntry entry = new PresetEntry();
        entry.kind = PresetKind.CAMERA;
        entry.name = name;
        entry.source = filmId;
        entry.payload = ScenePresets.captureCamera(source);

        PresetEntry saved = store().create(entry);
        check(saved != null, "preset saved into library store");

        return saved;
    }

    private static MovableCameraClip addMovableLayer(Film film, String title, double x0, double x1)
    {
        MovableCameraClip clip = new MovableCameraClip();
        clip.title.set(title);
        clip.duration.set(40);
        clip.x.insert(0F, x0);
        clip.x.insert(40F, x1);
        film.camera.addClip(clip);

        return clip;
    }

    private static UIPlacementDockPanel findDockPanel(UIFilmPanel fp)
    {
        if (fp == null || fp.editArea == null)
        {
            return null;
        }

        for (IUIElement child : fp.editArea.getChildren())
        {
            if (child instanceof UIPlacementDockPanel panel)
            {
                return panel;
            }
        }

        return null;
    }

    private static <T> List<T> descendants(UIElement root, Class<T> type)
    {
        List<T> out = new ArrayList<>();

        if (root == null)
        {
            return out;
        }

        for (IUIElement child : root.getChildren())
        {
            if (type.isInstance(child))
            {
                out.add(type.cast(child));
            }

            if (child instanceof UIElement childElement)
            {
                out.addAll(descendants(childElement, type));
            }
        }

        return out;
    }

    private static void layout(UIFilmPanel fp)
    {
        UIDashboard dash = fp.dashboard;
        dash.resize(1280, 720);
        fp.dock.setupFlex(true);
        fp.resize();
        fp.editArea.resize();
    }

    /** Real screen-space click+release through UIBaseMenu root dispatch, scrolling inside UIScrollView as needed. */
    private static void clickReal(UIFilmPanel fp, UIButton button) throws Exception
    {
        layout(fp);

        UIScrollView containingScroll = null;

        for (UIElement e = button.getParent(); e != null; e = e.getParent())
        {
            if (e instanceof UIScrollView sv)
            {
                containingScroll = sv;
                break;
            }
        }

        if (containingScroll != null)
        {
            containingScroll.resize();

            double desired = (button.area.my() - containingScroll.area.y) - containingScroll.area.h / 2D;
            containingScroll.scroll.setScroll(Math.max(0D, desired));
            containingScroll.resize();
        }

        double totalScroll = 0D;

        for (UIElement e = button.getParent(); e != null; e = e.getParent())
        {
            if (e instanceof UIScrollView sv)
            {
                totalScroll += sv.scroll.getScroll();
            }
        }

        int mx = button.area.mx();
        int my = (int) Math.round(button.area.my() - totalScroll);

        if (containingScroll != null)
        {
            check(mx >= containingScroll.area.x && mx < containingScroll.area.ex()
                    && my >= containingScroll.area.y && my < containingScroll.area.ey(),
                "button screen point must be inside its UIScrollView viewport (my=" + my + ", view="
                    + containingScroll.area.y + ".." + containingScroll.area.ey() + ")");
        }

        UIContext context = fp.dashboard.context;
        context.setMouse(mx, my, 0);
        boolean clicked = fp.dashboard.mouseClicked(mx, my, 0);
        check(clicked, "mouseClicked dispatch must be handled at (" + mx + "," + my + ") for button " + button.label.get());
        fp.dashboard.mouseReleased(mx, my, 0);
    }

    private static void pressAndRelease(UIFilmPanel fp, int x, int y, int button)
    {
        UIContext context = fp.dashboard.context;
        context.setMouse(x, y, button);
        fp.dashboard.mouseClicked(x, y, button);
        context.setMouse(x, y, button);
        fp.dashboard.mouseReleased(x, y, button);
    }

    private static void pressEscape(UIFilmPanel fp)
    {
        UIContext context = fp.dashboard.context;
        context.setKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        fp.dashboard.getRoot().keyPressed(context);
        context.setKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
        fp.dashboard.getRoot().keyPressed(context);
    }

    /* ------------------------------------------------------------ tests */

    private static void worldSwitchClipRoundTrip() throws Exception
    {
        var film = HeadlessBbsEnvironment.openFreshFilm("world_switch_test");
        var cue = new com.movablecamera.clip.WorldSwitchClip();
        cue.world.set("City_B");
        cue.film.set("第二幕/镜头");
        cue.tick.set(123);
        cue.duration.set(8);
        cue.start.set(51);
        cue.effect.set(2);
        cue.hold.set(5);
        cue.in.set(16);
        cue.autoplay.set(false);
        film.camera.addClip(cue);
        var panel = HeadlessBbsEnvironment.filmPanel();
        panel.cameraEditor.pickClip(cue);
        check(panel.cameraEditor.getClip() == cue, "BBS registered world switch panel");
        var view = HeadlessBbsEnvironment.get(panel.cameraEditor, "panel");
        check(view instanceof com.movablecamera.client.world.UIWorldSwitchClip, "production panel created");
        check(findButtonByLabel((UIElement) view, net.minecraft.text.Text.translatable(
            "movablecamera.worlds.preload").getString()) != null, "preload button in clip properties");
        check(findButtonByLabel((UIElement) view, net.minecraft.text.Text.translatable(
            "movablecamera.worlds.pick_start").getString()) != null, "target timeline button in clip properties");
        com.movablecamera.client.world.FilmTransitionTest.realFilm(film);
        var duplicate = (com.movablecamera.clip.WorldSwitchClip) cue.copy();
        check(duplicate.toData().equals(cue.toData()), "clipboard retains all properties");
        var loaded = new Film();
        loaded.fromData(film.toData());
        var result = loaded.camera.getClips(com.movablecamera.clip.WorldSwitchClip.class);
        check(result.size() == 1 && result.get(0).toData().equals(cue.toData()), "BBS film round trip");
        var runner = panel.getRunner();
        var context = runner.getContext();
        context.setup(123, 0);
        var position = new mchorse.bbs_mod.camera.data.Position();
        position.point.x = 111;
        position.angle.yaw = 43;
        context.apply(cue, position);
        check(position.point.x == 111 && position.angle.yaw == 43, "sampling never alters position");
        panel.setCursor(130);
        panel.setCursor(123);
        check(!panel.isRunning() && panel.getCursor() == 123, "scrub remains stopped");
    }

    private static void clipPanelConstructsThroughPickClipWithAllSections() throws Exception
    {
        Film film = HeadlessBbsEnvironment.openFreshFilm("ui_clip_sections");
        MovableCameraClip layer = addMovableLayer(film, "MovableLayer", 0D, 12D);

        UIClipsPanel cameraEditor = HeadlessBbsEnvironment.filmPanel().cameraEditor;

        /* If construction throws, BBS's UIClipsPanel.pickClip catches Exception and leaves getClip() null. */
        cameraEditor.pickClip(layer);

        check(cameraEditor.getClip() == layer, "pickClip must open clip in properties editor (was null due to swallowed NPE)");
        UIMovableCameraClip ui = findClipUiPanel(cameraEditor, layer);
        check(ui != null, "UIClipsPanel properties panel field holds UIMovableCameraClip");
        check(ui.getParent() == HeadlessBbsEnvironment.filmPanel().editArea
            || ui.getParent() != null, "properties UIClip attached to a parent container");

        check(ui.panels != null && ui.panels.getParent() == ui, "stock panels scroll view attached to UIMovableCameraClip");
        check(ui.title != null && ui.layer != null && ui.tick != null && ui.duration != null, "stock clip fields exist");
        check(ui.keyframes != null && ui.edit != null && ui.additive != null, "stock keyframe editor controls exist");

        Object anchorSection = HeadlessBbsEnvironment.get(ui, "anchorSection");
        Object switchesSection = HeadlessBbsEnvironment.get(ui, "switchesSection");
        check(anchorSection instanceof UISection && ui.panels.getChildren().contains(anchorSection), "anchor section in panels");
        check(switchesSection instanceof UISection && ui.panels.getChildren().contains(switchesSection), "switches section in panels");

        int presetSections = 0;
        UISection presetSection = null;

        for (IUIElement child : ui.panels.getChildren())
        {
            if (child instanceof UISection section && section.title.label == MCKeys.SECTION_PRESETS)
            {
                presetSections += 1;
                presetSection = section;
            }
        }

        check(presetSections == 1, "exactly one preset section in panels (found " + presetSections + ")");
        check(presetSection != null && presetSection.fields != null, "preset section fields container exists");

        List<IUIElement> sectionFields = presetSection.fields.getChildren();
        check(sectionFields.size() == 5, "preset section has 5 direct field rows (search, filter row, list, place, save/library row); got " + sectionFields.size());

        Object presetFilter = HeadlessBbsEnvironment.get(ui, "presetFilter");
        Object presetStore = HeadlessBbsEnvironment.get(ui, "presetStore");
        Object rowButtons = HeadlessBbsEnvironment.get(ui, "presetRowButtons");
        Object rowIds = HeadlessBbsEnvironment.get(ui, "presetRowIds");
        check(presetFilter != null && presetStore != null && rowButtons != null && rowIds != null, "preset backing fields initialized");

        UIButton placeBtn = (UIButton) HeadlessBbsEnvironment.get(ui, "presetPlaceButton");
        UIButton saveBtn = (UIButton) HeadlessBbsEnvironment.get(ui, "presetSaveButton");
        UIButton libBtn = (UIButton) HeadlessBbsEnvironment.get(ui, "presetLibraryButton");
        UITrackpad anchorX = findTrackpadIn(anchorSection, MCKeys.ANCHOR_POS_X);
        check(placeBtn != null && sectionFields.contains(placeBtn), "place preview button directly in preset section");
        check(saveBtn != null && isDescendantOf(saveBtn, presetSection), "save preset button inside preset section");
        check(libBtn != null && isDescendantOf(libBtn, presetSection), "full library button inside preset section");
        check(anchorX != null && isDescendantOf(anchorX, (UIElement) anchorSection), "anchor trackpad inside anchor section");

        /* Populate library and verify list rows render and selection works. */
        makeCameraPreset("SectionPresetA", film.getId());
        makeCameraPreset("SectionPresetB", film.getId());
        ui.fillData();

        UIElement presetRowsBox = (UIElement) HeadlessBbsEnvironment.get(ui, "presetRowsBox");
        check(presetRowsBox != null && presetRowsBox.getChildren().size() >= 2, "presetRowsBox shows library preset rows");

        @SuppressWarnings("unchecked")
        List<UIButton> rows = (List<UIButton>) HeadlessBbsEnvironment.get(ui, "presetRowButtons");
        check(rows.size() >= 2, "presetRowButtons populated after fillData");

        UIButton priorRow = rows.get(1);
        UIContext ctx = HeadlessBbsEnvironment.filmPanel().dashboard.context;
        ctx.setMouse(rows.get(1).area.mx(), rows.get(1).area.my(), 0);
        rows.get(1).subMouseClicked(ctx);
        String selectedId = (String) HeadlessBbsEnvironment.get(ui, "selectedPresetId");
        String expectedRowId = (String) getFieldFromList(ui, "presetRowIds", 1);
        check(expectedRowId != null && expectedRowId.equals(selectedId), "clicking preset row selects its preset id (" + selectedId + " vs " + expectedRowId + ")");
        check(!selectedId.isEmpty(), "selected preset id non-empty");
        check(rows.get(1) == priorRow, "selecting one row never rebuilds the preset list");

        /* Verify non-zero area and visible row heights after real resize. */
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        layout(fp);
        ui.area.set(0, 0, 300, 700);
        ui.resize();

        check(ui.panels.area.w > 0 && ui.panels.area.h > 0, "panels scroll view has non-zero size");
        check(presetSection.area.w > 0 && presetSection.area.h > 40, "preset section has non-zero expanded area height=" + presetSection.area.h);
        check(presetRowsBox.area.h > 0, "presetRowsBox has non-zero height after resize=" + presetRowsBox.area.h);
        for (UIButton row : rows)
        {
            check(row.area.w > 0 && row.area.h > 0, "preset row button has positive dimensions");
        }

        fp.cameraEditor.pickClip(null);
    }

    private static void anchorPrecisionAndSnap()
    {
        DragDelta axis = new DragDelta();
        check(axis.sample(4D, false, false, 1D) == 4D, "normal motion");
        check(axis.sample(4D, true, false, 1D) == 4D, "holding Shift cannot move a stationary handle");
        check(axis.sample(9D, true, false, 1D) == 4.5D, "only new movement slows down");
        check(axis.sample(9D, false, false, 1D) == 4.5D, "releasing Shift cannot jump");
        check(axis.sample(9D, false, true, 1D) == 5D, "snap relative to press");
        check(axis.sample(9D, false, false, 1D) == 5D, "releasing Ctrl preserves snapped position");
        check(axis.sample(10D, false, false, 1D) == 6D, "continue from last displayed value");
        check(axis.sample(Double.NaN, false, false, 1D) == 6D, "invalid sample cannot poison state");
        DragDelta angle = new DragDelta();
        check(angle.sample(-7.5D, false, true, 15D) == -15D, "negative half-steps round away from zero");
        check(angle.sample(378D, false, true, 15D) == 375D, "rotation snap preserves accumulated turns");
        check(new DragDelta().sample(18D, true, true, 15D) == 1.5D, "fine rotation");
        check(Math.abs(new DragDelta().sample(-2.6D, true, true, 1D) + .3D) < 1E-10D, "fine translation");
    }

    private static void anchorDraftReleaseCancelAndUndo() throws Exception
    {
        Film film = HeadlessBbsEnvironment.openFreshFilm("anchor_preview_transaction");
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        MovableCameraClip layer = addMovableLayer(film, "Drag", 0D, 10D);
        fp.setFlight(false);
        fp.setCursor(0);
        fp.cameraEditor.pickClip(layer);
        layout(fp);
        UIContext ctx = fp.dashboard.context;
        AnchorGizmo gizmo = new AnchorGizmo(fp.getController());
        UIMovableCameraClip ui = findClipUiPanel(fp.cameraEditor, layer);
        UITrackpad[] values = (UITrackpad[]) HeadlessBbsEnvironment.get(ui, "anchorInputs");
        var viewport = fp.preview.getViewport();
        int x = viewport.mx(), y = viewport.my();
        var eye = fp.getWorldCamera().position;
        var start = new com.movablecamera.core.Rig(eye.x, eye.y, eye.z - 10D, 725D, 4D, -2D);
        layer.setBaseOffset(start);
        fp.lastView.identity();
        fp.lastProjection.setPerspective((float) Math.toRadians(60D), (float) viewport.w / viewport.h, .1F, 500F);
        fp.flushUndo();
        var history = fp.getUndoHandler().getUndoManager();
        var prior = history.getCurrentUndo();
        var initial = layer.toData();
        check(gizmo.activeClip() == layer, "layer is an editable preview");
        ctx.setMouse(x, y, 0);
        check(gizmo.click(ctx), "horizontal center handle works even at eye height");
        ctx.setMouse(x + 45, y - 17, 0);
        gizmo.update(ctx);
        AnchorGizmo.Draft draft = AnchorGizmo.draftFor(layer);
        check(draft != null && draft.offset().x > start.x && draft.offset().z < start.z, "screen-right and forward XZ preview");
        check(draft.offset().yaw == 725D && draft.offset().y == start.y, "translation preserves multi-turn angles and height");
        check(layer.toData().equals(initial) && layer.anchorOffset().x == start.x, "preview is not film data");
        check(layer.anchorWorldAt(0, false, null, fp.getRunner().getContext()).x == draft.offset().x, "live editor sees the preview");
        check(layer.anchorWorldAt(0, false, null, new mchorse.bbs_mod.camera.clips.CameraClipContext()).x == start.x,
            "unrelated camera context ignores preview");
        MovableCameraClip copy = (MovableCameraClip) layer.copy();
        check(copy.anchorOffset().x == start.x, "copy cannot bake a pending drag");
        draft.applyToCopy(copy);
        check(copy.anchorOffset().x == draft.offset().x && layer.anchorOffset().x == start.x, "only isolated trajectory uses draft");
        invoke(ui, "refreshAnchor", new Class<?>[] {boolean.class}, false);
        check(Math.abs(values[0].getValue() - draft.offset().x) < .0001, "inline fields match the overlay");
        for (int i = 0; i < 10; i++) { gizmo.update(ctx); fp.flushUndo(); }
        check(AnchorGizmo.draftFor(layer) == draft && history.getCurrentUndo() == prior, "stationary frames produce neither drift nor history");
        ctx.setMouse(x + 45, y, 1);
        check(gizmo.click(ctx) && gizmo.release(ctx) && gizmo.isDragging(), "a second button cannot steal or restart the drag");
        check(gizmo.cancelDragRestore() && AnchorGizmo.draftFor(layer) == null && layer.toData().equals(initial), "Esc drops the draft");
        ctx.setMouse(x, y, 0);
        check(gizmo.click(ctx), "new drag after cancel");
        ctx.setMouse(x + 60, y, 0);
        gizmo.update(ctx);
        ctx.setMouse(x, y, 0);
        check(gizmo.release(ctx) && layer.toData().equals(initial) && history.getCurrentUndo() == prior, "drag back, no phantom undo");
        check(gizmo.click(ctx), "start quick drag");
        ctx.setMouse(x + 28, y, 0);
        check(gizmo.release(ctx) && layer.anchorOffset().x > start.x, "release captures movement before a render update");
        double finalX = layer.anchorOffset().x;
        check(history.getCurrentUndo() != prior && history.undo(film), "move creates one undo");
        check(layer.anchorOffset().x == start.x && history.getCurrentUndo() == prior, "one undo restores the entire drag");
        check(history.redo(film) && layer.anchorOffset().x == finalX, "redo restores final sample");
        fp.cameraEditor.pickClip(null);
    }

    private static void layerAnchorInputsFollowSwitchAndRejectStaleEdits() throws Exception
    {
        Film film = HeadlessBbsEnvironment.openFreshFilm("ui_layer_anchor_target");
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        MovableCameraClip layer = addMovableLayer(film, "Anchor target", 0D, 12D);
        layer.anchorYaw.set(13D);
        layer.showGizmo.set(false);
        AnchorSegment segment = new AnchorSegment("");
        segment.start.set(12F);
        segment.mode.set(MovableCameraClip.ANCHOR_WORLD);
        segment.yaw.set(51D);
        layer.segments.addSegment(segment);
        fp.setCursor(0);
        fp.cameraEditor.pickClip(layer);
        UIMovableCameraClip ui = findClipUiPanel(fp.cameraEditor, layer);
        check(ui != null, "open panel for mixed base and switched bindings");
        UITrackpad[] inputs = (UITrackpad[]) HeadlessBbsEnvironment.get(ui, "anchorInputs");
        UIButton[] modes = (UIButton[]) HeadlessBbsEnvironment.get(ui, "gizmoModes");
        UIButton current = (UIButton) HeadlessBbsEnvironment.get(ui, "activeSwitchButton");
        UIButton reset = (UIButton) HeadlessBbsEnvironment.get(ui, "resetButton");
        check(ui.panels.getChildren().get(2) == HeadlessBbsEnvironment.get(ui, "anchorSection"), "anchor controls immediately after metadata");
        check(!current.isVisible() && inputs[3].getValue() == 13D, "before first switch the fields show the base");
        UIContext ctx = fp.dashboard.context;
        modes[2].area.set(40, 50, 80, 20);
        ctx.setMouse(80, 60, 0);
        modes[2].subMouseClicked(ctx);
        check(layer.gizmoMode.get() == 2 && layer.showGizmo.get(), "one click picks Both and reveals a hidden manipulator");
        inputs[0].setValueAndNotify(4D);
        inputs[4].setValueAndNotify(8D);
        check(layer.anchorPos.get().x == 4D && layer.anchorPitch.get() == 8D, "programmatic selection edits position and angle consistently");
        fp.setCursor(12);
        invoke(ui, "refreshAnchor", new Class<?>[] {boolean.class}, false);
        check(current.isVisible() && current.label.get().contains("@12") && inputs[3].getValue() == 51D, "exact switch boundary presents the active segment");
        check(!((UIButton) HeadlessBbsEnvironment.get(ui, "rebaseButton")).isVisible(), "no whole-layer rebase when editing a segment");
        inputs[0].setValueAndNotify(-7.25D);
        inputs[3].setValueAndNotify(23D);
        check(segment.pos.get().x == -7.25D && segment.yaw.get() == 23D, "inline edits address precisely the active segment");
        check(layer.anchorPos.get().x == 4D && layer.anchorYaw.get() == 13D, "segment edits leave the base alone");
        segment.roll.set(33D);
        invoke(ui, "refreshAnchor", new Class<?>[] {boolean.class}, false);
        check(inputs[5].getValue() == 33D, "external gizmo movement appears without rebuilding the panel");
        reset.area.set(40, 80, 80, 20);
        ctx.setMouse(80, 90, 0);
        reset.subMouseClicked(ctx);
        check(segment.pos.get().x == 0D && segment.yaw.get() == 0D && segment.roll.get() == 0D
            && layer.anchorPos.get().x == 4D && segment.start.get() == 12F, "reset affects only segment offsets");
        layer.segments.clearSegments();
        inputs[0].setValueAndNotify(309D);
        check(layer.anchorPos.get().x == 4D && segment.pos.get().x == 0D, "an obsolete callback cannot edit the base or a detached segment");
        invoke(ui, "refreshAnchor", new Class<?>[] {boolean.class}, false);
        check(!current.isVisible() && inputs[0].getValue() == 4D, "base controls return after removal");
        fp.cameraEditor.pickClip(null);
        inputs[0].setValueAndNotify(78D);
        check(layer.anchorPos.get().x == 4D, "a closed panel cannot write through its old field");
    }

    private static boolean isDescendantOf(UIElement child, UIElement ancestor)
    {
        for (UIElement e = child.getParent(); e != null; e = e.getParent())
        {
            if (e == ancestor)
            {
                return true;
            }
        }

        return false;
    }

    private static UITrackpad findTrackpadIn(Object container, IKey tooltip)
    {
        if (container instanceof UIElement element)
        {
            for (UITrackpad t : descendants(element, UITrackpad.class))
            {
                /* anchor x trackpad has point x; just pick first trackpad as existence check */
                return t;
            }
        }

        return null;
    }

    private static Object getFieldFromList(Object target, String fieldName, int index) throws Exception
    {
        return ((List<?>) HeadlessBbsEnvironment.get(target, fieldName)).get(index);
    }

    private static UIMovableCameraClip findClipUiPanel(UIClipsPanel editor, MovableCameraClip clip)
    {
        try
        {
            Object panel = HeadlessBbsEnvironment.get(editor, "panel");
            if (panel instanceof UIMovableCameraClip ui && ui.clip == clip)
            {
                return ui;
            }
        }
        catch (Exception ignored)
        {}

        return null;
    }

    private static void layerEntrySurvivesReleaseAndButtonsAndConfirmsOnce() throws Exception
    {
        Film film = HeadlessBbsEnvironment.openFreshFilm("ui_layer_flow");
        MovableCameraClip layer = addMovableLayer(film, "ExistingLayer", 0D, 4D);
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        layout(fp);

        fp.cameraEditor.pickClip(layer);
        UIMovableCameraClip ui = findClipUiPanel(fp.cameraEditor, layer);
        check(ui != null, "layer UIMovableCameraClip properties panel present before placement");

        PresetEntry preset = makeCameraPreset("LayerFlowPreset", film.getId());
        HeadlessBbsEnvironment.set(ui, "selectedPresetId", preset.id);
        ui.fillData();

        UIButton placeBtn = (UIButton) HeadlessBbsEnvironment.get(ui, "presetPlaceButton");
        check(placeBtn != null && placeBtn.isEnabled(), "layer place preset button enabled");

        Set<Clip> beforeClips = new HashSet<>(film.camera.get());
        int clipsBefore = beforeClips.size();
        String payloadBefore = DataToString.toString(preset.payload);
        int usageBefore = store().get(preset.id).usageCount;
        String layerDataBeforePreview = DataToString.toString(layer.toData());
        int layerNumberBefore = layer.layer.get();
        int layerListIndexBefore = identityIndexOf(film.camera.get(), layer);

        /* Press the real place button via UIButton.subMouseClicked, then release mouse over it. */
        placeBtn.area.set(100, 100, 200, 22);
        UIContext ctx = fp.dashboard.context;
        ctx.setMouse(150, 110, 0);
        placeBtn.subMouseClicked(ctx);

        check(PlacementStage.isActive(), "placement stage active immediately after place button press");
        PlacementStage stage = PlacementStage.get();
        check(stage.targetLayer == layer, "stage recorded exact target layer instance from layer entry");
        check(film.camera.get().size() == clipsBefore && layerDataBeforePreview.equals(DataToString.toString(layer.toData())),
            "preview stage itself never modifies formal target layer before confirm");

        /* The exact reported killer: mouse release over the right dock (outside preview viewport). */
        fp.dashboard.mouseReleased(150, 110, 0);
        check(PlacementStage.isActive() && !stage.isClosed(), "mouse release over right dock must NOT cancel placement preview");

        /* Release inside viewport also must not cancel. */
        fp.dashboard.mouseReleased(fp.preview.area.mx(), fp.preview.area.my(), 0);
        check(PlacementStage.isActive() && !stage.isClosed(), "mouse release inside viewport must NOT cancel placement preview");

        /* stopGizmoInteraction and direct stopTool must never cancel preview. */
        fp.getController().stopGizmoInteraction();
        check(PlacementStage.isActive(), "controller.stopGizmoInteraction must NOT cancel placement preview");

        MovableCameraTool tool = findMovableCameraTool(fp.getController());
        check(tool != null, "MovableCameraTool registered in UIFilmController addonTools via RegisterFilmToolsEvent");
        tool.stopTool();
        check(PlacementStage.isActive(), "MovableCameraTool.stopTool must NOT cancel placement preview");

        /* Stage drag release via full mouse event dispatch (no direct tryStartViewDrag calls). */
        AreaHolder vp = viewport(fp);
        int dxStart = vp.x + vp.w / 2;
        int dyStart = vp.y + vp.h / 2;
        fp.dashboard.mouseClicked(dxStart, dyStart, 1);
        check(stage.inputGuard.isDragging(), "full mouseClicked dispatch starts a stage drag inside viewport");

        fp.dashboard.mouseReleased(dxStart, dyStart, 1);
        check(!stage.inputGuard.isDragging() && stage.dragMode == 0 && stage.viewDragMode == 0, "matching mouse release ends stage view drag");
        check(PlacementStage.isActive(), "stage still active after drag release");

        /* Mid-drag stopTool must end drag safely without cancelling preview (started via mouseClicked). */
        fp.dashboard.mouseClicked(dxStart, dyStart, 1);
        check(stage.inputGuard.isDragging(), "second full mouseClicked started a stage drag");
        tool.stopTool();
        check(!stage.inputGuard.isDragging(), "stopTool ended in-progress stage drag");
        check(PlacementStage.isActive(), "stopTool mid-drag left placement session active");

        /* Right dock panel presence & usability. */
        UIPlacementDockPanel dockPanel = findDockPanel(fp);
        check(dockPanel != null, "UIPlacementDockPanel mounted in editArea");
        check(dockPanel.getParent() == fp.editArea && fp.editArea.getChildren().contains(dockPanel), "dockPanel parent is editArea");
        check(dockPanel.isVisible() && dockPanel.isEnabled(), "dockPanel visible and enabled");

        UIButton playPause = dockPanel.playPauseButton();
        UIButton ground = findButtonByLabel(dockPanel, MCKeys.PLACE_GROUND_BTN.get());
        UIButton reset = findButtonByLabel(dockPanel, MCKeys.PLACE_RESET_BTN.get());
        check(ground != null && reset != null, "ground and reset buttons found in dockPanel");

        boolean playingBefore = stage.previewPlaying;
        clickReal(fp, playPause);
        check(stage.previewPlaying == !playingBefore, "pause button click via real UI dispatch toggles previewPlaying");
        check(PlacementStage.isActive(), "stage still active after pause click");

        clickReal(fp, playPause);
        check(stage.previewPlaying == playingBefore, "second pause/play click toggles back");
        check(PlacementStage.isActive(), "stage still active after play click");

        clickReal(fp, ground);
        check(PlacementStage.isActive(), "ground button click leaves stage active");

        stage.setPlacement(stage.initialPlacement.x + 15D, stage.initialPlacement.y + 3D, stage.initialPlacement.z - 7D);
        clickReal(fp, reset);
        check(Math.abs(stage.placement.x - stage.initialPlacement.x) < 1E-9
            && Math.abs(stage.placement.y - stage.initialPlacement.y) < 1E-9
            && Math.abs(stage.placement.z - stage.initialPlacement.z) < 1E-9, "reset button restores initial placement");
        check(PlacementStage.isActive(), "reset button leaves stage active");

        /* Move placement by a known delta so we can verify keyframes vs placement translation. */
        Vec3 targetPlacement = new Vec3(stage.initialPlacement.x + 30D, stage.initialPlacement.y, stage.initialPlacement.z + 40D);
        stage.setPlacement(targetPlacement.x, targetPlacement.y, targetPlacement.z);

        /* Confirm via real button click. */
        UIButton confirm = dockPanel.confirmButton();
        clickReal(fp, confirm);

        check(stage.isClosed() && !PlacementStage.isActive(), "confirm closes placement stage");
        check(findDockPanel(fp) == null, "dockPanel removed from editArea after confirm");
        check(stage.confirm(false) == false, "calling confirm again on closed stage is a no-op (never double-applies)");

        List<Clip> added = new ArrayList<>();
        for (Clip c : film.camera.get())
        {
            if (!beforeClips.contains(c))
            {
                added.add(c);
            }
        }

        /* Layer-entry single-camera import reuses target layer: zero new layers, identity & layer number kept. */
        check(added.isEmpty(), "layer-entry single-camera import must NOT create any new camera layer (got " + added.size() + ")");
        check(film.camera.get().size() == clipsBefore, "layer-entry single-camera import keeps camera layer count unchanged");
        check(identityIndexOf(film.camera.get(), layer) == layerListIndexBefore, "target layer instance and list position unchanged");
        check(layer.layer.get() == layerNumberBefore, "target layer 'layer' number (level) unchanged");
        check(store().get(preset.id).usageCount == usageBefore + 1, "usageCount incremented exactly once");

        check(layer.x.getKeyframes().size() == 3
            && Math.abs(layer.x.getKeyframes().get(0).getValue() - 0D) < 1E-6
            && Math.abs(layer.x.getKeyframes().get(1).getValue() - 5D) < 1E-6
            && Math.abs(layer.x.getKeyframes().get(2).getValue() - 10D) < 1E-6, "reused layer received preset's keyframes");
        check(layer.anchorMode.get() == MovableCameraClip.ANCHOR_WORLD, "imported camera stays independent (world anchor, no auto-follow)");

        PresetEntry reloaded = store().get(preset.id);
        check(DataToString.toString(reloaded.payload).equals(payloadBefore), "preset payload in library untouched after apply");
        check(store().get(preset.id).usageCount == usageBefore + 1, "repeated confirm on closed stage never touches usageCount again");
    }

    private static int identityIndexOf(List<Clip> list, Object target)
    {
        for (int i = 0; i < list.size(); i++)
        {
            if (list.get(i) == target)
            {
                return i;
            }
        }

        return -1;
    }

    private record AreaHolder(int x, int y, int w, int h) {}

    private static AreaHolder viewport(UIFilmPanel fp)
    {
        mchorse.bbs_mod.ui.utils.Area a = fp.preview.getViewport();
        return new AreaHolder(a.x, a.y, a.w, a.h);
    }

    private static MovableCameraTool findMovableCameraTool(UIFilmController controller) throws Exception
    {
        @SuppressWarnings("unchecked")
        List<Object> tools = (List<Object>) HeadlessBbsEnvironment.get(controller, "addonTools");

        for (Object t : tools)
        {
            if (t instanceof MovableCameraTool mcTool)
            {
                return mcTool;
            }
        }

        return null;
    }

    private static UIButton findButtonByLabel(UIElement root, String labelText)
    {
        for (UIButton b : descendants(root, UIButton.class))
        {
            if (labelText != null && labelText.equals(b.label.get()))
            {
                return b;
            }
        }

        return null;
    }

    private static void cancelAndEscRestoreFilmLayoutAndPropertiesPanel() throws Exception
    {
        Film film = HeadlessBbsEnvironment.openFreshFilm("ui_cancel_flow");
        MovableCameraClip layer = addMovableLayer(film, "KeepMeLayer", 0D, 8D);
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        layout(fp);

        fp.cameraEditor.pickClip(layer);
        UIMovableCameraClip ui = findClipUiPanel(fp.cameraEditor, layer);
        check(ui != null, "initial layer properties panel open");

        PresetEntry preset = makeCameraPreset("CancelPreset", film.getId());
        String layoutId = currentLayoutId(fp);
        ValueEditorLayout layouts = mchorse.bbs_mod.BBSSettings.editorLayoutSettings;
        String rootBeforeData = DataToString.toString(layouts.getLayout(layoutId, EditorLayoutNode::defaultFilmLayout).toData());
        Set<String> hiddenBefore = new HashSet<>(layouts.getHiddenPanels(layoutId));

        /* 1. Cancel via Cancel button. */
        PlacementStage stage1 = PlacementStage.start(fp, preset, "");
        check(PlacementStage.isActive(), "stage started for cancel button test");
        UIPlacementDockPanel dp1 = findDockPanel(fp);
        check(dp1 != null, "dockPanel installed");

        clickReal(fp, dp1.cancelButton());
        check(!PlacementStage.isActive() && stage1.isClosed(), "cancel button closes placement stage");
        check(findDockPanel(fp) == null, "cancel removed dockPanel from editArea");
        assertLayoutMatches(layouts, layoutId, rootBeforeData, hiddenBefore, "cancel restores original layout and hidden set");

        /* 2. Esc with no focused input cancels preview without touching film. */
        PlacementStage stage2 = PlacementStage.start(fp, preset, "");
        check(PlacementStage.isActive(), "stage started for Esc test");
        int countBeforeEsc = film.camera.get().size();

        pressEscape(fp);
        check(!PlacementStage.isActive() && stage2.isClosed(), "Esc cancels placement preview");
        check(film.camera.get().size() == countBeforeEsc, "Esc cancel never writes preset to film");
        assertLayoutMatches(layouts, layoutId, rootBeforeData, hiddenBefore, "Esc cancel restores original layout and hidden set");

        /* 3. Esc while a text/trackpad input holds focus only unfocuses on first Esc, cancels on second. */
        PlacementStage stage3 = PlacementStage.start(fp, preset, "");
        check(PlacementStage.isActive(), "stage started for focused Esc test");
        UIContext ctx = fp.dashboard.context;
        UITrackpad focusedPad = descendants(stage3DockPanel(fp), UITrackpad.class).get(0);
        ctx.activeElement = focusedPad;

        pressEscape(fp);
        check(PlacementStage.isActive(), "first Esc with focused input only unfocuses (does not cancel preview)");
        check(!ctx.isFocused(), "first Esc unfocused the active input");

        pressEscape(fp);
        check(!PlacementStage.isActive() && stage3.isClosed(), "second Esc (unfocused) cancels preview");
        assertLayoutMatches(layouts, layoutId, rootBeforeData, hiddenBefore, "focused Esc flow restores layout");
    }

    private static UIPlacementDockPanel stage3DockPanel(UIFilmPanel fp)
    {
        UIPlacementDockPanel dp = findDockPanel(fp);
        check(dp != null, "expected dock panel mounted");
        return dp;
    }

    private static void assertLayoutMatches(ValueEditorLayout layouts, String layoutId, String expectedRootData,
        Set<String> expectedHidden, String message)
    {
        String actualRoot = DataToString.toString(layouts.getLayout(layoutId, EditorLayoutNode::defaultFilmLayout).toData());
        check(expectedRootData.equals(actualRoot), message + " (root mismatch)");
        check(new HashSet<>(expectedHidden).equals(new HashSet<>(layouts.getHiddenPanels(layoutId))),
            message + " (hidden mismatch: expected " + expectedHidden + ", got " + layouts.getHiddenPanels(layoutId) + ")");
    }

    private static String currentLayoutId(UIFilmPanel fp)
    {
        ValueEditorLayout layouts = mchorse.bbs_mod.BBSSettings.editorLayoutSettings;
        String editorLayoutId = fp.isReplayEditorSelected() ? ValueEditorLayout.FILM_REPLAY : ValueEditorLayout.FILM_CAMERA;
        return layouts.isBound(editorLayoutId) ? editorLayoutId : ValueEditorLayout.FILM;
    }

    private static void dockHiddenOrInactiveStillShowsDockAndRestores() throws Exception
    {
        Film film = HeadlessBbsEnvironment.openFreshFilm("ui_dock_hidden");
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        fp.cameraEditor.pickClip(null);
        check(fp.cameraEditor.getClip() == null, "no selected camera layer for settings-like scenario");

        ValueEditorLayout layouts = mchorse.bbs_mod.BBSSettings.editorLayoutSettings;
        String layoutId = currentLayoutId(fp);
        EditorLayoutNode originalRoot = layouts.getLayout(layoutId, EditorLayoutNode::defaultFilmLayout);
        Set<String> originalHidden = new HashSet<>(layouts.getHiddenPanels(layoutId));

        /* Hide editArea completely from user's dock tree and hidden set. */
        EditorLayoutNode customRoot = EditorLayoutNode.copyWithRemovedPanel(originalRoot, "editArea");
        layouts.setLayout(layoutId, customRoot);
        Set<String> customHidden = new HashSet<>(originalHidden);
        customHidden.add("editArea");
        layouts.setHiddenPanels(layoutId, customHidden);
        fp.dock.setupFlex(true);
        fp.dock.refreshVisibility();

        String customRootData = DataToString.toString(customRoot.toData());
        check(!fp.dock.isPanelActive("editArea"), "precondition: editArea is not active in dock before preview");

        try
        {
            PresetEntry preset = makeCameraPreset("HiddenDockPreset", film.getId());
            PlacementStage stage = PlacementStage.start(fp, preset, "");
            layout(fp);

            check(PlacementStage.isActive(), "placement active with previously hidden editArea");
            UIPlacementDockPanel dp = findDockPanel(fp);
            check(dp != null && dp.getParent() == fp.editArea, "dockPanel mounted in editArea");
            check(fp.dock.isPanelActive("editArea"), "editArea activated as dock stack tab");
            check(fp.editArea.isVisible(), "editArea visible");
            check(fp.editArea.getParent() != null && fp.editArea.getParent().isVisible(), "editArea dock slot container visible");
            check(dp.isVisible() && dp.isEnabled() && dp.canBeSeen(), "dockPanel visible, enabled and canBeSeen through ancestor chain");

            check(dp.area.w > 0 && dp.area.h > 0, "dockPanel has positive width/height (" + dp.area.w + "x" + dp.area.h + ")");
            check(dp.confirmButton().area.w > 0 && dp.confirmButton().area.h > 0, "confirm button has valid area");
            check(dp.cancelButton().area.w > 0 && dp.cancelButton().area.h > 0, "cancel button has valid area");

            /* EventPropagation.BLOCK_INSIDE: release outside does not block, inside does. */
            UIContext ctx = fp.dashboard.context;
            int outX = dp.area.x - 1000, outY = dp.area.y - 1000;
            ctx.setMouse(outX, outY, 0);
            check(dp.mouseReleased(ctx) == null, "BLOCK_INSIDE returns null outside panel area (does not block outside editor events)");

            ctx.setMouse(dp.area.x + 2, dp.area.y + 1, 0);
            check(dp.mouseReleased(ctx) != null, "inside panel area mouseReleased propagation is blocked for underlying panels");

            /* Scrolling when height insufficient: shrink parent editArea height and check Scroll range allows positive scroll. */
            fp.editArea.area.set(fp.editArea.area.x, fp.editArea.area.y, Math.max(120, fp.editArea.area.w), 120);
            dp.resize();
            UIScrollView scrollView = dp.scrollView();
            check(scrollView.area.h <= 120, "scroll view height follows shrunken panel (" + scrollView.area.h + ")");
            check(scrollView.scroll.scrollSize > scrollView.area.h, "scroll content height exceeds viewport height so scrolling is enabled");
            scrollView.scroll.setScroll(60D);
            check(scrollView.scroll.getScroll() > 0D, "scroll position can move below 0 clamp when content overflows");

            /* Cancel restores exact pre-preview custom hidden state (editArea hidden again, slot hidden). */
            clickReal(fp, dp.cancelButton());
            check(!PlacementStage.isActive() && stage.isClosed(), "cancel works in restored hidden dock scenario");
            assertLayoutMatches(layouts, layoutId, customRootData, customHidden, "hidden editArea state restored after cancel");
            check(!fp.editArea.getParent().isVisible(), "editArea dock slot visibility restored to hidden after cancel");
        }
        finally
        {
            PlacementStage.cancelCurrent(false);
            layouts.setLayout(layoutId, originalRoot);
            layouts.setHiddenPanels(layoutId, originalHidden);
            fp.dock.setupFlex(true);
            fp.dock.refreshVisibility();
        }
    }

    private static void settingsEntryWithoutSelectedLayerWorks() throws Exception
    {
        Film film = HeadlessBbsEnvironment.openFreshFilm("ui_settings_success");
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        layout(fp);

        /* Ensure no camera layer selected. */
        fp.cameraEditor.pickClip(null);
        check(fp.cameraEditor.getClip() == null, "no selected camera clip before settings entry");

        /* Close any leftover overlays. */
        closeAllOverlays(fp.dashboard.context);

        PresetLibrarySettingsOpener.openLibrarySection(fp.dashboard.context);
        UIOverlay settingsOverlay = findSettingsOverlay(fp.dashboard.context);
        check(settingsOverlay != null && settingsOverlay.getParent() != null, "settings overlay opened");

        UIPresetLibrarySettingsView view = findDescendant(settingsOverlay, UIPresetLibrarySettingsView.class);
        check(view != null, "UIPresetLibrarySettingsView present inside settings overlay");

        PresetEntry preset = makeCameraPreset("SettingsFlowPreset", film.getId());
        HeadlessBbsEnvironment.set(view, "selectedId", preset.id);

        int beforeCount = film.camera.get().size();
        Set<Clip> beforeClips = new HashSet<>(film.camera.get());

        /* Invoke production placeSelected() (private) just as the Place Preview button callback does. */
        invoke(view, "placeSelected", new Class<?>[0]);

        check(PlacementStage.isActive(), "settings place preview started placement with NO selected layer");
        PlacementStage stage = PlacementStage.get();
        check(stage.filmPanel == fp, "stage targets the real UIFilmPanel");

        check(settingsOverlay.getParent() == null, "settings overlay closed only after successful launch");
        check(!UIPresetLibrarySettingsView.isAttachedToLiveTree(view), "old settings view detached from live tree after close");

        UIPlacementDockPanel dp = findDockPanel(fp);
        check(dp != null && dp.isVisible() && dp.isEnabled(), "same UIPlacementDockPanel visible in editArea from settings entry");
        check(dp.confirmButton().isEnabled() && dp.cancelButton().isEnabled(), "confirm and cancel buttons enabled");
        check(dp.confirmButton().area.w > 0 && dp.cancelButton().area.w > 0, "confirm and cancel have positive width");

        /* Survive mouse release over settings/vp then confirm from right panel. */
        fp.dashboard.mouseReleased(5, 5, 0);
        check(PlacementStage.isActive(), "mouse release after settings entry does not cancel preview");

        clickReal(fp, dp.confirmButton());
        check(!PlacementStage.isActive() && stage.isClosed(), "confirm from settings placement closes stage");

        List<MovableCameraClip> added = new ArrayList<>();
        for (Clip c : film.camera.get())
        {
            if (!beforeClips.contains(c) && c instanceof MovableCameraClip mc)
            {
                added.add(mc);
            }
        }
        check(added.size() == 1 && film.camera.get().size() == beforeCount + 1, "settings entry wrote preset once into film");
        check(findDockPanel(fp) == null, "dockPanel cleaned up after settings confirm");
    }

    private static void settingsLaunchFailureKeepsSettingsOpenWithError() throws Exception
    {
        Film film = HeadlessBbsEnvironment.openFreshFilm("ui_settings_fail");
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        layout(fp);
        closeAllOverlays(fp.dashboard.context);

        PresetLibrarySettingsOpener.openLibrarySection(fp.dashboard.context);
        UIOverlay settingsOverlay = findSettingsOverlay(fp.dashboard.context);
        check(settingsOverlay != null, "settings overlay opened for failure test");

        UIPresetLibrarySettingsView view = findDescendant(settingsOverlay, UIPresetLibrarySettingsView.class);
        check(view != null, "settings view found for failure test");

        PresetEntry preset = makeCameraPreset("SettingsFailPreset", film.getId());

        /* Force PlacementStage.start preflight conflict (character control active). */
        UIFilmController controller = fp.getController();
        IEntity fakeControlled = (IEntity) Proxy.newProxyInstance(
            MovableCameraUiSelfTest.class.getClassLoader(), new Class<?>[]{IEntity.class}, (p, m, a) ->
            {
                Class<?> rt = m.getReturnType();
                if (rt == boolean.class) return false;
                if (rt == int.class) return 0;
                if (rt == float.class) return 0f;
                if (rt == double.class) return 0D;
                return null;
            });

        Object prevControlled = HeadlessBbsEnvironment.get(controller, "controlled");
        HeadlessBbsEnvironment.set(controller, "controlled", fakeControlled);

        try
        {
            invoke(view, "launchStage", new Class<?>[]{PresetEntry.class, String.class}, preset, "");
        }
        finally
        {
            HeadlessBbsEnvironment.set(controller, "controlled", prevControlled);
        }

        check(!PlacementStage.isActive(), "no placement stage leaked after failed start");
        check(settingsOverlay.getParent() != null && isDescendantOf(view, settingsOverlay), "settings overlay NOT closed when launch fails");
        check(UIPresetLibrarySettingsView.isAttachedToLiveTree(view), "settings view still attached to live tree on failure");

        UILabel status1 = (UILabel) HeadlessBbsEnvironment.get(view, "statusLine1");
        UILabel status2 = (UILabel) HeadlessBbsEnvironment.get(view, "statusLine2");
        String expectedReason = MCKeys.PLACE_CONFLICT_CONTROL.get();
        check(expectedReason.equals(status1.label.get()), "statusLine1 displays explicit failure reason (got '" + status1.label.get() + "')");
        check(status2.label != null && status2.label.get() != null && !status2.label.get().isEmpty(), "statusLine2 displays recovery hint");
    }

    private static void largeBrowserFailureKeepsBrowserOpenAndSuccessWorks() throws Exception
    {
        Film film = HeadlessBbsEnvironment.openFreshFilm("ui_browser_flow");
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        layout(fp);
        closeAllOverlays(fp.dashboard.context);

        PresetEntry preset = makeCameraPreset("BrowserPreset", film.getId());
        UIPresetBrowserOverlay browser = new UIPresetBrowserOverlay(fp, store());
        UIOverlay.addOverlay(fp.dashboard.context, browser, 660, 0.86F);

        HeadlessBbsEnvironment.set(browser, "selectedId", preset.id);

        /* Failure via control conflict: browser must stay open with status set. */
        UIFilmController controller = fp.getController();
        IEntity fakeControlled = (IEntity) Proxy.newProxyInstance(
            MovableCameraUiSelfTest.class.getClassLoader(), new Class<?>[]{IEntity.class}, (p, m, a) ->
            {
                Class<?> rt = m.getReturnType();
                if (rt == boolean.class) return false;
                if (rt == int.class) return 0;
                if (rt == float.class) return 0f;
                if (rt == double.class) return 0D;
                return null;
            });
        Object prevControlled = HeadlessBbsEnvironment.get(controller, "controlled");
        HeadlessBbsEnvironment.set(controller, "controlled", fakeControlled);
        try
        {
            invoke(browser, "applySelectedForce", new Class<?>[]{boolean.class}, false);
        }
        finally
        {
            HeadlessBbsEnvironment.set(controller, "controlled", prevControlled);
        }

        check(!PlacementStage.isActive(), "browser failure left no active stage");
        check(browser.getParent() != null, "browser overlay NOT closed on failed placement start");
        UILabel status1 = (UILabel) HeadlessBbsEnvironment.get(browser, "statusLine1");
        check(MCKeys.PLACE_CONFLICT_CONTROL.get().equals(status1.label.get()), "browser status shows explicit conflict error");

        /* Success path closes browser and shows same dock panel. */
        int beforeCount = film.camera.get().size();
        invoke(browser, "applySelectedForce", new Class<?>[]{boolean.class}, false);
        check(PlacementStage.isActive(), "browser success starts placement stage");
        check(browser.getParent() == null, "browser overlay closed after successful start");

        UIPlacementDockPanel dp = findDockPanel(fp);
        check(dp != null && dp.confirmButton().isEnabled(), "browser entry shows operable right dock confirm button");
        clickReal(fp, dp.confirmButton());
        check(!PlacementStage.isActive() && film.camera.get().size() == beforeCount + 1, "browser entry confirm applies preset once");
    }

    /* ------------------------------------------------------------ helpers for overlays */

    private static void closeAllOverlays(UIContext context)
    {
        if (context == null || context.menu == null || context.menu.overlay == null)
        {
            return;
        }

        for (IUIElement child : new ArrayList<>(context.menu.overlay.getChildren()))
        {
            if (child instanceof UIOverlay overlay)
            {
                overlay.closeItself();
            }
        }
    }

    private static UIOverlay findSettingsOverlay(UIContext context)
    {
        for (IUIElement child : context.menu.overlay.getChildren())
        {
            if (child instanceof UIOverlay overlay && findDescendant(overlay, UIPresetLibrarySettingsView.class) != null)
            {
                return overlay;
            }
        }

        return null;
    }

    private static <T> T findDescendant(UIElement root, Class<T> type)
    {
        List<T> all = descendants(root, type);
        return all.isEmpty() ? null : all.get(0);
    }

    private static void contextWorldFilmAndEditorClosureExitPreviewSafely() throws Exception
    {
        Film film = HeadlessBbsEnvironment.openFreshFilm("ui_context_exit");
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        PresetEntry preset = makeCameraPreset("ContextExitPreset", film.getId());
        layout(fp);

        MinecraftClient mc = MinecraftClient.getInstance();
        Object originalWorld = HeadlessBbsEnvironment.get(mc, "world");
        Object originalScreen = HeadlessBbsEnvironment.get(mc, "currentScreen");

        try
        {
            /* 1. World / dimension / disconnect change exits preview via tickSafety. */
            PlacementStage s1 = PlacementStage.start(fp, preset, "");
            check(PlacementStage.isActive(), "stage 1 active");
            Object otherWorld = HeadlessBbsEnvironment.alloc(Class.forName("net.minecraft.client.world.ClientWorld"));
            HeadlessBbsEnvironment.set(mc, "world", otherWorld);
            PlacementStage.tickSafety();
            check(!PlacementStage.isActive() && s1.isClosed(), "world identity change exits placement stage");
            HeadlessBbsEnvironment.set(mc, "world", originalWorld);

            /* 2. Film switch exits preview. */
            PlacementStage s2 = PlacementStage.start(fp, preset, "");
            check(PlacementStage.isActive(), "stage 2 active");
            Film otherFilm = new Film();
            otherFilm.setId("other_film");
            HeadlessBbsEnvironment.set(fp, "data", otherFilm);
            PlacementStage.tickSafety();
            check(!PlacementStage.isActive() && s2.isClosed(), "switching film on panel exits placement stage");
            HeadlessBbsEnvironment.set(fp, "data", film);

            /* 3. Leaving/closing editor screen exits preview. */
            PlacementStage s3 = PlacementStage.start(fp, preset, "");
            check(PlacementStage.isActive(), "stage 3 active");
            HeadlessBbsEnvironment.set(mc, "currentScreen", null);
            PlacementStage.tickSafety();
            check(!PlacementStage.isActive() && s3.isClosed(), "closing editor screen exits placement stage");
            HeadlessBbsEnvironment.set(mc, "currentScreen", originalScreen);
        }
        finally
        {
            HeadlessBbsEnvironment.set(mc, "world", originalWorld);
            HeadlessBbsEnvironment.set(mc, "currentScreen", originalScreen);
            PlacementStage.cancelCurrent(false);
        }
    }

    private static void layerEntryReuseMultiCharacterCancelUndoAndIdentity() throws Exception
    {
        /* A. Multi-camera preset reuses current layer as main, creates only count-1 extra layers. */
        Film film = HeadlessBbsEnvironment.openFreshFilm("reuse_multi");
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        layout(fp);

        MovableCameraClip l1 = addMovableLayer(film, "OtherLayer1", 0D, 4D);
        MovableCameraClip target = addMovableLayer(film, "TargetLayer", 10D, 14D);
        target.layer.set(7); // custom non-trivial layer number
        target.y.insert(10F, 55D); // extra channel keys that preset should overwrite cleanly
        layout(fp);

        PresetEntry multi = makeMultiCameraPreset("MultiThreeCams", film.getId(), 3);
        clickPlaceFromLayerPanel(fp, target, multi.id);

        PlacementStage stage = PlacementStage.get();
        int camBeforeMulti = 2;
        String targetDataBeforeMulti = DataToString.toString(target.toData());
        int listIdxBeforeMulti = identityIndexOf(film.camera.get(), target);

        check(PlacementStage.isActive(), "multi-camera placement started from layer button");
        check(stage.targetLayer == target, "multi stage recorded target instance");
        check(film.camera.get().size() == camBeforeMulti && DataToString.toString(target.toData()).equals(targetDataBeforeMulti),
            "multi preview does not touch formal camera layers before confirm");

        clickReal(fp, findDockPanel(fp).confirmButton());
        check(!PlacementStage.isActive(), "multi confirm closed stage");

        check(film.camera.get().size() == camBeforeMulti + 2, "3-camera preset creates only 2 extra layers (got total " + film.camera.get().size() + ")");
        check(identityIndexOf(film.camera.get(), target) == listIdxBeforeMulti, "reused main layer keeps list position");
        check(target.layer.get() == 7, "reused main layer keeps custom layer number 7");

        check(target.x.getKeyframes().size() == 2 && Math.abs(target.x.getKeyframes().get(0).getValue() - 100D) < 1E-5,
            "target layer holds MAIN camera's curve (first key x=100)");
        List<Double> extraFirstKeys = new ArrayList<>();
        for (Clip c : film.camera.get())
        {
            if (c != target && c != l1 && c instanceof MovableCameraClip mc)
            {
                extraFirstKeys.add(mc.x.getKeyframes().get(0).getValue());
            }
        }
        check(extraFirstKeys.size() == 2
            && extraFirstKeys.stream().anyMatch(v -> Math.abs(v - 200D) < 1E-4)
            && extraFirstKeys.stream().anyMatch(v -> Math.abs(v - 300D) < 1E-4),
            "only the two extra preset cameras (200 and 300) were created");

        /* B. Pure character preset from layer entry does not modify camera layers at all. */
        PresetEntry pureChar = makePureCharacterPreset("PureCharPreset", film.getId());
        int camBeforeChar = film.camera.get().size();
        int replaysBeforeChar = film.replays.getList().size();
        String targetBeforeChar = DataToString.toString(target.toData());

        clickPlaceFromLayerPanel(fp, target, pureChar.id);
        check(PlacementStage.isActive(), "pure character placement started from layer button");
        check(film.replays.getList().size() == replaysBeforeChar && film.camera.get().size() == camBeforeChar,
            "pure character preview does not touch formal film before confirm");

        clickReal(fp, findDockPanel(fp).confirmButton());
        check(!PlacementStage.isActive(), "pure character confirm closed stage");
        check(film.replays.getList().size() == replaysBeforeChar + 1, "pure character preset adds character on confirm");
        check(film.camera.get().size() == camBeforeChar, "pure character preset keeps camera layer count unchanged");
        check(targetBeforeChar.equals(DataToString.toString(target.toData())), "pure character preset leaves target layer data completely unchanged");

        /* C. Cancel on target-layer preview leaves original layer unchanged. */
        PresetEntry single = makeCameraPreset("CancelReusePreset", film.getId());
        int camBeforeCancel = film.camera.get().size();
        String targetBeforeCancel = DataToString.toString(target.toData());

        clickPlaceFromLayerPanel(fp, target, single.id);
        check(PlacementStage.isActive(), "cancel-test stage started");
        clickReal(fp, findDockPanel(fp).cancelButton());
        check(!PlacementStage.isActive(), "cancel button closed stage");
        check(film.camera.get().size() == camBeforeCancel && targetBeforeCancel.equals(DataToString.toString(target.toData())),
            "cancel leaves target layer data, keyframes and layer count unchanged");

        /* D. Ctrl+Z after reuse fully restores pre-import layer data (including tick, layer and old channel keys). */
        Film undoFilm = HeadlessBbsEnvironment.openFreshFilm("reuse_undo");
        UIFilmPanel fpU = HeadlessBbsEnvironment.filmPanel();
        MovableCameraClip orig = addMovableLayer(undoFilm, "OrigTarget", 77D, 88D);
        orig.y.insert(10F, 55D);
        orig.tick.set(15);
        orig.layer.set(4);
        fp.setCursor(30);
        layout(fpU);
        PresetEntry presetU = makeCameraPreset("UndoSinglePreset", undoFilm.getId());
        clickPlaceFromLayerPanel(fpU, orig, presetU.id);
        clickReal(fpU, findDockPanel(fpU).confirmButton());

        check(undoFilm.camera.get().size() == 1, "undo-test single preset kept layer count at 1 after confirm");
        check(orig.tick.get() == 30 && orig.layer.get() == 4, "reuse applied preset tick (30) while keeping layer number (4)");
        check(orig.y.getKeyframes().size() == 1 && Math.abs(orig.y.getKeyframes().get(0).getValue() - 1D) < 1E-5,
            "reuse replaced old channel keys (tick 10 value 55 removed, replaced by preset tick 0 value 1)");

        fpU.undo(); // real UIFilmPanel.undo() (same path as Ctrl+Z)

        check(undoFilm.camera.get().size() == 1, "Ctrl+Z leaves original camera layer count (1)");
        MovableCameraClip restored = null;
        for (Clip c : undoFilm.camera.get())
        {
            if (c instanceof MovableCameraClip mc && Math.abs(mc.layer.get() - 4) < 1E-6 && "OrigTarget".equals(mc.title.get()))
            {
                restored = mc;
            }
        }
        check(restored != null, "Ctrl+Z restored original layer identity data (layer=4, title)");
        check(restored.tick.get() == 15, "Ctrl+Z restored original layer tick (15)");
        check(restored.x.getKeyframes().size() == 2
            && Math.abs(restored.x.getKeyframes().get(0).getValue() - 77D) < 1E-4
            && Math.abs(restored.x.getKeyframes().get(1).getValue() - 88D) < 1E-4, "Ctrl+Z restored original x keyframes (77, 88)");
        check(restored.y.getKeyframes().size() == 1 && restored.y.getKeyframes().get(0).getTick() == 10F
            && Math.abs(restored.y.getKeyframes().get(0).getValue() - 55D) < 1E-4, "Ctrl+Z restored original y channel key (tick 10 value 55)");
        check(restored.anchorMode.get() == MovableCameraClip.ANCHOR_WORLD || restored.anchorMode.get() == orig.anchorMode.get(), "anchor mode restored consistently");

        /* E. Confirm identity verification: target removed/replaced during preview -> refuse without writing. */
        Film idFilm = HeadlessBbsEnvironment.openFreshFilm("reuse_identity");
        UIFilmPanel fpI = HeadlessBbsEnvironment.filmPanel();
        layout(fpI);
        PresetEntry idPreset = makeCameraPreset("IdentityPreset", idFilm.getId());
        MovableCameraClip victim = addMovableLayer(idFilm, "VictimLayer", 5D, 6D);

        PlacementStage stI = PlacementStage.start(fpI, idPreset, "", null, victim);
        check(PlacementStage.isActive() && stI.targetLayer == victim, "identity-test stage active with recorded victim");

        /* Simulate target layer deleted/replaced by another instance before confirm. */
        idFilm.camera.remove(victim);
        MovableCameraClip replacement = addMovableLayer(idFilm, "ReplacementLookalike", 12D, 13D);
        String replacementBefore = DataToString.toString(replacement.toData());
        int countAtConfirm = idFilm.camera.get().size();

        boolean confirmed = stI.confirm(false);
        check(!confirmed, "confirm returns false when recorded target layer instance is no longer in film");
        check(idFilm.camera.get().size() == countAtConfirm, "identity mismatch confirm never adds camera layers");
        check(replacementBefore.equals(DataToString.toString(replacement.toData())), "identity mismatch confirm never overwrites replacement layer");
        check(PlacementStage.isActive(), "refused confirm leaves preview open for user to cancel");
        stI.cancel(true);
        check(!PlacementStage.isActive(), "cleanup identity-test stage");
    }

    private static void clickPlaceFromLayerPanel(UIFilmPanel fp, MovableCameraClip target, String presetId) throws Exception
    {
        /* Pure character apply switches BBS to replay editor; switch back to camera editor first. */
        fp.showPanel(fp.cameraEditor);
        layout(fp);
        fp.cameraEditor.pickClip(null);
        fp.cameraEditor.pickClip(target);
        UIMovableCameraClip ui = findClipUiPanel(fp.cameraEditor, target);
        check(ui != null, "UIMovableCameraClip panel present for target layer");
        HeadlessBbsEnvironment.set(ui, "selectedPresetId", presetId);
        ui.fillData();
        UIButton placeBtn = (UIButton) HeadlessBbsEnvironment.get(ui, "presetPlaceButton");
        clickReal(fp, placeBtn);
        check(PlacementStage.isActive(), "layer panel place button click started placement stage for preset " + presetId);
    }

    private static PresetEntry makeMultiCameraPreset(String name, String filmId, int count) throws Exception
    {
        mchorse.bbs_mod.data.types.MapType payload = new mchorse.bbs_mod.data.types.MapType();
        payload.put("replays", new mchorse.bbs_mod.data.types.ListType());
        mchorse.bbs_mod.data.types.ListType cameras = new mchorse.bbs_mod.data.types.ListType();

        for (int i = 0; i < count; i++)
        {
            MovableCameraClip c = new MovableCameraClip();
            c.anchorMode.set(MovableCameraClip.ANCHOR_WORLD);
            c.duration.set(40);
            c.x.insert(0F, 100.0 * (i + 1));
            c.x.insert(40F, 100.0 * (i + 1) + 10D);

            mchorse.bbs_mod.data.types.MapType entry = new mchorse.bbs_mod.data.types.MapType();
            entry.put("clip", ScenePresets.captureCamera(c).getMap("camera"));
            entry.putInt("bind", -1);
            entry.putInt("offset_tick", i * 4);
            cameras.add(entry);
        }

        payload.put("cameras", cameras);
        PresetEntry e = new PresetEntry();
        e.kind = PresetKind.SCENE;
        e.name = name;
        e.source = filmId;
        e.payload = payload;
        PresetEntry saved = store().create(e);
        check(saved != null && !PresetPrecheck.check(saved).blockingWithoutFilmTarget(), "multi preset valid");
        return saved;
    }

    private static PresetEntry makePureCharacterPreset(String name, String filmId) throws Exception
    {
        mchorse.bbs_mod.data.types.MapType payload = new mchorse.bbs_mod.data.types.MapType();
        mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();
        mchorse.bbs_mod.data.types.MapType replay = new mchorse.bbs_mod.data.types.MapType();
        replay.putString("id", "PureChar1");
        replay.putString("label", "PureChar1");
        mchorse.bbs_mod.data.types.MapType form = new mchorse.bbs_mod.data.types.MapType();
        form.putString("id", "bbs:label");
        form.putString("type", "bbs:label");
        replay.put("form", form);
        mchorse.bbs_mod.data.types.MapType kf = new mchorse.bbs_mod.data.types.MapType();
        kf.put("x", simpleChannel(new double[][] {{0D, 0D}, {20D, 5D}}));
        replay.put("keyframes", kf);
        replays.add(replay);
        payload.put("replays", replays);
        payload.put("cameras", new mchorse.bbs_mod.data.types.ListType());

        PresetEntry e = new PresetEntry();
        e.kind = PresetKind.SCENE;
        e.name = name;
        e.source = filmId;
        e.payload = payload;
        PresetEntry saved = store().create(e);
        check(saved != null && !PresetPrecheck.check(saved).blockingWithoutFilmTarget(), "pure character preset valid");
        check(com.movablecamera.preset.PresetDependencies.analyze(saved).ok(), "pure character preset has clean dependencies");
        return saved;
    }

    private static void freeViewRotationFullMouseDispatchAndFinalCamera() throws Exception
    {
        Film film = HeadlessBbsEnvironment.openFreshFilm("ui_view_free_rot");
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        MovableCameraClip baseLayer = addMovableLayer(film, "BaseUntouched", 3D, 9D);
        PresetEntry preset = makeCameraPreset("ViewNavPreset", film.getId());
        layout(fp);

        /* Start placement from layer button through real mouse dispatch. */
        fp.cameraEditor.pickClip(baseLayer);
        UIMovableCameraClip ui = findClipUiPanel(fp.cameraEditor, baseLayer);
        HeadlessBbsEnvironment.set(ui, "selectedPresetId", preset.id);
        ui.fillData();
        UIButton placeBtn = (UIButton) HeadlessBbsEnvironment.get(ui, "presetPlaceButton");
        clickReal(fp, placeBtn);
        check(PlacementStage.isActive(), "placement started through real mouse dispatch");

        PlacementStage stage = PlacementStage.get();
        MovableCameraTool tool = findMovableCameraTool(fp.getController());
        check(tool != null, "MovableCameraTool present");

        /* Preview overlay layer mounted so wheel scroll reaches placement stage. */
        check(!descendants(fp.preview, PlacementOverlayElement.class).isEmpty(), "PlacementOverlayElement is mounted on preview");

        String filmCamBeforeAll = cameraFilmSnapshot(film);
        int replaysBeforeAll = film.replays.getList().size();
        String presetPayloadBefore = DataToString.toString(preset.payload);

        UIPlacementDockPanel dpBefore = findDockPanel(fp);
        int editAreaChildrenBefore = fp.editArea.getChildren().size();
        int scrollChildrenBefore = dpBefore.scrollView().getChildren().size();

        UIContext ctx = fp.dashboard.context;
        mchorse.bbs_mod.ui.utils.Area vp = fp.preview.getViewport();
        check(vp != null && vp.w > 0 && vp.h > 0, "preview viewport has positive size");

        /* Simulate 15 frames via production MovableCameraTool.updateTool: no UI rebuild. */
        for (int i = 0; i < 15; i++)
        {
            ctx.setMouse(vp.mx(), vp.my(), 0);
            syncRenderCamera(fp);
            tool.updateTool(ctx);
            check(fp.editArea.getChildren().size() == editAreaChildrenBefore, "editArea child count stable across updateTool frames");
            check(dpBefore.scrollView().getChildren().size() == scrollChildrenBefore, "dock scroll children stable across updateTool frames");
        }
        check(findDockPanel(fp) == dpBefore, "same UIPlacementDockPanel instance across updateTool frames");

        /* Locate Gizmo handle screen point and empty space point using production hover updates. */
        Vec3 gOrigin = stage.gizmoOrigin();
        mchorse.bbs_mod.camera.Camera camTmp = new mchorse.bbs_mod.camera.Camera();
        camTmp.copy(fp.getWorldCamera());
        camTmp.view.set(fp.lastView);
        camTmp.projection.set(fp.lastProjection);
        org.joml.Vector2d center2 = new org.joml.Vector2d();
        com.movablecamera.client.WorldOverlayDraw.project(gOrigin.x, gOrigin.y, gOrigin.z, camTmp, vp, center2);
        int centerX = (int) Math.round(center2.x);
        int centerY = (int) Math.round(center2.y);

        int[] gizmoPoint = null;
        for (int radius = 0; radius <= 90 && gizmoPoint == null; radius += 3)
        {
            for (int ox = -radius; ox <= radius && gizmoPoint == null; ox += 3)
            {
                for (int oy = -radius; oy <= radius && gizmoPoint == null; oy += 3)
                {
                    int tx = centerX + ox, ty = centerY + oy;
                    if (!vp.isInside(tx, ty) || fp.preview.icons.area.isInside(tx, ty)) continue;
                    ctx.setMouse(tx, ty, 0);
                    tool.updateTool(ctx);
                    if (stage.hoverMode != 0)
                    {
                        gizmoPoint = new int[]{tx, ty};
                    }
                }
            }
        }
        check(gizmoPoint != null, "found Gizmo handle screen point via hover hit-test");

        int[] emptyPoint = null;
        int[][] corners = {
            {vp.x + 20, vp.y + 20}, {vp.x + vp.w - 20, vp.y + 20},
            {vp.x + 20, vp.y + vp.h / 3}, {vp.x + vp.w - 20, vp.y + vp.h / 3}
        };
        for (int[] cand : corners)
        {
            if (!vp.isInside(cand[0], cand[1]) || fp.preview.icons.area.isInside(cand[0], cand[1])) continue;
            ctx.setMouse(cand[0], cand[1], 0);
            tool.updateTool(ctx);
            if (stage.hoverMode == 0)
            {
                emptyPoint = new int[]{cand[0], cand[1]};
                break;
            }
        }
        check(emptyPoint != null, "found empty-space screen point (hoverMode==0) inside viewport");

        mchorse.bbs_mod.camera.controller.CameraController cc = BBSModClient.getCameraController();

        /* A. Left button on Gizmo drags preset, not view. */
        Vec3 placeBeforeG = stage.placement;
        double yawBeforeG = stage.orbitYaw;
        fp.dashboard.mouseClicked(gizmoPoint[0], gizmoPoint[1], 0);
        check(stage.inputGuard.isDragging() && stage.inputGuard.owner() == com.movablecamera.core.PlacementInputGuard.OWNER_GIZMO
            && stage.dragMode != 0, "left press on Gizmo via full dispatch starts Gizmo drag, not view rotation");

        int gx = gizmoPoint[0], gy = gizmoPoint[1];
        for (int i = 1; i <= 6; i++)
        {
            gx = gizmoPoint[0] + i * 6;
            gy = gizmoPoint[1] + i * 2;
            ctx.setMouse(gx, gy, 0);
            syncRenderCamera(fp);
            tool.updateTool(ctx);
        }
        fp.dashboard.mouseReleased(gx, gy, 0);
        check(!stage.inputGuard.isDragging() && PlacementStage.isActive(), "Gizmo release ends drag and keeps preview active");
        check(!stage.placement.equals(placeBeforeG), "left-drag Gizmo moved preset placement");
        check(Math.abs(stage.orbitYaw - yawBeforeG) < 1E-9, "left-drag Gizmo did not rotate view");

        /* B. Left button on empty space rotates view: camera position and yaw change, placement unchanged. */
        Vec3 placeBeforeView = stage.placement;
        double orbitYawBefore = stage.orbitYaw;
        double camYawBefore = cc.getYaw();
        double camPitchBefore = cc.getPitch();
        org.joml.Vector3d posBefore = new org.joml.Vector3d(cc.getPosition());

        fp.dashboard.mouseClicked(emptyPoint[0], emptyPoint[1], 0);
        check(stage.inputGuard.isDragging() && stage.inputGuard.owner() == com.movablecamera.core.PlacementInputGuard.OWNER_VIEW
            && stage.viewDragMode == 1 && stage.dragMode == 0, "left press on empty space via full dispatch starts view orbit (not gizmo)");

        int lx = emptyPoint[0], ly = emptyPoint[1];
        boolean intermediateCameraMoved = false;
        for (int step = 1; step <= 8; step++)
        {
            lx = emptyPoint[0] + step * 55;
            ly = emptyPoint[1] + step * 5;
            ctx.setMouse(lx, ly, 0);
            syncRenderCamera(fp);
            tool.updateTool(ctx);
            syncRenderCamera(fp); // simulate renderWorld applying camera controller after tool update
            if (cc.getPosition().distance(posBefore.x, posBefore.y, posBefore.z) > 0.05D)
            {
                intermediateCameraMoved = true;
            }
            checkCameraLooksAtPivot(cc, stage, "during left view orbit");
        }

        fp.dashboard.mouseReleased(lx, ly, 0);
        check(!stage.inputGuard.isDragging() && PlacementStage.isActive(), "left view release via mouseReleased keeps preview active");
        check(intermediateCameraMoved, "final camera position updated progressively during drag frames");
        check(Math.abs(stage.orbitYaw - orbitYawBefore) > 150D, "orbitYaw rotated strongly (dx*0.45)");
        check(Math.abs(cc.getYaw() - camYawBefore) > 100D, "CameraMixin-facing camera yaw (getYaw) changed with rotation");
        check(Math.abs(cc.getPitch() - camPitchBefore) > 1D, "CameraMixin-facing camera pitch (getPitch) changed with vertical drag");
        check(cc.getPosition().distance(posBefore.x, posBefore.y, posBefore.z) > 2D, "final camera position moved on orbit sphere");
        check(stage.placement.equals(placeBeforeView), "view orbit never changed preset placement");

        /* Continue horizontal rotation to exceed 360 degrees total. */
        fp.dashboard.mouseClicked(emptyPoint[0], emptyPoint[1], 0);
        check(stage.inputGuard.owner() == com.movablecamera.core.PlacementInputGuard.OWNER_VIEW, "second left empty press starts orbit");
        double yawAccumStart = stage.orbitYaw;
        for (int step = 1; step <= 8; step++)
        {
            ctx.setMouse(emptyPoint[0] + step * 120, emptyPoint[1], 0);
            syncRenderCamera(fp);
            tool.updateTool(ctx);
        }
        fp.dashboard.mouseReleased(emptyPoint[0] + 960, emptyPoint[1], 0);
        check(Math.abs(stage.orbitYaw - yawAccumStart) >= 360D, "supports full 360-degree horizontal rotation (got " + Math.abs(stage.orbitYaw - yawAccumStart) + " deg)");
        syncRenderCamera(fp);
        checkCameraLooksAtPivot(cc, stage, "after >360 horizontal rotation");

        /* Pitch approaches +/-90 without flipping. */
        for (int i = 0; i < 3; i++)
        {
            fp.dashboard.mouseClicked(emptyPoint[0], emptyPoint[1], 0);
            int sign = i == 0 ? -1 : 1; // push pitch toward one pole then far past other pole
            if (i == 2) sign = -1;
            for (int step = 1; step <= 5; step++)
            {
                ctx.setMouse(emptyPoint[0], emptyPoint[1] + sign * step * 200, 0);
                syncRenderCamera(fp);
                tool.updateTool(ctx);
            }
            fp.dashboard.mouseReleased(emptyPoint[0], emptyPoint[1] + sign * 1000, 0);
            check(stage.orbitPitch >= -89.01D && stage.orbitPitch <= 89.01D, "pitch stays within [-89, 89] near poles");
        }
        syncRenderCamera(fp);
        check(!Double.isNaN(cc.getPitch()) && !Double.isNaN(cc.getYaw()), "final camera angles finite at extreme pitch");

        /* C. Right button drag also rotates view via full dispatch. */
        double yawBeforeRight = stage.orbitYaw;
        org.joml.Vector3d posBeforeRight = new org.joml.Vector3d(cc.getPosition());
        fp.dashboard.mouseClicked(emptyPoint[0], emptyPoint[1], 1);
        check(stage.inputGuard.isDragging() && stage.inputGuard.owner() == com.movablecamera.core.PlacementInputGuard.OWNER_VIEW
            && stage.viewDragMode == 1, "right button press starts view orbit");
        for (int step = 1; step <= 4; step++)
        {
            ctx.setMouse(emptyPoint[0] - step * 25, emptyPoint[1] + step * 8, 1);
            syncRenderCamera(fp);
            tool.updateTool(ctx);
            syncRenderCamera(fp);
        }
        fp.dashboard.mouseReleased(emptyPoint[0] - 100, emptyPoint[1] + 32, 1);
        check(Math.abs(stage.orbitYaw - yawBeforeRight) > 20D, "right-drag rotated orbit yaw");
        check(cc.getPosition().distance(posBeforeRight.x, posBeforeRight.y, posBeforeRight.z) > 0.2D, "right-drag changed final camera position");
        check(PlacementStage.isActive(), "preview active after right-drag release");

        /* D. Middle button drag pans view (viewCenter & camera position move, yaw unchanged). */
        double vxBefore = stage.viewCenterX, vyBefore = stage.viewCenterY, vzBefore = stage.viewCenterZ;
        double yawBeforePan = stage.orbitYaw;
        org.joml.Vector3d posBeforePan = new org.joml.Vector3d(cc.getPosition());
        fp.dashboard.mouseClicked(emptyPoint[0], emptyPoint[1], 2);
        check(stage.inputGuard.isDragging() && stage.inputGuard.owner() == com.movablecamera.core.PlacementInputGuard.OWNER_VIEW
            && stage.viewDragMode == 2, "middle button press starts view pan");
        for (int step = 1; step <= 4; step++)
        {
            ctx.setMouse(emptyPoint[0] + step * 15, emptyPoint[1] - step * 10, 2);
            syncRenderCamera(fp);
            tool.updateTool(ctx);
            syncRenderCamera(fp);
        }
        fp.dashboard.mouseReleased(emptyPoint[0] + 60, emptyPoint[1] - 40, 2);
        check(Math.abs(stage.viewCenterX - vxBefore) + Math.abs(stage.viewCenterY - vyBefore) + Math.abs(stage.viewCenterZ - vzBefore) > 1E-3,
            "middle-drag changed viewCenter (pan)");
        check(cc.getPosition().distance(posBeforePan.x, posBeforePan.y, posBeforePan.z) > 1E-3, "middle-drag moved final camera position");
        check(Math.abs(stage.orbitYaw - yawBeforePan) < 1E-9, "middle-drag pan did not rotate yaw");
        check(stage.placement.equals(placeBeforeView), "pan did not move preset placement");

        /* E. Wheel zoom via full UIBaseMenu.mouseScrolled dispatch. */
        double distBeforeWheel = stage.orbitDistance;
        double camDistBeforeWheel = cc.getPosition().distance(stage.viewCenterX, stage.viewCenterY, stage.viewCenterZ);
        fp.dashboard.mouseScrolled(vp.mx(), vp.my(), 4.0);
        double camDistAfterWheel = cc.getPosition().distance(stage.viewCenterX, stage.viewCenterY, stage.viewCenterZ);
        syncRenderCamera(fp);
        camDistAfterWheel = cc.getPosition().distance(stage.viewCenterX, stage.viewCenterY, stage.viewCenterZ);
        check(stage.orbitDistance < distBeforeWheel, "wheel scroll through full mouseScrolled dispatch zooms orbitDistance");
        check(camDistAfterWheel < camDistBeforeWheel, "final camera position moved closer on wheel zoom");
        check(stage.placement.equals(placeBeforeView), "wheel zoom did not move preset placement");

        /* F. Formal film and preset never modified by observation rotation/pan/zoom. */
        check(cameraFilmSnapshot(film).equals(filmCamBeforeAll), "formal film camera layers (keyframes, anchors, layer numbers) untouched by view/Gizmo preview");
        check(film.replays.getList().size() == replaysBeforeAll, "formal film replays untouched by preview observation");
        check(DataToString.toString(preset.payload).equals(presetPayloadBefore), "preset payload untouched by preview observation");

        stage.cancel(true);
        check(!PlacementStage.isActive(), "cancel cleanup after free view test");
    }

    /** Mirrors GameRendererMixin's controller.setup + renderInWorld/UIFilmPreview matrix copies without GL. */
    private static void syncRenderCamera(UIFilmPanel fp)
    {
        mchorse.bbs_mod.camera.controller.CameraController cc = BBSModClient.getCameraController();
        cc.setup(cc.camera, 0F);

        mchorse.bbs_mod.ui.utils.Area vp = fp.preview.getViewport();
        mchorse.bbs_mod.camera.Camera rc = new mchorse.bbs_mod.camera.Camera();
        rc.copy(cc.camera);
        rc.fov = mchorse.bbs_mod.BBSSettings.getFov();
        rc.updateView();
        rc.updatePerspectiveProjection(Math.max(1, vp.w), Math.max(1, vp.h));

        fp.lastView.set(rc.view);
        fp.lastProjection.set(rc.projection);
        fp.getCamera().copy(rc);
    }

    private static void checkCameraLooksAtPivot(mchorse.bbs_mod.camera.controller.CameraController cc, PlacementStage stage, String label)
    {
        org.joml.Vector3d pos = cc.getPosition();
        com.movablecamera.core.Rig rig = new com.movablecamera.core.Rig(
            0D, 0D, 0D, Math.toDegrees(cc.camera.rotation.y), Math.toDegrees(cc.camera.rotation.x), 0D);
        com.movablecamera.core.Vec3 fwd = com.movablecamera.core.RigMath.vector(rig, new com.movablecamera.core.Vec3(0D, 0D, -1D));
        double vx = stage.viewCenterX - pos.x, vy = stage.viewCenterY - pos.y, vz = stage.viewCenterZ - pos.z;
        double len = Math.sqrt(vx * vx + vy * vy + vz * vz);
        double dot = len > 1E-6 ? (fwd.x * vx + fwd.y * vy + fwd.z * vz) / len : 1D;
        check(dot > 0.99D, label + ": final camera orientation points at orbit pivot (dot=" + dot + ")");
        check(Math.abs(fpCamX(cc) - pos.x) < 1E-6, "controller camera position accessible via CameraMixin getters");
    }

    private static double fpCamX(mchorse.bbs_mod.camera.controller.CameraController cc)
    {
        return cc.camera.position.x;
    }

    private static String cameraFilmSnapshot(Film film)
    {
        StringBuilder sb = new StringBuilder();
        for (Clip c : film.camera.get())
        {
            sb.append(c.toData()).append('\n');
        }
        return sb.toString();
    }

    private static void scenePresetConfirmKeepsCameraAndCharactersIndependent() throws Exception
    {
        Film film = HeadlessBbsEnvironment.openFreshFilm("ui_scene_independent");
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        layout(fp);

        MovableCameraClip camTemplate = new MovableCameraClip();
        camTemplate.title.set("SceneCam");
        camTemplate.anchorMode.set(MovableCameraClip.ANCHOR_WORLD);
        camTemplate.duration.set(40);
        camTemplate.x.insert(0F, 0D);
        camTemplate.x.insert(40F, 12D);

        MapType camClipMap = ScenePresets.captureCamera(camTemplate).getMap("camera");

        mchorse.bbs_mod.data.types.MapType camEntry = new mchorse.bbs_mod.data.types.MapType();
        camEntry.put("clip", camClipMap);
        camEntry.putInt("bind", 0);
        camEntry.putInt("offset_tick", 0);

        mchorse.bbs_mod.data.types.ListType cameras = new mchorse.bbs_mod.data.types.ListType();
        cameras.add(camEntry);

        mchorse.bbs_mod.data.types.MapType replayMap = new mchorse.bbs_mod.data.types.MapType();
        replayMap.putString("id", "BundleChar");
        replayMap.putString("label", "BundleChar");
        mchorse.bbs_mod.data.types.MapType kf = new mchorse.bbs_mod.data.types.MapType();
        kf.put("x", simpleChannel(new double[][] {{0D, 0D}, {40D, 10D}}));
        kf.put("y", simpleChannel(new double[][] {{0D, 64D}, {40D, 64D}}));
        kf.put("z", simpleChannel(new double[][] {{0D, 0D}, {40D, 5D}}));
        replayMap.put("keyframes", kf);

        mchorse.bbs_mod.data.types.ListType replays = new mchorse.bbs_mod.data.types.ListType();
        replays.add(replayMap);

        mchorse.bbs_mod.data.types.MapType payload = new mchorse.bbs_mod.data.types.MapType();
        payload.put("replays", replays);
        payload.put("cameras", cameras);

        PresetEntry entry = new PresetEntry();
        entry.kind = PresetKind.SCENE;
        entry.name = "SceneIndependentPreset";
        entry.payload = payload;
        PresetEntry saved = store().create(entry);
        String payloadSnapshot = DataToString.toString(saved.payload);

        int replaysBefore = film.replays.getList().size();
        int camsBefore = film.camera.get().size();
        Set<Clip> beforeCamClips = new HashSet<>(film.camera.get());
        Set<Replay> beforeReplays = new HashSet<>(film.replays.getList());

        PlacementStage stage = PlacementStage.start(fp, saved, "");
        check(PlacementStage.isActive(), "SCENE placement stage active");

        /* Move group placement before confirming: camera local keyframes stay identical, while
         * bundled characters translate rigidly by exactly the group delta (once, no double offset). */
        double expectedDeltaX = 25D;
        stage.setPlacement(stage.placement.x + expectedDeltaX, stage.placement.y, stage.placement.z + 35D);
        double actualDeltaX = stage.placement.x - stage.initialPlacement.x;
        double finalPlacementX = stage.placement.x;
        boolean ok = stage.confirm(false);
        check(ok, "SCENE placement confirm succeeded");
        check(!PlacementStage.isActive(), "stage closed after SCENE confirm");

        check(film.replays.getList().size() == replaysBefore + 1, "SCENE bundled character added once to film");
        check(film.camera.get().size() == camsBefore + 1, "SCENE camera layer added once to film");

        MovableCameraClip appliedCam = null;
        for (Clip c : film.camera.get())
        {
            if (!beforeCamClips.contains(c) && c instanceof MovableCameraClip mc)
            {
                appliedCam = mc;
            }
        }
        check(appliedCam != null, "new SCENE camera layer found in film");
        check(appliedCam.x.getKeyframes().size() == camTemplate.x.getKeyframes().size(), "SCENE camera keyframe count unchanged: template=" + describeChannel(camTemplate.x) + " applied=" + describeChannel(appliedCam.x) + " payloadKeys=" + camClipMap.getString("type", ""));
        for (int i = 0; i < camTemplate.x.getKeyframes().size(); i++)
        {
            mchorse.bbs_mod.utils.keyframes.Keyframe<Double> expected = camTemplate.x.getKeyframes().get(i);
            mchorse.bbs_mod.utils.keyframes.Keyframe<Double> actual = appliedCam.x.getKeyframes().get(i);
            check(Math.abs(actual.getTick() - expected.getTick()) < 1E-5
                && Math.abs(actual.getValue() - expected.getValue()) < 1E-5, "SCENE camera keyframe tick/value unchanged at index " + i);
        }

        Replay addedReplay = null;
        for (Replay r : film.replays.getList())
        {
            if (!beforeReplays.contains(r)) addedReplay = r;
        }
        check(addedReplay != null, "new bundled replay found in film");
        List<mchorse.bbs_mod.utils.keyframes.Keyframe<Double>> rx = addedReplay.keyframes.x.getKeyframes();
        check(Math.abs(actualDeltaX - expectedDeltaX) < 1E-5, "placement delta X as requested");
        check(rx.size() >= 2 && Math.abs(rx.get(0).getValue() - (0D + finalPlacementX)) < 1E-3
            && Math.abs(rx.get(rx.size() - 1).getValue() - (10D + finalPlacementX)) < 1E-3,
            "bundled character replay rigidly shifted by group delta exactly once (got " + describeChannel(addedReplay.keyframes.x) + ", deltaX=" + actualDeltaX + ")");

        check(DataToString.toString(store().get(saved.id).payload).equals(payloadSnapshot), "original SCENE preset payload untouched after apply");
    }

    private static String describeChannel(mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> ch)
    {
        StringBuilder sb = new StringBuilder();
        for (mchorse.bbs_mod.utils.keyframes.Keyframe<Double> k : ch.getKeyframes())
        {
            sb.append('(').append(k.getTick()).append(':').append(k.getValue()).append(')');
        }
        return sb.toString();
    }

    private static mchorse.bbs_mod.data.types.MapType simpleChannel(double[][] tv)
    {
        mchorse.bbs_mod.data.types.MapType ch = new mchorse.bbs_mod.data.types.MapType();
        mchorse.bbs_mod.data.types.ListType list = new mchorse.bbs_mod.data.types.ListType();

        for (double[] pair : tv)
        {
            mchorse.bbs_mod.data.types.MapType k = new mchorse.bbs_mod.data.types.MapType();
            k.putFloat("tick", (float) pair[0]);
            k.putDouble("value", pair[1]);
            list.add(k);
        }

        ch.putString("type", "double");
        ch.put("keyframes", list);
        return ch;
    }

    /* ------------------------------------------------------------ bytecode contracts */

    private static void compiledBytecodeContractsHold() throws Exception
    {
        ClassLoader loader = MovableCameraUiSelfTest.class.getClassLoader();

        byte[] clipBytes = readResource(loader, "com/movablecamera/client/UIMovableCameraClip.class");
        check(clipBytes != null, "UIMovableCameraClip.class resource found");

        final boolean[] sawRegisterPanels = {false};
        final int[] presetSectionCallsOutsideInit = {0};
        final int[] presetSectionCallsInInit = {0};
        final boolean[] superBeforePresetInInit = {false};

        new ClassReader(clipBytes).accept(new ClassVisitor(Opcodes.ASM9)
        {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions)
            {
                if (name.equals("registerPanels"))
                {
                    sawRegisterPanels[0] = true;
                }

                final boolean isInit = name.equals("<init>");

                return new MethodVisitor(Opcodes.ASM9)
                {
                    boolean sawSuper;

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean itf)
                    {
                        if (isInit && opcode == Opcodes.INVOKESPECIAL && mName.equals("<init>")) {
                            sawSuper = true;
                        }

                        if (owner.equals("com/movablecamera/client/UIMovableCameraClip") && mName.equals("buildPresetSection")) {
                            if (isInit) {
                                presetSectionCallsInInit[0]++;
                                if (sawSuper) superBeforePresetInInit[0] = true;
                            } else {
                                presetSectionCallsOutsideInit[0]++;
                            }
                        }

                        super.visitMethodInsn(opcode, owner, mName, mDesc, itf);
                    }
                };
            }
        }, 0);

        check(!sawRegisterPanels[0], "bytecode: UIMovableCameraClip must NOT override registerPanels()");
        check(presetSectionCallsOutsideInit[0] == 0, "bytecode: buildPresetSection never called outside constructor");
        check(presetSectionCallsInInit[0] == 1 && superBeforePresetInInit[0], "bytecode: buildPresetSection called once in <init> after super()");

        byte[] toolBytes = readResource(loader, "com/movablecamera/client/MovableCameraTool.class");
        check(toolBytes != null, "MovableCameraTool.class resource found");

        final boolean[] stopCancelsPlacement = {false};
        final boolean[] stopCancelsGizmo = {false};
        final boolean[] stopRestoresGizmo = {false};

        new ClassReader(toolBytes).accept(new ClassVisitor(Opcodes.ASM9)
        {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions)
            {
                if (!name.equals("stopTool")) return null;

                return new MethodVisitor(Opcodes.ASM9)
                {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean itf)
                    {
                        if (owner.equals("com/movablecamera/client/PlacementStage") && (mName.equals("cancelCurrent") || mName.equals("cancel"))) {
                            stopCancelsPlacement[0] = true;
                        }
                        if (owner.equals("com/movablecamera/client/AnchorGizmo") && mName.equals("cancel")) stopCancelsGizmo[0] = true;
                        if (owner.equals("com/movablecamera/client/AnchorGizmo") && mName.equals("cancelDragRestore")) stopRestoresGizmo[0] = true;
                        super.visitMethodInsn(opcode, owner, mName, mDesc, itf);
                    }
                };
            }
        }, 0);

        check(!stopCancelsPlacement[0], "bytecode: stopTool must NOT call PlacementStage.cancel/cancelCurrent");
        check(stopCancelsGizmo[0] && stopRestoresGizmo[0], "bytecode: stopTool cancels/restores anchor gizmo drag");

        byte[] dockBytes = readResource(loader, "com/movablecamera/client/UIPlacementDockPanel.class");
        final boolean[] usesBlockInside = {false};
        final boolean[] usesScrollView = {false};

        new ClassReader(dockBytes).accept(new ClassVisitor(Opcodes.ASM9)
        {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions)
            {
                if (!name.equals("<init>")) return null;
                return new MethodVisitor(Opcodes.ASM9)
                {
                    @Override
                    public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
                        if (owner.equals("mchorse/bbs_mod/ui/framework/elements/utils/EventPropagation") && name.equals("BLOCK_INSIDE")) {
                            usesBlockInside[0] = true;
                        }
                        super.visitFieldInsn(opcode, owner, name, descriptor);
                    }
                    @Override
                    public void visitTypeInsn(int opcode, String type) {
                        if (opcode == Opcodes.NEW && type.equals("mchorse/bbs_mod/ui/framework/elements/UIScrollView")) usesScrollView[0] = true;
                        super.visitTypeInsn(opcode, type);
                    }
                };
            }
        }, 0);

        check(usesBlockInside[0] && usesScrollView[0], "bytecode: dock panel uses BLOCK_INSIDE and UIScrollView");
    }

    private static byte[] readResource(ClassLoader loader, String path) throws Exception
    {
        try (InputStream in = loader.getResourceAsStream(path))
        {
            return in == null ? null : in.readAllBytes();
        }
    }
}
