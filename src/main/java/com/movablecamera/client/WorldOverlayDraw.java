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
import org.joml.Vector3d;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

/**
 * Camera-relative 3D overlay primitives for the film preview world pass, plus world-to-screen
 * projection helpers for the GUI pass. The drawing technique (camera-facing ribbons, pixel-scaled
 * boxes, depth test off) mirrors BBS's own motion path renderer ({@code MotionPath}).
 *
 * <p>Projection scale and pixel size math is shared with the hit testers through
 * {@link OverlayMath#worldPerPixel(double, double, double, boolean)}, handling both perspective
 * and orthographic projections, invalid matrices, zero sized viewports and points behind the
 * camera.</p>
 */
public final class WorldOverlayDraw
{
    private WorldOverlayDraw()
    {}

    /** Whether a preview camera currently uses an orthographic projection. */
    public static boolean isOrthographic(Camera cam)
    {
        if (cam == null || cam.projection == null)
        {
            return false;
        }

        return OverlayMath.isOrthographic(cam.projection.m23(), cam.projection.m33());
    }

    /** View-space depth of a world point along the camera's forward axis. */
    public static double viewDepth(Camera cam, double wx, double wy, double wz)
    {
        if (cam == null || cam.view == null)
        {
            return -1D;
        }

        double rx = wx - cam.position.x;
        double ry = wy - cam.position.y;
        double rz = wz - cam.position.z;

        return OverlayMath.viewDepth(cam.view.m02(), cam.view.m12(), cam.view.m22(), rx, ry, rz);
    }

    /**
     * World units per screen pixel at a world point using the camera's actual projection. Returns
     * -1 when the point cannot be sized (invalid matrix/viewport, or behind a perspective camera).
     */
    public static double worldPerPixelAt(Camera cam, double wx, double wy, double wz, Area viewport)
    {
        if (cam == null || viewport == null || viewport.w <= 0 || viewport.h <= 0 || cam.projection == null || cam.view == null)
        {
            return -1D;
        }

        boolean ortho = isOrthographic(cam);
        double depth = viewDepth(cam, wx, wy, wz);

        return OverlayMath.worldPerPixel(depth, viewport.h, cam.projection.m11(), ortho);
    }

    public static double worldPerPixelAt(Camera cam, Vector3d point, Area viewport)
    {
        return point == null ? -1D : worldPerPixelAt(cam, point.x, point.y, point.z, viewport);
    }

    public static double worldPerPixelAt(Camera cam, com.movablecamera.core.Vec3 point, Area viewport)
    {
        return point == null ? -1D : worldPerPixelAt(cam, point.x, point.y, point.z, viewport);
    }

    /**
     * Screen projection of a world point using the preview camera's matrices: clip = projection *
     * view * (world - cameraPos), then NDC to the preview viewport rectangle.
     */
    public static boolean project(double wx, double wy, double wz, Camera cam, Area viewport, Vector2d out)
    {
        if (cam == null || viewport == null || viewport.w <= 0 || viewport.h <= 0 || cam.projection == null || cam.view == null || out == null)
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

        if (!OverlayMath.clipSpaceVisible(v.x, v.y, v.z, v.w, isOrthographic(cam)))
        {
            return false;
        }

        float nx = v.x / v.w;
        float ny = v.y / v.w;

        if (!Float.isFinite(nx) || !Float.isFinite(ny))
        {
            return false;
        }

        out.x = viewport.x + (nx * 0.5F + 0.5F) * viewport.w;
        out.y = viewport.y + (0.5F - ny * 0.5F) * viewport.h;

        return Double.isFinite(out.x) && Double.isFinite(out.y);
    }

    public static boolean project(Vector3d point, Camera cam, Area viewport, Vector2d out)
    {
        return point != null && project(point.x, point.y, point.z, cam, viewport, out);
    }

