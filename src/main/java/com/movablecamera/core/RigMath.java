package com.movablecamera.core;

/**
 * First-principles positioning kernel for a movable camera layer.
 *
 * <h2>Model</h2>
 * Every object that has a place and a facing is a {@link Rig}: an element of the rigid group
 * SE(3), stored in BBS's camera convention (position + yaw/pitch/roll degrees).
 *
 * <ul>
 *   <li>A camera layer stores its keyframes as a function of time in <b>layer-local</b> space:
 *       {@code L(t)}. The keyframe channels never contain world coordinates.</li>
 *   <li>The layer's <b>anchor</b> is a pose {@code A} (world-anchored: a constant; entity-anchored:
 *       {@code A(t) = E(t) o O}, where {@code E(t)} is the referenced replay entity's frame at
 *       time {@code t} and {@code O} is a constant offset).</li>
 *   <li>The world pose of the camera at time {@code t} is the group product
 *       <b>{@code W(t) = A(t) o L(t)}</b>.</li>
 * </ul>
 *
 * <p>Composing on the <b>left</b> by the anchor is what makes the whole layer movable: changing
 * {@code A} moves/rotates the complete path without touching a single keyframe. Inverting the
 * product is what makes keying work in world space: {@code L(t) = A(t)^-1 o W(t)}.</p>
 *
 * <p>Because {@code A} is applied to local coordinates, two saves that run the same preset with
 * different anchors evaluate the <b>same</b> local numbers through the <b>same</b> code path; only
 * the anchor differs. Relative geometry (camera-to-anchor, camera-to-entity, replay-to-anchor) is
 * therefore reproduced bit for bit, as long as pure translations are kept as pure translations
 * (see the exact fast paths below).</p>
 *
 * <p>No Minecraft or BBS types are referenced here, so the kernel is covered by plain JVM tests.</p>
 */
public final class RigMath
{
    /** Below this cosine the pitch is treated as a gimbal pole. */
    private static final double GIMBAL_EPS = 1E-9D;

    private RigMath()
    {}

    /* ---------------------------------------------------------------- matrices */

    /** Row-major 3x3: out[r * 3 + c]. */
    private static double[] mul(double[] a, double[] b)
    {
        double[] o = new double[9];

        for (int r = 0; r < 3; r++)
        {
            for (int c = 0; c < 3; c++)
            {
                o[r * 3 + c] = a[r * 3] * b[c]
                    + a[r * 3 + 1] * b[3 + c]
                    + a[r * 3 + 2] * b[6 + c];
            }
        }

        return o;
    }

    private static double[] transpose(double[] m)
    {
        return new double[] {
            m[0], m[3], m[6],
            m[1], m[4], m[7],
            m[2], m[5], m[8]
        };
    }

    private static double[] apply(double[] m, double x, double y, double z)
    {
        return new double[] {
            m[0] * x + m[1] * y + m[2] * z,
            m[3] * x + m[4] * y + m[5] * z,
            m[6] * x + m[7] * y + m[8] * z
        };
    }

    private static double[] rotX(double a)
    {
        double c = Math.cos(a);
        double s = Math.sin(a);

        return new double[] {1, 0, 0, 0, c, -s, 0, s, c};
    }

    private static double[] rotY(double a)
    {
        double c = Math.cos(a);
        double s = Math.sin(a);

        return new double[] {c, 0, s, 0, 1, 0, -s, 0, c};
    }

    private static double[] rotZ(double a)
    {
        double c = Math.cos(a);
        double s = Math.sin(a);

        return new double[] {c, -s, 0, s, c, 0, 0, 0, 1};
    }

    /**
     * World orientation basis {@code B} of a camera with the given BBS angles:
     * {@code B = Ry(-yaw) * Rx(-pitch) * Rz(-roll)}. Maps camera-local vectors to world vectors.
     */
    public static double[] basis(double yaw, double pitch, double roll)
    {
        double[] ry = rotY(Math.toRadians(-yaw));
        double[] rx = rotX(Math.toRadians(-pitch));
        double[] rz = rotZ(Math.toRadians(-roll));

        return mul(mul(ry, rx), rz);
    }

