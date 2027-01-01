package com.movablecamera.client;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * Boots {@link MovableCameraUiSelfTest} inside a test-only transforming {@link URLClassLoader} on a plain
 * JVM (never starts Minecraft client/server, never opens a window or GL context).
 *
 * <p>The transform does three strictly headless things to Minecraft/Fabric/BBS classes loaded in the
 * child loader:</p>
 * <ol>
 *   <li>Widens non-public class/member access flags (what Fabric's PackageAccessFixer/AccessWidener do
 *       during a real launch, so remapped packages can link).</li>
 *   <li>Replaces GL11 / RenderSystem / font-width / keyboard-modifier / sound-play calls with pure
 *       memory no-ops so UI constructors never touch a GPU, sound engine or GLFW natives.</li>
 *   <li>Replaces the three Fabric Mixin accessor entry points used by BBS's static initialisers with
 *       their plain-Java equivalents (GameRule Type creation, GameRule Key construction and default
 *       attribute registration no-op), and keeps Fabric/BBS registries unfrozen so BBSMod's normal
 *       onInitialize() can run with its real factories and addon event bus.</li>
 * </ol>
 *
 * <p>No plugin class or BBS UI/clip/placement class is modified in logic: only access flags (widening)
 * and the headless platform shims above. Bytecode of unchanged Minecraft/Fabric/BBS classes is cached
 * under {@code build/} to keep repeat runs fast.</p>
 */
public final class HeadlessUiLauncher
{
    private static final String CACHE_DIR = "build/ui-test/cl-cache";

