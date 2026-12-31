package com.movablecamera.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure calibration model for a movable camera layer: what makes the lens fail to move as
 * expected, which deviations can be repaired deterministically, and how to verify the result.
 *
 * <p>No BBS or Minecraft types are referenced here, so {@code kernelTest} covers every rule and
 * verification check on a plain JVM.</p>
 */
public final class LensCalibration
{
    public static final double MIN_TRANSLATION_SPAN = 0.01D;
    public static final double MIN_ANGLE_SPAN_DEG = 0.2D;
    public static final double CHARACTER_OVERLAP_WARN_RATIO = 0.3D;

    public static final double TARGET_POSITION_TOLERANCE = 1E-4D;
    public static final double TARGET_ANGLE_TOLERANCE_DEG = 0.05D;
    public static final double INVARIANT_POSITION_TOLERANCE = 0.05D;
    public static final double INVARIANT_ANGLE_TOLERANCE_DEG = 0.5D;

    public enum Severity
    {
        INFO,
        WARNING,
        ERROR
    }

    public enum Code
    {
        LAYER_DISABLED,
        ADDITIVE_MODE,
        CURSOR_OUTSIDE_CLIP,
        HIGHER_LAYER_OCCLUSION,
        FLIGHT_MANUAL_OVERRIDE,
        NON_CAMERA_POV,
        STATIC_PATH,
        BROKEN_BASE_BINDING,
        BROKEN_SEGMENT_BINDING,
        CHARACTER_TIME_MISALIGN
    }

    public static final class Issue
    {
        public final Code code;
        public final Severity severity;
        public final boolean fixable;
        public final String detail;

        public Issue(Code code, Severity severity, boolean fixable, String detail)
        {
            this.code = code;
            this.severity = severity;
            this.fixable = fixable;
            this.detail = detail == null ? "" : detail;
        }
    }

    public static final class Input
    {
        public boolean enabled = true;
        public boolean additive;
        public boolean lensPov = true;
        public boolean flying;
        public boolean running;
        public float cursorFilmTick;
        public float clipStartTick;
        public int clipDuration = 1;
        public int higherOverwriteCount;
        public int highestBlockingLayer = -1;
        public boolean baseEntityBound;
        public boolean baseBindingResolved = true;
        public int brokenSegmentCount;
        public double positionSpan;
        public double angleSpan;
        /** 0..1 ratio of the bound replay's keyframe span overlapping the clip window, or &lt; 0 when not applicable. */
        public double characterOverlapRatio = -1D;

        public boolean cursorInsideClip()
        {
            return this.cursorFilmTick >= this.clipStartTick && this.cursorFilmTick < this.clipStartTick + Math.max(1, this.clipDuration);
        }
    }

    public static final class Report
    {
        public final List<Issue> issues = new ArrayList<>();

        public boolean has(Code code)
        {
            for (Issue issue : this.issues)
            {
                if (issue.code == code)
                {
                    return true;
                }
            }

            return false;
        }

        public int errorCount()
        {
            int count = 0;

            for (Issue issue : this.issues)
            {
                if (issue.severity == Severity.ERROR)
                {
                    count += 1;
                }
            }

            return count;
        }

        public int warningCount()
        {
            int count = 0;

            for (Issue issue : this.issues)
            {
                if (issue.severity == Severity.WARNING)
                {
                    count += 1;
                }
            }

            return count;
        }

        public int fixableCount()
        {
            int count = 0;

            for (Issue issue : this.issues)
            {
                if (issue.fixable)
                {
                    count += 1;
                }
            }

            return count;
        }

        public boolean healthy()
        {
            return this.issues.isEmpty();
        }
    }

    public static final class Plan
    {
        public boolean enableLayer = true;
        public boolean liftAboveOccluders = true;
        public boolean switchToLensView = true;
        public boolean stopFlight = true;
        public boolean moveCursorIntoClip = true;
        public boolean disableAdditive;
        public boolean repairBrokenBindingsToWorld = true;
        public boolean alignCharacterTime;
        public boolean alignAnchorPosition;
        public double targetX;
        public double targetY;
        public double targetZ;
        public boolean bakePoseAtCursor;
        public boolean alignClipStartToCursor;

