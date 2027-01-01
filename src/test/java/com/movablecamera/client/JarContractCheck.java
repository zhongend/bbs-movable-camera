package com.movablecamera.client;

import java.io.InputStream;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Bytecode-only verification of the deliverable JAR (runs on a plain JVM, never loads plugin classes).
 * Verifies the three root-cause fixes at instruction level inside the packaged artifact.
 */
public final class JarContractCheck
{
    public static void main(String[] args) throws Exception
    {
        if (args.length < 1)
        {
            throw new IllegalArgumentException("Usage: JarContractCheck <path-to-jar>");
        }

        String jarPath = args[0];
        int passed = 0;

        try (JarFile jar = new JarFile(jarPath))
        {
            byte[] clipBytes = read(jar, "com/movablecamera/client/UIMovableCameraClip.class");
            require(clipBytes != null, "UIMovableCameraClip.class present in jar");

            final boolean[] sawRegisterPanels = {false};
            final int[] presetOutsideInit = {0};
            final int[] presetInInit = {0};
            final boolean[] superBeforePreset = {false};

            new ClassReader(clipBytes).accept(new ClassVisitor(Opcodes.ASM9)
            {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions)
                {
                    if (name.equals("registerPanels")) sawRegisterPanels[0] = true;
                    boolean isInit = name.equals("<init>");

                    return new MethodVisitor(Opcodes.ASM9)
                    {
                        boolean sawSuper;

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean itf)
                        {
                            if (isInit && opcode == Opcodes.INVOKESPECIAL && mName.equals("<init>")) sawSuper = true;
                            if (owner.equals("com/movablecamera/client/UIMovableCameraClip") && mName.equals("buildPresetSection"))
                            {
                                if (isInit)
                                {
                                    presetInInit[0]++;
                                    if (sawSuper) superBeforePreset[0] = true;
                                }
                                else
                                {
                                    presetOutsideInit[0]++;
                                }
                            }
                            super.visitMethodInsn(opcode, owner, mName, mDesc, itf);
                        }
                    };
                }
            }, 0);

            require(!sawRegisterPanels[0], "jar bytecode: UIMovableCameraClip does not override registerPanels");
            require(presetOutsideInit[0] == 0, "jar bytecode: buildPresetSection not called outside <init>");
            require(presetInInit[0] == 1 && superBeforePreset[0], "jar bytecode: buildPresetSection called once in <init> after super()");
            passed += 1;
            System.out.println("  PASS  jar UIMovableCameraClip constructor contract");

            byte[] toolBytes = read(jar, "com/movablecamera/client/MovableCameraTool.class");
            final boolean[] stopCancels = {false};
            final boolean[] stopGizmoCancel = {false};
            final boolean[] stopGizmoRestore = {false};

