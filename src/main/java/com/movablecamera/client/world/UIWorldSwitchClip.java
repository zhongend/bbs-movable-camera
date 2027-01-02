package com.movablecamera.client.world;

import com.movablecamera.clip.WorldSwitchClip;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.UIClipsPanel;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.input.list.UIStringList;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIListOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIConfirmOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.utils.UI;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.world.WorldIcon;
import net.minecraft.util.Util;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static com.movablecamera.client.world.WorldSwitchScreen.text;

public final class UIWorldSwitchClip extends UIClip<WorldSwitchClip>
{
    private final UIButton world, film, jump, pick;
    private String scanned;
    private CompletableFuture<List<String>> scan;
    private List<String> names = List.of();
    private String issue;
    static IKey key(String id) { return IKey.constant(text(id).getString()); }

    public static List<UIElement> settings()
    {
        var owner = WorldSwitcher.current();
        List<UIElement> rows = new ArrayList<>();
        if (owner == null) return rows;
        for (var option : WorldOption.values())
        {
            UIButton button = new UIButton(IKey.constant(owner.optionLabel(option).getString()), b ->
            {
                try
                {
                    owner.cycle(option);
                    b.label = IKey.constant(owner.optionLabel(option).getString());
                }
                catch (IOException ex) { b.getContext().notifyError(key("preferences")); }
            });
            rows.add(button);
        }
        for (boolean preload : new boolean[]{true, false})
        {
            var config = owner.selections;
            rows.add(new UIButton(key(preload ? (config.automatic() ? "automatic_on" : "automatic_off")
                : (config.autoVoxy() ? "voxy_auto" : "voxy_manual")), b ->
            {
                try
                {
                    if (preload) config.setAutomatic(!config.automatic());
                    else config.setAutoVoxy(!config.autoVoxy());
                    b.label = key(preload ? (config.automatic() ? "automatic_on" : "automatic_off")
                        : (config.autoVoxy() ? "voxy_auto" : "voxy_manual"));
                }
                catch (IOException ex) { b.getContext().notifyError(key("preferences")); }
            }));
        }
        return rows;
    }

    @Override protected void addEnvelopes() {} // Cues act at the leading edge, without camera blending.

    public UIWorldSwitchClip(WorldSwitchClip clip, IUIClipsDelegate editor)
    {
        super(clip, editor);
        world = new UIButton(key("choose_world"), b -> chooseWorld());
        film = new UIButton(key("choose_film"), b -> chooseFilm());
        pick = new UIButton(key("pick_start"), b -> chooseStart()).color(0x315978, 0x41779e);
        jump = new UIButton(key("edit_target"), b ->
        {
            if (editor instanceof UIClipsPanel panel)
                FilmTransitionCoordinator.jump(panel.filmPanel, clip);
        });
        jump.color(0x316e62, 0x428d7c);
        UICirculate effect = new UICirculate(b -> editor.editMultiple(clip.effect, b.getValue()));
        for (int i = 0; i <= 2; i++) effect.addLabel(key("effect." + i));
        bind(effect, () -> effect.setValue(clip.effect.get()));
        UIButton preload = new UIButton(key("preload"), b -> preload(clip.world.get()));
        bind(preload, () ->
        {
            var owner = WorldSwitcher.current();
            var job = owner == null ? null : owner.jobs.get(clip.world.get());
            preload.label = IKey.constant(preloadLabel(job));
            preload.setEnabled(owner != null && owner.selections.background() && WorldSelections.valid(clip.world.get())
                && (job == null || job.pending() || job.state == WorldJob.State.FAILED));
        });
        UIButton status = new UIButton(IKey.EMPTY, null).background(false);
        bind(status, () ->
        {
            WorldSwitcher worlds = WorldSwitcher.current();
            WorldJob job = worlds == null ? null : worlds.jobs.get(clip.world.get());
            boolean ready = job != null && job.state == WorldJob.State.READY;
            String state = worlds == null || !worlds.selections.transitions() ? "disabled"
                : issue != null ? issue : ready ? "standby" : "not_ready";
            status.label = job != null && job.error != null ? IKey.constant(job.error.getString())
                : job != null && job.pending() ? key("state." + job.state.name().toLowerCase(Locale.ROOT)) : key(state);
            jump.setEnabled(ready && worlds.selections.transitions() && worlds.selections.enabled(WorldOption.JUMP)
                && names.contains(clip.film.get()) && scan == null);
        });
        UIButton time = new UIButton(IKey.EMPTY, null).background(false);
        bind(time, () -> time.label = IKey.constant(String.format(Locale.ROOT, "%.2f s", clip.start.get() / 20D)));
        panels.add(section(key("destination"), UI.row(world, preload.w(74)), UI.row(film, new UIButton(IKey.constant("↻"), b -> refresh()).w(24)),
            status, pick, UI.labelRow(key("start"), trackpad(clip.start)), time, toggle(key("autoplay"), clip.autoplay), jump));
        panels.add(section(key("transition"), effect, UI.labelRow(key("fadeout"), trackpad(clip.out)),
            UI.labelRow(key("hold"), trackpad(clip.hold)), UI.labelRow(key("fadein"), trackpad(clip.in)),
            toggle(key("smooth"), clip.smooth), new UIButton(key("preview"), b -> FilmTransitionCoordinator.preview(clip))));
        panels.resize();
    }

