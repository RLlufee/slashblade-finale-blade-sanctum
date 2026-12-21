package qwq.qingyi.annihilationblade.infinity_stellaris.pattern;

import net.minecraft.world.phys.Vec3;
import qwq.qingyi.annihilationblade.render.FxTypes;
import qwq.qingyi.annihilationblade.render.network.FxEventPacket;
import qwq.qingyi.annihilationblade.render_engine.EngineEventPacket;

/**
 * SE 3「伽马霆爆（Gamma Thunderburst）」双端共享确定性拓扑与网络打包工具（零客户端依赖）。
 */
public final class GammaBurstPattern {
    public static final int DEFAULT_WARNING_TICKS = 12;
    public static final int DEFAULT_BEAM_TICKS = 18;
    public static final int DEFAULT_AFTERMATH_TICKS = 36;

    public static final int FLAG_SKY_OPEN = 1 << 24;
    public static final int FLAG_LOW_CEILING = 1 << 25;
    public static final int FLAG_SHOWCASE_SLOW = 1 << 26;

    public record CastSpec(
            Vec3 groundPos,
            float clearanceHeight,
            float targetElevation,
            float radius,
            float visualScale,
            int warningTicks,
            int beamTicks,
            int aftermathTicks,
            boolean skyOpen,
            boolean lowCeiling,
            boolean showcaseSlow,
            long seed,
            int casterId
    ) {
        public int totalTicks() {
            return this.warningTicks + this.beamTicks + this.aftermathTicks;
        }
    }

    public record Layout(
            int arrayLayerCount,
            float[] arrayRelY,
            float[] arrayRadius,
            float[] arrayTubeScale,
            float skyRiftRelY,
            float skyRiftRadius,
            float beamTopRelY,
            float[] condensationRelY,
            float[] condensationRadius,
            float ceilingScale
    ) {
    }

    public record SatelliteFilament(
            Vec3 topWorld,
            Vec3 bottomWorld,
            float phase01,
            float delay01,
            float colorMix
    ) {
    }

    public record LightningAnchor(
            Vec3 topWorld,
            Vec3 bottomNominalWorld,
            float radiusScale,
            float swayScale,
            int branchCount,
            float cycleTicks,
            float phaseOffset01,
            float seedBase
    ) {
    }

    private GammaBurstPattern() {
    }

    public static int packIntParam(
            int warningTicks,
            int beamTicks,
            int aftermathTicks,
            boolean skyOpen,
            boolean lowCeiling,
            boolean showcaseSlow
    ) {
        int w = clampByte(warningTicks, 4, 180);
        int b = clampByte(beamTicks, 6, 180);
        int a = clampByte(aftermathTicks, 8, 180);
        int flags = 0;
        if (skyOpen) {
            flags |= FLAG_SKY_OPEN;
        }
        if (lowCeiling) {
            flags |= FLAG_LOW_CEILING;
        }
        if (showcaseSlow) {
            flags |= FLAG_SHOWCASE_SLOW;
        }
        return w | (b << 8) | (a << 16) | flags;
    }

    public static FxEventPacket buildPacket(
            Vec3 groundPos,
            double clearanceHeight,
            double targetElevation,
            double radius,
            double visualScale,
            int warningTicks,
            int beamTicks,
            int aftermathTicks,
            boolean skyOpen,
            boolean lowCeiling,
            boolean showcaseSlow,
            long seed,
            int casterId
    ) {
        double safeClearance = Math.max(2.6, Math.min(128.0, clearanceHeight));
        double safeElev = Math.max(-4.0, Math.min(32.0, targetElevation));
        float safeRad = (float) Math.max(2.0, Math.min(20.0, radius));
        float safeScale = (float) Math.max(0.25, Math.min(2.5, visualScale));
        int packed = packIntParam(warningTicks, beamTicks, aftermathTicks, skyOpen, lowCeiling, showcaseSlow);
        return new FxEventPacket(
                FxTypes.STELLARIS_GAMMA_BURST,
                groundPos,
                new Vec3(0.0, safeClearance, safeElev),
                safeRad,
                safeScale,
                packed,
                seed,
                casterId,
                new int[0],
                new int[0]
        );
    }

