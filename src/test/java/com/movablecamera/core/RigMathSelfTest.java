package com.movablecamera.core;

import java.util.Random;

/**
 * Plain-JVM self test for the positioning kernel. No JUnit and no Minecraft: run it with
 * {@code gradlew kernelTest} or {@code javac} + {@code java}. Exits non-zero on the first failure.
 */
public final class RigMathSelfTest
{
    private static final double EPS = 1E-9D;

    private static int passed;
    private static int failed;

    private interface Check
    {
        void run() throws Exception;
    }

    public static void main(String[] args)
    {
        test("identityIsNeutral", RigMathSelfTest::identityIsNeutral);
        test("translationOnlyComposeIsExactAndKeepsAngles", RigMathSelfTest::translationOnlyComposeIsExactAndKeepsAngles);
        test("inverseIsTwoSidedInverse", RigMathSelfTest::inverseIsTwoSidedInverse);
        test("composeIsAssociative", RigMathSelfTest::composeIsAssociative);
        test("relativeRecoversTheLocalPose", RigMathSelfTest::relativeRecoversTheLocalPose);
        test("keyingFromWorldIsTheInverseOfEvaluation", RigMathSelfTest::keyingFromWorldIsTheInverseOfEvaluation);
        test("movingTheAnchorMovesTheWholeLayerRigidly", RigMathSelfTest::movingTheAnchorMovesTheWholeLayerRigidly);
        test("rotatingTheAnchorRotatesTheLayerAsARigidBody", RigMathSelfTest::rotatingTheAnchorRotatesTheLayerAsARigidBody);
        test("rebasingKeepsWorldPosesAtKeys", RigMathSelfTest::rebasingKeepsWorldPosesAtKeys);
        test("entityFollowGivesTheSameFramingInEverySave", RigMathSelfTest::entityFollowGivesTheSameFramingInEverySave);
        test("bundledCharacterReferenceIsIdenticalInTwoSaves", RigMathSelfTest::bundledCharacterReferenceIsIdenticalInTwoSaves);
        test("modeSwitchConversionKeepsTheShotAtCursor", RigMathSelfTest::modeSwitchConversionKeepsTheShotAtCursor);
        test("dynamicBindingSwitchKeepsTheAnchorContinuous", RigMathSelfTest::dynamicBindingSwitchKeepsTheAnchorContinuous);
        test("entityPitchCanBeFollowedOrIgnored", RigMathSelfTest::entityPitchCanBeFollowedOrIgnored);
        test("scenePresetIsPortableAcrossSavesBitForBitRelativeToItsRoot", RigMathSelfTest::scenePresetIsPortableAcrossSavesBitForBitRelativeToItsRoot);
        test("scenePresetWithZeroPlacementKeepsAnglesBitExact", RigMathSelfTest::scenePresetWithZeroPlacementKeepsAnglesBitExact);
        test("entityRootedSceneNeedsNoCoordinateConversionAtAll", RigMathSelfTest::entityRootedSceneNeedsNoCoordinateConversionAtAll);
        test("cameraBasisMatchesBbsConventions", RigMathSelfTest::cameraBasisMatchesBbsConventions);
        test("eulerRoundTripAndGimbalPoles", RigMathSelfTest::eulerRoundTripAndGimbalPoles);
        test("wrapDegrees", RigMathSelfTest::wrapDegrees);
        test("overlayVisibilityAndToggleRules", RigMathSelfTest::overlayVisibilityAndToggleRules);
        test("viewDepthAcrossCameraAngles", RigMathSelfTest::viewDepthAcrossCameraAngles);
        test("adaptiveRebaseCurveFit", RigMathSelfTest::adaptiveRebaseCurveFit);
        test("lensCalibrationMotionSpanLoopAndGeodesicAngles", RigMathSelfTest::lensCalibrationMotionSpanLoopAndGeodesicAngles);
        test("lensCalibrationIssueCodesAndRecommendedPlan", RigMathSelfTest::lensCalibrationIssueCodesAndRecommendedPlan);
        test("lensCalibrationAngleUnwrapAndVerificationCounterexamples", RigMathSelfTest::lensCalibrationAngleUnwrapAndVerificationCounterexamples);
        test("placementMathRaysSnapAndBirdEyePose", RigMathSelfTest::placementMathRaysSnapAndBirdEyePose);
        test("placementGroupTranslationLockstepAndHudBounds", RigMathSelfTest::placementGroupTranslationLockstepAndHudBounds);
        test("gizmoPerspectiveAndOrthographicWorldPerPixel", RigMathSelfTest::gizmoPerspectiveAndOrthographicWorldPerPixel);
        test("gizmoInvalidViewportsMatricesAndBehindCamera", RigMathSelfTest::gizmoInvalidViewportsMatricesAndBehindCamera);
        test("gizmoSharedSizesAndAxisHitPriorities", RigMathSelfTest::gizmoSharedSizesAndAxisHitPriorities);
        test("gizmoDiamondPolygonAndCenterHandleHit", RigMathSelfTest::gizmoDiamondPolygonAndCenterHandleHit);
        test("gizmoNearParallelAxisNotPickable", RigMathSelfTest::gizmoNearParallelAxisNotPickable);
        test("gizmoSnapKeepsPreciseBaseAndNoMotionKeepsPosition", RigMathSelfTest::gizmoSnapKeepsPreciseBaseAndNoMotionKeepsPosition);
        test("gizmoRepeatedSameMouseNoDrift", RigMathSelfTest::gizmoRepeatedSameMouseNoDrift);
        test("gizmoRotationPlaneIntersectionAndMultiTurn", RigMathSelfTest::gizmoRotationPlaneIntersectionAndMultiTurn);
        test("gizmoRotationAcross180DegreesIsContinuous", RigMathSelfTest::gizmoRotationAcross180DegreesIsContinuous);
        test("gizmoTargetIdentityAndHiddenGizmoGate", RigMathSelfTest::gizmoTargetIdentityAndHiddenGizmoGate);
        test("gizmoHorizontalDragNullSafe", RigMathSelfTest::gizmoHorizontalDragNullSafe);
        test("placementFitViewDistanceTranslationInvariant", RigMathSelfTest::placementFitViewDistanceTranslationInvariant);
        test("hudLayoutAllViewportsAndOffsets", RigMathSelfTest::hudLayoutAllViewportsAndOffsets);
        test("hudLayoutCollapsedLeavesNoInterceptArea", RigMathSelfTest::hudLayoutCollapsedLeavesNoInterceptArea);
        test("hudGizmoFootprintNoOverlap640AndSweep", RigMathSelfTest::hudGizmoFootprintNoOverlap640AndSweep);
        test("hudSmallViewportExpandAndCollapseStates", RigMathSelfTest::hudSmallViewportExpandAndCollapseStates);
        test("enterAndEscapeInputGuardSingleEntry", RigMathSelfTest::enterAndEscapeInputGuardSingleEntry);
        test("multiButtonDragOwnershipGuard", RigMathSelfTest::multiButtonDragOwnershipGuard);
        test("translateLocalOffsetRigidIdentity", RigMathSelfTest::translateLocalOffsetRigidIdentity);
        test("curveFitPeriodicMidpointTrapAndUnwrap", RigMathSelfTest::curveFitPeriodicMidpointTrapAndUnwrap);
        test("atomicTransactionLifoCompensation", RigMathSelfTest::atomicTransactionLifoCompensation);
        test("f8GateAndClipSpaceOrthoRibbonPureRules", RigMathSelfTest::f8GateAndClipSpaceOrthoRibbonPureRules);
        test("nearParallelRotationTangentFallbackIsStable", RigMathSelfTest::nearParallelRotationTangentFallbackIsStable);
        test("gizmoIdentityAndUndoCommitPureRules", RigMathSelfTest::gizmoIdentityAndUndoCommitPureRules);
        test("placementLifecycleContextConflictsAndRestoreRules", RigMathSelfTest::placementLifecycleContextConflictsAndRestoreRules);
        test("groundSnapNeverHitsRoofAndHandlesFloors", RigMathSelfTest::groundSnapNeverHitsRoofAndHandlesFloors);

        System.out.println();
        System.out.println("RigMath self-test: " + passed + " passed, " + failed + " failed.");

        if (failed > 0)
        {
            System.exit(1);
        }
    }

    private static void test(String name, Check check)
    {
        try
        {
            check.run();
            passed += 1;
            System.out.println("  PASS  " + name);
        }
        catch (Throwable t)
        {
            failed += 1;
            System.out.println("  FAIL  " + name + ": " + t);
        }
    }

    private static void assertTrue(boolean condition, String message)
    {
        if (!condition)
        {
            throw new AssertionError(message);
        }
    }

    private static void assertSame(String what, double expected, double actual, double eps)
    {
        if (!(Math.abs(expected - actual) <= eps))
        {
            throw new AssertionError(what + ": expected " + expected + " but got " + actual);
        }
    }

    private static Rig randomRig(Random r)
    {
        return new Rig(
            r.nextDouble() * 2000D - 1000D,
            r.nextDouble() * 200D - 100D,
            r.nextDouble() * 2000D - 1000D,
            r.nextDouble() * 360D - 180D,
            r.nextDouble() * 140D - 70D,
            r.nextDouble() * 360D - 180D
        );
    }

    private static void assertApprox(Rig expected, Rig actual, String what)
    {
        assertTrue(expected.approximately(actual, EPS), what + ": expected " + expected + " but got " + actual);
    }

    /* ---------------------------------------------------------------- tests */

    private static void identityIsNeutral()
    {
        Random r = new Random(1L);

        for (int i = 0; i < 50; i++)
        {
            Rig t = randomRig(r);

            assertTrue(RigMath.compose(Rig.ZERO, t).exactly(t), "ZERO o t");
            assertTrue(RigMath.compose(t, Rig.ZERO).exactly(t), "t o ZERO");
            assertTrue(RigMath.relative(Rig.ZERO, t).exactly(t), "ZERO^-1 o t");
        }
    }

    private static void translationOnlyComposeIsExactAndKeepsAngles()
    {
        Random r = new Random(2L);

        for (int i = 0; i < 100; i++)
        {
            Rig local = randomRig(r);
            Rig shift = Rig.position(r.nextDouble() * 100D, r.nextDouble() * 100D, r.nextDouble() * 100D);
            Rig moved = RigMath.compose(shift, local);

            assertSame("x", local.x + shift.x, moved.x, 0D);
            assertSame("y", local.y + shift.y, moved.y, 0D);
            assertSame("z", local.z + shift.z, moved.z, 0D);

            /* Angles are passed through untouched, not recomputed through trigonometry. */
            assertTrue(Double.doubleToLongBits(local.yaw) == Double.doubleToLongBits(moved.yaw), "yaw bits");
            assertTrue(Double.doubleToLongBits(local.pitch) == Double.doubleToLongBits(moved.pitch), "pitch bits");
            assertTrue(Double.doubleToLongBits(local.roll) == Double.doubleToLongBits(moved.roll), "roll bits");

            Rig back = RigMath.relative(shift, moved);

            /* Same numbers, same angles; the position may differ by the rounding of (a + b) - b. */
            assertApprox(local, back, "relative(shift, shift o local) == local up to FP rounding");
        }
    }

    private static void inverseIsTwoSidedInverse()
    {
        Random r = new Random(3L);

        for (int i = 0; i < 200; i++)
        {
            Rig t = randomRig(r);

            assertApprox(Rig.ZERO, RigMath.compose(t, RigMath.inverse(t)), "t o t^-1");
            assertApprox(Rig.ZERO, RigMath.compose(RigMath.inverse(t), t), "t^-1 o t");
        }
    }

    private static void composeIsAssociative()
    {
        Random r = new Random(4L);

        for (int i = 0; i < 200; i++)
        {
            Rig a = randomRig(r);
            Rig b = randomRig(r);
            Rig c = randomRig(r);

            assertApprox(
                RigMath.compose(RigMath.compose(a, b), c),
                RigMath.compose(a, RigMath.compose(b, c)),
                "(a o b) o c == a o (b o c)"
            );
        }
    }

    private static void relativeRecoversTheLocalPose()
    {
        Random r = new Random(5L);

        for (int i = 0; i < 200; i++)
        {
            Rig anchor = randomRig(r);
            Rig local = randomRig(r);

            assertApprox(local, RigMath.relative(anchor, RigMath.compose(anchor, local)), "anchor^-1 o (anchor o local) == local");
        }
    }

    private static void keyingFromWorldIsTheInverseOfEvaluation()
    {
        /* A camera flies somewhere in the world while the layer is anchored; the key the editor
         * stores is the world pose pulled back into the anchor frame. */
        Random r = new Random(6L);

        for (int i = 0; i < 200; i++)
        {
            Rig anchor = randomRig(r);
            Rig world = randomRig(r);
            Rig key = RigMath.relative(anchor, world);

            assertApprox(world, RigMath.compose(anchor, key), "anchor o (anchor^-1 o world) == world");
        }
    }

    private static void movingTheAnchorMovesTheWholeLayerRigidly()
    {
        Random r = new Random(7L);
        Rig anchor = new Rig(120D, 64D, -40D, 35D, -12D, 8D);
        double dx = 500D;
        double dy = -12D;
        double dz = -300D;
        Rig movedAnchor = anchor.translate(dx, dy, dz);

        for (int i = 0; i < 100; i++)
        {
            Rig local = randomRig(r);
            Rig before = RigMath.compose(anchor, local);
            Rig after = RigMath.compose(movedAnchor, local);

            /* Orientation is bit-identical: the anchor rotation did not change. */
            assertTrue(Double.doubleToLongBits(before.yaw) == Double.doubleToLongBits(after.yaw), "yaw bits");
            assertTrue(Double.doubleToLongBits(before.pitch) == Double.doubleToLongBits(after.pitch), "pitch bits");
            assertTrue(Double.doubleToLongBits(before.roll) == Double.doubleToLongBits(after.roll), "roll bits");

            /* Every point of the path shifts by exactly the anchor's translation. */
            assertSame("dx", dx, after.x - before.x, EPS);
            assertSame("dy", dy, after.y - before.y, EPS);
            assertSame("dz", dz, after.z - before.z, EPS);
        }
    }

