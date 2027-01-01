package com.movablecamera.client;

import com.movablecamera.clip.LensCalibrator;
import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.LensCalibration;
import com.movablecamera.core.Rig;
import com.movablecamera.preset.ScenePresets;
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.film.controller.UIFilmController;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.ScrollDirection;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.utils.keyframes.Keyframe;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lens &amp; preset calibration overlay for a live {@link MovableCameraClip} in an open film editor.
 *
 * <p>Separates fixed regions (health header, action bar, verification banner) from scrollable
 * lists (issue cards, fix options) so the primary actions and the outcome of calibration are
 * always on screen. Applying is closed-loop: before-state snapshot, batched edit, re-inspection
 * and measured position/angle residual reported back.</p>
 */
public class UICalibrationOverlay extends UIOverlayPanel
{
    private final UIFilmPanel filmPanel;
    private final MovableCameraClip clip;

    private final UILabel statusLabel;
    private final UILabel metricLabel;
    private final UIScrollView issueScroll;
    private final UIScrollView optScroll;
    private final UILabel resultLine1;
    private final UILabel resultLine2;
    private final UIButton applyButton;
    private final UIButton recommendButton;

    private boolean optFixState;
    private boolean optDisableAdditive;
    private boolean optRepairBindings = true;
    private boolean optAlignCharacterTime;
    private boolean optAlignStart;
    private boolean optAlignAnchorPos;
    private boolean optBakePose;

    private double targetX;
    private double targetY;
    private double targetZ;

    private Object lastCalibrationUndo;
    private Object lastCalibrationManager;

    private UITrackpad tx;
    private UITrackpad ty;
    private UITrackpad tz;

    public UICalibrationOverlay(UIFilmPanel filmPanel, MovableCameraClip clip)
    {
        super(MCKeys.CAL_TITLE);

        this.filmPanel = filmPanel;
        this.clip = clip;

        this.statusLabel = UI.label(MCKeys.CAL_HEALTH_OK, 18, 0x8fe09b).labelAnchor(0F, 0.5F);
        this.metricLabel = UI.label(MCKeys.CAL_SECTION_ISSUES, 13, 0xb8c6d0).labelAnchor(0F, 0.5F);

        UIElement headerBox = new UIElement();
        headerBox.relative(this.content).xy(8, 4).w(1F, -16).h(42);

        this.statusLabel.relative(headerBox).xy(0, 9).w(1F, -96).h(18);
        this.metricLabel.relative(headerBox).xy(0, 28).w(1F, -4).h(12);

        UIButton reinspect = new UIButton(MCKeys.CAL_BTN_REINSPECT, (b) -> this.refreshDiagnostics());

        reinspect.tooltip(MCKeys.CAL_BTN_REINSPECT_TIP);
        reinspect.relative(headerBox).x(1F, -86).y(2).w(84).h(20);
        headerBox.add(this.statusLabel, this.metricLabel, reinspect);

        this.issueScroll = new UIScrollView(ScrollDirection.VERTICAL);
        this.issueScroll.relative(this.content).x(8).y(50).w(1F, -16).h(0.40F, -50);
        this.issueScroll.column(3).stretch().vertical().height(38);
        this.issueScroll.scroll.cancelScrolling();

        UILabel optTitle = UI.label(MCKeys.CAL_SECTION_OPTIONS, 16, 0xffffff).labelAnchor(0F, 0.5F);

        optTitle.relative(this.content).x(8).y(0.40F, 2).w(1F, -16).h(16);

        this.optScroll = new UIScrollView(ScrollDirection.VERTICAL);
        this.optScroll.relative(this.content).x(8).y(0.40F, 20).w(1F, -16).h(0.60F, -89);
        this.optScroll.column(4).stretch().vertical().height(20);
        this.optScroll.scroll.cancelScrolling();

        this.resultLine1 = UI.label(IKey.EMPTY, 15, 0xb8c6d0).labelAnchor(0F, 0.5F);
        this.resultLine1.relative(this.content).x(8).y(1F, -65).w(1F, -16).h(15);

        this.resultLine2 = UI.label(IKey.EMPTY, 14, 0x9fb0bd).labelAnchor(0F, 0.5F);
        this.resultLine2.relative(this.content).x(8).y(1F, -48).w(1F, -16).h(14);

        this.recommendButton = new UIButton(MCKeys.CAL_BTN_RECOMMENDED, (b) -> this.runCalibration(true));
        this.recommendButton.tooltip(MCKeys.CAL_BTN_RECOMMENDED_TIP);

        this.applyButton = new UIButton(MCKeys.CAL_BTN_APPLY, (b) -> this.runCalibration(false));
        this.applyButton.color(0x2f7d4f, 0x3c9963);
        this.applyButton.tooltip(MCKeys.CAL_BTN_APPLY_TIP);

        UIButton undo = new UIButton(MCKeys.CAL_BTN_UNDO, (b) -> this.undoLast());
        undo.tooltip(MCKeys.CAL_BTN_UNDO_TIP);

        UIButton close = new UIButton(MCKeys.CAL_BTN_CLOSE, (b) -> this.close());

        UIElement buttons = UI.row(5, 0, 22, this.recommendButton, this.applyButton, undo, close);

        buttons.relative(this.content).x(8).y(1F, -30).w(1F, -16).h(22);

        this.content.add(headerBox, this.issueScroll, optTitle, this.optScroll, this.resultLine1, this.resultLine2, buttons);

        this.initialiseTargetAndOptions();
        this.buildOptions();
        this.refreshDiagnostics();
        this.setResultText(MCKeys.CAL_READY_HINT.get(), "", 0xb8c6d0);
    }

