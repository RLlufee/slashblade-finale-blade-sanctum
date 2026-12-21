package qwq.qingyi.annihilationblade.infinity_stellaris.pattern;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * SE 2「真·物理宇宙弦切（Cosmic String Cut）」双端共享拓扑、相对论扭结与拓扑重连契约（零客户端依赖）。
 */
public final class StringCutPattern {
    public static final int KIND_BIND_START = 0;
    public static final int KIND_DETONATE_SYNC = 1;

    public static final int DEFAULT_BIND_TICKS = 20;
    public static final int MAX_SEVER_PLANES = 6;
    public static final int MAX_SCREEN_SEGMENTS = 24;
    public static final int MAX_LOOPS = 8;
    public static final int MAX_GROUND_SCARS = 4;

    public static final int SEG_KIND_PRIMARY = 0;
    public static final int SEG_KIND_BOUNDARY = 1;
    public static final int SEG_KIND_RECOIL = 2;

    private StringCutPattern() {
    }

    public static int packIntParam(int bindTicks, float rollDeg, int packetKind, boolean shiftExtended) {
        int clampedBind = Mth.clamp(bindTicks, 2, 63);
        float wrappedRoll = Mth.wrapDegrees(rollDeg);
        int rollQuant = Mth.clamp(Math.round(((wrappedRoll + 180.0F) / 360.0F) * 4095.0F), 0, 4095);
        int kindBits = Mth.clamp(packetKind, 0, 15);
        int shiftBit = shiftExtended ? 1 : 0;
        return clampedBind | (rollQuant << 6) | (kindBits << 18) | (shiftBit << 22);
    }

    public static int unpackBindTicks(int intParam) {
        return Mth.clamp(intParam & 0x3F, 2, 63);
    }

    public static float unpackRollDeg(int intParam) {
        int rollQuant = (intParam >>> 6) & 0xFFF;
        return (rollQuant / 4095.0F) * 360.0F - 180.0F;
    }

    public static int unpackPacketKind(int intParam) {
        return (intParam >>> 18) & 0xF;
    }

    public static boolean unpackShiftExtended(int intParam) {
        return ((intParam >>> 22) & 1) != 0;
    }

    public static int packTargetBindMeta(float width, float height, boolean preserveDeath) {
        int wCm = Mth.clamp(Math.round(width * 100.0F), 35, 1023);
        int hCm = Mth.clamp(Math.round(height * 100.0F), 45, 1023);
        return wCm | (hCm << 10) | (preserveDeath ? (1 << 20) : 0);
    }

    public static float unpackTargetWidth(int meta) {
        int wCm = meta & 0x3FF;
        return wCm < 35 ? 0.85F : wCm / 100.0F;
    }

    public static float unpackTargetHeight(int meta) {
        int hCm = (meta >>> 10) & 0x3FF;
        return hCm < 45 ? 1.85F : hCm / 100.0F;
    }

    public static boolean unpackTargetBindPreserve(int meta) {
        return ((meta >>> 20) & 1) != 0;
    }

    public static int packTargetDetonateMeta(boolean hitConfirmed, boolean killed, boolean preserveDeath) {
        return (hitConfirmed ? 1 : 0) | (killed ? 2 : 0) | (preserveDeath ? 4 : 0);
    }

    public static boolean unpackDetonateHit(int meta) {
        return (meta & 1) != 0;
    }

    public static boolean unpackDetonateKilled(int meta) {
        return (meta & 2) != 0;
    }

    public static boolean unpackDetonatePreserve(int meta) {
        return (meta & 4) != 0;
    }

    public record SlashAxisFrame(
            Vec3 origin,
            Vec3 forward,
            Vec3 rightAxis,
            Vec3 upAxis,
            float rollRad,
            float visualScale
    ) {
    }

