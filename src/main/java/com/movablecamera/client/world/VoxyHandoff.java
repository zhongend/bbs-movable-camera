package com.movablecamera.client.world;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.Formatting;
import net.minecraft.util.Util;

import java.lang.reflect.Method;

/** Optional compatibility for the Voxy implementation whose cache and cleaner hooks we know. */
public final class VoxyHandoff
{
    private static final boolean SUPPORTED = FabricLoader.getInstance().getModContainer("voxy")
        .map(mod -> "0.2.14-alpha".equals(mod.getMetadata().getVersion().getFriendlyString()))
        .orElse(false);

    private static boolean restoring;
    private static boolean releasingRenderer;
    private final IntegratedServer owner;
    private ClientWorld scene;
    private final StableFrames frames = new StableFrames();
    private boolean attempted;
    private long workersStarted = -1;
    private VoxySections backfill;

    VoxyHandoff(IntegratedServer owner, ClientWorld scene)
    {
        this.owner = owner;
        this.scene = scene;
    }

    public static boolean supported()
    {
        return SUPPORTED;
    }

    public static boolean switching()
    {
        return SUPPORTED && (LocalWorld.detaching() || releasingRenderer);
    }

    /** Only the optional GL renderer can retire in parallel with a foreground save.
     * Session end, ingestion, database flush and close remain on the disconnect path.
     * Never call during a draw or with an active shader pipeline. */
    static boolean retireRenderer(MinecraftClient client)
    {
        if (!SUPPORTED || restoring || deferred(client) || client.getOverlay() != null) return false;
        try
        {
            Class<?> hook = Class.forName("me.cortex.voxy.client.core.IGetVoxyRenderSystem");
            if (!hook.isInstance(client.worldRenderer) || hook.getMethod("getNullable").invoke(null) == null) return false;
            Class<?> iris = Class.forName("me.cortex.voxy.client.core.util.IrisUtil");
            if ((boolean) iris.getMethod("irisShaderPackEnabled").invoke(null)) return false;
            releasingRenderer = true;
            hook.getMethod("voxy$shutdownRenderer").invoke(client.worldRenderer);
            return true;
        }
        catch (ReflectiveOperationException | LinkageError | RuntimeException mismatch)
        {
            WorldSwitcher.LOG.warn("Using normal Voxy renderer teardown", mismatch);
            return false;
        }
        finally { releasingRenderer = false; }
    }

    /** Only resolve the optional mod's public API when its session hook actually runs. */
    private record Bridge(Object config, Method enabled, Method instance, Method create, Method renderer)
    {
        static Bridge resolve() throws ReflectiveOperationException
        {
            Class<?> config = Class.forName("me.cortex.voxy.client.config.VoxyConfig");
            Class<?> common = Class.forName("me.cortex.voxy.commonImpl.VoxyCommon");
            Class<?> render = Class.forName("me.cortex.voxy.client.core.IGetVoxyRenderSystem");
            return new Bridge(config.getField("CONFIG").get(null), config.getMethod("isRenderingEnabled"),
                common.getMethod("getInstance"), common.getMethod("createInstance"), render.getMethod("getNullable"));
        }
    }

    /** Called by Voxy on the login channel. Leave its inSession/sessionEnd pairing intact,
     * but delay opening the cache, thread pool and renderer for this particular world. */
    public static boolean startImmediately()
    {
        if (!SUPPORTED) return true;
        WorldSlot slot = WorldSlot.arriving(MinecraftClient.getInstance());
        if (slot == null) return true;
        try
        {
            Bridge bridge = Bridge.resolve();
            if (!(boolean) bridge.enabled.invoke(bridge.config) || bridge.instance.invoke(null) != null) return true;
            if (!slot.deferDistantView()) return true;
            WorldSwitcher.LOG.info("Voxy deferred until the hot login settles");
            return false;
        }
        catch (ReflectiveOperationException | LinkageError | RuntimeException mismatch)
        {
            WorldSwitcher.LOG.warn("Using normal Voxy startup because the optional bridge is unavailable", mismatch);
            return true;
        }
    }

    public static boolean deferred(MinecraftClient client)
    {
        if (!SUPPORTED || client == null) return false;
        IntegratedServer server = client.getServer();
        return server != null && WorldSlot.of(server).viewDeferred();
    }

    void rendered()
    {
        if (!this.attempted) this.frames.rendered(Util.getMeasuringTimeMs());
    }