    /**
     * Reusable projection helper: builds {@code projection * view} once and reuses scratch buffers,
     * so per-frame loops (Gizmo rings, trajectories, hit tests) do not allocate a new matrix or
     * vectors for every projected point.
     */
    public static final class Projector
    {
        private final Matrix4f pv;
        private final Area viewport;
        private final Camera cam;
        private final Vector4f scratch = new Vector4f();
        private final boolean valid;
        private final boolean ortho;

        public Projector(Camera cam, Area viewport)
        {
            this.cam = cam;
            this.viewport = viewport;
            this.valid = cam != null && viewport != null && viewport.w > 0 && viewport.h > 0
                && cam.projection != null && cam.view != null;
            this.ortho = cam != null && isOrthographic(cam);

            if (this.valid)
            {
                this.pv = new Matrix4f(cam.projection).mul(cam.view);
            }
            else
            {
                this.pv = new Matrix4f();
            }
        }

        public boolean project(double wx, double wy, double wz, Vector2d out)
        {
            if (!this.valid || out == null || this.cam == null)
            {
                return false;
            }

            this.scratch.set((float) (wx - this.cam.position.x), (float) (wy - this.cam.position.y), (float) (wz - this.cam.position.z), 1F);
            this.pv.transform(this.scratch);

            if (!OverlayMath.clipSpaceVisible(this.scratch.x, this.scratch.y, this.scratch.z, this.scratch.w, this.ortho))
            {
                return false;
            }

            float nx = this.scratch.x / this.scratch.w;
            float ny = this.scratch.y / this.scratch.w;

            if (!Float.isFinite(nx) || !Float.isFinite(ny))
            {
                return false;
            }

            out.x = this.viewport.x + (nx * 0.5F + 0.5F) * this.viewport.w;
            out.y = this.viewport.y + (0.5F - ny * 0.5F) * this.viewport.h;

            return Double.isFinite(out.x) && Double.isFinite(out.y);
        }

        public boolean project(Camera ignored, double wx, double wy, double wz, Vector2d out)
        {
            return this.project(wx, wy, wz, out);
        }
    }

    /** A batched set of camera-relative lines, pixel-sized boxes and cones drawn in the world pass. */
    public static final class Batch
    {
        private final BufferBuilder builder = Tessellator.getInstance().getBuffer();
        private final MatrixStack stack;
        private final double camX;
        private final double camY;
        private final double camZ;
        private final double viewHeight;
        private final double projM11;
        private final boolean ortho;
        private final Matrix4f view;
        private final Matrix4f proj;
        private boolean open;

        /* Render state snapshot taken once per batch begin (never per line for performance). */
        private boolean stateSaved;
        private boolean savedBlend;
        private boolean savedDepthTest;
        private boolean savedCull;
        private boolean savedDepthMask;
        private int savedBlendSrcRgb;
        private int savedBlendDstRgb;
        private int savedBlendSrcAlpha;
        private int savedBlendDstAlpha;
        private int savedDepthFunc;
        private net.minecraft.client.gl.ShaderProgram savedShader;

        public Batch(WorldRenderContext context, Area viewport, float projM11)
        {
            this(context, viewport, projM11, false);
        }

        public Batch(WorldRenderContext context, Area viewport, Camera camera)
        {
            this(context, viewport,
                camera == null || camera.projection == null ? 1.732F : camera.projection.m11(),
                camera != null && WorldOverlayDraw.isOrthographic(camera));
        }

        private Batch(WorldRenderContext context, Area viewport, float projM11, boolean ortho)
        {
            this.stack = context.matrixStack();
            this.camX = context.camera().getPos().x;
            this.camY = context.camera().getPos().y;
            this.camZ = context.camera().getPos().z;
            this.viewHeight = viewport == null || viewport.h <= 0 ? 480D : viewport.h;
            this.projM11 = projM11 > 0F && Float.isFinite(projM11) ? projM11 : 1.732D;
            this.ortho = ortho;
            this.view = new Matrix4f(this.stack.peek().getPositionMatrix());
            this.proj = RenderSystem.getProjectionMatrix() != null ? new Matrix4f(RenderSystem.getProjectionMatrix()) : new Matrix4f();
        }

        public boolean isOrthographic()
        {
            return this.ortho;
        }