    /** View rotation {@code R = Rz(roll) * Rx(pitch) * Ry(yaw) = B^T} (world vectors to view). */
    public static double[] view(double yaw, double pitch, double roll)
    {
        return transpose(basis(yaw, pitch, roll));
    }

    /* ---------------------------------------------------------------- Euler */

    /**
     * Decomposes a view rotation {@code R = Rz(roll) * Rx(pitch) * Ry(yaw)} into BBS angles
     * (degrees). At a gimbal pole, roll is folded to zero.
     */
    public static double[] eulerFromView(double[] R)
    {
        double sp = clamp(R[7], -1D, 1D);
        double pitch = Math.asin(sp);
        double cp = Math.cos(pitch);
        double yaw;
        double roll;

        if (Math.abs(cp) > GIMBAL_EPS)
        {
            yaw = Math.atan2(-R[6], R[8]);
            roll = Math.atan2(-R[1], R[4]);
        }
        else
        {
            /* At the pole R = [[cy, 0, sy], [±sy, 0, ∓cy], [0, ±1, 0]] with roll folded to 0. */
            roll = 0D;
            yaw = Math.atan2(R[2], R[0]);
        }

        return new double[] {Math.toDegrees(yaw), Math.toDegrees(pitch), Math.toDegrees(roll)};
    }

    /** A pose from a view matrix and a position. */
    public static Rig fromView(double[] R, double x, double y, double z)
    {
        double[] a = eulerFromView(R);

        return new Rig(x, y, z, a[0], a[1], a[2]);
    }

    /** A pose from a world orientation basis ({@code B = R^T}) and a position. */
    public static Rig fromBasis(double[] B, double x, double y, double z)
    {
        return fromView(transpose(B), x, y, z);
    }

    /* ---------------------------------------------------------------- group operations */

    /**
     * Group product {@code parent o child}: the child pose expressed in the parent's local frame,
     * placed into the world.
     *
     * <p>Exact fast paths: a translation-only parent returns the child unchanged apart from the
     * shifted position, with the child's angle values passed through untouched (not round-tripped
     * through trigonometry). This is what keeps a translated preset bit-identical to its source.</p>
     */
    public static Rig compose(Rig parent, Rig child)
    {
        if (parent.isIdentity())
        {
            return child;
        }

        if (child.isIdentity())
        {
            return parent;
        }

        if (parent.isTranslationOnly())
        {
            return new Rig(
                parent.x + child.x,
                parent.y + child.y,
                parent.z + child.z,
                child.yaw, child.pitch, child.roll
            );
        }

        double[] bp = basis(parent.yaw, parent.pitch, parent.roll);

        if (child.isTranslationOnly())
        {
            double[] p = apply(bp, child.x, child.y, child.z);

            return new Rig(
                parent.x + p[0],
                parent.y + p[1],
                parent.z + p[2],
                parent.yaw, parent.pitch, parent.roll
            );
        }

        double[] bc = basis(child.yaw, child.pitch, child.roll);
        double[] b = mul(bp, bc);
        double[] p = apply(bp, child.x, child.y, child.z);
        double[] angles = eulerFromView(transpose(b));

        return new Rig(
            parent.x + p[0],
            parent.y + p[1],
            parent.z + p[2],
            angles[0], angles[1], angles[2]
        );
    }

    /** Group inverse {@code t^-1}: world-to-local. */
    public static Rig inverse(Rig t)
    {
        if (t.isIdentity())
        {
            return Rig.ZERO;
        }

        if (t.isTranslationOnly())
        {
            return new Rig(-t.x, -t.y, -t.z, 0D, 0D, 0D);
        }

        double[] b = basis(t.yaw, t.pitch, t.roll);
        double[] bt = transpose(b);
        double[] p = apply(bt, -t.x, -t.y, -t.z);
        /* The inverse's orientation basis is B^T, so its view rotation is (B^T)^T = B. */
        double[] angles = eulerFromView(b);

        return new Rig(p[0], p[1], p[2], angles[0], angles[1], angles[2]);
    }

    /**
     * {@code anchor^-1 o world}: the pose of something observed at {@code world}, expressed in the
     * anchor's local frame. With {@code world = compose(anchor, local)} this returns {@code local}.
     */
    public static Rig relative(Rig anchor, Rig world)
    {
        return compose(inverse(anchor), world);
    }

