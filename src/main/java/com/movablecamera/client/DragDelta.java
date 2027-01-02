package com.movablecamera.client;

/** A drag is relative to the press, not the previous frame. Change sensitivity around the
 * last displayed value so that pressing Shift or exiting snap never undoes earlier motion. */
final class DragDelta
{
    private double origin, baseline, last, displayed;
    private boolean fine, snapping;

    double sample(double raw, boolean precision, boolean snap, double step)
    {
        if (!Double.isFinite(raw)) return this.displayed;
        if (this.fine != precision || this.snapping && !snap)
        {
            this.origin = this.last;
            this.baseline = this.displayed;
        }
        this.fine = precision;
        this.snapping = snap;
        this.last = raw;
        double scale = precision ? 0.1D : 1D;
        double result = this.baseline + (raw - this.origin) * scale;
        if (snap)
        {
            double grid = step * scale;
            result = Math.copySign(Math.floor(Math.abs(result) / grid + 0.5D + 1E-12D) * grid, result);
        }
        this.displayed = Math.abs(result) < 1E-10D ? 0D : result;
        return this.displayed;
    }
}