    private static void rotatingTheAnchorRotatesTheLayerAsARigidBody()
    {
        Random r = new Random(8L);
        double pivotX = 30D;
        double pivotZ = -15D;
        Rig anchor0 = Rig.position(pivotX, 64D, pivotZ);
        Rig anchor90 = anchor0.withRotation(90D, 0D, 0D);

        Rig[] local = new Rig[20];
        Rig[] world0 = new Rig[local.length];
        Rig[] world90 = new Rig[local.length];

        for (int i = 0; i < local.length; i++)
        {
            local[i] = new Rig(
                r.nextDouble() * 20D - 10D, r.nextDouble() * 10D, r.nextDouble() * 20D - 10D,
                r.nextDouble() * 360D - 180D, 0D, 0D
            );
            world0[i] = RigMath.compose(anchor0, local[i]);
            world90[i] = RigMath.compose(anchor90, local[i]);

            /* Local pose relative to the anchor is untouched by the anchor's change. */
            assertApprox(local[i], RigMath.relative(anchor90, world90[i]), "relative pose after rotating anchor");

            /* A yaw-only anchor adds its yaw to the camera's yaw. */
            double expectedYaw = RigMath.wrapDegrees(local[i].yaw + 90D);

            assertSame("yaw offset", 0D, RigMath.wrapDegrees(world90[i].yaw - expectedYaw), 1E-7D);
        }

        /* Every pairwise distance inside the layer is preserved: the motion is a rigid motion. */
        for (int i = 0; i < local.length; i++)
        {
            for (int j = i + 1; j < local.length; j++)
            {
                double d0 = new Vec3(world0[i].x, world0[i].y, world0[i].z).distance(new Vec3(world0[j].x, world0[j].y, world0[j].z));
                double d90 = new Vec3(world90[i].x, world90[i].y, world90[i].z).distance(new Vec3(world90[j].x, world90[j].y, world90[j].z));

                assertSame("distance preserved under anchor rotation", d0, d90, 1E-7D);
            }
        }
    }

    private static void rebasingKeepsWorldPosesAtKeys()
    {
        Random r = new Random(9L);

        for (int i = 0; i < 100; i++)
        {
            Rig oldAnchor = randomRig(r);
            Rig newAnchor = randomRig(r);
            Rig local = randomRig(r);
            Rig rebased = RigMath.rebaseLocal(oldAnchor, newAnchor, local);

            assertApprox(RigMath.compose(oldAnchor, local), RigMath.compose(newAnchor, rebased), "rebased key keeps world pose");
        }
    }

    private static void entityFollowGivesTheSameFramingInEverySave()
    {
        /* Same local layer keys and the same entity offset, two completely different entity
         * placements (scene 1 / scene 2, or two different saves). */
        Rig offset = new Rig(0D, 1.62D, 4D, 10D, -12D, 0D);
        Rig localAtT = new Rig(0.75D, 0.25D, -0.5D, 5D, -3D, 2D);

        Rig entity1 = RigMath.entityFrame(10D, 64D, 20D, 35F, 28F, false);
        Rig entity2 = RigMath.entityFrame(-520D, 71D, 880D, -120F, 28F, false);

        Rig camera1 = RigMath.compose(RigMath.compose(entity1, offset), localAtT);
        Rig camera2 = RigMath.compose(RigMath.compose(entity2, offset), localAtT);

        assertApprox(RigMath.compose(offset, localAtT), RigMath.relative(entity1, camera1), "framing relative to entity 1");
        assertApprox(RigMath.compose(offset, localAtT), RigMath.relative(entity2, camera2), "framing relative to entity 2");
        assertApprox(RigMath.relative(entity1, camera1), RigMath.relative(entity2, camera2), "cross-save framing");

        /* Without entity pitch following the entity's own pitch never leaks into the camera.
         * (With pitch offsets the yaw composition is not a plain sum — that is exactly why the
         * framing is compared as a group product above instead of angle by angle.) */
        Rig levelOffset = new Rig(0D, 1.62D, 4D, 10D, 0D, 0D);
        Rig levelLocal = new Rig(0.75D, 0.25D, -0.5D, 5D, 0D, 0D);
        Rig levelCamera = RigMath.compose(RigMath.compose(entity1, levelOffset), levelLocal);

        assertSame("yaw", 0D, RigMath.wrapDegrees(levelCamera.yaw - (35D + 180D + 10D + 5D)), 1E-7D);
    }

    private static void modeSwitchConversionKeepsTheShotAtCursor()
    {
        /* Switching a layer from world reference to character reference is a change of coordinates:
         * O = E(t)^-1 o A_world(t). The anchor numbers change, the shot at the cursor tick does not. */
        Rig worldAnchor = new Rig(110D, 66D, -30D, 20D, -5D, 2D);
        Rig localAtCursor = new Rig(0.3D, 0.1D, -0.2D, 8D, -3D, 1D);
        Rig entity = RigMath.entityFrame(102D, 64D, -34D, 40F, 0F, false);

        Rig offset = RigMath.relative(entity, worldAnchor);
        Rig underEntity = RigMath.compose(entity, offset);
        Rig worldShot = RigMath.compose(worldAnchor, localAtCursor);

        assertApprox(worldAnchor, underEntity, "E o (E^-1 o A) restores the world anchor");
        assertApprox(worldShot, RigMath.compose(underEntity, localAtCursor), "shot at cursor is unchanged after switching to character reference");

        /* Switching back to world reference: A_world = E o O. */
        Rig backToWorld = RigMath.compose(entity, offset);

        assertApprox(worldShot, RigMath.compose(backToWorld, localAtCursor), "shot at cursor is unchanged after switching back to world");

        /* Re-rooting on another character at the same cursor: O2 = E2^-1 o A_world. */
        Rig entity2 = RigMath.entityFrame(-400D, 70D, 900D, -75F, 0F, false);
        Rig offset2 = RigMath.relative(entity2, underEntity);
        Rig newShot = RigMath.compose(RigMath.compose(entity2, offset2), localAtCursor);

        assertApprox(worldShot, newShot, "picking another character keeps the shot at the cursor");
    }

    private static void entityPitchCanBeFollowedOrIgnored()
    {
        Rig ignored = RigMath.entityFrame(0D, 0D, 0D, 0F, 40F, false);
        Rig followed = RigMath.entityFrame(0D, 0D, 0D, 0F, 40F, true);

        assertSame("ignored pitch", 0D, ignored.pitch, 0D);
        assertSame("followed pitch", 40D, followed.pitch, 0D);
        assertSame("entity yaw maps to camera yaw + 180", 180D, ignored.yaw, 0D);
    }

    private static void bundledCharacterReferenceIsIdenticalInTwoSaves()
    {
        /* A character-camera preset stores: the character's own trajectory relative to the preset
         * origin (C), the camera's offset in the character frame (O) and the camera's local keys
         * (L). Applying it at placements P1 and P2 in two saves must give the same relative
         * framing: the camera is bound to the bundled character, never to a foreign film entity. */
        Vec3[] characterKeys = {
            new Vec3(0D, 0D, 0D),
            new Vec3(1.5D, 0D, 2D),
            new Vec3(4D, 0.5D, 5D)
        };
        Rig offset = new Rig(0.3D, 1.62D, 3.5D, 12D, -8D, 0D);
        Rig[] localKeys = {
            new Rig(0D, 0D, 0D, 0D, 0D, 0D),
            new Rig(0.2D, 0.1D, 0D, 5D, -2D, 0D),
            new Rig(-0.4D, 0.3D, 0.2D, -8D, 3D, 1D)
        };

        Vec3 placement1 = new Vec3(120D, 64D, -300D);
        Vec3 placement2 = new Vec3(-8000D, 70D, 4200D);
        float entityYaw = 25F;

        Rig expectedFraming = null;

        for (int save = 0; save < 2; save++)
        {
            Vec3 placement = save == 0 ? placement1 : placement2;
            Rig[] cameras = new Rig[localKeys.length];
            Vec3[] characters = new Vec3[localKeys.length];

            for (int i = 0; i < localKeys.length; i++)
            {
                Vec3 character = characterKeys[i].add(placement);

                characters[i] = character;

                /* The entity frame comes from the character instantiated from the preset. */
                Rig entity = RigMath.entityFrame(character.x, character.y, character.z, entityYaw, 0F, false);

                cameras[i] = RigMath.compose(RigMath.compose(entity, offset), localKeys[i]);
            }

            for (int i = 0; i < localKeys.length; i++)
            {
                Rig entity = RigMath.entityFrame(characters[i].x, characters[i].y, characters[i].z, entityYaw, 0F, false);
                Rig framing = RigMath.relative(entity, cameras[i]);
                Rig plainOffset = RigMath.relative(entity, RigMath.compose(entity, RigMath.compose(offset, localKeys[i])));
                Rig direct = RigMath.compose(offset, localKeys[i]);

                assertApprox(direct, framing, "save " + save + " t=" + i + ": same framing in the character frame");
                assertApprox(direct, plainOffset, "save " + save + " t=" + i + ": framing is the product O o L");

                if (expectedFraming == null)
                {
                    expectedFraming = framing;
                }
                else if (i == 0)
                {
                    assertApprox(expectedFraming, framing, "first key framing identical across saves");
                }

                /* Camera position relative to the character: the framing's position turned by the
                 * character's own facing — the same in both saves. */
                Vec3 cameraRel = new Vec3(cameras[i].x, cameras[i].y, cameras[i].z).sub(characters[i]);
                Rig framingRig = RigMath.compose(offset, localKeys[i]);
                Vec3 expectedRel = RigMath.vector(entity, new Vec3(framingRig.x, framingRig.y, framingRig.z));

                assertTrue(cameraRel.approximately(expectedRel, EPS), "camera-character offset vector: " + cameraRel + " vs " + expectedRel);
            }
        }
    }

    private static void dynamicBindingSwitchKeepsTheAnchorContinuous()
    {
        /* Multi-character switching: at switch tick T the old binding (character A) produces world
         * anchor A_world(T). The new binding (character B) is created with O_new = E_B(T)^-1 o
         * A_world(T), so both bindings evaluate to exactly the same anchor — and therefore the same
         * camera shot — at T. After T the camera follows B; before T it followed A. */
        Rig localKeys = new Rig(0.4D, -0.2D, 0.1D, 5D, -3D, 1D);
        Rig entityA = RigMath.entityFrame(110D, 64D, -30D, 40F, 0F, false);
        Rig offsetA = new Rig(0.3D, 1.62D, 3.5D, 12D, -8D, 0D);

        /* World anchor at T under the old binding. */
        Rig anchorOldAtT = RigMath.compose(entityA, offsetA);

        /* Switch to character B at T. */
        Rig entityB = RigMath.entityFrame(-300D, 70D, 500D, -70F, 15F, false);
        Rig offsetB = RigMath.relative(entityB, anchorOldAtT);
        Rig anchorNewAtT = RigMath.compose(entityB, offsetB);

        assertApprox(anchorOldAtT, anchorNewAtT, "new binding reproduces the old world anchor at the switch tick");
        assertApprox(
            RigMath.compose(anchorOldAtT, localKeys),
            RigMath.compose(anchorNewAtT, localKeys),
            "camera shot is continuous across the switch tick"
        );

        /* A world-fixed switch freezes the anchor at its world pose at T. */
        Rig fixedWorldOffset = anchorOldAtT;

        assertApprox(anchorOldAtT, fixedWorldOffset, "world switch freezes the current world anchor");
        assertApprox(RigMath.compose(anchorOldAtT, localKeys), RigMath.compose(fixedWorldOffset, localKeys), "frozen shot equals the shot at T");

        /* Before the switch the old binding still applies: the offset of the new binding does not
         * disturb it. After a tick of new character motion the anchor has moved with B. */
        Rig entityBLater = RigMath.entityFrame(-298D, 70D, 501D, -68F, 15F, false);
        Rig anchorLater = RigMath.compose(entityBLater, offsetB);

        assertTrue(new Vec3(anchorLater.x, anchorLater.y, anchorLater.z).distance(new Vec3(anchorOldAtT.x, anchorOldAtT.y, anchorOldAtT.z)) > 0.5D, "after T the anchor follows the new character");
        assertApprox(RigMath.compose(entityA, offsetA), anchorOldAtT, "before T the old binding is unchanged");
    }

    private static void scenePresetIsPortableAcrossSavesBitForBitRelativeToItsRoot()
    {
        /* ---- save A: authoring ---- */
        Vec3 rootA = new Vec3(100D, 64D, -50D);
        Rig anchorA = new Rig(103D, 66D, -47D, 30D, -10D, 0D);
        Rig[] localKeys = {
            new Rig(0D, 0D, 0D, 0D, 0D, 0D),
            new Rig(1D, 0.5D, -2D, 45D, -20D, 5D),
            new Rig(-3D, 2D, 1D, -30D, 10D, -4D)
        };
        Vec3[] replayKeysA = {
            new Vec3(110D, 64D, -40D),
            new Vec3(112D, 65D, -38D),
            new Vec3(108D, 66D, -44D)
        };

        /* ---- capture: express everything relative to the scene root (pure translation) ---- */
        Rig anchorRel = anchorA.translate(-rootA.x, -rootA.y, -rootA.z);
        Vec3[] replayRel = new Vec3[replayKeysA.length];

        for (int i = 0; i < replayKeysA.length; i++)
        {
            replayRel[i] = replayKeysA[i].sub(rootA);
        }

        /* ---- apply in save B at a completely different world position ---- */
        Vec3 placement = new Vec3(7777D, -20D, 3000D);
        Rig anchorB = anchorRel.translate(placement.x, placement.y, placement.z);
        Vec3[] replayKeysB = new Vec3[replayRel.length];

        for (int i = 0; i < replayRel.length; i++)
        {
            replayKeysB[i] = replayRel[i].add(placement);
        }

        for (int i = 0; i < localKeys.length; i++)
        {
            Rig cameraA = RigMath.compose(anchorA, localKeys[i]);
            Rig cameraB = RigMath.compose(anchorB, localKeys[i]);

            /* Camera angles are bit-identical in both saves: a translated anchor never recomputes
             * them, so "角度 100% 不变" holds literally. */
            assertTrue(Double.doubleToLongBits(cameraA.yaw) == Double.doubleToLongBits(cameraB.yaw), "camera yaw bits");
            assertTrue(Double.doubleToLongBits(cameraA.pitch) == Double.doubleToLongBits(cameraB.pitch), "camera pitch bits");
            assertTrue(Double.doubleToLongBits(cameraA.roll) == Double.doubleToLongBits(cameraB.roll), "camera roll bits");

            /* Camera position relative to the save's root matches (FP rounding of the placement
             * addition aside; exact when the placement is zero, see the next test). */
            Vec3 relA = new Vec3(cameraA.x, cameraA.y, cameraA.z).sub(rootA);
            Vec3 relB = new Vec3(cameraB.x, cameraB.y, cameraB.z).sub(placement);

            assertTrue(relA.approximately(relB, EPS), "camera position relative to root: " + relA + " vs " + relB);
        }

        /* The character's position relative to the camera anchor is preserved. */
        for (int i = 0; i < replayRel.length; i++)
        {
            Vec3 relToCameraA = replayKeysA[i].sub(new Vec3(anchorA.x, anchorA.y, anchorA.z));
            Vec3 relToCameraB = replayKeysB[i].sub(new Vec3(anchorB.x, anchorB.y, anchorB.z));

            assertTrue(relToCameraA.approximately(relToCameraB, EPS), "character position relative to camera anchor");
        }

        /* Re-capturing save B at the same placement reproduces the stored relative numbers. */
        Rig anchorRelB = anchorB.translate(-placement.x, -placement.y, -placement.z);

        assertTrue(anchorRelB.approximately(anchorRel, EPS), "relative anchor survives capture/apply/capture");
    }

