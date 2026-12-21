package qwq.qingyi.annihilationblade.render_engine.world;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;

/**
 * 通用渲染引擎非破坏真实世界 3D 空间切片调度中心（26.1.2 Track B 统一收敛版）。
 * <p>
 * MC 26.1.2 原版区块渲染已全量迁入 Blaze3D 私有管线且整合包常驻 Sodium 0.9.1，本类保留全部多平面/蓝图提交与查询 API，
 * 并将几何轨（Track A）统一无感收敛至高精度 R32F 深度 3D 重建轨（Track B，{@link ActiveTrack#DEPTH_RECONSTRUCT}），
 * 无需 {@code TerminusWorldSliceMixin}，确保原版与 Sodium/Iris 下行为 100% 一致、零渲染冲突。
 */
public final class WorldSliceController {
    public static final int MAX_PLANES = 2;
    public static final int MAX_SECTORS = 4;

    public enum ActiveTrack {
        NONE,
        GEOMETRY_MIXIN,
        DEPTH_RECONSTRUCT
    }

    @Nullable private static volatile EngineShaderProgram chunkSliceShader;
    @Nullable private static volatile EngineShaderProgram chunkBlueprintShader;

    private static boolean bpFrameActive;
    private static double bpCenterX, bpCenterY, bpCenterZ;
    private static float bpOuterR, bpVoidR, bpFrontR, bpRestoreR, bpWeight, bpPhase, bpTimeSec;

    private static boolean frameActive;
    private static int planeCount;
    private static int sectorCount;
    private static double anchorX, anchorY, anchorZ;
    private static float effectRadius = 38.0F;
    private static float sliceProgress;
    private static float edgeGlow;
    private static float blueprintMix;
    private static float timeSec;

    private static final float[] planeNx = new float[MAX_PLANES];
    private static final float[] planeNy = new float[MAX_PLANES];
    private static final float[] planeNz = new float[MAX_PLANES];
    private static final float[] planeD = new float[MAX_PLANES];

    private static final float[] sectorDispX = new float[MAX_SECTORS];
    private static final float[] sectorDispY = new float[MAX_SECTORS];
    private static final float[] sectorDispZ = new float[MAX_SECTORS];
    private static final float[] sectorTiltRad = new float[MAX_SECTORS];
    private static final float[] sectorRotAx = new float[MAX_SECTORS];
    private static final float[] sectorRotAy = new float[MAX_SECTORS];
    private static final float[] sectorRotAz = new float[MAX_SECTORS];

    private static ActiveTrack lastTrack = ActiveTrack.NONE;
    private static long lastActiveNano;

    private WorldSliceController() {
    }

    public static void bindChunkShader(@Nullable EngineShaderProgram shader) {
        chunkSliceShader = shader;
    }

    public static void bindBlueprintChunkShader(@Nullable EngineShaderProgram shader) {
        chunkBlueprintShader = shader;
    }

    @Nullable
    public static EngineShaderProgram chunkShader() {
        return chunkSliceShader;
    }

    /** 26.1.2 统一走 Track B，恒返回 {@code true}。 */
    public static boolean isThirdPartyChunkRendererPresent() {
        return true;
    }