        /** Non-destructive recommended defaults for the given report/input. */
        public static Plan recommended(Input input, Report report)
        {
            Plan plan = new Plan();

            plan.enableLayer = report.has(Code.LAYER_DISABLED);
            plan.liftAboveOccluders = report.has(Code.HIGHER_LAYER_OCCLUSION);
            plan.switchToLensView = report.has(Code.NON_CAMERA_POV);
            plan.stopFlight = report.has(Code.FLIGHT_MANUAL_OVERRIDE);
            plan.moveCursorIntoClip = report.has(Code.CURSOR_OUTSIDE_CLIP);
            plan.repairBrokenBindingsToWorld = report.has(Code.BROKEN_BASE_BINDING) || report.has(Code.BROKEN_SEGMENT_BINDING);
            plan.disableAdditive = false;

            /* A disabled layer with nothing else wrong still needs enabling; an additive layer is
             * left additive unless the user explicitly asks for standalone motion. */
            if (!input.enabled)
            {
                plan.enableLayer = true;
            }

            return plan;
        }
    }

    public static final class Verification
    {
        public double positionError;
        public double angleErrorDeg;
        public double driftPosition;
        public double driftAngleDeg;
        public boolean applicableTarget;
        public boolean applicableInvariant;
        public boolean passed;

        public static Verification notRun()
        {
            Verification verification = new Verification();

            verification.passed = true;

            return verification;
        }
    }

    public static final class MotionSpan
    {
        public final double maxTranslation;
        public final double maxAngleDeg;

        public MotionSpan(double maxTranslation, double maxAngleDeg)
        {
            this.maxTranslation = maxTranslation;
            this.maxAngleDeg = maxAngleDeg;
        }

        public boolean isStatic()
        {
            return this.maxTranslation < MIN_TRANSLATION_SPAN && this.maxAngleDeg < MIN_ANGLE_SPAN_DEG;
        }
    }

    private LensCalibration()
    {}

    /** Maximum pairwise translation and SO(3) orientation separation across the samples. */
    public static MotionSpan motionSpan(List<Rig> samples)
    {
        if (samples == null || samples.isEmpty())
        {
            return new MotionSpan(0D, 0D);
        }

        double maxDistance = 0D;
        double maxAngle = 0D;

        for (int i = 0; i < samples.size(); i++)
        {
            Rig a = samples.get(i);

            if (a == null)
            {
                continue;
            }

            for (int j = i + 1; j < samples.size(); j++)
            {
                Rig b = samples.get(j);

                if (b == null)
                {
                    continue;
                }

                double dx = a.x - b.x;
                double dy = a.y - b.y;
                double dz = a.z - b.z;

                maxDistance = Math.max(maxDistance, Math.sqrt(dx * dx + dy * dy + dz * dz));
                maxAngle = Math.max(maxAngle, angleBetweenDegrees(a, b));
            }
        }

        return new MotionSpan(maxDistance, maxAngle);
    }

    /** Geodesic rotation angle on SO(3) in degrees: immune to yaw wrap-around and Euler poles. */
    public static double angleBetweenDegrees(Rig a, Rig b)
    {
        if (a == null || b == null)
        {
            return 180D;
        }

        double[] ba = RigMath.basis(a.yaw, a.pitch, a.roll);
        double[] bb = RigMath.basis(b.yaw, b.pitch, b.roll);
        double trace = 0D;

        for (int axis = 0; axis < 3; axis++)
        {
            for (int k = 0; k < 3; k++)
            {
                trace += ba[k * 3 + axis] * bb[k * 3 + axis];
            }
        }

        double cosine = Math.max(-1D, Math.min(1D, (trace - 1D) / 2D));

        return Math.toDegrees(Math.acos(cosine));
    }

    /** Wraps {@code angle} to the nearest equivalent of {@code reference} in degrees. */
    public static double unwrapAngleNear(double angle, double reference)
    {
        return reference + RigMath.wrapDegrees(angle - reference);
    }