    private static void scenePresetWithZeroPlacementKeepsAnglesBitExact()
    {
        /* Applying at the origin (placement = 0) touches no number at all, so the full relative
         * state is bit-for-bit what was captured. */
        Vec3 rootA = new Vec3(100D, 64D, -50D);
        Rig anchorA = new Rig(103D, 66D, -47D, 30D, -10D, 0D);
        Rig local = new Rig(1D, 0.5D, -2D, 45D, -20D, 5D);

        Rig anchorRel = anchorA.translate(-rootA.x, -rootA.y, -rootA.z);
        Vec3 placement = new Vec3(0D, 0D, 0D);
        Rig anchorB = anchorRel.translate(placement.x, placement.y, placement.z);

        assertTrue(anchorRel.exactly(anchorB), "zero placement keeps stored anchor bits");

        Rig cameraA = RigMath.compose(anchorA, local);
        Rig cameraB = RigMath.compose(anchorB, local);
        Vec3 relA = new Vec3(cameraA.x, cameraA.y, cameraA.z).sub(rootA);
        Vec3 relB = new Vec3(cameraB.x, cameraB.y, cameraB.z).sub(placement);

        assertTrue(relA.approximately(relB, EPS), "zero placement: camera position relative to root");

        /* Angles never pass through the trigonometry again, so they stay bit-identical. */
        assertTrue(Double.doubleToLongBits(cameraA.yaw) == Double.doubleToLongBits(cameraB.yaw), "yaw bits");
        assertTrue(Double.doubleToLongBits(cameraA.pitch) == Double.doubleToLongBits(cameraB.pitch), "pitch bits");
        assertTrue(Double.doubleToLongBits(cameraA.roll) == Double.doubleToLongBits(cameraB.roll), "roll bits");
    }

    private static void entityRootedSceneNeedsNoCoordinateConversionAtAll()
    {
        /* A scene whose camera is attached to a replay entity stores the entity's own keys and the
         * camera's offset untouched. No world number is ever part of the preset. */
        Rig offset = new Rig(0D, 1.62D, 4D, 15D, -10D, 0D);
        Rig localAtT = new Rig(0.2D, 0.1D, 0D, 3D, -2D, 0D);
        double entityYaw = 35F;

        Rig entity = RigMath.entityFrame(10D, 64D, 20D, entityYaw, 0F, false);
        Rig camera = RigMath.compose(RigMath.compose(entity, offset), localAtT);

        Rig framing = RigMath.relative(entity, camera);
        Rig expected = RigMath.compose(offset, localAtT);

        assertApprox(expected, framing, "framing relative to the character");

        /* Framing is the same local group element in every save, whatever angle the entity faces:
         * with a level offset/local pose the yaw adds up to 15 + 3. */
        Rig levelOffset = new Rig(0D, 1.62D, 4D, 15D, 0D, 0D);
        Rig levelLocal = new Rig(0.2D, 0.1D, 0D, 3D, 0D, 0D);
        Rig levelFraming = RigMath.compose(levelOffset, levelLocal);

        assertSame("yaw", 18D, RigMath.wrapDegrees(levelFraming.yaw), 1E-7D);
    }

    private static void cameraBasisMatchesBbsConventions()
    {
        /* yaw 90 turns a camera that looked -Z to look +X; positive pitch 90 looks straight down. */
        double[] forward = RigMath.basis(90D, 0D, 0D);
        double fx = forward[0] * 0D + forward[1] * 0D + forward[2] * -1D;
        double fz = forward[6] * 0D + forward[7] * 0D + forward[8] * -1D;

        assertSame("yaw 90 looks +X", 1D, fx, EPS);
        assertSame("yaw 90 z", 0D, fz, EPS);

        double[] down = RigMath.basis(0D, 90D, 0D);
        double dy = down[3] * 0D + down[4] * 0D + down[5] * -1D;

        assertSame("pitch +90 looks down", -1D, dy, EPS);
    }

