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

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.Vec3;
import com.movablecamera.preset.PresetEntry;
import com.movablecamera.preset.PresetKind;
import com.movablecamera.preset.PresetStore;
import com.movablecamera.preset.ScenePresets;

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

        test("clipPanelConstructsThroughPickClipWithAllSections", MovableCameraUiSelfTest::clipPanelConstructsThroughPickClipWithAllSections);
        test("layerEntrySurvivesReleaseAndButtonsAndConfirmsOnce", MovableCameraUiSelfTest::layerEntrySurvivesReleaseAndButtonsAndConfirmsOnce);
        test("cancelAndEscRestoreFilmLayoutAndPropertiesPanel", MovableCameraUiSelfTest::cancelAndEscRestoreFilmLayoutAndPropertiesPanel);
        test("dockHiddenOrInactiveStillShowsDockAndRestores", MovableCameraUiSelfTest::dockHiddenOrInactiveStillShowsDockAndRestores);
        test("settingsEntryWithoutSelectedLayerWorks", MovableCameraUiSelfTest::settingsEntryWithoutSelectedLayerWorks);
        test("settingsLaunchFailureKeepsSettingsOpenWithError", MovableCameraUiSelfTest::settingsLaunchFailureKeepsSettingsOpenWithError);
        test("largeBrowserFailureKeepsBrowserOpenAndSuccessWorks", MovableCameraUiSelfTest::largeBrowserFailureKeepsBrowserOpenAndSuccessWorks);
        test("contextWorldFilmAndEditorClosureExitPreviewSafely", MovableCameraUiSelfTest::contextWorldFilmAndEditorClosureExitPreviewSafely);
        test("viewOrbitPanZoomAndNoPerFrameDockRebuild", MovableCameraUiSelfTest::viewOrbitPanZoomAndNoPerFrameDockRebuild);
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

        UIContext ctx = HeadlessBbsEnvironment.filmPanel().dashboard.context;
        ctx.setMouse(rows.get(1).area.mx(), rows.get(1).area.my(), 0);
        rows.get(1).subMouseClicked(ctx);
        String selectedId = (String) HeadlessBbsEnvironment.get(ui, "selectedPresetId");
        String expectedRowId = (String) getFieldFromList(ui, "presetRowIds", 1);
        check(expectedRowId != null && expectedRowId.equals(selectedId), "clicking preset row selects its preset id (" + selectedId + " vs " + expectedRowId + ")");
        check(!selectedId.isEmpty(), "selected preset id non-empty");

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

        /* Press the real place button via UIButton.subMouseClicked, then release mouse over it. */
        placeBtn.area.set(100, 100, 200, 22);
        UIContext ctx = fp.dashboard.context;
        ctx.setMouse(150, 110, 0);
        placeBtn.subMouseClicked(ctx);

        check(PlacementStage.isActive(), "placement stage active immediately after place button press");
        PlacementStage stage = PlacementStage.get();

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

        /* Stage drag release: start a view drag then release its button -> drag ends, stage stays. */
        AreaHolder vp = viewport(fp);
        ctx.setMouse(vp.x + vp.w / 2, vp.y + vp.h / 2, 1);
        boolean startedViewDrag = stage.tryStartViewDrag(ctx, new mchorse.bbs_mod.ui.utils.Area(vp.x, vp.y, vp.w, vp.h));
        check(startedViewDrag && stage.inputGuard.isDragging(), "view drag starts inside viewport");

        fp.dashboard.mouseReleased(vp.x + vp.w / 2, vp.y + vp.h / 2, 1);
        check(!stage.inputGuard.isDragging() && stage.dragMode == 0 && stage.viewDragMode == 0, "matching mouse release ends stage view drag");
        check(PlacementStage.isActive(), "stage still active after drag release");

        /* Mid-drag stopTool must end drag safely without cancelling preview. */
        ctx.setMouse(vp.x + vp.w / 2, vp.y + vp.h / 2, 1);
        stage.tryStartViewDrag(ctx, new mchorse.bbs_mod.ui.utils.Area(vp.x, vp.y, vp.w, vp.h));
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

        List<MovableCameraClip> added = new ArrayList<>();
        for (Clip c : film.camera.get())
        {
            if (!beforeClips.contains(c) && c instanceof MovableCameraClip mc)
            {
                added.add(mc);
            }
        }

        check(added.size() == 1, "preset loaded exactly once into target film (expected 1 new camera layer, got " + added.size() + ")");
        check(film.camera.get().size() == clipsBefore + 1, "target film clip count grew by exactly 1");
        check(store().get(preset.id).usageCount == usageBefore + 1, "usageCount incremented exactly once");

        MovableCameraClip applied = added.get(0);
        check(Math.abs(applied.x.interpolate(0F) - 0D) < 1E-6
            && Math.abs(applied.x.interpolate(20F) - 5D) < 1E-6
            && Math.abs(applied.x.interpolate(40F) - 10D) < 1E-6, "applied clip local keyframes unchanged by placement translation");

        PresetEntry reloaded = store().get(preset.id);
        check(DataToString.toString(reloaded.payload).equals(payloadBefore), "preset payload in library untouched after apply");
        check(store().get(preset.id).usageCount == usageBefore + 1, "repeated confirm on closed stage never touches usageCount again");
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

    private static void viewOrbitPanZoomAndNoPerFrameDockRebuild() throws Exception
    {
        Film film = HeadlessBbsEnvironment.openFreshFilm("ui_view_nav");
        UIFilmPanel fp = HeadlessBbsEnvironment.filmPanel();
        PresetEntry preset = makeCameraPreset("ViewNavPreset", film.getId());
        layout(fp);

        PlacementStage stage = PlacementStage.start(fp, preset, "");
        layout(fp);

        UIPlacementDockPanel dpBefore = findDockPanel(fp);
        check(dpBefore != null, "dock panel before updates");
        int editAreaChildrenBefore = fp.editArea.getChildren().size();
        int scrollChildrenBefore = dpBefore.scrollView().getChildren().size();

        UIContext ctx = fp.dashboard.context;
        mchorse.bbs_mod.ui.utils.Area vp = fp.preview.getViewport();

        /* 15 simulated frames of stage.update: no UI rebuilds, no child-list churn. */
        for (int i = 0; i < 15; i++)
        {
            ctx.setMouse(vp.x + vp.w / 2, vp.y + vp.h / 2, 0);
            stage.update(ctx, vp);
            check(fp.editArea.getChildren().size() == editAreaChildrenBefore, "editArea child count stable across frames");
            check(dpBefore.scrollView().getChildren().size() == scrollChildrenBefore, "dock scroll children count stable across frames");
        }

        check(findDockPanel(fp) == dpBefore, "exact same UIPlacementDockPanel instance reused across frames (no rebuild)");

        /* Rotate observation view with right-drag: orbitYaw changes, placement unchanged. */
        double yawBefore = stage.orbitYaw;
        Vec3 placementBefore = stage.placement;
        ctx.setMouse(vp.mx(), vp.my(), 1);
        boolean dragStarted = stage.tryStartViewDrag(ctx, vp);
        check(dragStarted && stage.viewDragMode != 0, "right mouse drag starts view rotation");
        ctx.setMouse(vp.mx() + 60, vp.my() + 20, 1);
        stage.update(ctx, vp);
        check(Math.abs(stage.orbitYaw - yawBefore) > 1E-3, "view orbit yaw changed during placement");
        check(stage.placement.equals(placementBefore), "view orbit drag did not move preset placement");
        stage.handleToolRelease(ctx);
        check(PlacementStage.isActive(), "preview remains active after orbit drag and release");

        /* Scroll zoom changes orbitDistance. */
        double distBefore = stage.orbitDistance;
        ctx.setMouse(vp.mx(), vp.my(), 0);
        ctx.mouseWheel = 2.0;
        boolean zoomHandled = stage.scrollZoom(ctx, vp);
        check(zoomHandled && Math.abs(stage.orbitDistance - distBefore) > 1E-6, "mouse wheel zoom adjusts orbit distance");
        ctx.mouseWheel = 0D;

        stage.cancel(true);
        check(!PlacementStage.isActive(), "cleanup after view navigation test");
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
        check(rx.size() >= 2 && Math.abs(rx.get(0).getValue() - (0D + actualDeltaX)) < 1E-3
            && Math.abs(rx.get(rx.size() - 1).getValue() - (10D + actualDeltaX)) < 1E-3,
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
