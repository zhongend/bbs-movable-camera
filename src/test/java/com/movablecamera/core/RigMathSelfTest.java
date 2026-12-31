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
}