    public static SlashAxisFrame buildSlashAxisFrame(
            Vec3 origin,
            Vec3 lookDir,
            float rollDeg,
            float visualScale,
            long seed
    ) {
        Vec3 fwd = lookDir != null && lookDir.lengthSqr() > 1.0E-6 ? lookDir.normalize() : new Vec3(0.0, 0.0, 1.0);
        Vec3 worldUp = Math.abs(fwd.y) > 0.94 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 right0 = fwd.cross(worldUp).normalize();
        Vec3 up0 = right0.cross(fwd).normalize();

        float rollRad = (float) Math.toRadians(rollDeg) + (float) ((hash01(seed, 11) - 0.5) * 0.14);
        double cr = Math.cos(rollRad);
        double sr = Math.sin(rollRad);
        Vec3 rightAxis = right0.scale(cr).add(up0.scale(sr)).normalize();
        Vec3 upAxis = rightAxis.cross(fwd).normalize();
        return new SlashAxisFrame(origin, fwd, rightAxis, upAxis, rollRad, Mth.clamp(visualScale, 0.55F, 1.65F));
    }

    public record SlicePlaneData(
            float n1x, float n1y, float n1z, float d1,
            float n2x, float n2y, float n2z, float d2
    ) {
    }

    public record TargetAnchorInput(
            int index,
            Vec3 centerPos,
            float width,
            float height
    ) {
    }

    public record SkyStringSpec(
            int targetSlot,
            int branchIndex,
            Vec3 fixedAnchor,
            Vec3 axisDir,
            Vec3 kinkPerpA,
            Vec3 kinkPerpB,
            float upExtend,
            float downExtend,
            float deficitPx,
            float ksDirSign,
            float seed01,
            float kinkSpeed,
            float kinkPhaseLo,
            float kinkPhaseHi,
            float kinkAmp
    ) {
        public boolean isBoundary() {
            return this.targetSlot < 0;
        }
    }

    public record ReconnectLoopSpec(
            int targetSlot,
            Vec3 basisU,
            Vec3 basisV,
            Vec3 leftRecoilDir,
            Vec3 rightRecoilDir,
            float initialRadius,
            float maxGwRadius,
            float seed01
    ) {
    }

    public record SeverPlaneSpec(
            Vec3 origin,
            Vec3 planeNormal,
            Vec3 slipTangent,
            Vec3 spanAxis,
            float halfLength,
            float revealNorm,
            float slipScale,
            float seed01,
            boolean isMaster
    ) {
    }

    public record StringFieldTopology(
            int[] sortedInputIndices,
            List<SkyStringSpec> strings,
            List<SeverPlaneSpec> severPlanes,
            ReconnectLoopSpec[] loopSpecsByInput,
            SlicePlaneData[] slicePlanesByInput
    ) {
    }

    public static StringFieldTopology buildTopology(
            SlashAxisFrame frame,
            List<TargetAnchorInput> inputs,
            long seed,
            boolean shiftExtended
    ) {
        int n = inputs.size();
        int[] sortedIndices = new int[n];
        List<Integer> order = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            order.add(i);
        }
        order.sort(Comparator.comparingDouble(idx -> inputs.get(idx).centerPos().distanceToSqr(frame.origin())));
        for (int i = 0; i < n; i++) {
            sortedIndices[i] = order.get(i);
        }

        List<SkyStringSpec> strings = new ArrayList<>(n * 2 + 2);
        ReconnectLoopSpec[] loopSpecs = new ReconnectLoopSpec[n];
        SlicePlaneData[] slicePlanes = new SlicePlaneData[n];

        float scale = frame.visualScale();
        double rollBias = Math.sin(frame.rollRad()) * 0.24;