    private void initialiseTargetAndOptions()
    {
        Film film = this.filmPanel == null ? null : this.filmPanel.getData();

        if (film != null && this.clip != null)
        {
            LensCalibrator.Session session = this.buildSession(film);
            LensCalibration.Report report = LensCalibrator.inspect(session);
            LensCalibration.Plan recommended = LensCalibration.Plan.recommended(LensCalibrator.inspectInput(session), report);

            this.optFixState = recommended.enableLayer || recommended.liftAboveOccluders || recommended.switchToLensView
                || recommended.stopFlight || recommended.moveCursorIntoClip;
            this.optRepairBindings = recommended.repairBrokenBindingsToWorld;

            Camera cam = this.filmPanel.getCamera();

            if (cam != null)
            {
                this.targetX = cam.position.x;
                this.targetY = cam.position.y;
                this.targetZ = cam.position.z;
            }
        }
    }

    private void buildOptions()
    {
        this.optScroll.removeAll();

        this.optScroll.add(
            new UIToggle(MCKeys.CAL_OPT_FIX_STATE, this.optFixState, (t) -> this.optFixState = t.getValue()),
            new UIToggle(MCKeys.CAL_OPT_DISABLE_ADDITIVE, this.optDisableAdditive, (t) -> this.optDisableAdditive = t.getValue()),
            new UIToggle(MCKeys.CAL_OPT_REPAIR_BINDINGS, this.optRepairBindings, (t) -> this.optRepairBindings = t.getValue()),
            new UIToggle(MCKeys.CAL_OPT_ALIGN_START, this.optAlignStart, (t) -> this.optAlignStart = t.getValue()),
            new UIToggle(MCKeys.CAL_OPT_ALIGN_CHARACTER_TIME, this.optAlignCharacterTime, (t) -> this.optAlignCharacterTime = t.getValue()),
            new UIToggle(MCKeys.CAL_OPT_ALIGN_POS, this.optAlignAnchorPos, (t) -> this.optAlignAnchorPos = t.getValue())
        );

        this.tx = this.targetTrackpad(MCKeys.CAL_TARGET_X, 0);
        this.ty = this.targetTrackpad(MCKeys.CAL_TARGET_Y, 1);
        this.tz = this.targetTrackpad(MCKeys.CAL_TARGET_Z, 2);

        UIButton fromCamera = new UIButton(MCKeys.CAL_BTN_FROM_CAMERA, (b) -> this.targetFromCamera());

        fromCamera.tooltip(MCKeys.CAL_BTN_FROM_CAMERA_TIP);

        this.optScroll.add(
            UI.row(4, 0, 20, this.tx, this.ty, this.tz),
            fromCamera,
            new UIToggle(MCKeys.CAL_OPT_BAKE_POSE, this.optBakePose, (t) -> this.optBakePose = t.getValue())
        );

        this.optScroll.resize();
    }

