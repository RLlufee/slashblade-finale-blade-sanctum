package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.particles;

import net.minecraft.util.Mth;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.StellarisEntityMeshCapture;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.particles.RibbonParticles;

/**
 * 星穹引擎可复用近邻星座连线算子（供 SE 1 热寂冰骸星座与 SA 七星倒灌星链复用）。
 */
public final class StellarisStarlink {
    public static final int MAX_NODES = 96;
    public static final int MAX_NEIGHBORS_CAP = 4;

    private StellarisStarlink() {
    }

    public static final class Scratch {
        final float[] relX = new float[MAX_NODES];
        final float[] relY = new float[MAX_NODES];
        final float[] relZ = new float[MAX_NODES];
        final int[] bestIdx = new int[MAX_NEIGHBORS_CAP];
        final float[] bestDistSq = new float[MAX_NEIGHBORS_CAP];
        final long[] emittedEdgeBits = new long[(MAX_NODES * MAX_NODES + 63) / 64];

        void clearBits(int nodeCount) {
            int totalBits = nodeCount * nodeCount;
            int words = (totalBits + 63) >>> 6;
            for (int w = 0; w < words; w++) {
                this.emittedEdgeBits[w] = 0L;
            }
        }

        boolean markEdgeIfNew(int a, int b, int stride) {
            int lo = Math.min(a, b);
            int hi = Math.max(a, b);
            int bit = lo * stride + hi;
            int word = bit >>> 6;
            long mask = 1L << (bit & 63);
            if ((this.emittedEdgeBits[word] & mask) != 0L) {
                return false;
            }
            this.emittedEdgeBits[word] |= mask;
            return true;
        }
    }