    private static final class Loader extends URLClassLoader
    {
        Loader(URL[] urls, ClassLoader parent)
        {
            super(urls, parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException
        {
            synchronized (getClassLoadingLock(name))
            {
                Class<?> c = findLoadedClass(name);

                if (c == null)
                {
                    if (parentFirst(name))
                    {
                        c = super.loadClass(name, false);
                    }
                    else
                    {
                        try
                        {
                            c = findClass(name);
                        }
                        catch (ClassNotFoundException e)
                        {
                            if (e.getCause() != null)
                            {
                                throw new RuntimeException("Headless class transform failed for " + name, e.getCause());
                            }

                            c = super.loadClass(name, false);
                        }
                    }
                }

                if (resolve)
                {
                    resolveClass(c);
                }

                return c;
            }
        }

        private static boolean parentFirst(String name)
        {
            return name.startsWith("java.")
                || name.startsWith("javax.")
                || name.startsWith("jdk.")
                || name.startsWith("sun.")
                || name.startsWith("org.objectweb.asm.")
                || name.startsWith("org.slf4j.")
                || name.startsWith("org.apache.logging.");
        }

        private static boolean transformed(String name)
        {
            return name.startsWith("net.minecraft.")
                || name.startsWith("com.mojang.")
                || name.startsWith("mchorse.bbs_mod.")
                || name.startsWith("net.fabricmc.")
                || name.equals("org.lwjgl.opengl.GL11");
        }

        private static boolean cached(String name)
        {
            /* Never cache our own classes: production/test classes must always be fresh from build/. */
            return transformed(name) && !name.startsWith("com.movablecamera.");
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException
        {
            boolean useCache = cached(name);
            File cacheFile = new File(CACHE_DIR, name.replace('.', '/') + ".class");

            if (useCache && cacheFile.isFile())
            {
                try
                {
                    byte[] cachedBytes = Files.readAllBytes(cacheFile.toPath());
                    return defineClass(name, cachedBytes, 0, cachedBytes.length);
                }
                catch (Throwable ignored)
                {
                    cacheFile.delete();
                }
            }

            String path = name.replace('.', '/') + ".class";
            URL res = findResource(path);

            if (res == null)
            {
                throw new ClassNotFoundException(name);
            }

            try (InputStream in = res.openStream())
            {
                byte[] bytes = in.readAllBytes();

                if (transformed(name))
                {
                    ClassReader cr = new ClassReader(bytes);
                    ClassWriter cw = new ClassWriter(cr, ClassWriter.COMPUTE_MAXS);
                    final String className = name;

                    ClassVisitor cv = new ClassVisitor(Opcodes.ASM9, cw)
                    {
                        private int publicAccess(int access)
                        {
                            /* Widen everything non-private to public, private to public too so
                             * FabricBlockSettings can call AbstractBlock.Settings.<init> just like
                             * with Fabric's access wideners applied. Also keep inner-class metadata in sync. */
                            return (access & ~7) | 1;
                        }

                        @Override
                        public void visit(int version, int access, String n, String signature, String superName, String[] interfaces)
                        {
                            super.visit(version, publicAccess(access), n, signature, superName, interfaces);
                        }

                        @Override
                        public void visitInnerClass(String n, String outerName, String innerName, int access)
                        {
                            super.visitInnerClass(n, outerName, innerName, publicAccess(access));
                        }

                        @Override
                        public FieldVisitor visitField(int access, String n, String descriptor, String signature, Object value)
                        {
                            return super.visitField(publicAccess(access), n, descriptor, signature, value);
                        }

                        @Override
                        public MethodVisitor visitMethod(int access, String mname, String desc, String signature, String[] exceptions)
                        {
                            boolean glStub = className.equals("org.lwjgl.opengl.GL11") && mname.startsWith("gl");
                            int methodAccess = publicAccess(access);

                            if (glStub)
                            {
                                methodAccess &= ~Opcodes.ACC_NATIVE;
                            }

                            MethodVisitor mv = super.visitMethod(methodAccess, mname, desc, signature, exceptions);

                            if (glStub)
                            {
                                emitDummyReturn(mv, desc);
                                return null;
                            }

                            if (className.equals("com.mojang.blaze3d.systems.RenderSystem") && mname.startsWith("assert") && desc.endsWith(")V"))
                            {
                                emitVoidNoOp(mv);
                                return null;
                            }

                            if (className.equals("net.minecraft.client.font.TextRenderer") && mname.equals("getWidth"))
                            {
                                mv.visitCode();

                                if (desc.equals("(Lnet/minecraft/text/OrderedText;)I"))
                                {
                                    mv.visitInsn(Opcodes.ICONST_0);
                                }
                                else
                                {
                                    mv.visitVarInsn(Opcodes.ALOAD, 1);

                                    if (desc.equals("(Lnet/minecraft/text/StringVisitable;)I"))
                                    {
                                        mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, "net/minecraft/text/StringVisitable", "getString", "()Ljava/lang/String;", true);
                                    }

                                    mv.visitMethodInsn(Opcodes.INVOKESTATIC,
                                        "com/movablecamera/client/HeadlessUiStubs", "strWidth", "(Ljava/lang/String;)I", false);
                                }

                                mv.visitInsn(Opcodes.IRETURN);
                                mv.visitMaxs(0, 0);
                                mv.visitEnd();

                                return null;
                            }

                            if (className.equals("net.minecraft.client.gui.screen.Screen") && mname.startsWith("has") && desc.equals("()Z"))
                            {
                                emitIntReturn(mv, 0);
                                return null;
                            }

                            if (className.equals("mchorse.bbs_mod.graphics.window.Window")
                                && (mname.equals("isAltPressed") || mname.equals("isCtrlPressed") || mname.equals("isShiftPressed"))
                                && desc.equals("()Z"))
                            {
                                emitIntReturn(mv, 0);
                                return null;
                            }

                            if (className.equals("mchorse.bbs_mod.client.BBSRendering")
                                && (mname.equals("setCustomSize") || mname.equals("resizeExtraFramebuffers")) && desc.endsWith(")V"))
                            {
                                emitVoidNoOp(mv);
                                return null;
                            }

                            if (className.equals("net.minecraft.client.font.TextRenderer") && mname.equals("wrapLines") && desc.endsWith(")Ljava/util/List;"))
                            {
                                mv.visitCode();
                                mv.visitMethodInsn(Opcodes.INVOKESTATIC, "com/movablecamera/client/HeadlessUiStubs", "wrapLines", "()Ljava/util/List;", false);
                                mv.visitInsn(Opcodes.ARETURN);
                                mv.visitMaxs(0, 0);
                                mv.visitEnd();
                                return null;
                            }

                            if (className.equals("net.minecraft.client.font.TextRenderer") && mname.equals("trimToWidth"))
                            {
                                mv.visitCode();
                                mv.visitVarInsn(Opcodes.ALOAD, 1);
                                mv.visitInsn(Opcodes.ARETURN);
                                mv.visitMaxs(0, 0);
                                mv.visitEnd();
                                return null;
                            }

                            if (className.equals("mchorse.bbs_mod.ui.dashboard.UIDashboard") && mname.equals("copyCurrentEntityCamera") && desc.equals("()V"))
                            {
                                emitVoidNoOp(mv);
                                return null;
                            }

                            if (className.equals("net.minecraft.client.sound.SoundManager") && mname.startsWith("play") && desc.endsWith(")V"))
                            {
                                emitVoidNoOp(mv);
                                return null;
                            }

                            /* Fabric Mixin accessor shims (unmixed classes have dummy bodies): */
                            if (className.equals("net.fabricmc.fabric.mixin.gamerule.GameRulesBooleanRuleAccessor") && mname.equals("invokeCreate"))
                            {
                                mv.visitCode();
                                mv.visitVarInsn(Opcodes.ILOAD, 0);
                                mv.visitMethodInsn(Opcodes.INVOKESTATIC, "net/minecraft/world/GameRules$BooleanRule", "create",
                                    "(Z)Lnet/minecraft/world/GameRules$Type;", false);
                                mv.visitInsn(Opcodes.ARETURN);
                                mv.visitMaxs(0, 0);
                                mv.visitEnd();

                                return null;
                            }

                            if (className.equals("net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry") && mname.equals("register")
                                && desc.startsWith("(Ljava/lang/String;Lnet/minecraft/world/GameRules$Category;"))
                            {
                                mv.visitCode();
                                mv.visitTypeInsn(Opcodes.NEW, "net/minecraft/world/GameRules$Key");
                                mv.visitInsn(Opcodes.DUP);
                                mv.visitVarInsn(Opcodes.ALOAD, 0);
                                mv.visitVarInsn(Opcodes.ALOAD, 1);
                                mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "net/minecraft/world/GameRules$Key", "<init>",
                                    "(Ljava/lang/String;Lnet/minecraft/world/GameRules$Category;)V", false);
                                mv.visitInsn(Opcodes.ARETURN);
                                mv.visitMaxs(0, 0);
                                mv.visitEnd();

                                return null;
                            }

                            if (className.equals("net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry")
                                && mname.equals("register") && desc.endsWith(")V"))
                            {
                                emitVoidNoOp(mv);
                                return null;
                            }

                            return mv;
                        }

                        private void emitVoidNoOp(MethodVisitor mv)
                        {
                            mv.visitCode();
                            mv.visitInsn(Opcodes.RETURN);
                            mv.visitMaxs(0, 0);
                            mv.visitEnd();
                        }

                        private void emitIntReturn(MethodVisitor mv, int value)
                        {
                            mv.visitCode();
                            mv.visitInsn(value == 0 ? Opcodes.ICONST_0 : Opcodes.ICONST_1);
                            mv.visitInsn(Opcodes.IRETURN);
                            mv.visitMaxs(0, 0);
                            mv.visitEnd();
                        }

                        private void emitDummyReturn(MethodVisitor mv, String desc)
                        {
                            mv.visitCode();
                            Type rt = Type.getReturnType(desc);
                            int t = rt.getSort();

                            if (t == Type.VOID)
                            {
                                mv.visitInsn(Opcodes.RETURN);
                            }
                            else if (t == Type.BOOLEAN)
                            {
                                mv.visitInsn(Opcodes.ICONST_0);
                                mv.visitInsn(Opcodes.IRETURN);
                            }
                            else if (t <= Type.INT)
                            {
                                mv.visitInsn(Opcodes.ICONST_1);
                                mv.visitInsn(Opcodes.IRETURN);
                            }
                            else if (t == Type.LONG)
                            {
                                mv.visitInsn(Opcodes.LCONST_1);
                                mv.visitInsn(Opcodes.LRETURN);
                            }
                            else if (t == Type.FLOAT)
                            {
                                mv.visitInsn(Opcodes.FCONST_0);
                                mv.visitInsn(Opcodes.FRETURN);
                            }
                            else if (t == Type.DOUBLE)
                            {
                                mv.visitInsn(Opcodes.DCONST_0);
                                mv.visitInsn(Opcodes.DRETURN);
                            }
                            else
                            {
                                mv.visitInsn(Opcodes.ACONST_NULL);
                                mv.visitInsn(Opcodes.ARETURN);
                            }

                            mv.visitMaxs(0, 0);
                            mv.visitEnd();
                        }
                    };

                    /* Keep original StackMapTable frames (our stubs are straight-line, no branches)
                     * and recompute maxStack/maxLocals only, matching FabricTransformer's approach. */
                    cr.accept(cv, 0);

                    bytes = cw.toByteArray();
                }

                if (useCache)
                {
                    cacheFile.getParentFile().mkdirs();
                    Files.write(cacheFile.toPath(), bytes);
                }

                return defineClass(name, bytes, 0, bytes.length);
            }
            catch (Throwable e)
            {
                throw new ClassNotFoundException(name, e);
            }
        }

    }

    public static void main(String[] args) throws Exception
    {
        List<URL> urls = new ArrayList<>();

        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator))
        {
            if (!entry.isEmpty())
            {
                urls.add(new File(entry).toURI().toURL());
            }
        }

        Loader loader = new Loader(urls.toArray(new URL[0]), HeadlessUiLauncher.class.getClassLoader());
        Thread.currentThread().setContextClassLoader(loader);

        Class<?> testClass = Class.forName("com.movablecamera.client.MovableCameraUiSelfTest", true, loader);

        try
        {
            testClass.getMethod("main", String[].class).invoke(null, (Object) args);
        }
        catch (InvocationTargetException e)
        {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            cause.printStackTrace(System.out);
            System.exit(1);
        }
    }
}
