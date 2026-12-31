package com.movablecamera.core;

/**
 * Immutable 3D vector in double precision. World units are blocks; the coordinate system is
 * Minecraft's (X east, Y up, Z south).
 */
public final class Vec3
{
    public final double x;
    public final double y;
    public final double z;

    public Vec3(double x, double y, double z)
    {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public Vec3 add(Vec3 o)
    {
        return new Vec3(this.x + o.x, this.y + o.y, this.z + o.z);
    }

    public Vec3 sub(Vec3 o)
    {
        return new Vec3(this.x - o.x, this.y - o.y, this.z - o.z);
    }

    public Vec3 scale(double s)
    {
        return new Vec3(this.x * s, this.y * s, this.z * s);
    }

    public double length()
    {
        return Math.sqrt(this.x * this.x + this.y * this.y + this.z * this.z);
    }

    public double distance(Vec3 o)
    {
        return this.sub(o).length();
    }

    public boolean isZero()
    {
        return this.x == 0D && this.y == 0D && this.z == 0D;
    }

    public boolean approximately(Vec3 o, double eps)
    {
        return Math.abs(this.x - o.x) <= eps
            && Math.abs(this.y - o.y) <= eps
            && Math.abs(this.z - o.z) <= eps;
    }

    @Override
    public boolean equals(Object obj)
    {
        if (this == obj)
        {
            return true;
        }

        if (!(obj instanceof Vec3 other))
        {
            return false;
        }

        return Double.compare(this.x, other.x) == 0
            && Double.compare(this.y, other.y) == 0
            && Double.compare(this.z, other.z) == 0;
    }

    @Override
    public int hashCode()
    {
        int result = Double.hashCode(this.x);
        result = 31 * result + Double.hashCode(this.y);
        result = 31 * result + Double.hashCode(this.z);
        return result;
    }

    @Override
    public String toString()
    {
        return "(" + this.x + ", " + this.y + ", " + this.z + ")";
    }
}