    /**
     * Re-expresses a local pose authored under {@code oldAnchor} as a local pose under
     * {@code newAnchor}, keeping its world pose unchanged:
     * {@code newLocal = newAnchor^-1 o (oldAnchor o oldLocal)}.
     */
    public static Rig rebaseLocal(Rig oldAnchor, Rig newAnchor, Rig oldLocal)
    {
        return relative(newAnchor, compose(oldAnchor, oldLocal));
    }

    /**
     * Converts a world-space translation of an anchor into a character-local offset translation:
     * returns a new local offset whose position is {@code offset.pos + frame^-1_rotation * worldDelta}
     * and whose angles are unchanged. Consequently {@code compose(frame, result)} has the exact same
     * orientation as {@code compose(frame, offset)} and its position equals
     * {@code compose(frame, offset).pos + worldDelta}. Pure group identity at the given frame.
     */
    public static Rig translateLocalOffset(Rig offset, Rig frame, Vec3 worldDelta)
    {
        if (offset == null)
        {
            return null;
        }

        if (worldDelta == null || (worldDelta.x == 0D && worldDelta.y == 0D && worldDelta.z == 0D))
        {
            return offset;
        }

        if (frame == null)
        {
            return new Rig(offset.x + worldDelta.x, offset.y + worldDelta.y, offset.z + worldDelta.z,
                offset.yaw, offset.pitch, offset.roll);
        }

        double[] bt = transpose(basis(frame.yaw, frame.pitch, frame.roll));
        double lx = bt[0] * worldDelta.x + bt[1] * worldDelta.y + bt[2] * worldDelta.z;
        double ly = bt[3] * worldDelta.x + bt[4] * worldDelta.y + bt[5] * worldDelta.z;
        double lz = bt[6] * worldDelta.x + bt[7] * worldDelta.y + bt[8] * worldDelta.z;

        return new Rig(offset.x + lx, offset.y + ly, offset.z + lz, offset.yaw, offset.pitch, offset.roll);
    }

    /** Transforms a point from the pose's local frame into world space: {@code P + B * p}. */
    public static Vec3 point(Rig t, Vec3 p)
    {
        if (t.isTranslationOnly())
        {
            return new Vec3(t.x + p.x, t.y + p.y, t.z + p.z);
        }

        double[] v = apply(basis(t.yaw, t.pitch, t.roll), p.x, p.y, p.z);

        return new Vec3(t.x + v[0], t.y + v[1], t.z + v[2]);
    }

    /** Transforms a direction from the pose's local frame into world space: {@code B * v}. */
    public static Vec3 vector(Rig t, Vec3 v)
    {
        if (t.isTranslationOnly())
        {
            return v;
        }

        double[] r = apply(basis(t.yaw, t.pitch, t.roll), v.x, v.y, v.z);

        return new Vec3(r[0], r[1], r[2]);
    }

    /**
     * The camera-convention pose of a replay entity that stands at {@code (x, y, z)} with Minecraft
     * entity angles {@code entityYaw}/{@code entityPitch} (degrees).
     *
     * <p>BBS replays store entity yaw as {@code cameraYaw - 180} (see
     * {@code ReplayFactory.fromCamera}), so the camera-convention yaw that faces the same way is
     * {@code entityYaw + 180}. Pitch is shared. Roll is always zero for entities; with
     * {@code followPitch == false} the entity's pitch is ignored so a third-person camera stays
     * level while the character looks up and down.</p>
     */
    public static Rig entityFrame(double x, double y, double z, double entityYawDeg, double entityPitchDeg, boolean followPitch)
    {
        return new Rig(x, y, z, entityYawDeg + 180D, followPitch ? entityPitchDeg : 0D, 0D);
    }

    /** Normalises an angle difference into {@code (-180, 180]}. */
    public static double wrapDegrees(double degrees)
    {
        double d = degrees % 360D;

        if (d <= -180D)
        {
            d += 360D;
        }
        else if (d > 180D)
        {
            d -= 360D;
        }

        return d;
    }

    private static double clamp(double v, double min, double max)
    {
        return v < min ? min : Math.min(v, max);
    }
}
