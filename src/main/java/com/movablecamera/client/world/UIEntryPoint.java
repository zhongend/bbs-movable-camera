package com.movablecamera.client.world;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlayPanel;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntPredicate;

import static com.movablecamera.client.world.UIWorldSwitchClip.key;
import static com.movablecamera.client.world.WorldSwitchScreen.text;

/** A private playhead. Only confirm() may edit the source cue. */
final class UIEntryPoint extends UIOverlayPanel
{
    private final CompletableFuture<FilmTimeline> loading;
    private final IntPredicate commit;
    private final UITrackpad tick;
    private final UIButton apply, info;
    private final UIElement tools;
    final Tracks tracks = new Tracks();
    private FilmTimeline film;
    private int cursor;
    private boolean closed, resolved;

    UIEntryPoint(String world, String id, CompletableFuture<FilmTimeline> loading, int start, IntPredicate commit)
    {
        super(IKey.constant(text("entry_title").getString() + "   /   " + world + "   /   " + id));
        this.loading = loading;
        this.commit = commit;
        cursor = start;
        title.w(1F, -34);
        tools = new UIElement();
        tools.relative(content).xy(6, 4).w(1F, -12).h(20);
        tick = new UITrackpad(v -> seek(v.intValue())).integer();
        tick.relative(tools).x(45).w(68).h(20);
        info = new UIButton(IKey.EMPTY, null).background(false);
        info.relative(tools).x(160).w(1F, -234).h(20);
        tools.add(button("|<", 0, () -> skip(false)), button("−", 22, () -> seek(cursor - 1)), tick,
            button("+", 115, () -> seek(cursor + 1)), button(">|", 137, () -> skip(true)), info,
            button("−", -72, () -> tracks.zoom(false)), button("+", -50, () -> tracks.zoom(true)),
            button("↔", -28, tracks::fit));
        tools.setEnabled(false);
        tools.setVisible(false);
        tracks.relative(content).xy(6, 28).w(1F, -12).h(1F, -58);
        apply = new UIButton(key("entry_confirm"), b -> confirm()).color(0x28685d, 0x388b78);
        apply.relative(content).x(1F, -6).y(1F, -25).w(86).h(20).anchorX(1F);
        apply.setEnabled(false);
        var cancel = new UIButton(key("cancel_short"), b -> close());
        cancel.relative(content).x(6).y(1F, -25).w(50).h(20);
        content.add(tools, tracks, cancel, apply);
    }

    private UIButton button(String label, int x, Runnable action)
    {
        var button = new UIButton(IKey.constant(label), b -> action.run());
        button.relative(tools).x(x < 0 ? 1F : 0F, x).w(x == -28 ? 28 : 20).h(20);
        return button;
    }

    @Override public boolean isResizable() { return false; }

    void resolve()
    {
        if (closed || resolved || !loading.isDone()) return;
        resolved = true;
        try { film = loading.join(); }
        catch (RuntimeException failure) { tracks.message = "missing_film"; return; }
        if (film.duration() == 0) { film = null; tracks.message = "empty_tracks"; return; }
        tools.setEnabled(true);
        tools.setVisible(true);
        apply.setEnabled(true);
        tick.limit(0, film.duration() - 1);
        tracks.fit();
        seek(cursor);
    }

    private void seek(int value)
    {
        cursor = Math.min(film.duration() - 1, Math.max(0, value));
        tick.setValue(cursor);
        info.label = IKey.constant(String.format(Locale.ROOT, "%.2f / %.2f s", cursor / 20D, film.duration() / 20D));
        if (cursor < tracks.left || cursor >= tracks.left + tracks.span)
            tracks.pan(cursor - tracks.span / 2);
    }

    private void skip(boolean forward)
    {
        Integer next = forward ? film.stops().higher(cursor) : film.stops().lower(cursor);
        seek(next != null ? next : forward ? film.duration() - 1 : 0);
    }

    @Override public boolean subKeyPressed(UIContext ctx)
    {
        if (ctx.isPressed(GLFW.GLFW_KEY_ESCAPE)) { close(); return true; }
        if (ctx.isPressed(GLFW.GLFW_KEY_ENTER) || ctx.isPressed(GLFW.GLFW_KEY_KP_ENTER))
        {
            if (!ctx.isFocused()) confirm();
            return true;
        }
        if (film != null && !ctx.isFocused())
        {
            if (ctx.isHeld(GLFW.GLFW_KEY_LEFT)) { seek(cursor - 1); return true; }
            if (ctx.isHeld(GLFW.GLFW_KEY_RIGHT)) { seek(cursor + 1); return true; }
            if (ctx.isPressed(GLFW.GLFW_KEY_HOME)) { seek(0); return true; }
            if (ctx.isPressed(GLFW.GLFW_KEY_END)) { seek(film.duration() - 1); return true; }
        }
        return false;
    }

    @Override public void confirm()
    {
        if (closed || film == null) return;
        if (!commit.test(cursor) && getContext() != null) getContext().notifyError(key("entry_changed"));
        close();
    }

    @Override public void onClose()
    {
        closed = true;
        loading.cancel(false);
        super.onClose();
    }

    @Override public void render(UIContext ctx)
    {
        resolve();
        if (tracks.dragging) tracks.scrub(ctx.mouseX);
        super.render(ctx);
    }

    final class Tracks extends UIElement
    {
        private static final int ROW = 20, RULER = 22;
        private int left, span, top;
        private boolean dragging;
        private String message = "scanning";

        private int origin() { return area.x + Math.min(102, area.w / 4); }
        private int width() { return Math.max(1, area.ex() - 5 - origin()); }
        private int rows() { return Math.max(1, (area.h - RULER) / ROW); }
        private int pixel(int at) { return origin() + (int) Math.round((at - left) * (double) width() / span); }
        private void pan(int at) { left = Math.max(0, Math.min(film.duration() - span, at)); }
        void fit() { left = 0; span = film.duration(); }