    public static CastSpec unpack(EngineEventPacket packet) {
        int p = packet.intParam();
        int w = Math.max(4, p & 0xFF);
        int b = Math.max(6, (p >>> 8) & 0xFF);
        int a = Math.max(8, (p >>> 16) & 0xFF);
        boolean skyOpen = (p & FLAG_SKY_OPEN) != 0;
        boolean lowCeiling = (p & FLAG_LOW_CEILING) != 0;
        boolean slow = (p & FLAG_SHOWCASE_SLOW) != 0;
        float clearance = (float) Math.max(2.6, Math.min(128.0, packet.direction().y));
        float elev = (float) Math.max(-4.0, Math.min(32.0, packet.direction().z));
        float radius = Math.max(2.0F, Math.min(20.0F, packet.radius()));
        float scale = Math.max(0.25F, Math.min(2.5F, packet.scale()));
        return new CastSpec(
                packet.origin(),
                clearance,
                elev,
                radius,
                scale,
                w,
                b,
                a,
                skyOpen,
                lowCeiling,
                slow,
                packet.seed(),
                packet.casterId()
        );
    }

    public static Layout computeLayout(CastSpec spec) {
        float r = spec.radius() * Math.max(0.55F, Math.min(1.65F, spec.visualScale()));
        float clearance = Math.max(2.6F, spec.clearanceHeight());
        float ceilingScale = Math.max(0.42F, Math.min(1.0F, clearance / 16.0F));

        int layerCount;
        float[] relY = new float[3];
        float[] rad = new float[3];
        float[] tube = new float[3];

        if (spec.skyOpen() && clearance >= 28.0F) {
            layerCount = 3;
            float topAnchor = Math.min(clearance - 8.0F, Math.max(30.0F, 34.0F * Math.min(1.25F, spec.visualScale())));
            relY[0] = topAnchor;
            relY[1] = topAnchor * 0.74F;
            relY[2] = topAnchor * 0.50F;
            rad[0] = r * 2.05F;
            rad[1] = r * 1.44F;
            rad[2] = r * 0.90F;
            tube[0] = 1.25F;
            tube[1] = 1.05F;
            tube[2] = 0.92F;
        } else if (clearance >= 13.5F) {
            layerCount = 3;
            float maxSafe = clearance - 0.85F;
            relY[0] = maxSafe;
            relY[1] = maxSafe * 0.74F;
            relY[2] = maxSafe * 0.50F;
            float indoorScale = Math.max(0.58F, Math.min(0.95F, clearance / 26.0F));
            rad[0] = r * 1.75F * indoorScale;
            rad[1] = r * 1.25F * indoorScale;
            rad[2] = r * 0.80F * indoorScale;
            tube[0] = 1.05F * indoorScale;
            tube[1] = 0.92F * indoorScale;
            tube[2] = 0.80F * indoorScale;
        } else if (clearance >= 7.2F) {
            layerCount = 2;
            float maxSafe = clearance - 0.65F;
            relY[0] = maxSafe;
            relY[1] = maxSafe * 0.66F;
            relY[2] = maxSafe * 0.66F;
            rad[0] = r * 1.35F * ceilingScale;
            rad[1] = r * 0.86F * ceilingScale;
            rad[2] = rad[1];
            tube[0] = 0.85F;
            tube[1] = 0.72F;
            tube[2] = 0.72F;
        } else {
            layerCount = 1;
            float maxSafe = Math.max(2.1F, clearance - 0.45F);
            relY[0] = maxSafe;
            relY[1] = maxSafe;
            relY[2] = maxSafe;
            rad[0] = Math.max(1.8F, r * 1.05F * ceilingScale);
            rad[1] = rad[0];
            rad[2] = rad[0];
            tube[0] = 0.68F;
            tube[1] = 0.68F;
            tube[2] = 0.68F;
        }

        float skyRiftY = spec.skyOpen() ? Math.max(48.0F, clearance + 4.0F) : (clearance + 12.0F);
        float skyRiftRadius = Math.max(24.0F, Math.min(48.0F, r * 5.8F));
        float beamTopY = spec.skyOpen() ? (skyRiftY + 18.0F) : Math.max(2.2F, clearance - 0.15F);

        float lowestArrayY = relY[layerCount - 1];
        float[] condY = new float[]{
                Math.max(1.2F, lowestArrayY * 0.74F),
                Math.max(0.85F, lowestArrayY * 0.46F),
                Math.max(0.45F, lowestArrayY * 0.21F)
        };
        float[] condRad = new float[]{
                r * 0.86F * ceilingScale,
                r * 1.12F * ceilingScale,
                r * 1.36F * ceilingScale
        };

        return new Layout(layerCount, relY, rad, tube, skyRiftY, skyRiftRadius, beamTopY, condY, condRad, ceilingScale);
    }