    /** Only called at the end of a client tick, outside the active render pass. */
    void tick(MinecraftClient client, WorldSwitcher worlds)
    {
        if (client.getServer() != this.owner || !WorldSwitcher.available(client)) return;
        if (this.scene != client.world)
        {
            this.scene = client.world;
            this.backfill = null;
            this.frames.reset();
        }
        if (this.backfill == null && !worlds.selections.autoVoxy())
        {
            this.frames.reset();
            this.attempted = false;
            return;
        }
        if (this.attempted && this.backfill == null) return;
        if (worlds.phase != WorldSwitcher.Phase.IDLE || client.currentScreen != null || client.isPaused()
            || client.getOverlay() != null || !client.isWindowFocused() || !client.player.isAlive()
            || client.getNetworkHandler() == null || !client.getNetworkHandler().getConnection().isOpen()
            || this.owner.isSaving() || worlds.loadingPacks() || WorldSwitcher.busy())
        {
            this.frames.reset();
            return;
        }
        if (this.backfill != null)
        {
            try
            {
                if (this.backfill.feed(this.scene)) this.backfill = null;
            }
            catch (ReflectiveOperationException | RuntimeException | LinkageError failure)
            {
                this.backfill = null;
                WorldSwitcher.LOG.warn("Stopped optional Voxy terrain catch-up", failure);
            }
            return;
        }
        if (!WorldSlot.of(this.owner).canRestoreView()) return;
        var pos = client.player.getChunkPos();
        if (this.scene.getChunkManager().getWorldChunk(pos.x, pos.z, false) == null || WorldSelections.headroom() < (256L << 20))
        {
            this.frames.reset();
            return;
        }
        boolean quiet = this.scene.hasNoChunkUpdaters() && client.worldRenderer.isTerrainRenderComplete();
        long now = Util.getMeasuringTimeMs();
        if (!this.frames.ready(now, quiet)) return;
        // Avoid doing worker startup and GL initialization in the same frame, including
        // when a slow render causes several client ticks to be processed together.
        if (this.workersStarted >= 0 && !this.frames.renderedAfter(this.workersStarted)) return;
        if (this.activate(client, true) == Result.FAILED)
            client.player.sendMessage(WorldSwitchScreen.text("voxy_auto_failed").copy().formatted(Formatting.YELLOW), false);
    }

    boolean finished()
    {
        return this.backfill == null && !WorldSlot.of(this.owner).viewDeferred();
    }

    static ButtonWidget restoreButton(MinecraftClient client, WorldSwitcher worlds, int x, int y, int width)
    {
        IntegratedServer expected = client.getServer();
        return ButtonWidget.builder(WorldSwitchScreen.text("voxy_restore"), button ->
        {
            if (worlds.phase != WorldSwitcher.Phase.IDLE || !button.active) return;
            button.active = false;
            boolean restored = worlds.restoreViewNow(client, expected);
            button.setMessage(WorldSwitchScreen.text(restored ? "voxy_restored" : "voxy_retry"));
            button.active = !restored && deferred(client);
            if (!restored) button.setTooltip(Tooltip.of(WorldSwitchScreen.text("voxy_failed")));
        }).dimensions(x, y, width, 20).tooltip(Tooltip.of(WorldSwitchScreen.text("voxy_hint"))).build();
    }

    boolean restoreNow(MinecraftClient client)
    {
        return this.activate(client, false) == Result.RESTORED;
    }

    private enum Result { WORKERS_STARTED, RESTORED, FAILED }

    private Result activate(MinecraftClient client, boolean automatic)
    {
        if (client.getServer() != this.owner || !WorldSwitcher.available(client) || !deferred(client) || restoring) return Result.FAILED;
        WorldSlot slot = WorldSlot.of(this.owner);
        if (!slot.resumeDistantView()) return Result.FAILED;
        this.attempted = true;
        this.scene = client.world;
        restoring = true;
        long started = Util.getMeasuringTimeMs();
        boolean restored = false;
        try
        {
            Bridge bridge = Bridge.resolve();
            if (!(boolean) bridge.enabled.invoke(bridge.config)) return Result.FAILED;
            if (bridge.instance.invoke(null) == null)
            {
                bridge.create.invoke(null);
                if (bridge.instance.invoke(null) == null) return Result.FAILED;
                if (automatic && this.workersStarted < 0)
                {
                    this.workersStarted = Util.getMeasuringTimeMs();
                    this.attempted = false;
                    return Result.WORKERS_STARTED;
                }
            }
            boolean reused = false;
            if (bridge.renderer.invoke(null) == null)
            {
                VoxySections sections = VoxySections.capture(client);
                if (sections != null)
                {
                    try
                    {
                        sections.attach(client, bridge.renderer);
                        this.backfill = sections;
                        reused = true;
                    }
                    catch (ReflectiveOperationException | RuntimeException | LinkageError mismatch)
                    {
                        WorldSwitcher.LOG.warn("Cannot attach Voxy to existing sections; using normal reload", mismatch);
                    }
                }
                if (!reused) client.worldRenderer.reload();
            }
            if (bridge.renderer.invoke(null) == null) return Result.FAILED;
            WorldSwitcher.LOG.info("Voxy restored in {} ms (automatic {}, reused sections {})",
                Util.getMeasuringTimeMs() - started, automatic, reused);
            restored = true;
            return Result.RESTORED;
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError failure)
        {
            WorldSwitcher.LOG.warn("Could not start distant terrain for the active world", failure);
            return Result.FAILED;
        }
        finally
        {
            restoring = false;
            if (this.attempted) LocalWorld.finishTransition();
            if (!restored)
            {
                this.backfill = null;
                slot.deferViewAgain();
            }
        }
    }

    public static boolean allowExplicitGc()
    {
        return !SUPPORTED || (!restoring && WorldSlot.arriving(MinecraftClient.getInstance()) == null)
            || WorldSelections.headroom() < (768L << 20);
    }
}