        for (int rank = 0; rank < n; rank++) {
            int inputIdx = sortedIndices[rank];
            TargetAnchorInput in = inputs.get(inputIdx);
            Vec3 center = in.centerPos();
            Vec3 toTarget = center.subtract(frame.origin());
            if (toTarget.lengthSqr() < 1.0E-4) {
                toTarget = frame.forward();
            } else {
                toTarget = toTarget.normalize();
            }

            Vec3 refUp = Math.abs(toTarget.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
            Vec3 viewRight = toTarget.cross(refUp).normalize();
            Vec3 viewUp = viewRight.cross(toTarget).normalize();
            Vec3 skyAnchorUp = new Vec3(0.0, 0.75, 0.0).add(viewUp.scale(0.25)).normalize();
            Vec3 skyRight = toTarget.cross(skyAnchorUp);
            if (skyRight.lengthSqr() < 1.0E-4) {
                skyRight = viewRight;
            } else {
                skyRight = skyRight.normalize();
            }
            Vec3 skyDepth = skyRight.cross(skyAnchorUp).normalize();

            double ang0 = Math.toRadians(22.0 + hash01(seed, 101 + inputIdx * 31) * 16.0) + rollBias * 0.75;
            double ang1 = Math.toRadians(23.0 + hash01(seed, 157 + inputIdx * 37) * 16.0) - rollBias * 0.75;
            double skew0 = (hash01(seed, 211 + inputIdx * 17) - 0.5) * 0.56;
            double skew1 = -(hash01(seed, 251 + inputIdx * 19) - 0.5) * 0.56;

            Vec3 dir0 = skyAnchorUp.scale(Math.cos(ang0))
                    .add(skyRight.scale(Math.sin(ang0)))
                    .add(skyDepth.scale(skew0))
                    .normalize();
            if (dir0.y < 0.0) {
                dir0 = dir0.scale(-1.0);
            }

            Vec3 dir1 = skyAnchorUp.scale(Math.cos(ang1))
                    .subtract(skyRight.scale(Math.sin(ang1)))
                    .add(skyDepth.scale(skew1))
                    .normalize();
            if (dir1.y < 0.0) {
                dir1 = dir1.scale(-1.0);
            }

            float upExt0 = (shiftExtended ? 46.0F : 38.0F) + (float) hash01(seed, 307 + inputIdx * 13) * 14.0F;
            float downExt0 = 20.0F + (float) hash01(seed, 331 + inputIdx * 13) * 10.0F;
            float upExt1 = (shiftExtended ? 44.0F : 36.0F) + (float) hash01(seed, 367 + inputIdx * 13) * 14.0F;
            float downExt1 = 20.0F + (float) hash01(seed, 397 + inputIdx * 13) * 10.0F;

            Vec3[] basis0 = new Vec3[2];
            Vec3[] basis1 = new Vec3[2];
            buildStringOrthoBasis(dir0, basis0);
            buildStringOrthoBasis(dir1, basis1);

            float seed0 = (float) hash01(seed, 421 + inputIdx * 23);
            float seed1 = (float) hash01(seed, 463 + inputIdx * 29);
            float ksSign0 = (seed0 > 0.5F ? 1.0F : -1.0F) * (0.90F + 0.35F * seed1);
            float ksSign1 = -ksSign0 * (0.85F + 0.30F * seed0);

            float deficit0 = (29.0F + 10.0F * seed0) * Mth.clamp(scale, 0.75F, 1.35F);
            float deficit1 = (27.0F + 10.0F * seed1) * Mth.clamp(scale, 0.75F, 1.35F);

            strings.add(new SkyStringSpec(
                    inputIdx, 0, center, dir0, basis0[0], basis0[1],
                    upExt0, downExt0, deficit0, ksSign0, seed0,
                    1.75F + 0.95F * seed0,
                    (float) hash01(seed, 503 + inputIdx * 11),
                    (float) hash01(seed, 541 + inputIdx * 11),
                    (0.72F + 0.42F * seed1) * Mth.clamp(scale, 0.75F, 1.35F)
            ));
            strings.add(new SkyStringSpec(
                    inputIdx, 1, center, dir1, basis1[0], basis1[1],
                    upExt1, downExt1, deficit1, ksSign1, seed1,
                    1.90F + 1.00F * seed1,
                    (float) hash01(seed, 577 + inputIdx * 13),
                    (float) hash01(seed, 613 + inputIdx * 13),
                    (0.68F + 0.42F * seed0) * Mth.clamp(scale, 0.75F, 1.35F)
            ));

            Vec3 leftRecoil = dir1.subtract(dir0);
            if (leftRecoil.lengthSqr() < 1.0E-4) {
                leftRecoil = viewRight.scale(-1.0);
            } else {
                leftRecoil = leftRecoil.normalize();
            }
            Vec3 rightRecoil = leftRecoil.scale(-1.0);

            Vec3 loopN = dir0.cross(dir1);
            if (loopN.lengthSqr() < 1.0E-4) {
                loopN = toTarget;
            } else {
                loopN = loopN.normalize();
            }
            if (loopN.dot(toTarget) < 0.0) {
                loopN = loopN.scale(-1.0);
            }
            Vec3 tiltAxis = viewUp.scale((hash01(seed, 647 + inputIdx * 17) - 0.5) * 0.70)
                    .add(viewRight.scale((hash01(seed, 673 + inputIdx * 19) - 0.5) * 0.70));
            loopN = loopN.scale(0.65).add(toTarget.scale(0.35)).add(tiltAxis).normalize();
            Vec3[] loopBasis = new Vec3[2];
            buildStringOrthoBasis(loopN, loopBasis);

            float bodySize = Math.max(in.width(), in.height() * 0.65F);
            float initLoopR = Mth.clamp(bodySize * 1.15F + 1.05F, 1.65F, 3.45F) * Mth.clamp(scale, 0.78F, 1.35F);
            float maxGwR = Mth.clamp(8.5F + bodySize * 1.65F, 9.0F, 15.5F) * Mth.clamp(scale, 0.78F, 1.35F);
            loopSpecs[inputIdx] = new ReconnectLoopSpec(
                    inputIdx, loopBasis[0], loopBasis[1], leftRecoil, rightRecoil,
                    initLoopR, maxGwR, seed0
            );

            Vec3 n1 = dir0.cross(toTarget);
            if (n1.lengthSqr() < 1.0E-4) {
                n1 = new Vec3(0.45, 0.85, 0.25);
            }
            n1 = n1.normalize();
            if (n1.y < 0.0) {
                n1 = n1.scale(-1.0);
            }

            Vec3 n2 = toTarget.cross(dir1);
            if (n2.lengthSqr() < 1.0E-4) {
                n2 = new Vec3(-0.45, 0.85, -0.25);
            }
            n2 = n2.normalize();
            if (n2.y < 0.0) {
                n2 = n2.scale(-1.0);
            }

            float h = Math.max(0.55F, in.height());
            float cutY1 = h * (0.56F + (float) ((hash01(seed, 727 + inputIdx * 13) - 0.5) * 0.06));
            float cutY2 = h * (0.44F + (float) ((hash01(seed, 761 + inputIdx * 17) - 0.5) * 0.06));
            slicePlanes[inputIdx] = new SlicePlaneData(
                    (float) n1.x, (float) n1.y, (float) n1.z, cutY1 * (float) n1.y,
                    (float) n2.x, (float) n2.y, (float) n2.z, cutY2 * (float) n2.y
            );
        }

        if (n == 1) {
            Vec3 tCenter = inputs.get(0).centerPos();
            Vec3 toTarget = tCenter.subtract(frame.origin());
            double tDist = Math.max(4.0, toTarget.length());
            Vec3 dirFwd = toTarget.lengthSqr() > 1.0E-4 ? toTarget.normalize() : frame.forward();
            Vec3 refUp = Math.abs(dirFwd.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
            Vec3 sideRight = dirFwd.cross(refUp).normalize();
            Vec3 sideUp = sideRight.cross(dirFwd).normalize();
            double lateral = Mth.clamp(tDist * 0.42, 3.8, 9.5);

            for (int b = 0; b < 2; b++) {
                double sign = (b == 0) ? -1.0 : 1.0;
                double fwdShift = (b == 0 ? 2.4 : 3.2) + hash01(seed, 809 + b * 23) * 2.5;
                Vec3 bAnchor = tCenter.add(sideRight.scale(sign * lateral)).add(dirFwd.scale(fwdShift));
                double bAng = Math.toRadians(14.0 + hash01(seed, 853 + b * 29) * 14.0) * sign;
                Vec3 bDir = sideUp.scale(Math.cos(bAng))
                        .add(sideRight.scale(Math.sin(bAng)))
                        .add(dirFwd.scale((b == 0 ? -0.14 : 0.16)))
                        .normalize();
                if (bDir.y < 0.0) {
                    bDir = bDir.scale(-1.0);
                }
                Vec3[] bBasis = new Vec3[2];
                buildStringOrthoBasis(bDir, bBasis);
                float bSeed = (float) hash01(seed, 907 + b * 31);
                strings.add(new SkyStringSpec(
                        -1, b, bAnchor, bDir, bBasis[0], bBasis[1],
                        46.0F, 24.0F, 24.0F * Mth.clamp(scale, 0.75F, 1.35F),
                        (float) (-sign * 0.95), bSeed,
                        1.65F + 0.85F * bSeed,
                        (float) hash01(seed, 947 + b * 17),
                        (float) hash01(seed, 983 + b * 19),
                        0.82F * Mth.clamp(scale, 0.75F, 1.35F)
                ));
            }
        }

        List<SeverPlaneSpec> severPlanes = buildSeverPlanes(frame, inputs, sortedIndices, seed, shiftExtended);
        return new StringFieldTopology(sortedIndices, strings, severPlanes, loopSpecs, slicePlanes);
    }

    private static List<SeverPlaneSpec> buildSeverPlanes(
            SlashAxisFrame frame,
            List<TargetAnchorInput> inputs,
            int[] sortedIndices,
            long seed,
            boolean shiftExtended
    ) {
        List<SeverPlaneSpec> planes = new ArrayList<>(MAX_SEVER_PLANES);
        if (inputs.isEmpty()) {
            return planes;
        }

        Vec3 primaryPos = inputs.get(sortedIndices[0]).centerPos();
        Vec3 avgPos = Vec3.ZERO;
        for (int i = 0; i < inputs.size(); i++) {
            avgPos = avgPos.add(inputs.get(i).centerPos());
        }
        avgPos = avgPos.scale(1.0 / inputs.size());
        Vec3 masterOrigin = primaryPos.scale(0.62).add(avgPos.scale(0.38));

        Vec3 toMaster = masterOrigin.subtract(frame.origin());
        Vec3 viewFwd = toMaster.lengthSqr() > 1.0E-4 ? toMaster.normalize() : frame.forward();
        Vec3 refUp = Math.abs(viewFwd.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 viewRight = viewFwd.cross(refUp).normalize();
        Vec3 viewUp = viewRight.cross(viewFwd).normalize();

        double baseRoll = Math.sin(frame.rollRad()) * 0.42 + (hash01(seed, 1103) > 0.5 ? 0.24 : -0.24);
        double masterAng = Mth.clamp(baseRoll, -0.62, 0.62);
        Vec3 masterSlip = viewRight.scale(Math.cos(masterAng)).add(viewUp.scale(Math.sin(masterAng))).normalize();
        Vec3 masterNormal = masterSlip.cross(viewFwd).normalize();
        masterNormal = masterNormal.scale(0.95).add(viewFwd.scale((hash01(seed, 1129) - 0.5) * 0.28)).normalize();
        masterSlip = masterSlip.subtract(masterNormal.scale(masterSlip.dot(masterNormal))).normalize();
        Vec3 masterSpan = masterNormal.cross(masterSlip).normalize();

        float masterHalfLen = (shiftExtended ? 78.0F : 58.0F) * Mth.clamp(frame.visualScale(), 0.78F, 1.45F);
        planes.add(new SeverPlaneSpec(
                masterOrigin, masterNormal, masterSlip, masterSpan,
                masterHalfLen, 0.58F, 1.0F, (float) hash01(seed, 1151), true
        ));

        double[] slashAnglesDeg = {54.0, -62.0, 112.0, -28.0, 78.0};
        int subCount = Math.min(MAX_SEVER_PLANES - 1, Math.max(4, Math.min(5, inputs.size() + 2)));
        for (int k = 0; k < subCount; k++) {
            int targetIdx = sortedIndices[k % sortedIndices.length];
            TargetAnchorInput ti = inputs.get(targetIdx);
            Vec3 tCenter = ti.centerPos();
            Vec3 jitter = viewRight.scale((hash01(seed, 1201 + k * 29) - 0.5) * 0.85)
                    .add(viewUp.scale((hash01(seed, 1237 + k * 31) - 0.5) * 0.65));
            Vec3 pOrigin = (k < inputs.size()) ? tCenter : tCenter.add(jitter);

            double angRad = masterAng + Math.toRadians(slashAnglesDeg[k]) + (hash01(seed, 1277 + k * 37) - 0.5) * 0.24;
            Vec3 pSlip = viewRight.scale(Math.cos(angRad)).add(viewUp.scale(Math.sin(angRad))).normalize();
            Vec3 pNorm = pSlip.cross(viewFwd);
            if (pNorm.lengthSqr() < 1.0E-4) {
                pNorm = viewUp;
            } else {
                pNorm = pNorm.normalize();
            }
            double depthTilt = (hash01(seed, 1307 + k * 41) - 0.5) * 0.42;
            pNorm = pNorm.scale(0.92).add(viewFwd.scale(depthTilt)).normalize();
            pSlip = pSlip.subtract(pNorm.scale(pSlip.dot(pNorm))).normalize();
            Vec3 pSpan = pNorm.cross(pSlip).normalize();

            float revealNorm = 0.02F + k * 0.095F;
            float halfLen = (24.0F + 16.0F * (float) hash01(seed, 1361 + k * 19)) * Mth.clamp(frame.visualScale(), 0.78F, 1.40F);
            float slipScale = (0.52F + 0.24F * (float) hash01(seed, 1399 + k * 23)) * ((k & 1) == 0 ? 1.0F : -1.0F);
            planes.add(new SeverPlaneSpec(
                    pOrigin, pNorm, pSlip, pSpan,
                    halfLen, revealNorm, slipScale, (float) hash01(seed, 1433 + k * 17), false
            ));
        }

        return planes;
    }

    public static int buildKinkPolyline(
            SkyStringSpec spec,
            Vec3 liveAnchor,
            float tau01,
            float ageSec,
            boolean highDetail,
            Vec3[] outPts
    ) {
        float tau = Mth.clamp(tau01, 0.0F, 1.0F);
        float travelPhase = ageSec * spec.kinkSpeed() * (1.0F + 1.45F * tau * tau);
        float tensionAmp = spec.kinkAmp() * (0.78F + 0.56F * tau);

        Vec3 endLo = liveAnchor.subtract(spec.axisDir().scale(spec.downExtend()));
        Vec3 endHi = liveAnchor.add(spec.axisDir().scale(spec.upExtend()));

        float microAmp = 0.032F * (0.35F + 0.65F * tau);
        Vec3 ptCenter = liveAnchor.add(spec.kinkPerpA().scale(microAmp * Math.sin(travelPhase * 18.0 + spec.seed01() * 19.0)));

        float wavePos = spec.kinkPhaseHi() + travelPhase * 0.92F;
        float triHi = triangleWave(wavePos);
        float sKink = Mth.lerp(triHi, 2.20F, Math.min(spec.upExtend() * 0.36F, 14.5F));
        float flipSign = (((int) Math.floor(wavePos) & 1) == 0) ? 1.0F : -1.0F;
        float env = 0.58F + 0.42F * (float) Math.sin(Math.PI * triHi);
        float spinAng = travelPhase * 2.4F + spec.seed01() * Mth.TWO_PI;
        Vec3 kinkDir = spec.kinkPerpA().scale(Math.cos(spinAng) * flipSign)
                .add(spec.kinkPerpB().scale(Math.sin(spinAng) * 0.72F * flipSign));

        if (!highDetail) {
            Vec3 ptPeak = liveAnchor.add(spec.axisDir().scale(sKink)).add(kinkDir.scale(tensionAmp * env));
            outPts[0] = endLo;
            outPts[1] = ptCenter;
            outPts[2] = ptPeak;
            outPts[3] = endHi;
            return 4;
        }

        float zSpan = 2.45F + 0.75F * spec.seed01();
        Vec3 ptKinkA = liveAnchor.add(spec.axisDir().scale(sKink)).add(kinkDir.scale(tensionAmp * 0.95F * env));
        Vec3 ptKinkB = liveAnchor.add(spec.axisDir().scale(sKink + zSpan)).add(kinkDir.scale(-tensionAmp * 0.72F * env));

        outPts[0] = endLo;
        outPts[1] = ptCenter;
        outPts[2] = ptKinkA;
        outPts[3] = ptKinkB;
        outPts[4] = endHi;
        return 5;
    }

    public static void buildIntercommutationBranches(
            SkyStringSpec spec0,
            SkyStringSpec spec1,
            ReconnectLoopSpec loopSpec,
            Vec3 center,
            float postSnapSec,
            Vec3[] outLeft,
            Vec3[] outRight
    ) {
        float t = Math.max(0.0F, postSnapSec);
        float recoilDist = 0.55F + (float) (1.0 - Math.exp(-t * 9.5)) * 4.85F + t * 5.2F;
        float whip = (float) (Math.sin(t * 52.0 + loopSpec.seed01() * 6.283) * Math.exp(-t * 5.5)) * 0.32F;

        Vec3 apexL = center.add(loopSpec.leftRecoilDir().scale(recoilDist))
                .add(spec0.kinkPerpB().scale(whip));
        Vec3 apexR = center.add(loopSpec.rightRecoilDir().scale(recoilDist))
                .add(spec1.kinkPerpB().scale(-whip));

        outLeft[0] = center.subtract(spec0.axisDir().scale(spec0.downExtend()));
        outLeft[1] = apexL;
        outLeft[2] = center.add(spec1.axisDir().scale(spec1.upExtend()));

        outRight[0] = center.subtract(spec1.axisDir().scale(spec1.downExtend()));
        outRight[1] = apexR;
        outRight[2] = center.add(spec0.axisDir().scale(spec0.upExtend()));
    }

    public static float triangleWave(float x) {
        float f = x - (float) Math.floor(x);
        return f < 0.5F ? (f * 2.0F) : (2.0F - f * 2.0F);
    }

    public static void buildStringOrthoBasis(Vec3 dirNorm, Vec3[] outBasis) {
        Vec3 refUp = Math.abs(dirNorm.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 perpA = dirNorm.cross(refUp).normalize();
        Vec3 perpB = dirNorm.cross(perpA).normalize();
        outBasis[0] = perpA;
        outBasis[1] = perpB;
    }

    public static double hash01(long seed, int salt) {
        long z = seed + 0x9E3779B97F4A7C15L * (salt + 1L);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        return ((z >>> 11) & 0x1FFFFFFFFFFFFFL) / (double) (1L << 53);
    }
}
