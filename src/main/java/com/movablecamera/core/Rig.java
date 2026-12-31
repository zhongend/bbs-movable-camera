package com.movablecamera.core;

/**
 * A rigid pose in the same convention BBS uses for {@code Position}:
 * a world position (x, y, z) plus camera rotation angles in degrees
 * (yaw around +Y, pitch around +X, roll around +Z, positive pitch looks down).
 *
 * <p>The world orientation basis of a camera with these angles is
 * {@code B = Ry(-yaw) * Rx(-pitch) * Rz(-roll)}: it maps camera-local vectors to world vectors.
 * Its transpose is the view rotation {@code R = Rz(roll) * Rx(pitch) * Ry(yaw)}, which is exactly
 * what {@code Camera.updateView()} builds from {@code Position.apply(camera)}. Keeping the two
 * definitions identical is what makes an anchored layer a drop-in for the stock keyframe clip.</p>
 *
 * <p>Immutable. All arithmetic lives in {@link RigMath}.</p>
 */
public final class Rig
{
    public static final Rig ZERO = new Rig(0D, 0D, 0D, 0D, 0D, 0D);

    public final double x;
    public final double y;
    public final double z;
    public final double yaw;
    public final double pitch;
    public final double roll;

    public Rig(double x, double y, double z, double yaw, double pitch, double roll)
    {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.roll = roll;
    }

    public static Rig position(double x, double y, double z)
    {
        return new Rig(x, y, z, 0D, 0D, 0D);
    }

    public Rig withPosition(double x, double y, double z)
    {
        return new Rig(x, y, z, this.yaw, this.pitch, this.roll);
    }

    public Rig withRotation(double yaw, double pitch, double roll)
    {
        return new Rig(this.x, this.y, this.z, yaw, pitch, roll);
    }

    public Rig translate(double dx, double dy, double dz)
    {
        return new Rig(this.x + dx, this.y + dy, this.z + dz, this.yaw, this.pitch, this.roll);
    }

    public Vec3 position()
    {
        return new Vec3(this.x, this.y, this.z);
    }

    /** True when this pose does nothing at all. */
    public boolean isIdentity()
    {
        return this.x == 0D && this.y == 0D && this.z == 0D
            && this.yaw == 0D && this.pitch == 0D && this.roll == 0D;
    }

    /**
     * True when the rotation part is exactly zero. Such a pose is a pure translation:
     * composing with it is exact for every interpolation curve and every angle value.
     */
    public boolean isTranslationOnly()
    {
        return this.yaw == 0D && this.pitch == 0D && this.roll == 0D;
    }

    /** Bit-exact equality. Use {@link #approximately(Rig, double)} for computed poses. */
    public boolean exactly(Rig o)
    {
        return Double.compare(this.x, o.x) == 0
            && Double.compare(this.y, o.y) == 0
            && Double.compare(this.z, o.z) == 0
            && Double.compare(this.yaw, o.yaw) == 0
            && Double.compare(this.pitch, o.pitch) == 0
            && Double.compare(this.roll, o.roll) == 0;
    }

    public boolean approximately(Rig o, double eps)
    {
        return Math.abs(this.x - o.x) <= eps
            && Math.abs(this.y - o.y) <= eps
            && Math.abs(this.z - o.z) <= eps
            && Math.abs(RigMath.wrapDegrees(this.yaw - o.yaw)) <= eps
            && Math.abs(this.pitch - o.pitch) <= eps
            && Math.abs(this.roll - o.roll) <= eps;
    }

    @Override
    public String toString()
    {
        return "Rig[pos=(" + this.x + ", " + this.y + ", " + this.z + "), rot=(" + this.yaw + ", " + this.pitch + ", " + this.roll + ")]";
    }
}