    @Override public void render(UIContext context)
    {
        if (!Objects.equals(scanned, clip.world.get())) refresh();
        if (scan != null && scan.isDone())
        {
            try { names = scan.join(); issue = names.isEmpty() ? "no_films" : null; }
            catch (RuntimeException ex) { issue = "io"; }
            scan = null;
        }
        if (scan == null && !names.isEmpty())
            issue = !clip.film.get().isEmpty() && !names.contains(clip.film.get()) ? "missing_film" : null;
        world.label = scanned.isEmpty() ? key("choose_world") : IKey.constant(scanned + "  ▾");
        film.label = clip.film.get().isEmpty() ? key("choose_film") : IKey.constant(clip.film.get() + "  ▾");
        film.setEnabled(scan == null && !names.isEmpty());
        pick.setEnabled(scan == null && names.contains(clip.film.get()) && !FilmTransitionCoordinator.active());
        super.render(context);
    }

    private void refresh()
    {
        String id = scanned = clip.world.get();
        names = List.of();
        scan = null;
        issue = null;
        if (!WorldSelections.valid(id)) return;
        var saves = MinecraftClient.getInstance().getLevelStorage().getSavesDirectory();
        issue = "scanning";
        scan = WorldSwitcher.task(Util.getIoWorkerExecutor(), () -> FilmCatalog.list(saves, id));
    }

    private void chooseFilm()
    {
        var picker = new UIListOverlayPanel(key("choose_film"), null);
        picker.addValues(names).setValue(clip.film.get()).callback(values ->
        {
            picker.close();
            if (!values.isEmpty() && scanned.equals(clip.world.get()) && names.contains(values.get(0))
                && !values.get(0).equals(clip.film.get()))
                BaseValue.edit(clip, v -> { v.film.set(values.get(0)); v.start.set(0); });
        });
        UIOverlay.addOverlay(getContext(), picker, 354, 0.6F);
    }

    private void chooseStart()
    {
        var mc = MinecraftClient.getInstance();
        var source = mc.getServer();
        var menu = getContext().menu;
        var origin = editor.getFilm();
        String worldId = clip.world.get(), filmId = clip.film.get();
        if (!WorldSwitcher.available(mc)) { getContext().notifyError(key("local")); return; }
        if (!(editor instanceof UIClipsPanel clips) || clips.filmPanel.isRunning()
            || FilmTransitionCoordinator.active() || FilmTransitionCoordinator.recording(clips.filmPanel))
        { getContext().notifyError(key("busy")); return; }
        var saves = mc.getLevelStorage().getSavesDirectory();
        var loading = WorldSwitcher.task(Util.getIoWorkerExecutor(), () ->
            FilmTimeline.read(FilmCatalog.read(FilmCatalog.root(saves, worldId), filmId)));
        // The overlay owns the request. Closing it while the worker reads a large
        // film cannot pop it back open, move the source playhead or commit an edit.
        var picker = new UIEntryPoint(worldId, filmId, loading, clip.start.get(), tick ->
        {
            if (source != mc.getServer() || getContext() == null || getContext().menu != menu
                || mchorse.bbs_mod.ui.framework.UIScreen.getCurrentMenu() != menu || editor.getFilm() != origin
                || editor.getClip() != clip || !worldId.equals(clip.world.get()) || !filmId.equals(clip.film.get())
                || clips.filmPanel.isRunning() || FilmTransitionCoordinator.active()
                || FilmTransitionCoordinator.recording(clips.filmPanel)) return false;
            if (tick != clip.start.get()) BaseValue.edit(clip.start, v -> v.set(tick));
            return true;
        });
        UIOverlay.addOverlay(getContext(), picker, 0.88F, 0.76F);
    }

    private static String preloadLabel(WorldJob job)
    {
        if (job == null) return text("preload").getString();
        if (job.pending()) return job.progress() + "% " + text("cancel_short").getString();
        if (job.state == WorldJob.State.FAILED) return text("retry_preload").getString();
        return text(job.state == WorldJob.State.READY ? "state.ready" : "state.stopping").getString();
    }

    private void preload(String id)
    {
        var mc = MinecraftClient.getInstance();
        var owner = WorldSwitcher.current();
        if (owner == null || !WorldSwitcher.available(mc) || !WorldSelections.valid(id)) return;
        if (!owner.selections.background()) { getContext().notifyError(key("background_off")); return; }
        if (owner.phase != WorldSwitcher.Phase.IDLE || FilmTransitionCoordinator.active()) return;
        var job = owner.jobs.get(id);
        if (job != null && job.pending()) { owner.cancel(id); return; }
        if (job != null && job.state != WorldJob.State.FAILED) return;
        var source = mc.getServer();
        Runnable request = () ->
        {
            if (mc.getServer() != source || !WorldSwitcher.available(mc) || getContext() == null
                || editor.getClip() != clip || !(editor instanceof UIClipsPanel clips)) return;
            if (clips.filmPanel.isRunning() || FilmTransitionCoordinator.recording(clips.filmPanel))
            { getContext().notifyError(key("busy")); return; }
            owner.request(id, false);
        };
        var requested = new HashSet<>(owner.selections.ids());
        owner.jobs.values().stream().filter(j -> j.state != WorldJob.State.FAILED).forEach(j -> requested.add(j.id));
        requested.add(id);
        long free = WorldSelections.headroom();
        if (!WorldSelections.warn(requested.size(), free)) request.run();
        else UIOverlay.addOverlay(getContext(), new UIConfirmOverlayPanel(key("warning_title"),
            IKey.constant(text("warning", requested.size(), free >> 20).getString()), yes -> { if (yes) request.run(); }));
    }