    private UITrackpad targetTrackpad(IKey label, int axis)
    {
        UITrackpad trackpad = new UITrackpad((v) ->
        {
            if (axis == 0)
            {
                this.targetX = v;
            }
            else if (axis == 1)
            {
                this.targetY = v;
            }
            else
            {
                this.targetZ = v;
            }
        }).forcedLabel(label);

        trackpad.setValue(axis == 0 ? this.targetX : axis == 1 ? this.targetY : this.targetZ);

        return trackpad;
    }

    private void targetFromCamera()
    {
        Camera cam = this.filmPanel == null ? null : this.filmPanel.getCamera();

        if (cam == null)
        {
            return;
        }

        this.targetX = cam.position.x;
        this.targetY = cam.position.y;
        this.targetZ = cam.position.z;

        this.tx.setValue(this.targetX);
        this.ty.setValue(this.targetY);
        this.tz.setValue(this.targetZ);
    }

    private boolean isClipStillInFilm()
    {
        Film film = this.filmPanel == null ? null : this.filmPanel.getData();

        return film != null && this.clip != null && this.clip.getParent() != null && film.camera.get().contains(this.clip);
    }

    private LensCalibrator.Session buildSession(Film film)
    {
        LensCalibrator.Session session = new LensCalibrator.Session();

        session.clip = this.clip;
        session.cameraClips = film.camera;
        session.cursorFilmTick = this.filmPanel.getCursor();
        session.lensPov = this.filmPanel.getController().getPovMode() == UIFilmController.CAMERA_MODE_CAMERA;
        session.flying = this.filmPanel.isFlying();
        session.running = this.filmPanel.isRunning();
        session.entityFrames = (id, filmTime, follow) ->
        {
            if (id == null || id.isEmpty())
            {
                return null;
            }

            Replay replay = film.replays.getById(id);

            return replay == null ? null : MovableCameraClip.replayEntityFrame(replay, filmTime, follow);
        };
        session.replayTickSpan = (id) ->
        {
            Replay replay = id == null ? null : film.replays.getById(id);

            if (replay == null)
            {
                return null;
            }

            return replayMinMaxKeyTick(replay);
        };
        session.characterTimeShifter = (id, delta) ->
        {
            Replay replay = id == null ? null : film.replays.getById(id);

            if (replay == null)
            {
                return false;
            }

            ScenePresets.shiftReplayTimeWithLoops(replay, delta);

            return true;
        };

        return session;
    }

    private static float[] replayMinMaxKeyTick(Replay replay)
    {
        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;

        for (KeyframeChannel<?> channel : replay.keyframes.getChannels())
        {
            for (int i = 0; i < channel.getKeyframes().size(); i++)
            {
                Keyframe<?> key = channel.getKeyframes().get(i);

                min = Math.min(min, key.getTick());
                max = Math.max(max, key.getTick());
            }
        }

        return min == Float.MAX_VALUE ? null : new float[] {min, max};
    }