        private double pixelsToWorld(double depth)
        {
            double value = OverlayMath.worldPerPixel(depth, this.viewHeight, this.projM11, this.ortho);

            return value > 0D ? value : 0D;
        }

        /** View-space depth (distance along the view axis) of a camera-relative point. */
        private double depthOf(double rx, double ry, double rz)
        {
            return OverlayMath.viewDepth(this.view.m02(), this.view.m12(), this.view.m22(), rx, ry, rz);
        }

        private boolean pointVisible(double rx, double ry, double rz)
        {
            return OverlayMath.viewPointClipVisible(
                this.view.m02(), this.view.m12(), this.view.m22(), rx, ry, rz,
                this.proj.m22(), this.proj.m32(), this.proj.m23(), this.proj.m33(), this.ortho);
        }

        private void saveState()
        {
            this.savedBlend = GL11.glIsEnabled(GL11.GL_BLEND);
            this.savedDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
            this.savedCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
            this.savedDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
            this.savedBlendSrcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
            this.savedBlendDstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
            this.savedBlendSrcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
            this.savedBlendDstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
            this.savedDepthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
            this.savedShader = RenderSystem.getShader();
            this.stateSaved = true;
        }

        private void restoreState()
        {
            if (!this.stateSaved)
            {
                return;
            }

            try
            {
                if (this.savedBlend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
                if (this.savedDepthTest) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
                if (this.savedCull) RenderSystem.enableCull(); else RenderSystem.disableCull();
                RenderSystem.depthMask(this.savedDepthMask);
                GL14.glBlendFuncSeparate(this.savedBlendSrcRgb, this.savedBlendDstRgb, this.savedBlendSrcAlpha, this.savedBlendDstAlpha);
                RenderSystem.depthFunc(this.savedDepthFunc);

                final net.minecraft.client.gl.ShaderProgram shaderToRestore = this.savedShader;

                if (shaderToRestore != null)
                {
                    RenderSystem.setShader(() -> shaderToRestore);
                }
            }
            finally
            {
                this.stateSaved = false;
            }
        }

        private void begin()
        {
            if (this.open)
            {
                return;
            }

            this.saveState();

            try
            {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableDepthTest();
                RenderSystem.disableCull();
                RenderSystem.depthMask(false);
                RenderSystem.setShader(GameRenderer::getPositionColorProgram);
                this.builder.begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
                this.open = true;
            }
            catch (RuntimeException e)
            {
                this.open = false;
                this.restoreState();
                throw e;
            }
        }

        /** Thick camera-facing line segment between two world points, width in screen pixels. */
        public void line(Vector3d a, Vector3d b, float pixels, float r, float g, float bl, float alpha)
        {
            this.line(a.x, a.y, a.z, b.x, b.y, b.z, pixels, r, g, bl, alpha);
        }

        /** Small axis-aligned box (screen-pixel sized) at a world point. */
        public void box(Vector3d point, float pixels, float r, float g, float b, float a)
        {
            this.box(point.x, point.y, point.z, pixels, r, g, b, a);
        }

        /** Thick camera-facing line segment between two world points, width in screen pixels. */
        public void line(double ax, double ay, double az, double bx, double by, double bz, float pixels, float r, float g, float b, float a)
        {
            if (!(pixels > 0F))
            {
                return;
            }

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

            if (!this.pointVisible(mx, my, mz))
            {
                return;
            }

            com.movablecamera.core.Vec3 side = OverlayMath.ribbonSideVector(dx, dy, dz, mx, my, mz,
                this.view.m02(), this.view.m12(), this.view.m22(), this.ortho);
            double sx = side.x, sy = side.y, sz = side.z;
            double length = Math.sqrt(sx * sx + sy * sy + sz * sz);

            if (length < 1.0E-6D)
            {
                return;
            }

            double depth = this.depthOf(mx, my, mz);

            double half = (pixels * 0.5D) * this.pixelsToWorld(depth) / length;

            if (!(half > 0D) || !Double.isFinite(half))
            {
                return;
            }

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

        /** Small axis-aligned box (screen-pixel sized) at a world point — markers. */
        public void box(double wx, double wy, double wz, float pixels, float r, float g, float b, float a)
        {
            if (!(pixels > 0F))
            {
                return;
            }

            this.begin();

            double x = wx - this.camX;
            double y = wy - this.camY;
            double z = wz - this.camZ;

            if (!this.pointVisible(x, y, z))
            {
                return;
            }

            double depth = this.depthOf(x, y, z);
            float half = (float) ((pixels * 0.5F) * this.pixelsToWorld(depth));

            if (!(half > 0F) || !Float.isFinite(half))
            {
                return;
            }

            Draw.fillBox(this.builder, this.stack, (float) x - half, (float) y - half, (float) z - half, (float) x + half, (float) y + half, (float) z + half, r, g, b, a);
        }

        /**
         * Solid cone from {@code apex} to a circular base at {@code baseCenter}, oriented along the
         * axis apex -> base. Used for Gizmo arrow heads. Radius is in world units (callers pass the
         * pixel radius converted with the same world-per-pixel size used for drawing).
         */
        public void cone(double apexX, double apexY, double apexZ, double baseX, double baseY, double baseZ, double radius, int segments, float r, float g, float b, float a)
        {
            if (!(radius > 0D) || segments < 3)
            {
                return;
            }

            this.begin();

            double ax = apexX - this.camX, ay = apexY - this.camY, az = apexZ - this.camZ;
            double bx = baseX - this.camX, by = baseY - this.camY, bz = baseZ - this.camZ;
            double dx = bx - ax, dy = by - ay, dz = bz - az;
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);

            if (len < 1E-6D)
            {
                return;
            }

            dx /= len;
            dy /= len;
            dz /= len;

            if (!this.pointVisible(bx, by, bz))
            {
                return;
            }

            double hx = Math.abs(dy) < 0.9D ? 0D : 1D;
            double hy = Math.abs(dy) < 0.9D ? 1D : 0D;
            double hz = 0D;
            double ux = dy * hz - dz * hy;
            double uy = dz * hx - dx * hz;
            double uz = dx * hy - dy * hx;
            double ulen = Math.sqrt(ux * ux + uy * uy + uz * uz);

            if (ulen < 1E-6D)
            {
                return;
            }

            ux /= ulen;
            uy /= ulen;
            uz /= ulen;
            double vx = dy * uz - dz * uy;
            double vy = dz * ux - dx * uz;
            double vz = dx * uy - dy * ux;
            Matrix4f matrix = this.stack.peek().getPositionMatrix();

            for (int i = 0; i < segments; i++)
            {
                double a0 = Math.PI * 2D * i / segments;
                double a1 = Math.PI * 2D * (i + 1) / segments;
                double c0 = Math.cos(a0) * radius, s0 = Math.sin(a0) * radius;
                double c1 = Math.cos(a1) * radius, s1 = Math.sin(a1) * radius;
                float x0 = (float) (bx + ux * c0 + vx * s0);
                float y0 = (float) (by + uy * c0 + vy * s0);
                float z0 = (float) (bz + uz * c0 + vz * s0);
                float x1 = (float) (bx + ux * c1 + vx * s1);
                float y1 = (float) (by + uy * c1 + vy * s1);
                float z1 = (float) (bz + uz * c1 + vz * s1);
                float xa = (float) ax, ya = (float) ay, za = (float) az;

                this.builder.vertex(matrix, xa, ya, za).color(r, g, b, a).next();
                this.builder.vertex(matrix, x0, y0, z0).color(r, g, b, a).next();
                this.builder.vertex(matrix, x1, y1, z1).color(r, g, b, a).next();
            }
        }

        /** Flat camera-facing disc at a world point (screen-constant radius via world radius). */
        public void disc(Vector3d center, double radiusWorld, int segments, float r, float g, float b, float a)
        {
            this.disc(center.x, center.y, center.z, radiusWorld, segments, r, g, b, a);
        }

        public void disc(com.movablecamera.core.Vec3 center, double radiusWorld, int segments, float r, float g, float b, float a)
        {
            if (center != null)
            {
                this.disc(center.x, center.y, center.z, radiusWorld, segments, r, g, b, a);
            }
        }

        public void disc(double wx, double wy, double wz, double radiusWorld, int segments, float r, float g, float b, float a)
        {
            if (!(radiusWorld > 0D) || segments < 3)
            {
                return;
            }

            this.begin();

            double cx = wx - this.camX, cy = wy - this.camY, cz = wz - this.camZ;
            if (!this.pointVisible(cx, cy, cz))
            {
                return;
            }

            double rx = this.view.m00(), ry = this.view.m10(), rz = this.view.m20();
            double ux = this.view.m01(), uy = this.view.m11(), uz = this.view.m21();
            Matrix4f matrix = this.stack.peek().getPositionMatrix();
            float fcx = (float) cx, fcy = (float) cy, fcz = (float) cz;

            for (int i = 0; i < segments; i++)
            {
                double a0 = Math.PI * 2D * i / segments;
                double a1 = Math.PI * 2D * (i + 1) / segments;
                double c0 = Math.cos(a0) * radiusWorld, s0 = Math.sin(a0) * radiusWorld;
                double c1 = Math.cos(a1) * radiusWorld, s1 = Math.sin(a1) * radiusWorld;
                float x0 = (float) (cx + rx * c0 + ux * s0);
                float y0 = (float) (cy + ry * c0 + uy * s0);
                float z0 = (float) (cz + rz * c0 + uz * s0);
                float x1 = (float) (cx + rx * c1 + ux * s1);
                float y1 = (float) (cy + ry * c1 + uy * s1);
                float z1 = (float) (cz + rz * c1 + uz * s1);

                this.builder.vertex(matrix, fcx, fcy, fcz).color(r, g, b, a).next();
                this.builder.vertex(matrix, x0, y0, z0).color(r, g, b, a).next();
                this.builder.vertex(matrix, x1, y1, z1).color(r, g, b, a).next();
            }
        }

        /** Translucent quad (used for the yellow ground-plane handle fill). */
        public void quad(double ax, double ay, double az, double bx, double by, double bz,
                         double cx, double cy, double cz, double dx, double dy, double dz,
                         float r, float g, float b, float a)
        {
            float x0 = (float) (ax - this.camX), y0 = (float) (ay - this.camY), z0 = (float) (az - this.camZ);
            float x1 = (float) (bx - this.camX), y1 = (float) (by - this.camY), z1 = (float) (bz - this.camZ);
            float x2 = (float) (cx - this.camX), y2 = (float) (cy - this.camY), z2 = (float) (cz - this.camZ);
            float x3 = (float) (dx - this.camX), y3 = (float) (dy - this.camY), z3 = (float) (dz - this.camZ);

            if (!this.pointVisible(x0, y0, z0) && !this.pointVisible(x2, y2, z2))
            {
                return;
            }

            this.begin();

            Matrix4f matrix = this.stack.peek().getPositionMatrix();

            this.builder.vertex(matrix, x0, y0, z0).color(r, g, b, a).next();
            this.builder.vertex(matrix, x1, y1, z1).color(r, g, b, a).next();
            this.builder.vertex(matrix, x2, y2, z2).color(r, g, b, a).next();
            this.builder.vertex(matrix, x0, y0, z0).color(r, g, b, a).next();
            this.builder.vertex(matrix, x2, y2, z2).color(r, g, b, a).next();
            this.builder.vertex(matrix, x3, y3, z3).color(r, g, b, a).next();
        }

        public void finish()
        {
            if (!this.open)
            {
                return;
            }

            this.open = false;

            try
            {
                BufferRenderer.drawWithGlobalProgram(this.builder.end());
            }
            finally
            {
                /* Always restore exact pre-batch render state (shader, blend/func, depth test/mask/func, cull),
                 * even when drawing throws, so subsequent BBS passes see unchanged GL state. */
                this.restoreState();
            }
        }
    }
}
