package qwq.qingyi.annihilationblade.infinity_stellaris.pattern;

import net.minecraft.world.phys.Vec3;

/**
 * SE 4「曲率撕裂（Curvature Rupture）」双端共享协议与拓扑位打包工具（零客户端依赖）。
 */
public final class CurvaturePattern {
    public static final int MAX_SYNC_TARGETS = 32;
    public static final int MAX_VISUAL_WELLS = 8;
    public static final int MAX_CONCURRENT_DOMAINS = 2;
    public static final int EXPAND_TICKS = 12;
    public static final int DEFAULT_FADE_TICKS = 14;
    public static final int COLLAPSE_PINCH_TICKS = 6;
    public static final int COLLAPSE_TOTAL_TICKS = 34;
    public static final int COLLAPSE_SHOWCASE_TICKS = 76;
    public static final int MAX_CONCURRENT_WORMHOLES = 4;

    private CurvaturePattern() {
    }

    public static int packDomainMeta(int burstMarks, int tickInterval, int maxWells, boolean debugShowcase) {
        int b = Math.max(1, Math.min(255, burstMarks));
        int iv = Math.max(4, Math.min(255, tickInterval));
        int mw = Math.max(1, Math.min(16, maxWells));
        return (b & 0xFF) | ((iv & 0xFF) << 8) | ((mw & 0xFF) << 16) | (debugShowcase ? (1 << 24) : 0);
    }

    public static int unpackBurstMarks(int packed) {
        int v = packed & 0xFF;
        return v <= 0 ? 4 : v;
    }

    public static int unpackTickInterval(int packed) {
        int v = (packed >>> 8) & 0xFF;
        return v < 4 ? 20 : v;
    }

    public static int unpackMaxWells(int packed) {
        int v = (packed >>> 16) & 0xFF;
        return v <= 0 ? MAX_VISUAL_WELLS : Math.min(MAX_VISUAL_WELLS, v);
    }

    public static boolean isDebugShowcase(int packed) {
        return ((packed >>> 24) & 1) != 0;
    }

    public static int packTargetStrain(int marks, int subProgress255, boolean collapsingPending) {
        int m = Math.max(0, Math.min(255, marks));
        int p = Math.max(0, Math.min(255, subProgress255));
        return (m & 0xFF) | ((p & 0xFF) << 8) | (collapsingPending ? (1 << 16) : 0);
    }

    public static int unpackStrainMarks(int packed) {
        return packed & 0xFF;
    }

    public static float unpackStrainSubProgress(int packed) {
        return ((packed >>> 8) & 0xFF) / 255.0F;
    }

    public static boolean isCollapsingPending(int packed) {
        return ((packed >>> 16) & 1) != 0;
    }

    public static int packCollapseMeta(int pinchTicks, int strainLevel, boolean primaryFx, boolean debugSlowMo) {
        int p = Math.max(1, Math.min(60, pinchTicks));
        int s = Math.max(1, Math.min(255, strainLevel));
        return (p & 0xFF)
                | ((s & 0xFF) << 8)
                | (primaryFx ? (1 << 16) : 0)
                | (debugSlowMo ? (1 << 17) : 0);
    }

    public static int unpackCollapsePinchTicks(int packed) {
        int v = packed & 0xFF;
        return v <= 0 ? COLLAPSE_PINCH_TICKS : Math.min(60, v);
    }

    public static int unpackCollapseStrain(int packed) {
        int v = (packed >>> 8) & 0xFF;
        return v <= 0 ? 4 : v;
    }

    public static boolean isCollapsePrimaryFx(int packed) {
        return ((packed >>> 16) & 1) != 0;
    }

    public static boolean isCollapseDebugSlowMo(int packed) {
        return ((packed >>> 17) & 1) != 0;
    }

    public static Vec3 safeHorizontalForward(Vec3 raw) {
        if (raw == null) {
            return new Vec3(0.0, 0.0, 1.0);
        }
        double x = raw.x;
        double z = raw.z;
        double lenSq = x * x + z * z;
        if (!Double.isFinite(lenSq) || lenSq < 1.0E-6) {
            return new Vec3(0.0, 0.0, 1.0);
        }
        double inv = 1.0 / Math.sqrt(lenSq);
        return new Vec3(x * inv, 0.0, z * inv);
    }
}