    private void refreshDiagnostics()
    {
        this.issueScroll.removeAll();

        if (!this.isClipStillInFilm())
        {
            this.statusLabel.label = MCKeys.CAL_REJECT_DETACHED;
            this.statusLabel.color(0xff7b7b, false);
            this.metricLabel.label = IKey.EMPTY;
            this.applyButton.setEnabled(false);
            this.recommendButton.setEnabled(false);
            this.issueScroll.resize();

            return;
        }

        Film film = this.filmPanel.getData();
        LensCalibrator.Session session = this.buildSession(film);
        LensCalibration.Input input = LensCalibrator.inspectInput(session);
        LensCalibration.Report report = LensCalibrator.inspect(session);

        if (report.healthy())
        {
            this.statusLabel.label = MCKeys.CAL_HEALTH_OK;
            this.statusLabel.color(0x8fe09b, false);
        }
        else
        {
            this.statusLabel.label = PresetUi.key(String.format(Locale.ROOT, MCKeys.CAL_HEALTH_ISSUES.get(), report.issues.size(), report.fixableCount()));
            int color = report.errorCount() > 0 ? 0xff8787 : 0xf0c46c;

            this.statusLabel.color(color, false);
        }

        this.metricLabel.label = PresetUi.key(String.format(Locale.ROOT, MCKeys.CAL_METRICS_FORMAT.get(),
            input.positionSpan, input.angleSpan, Math.max(1, this.clip.duration.get()), this.clip.layer.get()));

        this.applyButton.setEnabled(true);
        this.recommendButton.setEnabled(true);

        if (report.healthy())
        {
            this.issueScroll.add(UI.label(MCKeys.CAL_ISSUES_NONE, 18, 0x8fe09b));
        }
        else
        {
            for (LensCalibration.Issue issue : report.issues)
            {
                this.issueScroll.add(issueCard(issue));
            }
        }

        this.issueScroll.resize();
    }

    private UIElement issueCard(LensCalibration.Issue issue)
    {
        UIElement card = new UIElement();

        card.h(36);

        int color = issue.severity == LensCalibration.Severity.ERROR ? 0xff8c8c
            : issue.severity == LensCalibration.Severity.WARNING ? 0xf0c46c : 0x9fd0ff;

        IKey titleKey = issueTitleKey(issue.code);
        IKey hintKey = issueHintKey(issue.code);
        String hintText = hintKey.get();

        if (hintText.contains("%s") && !issue.detail.isEmpty())
        {
            hintText = String.format(Locale.ROOT, hintText, issue.detail);
        }

        UILabel line1 = UI.label(titleKey, 16, color).labelAnchor(0F, 0.5F);
        UILabel line2 = UI.label(IKey.constant(hintText), 12, 0xb0bec8).labelAnchor(0F, 0.5F);

        line1.relative(card).xy(4, 9).w(1F, -8).h(15);
        line2.relative(card).xy(4, 25).w(1F, -8).h(12);
        card.add(line1, line2);

        return card;
    }

    private static IKey issueTitleKey(LensCalibration.Code code)
    {
        switch (code)
        {
            case LAYER_DISABLED: return MCKeys.CAL_ISSUE_LAYER_DISABLED;
            case ADDITIVE_MODE: return MCKeys.CAL_ISSUE_ADDITIVE_MODE;
            case CURSOR_OUTSIDE_CLIP: return MCKeys.CAL_ISSUE_CURSOR_OUTSIDE_CLIP;
            case HIGHER_LAYER_OCCLUSION: return MCKeys.CAL_ISSUE_HIGHER_LAYER_OCCLUSION;
            case FLIGHT_MANUAL_OVERRIDE: return MCKeys.CAL_ISSUE_FLIGHT_MANUAL_OVERRIDE;
            case NON_CAMERA_POV: return MCKeys.CAL_ISSUE_NON_CAMERA_POV;
            case STATIC_PATH: return MCKeys.CAL_ISSUE_STATIC_PATH;
            case BROKEN_BASE_BINDING: return MCKeys.CAL_ISSUE_BROKEN_BASE_BINDING;
            case BROKEN_SEGMENT_BINDING: return MCKeys.CAL_ISSUE_BROKEN_SEGMENT_BINDING;
            case CHARACTER_TIME_MISALIGN: return MCKeys.CAL_ISSUE_CHARACTER_TIME_MISALIGN;
            default: return MCKeys.CAL_TITLE;
        }
    }