        void zoom(boolean in)
        {
            span = (int) Math.min(film.duration(), Math.max(5L, in ? span / 2L : span * 2L));
            pan(cursor - span / 2);
        }

        private void scrub(int mouse)
        {
            double ratio = Math.max(0, Math.min(1, (mouse - origin()) / (double) width()));
            seek(left + (int) Math.min(span - 1L, Math.round(ratio * span)));
        }

        @Override public boolean subMouseClicked(UIContext ctx)
        {
            if (film == null || !area.isInside(ctx) || ctx.mouseButton != 0 || ctx.mouseX < origin()) return false;
            dragging = true;
            scrub(ctx.mouseX);
            return true;
        }

        @Override public boolean subMouseReleased(UIContext ctx)
        {
            if (!dragging || ctx.mouseButton != 0) return false;
            dragging = false;
            scrub(ctx.mouseX);
            return true;
        }

        @Override public boolean subMouseScrolled(UIContext ctx)
        {
            if (film == null || !area.isInside(ctx) || ctx.mouseWheel == 0) return false;
            if (ctx.mouseY < area.y + RULER) zoom(ctx.mouseWheel > 0);
            else top = Math.max(0, Math.min(film.tracks().size() - rows(), top + (ctx.mouseWheel > 0 ? -1 : 1)));
            return true;
        }

        private void label(UIContext ctx, String value, int x, int y, int width, int color)
        {
            if (width >= 8)
                ctx.batcher.textShadow(ctx.batcher.getFont().limitToWidth(value, "…", width), x, y, color);
        }

        @Override public void render(UIContext ctx)
        {
            area.render(ctx.batcher, 0xff141b24);
            if (film == null)
            {
                label(ctx, text(message).getString(), area.x + 8, area.my() - 4, area.w - 16, -1);
                return;
            }
            int bottom = area.ey();
            int start = origin();
            ctx.batcher.box(area.x, area.y, area.ex(), area.y + RULER, 0xff293747);
            label(ctx, "tick", area.x + 6, area.y + 6, start - area.x - 8, 0xffaebfd1);
            long step = 1;
            while (step * width() < span * 56L) step *= 2;
            for (long at = ((left + step - 1) / step) * step; at < left + span; at += step)
            {
                int u = pixel((int) at);
                ctx.batcher.box(u, area.y, u + 1, bottom, 0x44577992);
                label(ctx, Long.toString(at), u + 3, area.y + 6, area.ex() - u - 5, 0xffbfcedc);
            }
            String hint = text("entry_hint").getString();
            top = Math.min(top, Math.max(0, film.tracks().size() - rows()));
            for (int i = top; i < Math.min(top + rows(), film.tracks().size()); i++)
            {
                int y = area.y + RULER + (i - top) * ROW;
                FilmTimeline.Track row = film.tracks().get(i);
                if ((i & 1) == 0) ctx.batcher.box(area.x, y, area.ex(), y + ROW, 0x0dffffff);
                String name = row.camera() ? text("entry_layer", row.layer()).getString() : row.actor();
                label(ctx, name, area.x + 5, y + 6, start - area.x - 9, row.camera() ? 0xffd0deef : 0xff90e0ca);
                for (var block : row.blocks())
                {
                    if (block.start() >= left + span) break;
                    if (block.end() <= left) continue;
                    int a = pixel(Math.max(left, block.start()));
                    int b = Math.max(a + 1, pixel(Math.min(left + span, block.end())));
                    Link type = Link.create(block.type());
                    var factory = row.camera() ? BBSMod.getFactoryCameraClips() : BBSMod.getFactoryActionClips();
                    var style = factory.getData(type);
                    int color = !block.enabled() ? 0x626b77 : style == null ? 0x379c88 : style.color;
                    ctx.batcher.box(a, y + 2, b, y + ROW - 1, color | 0x98000000);
                    ctx.batcher.box(a, y + 2, b, y + 4, color | 0xff000000);
                    String title = !block.title().isBlank() ? block.title()
                        : style == null ? block.type() : UIKeys.C_CLIP.get(type).get();
                    label(ctx, title, a + 4, y + 7, b - a - 7, block.enabled() ? -1 : 0xffabb1be);
                    if (ctx.mouseX >= a && ctx.mouseX < b && ctx.mouseY >= y && ctx.mouseY < y + ROW)
                        hint = block.start() + " – " + block.end() + "   " + title;
                }
            }
            if (film.tracks().size() > rows())
            {
                int height = area.h - RULER;
                int y = area.y + RULER + height * top / film.tracks().size();
                ctx.batcher.box(area.ex() - 3, y, area.ex(), Math.min(bottom, y + Math.max(3, height * rows() / film.tracks().size())), 0xff8499ae);
            }
            for (var marker : film.markers())
            {
                if (marker.tick() < left || marker.tick() >= left + span) continue;
                int u = pixel(marker.tick());
                ctx.batcher.box(u - 2, area.y + 16, u + 3, area.y + RULER, marker.color() | 0xff000000);
                if (marker.tick() == cursor || Math.abs(ctx.mouseX - u) <= 3 && ctx.mouseY < area.y + RULER)
                    hint = marker.tick() + "   " + marker.title();
            }
            int head = pixel(cursor);
            ctx.batcher.box(head - 3, area.y, head + 4, area.y + 5, 0xffffc55a);
            ctx.batcher.box(head, area.y, head + 1, bottom, 0xffffc55a);
            label(ctx, hint, area.x + 56, bottom + 10, area.w - 148, 0xffbac9d8);
        }
    }
}