    public static SatelliteFilament[] buildSatelliteFilaments(CastSpec spec, Layout layout, int count) {
        if (!spec.skyOpen() || count <= 0) {
            return new SatelliteFilament[0];
        }
        int safeCount = Math.max(4, Math.min(16, count));
        SatelliteFilament[] result = new SatelliteFilament[safeCount];
        Vec3 g = spec.groundPos();
        float topY = layout.skyRiftRelY();
        float botY = layout.arrayRelY()[0];
        float topRingBase = layout.skyRiftRadius() * 0.56F;
        float botRingBase = layout.arrayRadius()[0] * 0.88F;

        for (int i = 0; i < safeCount; i++) {
            float h0 = hash01(spec.seed(), i * 17 + 1);
            float h1 = hash01(spec.seed(), i * 17 + 5);
            float h2 = hash01(spec.seed(), i * 17 + 11);
            float h3 = hash01(spec.seed(), i * 17 + 13);

            double ang = ((i + (h0 - 0.5) * 0.55) / safeCount) * (Math.PI * 2.0) + hash01(spec.seed(), 991) * Math.PI * 2.0;
            double angBot = ang + (h1 - 0.5) * 0.42;
            double topR = topRingBase * (0.52 + 0.58 * h1);
            double botR = botRingBase * (0.45 + 0.62 * h2);
            double topElev = topY + (h2 - 0.35) * 8.0;
            double botElev = botY - (h3 * (layout.arrayLayerCount() > 1 ? (botY - layout.arrayRelY()[layout.arrayLayerCount() - 1]) * 0.55 : 1.5));

            Vec3 topPos = new Vec3(g.x + Math.cos(ang) * topR, g.y + topElev, g.z + Math.sin(ang) * topR);
            Vec3 botPos = new Vec3(g.x + Math.cos(angBot) * botR, g.y + botElev, g.z + Math.sin(angBot) * botR);
            result[i] = new SatelliteFilament(topPos, botPos, h0, h3 * 0.45F, h2);
        }
        return result;
    }

    public static LightningAnchor[] buildLightningAnchors(CastSpec spec, Layout layout) {
        int count = layout.arrayLayerCount() >= 3 ? 6 : (layout.arrayLayerCount() == 2 ? 4 : 3);
        LightningAnchor[] anchors = new LightningAnchor[count];
        Vec3 g = spec.groundPos();
        float strikeR = spec.radius() * Math.max(0.55F, Math.min(1.65F, spec.visualScale()));
        float baseAngle = hash01(spec.seed(), 1301) * (float) (Math.PI * 2.0);
        int layers = Math.max(1, layout.arrayLayerCount());

        for (int i = 0; i < count; i++) {
            float h0 = hash01(spec.seed(), 1400 + i * 29 + 1);
            float h1 = hash01(spec.seed(), 1400 + i * 29 + 7);
            float h2 = hash01(spec.seed(), 1400 + i * 29 + 13);
            float h3 = hash01(spec.seed(), 1400 + i * 29 + 19);

            int layerIdx = (layers >= 3) ? (i % 3) : (i % layers);
            float topY = layout.arrayRelY()[layerIdx];
            float topRingR = layout.arrayRadius()[layerIdx] * (0.68F + 0.24F * h0);

            double angTop = baseAngle + (i / (double) count) * (Math.PI * 2.0) + (h1 - 0.5) * 0.32;
            double angBot = angTop + ((i % 2 == 0) ? 1.0 : -1.0) * (0.26 + 0.22 * h2);
            float botDist = strikeR * (0.82F + 0.68F * h3) * layout.ceilingScale();

            Vec3 topPos = new Vec3(g.x + Math.cos(angTop) * topRingR, g.y + topY, g.z + Math.sin(angTop) * topRingR);
            Vec3 botPos = new Vec3(g.x + Math.cos(angBot) * botDist, g.y, g.z + Math.sin(angBot) * botDist);

            float radScale = (0.88F + 0.34F * h0) * Math.max(0.62F, layout.ceilingScale());
            float swayScale = (0.85F + 0.35F * h2) * Math.max(0.55F, layout.ceilingScale());
            int branches = layout.ceilingScale() >= 0.72F ? (3 + (i % 2)) : 2;
            float cycle = 3.2F + h1 * 2.4F;
            float phaseOff = i / (float) count + h3 * 0.15F;

            anchors[i] = new LightningAnchor(topPos, botPos, radScale, swayScale, branches, cycle, phaseOff, h0 * 0.85F + 0.07F);
        }
        return anchors;
    }

    public static float hash01(long seed, int salt) {
        long z = seed + (long) salt * 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= (z >>> 31);
        return ((int) (z >>> 40) & 0x00FFFFFF) / 16777215.0F;
    }

    private static int clampByte(int value, int min, int max) {
        return Math.max(min, Math.min(max, value)) & 0xFF;
    }
}
