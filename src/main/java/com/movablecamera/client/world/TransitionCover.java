package com.movablecamera.client.world;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.movablecamera.clip.WorldSwitchClip;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import com.mojang.blaze3d.platform.TextureUtil;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

/** Lives outside Screen/ClientWorld. Draw only on the final client framebuffer, never the BBS export target. */
final class TransitionCover implements AutoCloseable
{
    private int texture;
    private boolean attempted;

    private void capture(MinecraftClient mc)
    {
        var fb = mc.getFramebuffer();
        int width = fb.textureWidth, height = fb.textureHeight;
        if (width < 1 || height < 1 || (long) width * height > 33554432L) return;
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try
        {
            texture = TextureUtil.generateTextureId();
            TextureUtil.prepareImage(texture, width, height);
            GlStateManager._bindTexture(texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            // Scene alpha is not necessarily opaque, particularly with shader packs.
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, org.lwjgl.opengl.GL33.GL_TEXTURE_SWIZZLE_A, GL11.GL_ONE);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
            if (GL11.glGetError() != GL11.GL_NO_ERROR) close();
        }
        catch (RuntimeException failure)
        {
            close();
            WorldSwitcher.LOG.warn("Freeze capture failed, falling back to black", failure);
        }
        finally { GlStateManager._bindTexture(bound); }
    }

    boolean captured() { return texture != 0; }
    void fallback() { attempted = true; }

    void draw(MinecraftClient mc, int effect, float alpha, boolean atEnd)
    {
        if (alpha <= 0 && !atEnd) return;
        mc.getFramebuffer().beginWrite(true);
        boolean freeze = effect == WorldSwitchClip.FREEZE;
        if ((freeze || atEnd && alpha < 1) && !attempted)
        {
            attempted = true;
            capture(mc);
        }
        // BBS removes the world camera at the film end. Keep the last shot under a
        // longer fade instead of revealing the player's view before it is opaque.
        if (atEnd && !freeze && alpha < 1)
        {
            if (texture == 0) alpha = 1;
            else drawLayer(true, false, 1);
        }
        if (alpha > 0) drawLayer(freeze && texture != 0, effect == WorldSwitchClip.WHITE, alpha);
    }

    private void drawLayer(boolean textured, boolean white, float alpha)
    {
        var stack = RenderSystem.getModelViewStack();
        var projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        var shader = RenderSystem.getShader();
        float[] color = RenderSystem.getShaderColor().clone();
        int old = RenderSystem.getShaderTexture(0);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        stack.push();
        try
        {
            stack.loadIdentity();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(new Matrix4f(), sorting);
            RenderSystem.disableDepthTest();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            if (alpha >= 1) RenderSystem.disableBlend();
            else
            {
                RenderSystem.enableBlend();
                GL14.glBlendColor(0, 0, 0, alpha);
                RenderSystem.blendFuncSeparate(GL14.GL_CONSTANT_ALPHA, GL14.GL_ONE_MINUS_CONSTANT_ALPHA,
                    GL11.GL_ONE, GL11.GL_ZERO);
            }

            var buf = Tessellator.getInstance().getBuffer();
            if (textured)
            {
                RenderSystem.setShader(GameRenderer::getPositionTexProgram);
                RenderSystem.setShaderTexture(0, texture);
                buf.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE);
                buf.vertex(-1, -1, 0).texture(0, 0).next();
                buf.vertex(1, -1, 0).texture(1, 0).next();
                buf.vertex(1, 1, 0).texture(1, 1).next();
                buf.vertex(-1, 1, 0).texture(0, 1).next();
            }
            else
            {
                int v = white ? 255 : 0;
                RenderSystem.setShader(GameRenderer::getPositionColorProgram);
                buf.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
                buf.vertex(-1, -1, 0).color(v, v, v, 255).next();
                buf.vertex(1, -1, 0).color(v, v, v, 255).next();
                buf.vertex(1, 1, 0).color(v, v, v, 255).next();
                buf.vertex(-1, 1, 0).color(v, v, v, 255).next();
            }
            BufferRenderer.drawWithGlobalProgram(buf.end());
        }
        finally
        {
            RenderSystem.setShaderTexture(0, old);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            GL14.glBlendColor(0, 0, 0, 0);
            RenderSystem.defaultBlendFunc();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (depth) RenderSystem.enableDepthTest();
            RenderSystem.setProjectionMatrix(projection, sorting);
            stack.pop();
            RenderSystem.applyModelViewMatrix();
        }
    }

    @Override public void close()
    {
        if (texture != 0) TextureUtil.releaseTextureId(texture);
        texture = 0;
    }
}
