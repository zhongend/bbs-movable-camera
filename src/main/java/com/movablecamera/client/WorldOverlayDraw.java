package com.movablecamera.client;

import com.movablecamera.core.OverlayMath;
import com.mojang.blaze3d.systems.RenderSystem;
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.graphics.Draw;
import mchorse.bbs_mod.ui.utils.Area;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import org.joml.Vector2d;
import org.joml.Vector4f;

/**
 * Camera-relative 3D overlay primitives for the film preview world pass, plus a world-to-screen
 * projection helper for the GUI pass. The drawing technique (camera-facing ribbons, pixel-scaled
 * boxes, depth test off) mirrors BBS's own motion path renderer ({@code MotionPath}).
 */
public final class WorldOverlayDraw
{
    private WorldOverlayDraw()
    {}

    /**
     * Screen projection of a world point using the preview camera's matrices: clip = projection *
     * view * (world - cameraPos), then NDC to the preview viewport rectangle.
     */
    public static boolean project(double wx, double wy, double wz, Camera cam, Area viewport, Vector2d out)
    {
        if (cam == null || viewport == null || viewport.w <= 0 || viewport.h <= 0)
        {
            return false;
        }

        Vector4f v = new Vector4f(
            (float) (wx - cam.position.x),
            (float) (wy - cam.position.y),
            (float) (wz - cam.position.z),
            1F
        );

        new Matrix4f(cam.projection).mul(cam.view).transform(v);

        if (v.w <= 1E-4F)
        {
            return false;
        }

        float nx = v.x / v.w;
        float ny = v.y / v.w;

        out.x = viewport.x + (nx * 0.5F + 0.5F) * viewport.w;
        out.y = viewport.y + (0.5F - ny * 0.5F) * viewport.h;

        return true;
    }

    /** A batched set of camera-relative lines and pixel-sized boxes drawn in the 3D world pass. */
    public static final class Batch
    {
        private final BufferBuilder builder = Tessellator.getInstance().getBuffer();
        private final MatrixStack stack;
        private final double camX;
        private final double camY;
        private final double camZ;
        private final float viewHeight;
        private final float projM11;
        private final Matrix4f view;
        private boolean open;

        public Batch(WorldRenderContext context, Area viewport, float projM11)
        {
            this.stack = context.matrixStack();
            this.camX = context.camera().getPos().x;
            this.camY = context.camera().getPos().y;
            this.camZ = context.camera().getPos().z;
            this.viewHeight = viewport == null || viewport.h <= 0 ? 480F : viewport.h;
            this.projM11 = projM11 > 0F ? projM11 : 1.732F;
            this.view = this.stack.peek().getPositionMatrix();
        }

        private float pixelsToWorld(double depth)
        {
            double d = Math.max(depth, 0.05D);

            return (float) (2D * d / (this.viewHeight * Math.max(this.projM11, 0.01F)));
        }

        /** View-space depth (distance along the view axis) of a camera-relative point. */
        private double depthOf(double rx, double ry, double rz)
        {
            return OverlayMath.viewDepth(this.view.m02(), this.view.m12(), this.view.m22(), rx, ry, rz);
        }

        private void begin()
        {
            if (this.open)
            {
                return;
            }

            this.open = true;
            RenderSystem.setShader(GameRenderer::getPositionColorProgram);
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();
            this.builder.begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
        }

        /** Thick camera-facing line segment between two world points, width in screen pixels. */
        public void line(org.joml.Vector3d a, org.joml.Vector3d b, float pixels, float r, float g, float bl, float alpha)
        {
            this.line(a.x, a.y, a.z, b.x, b.y, b.z, pixels, r, g, bl, alpha);
        }

        /** Small axis-aligned box (screen-pixel sized) at a world point. */
        public void box(org.joml.Vector3d point, float pixels, float r, float g, float b, float a)
        {
            this.box(point.x, point.y, point.z, pixels, r, g, b, a);
        }

        /** Thick camera-facing line segment between two world points, width in screen pixels. */
        public void line(double ax, double ay, double az, double bx, double by, double bz, float pixels, float r, float g, float b, float a)
        {
            this.begin();

            double x1 = ax - this.camX;
            double y1 = ay - this.camY;
            double z1 = az - this.camZ;
            double x2 = bx - this.camX;
            double y2 = by - this.camY;
            double z2 = bz - this.camZ;

            double dx = x2 - x1;
            double dy = y2 - y1;
            double dz = z2 - z1;

            double mx = (x1 + x2) * 0.5D;
            double my = (y1 + y2) * 0.5D;
            double mz = (z1 + z2) * 0.5D;

            double sx = dy * mz - dz * my;
            double sy = dz * mx - dx * mz;
            double sz = dx * my - dy * mx;
            double length = Math.sqrt(sx * sx + sy * sy + sz * sz);

            if (length < 1.0E-6D)
            {
                return;
            }

            double depth = this.depthOf(mx, my, mz);

            if (depth < 0.05D)
            {
                return;
            }

            double half = (pixels * 0.5D) * this.pixelsToWorld(depth) / length;

            sx *= half;
            sy *= half;
            sz *= half;

            float ax1 = (float) (x1 + sx), ay1 = (float) (y1 + sy), az1 = (float) (z1 + sz);
            float ax2 = (float) (x1 - sx), ay2 = (float) (y1 - sy), az2 = (float) (z1 - sz);
            float bx1 = (float) (x2 + sx), by1 = (float) (y2 + sy), bz1 = (float) (z2 + sz);
            float bx2 = (float) (x2 - sx), by2 = (float) (y2 - sy), bz2 = (float) (z2 - sz);
            Matrix4f matrix = this.stack.peek().getPositionMatrix();

            this.builder.vertex(matrix, ax1, ay1, az1).color(r, g, b, a).next();
            this.builder.vertex(matrix, ax2, ay2, az2).color(r, g, b, a).next();
            this.builder.vertex(matrix, bx2, by2, bz2).color(r, g, b, a).next();

            this.builder.vertex(matrix, ax1, ay1, az1).color(r, g, b, a).next();
            this.builder.vertex(matrix, bx2, by2, bz2).color(r, g, b, a).next();
            this.builder.vertex(matrix, bx1, by1, bz1).color(r, g, b, a).next();
        }

        /** Small axis-aligned box (screen-pixel sized) at a world point — markers / arrow heads. */
        public void box(double wx, double wy, double wz, float pixels, float r, float g, float b, float a)
        {
            this.begin();

            double x = wx - this.camX;
            double y = wy - this.camY;
            double z = wz - this.camZ;
            double depth = this.depthOf(x, y, z);

            if (depth < 0.05D)
            {
                return;
            }

            float half = (pixels * 0.5F) * this.pixelsToWorld(depth);

            if (half <= 0F)
            {
                return;
            }

            Draw.fillBox(this.builder, this.stack, (float) x - half, (float) y - half, (float) z - half, (float) x + half, (float) y + half, (float) z + half, r, g, b, a);
        }

        public void finish()
        {
            if (!this.open)
            {
                return;
            }

            this.open = false;
            BufferRenderer.drawWithGlobalProgram(this.builder.end());
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
        }
    }
}