            new ClassReader(toolBytes).accept(new ClassVisitor(Opcodes.ASM9)
            {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions)
                {
                    if (!name.equals("stopTool")) return null;
                    return new MethodVisitor(Opcodes.ASM9)
                    {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean itf)
                        {
                            if (owner.equals("com/movablecamera/client/PlacementStage") && (mName.equals("cancelCurrent") || mName.equals("cancel"))) {
                                stopCancels[0] = true;
                            }
                            if (owner.equals("com/movablecamera/client/AnchorGizmo") && mName.equals("cancel")) stopGizmoCancel[0] = true;
                            if (owner.equals("com/movablecamera/client/AnchorGizmo") && mName.equals("cancelDragRestore")) stopGizmoRestore[0] = true;
                            super.visitMethodInsn(opcode, owner, mName, mDesc, itf);
                        }
                    };
                }
            }, 0);

            require(!stopCancels[0], "jar bytecode: stopTool never cancels PlacementStage");
            require(stopGizmoCancel[0] && stopGizmoRestore[0], "jar bytecode: stopTool cancels/restores gizmo drag");

            final boolean[] exportFilterKept = {false};
            new ClassReader(toolBytes).accept(new ClassVisitor(Opcodes.ASM9)
            {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions)
                {
                    if (!name.equals("renderTool")) return null;
                    return new MethodVisitor(Opcodes.ASM9)
                    {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean itf)
                        {
                            if (owner.equals("com/movablecamera/client/ExportGuard") && mName.equals("suppressesEditingOverlays")) exportFilterKept[0] = true;
                            super.visitMethodInsn(opcode, owner, mName, mDesc, itf);
                        }
                    };
                }
            }, 0);
            require(exportFilterKept[0], "jar bytecode: export auxiliary graphics suppression preserved in renderTool");

            passed += 1;
            System.out.println("  PASS  jar MovableCameraTool.stopTool and export-filter contract");

            byte[] dockBytes = read(jar, "com/movablecamera/client/UIPlacementDockPanel.class");
            final boolean[] blockInside = {false};
            final boolean[] scrollView = {false};

            new ClassReader(dockBytes).accept(new ClassVisitor(Opcodes.ASM9)
            {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions)
                {
                    if (!name.equals("<init>")) return null;
                    return new MethodVisitor(Opcodes.ASM9)
                    {
                        @Override
                        public void visitFieldInsn(int opcode, String owner, String name, String descriptor)
                        {
                            if (owner.equals("mchorse/bbs_mod/ui/framework/elements/utils/EventPropagation") && name.equals("BLOCK_INSIDE")) blockInside[0] = true;
                            super.visitFieldInsn(opcode, owner, name, descriptor);
                        }
                        @Override
                        public void visitTypeInsn(int opcode, String type)
                        {
                            if (opcode == Opcodes.NEW && type.equals("mchorse/bbs_mod/ui/framework/elements/UIScrollView")) scrollView[0] = true;
                            super.visitTypeInsn(opcode, type);
                        }
                    };
                }
            }, 0);

            require(blockInside[0] && scrollView[0], "jar bytecode: dock panel uses BLOCK_INSIDE and UIScrollView");
            passed += 1;
            System.out.println("  PASS  jar UIPlacementDockPanel event propagation and scroll contract");

            /* Settings view launchStage: PlacementStage.start must precede PresetUi.closePresetOverlays. */
            byte[] viewBytes = read(jar, "com/movablecamera/client/UIPresetLibrarySettingsView.class");
            final boolean[] launchOrderOk = {false};
            final boolean[] stageStartSeen = {false};

            new ClassReader(viewBytes).accept(new ClassVisitor(Opcodes.ASM9)
            {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions)
                {
                    if (!name.equals("launchStage")) return null;
                    return new MethodVisitor(Opcodes.ASM9)
                    {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean itf)
                        {
                            if (owner.equals("com/movablecamera/client/PlacementStage") && mName.equals("start")) stageStartSeen[0] = true;
                            if (owner.equals("com/movablecamera/client/PresetUi") && mName.equals("closePresetOverlays") && stageStartSeen[0]) launchOrderOk[0] = true;
                            super.visitMethodInsn(opcode, owner, mName, mDesc, itf);
                        }
                    };
                }
            }, 0);

            require(launchOrderOk[0], "jar bytecode: launchStage calls PlacementStage.start before closePresetOverlays");
            passed += 1;
            System.out.println("  PASS  jar UIPresetLibrarySettingsView launch-before-close order");

            /* PresetUi.applyWithOptions passes ApplyOptions.reuseCamera into ScenePresets.apply. */
            byte[] presetUiBytes = read(jar, "com/movablecamera/client/PresetUi.class");
            final boolean[] passesReuseIntoApply = {false};
            new ClassReader(presetUiBytes).accept(new ClassVisitor(Opcodes.ASM9)
            {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions)
                {
                    if (!name.equals("applyWithOptions")) return null;
                    return new MethodVisitor(Opcodes.ASM9)
                    {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean itf)
                        {
                            if (owner.equals("com/movablecamera/preset/ScenePresets") && mName.equals("apply")
                                && mDesc.contains("MovableCameraClip")) passesReuseIntoApply[0] = true;
                            super.visitMethodInsn(opcode, owner, mName, mDesc, itf);
                        }
                    };
                }
            }, 0);
            require(passesReuseIntoApply[0], "jar bytecode: applyWithOptions forwards reuseCamera to ScenePresets.apply");
            passed += 1;
            System.out.println("  PASS  jar PresetUi reuseCamera forwarding contract");
        }

        System.out.println("Jar bytecode contract check passed (" + passed + " checks) for " + jarPath);
    }

    private static byte[] read(JarFile jar, String entryName) throws Exception
    {
        JarEntry entry = jar.getJarEntry(entryName);

        if (entry == null)
        {
            return null;
        }

        try (InputStream in = jar.getInputStream(entry))
        {
            return in.readAllBytes();
        }
    }

    private static void require(boolean condition, String message)
    {
        if (!condition)
        {
            throw new AssertionError(message);
        }
    }
}