    private static IKey issueHintKey(LensCalibration.Code code)
    {
        switch (code)
        {
            case LAYER_DISABLED: return MCKeys.CAL_HINT_LAYER_DISABLED;
            case ADDITIVE_MODE: return MCKeys.CAL_HINT_ADDITIVE_MODE;
            case CURSOR_OUTSIDE_CLIP: return MCKeys.CAL_HINT_CURSOR_OUTSIDE_CLIP;
            case HIGHER_LAYER_OCCLUSION: return MCKeys.CAL_HINT_HIGHER_LAYER_OCCLUSION;
            case FLIGHT_MANUAL_OVERRIDE: return MCKeys.CAL_HINT_FLIGHT_MANUAL_OVERRIDE;
            case NON_CAMERA_POV: return MCKeys.CAL_HINT_NON_CAMERA_POV;
            case STATIC_PATH: return MCKeys.CAL_HINT_STATIC_PATH;
            case BROKEN_BASE_BINDING: return MCKeys.CAL_HINT_BROKEN_BASE_BINDING;
            case BROKEN_SEGMENT_BINDING: return MCKeys.CAL_HINT_BROKEN_SEGMENT_BINDING;
            case CHARACTER_TIME_MISALIGN: return MCKeys.CAL_HINT_CHARACTER_TIME_MISALIGN;
            default: return MCKeys.CAL_HINT_STATIC_PATH;
        }
    }

    private LensCalibration.Plan collectPlan()
    {
        LensCalibration.Plan plan = new LensCalibration.Plan();

        plan.enableLayer = this.optFixState;
        plan.liftAboveOccluders = this.optFixState;
        plan.switchToLensView = this.optFixState;
        plan.stopFlight = this.optFixState;
        plan.moveCursorIntoClip = this.optFixState;
        plan.disableAdditive = this.optDisableAdditive;
        plan.repairBrokenBindingsToWorld = this.optRepairBindings;
        plan.alignCharacterTime = this.optAlignCharacterTime;
        plan.alignClipStartToCursor = this.optAlignStart;
        plan.alignAnchorPosition = this.optAlignAnchorPos;
        plan.targetX = this.targetX;
        plan.targetY = this.targetY;
        plan.targetZ = this.targetZ;
        plan.bakePoseAtCursor = this.optBakePose;

        return plan;
    }

    private static boolean planEmpty(LensCalibration.Plan plan)
    {
        return !plan.enableLayer && !plan.liftAboveOccluders && !plan.switchToLensView && !plan.stopFlight
            && !plan.moveCursorIntoClip && !plan.disableAdditive && !plan.repairBrokenBindingsToWorld
            && !plan.alignCharacterTime && !plan.alignClipStartToCursor && !plan.alignAnchorPosition
            && !plan.bakePoseAtCursor;
    }

