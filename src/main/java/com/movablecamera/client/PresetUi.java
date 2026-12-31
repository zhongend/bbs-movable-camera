package com.movablecamera.client;

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.Vec3;
import com.movablecamera.preset.PresetEntry;
import com.movablecamera.preset.PresetKind;
import com.movablecamera.preset.PresetStore;
import com.movablecamera.preset.ScenePresets;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIListOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.utils.clips.Clip;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Small presentation helpers shared by the browser overlay and the manager panel. */
public final class PresetUi
{
    /**
     * Captures a layer under the shared bundling rule and stores it in the library.
     * Returns the created entry, or null when the disk write fails; capture errors propagate.
     */
    public static PresetEntry captureAndStore(PresetStore store, Film film, MovableCameraClip clip)
    {
        if (store == null || film == null || clip == null)
        {
            return null;
        }

        PresetEntry entry = new PresetEntry();
        String title = clip.title.get() == null || clip.title.get().isEmpty() ? "" : clip.title.get();
        boolean bundled = clip.referencesCharacter();

        if (bundled)
        {
            entry.payload = ScenePresets.captureScene(film, clip, Collections.emptyList());
            entry.kind = PresetKind.SCENE;
            entry.name = title.isEmpty() ? MCKeys.NEW_SCENE_DEFAULT_NAME.get() : title;
        }
        else
        {
            entry.kind = PresetKind.CAMERA;
            entry.payload = ScenePresets.captureCamera(clip);
            entry.name = title.isEmpty() ? MCKeys.NEW_PRESET_DEFAULT_NAME.get() : title;
        }

        entry.source = film.getId();

        return store.create(entry);
    }

    /**
     * Applies a preset to an open film editor and brings every consumer of film data up to date.
     *
     * <p>Mutating {@code film.replays} and {@code film.camera} alone only changes the data tree:
     * BBS keeps a separate per-replay {@code StubEntity} map in its film controller (used for both
     * rendering characters and ticking them) and mirrors it into the camera clip context's
     * {@code entities} table (used by character-referenced camera layers). Until that cache is
     * rebuilt, newly added characters neither render nor drive character-bound cameras, and the
     * replay list / channel panels still show their old rows.</p>
     *
     * <p>The order below mirrors BBS's own replay paste ({@code showNewReplay}) and film load
     * ({@code fillData(Film)}): apply data in one batch, stop playback, refresh replay rows, seek
     * the cursor, restart actions (which rebuilds entities and notifies the server) and finally
     * refill property/keyframe panels.</p>
     */
    public static ScenePresets.ApplyResult applyToEditor(UIFilmPanel filmPanel, PresetEntry entry, Vec3 placement, int tick, String targetEntityId)
    {
        if (filmPanel == null || entry == null)
        {
            throw new IllegalArgumentException("Missing film panel or preset entry.");
        }

        Film film = filmPanel.getData();

        if (film == null)
        {
            throw new IllegalStateException("No film is open in the editor.");
        }

        Vec3 safePlacement = placement == null ? new Vec3(0D, 0D, 0D) : placement;
        int safeTick = Math.max(0, tick);
        ScenePresets.ApplyResult result = ScenePresets.apply(entry.payload, film, safePlacement, safeTick, targetEntityId);

        if (filmPanel.isRunning())
        {
            filmPanel.togglePlayback();
        }

        if (filmPanel.getRunner().getContext().clips != film.camera)
        {
            filmPanel.getRunner().setWork(film.camera);
        }

        filmPanel.replayEditor.replaysList.replays.refreshReplayList();
        filmPanel.setCursor(safeTick);
        filmPanel.restartActions();
        filmPanel.fillData();

        return result;
    }

    private PresetUi()
    {}

    public static MovableCameraClip selectedMovableClip(IUIClipsDelegate editor)
    {
        if (editor == null)
        {
            return null;
        }

        Clip clip = editor.getClip();

        return clip instanceof MovableCameraClip movable ? movable : null;
    }