    public static int emitConstellation(
            FxFrame frame,
            RibbonParticles ribbons,
            Scratch scratch,
            int nodeCount,
            double[] worldX,
            double[] worldY,
            double[] worldZ,
            float[] nodeAlpha,
            float[] nodeSeed,
            float minDist,
            float maxDist,
            int maxNeighbors,
            float baseHalfWidth,
            int primaryRgb,
            int accentRgb,
            float hdrEmission,
            float globalAlpha,
            RibbonParticles.Style style
    ) {
        if (frame == null || ribbons == null || scratch == null || globalAlpha <= 0.005F || hdrEmission <= 0.005F) {
            return 0;
        }
        int n = Math.min(nodeCount, MAX_NODES);
        if (n < 2) {
            return 0;
        }
        int kMax = Mth.clamp(maxNeighbors, 1, MAX_NEIGHBORS_CAP);
        float safeMin = Math.max(0.05F, minDist);
        float safeMax = Math.max(safeMin + 0.25F, maxDist);
        float minDistSq = safeMin * safeMin;
        float maxDistSq = safeMax * safeMax;

        double camX = frame.camera.x;
        double camY = frame.camera.y;
        double camZ = frame.camera.z;
        for (int i = 0; i < n; i++) {
            scratch.relX[i] = (float) (worldX[i] - camX);
            scratch.relY[i] = (float) (worldY[i] - camY);
            scratch.relZ[i] = (float) (worldZ[i] - camZ);
        }

        scratch.clearBits(n);
        int emitted = 0;
        RibbonParticles.Style useStyle = style != null ? style : RibbonParticles.Style.FLOWING_PULSE;

        for (int i = 0; i < n; i++) {
            float ai = nodeAlpha[i];
            if (ai <= 0.015F) {
                continue;
            }
            int found = 0;
            float xi = scratch.relX[i];
            float yi = scratch.relY[i];
            float zi = scratch.relZ[i];

            for (int j = 0; j < n; j++) {
                if (j == i || nodeAlpha[j] <= 0.015F) {
                    continue;
                }
                float dx = scratch.relX[j] - xi;
                float dy = scratch.relY[j] - yi;
                float dz = scratch.relZ[j] - zi;
                float d2 = dx * dx + dy * dy + dz * dz;
                if (d2 < minDistSq || d2 > maxDistSq) {
                    continue;
                }
                if (found < kMax) {
                    int pos = found++;
                    while (pos > 0 && d2 < scratch.bestDistSq[pos - 1]) {
                        scratch.bestDistSq[pos] = scratch.bestDistSq[pos - 1];
                        scratch.bestIdx[pos] = scratch.bestIdx[pos - 1];
                        pos--;
                    }
                    scratch.bestDistSq[pos] = d2;
                    scratch.bestIdx[pos] = j;
                } else if (d2 < scratch.bestDistSq[kMax - 1]) {
                    int pos = kMax - 1;
                    while (pos > 0 && d2 < scratch.bestDistSq[pos - 1]) {
                        scratch.bestDistSq[pos] = scratch.bestDistSq[pos - 1];
                        scratch.bestIdx[pos] = scratch.bestIdx[pos - 1];
                        pos--;
                    }
                    scratch.bestDistSq[pos] = d2;
                    scratch.bestIdx[pos] = j;
                }
            }

            for (int m = 0; m < found; m++) {
                int j = scratch.bestIdx[m];
                if (!scratch.markEdgeIfNew(i, j, n)) {
                    continue;
                }
                if (ribbons.segmentCount() >= RibbonParticles.MAX_SEGMENTS - 4) {
                    return emitted;
                }

                float dist = (float) Math.sqrt(scratch.bestDistSq[m]);
                float farFade = smoothstep(safeMax, safeMax * 0.56F, dist);
                float nearFade = smoothstep(safeMin * 0.85F, safeMin * 1.65F, dist);
                float edgeWeight = farFade * nearFade;
                if (edgeWeight <= 0.015F) {
                    continue;
                }

                float aj = nodeAlpha[j];
                float alpha0 = Mth.clamp(ai * edgeWeight * globalAlpha, 0.0F, 1.0F);
                float alpha1 = Mth.clamp(aj * edgeWeight * globalAlpha, 0.0F, 1.0F);

                float mx = (xi + scratch.relX[j]) * 0.5F;
                float my = (yi + scratch.relY[j]) * 0.5F;
                float mz = (zi + scratch.relZ[j]) * 0.5F;
                float camDist = (float) Math.sqrt(mx * mx + my * my + mz * mz);
                float distScale = Mth.clamp(0.75F + camDist * 0.022F, 0.78F, 1.85F);
                float halfW = baseHalfWidth * distScale * (0.68F + 0.48F * edgeWeight);

                float pairSeed = StellarisEntityMeshCapture.hashU32Float((i * 197 + j * 419) ^ 0x57A119C3);
                boolean accentEdge = (m == 0 && edgeWeight > 0.62F) || pairSeed > 0.78F;
                int rgb = accentEdge ? accentRgb : primaryRgb;
                float emit = hdrEmission * (accentEdge ? (1.15F + 0.35F * edgeWeight) : (0.72F + 0.42F * edgeWeight));
                RibbonParticles.Style edgeStyle = accentEdge ? RibbonParticles.Style.SOLID_ENERGY : useStyle;

                float midAlpha = Math.max(alpha0, alpha1) * 0.62F;
                float midHalfW = halfW * 0.64F;
                float seedFrac = (nodeSeed[i] * 0.5F + nodeSeed[j] * 0.5F) * 0.96F;

                ribbons.addSegmentRel(
                        xi, yi, zi, halfW, alpha0, 0.0F,
                        mx, my, mz, midHalfW, midAlpha, 0.5F,
                        rgb, emit, edgeStyle, seedFrac
                );
                ribbons.addSegmentRel(
                        mx, my, mz, midHalfW, midAlpha, 0.5F,
                        scratch.relX[j], scratch.relY[j], scratch.relZ[j], halfW, alpha1, 1.0F,
                        rgb, emit, edgeStyle, seedFrac
                );
                emitted++;
            }
        }
        return emitted;
    }

    private static float smoothstep(float e0, float e1, float x) {
        if (Math.abs(e1 - e0) < 1.0E-5F) {
            return x >= e1 ? 1.0F : 0.0F;
        }
        float t = Mth.clamp((x - e0) / (e1 - e0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }
}