    /** 提交当前活跃的 3D 世界空间切片状态并自动锁定相机脚下安全锚区。 */
    public static void submitWorldSlice(
            Vec3 anchorWorld,
            Vec3 cameraPos,
            Vector3f p0Normal,
            Vector3f p0SlideDir,
            float p0DistOffset,
            @Nullable Vector3f p1Normal,
            @Nullable Vector3f p1SlideDir,
            float p1DistOffset,
            float slideProgress01,
            float slideMeters,
            float tiltDegrees,
            float radiusMeters,
            float glowStrength,
            float blueprintWeight,
            float elapsedSec,
            boolean configAllowGeometry
    ) {
        float prog = Mth.clamp(slideProgress01, 0.0F, 1.0F);
        if (prog <= 0.002F && glowStrength <= 0.005F) {
            return;
        }
        if (frameActive && prog < sliceProgress * 0.95F) {
            return;
        }

        Vector3f n0 = new Vector3f(p0Normal);
        if (n0.lengthSquared() < 1.0E-5F) {
            n0.set(0.38F, 0.86F, 0.34F);
        }
        n0.normalize();
        Vector3f t0 = new Vector3f(p0SlideDir);
        t0.fma(-t0.dot(n0), n0);
        if (t0.lengthSquared() < 1.0E-5F) {
            t0.set(-n0.z, 0.0F, n0.x);
            if (t0.lengthSquared() < 1.0E-5F) {
                t0.set(1.0F, 0.0F, 0.0F);
            }
        }
        t0.normalize();

        boolean dual = p1Normal != null && p1Normal.lengthSquared() > 1.0E-4F;
        Vector3f n1 = new Vector3f();
        Vector3f t1 = new Vector3f();
        if (dual) {
            n1.set(p1Normal).normalize();
            if (Math.abs(n0.dot(n1)) > 0.88F) {
                dual = false;
            } else {
                if (p1SlideDir != null && p1SlideDir.lengthSquared() > 1.0E-4F) {
                    t1.set(p1SlideDir);
                } else {
                    t1.set(n0).cross(n1);
                }
                t1.fma(-t1.dot(n1), n1);
                if (t1.lengthSquared() < 1.0E-5F) {
                    t1.set(0.0F, 1.0F, 0.0F).fma(-n1.y, n1);
                }
                t1.normalize();
            }
        }

        frameActive = true;
        lastActiveNano = System.nanoTime();
        anchorX = anchorWorld.x;
        anchorY = anchorWorld.y;
        anchorZ = anchorWorld.z;
        effectRadius = Mth.clamp(radiusMeters, 14.0F, 96.0F);
        sliceProgress = prog;
        edgeGlow = Mth.clamp(glowStrength, 0.0F, 3.0F);
        blueprintMix = Mth.clamp(blueprintWeight, 0.0F, 1.0F);
        timeSec = elapsedSec;

        planeCount = dual ? 2 : 1;
        sectorCount = dual ? 4 : 2;

        planeNx[0] = n0.x; planeNy[0] = n0.y; planeNz[0] = n0.z; planeD[0] = p0DistOffset;
        if (dual) {
            planeNx[1] = n1.x; planeNy[1] = n1.y; planeNz[1] = n1.z; planeD[1] = p1DistOffset;
        } else {
            planeNx[1] = 0.0F; planeNy[1] = 1.0F; planeNz[1] = 0.0F; planeD[1] = 0.0F;
        }

        float camRelX = (float) (cameraPos.x - anchorX);
        float camRelY = (float) (cameraPos.y - 1.5 - anchorY);
        float camRelZ = (float) (cameraPos.z - anchorZ);
        int camBit0 = (camRelX * planeNx[0] + camRelY * planeNy[0] + camRelZ * planeNz[0] - planeD[0]) >= 0.0F ? 1 : 0;
        int camBit1 = dual && ((camRelX * planeNx[1] + camRelY * planeNy[1] + camRelZ * planeNz[1] - planeD[1]) >= 0.0F) ? 1 : 0;
        int camSector = camBit0 | (camBit1 << 1);

        float maxSlide = Mth.clamp(slideMeters, 0.0F, 2.85F) * prog;
        float maxTiltRad = (float) Math.toRadians(Mth.clamp(tiltDegrees, 0.0F, 8.5F)) * prog;

        float[] rawDx = new float[MAX_SECTORS];
        float[] rawDy = new float[MAX_SECTORS];
        float[] rawDz = new float[MAX_SECTORS];
        for (int s = 0; s < sectorCount; s++) {
            float s0 = ((s & 1) != 0) ? 1.0F : -1.0F;
            float s1 = dual ? (((s & 2) != 0) ? 1.0F : -1.0F) : 0.0F;
            float dx = t0.x * (s0 * maxSlide * 0.62F) + n0.x * (s0 * maxSlide * 0.14F);
            float dy = t0.y * (s0 * maxSlide * 0.62F) + n0.y * (s0 * maxSlide * 0.14F) + (s0 > 0.0F ? maxSlide * 0.12F : 0.0F);
            float dz = t0.z * (s0 * maxSlide * 0.62F) + n0.z * (s0 * maxSlide * 0.14F);
            if (dual) {
                dx += t1.x * (s1 * maxSlide * 0.42F) + n1.x * (s1 * maxSlide * 0.10F);
                dy += t1.y * (s1 * maxSlide * 0.42F) + n1.y * (s1 * maxSlide * 0.10F) + (s1 > 0.0F ? maxSlide * 0.08F : 0.0F);
                dz += t1.z * (s1 * maxSlide * 0.42F) + n1.z * (s1 * maxSlide * 0.10F);
            }
            rawDx[s] = dx;
            rawDy[s] = dy;
            rawDz[s] = dz;
        }

        float baseDx = rawDx[camSector];
        float baseDy = rawDy[camSector];
        float baseDz = rawDz[camSector];
        Vector3f tiltAxis0 = new Vector3f(t0).cross(n0);
        if (tiltAxis0.lengthSquared() < 1.0E-5F) {
            tiltAxis0.set(0.0F, 0.0F, 1.0F);
        } else {
            tiltAxis0.normalize();
        }

        for (int s = 0; s < sectorCount; s++) {
            sectorDispX[s] = rawDx[s] - baseDx;
            sectorDispY[s] = rawDy[s] - baseDy;
            sectorDispZ[s] = rawDz[s] - baseDz;
            if (s == camSector) {
                sectorTiltRad[s] = 0.0F;
                sectorRotAx[s] = 0.0F; sectorRotAy[s] = 1.0F; sectorRotAz[s] = 0.0F;
            } else {
                float sign = ((s & 1) != 0 ? 1.0F : -1.0F) * (dual && (s & 2) != 0 ? -0.75F : 1.0F);
                sectorTiltRad[s] = maxTiltRad * sign;
                sectorRotAx[s] = tiltAxis0.x;
                sectorRotAy[s] = tiltAxis0.y;
                sectorRotAz[s] = tiltAxis0.z;
            }
        }
        lastTrack = ActiveTrack.DEPTH_RECONSTRUCT;
    }