    public static String kindLabel(PresetEntry entry)
    {
        if (entry.kind == PresetKind.CAMERA)
        {
            return MCKeys.KIND_CAMERA.get();
        }

        return entry.isCharacterOnly() ? MCKeys.KIND_CHARACTER.get() : MCKeys.KIND_SCENE.get();
    }

    /**
     * Filter index used by the browser and the manager:
     * 0 = all, 1 = camera presets, 2 = character-camera bundles, 3 = pure character presets.
     */
    public static PresetKind storeKind(int kindIndex)
    {
        if (kindIndex == 1)
        {
            return PresetKind.CAMERA;
        }

        return kindIndex >= 2 ? PresetKind.SCENE : null;
    }

    /** Applies the UI's four-way kind filter (store-level kind already applied) to the result list. */
    public static List<PresetEntry> filterKind(List<PresetEntry> entries, int kindIndex)
    {
        if (kindIndex <= 0)
        {
            return entries;
        }

        List<PresetEntry> out = new ArrayList<>();

        for (PresetEntry entry : entries)
        {
            boolean keep;

            if (kindIndex == 1)
            {
                keep = entry.kind == PresetKind.CAMERA;
            }
            else if (kindIndex == 2)
            {
                keep = entry.kind == PresetKind.SCENE && !entry.isCharacterOnly();
            }
            else
            {
                keep = entry.isCharacterOnly();
            }

            if (keep)
            {
                out.add(entry);
            }
        }

        return out;
    }

    public static String rowTitle(PresetEntry entry)
    {
        return (entry.favorite ? "★ " : "") + entry.name + "  ·  " + kindLabel(entry);
    }

    public static String formatTime(long millis)
    {
        if (millis <= 0L)
        {
            return "-";
        }

        return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(millis));
    }

    public static String formatDuration(int ticks)
    {
        return String.format("%.2fs (%d ticks)", ticks / 20F, ticks);
    }

    /** Opens a searchable list of the film's replays; the callback receives the replay's stable id. */
    public static void pickReplay(UIContext context, Film film, String title, Consumer<String> callback)
    {
        if (context == null || film == null)
        {
            return;
        }

        Map<String, String> byLabel = new LinkedHashMap<>();
        UIListOverlayPanel picker = new UIListOverlayPanel(key(title), null);

        picker.callback((picked) ->
        {
            String id = picked == null || picked.isEmpty() ? null : byLabel.get(picked.get(0));

            picker.close();

            if (id != null)
            {
                callback.accept(id);
            }
        });

        for (Replay replay : film.replays.getList())
        {
            String label = replay.getName() + "  (" + replay.getId() + ")";

            byLabel.put(label, replay.getId());
            picker.addValues(Collections.singletonList(label));
        }

        UIOverlay.addOverlay(context, picker, 280, 0.55F);
    }

    public static IKey key(String text)
    {
        return IKey.constant(text);
    }

    public static void notify(UIContext context, boolean error, String message)
    {
        if (context == null)
        {
            return;
        }

        if (error)
        {
            context.notifyError(key(message));
        }
        else
        {
            context.notifySuccess(key(message));
        }
    }

    /** Label of a replay id inside a film, or a marker when it cannot be resolved. */
    public static String replayName(Film film, String id)
    {
        if (id == null || id.isEmpty())
        {
            return "-";
        }

        if (film != null)
        {
            Replay replay = film.replays.getById(id);

            if (replay != null)
            {
                return replay.getName();
            }
        }

        return "#" + id;
    }

    public static String safe(String s)
    {
        return s == null ? "" : s;
    }

    /** Removes a preset and reports through the context; shared by browser and manager. */
    public static void deleteWithFeedback(UIContext context, PresetStore store, String id)
    {
        if (store.delete(id))
        {
            notify(context, false, MCKeys.MSG_DELETED.get());
        }
    }
}