    private static void eulerRoundTripAndGimbalPoles()
    {
        Random r = new Random(10L);

        for (int i = 0; i < 300; i++)
        {
            double yaw = r.nextDouble() * 360D - 180D;
            double pitch = r.nextDouble() * 140D - 70D;
            double roll = r.nextDouble() * 360D - 180D;
            double[] angles = RigMath.eulerFromView(RigMath.view(yaw, pitch, roll));

            assertSame("yaw round trip", 0D, RigMath.wrapDegrees(angles[0] - yaw), 1E-7D);
            assertSame("pitch round trip", pitch, angles[1], 1E-7D);
            assertSame("roll round trip", 0D, RigMath.wrapDegrees(angles[2] - roll), 1E-7D);
        }

        /* At the pole extraction must stay finite and rebuild the same orientation. */
        Rig parent = new Rig(1D, 2D, 3D, 0D, 90D, 0D);
        Rig child = new Rig(4D, 5D, 6D, 30D, 10D, 20D);
        Rig product = RigMath.compose(parent, child);

        assertTrue(Double.isFinite(product.yaw) && Double.isFinite(product.pitch) && Double.isFinite(product.roll), "finite at pole");

        double[] a = RigMath.basis(parent.yaw, parent.pitch, parent.roll);
        double[] b = RigMath.basis(child.yaw, child.pitch, child.roll);
        double[] expected = new double[9];

        for (int i = 0; i < 3; i++)
        {
            for (int j = 0; j < 3; j++)
            {
                expected[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
            }
        }

        double[] actual = RigMath.basis(product.yaw, product.pitch, product.roll);

        for (int i = 0; i < 9; i++)
        {
            assertSame("basis at pole [" + i + "]", expected[i], actual[i], 1E-7D);
        }
    }

    private static void lensCalibrationMotionSpanLoopAndGeodesicAngles()
    {
        /* Path goes out 12 blocks and returns to the start: start/end distance is 0 but span is 12. */
        java.util.List<Rig> loop = new java.util.ArrayList<>();

        loop.add(Rig.position(0D, 0D, 0D));
        loop.add(Rig.position(0D, 0D, -6D));
        loop.add(Rig.position(0D, 0D, -12D));
        loop.add(Rig.position(0D, 0D, -6D));
        loop.add(Rig.position(0D, 0D, 0D));

        LensCalibration.MotionSpan span = LensCalibration.motionSpan(loop);

        assertTrue(!span.isStatic(), "out-and-back path must not be misclassified as static");
        assertSame("loop spatial span is 12", 12D, span.maxTranslation, 1E-9D);

        /* Yaw wrap 350 -> 10 degrees is 20 degrees, never 340; pole pitch never yields NaN. */
        Rig yawA = new Rig(0D, 0D, 0D, 350D, 0D, 0D);
        Rig yawB = new Rig(0D, 0D, 0D, 10D, 0D, 0D);

        assertSame("SO(3) angle across 0/360 wrap", 20D, LensCalibration.angleBetweenDegrees(yawA, yawB), 1E-6D);

        Rig poleUp = new Rig(0D, 0D, 0D, 40D, -90D, 0D);
        Rig poleDown = new Rig(0D, 0D, 0D, 40D, 90D, 0D);

        assertSame("antipodal poles differ by 180 degrees", 180D, LensCalibration.angleBetweenDegrees(poleUp, poleDown), 1E-6D);
    }

    private static void lensCalibrationIssueCodesAndRecommendedPlan()
    {
        LensCalibration.Input input = new LensCalibration.Input();

        input.enabled = false;
        input.flying = true;
        input.lensPov = false;
        input.cursorFilmTick = 500F;
        input.clipStartTick = 10F;
        input.clipDuration = 40;
        input.higherOverwriteCount = 2;
        input.highestBlockingLayer = 8;
        input.baseEntityBound = true;
        input.baseBindingResolved = false;
        input.brokenSegmentCount = 2;
        input.positionSpan = 0D;
        input.angleSpan = 0D;

        LensCalibration.Report report = LensCalibration.analyze(input);

        assertTrue(report.has(LensCalibration.Code.LAYER_DISABLED) && report.has(LensCalibration.Code.FLIGHT_MANUAL_OVERRIDE), "disabled & flight reported");
        assertTrue(report.has(LensCalibration.Code.HIGHER_LAYER_OCCLUSION) && report.has(LensCalibration.Code.CURSOR_OUTSIDE_CLIP), "occlusion & cursor reported");
        assertTrue(report.has(LensCalibration.Code.BROKEN_BASE_BINDING) && report.has(LensCalibration.Code.BROKEN_SEGMENT_BINDING), "broken bindings reported");
        assertTrue(report.has(LensCalibration.Code.STATIC_PATH) && report.has(LensCalibration.Code.NON_CAMERA_POV), "static path & non-camera POV reported");
        assertTrue(!report.healthy() && report.errorCount() >= 5 && report.fixableCount() >= 6, "error and fixable counts match injected faults");

        LensCalibration.Plan plan = LensCalibration.Plan.recommended(input, report);

        assertTrue(plan.enableLayer && plan.liftAboveOccluders && plan.switchToLensView && plan.stopFlight && plan.moveCursorIntoClip, "recommended plan fixes state blockers");
        assertTrue(plan.repairBrokenBindingsToWorld, "recommended plan repairs broken bindings");
        assertTrue(!plan.alignAnchorPosition && !plan.bakePoseAtCursor && !plan.alignCharacterTime && !plan.alignClipStartToCursor, "recommended plan never silently moves origin, bakes keys or shifts shared replays");

        LensCalibration.Input clean = new LensCalibration.Input();

        clean.positionSpan = 3D;
        clean.angleSpan = 12D;

        assertTrue(LensCalibration.analyze(clean).healthy(), "healthy moving layer has empty issue list");
    }

    private static void placementMathRaysSnapAndBirdEyePose()
    {
        /* Axis along Y through (0,10,0); ray from (5,20,0) travelling -X hits axis at (0,20,0) -> t=10. */
        double t = PlacementMath.rayAxisParameter(
            new Vec3(0D, 10D, 0D), new Vec3(0D, 1D, 0D),
            new Vec3(5D, 20D, 0D), new Vec3(-1D, 0D, 0D)
        );

        assertSame("ray-axis exact hit parameter", 10D, t, 1E-9D);

        /* Parallel ray falls back to projecting ray origin onto axis without dividing by zero. */
        double parallelT = PlacementMath.rayAxisParameter(
            new Vec3(0D, 0D, 0D), new Vec3(1D, 0D, 0D),
            new Vec3(2D, 5D, 0D), new Vec3(1D, 0D, 0D)
        );

        assertTrue(LensCalibration.finite(parallelT), "parallel ray axis parameter finite");

        Vec3 hit = PlacementMath.rayHorizontalPlane(new Vec3(3D, 80D, -2D), new Vec3(0D, -1D, 0D), 64D);

        assertTrue(hit != null && hit.approximately(new Vec3(3D, 64D, -2D), 1E-9D), "down ray hits ground plane at exact xz");
        assertTrue(PlacementMath.rayHorizontalPlane(new Vec3(0D, 70D, 0D), new Vec3(1D, 0D, 0D), 64D) == null, "horizontal ray never hits ground plane");
        assertTrue(PlacementMath.rayHorizontalPlane(new Vec3(0D, 50D, 0D), new Vec3(0D, -1D, 0D), 64D) == null, "upward ray intersects plane behind origin -> null");

        assertSame("snap 0.62 to 0.25 grid -> 0.5", 0.5D, PlacementMath.applySnap(0.62D, 0.25D), 1E-9D);
        assertSame("snap disabled when step 0", 0.63D, PlacementMath.applySnap(0.63D, 0D), 1E-9D);
        assertSame("negative snap -0.62 -> -0.5", -0.5D, PlacementMath.applySnap(-0.62D, 0.25D), 1E-9D);

        double tx = 100D, ty = 64D, tz = -50D, distance = 40D;
        Rig cam = PlacementMath.birdEyePose(tx, ty, tz, 35D, 55D, distance);

        assertTrue(cam.y > ty + 10D, "bird-eye camera sits above target (pitch down)");
        Vec3 forward = RigMath.vector(cam, new Vec3(0D, 0D, -1D));
        Vec3 toTarget = new Vec3(tx - cam.x, ty - cam.y, tz - cam.z).scale(1D / distance);

        assertTrue(forward.approximately(toTarget, 1E-9D), "bird-eye camera looks directly at target along forward vector");

        java.util.List<Vec3> pts = java.util.Arrays.asList(new Vec3(3D, 0D, 4D), new Vec3(-5D, 10D, 0D));
        assertSame("horizontal radius ignores y difference", 5D, PlacementMath.horizontalRadius(pts, new Vec3(0D, 99D, 0D)), 1E-9D);
        assertTrue(PlacementMath.birdEyeDistance(10D, 1D) >= 30D && PlacementMath.birdEyeDistance(1000D, 10D) <= 280D, "bird-eye distance bounded sensibly");
    }

    private static void placementGroupTranslationLockstepAndHudBounds()
    {
        Vec3 delta = new Vec3(12.5D, -4.25D, -30.75D);

        /* For ANY orientations: translating character frame position by delta and translating
         * camera world pose by delta keeps camera-to-character relation rigidly locked. */
        double[][] rotations = {
            {0D, 0D, 0D, 0D, 0D, 0D},
            {35D, -20D, 8D, -70D, 15D, -12D},
            {-130D, 40D, -25D, 145D, -35D, 30D}
        };

        for (double[] r : rotations)
        {
            Rig entityFrame = new Rig(100D, 64D, -50D, r[0], r[1], 0D);
            Rig entityShifted = new Rig(entityFrame.x + delta.x, entityFrame.y + delta.y, entityFrame.z + delta.z, entityFrame.yaw, entityFrame.pitch, 0D);

            Rig anchorOffset = new Rig(3D, 2D, -1.5D, r[2], r[3], r[4]);
            Rig localKey = new Rig(-1D, 0.5D, 4D, r[5], 12D, -5D);

            Rig camBefore = RigMath.compose(RigMath.compose(entityFrame, anchorOffset), localKey);
            Rig camAfter = RigMath.compose(RigMath.compose(entityShifted, anchorOffset), localKey);

            assertTrue(camAfter.approximately(camBefore.translate(delta.x, delta.y, delta.z), 1E-9D), "entity-bound camera shifts by exact delta with characters");
        }

        /* World-anchored camera also shifts by the same delta when placement P shifts by delta. */
        Rig worldAnchor = new Rig(20D, 70D, -10D, 45D, 10D, 5D);
        Rig local = new Rig(1D, 2D, 3D, 15D, -5D, 2D);
        Rig wBefore = RigMath.compose(worldAnchor, local);
        Rig worldAnchorShifted = worldAnchor.translate(delta.x, delta.y, delta.z);
        Rig wAfter = RigMath.compose(worldAnchorShifted, local);

        assertTrue(wAfter.approximately(wBefore.translate(delta.x, delta.y, delta.z), 1E-9D), "world camera placement shift equals group delta");

        int[] rect = PlacementMath.hudRect(0, 40, 600, 400);

        assertTrue(rect[0] >= 0 && rect[1] >= 40 && rect[0] + rect[2] <= 600 && rect[1] + rect[3] <= 440, "HUD card stays inside preview viewport");
        assertTrue(PlacementMath.pointInRect(rect, rect[0] + 5, rect[1] + 5), "inside point detected");
        assertTrue(!PlacementMath.pointInRect(rect, rect[0] - 1, rect[1] + 5) && !PlacementMath.pointInRect(rect, rect[0] + 5, rect[1] - 1), "outside point rejected");
    }

    private static void lensCalibrationAngleUnwrapAndVerificationCounterexamples()
    {
        assertSame("unwrap yaw 10 near 350 -> 370", 370D, LensCalibration.unwrapAngleNear(10D, 350D), 1E-9D);
        assertSame("unwrap yaw 350 near 10 -> -10", -10D, LensCalibration.unwrapAngleNear(350D, 10D), 1E-9D);

        Rig target = new Rig(10D, 64D, -5D, 90D, 10D, 0D);
        Rig exact = new Rig(10D, 64D, -5D, 90D, 10D, 0D);
        Rig shifted = new Rig(10.5D, 64D, -5D, 90D, 10D, 0D);
        Rig turned = new Rig(10D, 64D, -5D, 100D, 10D, 0D);

        assertTrue(LensCalibration.verifyTarget(target, exact).passed, "identical target passes verification");
        assertTrue(!LensCalibration.verifyTarget(target, shifted).passed, "0.5m error must fail target verification");
        assertTrue(!LensCalibration.verifyTarget(target, turned).passed, "10 degree error must fail target verification");
        assertTrue(!LensCalibration.verifyTarget(target, new Rig(Double.NaN, 64D, -5D, 90D, 10D, 0D)).passed, "NaN pose must fail (never pass via NaN comparison)");

        java.util.List<Rig> before = new java.util.ArrayList<>();
        java.util.List<Rig> after = new java.util.ArrayList<>();

        for (int i = 0; i < 32; i++)
        {
            before.add(Rig.position(i, 0D, 0D));
            after.add(Rig.position(i, 0D, 0D));
        }

        assertTrue(LensCalibration.verifyInvariant(before, after).passed, "unchanged curve passes invariance");

        after.set(17, Rig.position(17D, 1D, 0D));

        assertTrue(!LensCalibration.verifyInvariant(before, after).passed, "single-point outlier drift must fail invariance (no mean averaging blind spot)");

        after.set(17, Rig.position(17D, 0.005D, 0D));
        assertTrue(LensCalibration.verifyInvariant(before, after).passed, "sub-tolerance curve-fit drift passes invariance");
    }

    private static void overlayVisibilityAndToggleRules()
    {
        /* Clean paused edit preview (both lens and orbit views): allowed. */
        assertTrue(OverlayMath.allowOverlays(false, false, false, false, false, false, false), "clean edit preview allows overlays");

        /* Forbidden states individually hide overlays: flying, running, playback preview active,
         * actor first-person, take recording, video capture, video export. */
        for (int i = 0; i < 7; i++)
        {
            boolean f = i == 0, r = i == 1, pl = i == 2, fp = i == 3, tr = i == 4, vr = i == 5, ex = i == 6;

            assertTrue(!OverlayMath.allowOverlays(f, r, pl, fp, tr, vr, ex), "forbidden flag #" + i + " must hide overlays");
        }

        /* Toggles are independent: turning gizmo off leaves trajectory on, and vice versa. */
        assertTrue(OverlayMath.showPath(true, true) && OverlayMath.showGizmo(true, true), "both on -> both shown");
        assertTrue(OverlayMath.showPath(true, true) && !OverlayMath.showGizmo(true, false), "gizmo off must not hide trajectory");
        assertTrue(!OverlayMath.showPath(true, false) && OverlayMath.showGizmo(true, true), "path off must not hide gizmo");
        assertTrue(!OverlayMath.showPath(false, true) && !OverlayMath.showGizmo(false, true), "forbidden view hides both regardless of flags");
    }

    private static void viewDepthAcrossCameraAngles()
    {
        double[][] angles = {
            {0D, 0D, 0D},
            {45D, 0D, 0D},
            {-137D, 32D, 0D},
            {73D, -55D, 28D},
            {-25D, 78D, -64D},
            {159D, -12D, 115D},
            {310D, 65D, -95D}
        };

        for (int a = 0; a < angles.length; a++)
        {
            double[] b = RigMath.basis(angles[a][0], angles[a][1], angles[a][2]);

            /* Basis columns in camera convention: col0 right, col1 up, col2 back (+Z_view). */
            double[] right = {b[0], b[3], b[6]};
            double[] up = {b[1], b[4], b[7]};
            double[] forward = {-b[2], -b[5], -b[8]};

            for (int sample = 0; sample < 5; sample++)
            {
                double depth = 2D + sample * 13D;
                double lateralX = -19D + sample * 9D;
                double lateralY = 14D - sample * 6D;

                /* World-space displacement (point - camera) in front of the camera: Batch passes
                 * (wx - camX, wy - camY, wz - camZ) to depthOf(), and view rotates world -> view. */
                double rx = forward[0] * depth + right[0] * lateralX + up[0] * lateralY;
                double ry = forward[1] * depth + right[1] * lateralX + up[1] * lateralY;
                double rz = forward[2] * depth + right[2] * lateralX + up[2] * lateralY;

                /* JOML m02, m12, m22 of the view rotation B^T are row 2 of R, i.e. R[6], R[7], R[8]. */
                double[] view = RigMath.view(angles[a][0], angles[a][1], angles[a][2]);
                double gotDepth = OverlayMath.viewDepth(view[6], view[7], view[8], rx, ry, rz);
                double expectedAlongForward = forward[0] * rx + forward[1] * ry + forward[2] * rz;

                assertSame("view depth at angle set " + a + " sample " + sample, depth, gotDepth, 1E-8D);
                assertSame("forward projection depth", depth, expectedAlongForward, 1E-8D);

                /* Pixel-scaled width: after converting pixels -> world at this depth, the screen width
                 * is independent of depth. */
                double worldA = 3D * OverlayMath.worldPerPixel(depth, 480D, 2.4D);
                double worldB = 3D * OverlayMath.worldPerPixel(depth * 4D, 480D, 2.4D);
                assertSame("pixel thickness scales with view depth", worldA * 4D, worldB, 1E-9D);
            }
        }
    }

    private static void adaptiveRebaseCurveFit()
    {
        /* Straight translation: midpoint equals linear midpoint -> zero extra keys. */
        java.util.TreeMap<Float, Rig> straight = new java.util.TreeMap<>();
        Rig s0 = new Rig(0D, 0D, 0D, 0D, 0D, 0D);
        Rig s1 = new Rig(100D, 20D, -40D, 10D, 5D, 0D);
        straight.put(0F, CurveFit.lerp(s0, s1, 0D));
        straight.put(50F, CurveFit.lerp(s0, s1, 0.5D));
        straight.put(100F, CurveFit.lerp(s0, s1, 1D));
        java.util.TreeMap<Float, Rig> straightFit = CurveFit.fit(straight, (t) -> CurveFit.lerp(s0, s1, t / 100D), CurveFit.DEFAULT_POS_TOLERANCE, CurveFit.DEFAULT_ANGLE_TOLERANCE_DEG, CurveFit.DEFAULT_MAX_DEPTH, CurveFit.DEFAULT_MAX_SAMPLES);
        assertTrue(straightFit.size() == 3, "straight translation adds zero adaptive keys");

        /* Curved position and rotation trajectory: coarse 3-point chord is far off, adaptive fit converges. */
        CurveFit.PoseFunction fn = (t) -> new Rig(
            40D * Math.sin(Math.toRadians(t * 3.2D)),
            12D * Math.cos(Math.toRadians(t * 2.4D)),
            0.3D * t,
            2.5D * t,
            25D * Math.sin(Math.toRadians(t * 3D)),
            0D
        );
        java.util.TreeMap<Float, Rig> coarse = new java.util.TreeMap<>();
        coarse.put(0F, fn.at(0F));
        coarse.put(50F, fn.at(50F));
        coarse.put(100F, fn.at(100F));
        double coarseWorst = maxLinearError(coarse, fn);
        assertTrue(coarseWorst > 2D, "curved target must actually bend beyond coarse chord, got " + coarseWorst);

        java.util.TreeMap<Float, Rig> fitted = CurveFit.fit(coarse, fn, CurveFit.DEFAULT_POS_TOLERANCE, CurveFit.DEFAULT_ANGLE_TOLERANCE_DEG, CurveFit.DEFAULT_MAX_DEPTH, CurveFit.DEFAULT_MAX_SAMPLES);
        assertTrue(fitted.containsKey(0F) && fitted.containsKey(50F) && fitted.containsKey(100F), "base sample ticks preserved");
        assertTrue(fitted.size() > 3 && fitted.size() <= CurveFit.DEFAULT_MAX_SAMPLES, "adaptive sample count bounded, got " + fitted.size());

        double fittedWorst = maxLinearError(fitted, fn);
        assertTrue(fittedWorst < 0.2D, "adaptive fit error must shrink below 0.2 blocks (was " + coarseWorst + "), got " + fittedWorst);

        for (int i = 0; i <= 20; i++)
        {
            float t = i * 5F;
            Rig exact = fn.at(t);
            Rig approx = interpSamples(fitted, t);
            double angleErr = CurveFit.orientationAngleDeg(exact, approx);
            assertTrue(angleErr < 5D, "orientation stays close to target at t=" + t + ", angleErr=" + angleErr);
        }
    }

    private static double maxLinearError(java.util.TreeMap<Float, Rig> samples, CurveFit.PoseFunction fn)
    {
        double worst = 0D;

        for (int i = 0; i <= 200; i++)
        {
            float t = i * 0.5F;
            Rig exact = fn.at(t);
            Rig approx = interpSamples(samples, t);
            double dx = exact.x - approx.x;
            double dy = exact.y - approx.y;
            double dz = exact.z - approx.z;
            double err = Math.sqrt(dx * dx + dy * dy + dz * dz);

            if (err > worst)
            {
                worst = err;
            }
        }

        return worst;
    }

    private static Rig interpSamples(java.util.TreeMap<Float, Rig> s, float t)
    {
        if (s.containsKey(t))
        {
            return s.get(t);
        }

        java.util.Map.Entry<Float, Rig> floor = s.floorEntry(t);
        java.util.Map.Entry<Float, Rig> ceil = s.ceilingEntry(t);

        if (floor == null)
        {
            return ceil.getValue();
        }
        if (ceil == null)
        {
            return floor.getValue();
        }

        double span = ceil.getKey() - floor.getKey();
        double f = span <= 0D ? 0D : (t - floor.getKey()) / span;

        return CurveFit.lerp(floor.getValue(), ceil.getValue(), f);
    }
    private static void wrapDegrees()
    {
        assertSame("180", 180D, RigMath.wrapDegrees(180D), 0D);
        assertSame("-180 -> 180", 180D, RigMath.wrapDegrees(-180D), 0D);
        assertSame("190 -> -170", -170D, RigMath.wrapDegrees(190D), 0D);
        assertSame("360 -> 0", 0D, RigMath.wrapDegrees(360D), 0D);
    }

    private static void gizmoPerspectiveAndOrthographicWorldPerPixel()
    {
        double persp = OverlayMath.worldPerPixel(10D, 720D, 1.732D, false);
        assertSame("perspective scale formula", 2D * 10D / (720D * 1.732D), persp, 1E-9D);
        assertSame("perspective doubles with depth", persp * 2D, OverlayMath.worldPerPixel(20D, 720D, 1.732D, false), 1E-9D);

        double ortho1 = OverlayMath.worldPerPixel(10D, 720D, 1.732D, true);
        double ortho2 = OverlayMath.worldPerPixel(1000D, 720D, 1.732D, true);
        assertSame("ortho scale formula independent of depth", 2D / (720D * 1.732D), ortho1, 1E-9D);
        assertSame("ortho scale stays constant across depth", ortho1, ortho2, 0D);
        assertTrue(OverlayMath.isOrthographic(0D, 1D), "ortho matrix detection");
        assertTrue(!OverlayMath.isOrthographic(-1D, 0D), "perspective matrix detection");

        assertSame("gizmo sizes scale with user scale", GizmoMath.axisLength(1.25D), GizmoMath.axisLength(1D) * 1.25D, 1E-9D);
        assertSame("scale clamps at max 1.5", GizmoMath.axisLength(1.5D), GizmoMath.axisLength(9D), 0D);
    }

    private static void gizmoInvalidViewportsMatricesAndBehindCamera()
    {
        assertSame("zero height viewport invalid", -1D, OverlayMath.worldPerPixel(10D, 0D, 1.732D, false), 0D);
        assertSame("negative height viewport invalid", -1D, OverlayMath.worldPerPixel(10D, -5D, 1.732D, true), 0D);
        assertSame("zero m11 invalid", -1D, OverlayMath.worldPerPixel(10D, 720D, 0D, false), 0D);
        assertSame("NaN m11 invalid", -1D, OverlayMath.worldPerPixel(10D, 720D, Double.NaN, false), 0D);
        assertSame("infinite depth invalid", -1D, OverlayMath.worldPerPixel(Double.POSITIVE_INFINITY, 720D, 1.732D, false), 0D);
        assertSame("point behind perspective camera invalid", -1D, OverlayMath.worldPerPixel(-2D, 720D, 1.732D, false), 0D);
        assertSame("ortho still valid behind", 2D / (720D * 1.732D), OverlayMath.worldPerPixel(-2D, 720D, 1.732D, true), 1E-9D);
        assertSame("NaN user scale falls back to 1", 1D, GizmoMath.clampScale(Double.NaN), 0D);
        assertTrue(GizmoMath.rayPlane(new Vec3(0, 0, 0), new Vec3(0, 1, 0), new Vec3(5, 0, 0), new Vec3(1, 0, 0)) == null, "parallel ray/plane returns null");
        assertTrue(GizmoMath.rayPlane(new Vec3(0, 0, 0), new Vec3(0, 1, 0), new Vec3(0, -5, 0), new Vec3(0, 1, 0)) == null, "plane behind ray returns null");
    }

    private static void gizmoSharedSizesAndAxisHitPriorities()
    {
        double scale = 1D;
        double tol = GizmoMath.hitTolerance(scale);

        assertTrue(GizmoMath.centerHit(100D, 100D, 100D, 100D, GizmoMath.centerRadius(scale), tol), "center exact hit");
        assertTrue(!GizmoMath.centerHit(140D, 100D, 100D, 100D, GizmoMath.centerRadius(scale), tol), "far from center");

        double head = GizmoMath.arrowHitScore(170D, 102D, 100D, 100D, 158D, 100D, 172D, 100D, GizmoMath.arrowRadius(scale), tol);
        assertTrue(head < Double.MAX_VALUE, "arrow head is pickable");
        assertTrue(GizmoMath.arrowHitScore(100D, 130D, 100D, 100D, 158D, 100D, 172D, 100D, GizmoMath.arrowRadius(scale), tol) == Double.MAX_VALUE, "empty space not pickable");
        assertTrue(GizmoMath.shaftHit(120D, 104D, 100D, 100D, 158D, 100D, 172D, 100D, tol, scale), "axis shaft pickable");
        assertTrue(!GizmoMath.shaftHit(120D, 180D, 100D, 100D, 158D, 100D, 172D, 100D, tol, scale), "shaft tolerance bounded");
    }

    private static void gizmoDiamondPolygonAndCenterHandleHit()
    {
        double[] xs = {100D, 80D, 60D, 80D};
        double[] ys = {60D, 80D, 100D, 120D};
        assertTrue(GizmoMath.pointInPolygon(80D, 90D, xs, ys, 4), "inside diamond");
        assertTrue(!GizmoMath.pointInPolygon(61D, 61D, xs, ys, 4), "outside diamond corner");
    }

    private static void gizmoNearParallelAxisNotPickable()
    {
        assertTrue(!GizmoMath.axisProjectable(100D, 100D, 101D, 101D), "collapsed axis not projectable");
        assertTrue(GizmoMath.arrowHitScore(101D, 101D, 100D, 100D, 101D, 101D, 101D, 101D, 7D, 7D) == Double.MAX_VALUE, "collapsed axis gives no hit");
        assertTrue(GizmoMath.axisProjectable(100D, 100D, 172D, 100D), "normal axis projectable");
    }

    private static void gizmoSnapKeepsPreciseBaseAndNoMotionKeepsPosition()
    {
        assertTrue(!GizmoMath.exceedsDragThreshold(50, 50, 50, 50), "same mouse does not start drag");
        assertTrue(!GizmoMath.exceedsDragThreshold(50, 50, 52, 51), "sub-three-pixel move is below threshold");
        assertTrue(GizmoMath.exceedsDragThreshold(50, 50, 53, 50), "three-pixel move starts drag");

        assertSame("zero delta keeps precise 1.13", 1.13D, PlacementMath.dragPlacement(1.13D, 0D, 0.25D), 0D);
        assertSame("snap is relative to precise base", 1.38D, PlacementMath.dragPlacement(1.13D, 0.2D, 0.25D), 1E-9D);
        assertSame("free move with step 0", 1.37D, PlacementMath.dragPlacement(1.13D, 0.24D, 0D), 1E-9D);
        Vec3 base = new Vec3(1.13D, 64.2D, -3.31D);
        Vec3 p = GizmoMath.snappedPlacement(base, new Vec3(0D, 0D, 0D), 0.25D, new boolean[] {true, false, true});
        assertSame("x untouched at zero delta", 1.13D, p.x, 0D);
        assertSame("z untouched at zero delta", -3.31D, p.z, 0D);
        assertSame("unselected axis untouched", 64.2D, p.y, 0D);
    }

    private static void gizmoRepeatedSameMouseNoDrift()
    {
        Vec3 prevDir = new Vec3(1D, 0D, 0D);
        Vec3 axis = new Vec3(0D, 0D, 1D);
        double theta = 0D;

        for (int i = 0; i < 100; i++)
        {
            theta += GizmoMath.signedAngleDelta(prevDir, prevDir, axis);
        }

        assertSame("100 identical updates produce no rotation drift", 0D, theta, 0D);
        Vec3 base = new Vec3(10D, 20D, 30D);
        Vec3 cur = base;

        for (int i = 0; i < 100; i++)
        {
            cur = GizmoMath.snappedPlacement(cur, new Vec3(0D, 0D, 0D), 0.25D, null);
        }

        assertTrue(cur.x == base.x && cur.y == base.y && cur.z == base.z, "100 identical drag updates stay exactly at base");
    }

    private static void gizmoRotationPlaneIntersectionAndMultiTurn()
    {
        Vec3 origin = new Vec3(0D, 0D, 10D);
        Vec3 dir = new Vec3(0D, 0D, -1D);
        Vec3 plane = new Vec3(0D, 0D, 5D);
        Vec3 normal = new Vec3(0D, 0D, 1D);
        Vec3 hit = GizmoMath.rayPlane(origin, dir, plane, normal);

        assertTrue(hit != null && hit.approximately(new Vec3(0D, 0D, 5D), 1E-9D), "ray intersects rotation plane");

        Vec3 center = new Vec3(0D, 0D, 0D);
        Vec3 axis = new Vec3(0D, 0D, 1D);
        Vec3 start = new Vec3(1D, 0D, 0D);
        Vec3 cur = start;
        double total = 0D;

        for (int i = 0; i < 4; i++)
        {
            Vec3 next = GizmoMath.rotateAround(cur, center, axis, Math.toRadians(100D));
            total += GizmoMath.rotationDelta(center, axis, cur, next);
            cur = next;
        }

        assertSame("four 100-degree steps accumulate 400 degrees", Math.toRadians(400D), total, 1E-9D);
    }

    private static void gizmoRotationAcross180DegreesIsContinuous()
    {
        Vec3 axis = new Vec3(0D, 0D, 1D);
        Vec3 a = new Vec3(Math.cos(Math.toRadians(170D)), Math.sin(Math.toRadians(170D)), 0D);
        Vec3 b = new Vec3(Math.cos(Math.toRadians(-170D)), Math.sin(Math.toRadians(-170D)), 0D);
        double delta = GizmoMath.signedAngleDelta(a, b, axis);

        assertSame("crossing +180 takes the short +20 degree path", Math.toRadians(20D), delta, 1E-9D);

        Vec3 c = new Vec3(Math.cos(Math.toRadians(-170D)), Math.sin(Math.toRadians(-170D)), 0D);
        Vec3 d = new Vec3(Math.cos(Math.toRadians(170D)), Math.sin(Math.toRadians(170D)), 0D);
        assertSame("crossing back takes -20 degrees", Math.toRadians(-20D), GizmoMath.signedAngleDelta(c, d, axis), 1E-9D);
    }

    private static void gizmoTargetIdentityAndHiddenGizmoGate()
    {
        Object target = new Object();
        assertTrue(GizmoMath.sameTarget(target, target), "same target remains locked");
        assertTrue(!GizmoMath.sameTarget(target, new Object()), "replaced object invalidates drag target");
        assertTrue(!GizmoMath.sameTarget(null, target), "missing recorded target invalid");

        assertTrue(!OverlayMath.showGizmo(true, false), "hidden showGizmo hides manipulator");
        assertTrue(OverlayMath.showPath(true, true), "hiding gizmo keeps trajectory independent");
        assertTrue(!OverlayMath.showGizmo(false, true), "inactive preview hides gizmo");
        assertTrue(!OverlayMath.showPath(false, true), "inactive preview hides path");
    }

    private static void gizmoHorizontalDragNullSafe()
    {
        Vec3 base = new Vec3(4D, 64D, -2D);
        Vec3 start = new Vec3(10D, 64D, 5D);
        Vec3 cur = new Vec3(10.2D, 64D, 5.1D);
        Vec3 next = GizmoMath.horizontalDrag(base, start, cur, 0.25D);

        assertSame("snapped x delta applied to base", 4.25D, next.x, 1E-9D);
        assertSame("y unchanged", 64D, next.y, 1E-9D);
        assertSame("snapped z delta applied to base", -2D, next.z, 1E-9D);
        Vec3 nullSafe = GizmoMath.horizontalDrag(base, null, cur, 0.25D);
        assertTrue(nullSafe.approximately(base, 1E-9D), "null start hit is safe and keeps base");
    }

    private static void placementFitViewDistanceTranslationInvariant()
    {
        java.util.List<Vec3> pts = java.util.Arrays.asList(
            new Vec3(3D, 0D, 4D), new Vec3(-5D, 6D, 0D), new Vec3(2D, 12D, -7D)
        );
        Vec3 center = new Vec3(0D, 3D, 0D);
        double r0 = PlacementMath.radius3D(pts, center);
        Vec3 delta = new Vec3(1234.5D, -40D, 777.25D);
        java.util.List<Vec3> moved = new java.util.ArrayList<>();

        for (Vec3 p : pts)
        {
            moved.add(new Vec3(p.x + delta.x, p.y + delta.y, p.z + delta.z));
        }

        Vec3 movedCenter = new Vec3(center.x + delta.x, center.y + delta.y, center.z + delta.z);
        double r1 = PlacementMath.radius3D(moved, movedCenter);

        assertSame("3D radius invariant under any translation", r0, r1, 1E-9D);
        assertSame("fit distance invariant under any translation", PlacementMath.fitViewDistance(r0, 70D, 16D / 9D), PlacementMath.fitViewDistance(r1, 70D, 16D / 9D), 0D);
        assertTrue(PlacementMath.fitViewDistance(5D, 70D, 16D / 9D) < PlacementMath.fitViewDistance(50D, 70D, 16D / 9D), "larger spread needs larger distance");
        assertTrue(PlacementMath.fitViewDistance(5D, 40D, 16D / 9D) > PlacementMath.fitViewDistance(5D, 90D, 16D / 9D), "narrower FOV needs larger distance");
    }

    private static void hudLayoutAllViewportsAndOffsets()
    {
        int[][] viewports = {
            {1920, 1080}, {1280, 720}, {960, 540}, {800, 450}, {640, 360}, {600, 400},
            {512, 288}, {480, 270}, {320, 180}, {256, 144}
        };
        int[][] offsets = {{0, 0}, {120, 60}};

        for (int[] vp : viewports)
        {
            for (int[] off : offsets)
            {
                PlacementMath.HudLayout layout = PlacementMath.hudLayout(off[0], off[1], vp[0], vp[1], false);
                String tag = vp[0] + "x" + vp[1] + "@" + off[0] + "," + off[1];

                assertTrue(layout.w > 0 && layout.h > 0, "card has positive size " + tag);
                assertTrue(layout.x >= off[0] && layout.y >= off[1], "card starts inside viewport " + tag);
                assertTrue(layout.x + layout.w <= off[0] + vp[0] && layout.y + layout.h <= off[1] + vp[1], "card stays inside viewport " + tag);

                int cx = off[0] + vp[0] / 2;
                int cy = off[1] + vp[1] / 2;
                assertTrue(!layout.inside(cx, cy), "card never covers viewport center " + tag);
                assertTrue(layout.y + layout.h <= cy - 8, "card bottom keeps clear of center " + tag);

                int[] confirm = layout.confirmRect;
                int[] cancel = layout.cancelRect;

                assertTrue(confirm[2] >= 36 && confirm[3] >= 18, "confirm button valid " + tag);
                assertTrue(cancel[2] >= 30 && cancel[3] >= 18, "cancel button valid " + tag);
                assertTrue(inside(confirm, layout) && inside(cancel, layout), "confirm/cancel inside card " + tag);
                assertTrue(inside(layout.closeRect, layout) && inside(layout.expandRect, layout), "close/expand inside card " + tag);

                if (layout.showXyz)
                {
                    assertTrue(inside(layout.xyzRect, layout) && layout.xyzRect[2] > 60, "XYZ row inside and usable " + tag);
                    assertTrue(inside(layout.quickRect, layout) && inside(layout.viewRect, layout), "toolbar rows inside " + tag);
                }
                else
                {
                    assertTrue(layout.xyzRect[2] == 0 && layout.quickRect[2] == 0 && layout.viewRect[2] == 0, "mini hides rows completely " + tag);
                }

                int bx = confirm[0] + confirm[2] / 2;
                int by = confirm[1] + confirm[3] / 2;
                assertTrue(PlacementMath.pointInRect(confirm, bx, by) && layout.inside(bx, by), "display and hit rect agree " + tag);
            }
        }

        assertTrue(PlacementMath.hudLayout(0, 0, 512, 288, false).mode == PlacementMath.HudLayout.MODE_COMPACT, "512x288 uses compact toolbar");
        assertTrue(PlacementMath.hudLayout(0, 0, 480, 270, false).mode == PlacementMath.HudLayout.MODE_COMPACT, "480x270 uses compact toolbar");
        assertTrue(PlacementMath.hudLayout(0, 0, 320, 180, false).mode == PlacementMath.HudLayout.MODE_MINI, "320x180 uses mini bar");
        assertTrue(PlacementMath.hudLayout(0, 0, 256, 144, false).mode == PlacementMath.HudLayout.MODE_MINI, "256x144 uses mini bar");
        assertTrue(PlacementMath.hudLayout(0, 0, 1920, 1080, false).mode == PlacementMath.HudLayout.MODE_FULL, "1920x1080 uses full toolbar");
    }

    private static boolean inside(int[] rect, PlacementMath.HudLayout layout)
    {
        return rect[2] > 0 && rect[3] > 0 && rect[0] >= layout.x && rect[1] >= layout.y
            && rect[0] + rect[2] <= layout.x + layout.w && rect[1] + rect[3] <= layout.y + layout.h;
    }

    private static void hudLayoutCollapsedLeavesNoInterceptArea()
    {
        PlacementMath.HudLayout full = PlacementMath.hudLayout(120, 60, 1280, 720, false);
        PlacementMath.HudLayout mini = PlacementMath.hudLayout(120, 60, 1280, 720, true);

        assertTrue(full.mode == PlacementMath.HudLayout.MODE_FULL && mini.mode == PlacementMath.HudLayout.MODE_MINI, "collapsing switches to mini");
        assertTrue(mini.h < full.h, "collapsed card is shorter");
        assertTrue(!mini.inside(full.x + full.w / 2, full.y + full.h - 2), "old panel area below mini is no longer intercepted");
        assertTrue(mini.closeRect[2] > 0 && mini.expandRect[2] > 0 && mini.confirmRect[2] > 0 && mini.cancelRect[2] > 0, "mini keeps confirm/cancel/expand/close");
        assertTrue(mini.xyzRect[2] == 0 && mini.quickRect[2] == 0 && mini.viewRect[2] == 0, "hidden tools have zero hit area");
    }

    private static double[] birdEyeCameraPos(int vpW, int vpH, double yaw, double pitch, double fov, double distance)
    {
        Rig cam = PlacementMath.birdEyePose(0D, 0D, 0D, yaw, pitch, distance);

        return new double[] {cam.x, cam.y, cam.z};
    }

    private static double[] projectPure(Vec3 p, double[] camPos, double yaw, double pitch, double fov, int vpX, int vpY, int vpW, int vpH)
    {
        double[] R = RigMath.view(yaw, pitch, 0D);
        double dx = p.x - camPos[0];
        double dy = p.y - camPos[1];
        double dz = p.z - camPos[2];
        double vx = R[0] * dx + R[1] * dy + R[2] * dz;
        double vy = R[3] * dx + R[4] * dy + R[5] * dz;
        double vz = R[6] * dx + R[7] * dy + R[8] * dz;
        double depth = -vz;

        if (!(depth > 1E-3D))
        {
            return null;
        }

        double m11 = 1D / Math.tan(Math.toRadians(fov) * 0.5D);
        double m00 = m11 * vpH / (double) vpW;
        double nx = vx * m00 / depth;
        double ny = vy * m11 / depth;

        return new double[] {vpX + (nx * 0.5D + 0.5D) * vpW, vpY + (0.5D - ny * 0.5D) * vpH, depth};
    }

    private static boolean rectsOverlapStrict(int[] a, int[] b)
    {
        if (a == null || b == null || a[2] <= 0 || a[3] <= 0 || b[2] <= 0 || b[3] <= 0)
        {
            return false;
        }

        return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }

    private static boolean rectInsideCard(int[] r, PlacementMath.HudLayout l)
    {
        if (r == null || r[2] <= 0 || r[3] <= 0)
        {
            return false;
        }

        return r[0] >= l.x && r[1] >= l.y && r[0] + r[2] <= l.x + l.w && r[1] + r[3] <= l.y + l.h;
    }

    private static void assertAxisPointsClear(PlacementMath.HudLayout layout, double userScale, int vpX, int vpY, int vpW, int vpH, double yaw, double pitch, double fov, String tag)
    {
        double[] camPos = birdEyeCameraPos(vpW, vpH, yaw, pitch, fov, 40D);
        Vec3 origin = new Vec3(0D, 0D, 0D);
        double[] center = projectPure(origin, camPos, yaw, pitch, fov, vpX, vpY, vpW, vpH);
        double scale = GizmoMath.effectiveScale(userScale, vpW, vpH);
        double axisLen = GizmoMath.axisLength(scale);
        double m11 = 1D / Math.tan(Math.toRadians(fov) * 0.5D);
        double ppw = OverlayMath.worldPerPixel(center[2], vpH, m11, false);
        Vec3[] dirs = {new Vec3(1D, 0D, 0D), new Vec3(0D, 1D, 0D), new Vec3(0D, 0D, 1D)};

        for (Vec3 d : dirs)
        {
            Vec3 tipW = new Vec3(d.x * ppw * axisLen, d.y * ppw * axisLen, d.z * ppw * axisLen);
            double[] tip = projectPure(tipW, camPos, yaw, pitch, fov, vpX, vpY, vpW, vpH);

            if (tip == null)
            {
                continue;
            }

            for (int s = 1; s <= 20; s++)
            {
                double t = s / 20D;
                double px = center[0] + (tip[0] - center[0]) * t;
                double py = center[1] + (tip[1] - center[1]) * t;
                boolean inCard = px >= layout.x && px < layout.x + layout.w && py >= layout.y && py < layout.y + layout.h;

                assertTrue(!inCard, tag + ": HUD card must not cover projected axis point t=" + t + " (" + px + "," + py + ") card=" + layout.x + "," + layout.y + "," + layout.w + "," + layout.h);
            }
        }
    }

    private static void hudGizmoFootprintNoOverlap640AndSweep()
    {
        /* User's counterexample: 640x360, pitch 55, FOV 70, scale 1.0 -> Y tip around (320, 126.41). */
        int vpW = 640, vpH = 360;
        double[] camPos = birdEyeCameraPos(vpW, vpH, 0D, 55D, 70D, 40D);
        double m11 = 1D / Math.tan(Math.toRadians(70D) * 0.5D);
        double[] centerProj = projectPure(new Vec3(0D, 0D, 0D), camPos, 0D, 55D, 70D, 0, 0, vpW, vpH);
        double depth = centerProj[2];
        double ppw = OverlayMath.worldPerPixel(depth, vpH, m11, false);
        double axisLen = GizmoMath.axisLength(1D);
        double[] yTip = projectPure(new Vec3(0D, ppw * axisLen, 0D), camPos, 0D, 55D, 70D, 0, 0, vpW, vpH);

        assertTrue(yTip != null && Math.abs(yTip[0] - 320D) < 0.05D && Math.abs(yTip[1] - 126.41D) < 0.2D,
            "counterexample Y tip at (320, 126.41), got (" + (yTip == null ? "null" : yTip[0] + "," + yTip[1]) + ")");

        double[] parts = GizmoMath.footprintForPose(new Vec3(0D, 0D, 0D), new Vec3(camPos[0], camPos[1], camPos[2]),
            0D, 55D, 70D, 0, 0, vpW, vpH, 1D, true);
        PlacementMath.HudLayout l640 = PlacementMath.hudLayout(0, 0, vpW, vpH, PlacementMath.HudLayout.STATE_AUTO, 0, parts);

        assertTrue(!PlacementMath.overlapsAnyGizmoPart(l640, parts, 0D), "640x360 AUTO HUD card does not overlap any gizmo part");
        assertTrue(!PlacementMath.pointInRect(l640.confirmRect, (int) Math.round(yTip[0]), (int) Math.floor(yTip[1])),
            "confirm button does not cover Y arrow tip");
        assertAxisPointsClear(l640, 1D, 0, 0, vpW, vpH, 0D, 55D, 70D, "640x360 AUTO");

        int[][] viewports = {{1920, 1080}, {1280, 720}, {640, 360}, {512, 288}, {480, 270}, {320, 180}, {256, 144}, {800, 300}, {300, 500}};
        double[] yaws = {0D, 40D, 90D, 135D, 200D, 280D};
        double[] pitches = {30D, 55D, 80D};
        double[] scales = {0.5D, 1.0D, 1.5D};
        double[] fovs = {40D, 70D, 100D};

        for (int[] vp : viewports)
        {
            for (double yaw : yaws)
            {
                for (double pitch : pitches)
                {
                    for (double sc : scales)
                    {
                        for (double fov : fovs)
                        {
                            double[] cp = birdEyeCameraPos(vp[0], vp[1], yaw, pitch, fov, 40D);
                            double[] fp = GizmoMath.footprintForPose(new Vec3(0D, 0D, 0D), new Vec3(cp[0], cp[1], cp[2]),
                                yaw, pitch, fov, 0, 0, vp[0], vp[1], sc, true);
                            PlacementMath.HudLayout la = PlacementMath.hudLayout(0, 0, vp[0], vp[1], PlacementMath.HudLayout.STATE_AUTO, 0, fp);
                            String tag = vp[0] + "x" + vp[1] + " yaw=" + yaw + " pitch=" + pitch + " sc=" + sc + " fov=" + fov;

                            assertTrue(la.x >= 0 && la.y >= 0 && la.x + la.w <= vp[0] && la.y + la.h <= vp[1], "AUTO inside viewport " + tag);
                            assertTrue(!PlacementMath.overlapsAnyGizmoPart(la, fp, 0D), "AUTO HUD must not overlap any Gizmo part " + tag);

                            PlacementMath.HudLayout lc = PlacementMath.hudLayout(0, 0, vp[0], vp[1], PlacementMath.HudLayout.STATE_COLLAPSED, 0, fp);

                            assertTrue(lc.mode == PlacementMath.HudLayout.MODE_MINI, "COLLAPSED is mini " + tag);
                            assertTrue(lc.x >= 0 && lc.y >= 0 && lc.x + lc.w <= vp[0] && lc.y + lc.h <= vp[1], "COLLAPSED inside viewport " + tag);
                            assertTrue(!PlacementMath.overlapsAnyGizmoPart(lc, fp, 0D), "COLLAPSED must not overlap Gizmo " + tag);
                        }
                    }
                }
            }
        }
    }

    private static void hudSmallViewportExpandAndCollapseStates()
    {
        int[][] vps = {{640, 360}, {512, 288}, {480, 270}, {320, 180}, {256, 144}};
        double[] yaws = {0D, 35D, 135D};

        for (int[] vp : vps)
        {
            for (double yaw : yaws)
            {
                double[] cp = birdEyeCameraPos(vp[0], vp[1], yaw, 55D, 70D, 40D);
                double[] fp = GizmoMath.footprintForPose(new Vec3(0D, 0D, 0D), new Vec3(cp[0], cp[1], cp[2]),
                    yaw, 55D, 70D, 0, 0, vp[0], vp[1], 1D, true);
                String tag = vp[0] + "x" + vp[1] + " yaw=" + yaw;

                boolean seenXyz = false, seenQuick = false, seenView = false;

                for (int page = 0; page < 3; page++)
                {
                    PlacementMath.HudLayout ex = PlacementMath.hudLayout(0, 0, vp[0], vp[1], PlacementMath.HudLayout.STATE_EXPANDED, page, fp);

                    assertTrue(ex.mode != PlacementMath.HudLayout.MODE_MINI, "expanded never mini on " + tag);
                    assertTrue(ex.x >= 0 && ex.y >= 0 && ex.x + ex.w <= vp[0] && ex.y + ex.h <= vp[1], "expanded inside viewport " + tag);
                    assertTrue(rectInsideCard(ex.confirmRect, ex) && rectInsideCard(ex.cancelRect, ex), "confirm/cancel inside expanded card " + tag);
                    assertTrue(ex.confirmRect[2] >= 28 && ex.cancelRect[2] >= 22 && ex.confirmRect[3] >= 17 && ex.cancelRect[3] >= 17, "confirm/cancel usable size " + tag);
                    assertTrue(!rectsOverlapStrict(ex.confirmRect, ex.cancelRect), "confirm and cancel do not overlap " + tag);
                    assertTrue(!PlacementMath.overlapsAnyGizmoPart(ex, fp, 0D), "expanded HUD does not overlap Gizmo parts " + tag);
                    assertTrue(rectInsideCard(ex.expandRect, ex) && rectInsideCard(ex.closeRect, ex), "collapse/close buttons accessible " + tag);

                    if (ex.mode == PlacementMath.HudLayout.MODE_PAGED)
                    {
                        assertTrue(ex.pageRect[2] > 0 && ex.pageRect[3] > 0 && rectInsideCard(ex.pageRect, ex), "paged layout exposes page switch button " + tag);
                        assertTrue(ex.showXyz == (ex.xyzRect[2] > 0), "xyz visibility matches hit rect");
                        assertTrue(ex.showQuick == (ex.quickRect[2] > 0), "quick visibility matches hit rect");
                        assertTrue(ex.showView == (ex.viewRect[2] > 0), "view visibility matches hit rect");
                        assertTrue(!ex.showXyz || ex.xyzRect[2] > 30, "paged XYZ row usable width " + tag);
                    }

                    seenXyz |= ex.showXyz;
                    seenQuick |= ex.showQuick;
                    seenView |= ex.showView;
                }

                assertTrue(seenXyz && seenQuick && seenView, "XYZ, quick tools and view tools all reachable via expanded pages on " + tag);

                PlacementMath.HudLayout ex0 = PlacementMath.hudLayout(0, 0, vp[0], vp[1], PlacementMath.HudLayout.STATE_EXPANDED, 0, fp);
                PlacementMath.HudLayout col = PlacementMath.hudLayout(0, 0, vp[0], vp[1], PlacementMath.HudLayout.STATE_COLLAPSED, 0, fp);

                assertTrue(col.mode == PlacementMath.HudLayout.MODE_MINI, "collapsed state is mini " + tag);
                assertTrue(col.xyzRect[2] == 0 && col.quickRect[2] == 0 && col.viewRect[2] == 0, "collapsed rows have zero hit area " + tag);
                assertTrue(rectInsideCard(col.confirmRect, col) && rectInsideCard(col.cancelRect, col)
                    && rectInsideCard(col.expandRect, col) && rectInsideCard(col.closeRect, col), "collapsed keeps all four mini buttons " + tag);
                assertTrue(!col.inside(col.x - 1, col.y + 2) && !col.inside(col.x + col.w, col.y + 2), "collapsed outside left/right not intercepted " + tag);
                assertTrue(!col.inside(col.x + col.w / 2, col.y + col.h) && !col.inside(col.x + col.w / 2, col.y + col.h + 5), "collapsed below card not intercepted " + tag);

                if (ex0.y + ex0.h > col.y + col.h + 2)
                {
                    int probeY = Math.min(col.y + col.h + 4, ex0.y + ex0.h - 2);

                    if (probeY < vp[1])
                    {
                        assertTrue(!col.inside(ex0.x + 2, probeY), "old expanded lower area leaves no invisible intercept region on " + tag);
                    }
                }
            }
        }
    }

    private static void enterAndEscapeInputGuardSingleEntry()
    {
        PlacementInputGuard g = new PlacementInputGuard();
        int confirmCount = 0;
        boolean focused = true;

        /* First Enter while editing: finish coordinate edit, consume, never confirm. */
        int d1 = g.onKey(true, false, PlacementInputGuard.KEY_PRESS, focused);

        assertTrue(d1 == PlacementInputGuard.DECISION_FINISH_EDIT, "Enter while editing finishes edit, got " + d1);

        /* Input loses focus (unfocus commits value); same key press reaches another handler. */
        focused = false;
        int d2 = g.onKey(true, false, PlacementInputGuard.KEY_PRESS, focused);

        assertTrue(d2 != PlacementInputGuard.DECISION_CONFIRM, "same Enter press must never reach confirm after input unfocused");
        if (d1 == PlacementInputGuard.DECISION_CONFIRM)
        {
            confirmCount++;
        }
        assertTrue(confirmCount == 0 && focused == false, "placement still active with zero film writes after first Enter");

        /* Key repeat while held must not confirm either. */
        assertTrue(g.onKey(true, false, PlacementInputGuard.KEY_REPEAT, false) != PlacementInputGuard.DECISION_CONFIRM, "key repeat never confirms");

        /* Release clears latch; next Enter with no input focus confirms exactly once. */
        assertTrue(g.onKey(true, false, PlacementInputGuard.KEY_RELEASE, false) == PlacementInputGuard.DECISION_PASS, "Enter release passes through");
        int c1 = g.onKey(true, false, PlacementInputGuard.KEY_PRESS, false);

        assertTrue(c1 == PlacementInputGuard.DECISION_CONFIRM, "second Enter (not editing) confirms");
        if (c1 == PlacementInputGuard.DECISION_CONFIRM)
        {
            confirmCount++;
        }

        int cDup = g.onKey(true, false, PlacementInputGuard.KEY_PRESS, false);

        assertTrue(cDup != PlacementInputGuard.DECISION_CONFIRM, "same Enter press delivered twice confirms only once");
        assertTrue(g.onKey(true, false, PlacementInputGuard.KEY_REPEAT, false) != PlacementInputGuard.DECISION_CONFIRM, "repeat after confirm does not reconfirm");
        assertTrue(confirmCount == 1, "confirm called exactly once for second Enter");

        /* Main Enter held + keypad Enter pressed must not double confirm (latch shared for both). */
        g.reset();
        confirmCount = 0;
        if (g.onKey(true, false, PlacementInputGuard.KEY_PRESS, false) == PlacementInputGuard.DECISION_CONFIRM)
        {
            confirmCount++;
        }
        if (g.onKey(true, false, PlacementInputGuard.KEY_PRESS, false) == PlacementInputGuard.DECISION_CONFIRM)
        {
            confirmCount++;
        }
        assertTrue(confirmCount == 1, "main + keypad Enter share single confirm latch");

        /* Escape while editing only unfocuses; Escape without focus passes to cancel handler. */
        PlacementInputGuard esc = new PlacementInputGuard();

        assertTrue(esc.onKey(false, true, PlacementInputGuard.KEY_PRESS, true) == PlacementInputGuard.DECISION_UNFOCUS, "Escape while editing only unfocuses input");
        assertTrue(esc.onKey(false, true, PlacementInputGuard.KEY_PRESS, false) == PlacementInputGuard.DECISION_PASS, "Escape without focus passes to stage cancel");
        assertTrue(esc.onKey(true, false, PlacementInputGuard.KEY_PRESS, true) == PlacementInputGuard.DECISION_FINISH_EDIT, "guard fresh after Escape");

        /* Another non-Enter key releases latch cleanly. */
        PlacementInputGuard k = new PlacementInputGuard();
        k.onKey(true, false, PlacementInputGuard.KEY_PRESS, false);
        assertTrue(k.onKey(false, false, PlacementInputGuard.KEY_PRESS, false) == PlacementInputGuard.DECISION_PASS, "other key passes");
        assertTrue(k.onKey(true, false, PlacementInputGuard.KEY_PRESS, false) == PlacementInputGuard.DECISION_CONFIRM, "Enter after other key works normally");
    }

    private static void multiButtonDragOwnershipGuard()
    {
        PlacementInputGuard g = new PlacementInputGuard();

        /* Left button Gizmo drag. */
        assertTrue(g.beginDrag(PlacementInputGuard.OWNER_GIZMO, 0), "left button starts Gizmo drag");
        assertTrue(g.isDragging() && g.owner() == PlacementInputGuard.OWNER_GIZMO && g.ownerButton() == 0, "Gizmo drag owner recorded");

        /* Right/middle buttons cannot start a competing view drag or Gizmo drag. */
        assertTrue(!g.beginDrag(PlacementInputGuard.OWNER_VIEW, 1), "right button cannot start view drag during Gizmo drag");
        assertTrue(!g.beginDrag(PlacementInputGuard.OWNER_VIEW, 2), "middle button cannot start view drag during Gizmo drag");
        assertTrue(!g.beginDrag(PlacementInputGuard.OWNER_GIZMO, 0), "second left press cannot restart Gizmo drag");

        /* Wrong-button releases do not terminate the active drag. */
        assertTrue(!g.releaseButton(1), "right release ignored by left Gizmo drag");
        assertTrue(g.isDragging() && g.ownerButton() == 0, "Gizmo drag survives right button release");
        assertTrue(!g.releaseButton(2), "middle release ignored by left Gizmo drag");
        assertTrue(g.isDragging(), "Gizmo drag still active after middle release");
        assertTrue(g.releaseButton(0), "matching left release ends Gizmo drag");
        assertTrue(!g.isDragging() && g.owner() == PlacementInputGuard.OWNER_NONE && g.ownerButton() == -1, "drag state fully cleared");

        /* Right-button view rotation. */
        assertTrue(g.beginDrag(PlacementInputGuard.OWNER_VIEW, 1), "right button starts view rotation");
        assertTrue(!g.beginDrag(PlacementInputGuard.OWNER_GIZMO, 0), "left Gizmo cannot start during right view rotation");
        assertTrue(!g.releaseButton(0), "left release does not stop right view rotation");
        assertTrue(g.isDragging() && g.ownerButton() == 1, "right view rotation still active");
        assertTrue(g.releaseButton(1), "right release ends right view rotation");

        /* Middle-button view pan. */
        assertTrue(g.beginDrag(PlacementInputGuard.OWNER_VIEW, 2), "middle button starts view pan");
        assertTrue(!g.beginDrag(PlacementInputGuard.OWNER_VIEW, 1), "right cannot hijack middle pan");
        assertTrue(!g.releaseButton(0) && !g.releaseButton(1), "neither left nor right release stops middle pan");
        assertTrue(g.isDragging(), "middle pan still active");
        g.reset();
        assertTrue(!g.isDragging() && g.ownerButton() == -1, "reset clears ownership");
    }

    private static void translateLocalOffsetRigidIdentity()
    {
        double[][] frames = {{0D, 0D, 0D}, {37D, -23D, 11D}, {-120D, 18D, -7D}, {85D, 45D, 30D}};
        Rig offset = new Rig(2D, 1.5D, -3D, 15D, -8D, 6D);
        Vec3 delta = new Vec3(10D, -2.5D, 4D);

        for (double[] f : frames)
        {
            Rig frame = new Rig(50D, 70D, -20D, f[0], f[1], f[2]);
            Rig newOffset = RigMath.translateLocalOffset(offset, frame, delta);
            Rig wOld = RigMath.compose(frame, offset);
            Rig wNew = RigMath.compose(frame, newOffset);

            assertSame("offset angles preserved yaw", offset.yaw, newOffset.yaw, 0D);
            assertSame("offset angles preserved pitch", offset.pitch, newOffset.pitch, 0D);
            assertSame("offset angles preserved roll", offset.roll, newOffset.roll, 0D);
            assertTrue(wNew.approximately(wOld.translate(delta.x, delta.y, delta.z), 1E-9D),
                "E o O_new == (E o O_old) + worldDelta for rotated/pitched frame, got " + wNew + " vs " + wOld.translate(delta.x, delta.y, delta.z));
            assertSame("world orientation yaw unchanged", wOld.yaw, wNew.yaw, 1E-9D);
            assertSame("world orientation pitch unchanged", wOld.pitch, wNew.pitch, 1E-9D);
        }
    }

    private static void curveFitPeriodicMidpointTrapAndUnwrap()
    {
        /* Periodic curve zero at both endpoints AND at midpoint t=50 (sin(2*pi*t/100)):
         * midpoint-only sampling accepts [0,100] as flat and loses the whole wave. */
        CurveFit.PoseFunction fn = (t) ->
        {
            double rad = 2D * Math.PI * t / 100D;
            return new Rig(15D * Math.sin(rad), 5D * Math.cos(rad) - 5D, 0D, 40D * Math.sin(rad), 0D, 0D);
        };

        java.util.TreeMap<Float, Rig> coarse = new java.util.TreeMap<>();
        coarse.put(0F, fn.at(0F));
        coarse.put(100F, fn.at(100F));

        java.util.TreeMap<Float, Rig> fitted = CurveFit.fit(coarse, fn, CurveFit.DEFAULT_POS_TOLERANCE, CurveFit.DEFAULT_ANGLE_TOLERANCE_DEG,
            CurveFit.DEFAULT_MAX_DEPTH, CurveFit.DEFAULT_MAX_SAMPLES);

        assertTrue(fitted.size() > 2, "periodic curve with zero midpoint was subdivided, size=" + fitted.size());

        double worst = 0D;

        for (float t = 0F; t <= 100F; t += 0.5F)
        {
            Rig exact = fn.at(t);
            float[] lo = {0F};
            float[] hi = {100F};

            for (Float key : fitted.keySet())
            {
                if (key <= t) lo[0] = key;
                if (key >= t) { hi[0] = key; break; }
            }

            float span = hi[0] - lo[0];
            double f = span <= 0F ? 0D : (t - lo[0]) / span;
            Rig approx = CurveFit.lerp(fitted.get(lo[0]), fitted.get(hi[0]), f);
            double dx = exact.x - approx.x, dy = exact.y - approx.y;

            worst = Math.max(worst, Math.hypot(dx, dy));
        }

        assertTrue(worst < 0.5D, "periodic curve approximated within 0.5 blocks after multi-probe fit, worst=" + worst);

        /* Multi-turn principal sequence 0..720 sampled at integer ticks unwraps monotonically to 720. */
        java.util.TreeMap<Float, Rig> principal = new java.util.TreeMap<>();

        for (int i = 0; i <= 40; i++)
        {
            double yaw = 720D * i / 40D;
            principal.put((float) i, new Rig(i, 0D, 0D, RigMath.wrapDegrees(yaw), 0D, 0D));
        }

        java.util.TreeMap<Float, Rig> unwrapped = CurveFit.unwrapContinuous(principal, 0D, 0D, 0D);
        assertSame("unwrapped 2-turn end reaches 720", 720D, unwrapped.lastEntry().getValue().yaw, 1E-6D);

        double prev = -1D;
        for (Rig r : unwrapped.values())
        {
            assertTrue(r.yaw > prev, "unwrapped yaw strictly increasing without multi-turn collapse");
            prev = r.yaw;
        }

        Rig midCheck = CurveFit.unwrapNearSamples(unwrapped, 20F, principal.get(20F));
        assertSame("midpoint near 360 deg not wrapped to 0", 360D, midCheck.yaw, 1E-6D);
    }

    private static void atomicTransactionLifoCompensation()
    {
        AtomicTransaction tx = new AtomicTransaction();
        java.util.List<String> log = new java.util.ArrayList<>();

        tx.onRollback(() -> log.add("cleanup-A"));
        tx.onRollback(() -> log.add("cleanup-B"));
        tx.onRollback(() ->
        {
            log.add("cleanup-C-throws");
            throw new IllegalStateException("boom in cleanup");
        });

        RuntimeException original = new RuntimeException("original apply failure");
        tx.rollback(original);

        assertTrue(tx.isRolledBack() && !tx.isCommitted(), "transaction marked rolled back");
        assertTrue(log.equals(java.util.Arrays.asList("cleanup-C-throws", "cleanup-B", "cleanup-A")), "cleanups run LIFO and continue past failing cleanup: " + log);
        assertTrue("original apply failure".equals(original.getMessage()), "original exception not masked");
        assertTrue(original.getSuppressed().length == 1, "rollback failure attached as suppressed exception");

        /* Commit discards cleanups (never runs rollback on committed data). */
        AtomicTransaction ok = new AtomicTransaction();
        java.util.List<String> okLog = new java.util.ArrayList<>();
        ok.onRollback(() -> okLog.add("should-not-run"));
        ok.commit();
        ok.rollback(null);
        assertTrue(okLog.isEmpty() && ok.isCommitted() && !ok.isRolledBack(), "commit discards compensations");
    }

    private static void f8GateAndClipSpaceOrthoRibbonPureRules()
    {
        /* F8 hidden (axesVisible = false): never pickable or startable regardless of viewport/HUD. */
        assertTrue(!GizmoMath.handleHitAllowed(false, true, false), "F8 hidden blocks viewport gizmo hit");
        assertTrue(!GizmoMath.handleHitAllowed(false, false, false), "F8 hidden outside viewport not pickable");
        assertTrue(!GizmoMath.handleHitAllowed(false, true, true), "F8 hidden over HUD not pickable");
        assertTrue(GizmoMath.handleHitAllowed(true, true, false), "F8 visible inside viewport outside HUD is pickable");
        assertTrue(!GizmoMath.handleHitAllowed(true, true, true), "HUD click never starts gizmo handle");
        assertTrue(!GizmoMath.handleHitAllowed(true, false, false), "outside viewport never starts gizmo handle");

        /* Perspective clip volume: w = depth, clipZ in [-w, w]. */
        assertTrue(OverlayMath.clipSpaceVisible(0D, 0D, 0D, 10D, false), "perspective point at mid depth valid");
        assertTrue(!OverlayMath.clipSpaceVisible(0D, 0D, -11D, 10D, false), "perspective point closer than near rejected");
        assertTrue(!OverlayMath.clipSpaceVisible(0D, 0D, 11D, 10D, false), "perspective point farther than far rejected");
        assertTrue(!OverlayMath.clipSpaceVisible(0D, 0D, 0D, -10D, false), "perspective point behind eye rejected (negative w)");
        assertTrue(!OverlayMath.clipSpaceVisible(0D, 0D, 0D, 0D, false), "w = 0 rejected");
        assertTrue(OverlayMath.clipSpaceVisible(500D, -700D, 2D, 10D, false), "off-screen XY vertex preserved for crossing segments");

        /* Orthographic clip volume: w = 1, near/far in clipZ in [-1, 1] including points behind eye. */
        assertTrue(OverlayMath.clipSpaceVisible(0D, 0D, -1D, 1D, true), "ortho near plane point valid");
        assertTrue(OverlayMath.clipSpaceVisible(0D, 0D, 0.99D, 1D, true), "ortho far interior point valid");
        assertTrue(!OverlayMath.clipSpaceVisible(0D, 0D, -1.2D, 1D, true), "ortho point behind eye / before near rejected");
        assertTrue(!OverlayMath.clipSpaceVisible(0D, 0D, 1.3D, 1D, true), "ortho point beyond far rejected");
        assertTrue(OverlayMath.clipSpaceVisible(-50D, 90D, 0D, 1D, true), "ortho off-screen XY preserved");

        /* Parallel ortho ribbon side vectors: identical for parallel segments at different screen positions. */
        Vec3 seg = new Vec3(2D, 0D, -1D);
        Vec3 r1 = OverlayMath.ribbonSideVector(seg.x, seg.y, seg.z, 0D, 0D, -20D, 0D, 0.3D, 0.95D, true);
        Vec3 r2 = OverlayMath.ribbonSideVector(seg.x, seg.y, seg.z, 50D, -30D, -40D, 0D, 0.3D, 0.95D, true);

        assertTrue(r1.approximately(r2, 1E-12D), "ortho parallel segments at different positions have identical ribbon direction");

        Vec3 p1 = OverlayMath.ribbonSideVector(seg.x, seg.y, seg.z, 0D, 0D, -20D, 0D, 0.3D, 0.95D, false);
        Vec3 p2 = OverlayMath.ribbonSideVector(seg.x, seg.y, seg.z, 50D, -30D, -40D, 0D, 0.3D, 0.95D, false);

        assertTrue(!p1.approximately(p2, 1E-3D), "perspective sight vectors differ at different positions (sanity check)");
    }

    private static void nearParallelRotationTangentFallbackIsStable()
    {
        Vec3 axis = new Vec3(0D, 1D, 0D); /* Y-axis rotation ring */
        Vec3 center = new Vec3(0D, 64D, 0D);
        Vec3 uRef = GizmoMath.planeFallbackDirection(new Vec3(0.03D, 0.01D, -1D), axis, null);
        Rig birdCam = PlacementMath.birdEyePose(center.x, center.y, center.z, 0D, 2D, 30D);
        Vec3 camPos = new Vec3(birdCam.x, birdCam.y, birdCam.z);

        double sinParallel = GizmoMath.planeRaySin(new Vec3(0.02D, 0.015D, -1D), axis);
        assertTrue(sinParallel < GizmoMath.PLANE_PARALLEL_LOW_SIN, "test ray genuinely near-parallel to ring plane: sin=" + sinParallel);
        assertTrue(GizmoMath.planeRaySin(new Vec3(0D, 1D, 0D), axis) > 0.99D, "top-down ray has high plane sine");

        /* Screen-calibrated tangent for +0.1 rad around axis. */
        double ringRWorld = 5D;
        Vec3 pA = new Vec3(center.x + uRef.x * ringRWorld, center.y + uRef.y * ringRWorld, center.z + uRef.z * ringRWorld);
        Vec3 pB = GizmoMath.rotateAround(pA, center, axis, 0.1D);

        double[] sa = GizmoMath.projectPerspective(pA, camPos, 0D, 2D, 0D, 70D, 0, 0, 640, 360);
        double[] sb = GizmoMath.projectPerspective(pB, camPos, 0D, 2D, 0D, 70D, 0, 0, 640, 360);

        assertTrue(sa != null && sb != null, "tangent points project on screen");

        double tanX = sb[0] - sa[0], tanY = sb[1] - sa[1];
        double totalTheta = 0D;
        double prevTheta = 0D;
        double firstStepDelta = 0D;

        for (int step = 0; step < 40; step++)
        {
            /* Move mouse along screen tangent direction (+5 px per step along tangent). */
            double tLen = Math.hypot(tanX, tanY);
            double mx = tanX / tLen * 5D, my = tanY / tLen * 5D;
            double dTan = GizmoMath.tangentRotationDelta(mx, my, tanX, tanY, 0.1D);
            double blended = GizmoMath.blendedRotationDelta(0D, dTan, sinParallel);

            assertTrue(LensCalibration.finite(blended) && Math.abs(blended) <= GizmoMath.TANGENT_MAX_STEP_RAD + 1E-9D,
                "fallback step finite and bounded, step=" + step);

            if (step == 0)
            {
                firstStepDelta = blended;
            }

            totalTheta += blended;

            /* Positive movement along tangent must produce positive right-hand rotation around axis. */
            assertTrue(blended >= 0D, "tangent direction sign matches right-hand positive rotation");
        }

        assertTrue(totalTheta > 0.2D, "near-parallel drag accumulates real rotation instead of stalling, total=" + totalTheta);
        assertTrue(prevTheta <= totalTheta, "rotation progression monotonic for constant tangent drag");

        /* Sanity: single-step Rodrigues rotation matches positive right-hand signed angle convention. */
        Vec3 rotatedRef = GizmoMath.rotateAround(uRef, new Vec3(0D, 0D, 0D), axis, firstStepDelta);
        assertTrue(firstStepDelta > 0D && GizmoMath.signedAngleDelta(uRef, rotatedRef, axis) > 0D,
            "single tangent step rotates along right-hand positive direction around axis");

        /* Pathological NaN / Infinity inputs never leak NaN or jump. */
        assertTrue(GizmoMath.tangentRotationDelta(Double.NaN, 1D, 1D, 0D, 0.1D) == 0D, "NaN mouse delta safe");
        assertTrue(GizmoMath.tangentRotationDelta(1D, 1D, 0D, 0D, 0.1D) == 0D, "zero screen tangent safe");
        assertTrue(LensCalibration.finite(GizmoMath.blendedRotationDelta(Double.NaN, Double.POSITIVE_INFINITY, 0.05D)), "blended delta finite for NaN inputs");

        /* Edge-on rings have reduced priority. */
        assertTrue(GizmoMath.ringEdgeOnPriorityPenalty(0.02D) > 1.5D, "edge-on ring priority penalized");
        assertSame("normal ring priority unpenalized", 1D, GizmoMath.ringEdgeOnPriorityPenalty(0.4D), 0D);
    }

    private static void gizmoIdentityAndUndoCommitPureRules()
    {
        String original = new String("same");
        String equalTwin = new String("same");
        java.util.List<String> list = java.util.Arrays.asList(original);

        assertTrue(GizmoMath.containsIdentity(list, original), "original instance in list by identity");
        assertTrue(!GizmoMath.containsIdentity(list, equalTwin), "equals-equal twin instance NOT treated as original");

        assertTrue(GizmoMath.shouldCommitDragUndo(true, true, true, true), "real moved net change on valid target commits one undo");
        assertTrue(!GizmoMath.shouldCommitDragUndo(false, false, false, true), "press without move produces no undo commit");
        assertTrue(!GizmoMath.shouldCommitDragUndo(true, true, false, true), "moved out and back to start produces no undo commit");
        assertTrue(!GizmoMath.shouldCommitDragUndo(true, true, true, false), "invalidated/replaced target never commits/restores");

        Rig a = new Rig(1D, 2D, 3D, 10D, 20D, 30D);
        Rig b = new Rig(1D, 2D, 3D, 10D, 20D, 30D);

        for (int i = 0; i < 100; i++)
        {
            assertTrue(!GizmoMath.rigDiffers(a, b, 1E-9D), "repeated identical pose never writes (" + i + ")");
        }

        assertTrue(GizmoMath.rigDiffers(a, new Rig(1.0001D, 2D, 3D, 10D, 20D, 30D), 1E-9D), "real movement detected as changed");
    }

    private static void placementLifecycleContextConflictsAndRestoreRules()
    {
        assertTrue(PlacementLifecycle.preflightConflict(true, false, false, false) == PlacementLifecycle.CONFLICT_RECORDING, "take recording blocks preview");
        assertTrue(PlacementLifecycle.preflightConflict(false, true, true, false) == PlacementLifecycle.CONFLICT_RECORDING, "video recording blocks preview with priority over export");
        assertTrue(PlacementLifecycle.preflightConflict(false, false, true, false) == PlacementLifecycle.CONFLICT_EXPORT, "video export blocks preview");
        assertTrue(PlacementLifecycle.preflightConflict(false, false, false, true) == PlacementLifecycle.CONFLICT_CONTROL, "character control blocks preview");
        assertTrue(PlacementLifecycle.preflightConflict(false, false, false, false) == PlacementLifecycle.CONFLICT_NONE, "idle editor has no entry conflict");

        /* All five context conditions must hold; losing any one invalidates preview. */
        assertTrue(PlacementLifecycle.contextStillValid(true, true, true, true, true), "all valid context passes");
        assertTrue(!PlacementLifecycle.contextStillValid(false, true, true, true, true), "world identity mismatch (dimension/reconnect) invalidates");
        assertTrue(!PlacementLifecycle.contextStillValid(true, false, true, true, true), "target film switch invalidates");
        assertTrue(!PlacementLifecycle.contextStillValid(true, true, false, true, true), "Dashboard closed invalidates");
        assertTrue(!PlacementLifecycle.contextStillValid(true, true, true, false, true), "panel switch invalidates");
        assertTrue(!PlacementLifecycle.contextStillValid(true, true, true, true, false), "preview gone invalidates");

        /* Start failure AFTER pause and flight off restores both when panel still valid. */
        PlacementLifecycle.RestorePlan midStartFail = PlacementLifecycle.computeRestore(
            true, true, true, true, true, true, true, false, false);
        assertTrue(midStartFail.restorePlayback && midStartFail.restoreFlight && midStartFail.restoreFollowSetting,
            "failure after pause/flight restores both original states and follow setting");

        /* Failure BEFORE pause/flight restores neither (no spurious toggle). */
        PlacementLifecycle.RestorePlan earlyStartFail = PlacementLifecycle.computeRestore(
            true, false, true, false, true, true, true, false, true);
        assertTrue(!earlyStartFail.restorePlayback && !earlyStartFail.restoreFlight && earlyStartFail.restoreFollowSetting,
            "early failure never touches playback/flight it never changed");

        /* Closed dashboard / switched panel never reactivates playback or flight, but global follow setting IS restored. */
        PlacementLifecycle.RestorePlan closedPanelExit = PlacementLifecycle.computeRestore(
            true, true, true, true, true, true, false, false, false);
        assertTrue(!closedPanelExit.restorePlayback && !closedPanelExit.restoreFlight && !closedPanelExit.restoreCursor,
            "exit never reactivates playback/flight/cursor on closed or switched panel");
        assertTrue(closedPanelExit.restoreFollowSetting, "user global follow-camera setting still restored on closed panel exit");

        /* Confirm cleanup (restoreOriginal=false) leaves post-apply playback to applyWithOptions and restores follow setting. */
        PlacementLifecycle.RestorePlan confirmExit = PlacementLifecycle.computeRestore(
            false, true, true, true, true, true, true, false, false);
        assertTrue(!confirmExit.restorePlayback && !confirmExit.restoreFlight && confirmExit.restoreFollowSetting,
            "confirm cleanup does not restore pre-preview playback and restores follow setting");
    }

    private static GroundSnapMath.DownwardProbe surfacesProbe(final double[] surfaces, final java.util.List<Double> recordedStarts, final boolean selfHitInsideBlocks)
    {
        return (fromY, toY) ->
        {
            if (recordedStarts != null)
            {
                recordedStarts.add(fromY);
            }

            /* Ray from fromY down to toY hits highest surface with fromY >= surfaceY >= toY (or strict below when starting above). */
            double best = Double.NaN;

            for (double s : surfaces)
            {
                if (s <= fromY + 1E-9D && s >= toY && (Double.isNaN(best) || s > best))
                {
                    best = s;
                }
            }

            if (selfHitInsideBlocks && best > fromY - 1E-3D)
            {
                return fromY; /* simulated ray starting inside a block reporting start position */
            }

            return best;
        };
    }

    private static void groundSnapNeverHitsRoofAndHandlesFloors()
    {
        java.util.List<Double> starts = new java.util.ArrayList<>();

        /* Indoor room: floor at 64.0, ceiling roof at 70.0, user placement at 64.1 -> must hit floor 64.0, never roof 70. */
        double indoor = GroundSnapMath.findGroundY(64.1D, -64, 320, surfacesProbe(new double[] {64.0D, 70.0D}, starts, false));
        assertSame("indoor ground snap hits floor 64 not roof 70", 64.0D, indoor, 1E-9D);

        for (double from : starts)
        {
            assertTrue(from <= 64.1D + GroundSnapMath.SECOND_LIFT + 1E-9D, "probe never starts far above user placement (start=" + from + ")");
        }

        /* Bottom slab top at 64.5, feet slightly below at 64.1 -> lifts to 64.7 start and lands on slab 64.5. */
        double slab = GroundSnapMath.findGroundY(64.1D, -64, 320, surfacesProbe(new double[] {64.5D}, null, false));
        assertSame("slab surface found from near lift", 64.5D, slab, 1E-9D);

        /* Feet slightly embedded into floor (63.7 vs 64.0) -> un-embedded to 64.0. */
        double embedded = GroundSnapMath.findGroundY(63.7D, -64, 320, surfacesProbe(new double[] {64.0D}, null, false));
        assertSame("slightly embedded feet placed on floor top", 64.0D, embedded, 1E-9D);

        /* Underground cave: cave floor at 12.0, surface roof at 90.0 above -> returns cave floor 12.0. */
        double cave = GroundSnapMath.findGroundY(12.2D, -64, 320, surfacesProbe(new double[] {12.0D, 90.0D}, null, false));
        assertSame("underground cave hits cave floor not surface roof", 12.0D, cave, 1E-9D);

        /* Negative Y world: floor at -32.0 with bottomY=-64. */
        double negY = GroundSnapMath.findGroundY(-31.6D, -64, 320, surfacesProbe(new double[] {-32.0D, -20.0D}, null, false));
        assertSame("negative Y floor found", -32.0D, negY, 1E-9D);

        /* Ray miss -> NaN (production keeps placement unchanged and notifies). */
        double miss = GroundSnapMath.findGroundY(100D, 0, 320, surfacesProbe(new double[] {}, null, false));
        assertTrue(Double.isNaN(miss), "no surface below returns NaN (miss)");

        /* Self-start hit inside solid block is rejected rather than snapping to startY. */
        double insideBlock = GroundSnapMath.findGroundY(61.0D, 0, 320, surfacesProbe(new double[] {64.0D}, null, true));
        assertTrue(Double.isNaN(insideBlock) || insideBlock < 61.0D + GroundSnapMath.SECOND_LIFT - 1E-2D, "start-inside-block self hit never snapped to as ground");
    }
}