    private void runCalibration(boolean useRecommended)
    {
        UIContext context = this.getContext();

        if (!this.isClipStillInFilm())
        {
            this.setResultText(MCKeys.CAL_REJECT_DETACHED.get(), "", 0xff7b7b);
            PresetUi.notify(context, true, MCKeys.CAL_REJECT_DETACHED.get());

            return;
        }

        Film film = this.filmPanel.getData();

        if (this.filmPanel.isRunning())
        {
            this.filmPanel.togglePlayback();
        }

        LensCalibrator.Session session = this.buildSession(film);
        LensCalibration.Plan plan;

        if (useRecommended)
        {
            LensCalibration.Input input = LensCalibrator.inspectInput(session);
            LensCalibration.Report report = LensCalibration.analyze(input);

            plan = LensCalibration.Plan.recommended(input, report);
            plan.disableAdditive = this.optDisableAdditive;
        }
        else
        {
            plan = this.collectPlan();

            if (planEmpty(plan))
            {
                this.setResultText(MCKeys.CAL_MSG_NO_SELECTION.get(), MCKeys.CAL_READY_HINT.get(), 0xf0c46c);
                PresetUi.notify(context, true, MCKeys.CAL_MSG_NO_SELECTION.get());

                return;
            }
        }

        if (plan.bakePoseAtCursor)
        {
            Camera cam = this.filmPanel.getCamera();

            session.viewportPose = cam == null ? null : MovableCameraClip.poseOf(new Position(cam));
        }

        boolean movingCursorOutside = plan.moveCursorIntoClip
            && (this.filmPanel.getCursor() < this.clip.tick.get()
                || this.filmPanel.getCursor() >= this.clip.tick.get() + this.clip.duration.get());
        boolean editorWillChange = plan.stopFlight && session.flying
            || plan.switchToLensView && !session.lensPov
            || movingCursorOutside;

        this.filmPanel.flushUndo();
        Object undoBefore = this.filmPanel.getUndoHandler() == null ? null
            : this.filmPanel.getUndoHandler().getUndoManager().getCurrentUndo();

        LensCalibrator.ApplyResult result = LensCalibrator.apply(session, plan);

        if (result.rejected)
        {
            String reason = rejectReasonText(result.rejectReason);

            this.setResultText(MCKeys.CAL_MSG_REJECTED.get().replace("%s", reason), "", 0xff7b7b);
            PresetUi.notify(context, true, MCKeys.CAL_MSG_REJECTED.get().replace("%s", reason));
            this.refreshDiagnostics();

            return;
        }

        if (plan.stopFlight && this.filmPanel.isFlying())
        {
            this.filmPanel.setFlight(false);
        }

        if (plan.switchToLensView && this.filmPanel.getController().getPovMode() != UIFilmController.CAMERA_MODE_CAMERA)
        {
            this.filmPanel.getController().setPov(UIFilmController.CAMERA_MODE_CAMERA);
        }

        if (movingCursorOutside)
        {
            this.filmPanel.setCursor(Math.max(0, this.clip.tick.get()));
        }

        if (this.filmPanel.getUndoHandler() != null)
        {
            this.filmPanel.getUndoHandler().submitUndo(true);

            Object undoAfter = this.filmPanel.getUndoHandler().getUndoManager().getCurrentUndo();

            if (undoAfter != null && undoAfter != undoBefore)
            {
                this.lastCalibrationUndo = undoAfter;
                this.lastCalibrationManager = this.filmPanel.getUndoHandler().getUndoManager();
            }
            else
            {
                this.lastCalibrationUndo = null;
                this.lastCalibrationManager = null;
            }
        }

        this.filmPanel.fillData();
        this.refreshDiagnostics();

        String changeSummary = changeSummaryText(result.changes);
        String metricLine = verificationLine(result, editorWillChange);
        boolean ok = result.verification.passed;
        int color = ok ? 0x8fe09b : 0xff9c7b;

        if (changeSummary.isEmpty() && !editorWillChange)
        {
            this.setResultText(MCKeys.CAL_NO_CHANGES_NEEDED.get(), metricLine, 0xf0c46c);
            PresetUi.notify(context, false, MCKeys.CAL_NO_CHANGES_NEEDED.get());
        }
        else
        {
            this.setResultText(changeSummary, metricLine, color);

            if (ok)
            {
                PresetUi.notify(context, false, changeSummary);
            }
            else
            {
                PresetUi.notify(context, true, metricLine);
            }
        }

        if (result.afterReport != null)
        {
            this.resultLine2.label = PresetUi.key(this.resultLine2.label.get() + "  |  " + String.format(
                Locale.ROOT, MCKeys.CAL_REMAINING_FORMAT.get(), result.afterReport.issues.size(), result.afterReport.fixableCount()
            ));
        }
    }

    private String verificationLine(LensCalibrator.ApplyResult result, boolean editorWillChange)
    {
        LensCalibration.Verification verification = result.verification;

        if (verification.applicableTarget)
        {
            String format = verification.passed ? MCKeys.CAL_VERIFY_PASS_FORMAT.get() : MCKeys.CAL_VERIFY_FAIL_FORMAT.get();

            return String.format(Locale.ROOT, format, verification.positionError, verification.angleErrorDeg);
        }

        if (verification.applicableInvariant)
        {
            String format = verification.passed ? MCKeys.CAL_VERIFY_INVARIANT_PASS_FORMAT.get() : MCKeys.CAL_VERIFY_FAIL_FORMAT.get();

            return String.format(Locale.ROOT, format, verification.driftPosition, verification.driftAngleDeg);
        }

        return MCKeys.CAL_STATE_ONLY_VERIFY.get();
    }