    public static void beginWorldFrame() {
        frameActive = false;
        sliceProgress = 0.0F;
        edgeGlow = 0.0F;
        blueprintMix = 0.0F;
        planeCount = 0;
        sectorCount = 0;
        bpFrameActive = false;
        bpWeight = 0.0F;
        lastTrack = ActiveTrack.NONE;
    }

    public static void endWorldFrame() {
        if (frameActive && (System.nanoTime() - lastActiveNano) > 120_000_000L) {
            clear();
        }
    }

    public static void clear() {
        frameActive = false;
        sliceProgress = 0.0F;
        edgeGlow = 0.0F;
        blueprintMix = 0.0F;
        planeCount = 0;
        sectorCount = 0;
        bpFrameActive = false;
        bpWeight = 0.0F;
        lastTrack = ActiveTrack.NONE;
    }

    public static void submitWorldBlueprint(
            Vec3 centerWorld,
            float outerR,
            float voidR,
            float frontR,
            float restoreR,
            float weight,
            float phase,
            float timeSecValue,
            boolean allowGeometry
    ) {
        if (centerWorld == null || outerR <= 0.1F || weight <= 0.005F) {
            return;
        }
        if (bpFrameActive && weight < bpWeight * 0.95F) {
            return;
        }
        bpFrameActive = true;
        bpCenterX = centerWorld.x;
        bpCenterY = centerWorld.y;
        bpCenterZ = centerWorld.z;
        bpOuterR = outerR;
        bpVoidR = Math.max(0.0F, voidR);
        bpFrontR = Math.max(0.0F, frontR);
        bpRestoreR = Math.max(0.0F, restoreR);
        bpWeight = Mth.clamp(weight, 0.0F, 1.0F);
        bpPhase = phase;
        bpTimeSec = timeSecValue;
        lastActiveNano = System.nanoTime();
    }

    /** 26.1.2 全轨收敛至 Track B（Stage 4 深度重建），恒返回 {@code false}。 */
    public static boolean isBlueprintTrackActive() {
        return false;
    }

    /** 26.1.2 全轨收敛至 Track B（Stage 4 深度重建），恒返回 {@code false}。 */
    public static boolean isGeometryTrackActive() {
        if (frameActive && sliceProgress > 0.004F) {
            lastTrack = ActiveTrack.DEPTH_RECONSTRUCT;
        }
        return false;
    }

    public static boolean isActive() { return frameActive && (sliceProgress > 0.002F || edgeGlow > 0.005F); }
    public static ActiveTrack lastTrack() { return lastTrack; }
    public static int sectorCount() { return sectorCount; }
    public static int planeCount() { return planeCount; }
    public static float sliceProgress() { return sliceProgress; }
    public static float edgeGlow() { return edgeGlow; }
    public static float blueprintMix() { return blueprintMix; }
    public static float effectRadius() { return effectRadius; }
    public static double anchorX() { return anchorX; }
    public static double anchorY() { return anchorY; }
    public static double anchorZ() { return anchorZ; }
    public static float planeNx(int i) { return planeNx[i]; }
    public static float planeNy(int i) { return planeNy[i]; }
    public static float planeNz(int i) { return planeNz[i]; }
    public static float planeD(int i) { return planeD[i]; }
    public static float sectorDispX(int s) { return sectorDispX[s]; }
    public static float sectorDispY(int s) { return sectorDispY[s]; }
    public static float sectorDispZ(int s) { return sectorDispZ[s]; }
}
