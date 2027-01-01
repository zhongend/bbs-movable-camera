package com.movablecamera.client;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.IdentityHashMap;

import com.movablecamera.MovableCameraAddon;
import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.api.client.events.RegisterClipPanelsEvent;
import mchorse.bbs_mod.api.client.events.RegisterFilmToolsEvent;
import mchorse.bbs_mod.api.client.events.RegisterL10nEvent;
import mchorse.bbs_mod.api.client.events.RegisterPreviewOverlaysEvent;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.framework.UIScreen;
import net.minecraft.client.MinecraftClient;

/**
 * Headless BBS bootstrap running entirely inside the plain-JVM test class loader.
 * Runs BBS's real {@link BBSMod#onInitialize()} and official addon/client registration events so
 * camera clip factories, {@link UIClip} factories, film editor tools and preview overlays are all
 * populated by the exact production registrations (including {@link MovableCameraAddon} and
 * {@link MovableCameraClientAddon}). Never calls MinecraftClient's main/run loop.
 */
public final class HeadlessBbsEnvironment
{
    private static Object unsafe;
    private static Method mObjectOffset, mStaticBase, mStaticOffset, mAlloc, mGetObj, mPutObj, mPutBool, mPutInt;
    private static boolean initialized;

    private static UIDashboard dashboard;
    private static UIFilmPanel filmPanel;

    /** Identity map that creates missing intrusive holders through the registry's own createEntry. */
    public static final class LazyIntrusiveMap extends IdentityHashMap<Object, Object>
    {
        private final Object registry;

        public LazyIntrusiveMap(Object registry)
        {
            this.registry = registry;
        }

        @Override
        public Object remove(Object key)
        {
            Object v = super.remove(key);

            if (v != null)
            {
                return v;
            }

            try
            {
                Method m = this.registry.getClass().getMethod("createEntry", Object.class);
                m.setAccessible(true);

                return m.invoke(this.registry, key);
            }
            catch (Throwable t)
            {
                throw new RuntimeException(t);
            }
        }
    }

    private HeadlessBbsEnvironment()
    {}

    private static void initUnsafe() throws Exception
    {
        Field uf = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        uf.setAccessible(true);
        unsafe = uf.get(null);
        Class<?> uc = unsafe.getClass();
        mObjectOffset = uc.getMethod("objectFieldOffset", Field.class);
        mStaticBase = uc.getMethod("staticFieldBase", Field.class);
        mStaticOffset = uc.getMethod("staticFieldOffset", Field.class);
        mAlloc = uc.getMethod("allocateInstance", Class.class);
        mGetObj = uc.getMethod("getObject", Object.class, long.class);
        mPutObj = uc.getMethod("putObject", Object.class, long.class, Object.class);
        mPutBool = uc.getMethod("putBoolean", Object.class, long.class, boolean.class);
        mPutInt = uc.getMethod("putInt", Object.class, long.class, int.class);
    }

    public static Object alloc(Class<?> type) throws Exception
    {
        return mAlloc.invoke(unsafe, type);
    }

    public static Object get(Object target, String fieldName) throws Exception
    {
        Field f = findField(target instanceof Class ? (Class<?>) target : target.getClass(), fieldName);

        if (java.lang.reflect.Modifier.isStatic(f.getModifiers()))
        {
            Object base = mStaticBase.invoke(unsafe, f);
            long off = (Long) mStaticOffset.invoke(unsafe, f);
            return mGetObj.invoke(unsafe, base, off);
        }

        return mGetObj.invoke(unsafe, target, (Long) mObjectOffset.invoke(unsafe, f));
    }

    public static void set(Object target, String fieldName, Object value) throws Exception
    {
        Field f = findField(target instanceof Class ? (Class<?>) target : target.getClass(), fieldName);

        if (java.lang.reflect.Modifier.isStatic(f.getModifiers()))
        {
            Object base = mStaticBase.invoke(unsafe, f);
            long off = (Long) mStaticOffset.invoke(unsafe, f);
            mPutObj.invoke(unsafe, base, off, value);
            return;
        }

        mPutObj.invoke(unsafe, target, (Long) mObjectOffset.invoke(unsafe, f), value);
    }