    private static String changeSummaryText(List<String> changes)
    {
        if (changes == null || changes.isEmpty())
        {
            return "";
        }

        List<String> labels = new ArrayList<>();

        int maxShown = 4;

        for (int i = 0; i < Math.min(maxShown, changes.size()); i++)
        {
            labels.add(changeLabel(changes.get(i)));
        }

        String joined = String.join("、", labels);

        if (changes.size() > maxShown)
        {
            joined += " " + String.format(Locale.ROOT, MCKeys.CAL_CHANGES_OVERFLOW.get(), changes.size() - maxShown);
        }

        return MCKeys.CAL_APPLIED_PREFIX.get() + joined;
    }

    private static String changeLabel(String code)
    {
        switch (code)
        {
            case "enable": return MCKeys.CAL_CHANGE_ENABLE.get();
            case "lift_layer": return MCKeys.CAL_CHANGE_LIFT.get();
            case "disable_additive": return MCKeys.CAL_CHANGE_DISABLE_ADDITIVE.get();
            case "align_start": return MCKeys.CAL_CHANGE_ALIGN_START.get();
            case "repair_base": return MCKeys.CAL_CHANGE_REPAIR_BASE.get();
            case "repair_segments": return MCKeys.CAL_CHANGE_REPAIR_SEGMENTS.get();
            case "anchor_position": return MCKeys.CAL_CHANGE_ANCHOR_POS.get();
            case "bake_pose": return MCKeys.CAL_CHANGE_BAKE_POSE.get();
            case "character_time": return MCKeys.CAL_CHANGE_CHARACTER_TIME.get();
            default: return code;
        }
    }

    private static String rejectReasonText(String code)
    {
        if (code == null)
        {
            return MCKeys.CAL_REJECT_GENERIC.get();
        }

        switch (code)
        {
            case "non_finite_target": return MCKeys.CAL_REJECT_NONFINITE.get();
            case "binding_frame_unavailable": return MCKeys.CAL_REJECT_NO_FRAME.get();
            case "viewport_pose_unavailable": return MCKeys.CAL_REJECT_NO_VIEWPOSE.get();
            case "character_time_unavailable": return MCKeys.CAL_REJECT_CHAR_TIME.get();
            case "detached": return MCKeys.CAL_REJECT_DETACHED.get();
            default: return MCKeys.CAL_REJECT_GENERIC.get();
        }
    }

    private void undoLast()
    {
        UIContext context = this.getContext();

        if (this.filmPanel == null || this.filmPanel.getUndoHandler() == null)
        {
            PresetUi.notify(context, true, MCKeys.CAL_UNDO_UNAVAILABLE.get());

            return;
        }

        Object manager = this.filmPanel.getUndoHandler().getUndoManager();
        Object current = this.filmPanel.getUndoHandler().getUndoManager().getCurrentUndo();

        if (this.lastCalibrationUndo == null || manager != this.lastCalibrationManager || current != this.lastCalibrationUndo)
        {
            PresetUi.notify(context, true, MCKeys.CAL_UNDO_UNAVAILABLE.get());
            this.lastCalibrationUndo = null;
            this.lastCalibrationManager = null;

            return;
        }

        this.filmPanel.undo();
        this.lastCalibrationUndo = null;
        this.lastCalibrationManager = null;
        this.filmPanel.restartActions();
        this.filmPanel.fillData();
        this.refreshDiagnostics();
        this.setResultText(MCKeys.CAL_UNDONE.get(), MCKeys.CAL_READY_HINT.get(), 0x9fd0ff);
    }

    private void setResultText(String line1, String line2, int color)
    {
        this.resultLine1.label = IKey.constant(line1 == null ? "" : line1);
        this.resultLine1.color(color, false);
        this.resultLine2.label = IKey.constant(line2 == null ? "" : line2);
        this.resultLine2.color(color == 0xff7b7b || color == 0xff9c7b ? color : 0xa9bcc8, false);
    }

    @Override
    public void onClose()
    {
        if (this.filmPanel != null)
        {
            this.filmPanel.fillData();
        }

        super.onClose();
    }
}