    /** The action column must not select a row or close the overlay. */
    static class WorldList extends UIStringList
    {
        static final int BUTTON_OFFSET = 88, BUTTON_WIDTH = 82;
        private final Consumer<String> preload;

        WorldList(Consumer<List<String>> select, Consumer<String> preload)
        {
            super(select);
            this.preload = preload;
            scroll.scrollItemSize = 38;
        }

        @Override protected boolean pressItem(int index, UIContext context)
        {
            int left = area.ex() - BUTTON_OFFSET;
            if (context.mouseX >= left && context.mouseX < left + BUTTON_WIDTH)
            {
                // Search changes visible indices. Dispatch by the displayed folder ID.
                preload.accept(visible().get(index));
                return true;
            }
            return super.pressItem(index, context);
        }
    }

    private void chooseWorld()
    {
        var mc = MinecraftClient.getInstance();
        var owner = WorldSwitcher.current();
        if (owner == null || !WorldSwitcher.available(mc)) { getContext().notifyError(key("local")); return; }
        var source = mc.getServer();
        var current = WorldProtection.root(source);
        var owned = Set.copyOf(owner.jobs.keySet());
        var storage = mc.getLevelStorage();
        var menu = getContext().menu;
        WorldSwitcher.task(Util.getIoWorkerExecutor(), () -> WorldProtection.list(storage, current, owned))
            .whenComplete((entries, failure) -> mc.execute(() ->
            {
                if (source != mc.getServer() || getContext() == null || getContext().menu != menu
                    || mchorse.bbs_mod.ui.framework.UIScreen.getCurrentMenu() != menu || editor.getClip() != clip) return;
                if (failure != null) { getContext().notifyError(key("io")); return; }
                Map<String, WorldProtection.Entry> worlds = new LinkedHashMap<>();
                for (var entry : entries) if (entry.issue() == null) worlds.put(entry.id(), entry);
                if (worlds.isEmpty()) { getContext().notifyError(key("no_worlds")); return; }
                Map<String, WorldIcon> icons = new HashMap<>();
                UIListOverlayPanel picker = new UIListOverlayPanel(key("choose_world"), null, callback ->
                    new WorldList(callback, UIWorldSwitchClip.this::preload)
                    {
                        @Override protected void renderElementPart(UIContext context, String id, int i, int x, int y,
                                                                   boolean hover, boolean selected)
                        {
                            var entry = worlds.get(id);
                            WorldIcon icon = icons.computeIfAbsent(id, k -> WorldSwitchScreen.loadIcon(mc, entry));
                            int texture = mc.getTextureManager().getTexture(icon.getTextureId()).getGlId();
                            context.batcher.texturedBox(texture, -1, x + 4, y + 3, 32, 32, 0, 0, 64, 64, 64, 64);
                            WorldJob job = owner.jobs.get(id);
                            boolean ready = job != null && job.state == WorldJob.State.READY;
                            var font = context.batcher.getFont();
                            int available = Math.max(16, area.w - 138);
                            String label = font.limitToWidth(entry.name(), "…", available);
                            context.batcher.textShadow(label, x + 44, y + 6, ready ? 0xff8ce4bb : -1);
                            context.batcher.textShadow(font.limitToWidth(id, "…", available), x + 44, y + 21, 0xffb4bac8);
                            int left = area.ex() - BUTTON_OFFSET;
                            boolean hot = hover && context.mouseX >= left;
                            context.batcher.box(left, y + 7, left + BUTTON_WIDTH, y + 31,
                                ready ? 0xff245947 : hot ? 0xff476579 : 0xff324553);
                            context.batcher.textShadow(preloadLabel(job), left + 5, y + 15, -1);
                        }
                    });
                picker.onClose(e -> { icons.values().forEach(WorldIcon::close); icons.clear(); });
                picker.addValues(worlds.keySet()).setValue(clip.world.get()).callback(values ->
                {
                    picker.close();
                    if (values.isEmpty() || !worlds.containsKey(values.get(0)) || source != mc.getServer()) return;
                    if (!values.get(0).equals(clip.world.get()))
                        BaseValue.edit(clip, v -> { v.world.set(values.get(0)); v.film.set(""); v.start.set(0); });
                    refresh();
                });
                UIOverlay.addOverlay(getContext(), picker, 400, 0.68F);
            }));
    }
}