    public static void setInt(Object target, String fieldName, int value) throws Exception
    {
        Field f = findField(target instanceof Class ? (Class<?>) target : target.getClass(), fieldName);

        if (java.lang.reflect.Modifier.isStatic(f.getModifiers()))
        {
            Object base = mStaticBase.invoke(unsafe, f);
            long off = (Long) mStaticOffset.invoke(unsafe, f);
            mPutInt.invoke(unsafe, base, off, value);
            return;
        }

        mPutInt.invoke(unsafe, target, (Long) mObjectOffset.invoke(unsafe, f), value);
    }

    private static Field findField(Class<?> cls, String name) throws NoSuchFieldException
    {
        for (Class<?> c = cls; c != null; c = c.getSuperclass())
        {
            try
            {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            }
            catch (NoSuchFieldException ignored)
            {}
        }

        throw new NoSuchFieldException(cls.getName() + "." + name);
    }

    public static synchronized void ensureInitialized() throws Exception
    {
        if (initialized)
        {
            return;
        }

        initUnsafe();

        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();

        Class<?> srCls = Class.forName("net.minecraft.registry.SimpleRegistry");
        Field ivf = srCls.getDeclaredField("intrusiveValueToEntry");
        Field frzF = srCls.getDeclaredField("frozen");
        long ivOff = (Long) mObjectOffset.invoke(unsafe, ivf);
        long frzOff = (Long) mObjectOffset.invoke(unsafe, frzF);

        for (Field rf : Class.forName("net.minecraft.registry.Registries").getDeclaredFields())
        {
            if (java.lang.reflect.Modifier.isStatic(rf.getModifiers()))
            {
                try
                {
                    rf.setAccessible(true);
                    Object r = rf.get(null);

                    if (r != null && srCls.isInstance(r))
                    {
                        mPutBool.invoke(unsafe, r, frzOff, false);
                        mPutObj.invoke(unsafe, r, ivOff, new LazyIntrusiveMap(r));
                    }
                }
                catch (Throwable ignored)
                {}
            }
        }

        /* Isolated game/config dir inside build/ (clean wipes it). */
        File gameDir = new File("build/ui-test/game").getCanonicalFile();
        File configDir = new File(gameDir, "config");
        deleteTree(configDir.toPath());
        gameDir.mkdirs();
        configDir.mkdirs();

        Object fl = net.fabricmc.loader.api.FabricLoader.getInstance();
        set(fl, "gameDir", gameDir.toPath());
        set(fl, "configDir", configDir.toPath());

        /* Minimal MinecraftClient instance (allocated without running client constructor). */
        MinecraftClient mc = (MinecraftClient) alloc(MinecraftClient.class);
        set(MinecraftClient.class, "instance", mc);

        Object tr = alloc(Class.forName("net.minecraft.client.font.TextRenderer"));
        Field ufh = tr.getClass().getField("fontHeight");
        mPutInt.invoke(unsafe, tr, (Long) mObjectOffset.invoke(unsafe, ufh), 9);
        set(mc, "textRenderer", tr);

        Object win = alloc(Class.forName("net.minecraft.client.util.Window"));
        set(mc, "window", win);
        Object soundMgr = alloc(Class.forName("net.minecraft.client.sound.SoundManager"));
        set(mc, "soundManager", soundMgr);

        Class<?> clientWorldCls = Class.forName("net.minecraft.client.world.ClientWorld");
        Object world = alloc(clientWorldCls);
        set(mc, "world", world);

        /* Real common BBS init + real addon common entry point. */
        BBSMod.events.register(new MovableCameraAddon());
        new BBSMod().onInitialize();

        L10n l10n = new L10n();
        set(BBSModClient.class, "l10n", l10n);

        Object films = Class.forName("mchorse.bbs_mod.film.Films").getDeclaredConstructor().newInstance();
        set(BBSModClient.class, "films", films);

        /* VideoRecorder instance for BBSModClient.getVideoRecorder() (Unsafe-allocated: no ffmpeg process). */
        set(BBSModClient.class, "videoRecorder", alloc(Class.forName("mchorse.bbs_mod.utils.VideoRecorder")));

        /* Official UI/tool/overlay registration events via BBS's event bus. */
        mchorse.bbs_mod.settings.ui.UIValueMap.setup();
        UIClip.setup();
        MovableCameraClientAddon clientAddon = new MovableCameraClientAddon();
        BBSMod.events.register(clientAddon);
        BBSMod.events.post(new RegisterL10nEvent(l10n));
        BBSMod.events.post(new mchorse.bbs_mod.api.client.events.RegisterValueWidgetsEvent());
        BBSMod.events.post(new RegisterClipPanelsEvent());
        BBSMod.events.post(new RegisterFilmToolsEvent());
        BBSMod.events.post(new RegisterPreviewOverlaysEvent());

        dashboard = new UIDashboard();

        /* Attach a minimal headless UIRenderingContext with a real MatrixStack so viewport shifts in
         * UIScrollView mouse events run unmodified. */
        Class<?> dcCls = Class.forName("net.minecraft.client.gui.DrawContext");
        Object drawContext = alloc(dcCls);
        Object matrixStack = Class.forName("net.minecraft.client.util.math.MatrixStack").getDeclaredConstructor().newInstance();
        set(drawContext, "matrices", matrixStack);

        Object batcher = alloc(Class.forName("mchorse.bbs_mod.ui.framework.elements.utils.Batcher2D"));
        set(batcher, "context", drawContext);

        Object urc = alloc(Class.forName("mchorse.bbs_mod.ui.framework.UIRenderingContext"));
        set(urc, "batcher", batcher);
        dashboard.context.setup((mchorse.bbs_mod.ui.framework.UIRenderingContext) urc);

        /* Run only the film panel build step (morphing/textures steps need client resource managers
         * that do not exist without a real game session). Also clear remaining queued steps so
         * dashboard.isFullyBuilt() is true and no later caller triggers them. */
        @SuppressWarnings("unchecked")
        java.util.Deque<Runnable> steps = (java.util.Deque<Runnable>) get(dashboard, "buildSteps");
        while (dashboard.getPanel(UIFilmPanel.class) == null && !steps.isEmpty())
        {
            if (dashboard.getPanel(UIFilmPanel.class) == null && steps.size() == 1)
            {
                steps.pollFirst();
                break;
            }

            /* Poll and run each step that registers UIFilmPanel: steps order is morphing, film, ...
             * Poll off morphing without running it, then run film via buildNextStep(). */
            steps.pollFirst();
            if (!steps.isEmpty())
            {
                dashboard.buildNextStep();
            }
            break;
        }
        steps.clear();
        set(BBSModClient.class, "dashboard", dashboard);

        dashboard.resize(1280, 720);

        filmPanel = dashboard.getPanel(UIFilmPanel.class);

        if (filmPanel == null)
        {
            throw new IllegalStateException("UIFilmPanel was not registered after dashboard.finishBuilding()");
        }

        dashboard.setPanel(filmPanel);

        /* Install current Screen wrapper so UIScreen.getCurrentMenu() returns dashboard. */
        UIScreen uiScreen = (UIScreen) alloc(UIScreen.class);
        set(uiScreen, "menu", dashboard);
        set(mc, "currentScreen", uiScreen);

        if (UIScreen.getCurrentMenu() != dashboard)
        {
            throw new IllegalStateException("UIScreen.getCurrentMenu() is not dashboard");
        }

        dashboard.resize(1280, 720);
        filmPanel.resize();

        initialized = true;
    }

    private static void deleteTree(Path path)
    {
        if (!Files.exists(path))
        {
            return;
        }

        try (java.util.stream.Stream<Path> stream = Files.walk(path))
        {
            stream.sorted(Comparator.reverseOrder()).forEach((p) ->
            {
                try
                {
                    Files.deleteIfExists(p);
                }
                catch (Exception ignored)
                {}
            });
        }
        catch (Exception ignored)
        {}
    }

    public static UIDashboard dashboard()
    {
        return dashboard;
    }

    public static UIFilmPanel filmPanel()
    {
        return filmPanel;
    }

    /** Resets film editor to a fresh film with a world position camera and active tab visibility. */
    public static Film openFreshFilm(String id) throws Exception
    {
        Film film = new Film();
        film.setId(id);
        filmPanel.fill(film);
        dashboard.setPanel(filmPanel);
        dashboard.resize(1280, 720);
        filmPanel.resize();

        return film;
    }
}