    public static Report analyze(Input input)
    {
        Report report = new Report();

        if (input == null)
        {
            report.issues.add(new Issue(Code.LAYER_DISABLED, Severity.ERROR, false, "missing input"));

            return report;
        }

        if (!input.enabled)
        {
            report.issues.add(new Issue(Code.LAYER_DISABLED, Severity.ERROR, true, ""));
        }

        if (input.flying)
        {
            report.issues.add(new Issue(Code.FLIGHT_MANUAL_OVERRIDE, Severity.ERROR, true, ""));
        }

        if (input.higherOverwriteCount > 0)
        {
            report.issues.add(new Issue(Code.HIGHER_LAYER_OCCLUSION, Severity.ERROR, true, String.valueOf(input.highestBlockingLayer)));
        }

        if (input.baseEntityBound && !input.baseBindingResolved)
        {
            report.issues.add(new Issue(Code.BROKEN_BASE_BINDING, Severity.ERROR, true, ""));
        }

        if (input.brokenSegmentCount > 0)
        {
            report.issues.add(new Issue(Code.BROKEN_SEGMENT_BINDING, Severity.ERROR, true, String.valueOf(input.brokenSegmentCount)));
        }

        if (input.additive)
        {
            report.issues.add(new Issue(Code.ADDITIVE_MODE, Severity.WARNING, true, ""));
        }

        if (!input.lensPov)
        {
            report.issues.add(new Issue(Code.NON_CAMERA_POV, Severity.WARNING, true, ""));
        }

        if (!input.cursorInsideClip())
        {
            report.issues.add(new Issue(Code.CURSOR_OUTSIDE_CLIP, Severity.WARNING, true, ""));
        }

        if (input.positionSpan < MIN_TRANSLATION_SPAN && input.angleSpan < MIN_ANGLE_SPAN_DEG)
        {
            report.issues.add(new Issue(Code.STATIC_PATH, Severity.WARNING, false, ""));
        }

        if (input.baseEntityBound && input.baseBindingResolved && input.characterOverlapRatio >= 0D
            && input.characterOverlapRatio < CHARACTER_OVERLAP_WARN_RATIO)
        {
            report.issues.add(new Issue(
                Code.CHARACTER_TIME_MISALIGN,
                Severity.WARNING,
                true,
                String.format(java.util.Locale.ROOT, "%.0f%%", input.characterOverlapRatio * 100D)
            ));
        }

        return report;
    }

    public static Verification verifyTarget(Rig expected, Rig actual)
    {
        Verification verification = new Verification();

        verification.applicableTarget = true;

        if (expected == null || actual == null || !finite(expected) || !finite(actual))
        {
            verification.positionError = Double.MAX_VALUE;
            verification.angleErrorDeg = Double.MAX_VALUE;
            verification.passed = false;

            return verification;
        }

        double dx = expected.x - actual.x;
        double dy = expected.y - actual.y;
        double dz = expected.z - actual.z;

        verification.positionError = Math.sqrt(dx * dx + dy * dy + dz * dz);
        verification.angleErrorDeg = angleBetweenDegrees(expected, actual);
        verification.passed = verification.positionError <= TARGET_POSITION_TOLERANCE
            && verification.angleErrorDeg <= TARGET_ANGLE_TOLERANCE_DEG;

        return verification;
    }

    public static Verification verifyInvariant(List<Rig> before, List<Rig> after)
    {
        Verification verification = new Verification();

        verification.applicableInvariant = true;

        if (before == null || after == null || before.isEmpty() || before.size() != after.size())
        {
            verification.driftPosition = Double.MAX_VALUE;
            verification.driftAngleDeg = Double.MAX_VALUE;
            verification.passed = false;

            return verification;
        }

        double maxPosition = 0D;
        double maxAngle = 0D;

        for (int i = 0; i < before.size(); i++)
        {
            Rig a = before.get(i);
            Rig b = after.get(i);

            if (a == null || b == null || !finite(a) || !finite(b))
            {
                verification.driftPosition = Double.MAX_VALUE;
                verification.driftAngleDeg = Double.MAX_VALUE;
                verification.passed = false;

                return verification;
            }

            double dx = a.x - b.x;
            double dy = a.y - b.y;
            double dz = a.z - b.z;

            maxPosition = Math.max(maxPosition, Math.sqrt(dx * dx + dy * dy + dz * dz));
            maxAngle = Math.max(maxAngle, angleBetweenDegrees(a, b));
        }

        verification.driftPosition = maxPosition;
        verification.driftAngleDeg = maxAngle;
        verification.passed = maxPosition <= INVARIANT_POSITION_TOLERANCE && maxAngle <= INVARIANT_ANGLE_TOLERANCE_DEG;

        return verification;
    }

    public static boolean finite(double value)
    {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }

    public static boolean finite(Rig rig)
    {
        return rig != null && finite(rig.x) && finite(rig.y) && finite(rig.z)
            && finite(rig.yaw) && finite(rig.pitch) && finite(rig.roll);
    }
}
