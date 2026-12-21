package qwq.qingyi.annihilationblade.render_engine.mesh;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;

/**
 * 通用渲染引擎 3D 实体活体网格抓拍与骨骼快照构筑器（26.1.2 {@link LivingEntityRenderState} / {@link AvatarRenderer} 适配版）。
 */
public final class EntityMeshCapture {
    private static final int MAX_RAW_QUADS = 768;
    public static final int MAX_TRIS = 2048;
    private static final float SUBDIV_EDGE_THRESHOLD = 0.28F;
    private static final int MAX_CONSECUTIVE_FAILURES = 4;

    private static final Map<EntityType<?>, Integer> TYPE_FAILURE_COUNTS = new HashMap<>();
    private static int playerFailureCount;

    private EntityMeshCapture() {
    }

    public static void resetDiagnostics() {
        TYPE_FAILURE_COUNTS.clear();
        playerFailureCount = 0;
    }

    public static int hashU32(int x) {
        x ^= x >>> 16;
        x *= 0x7feb352d;
        x ^= x >>> 15;
        x *= 0x846ca68b;
        x ^= x >>> 16;
        return x;
    }

    public static float hashU32Float(int x) {
        return (hashU32(x) & 0x00FFFFFF) / 16777215.0F;
    }

    /** 抓拍完成后的 SoA 3D 网格快照（坐标以脚底为原点，单位世界米）。 */
    public static final class CapturedMesh {
        public final int triCount;
        public final float[] triPos;
        public final float[] triUv;
        @Nullable public final Identifier textureLocation;
        public final float[] triNorm;
        public final float[] triBodyCoord;
        public final float[] triCenter;
        public final float[] cellCenter;
        public final int[] cellHash;
        public final int[] triHash;
        public final float width;
        public final float height;
        public final float bodyYaw;
        public final boolean proxy;

        CapturedMesh(
                int triCount,
                float[] triPos,
                float[] triUv,
                @Nullable Identifier textureLocation,
                float[] triNorm,
                float[] triBodyCoord,
                float[] triCenter,
                float[] cellCenter,
                int[] cellHash,
                int[] triHash,
                float width,
                float height,
                float bodyYaw,
                boolean proxy
        ) {
            this.triCount = triCount;
            this.triPos = triPos;
            this.triUv = triUv;
            this.textureLocation = textureLocation;
            this.triNorm = triNorm;
            this.triBodyCoord = triBodyCoord;
            this.triCenter = triCenter;
            this.cellCenter = cellCenter;
            this.cellHash = cellHash;
            this.triHash = triHash;
            this.width = width;
            this.height = height;
            this.bodyYaw = bodyYaw;
            this.proxy = proxy;
        }
    }

    public static CapturedMesh captureOrProxy(@Nullable LivingEntity entity, float fallbackWidth, float fallbackHeight, long seed) {
        return captureOrProxy(entity, fallbackWidth, fallbackHeight, seed, false);
    }

    public static CapturedMesh captureOrProxy(
            @Nullable LivingEntity entity, float fallbackWidth, float fallbackHeight, long seed, boolean lightweight
    ) {
        float width = entity != null ? Math.max(0.35F, entity.getBbWidth()) : Math.max(0.35F, fallbackWidth);
        float height = entity != null ? Math.max(0.50F, entity.getBbHeight()) : Math.max(0.50F, fallbackHeight);
        float yaw = entity != null ? entity.yBodyRot : (hashU32Float((int) seed) * 360.0F);
        if (entity != null) {
            CapturedMesh live = captureLiving(entity, seed, lightweight);
            if (live != null && live.triCount > 0) {
                return live;
            }
        }
        return createCrystalProxy(width, height, yaw, seed);
    }

    @Nullable
    public static CapturedMesh captureLiving(LivingEntity entity, long seed) {
        return captureLiving(entity, seed, false);
    }

    @Nullable
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static CapturedMesh captureLiving(LivingEntity entity, long seed, boolean lightweight) {
        if (entity == null || TYPE_FAILURE_COUNTS.getOrDefault(entity.getType(), 0) >= MAX_CONSECUTIVE_FAILURES) {
            return null;
        }
        EntityRenderer<?, ?> rawRenderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
        if (!(rawRenderer instanceof LivingEntityRenderer livingRenderer)) {
            return null;
        }
        EntityModel model = livingRenderer.getModel();
        try {
            LivingEntityRenderState state = (LivingEntityRenderState) livingRenderer.createRenderState();
            livingRenderer.extractRenderState(entity, state, 1.0F);

            PoseStack pose = new PoseStack();
            pose.mulPose(Axis.YP.rotationDegrees(180.0F - entity.yBodyRot));
            pose.scale(-1.0F, -1.0F, 1.0F);
            pose.translate(0.0F, -1.501F, 0.0F);

            model.resetPose();
            model.setupAnim(state);

            QuadCollector collector = new QuadCollector();
            model.renderToBuffer(pose, collector, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            collector.finish();
            TYPE_FAILURE_COUNTS.remove(entity.getType());

            int quadCount = collector.quadCount();
            if (quadCount <= 0) {
                return null;
            }
            float[] rawQuads = collector.copyQuads();
            float[] rawUvs = collector.copyUvs();
            Identifier skinTex = null;
            try {
                skinTex = livingRenderer.getTextureLocation(state);
            } catch (Throwable ignored) {
            }
            fitHeightInPlace(rawQuads, entity.getBbHeight());
            float w = Math.max(0.35F, entity.getBbWidth());
            float h = Math.max(0.50F, entity.getBbHeight());
            if (lightweight) {
                return buildRawTriMesh(rawQuads, rawUvs, quadCount, skinTex, w, h, entity.yBodyRot, seed);
            }
            return buildSubdividedMesh(rawQuads, rawUvs, quadCount, skinTex, w, h, entity.yBodyRot, seed, false);
        } catch (RuntimeException exception) {
            TYPE_FAILURE_COUNTS.merge(entity.getType(), 1, Integer::sum);
            AnnihilationBladeex.LOGGER.debug("[RenderEngine] Entity mesh capture fallback for {}: {}", entity.getType(), exception.toString());
            return null;
        } finally {
            model.resetPose();
        }
    }

    /** 按指定的历史/居合骨骼参数烘焙玩家 3D 模型（26.1.2 {@link AvatarRenderer} / {@link AvatarRenderState} 适配版）。 */
    @Nullable
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static CapturedMesh capturePlayerIaidoPose(
            AbstractClientPlayer player,
            float bodyYaw,
            float headYawOffset,
            float headPitch,
            float limbPos,
            float limbSpeed,
            float attackTime,
            boolean crouching,
            float iaidoLean,
            float slashSwingRad,
            long seed
    ) {
        if (player == null || playerFailureCount >= MAX_CONSECUTIVE_FAILURES) {
            return null;
        }
        EntityRenderer<?, ?> rawRenderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player);
        if (!(rawRenderer instanceof AvatarRenderer avatarRenderer)) {
            return null;
        }
        PlayerModel model = (PlayerModel) avatarRenderer.getModel();
        try {
            AvatarRenderState state = avatarRenderer.createRenderState();
            avatarRenderer.extractRenderState(player, state, 1.0F);
            state.bodyRot = bodyYaw;
            state.yRot = Mth.clamp(headYawOffset, -65.0F, 65.0F);
            state.xRot = Mth.clamp(headPitch, -75.0F, 75.0F);
            state.walkAnimationPos = limbPos;
            state.walkAnimationSpeed = limbSpeed;
            state.attackTime = Mth.clamp(attackTime, 0.0F, 1.0F);
            state.isCrouching = crouching;
            state.isBaby = false;
            state.isPassenger = false;
            state.rightArmPose = HumanoidModel.ArmPose.ITEM;
            state.leftArmPose = HumanoidModel.ArmPose.EMPTY;

            PoseStack pose = new PoseStack();
            pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            pose.scale(-1.0F, -1.0F, 1.0F);
            pose.scale(0.9375F, 0.9375F, 0.9375F);
            pose.translate(0.0F, -1.501F, 0.0F);

            model.resetPose();
            model.setupAnim(state);

            // MC 26.1.2 PlayerModel 中 jacket / rightSleeve / leftSleeve 已是 body / rightArm / leftArm 子节点，随父骨骼自动联动
            float lean = Mth.clamp(iaidoLean, 0.0F, 1.0F);
            if (lean > 0.01F) {
                model.body.xRot += 0.24F * lean;
                model.body.yRot += 0.22F * lean;
                model.rightArm.xRot = -1.25F * lean + slashSwingRad;
                model.rightArm.yRot = -0.35F * lean + slashSwingRad * 0.45F;
                model.rightArm.zRot = 0.28F * lean;
                model.leftArm.xRot = -0.72F * lean;
                model.leftArm.yRot = 0.46F * lean;
                model.leftArm.zRot = -0.18F * lean;
            }

            QuadCollector collector = new QuadCollector();
            model.renderToBuffer(pose, collector, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            collector.finish();
            playerFailureCount = 0;

            int quadCount = collector.quadCount();
            if (quadCount <= 0) {
                return null;
            }
            float[] rawQuads = collector.copyQuads();
            float[] rawUvs = collector.copyUvs();
            Identifier skinTex = null;
            try {
                skinTex = avatarRenderer.getTextureLocation(state);
            } catch (Throwable ignored) {
            }
            fitHeightInPlace(rawQuads, Math.max(1.45F, player.getBbHeight()));
            return buildRawTriMesh(rawQuads, rawUvs, quadCount, skinTex, 0.6F, Math.max(1.45F, player.getBbHeight()), bodyYaw, seed);
        } catch (RuntimeException exception) {
            playerFailureCount++;
            return null;
        } finally {
            model.resetPose();
        }
    }

    public static CapturedMesh createCrystalProxy(float width, float height, float bodyYaw, long seed) {
        float w = Math.max(0.35F, width);
        float h = Math.max(0.60F, height);
        float rad = Math.max(0.24F, w * 0.48F);

        TriAccumulator acc = new TriAccumulator(320);
        float yawRad = (float) Math.toRadians(bodyYaw);
        float cosY = (float) Math.cos(yawRad);
        float sinY = (float) Math.sin(yawRad);

        addOctagonalSpindle(acc, 0.0F, h * 0.43F, 0.0F, rad * 0.96F, h * 0.36F, rad * 0.72F, 8, cosY, sinY);
        addOctagonalSpindle(acc, 0.0F, h * 0.87F, 0.0F, rad * 0.56F, h * 0.14F, rad * 0.56F, 6, cosY, sinY);
        addOctagonalSpindle(acc, -rad * 0.92F, h * 0.62F, 0.0F, rad * 0.34F, h * 0.22F, rad * 0.30F, 6, cosY, sinY);
        addOctagonalSpindle(acc, rad * 0.92F, h * 0.62F, 0.0F, rad * 0.34F, h * 0.22F, rad * 0.30F, 6, cosY, sinY);
        addOctagonalSpindle(acc, -rad * 0.38F, h * 0.20F, 0.0F, rad * 0.26F, h * 0.20F, rad * 0.26F, 6, cosY, sinY);
        addOctagonalSpindle(acc, rad * 0.38F, h * 0.20F, 0.0F, rad * 0.26F, h * 0.20F, rad * 0.26F, 6, cosY, sinY);

        return finalizeMeshFromTriangles(acc, null, w, h, bodyYaw, seed, true);
    }

    private static void addOctagonalSpindle(
            TriAccumulator acc, float cx, float cy, float cz, float rx, float ry, float rz, int sides, float cosY, float sinY
    ) {
        float topY = cy + ry;
        float botY = cy - ry;
        float upRingY = cy + ry * 0.36F;
        float loRingY = cy - ry * 0.36F;
        float ringScale = 0.82F;

        for (int i = 0; i < sides; i++) {
            float a0 = (float) (i * (Math.PI * 2.0) / sides);
            float a1 = (float) (((i + 1) % sides) * (Math.PI * 2.0) / sides);
            float c0 = (float) Math.cos(a0);
            float s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1);
            float s1 = (float) Math.sin(a1);

            float ux0 = cx + c0 * rx * ringScale, uz0 = cz + s0 * rz * ringScale;
            float ux1 = cx + c1 * rx * ringScale, uz1 = cz + s1 * rz * ringScale;
            float mx0 = cx + c0 * rx, mz0 = cz + s0 * rz;
            float mx1 = cx + c1 * rx, mz1 = cz + s1 * rz;

            addRotTri(acc, cx, topY, cz, ux0, upRingY, uz0, ux1, upRingY, uz1, cosY, sinY);
            addRotTri(acc, ux0, upRingY, uz0, mx0, cy, mz0, mx1, cy, mz1, cosY, sinY);
            addRotTri(acc, ux0, upRingY, uz0, mx1, cy, mz1, ux1, upRingY, uz1, cosY, sinY);
            addRotTri(acc, mx0, cy, mz0, ux0, loRingY, uz0, ux1, loRingY, uz1, cosY, sinY);
            addRotTri(acc, mx0, cy, mz0, ux1, loRingY, uz1, mx1, cy, mz1, cosY, sinY);
            addRotTri(acc, cx, botY, cz, ux1, loRingY, uz1, ux0, loRingY, uz0, cosY, sinY);
        }
    }

    private static void addRotTri(
            TriAccumulator acc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float cosY, float sinY
    ) {
        acc.addTriangle(
                x0 * cosY - z0 * sinY, y0, x0 * sinY + z0 * cosY,
                x1 * cosY - z1 * sinY, y1, x1 * sinY + z1 * cosY,
                x2 * cosY - z2 * sinY, y2, x2 * sinY + z2 * cosY
        );
    }

    private static void fitHeightInPlace(float[] quads, float boxHeight) {
        float minY = Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (int i = 0; i < quads.length; i += 3) {
            if (!Float.isFinite(quads[i]) || !Float.isFinite(quads[i + 1]) || !Float.isFinite(quads[i + 2])) {
                quads[i] = 0.0F;
                quads[i + 1] = 0.0F;
                quads[i + 2] = 0.0F;
            }
            minY = Math.min(minY, quads[i + 1]);
            maxY = Math.max(maxY, quads[i + 1]);
        }
        if (!Float.isFinite(minY) || !Float.isFinite(maxY)) {
            return;
        }
        float height = maxY - minY;
        if (height < 0.04F || boxHeight < 0.08F) {
            for (int i = 1; i < quads.length; i += 3) {
                quads[i] -= minY;
            }
            return;
        }
        float scale = Math.abs(height - boxHeight) / boxHeight >= 0.22F ? (boxHeight / height) : 1.0F;
        for (int i = 0; i < quads.length; i += 3) {
            quads[i] *= scale;
            quads[i + 1] = (quads[i + 1] - minY) * scale;
            quads[i + 2] *= scale;
        }
    }

    private static CapturedMesh buildRawTriMesh(
            float[] rawQuads, float[] rawUvs, int quadCount, @Nullable Identifier skinTex,
            float width, float height, float bodyYaw, long seed
    ) {
        TriAccumulator acc = new TriAccumulator(Math.min(MAX_TRIS, quadCount * 2));
        for (int q = 0; q < quadCount && acc.count < MAX_TRIS - 1; q++) {
            int o = q * 12;
            int uo = q * 8;
            acc.addTriangleUv(
                    rawQuads[o], rawQuads[o + 1], rawQuads[o + 2],
                    rawQuads[o + 3], rawQuads[o + 4], rawQuads[o + 5],
                    rawQuads[o + 6], rawQuads[o + 7], rawQuads[o + 8],
                    rawUvs[uo], rawUvs[uo + 1], rawUvs[uo + 2], rawUvs[uo + 3], rawUvs[uo + 4], rawUvs[uo + 5]
            );
            acc.addTriangleUv(
                    rawQuads[o], rawQuads[o + 1], rawQuads[o + 2],
                    rawQuads[o + 6], rawQuads[o + 7], rawQuads[o + 8],
                    rawQuads[o + 9], rawQuads[o + 10], rawQuads[o + 11],
                    rawUvs[uo], rawUvs[uo + 1], rawUvs[uo + 4], rawUvs[uo + 5], rawUvs[uo + 6], rawUvs[uo + 7]
            );
        }
        return finalizeMeshFromTriangles(acc, skinTex, width, height, bodyYaw, seed, false);
    }

    private static CapturedMesh buildSubdividedMesh(
            float[] rawQuads, float[] rawUvs, int quadCount, @Nullable Identifier skinTex,
            float width, float height, float bodyYaw, long seed, boolean proxy
    ) {
        TriAccumulator acc = new TriAccumulator(Math.min(MAX_TRIS, quadCount * 4));
        int maxSubBudget = Math.max(1, MAX_TRIS / Math.max(1, quadCount * 2));
        int maxDiv = maxSubBudget >= 9 ? 3 : (maxSubBudget >= 4 ? 2 : 1);

        for (int q = 0; q < quadCount && acc.count < MAX_TRIS - 2; q++) {
            int o = q * 12;
            int uo = q * 8;
            float x0 = rawQuads[o], y0 = rawQuads[o + 1], z0 = rawQuads[o + 2];
            float x1 = rawQuads[o + 3], y1 = rawQuads[o + 4], z1 = rawQuads[o + 5];
            float x2 = rawQuads[o + 6], y2 = rawQuads[o + 7], z2 = rawQuads[o + 8];
            float x3 = rawQuads[o + 9], y3 = rawQuads[o + 10], z3 = rawQuads[o + 11];
            float u0 = rawUvs[uo], v0 = rawUvs[uo + 1];
            float u1 = rawUvs[uo + 2], v1 = rawUvs[uo + 3];
            float u2 = rawUvs[uo + 4], v2 = rawUvs[uo + 5];
            float u3 = rawUvs[uo + 6], v3 = rawUvs[uo + 7];

            float edgeU = Math.max(dist(x0, y0, z0, x1, y1, z1), dist(x3, y3, z3, x2, y2, z2));
            float edgeV = Math.max(dist(x0, y0, z0, x3, y3, z3), dist(x1, y1, z1, x2, y2, z2));
            int divU = Math.min(maxDiv, Math.max(1, (int) Math.ceil(edgeU / SUBDIV_EDGE_THRESHOLD)));
            int divV = Math.min(maxDiv, Math.max(1, (int) Math.ceil(edgeV / SUBDIV_EDGE_THRESHOLD)));
            if (acc.count + divU * divV * 2 > MAX_TRIS) {
                divU = 1;
                divV = 1;
            }

            for (int iv = 0; iv < divV; iv++) {
                float t0 = (float) iv / divV;
                float t1 = (float) (iv + 1) / divV;
                for (int iu = 0; iu < divU && acc.count < MAX_TRIS - 1; iu++) {
                    float s0 = (float) iu / divU;
                    float s1 = (float) (iu + 1) / divU;

                    float ax = bilerp(x0, x1, x3, x2, s0, t0), ay = bilerp(y0, y1, y3, y2, s0, t0), az = bilerp(z0, z1, z3, z2, s0, t0);
                    float bx = bilerp(x0, x1, x3, x2, s1, t0), by = bilerp(y0, y1, y3, y2, s1, t0), bz = bilerp(z0, z1, z3, z2, s1, t0);
                    float cx = bilerp(x0, x1, x3, x2, s1, t1), cy = bilerp(y0, y1, y3, y2, s1, t1), cz = bilerp(z0, z1, z3, z2, s1, t1);
                    float dx = bilerp(x0, x1, x3, x2, s0, t1), dy = bilerp(y0, y1, y3, y2, s0, t1), dz = bilerp(z0, z1, z3, z2, s0, t1);

                    float au = bilerp(u0, u1, u3, u2, s0, t0), av = bilerp(v0, v1, v3, v2, s0, t0);
                    float bu = bilerp(u0, u1, u3, u2, s1, t0), bv = bilerp(v0, v1, v3, v2, s1, t0);
                    float cu = bilerp(u0, u1, u3, u2, s1, t1), cv = bilerp(v0, v1, v3, v2, s1, t1);
                    float du = bilerp(u0, u1, u3, u2, s0, t1), dv = bilerp(v0, v1, v3, v2, s0, t1);

                    acc.addTriangleUv(ax, ay, az, bx, by, bz, cx, cy, cz, au, av, bu, bv, cu, cv);
                    acc.addTriangleUv(ax, ay, az, cx, cy, cz, dx, dy, dz, au, av, cu, cv, du, dv);
                }
            }
        }
        return finalizeMeshFromTriangles(acc, skinTex, width, height, bodyYaw, seed, proxy);
    }

    private static CapturedMesh finalizeMeshFromTriangles(
            TriAccumulator acc, @Nullable Identifier skinTex, float width, float height, float bodyYaw, long seed, boolean proxy
    ) {
        int n = acc.count;
        float[] pos = Arrays.copyOf(acc.pos, n * 9);
        float[] uv = Arrays.copyOf(acc.uv, n * 6);
        float[] norm = new float[n * 3];
        float[] body = new float[n * 9];
        float[] center = new float[n * 3];
        float[] cellCenter = new float[n * 3];
        int[] cellHash = new int[n];
        int[] triHash = new int[n];

        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (int i = 0; i < pos.length; i += 3) {
            minX = Math.min(minX, pos[i]); maxX = Math.max(maxX, pos[i]);
            minY = Math.min(minY, pos[i + 1]); maxY = Math.max(maxY, pos[i + 1]);
            minZ = Math.min(minZ, pos[i + 2]); maxZ = Math.max(maxZ, pos[i + 2]);
        }
        float spanX = Math.max(0.18F, (maxX - minX) * 0.5F);
        float spanY = Math.max(0.25F, maxY - minY);
        float spanZ = Math.max(0.18F, (maxZ - minZ) * 0.5F);
        float midX = (minX + maxX) * 0.5F;
        float midZ = (minZ + maxZ) * 0.5F;

        int seedInt = (int) (seed ^ (seed >>> 32));
        float cellScale = Math.max(0.20F, Math.min(0.45F, spanY * 0.18F));
        float invCell = 1.0F / cellScale;

        for (int t = 0; t < n; t++) {
            int p9 = t * 9;
            int p3 = t * 3;
            float x0 = pos[p9], y0 = pos[p9 + 1], z0 = pos[p9 + 2];
            float x1 = pos[p9 + 3], y1 = pos[p9 + 4], z1 = pos[p9 + 5];
            float x2 = pos[p9 + 6], y2 = pos[p9 + 7], z2 = pos[p9 + 8];

            float ux = x1 - x0, uy = y1 - y0, uz = z1 - z0;
            float vx = x2 - x0, vy = y2 - y0, vz = z2 - z0;
            float nx = uy * vz - uz * vy;
            float ny = uz * vx - ux * vz;
            float nz = ux * vy - uy * vx;
            float nLen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (nLen > 1.0E-5F) {
                nx /= nLen; ny /= nLen; nz /= nLen;
            } else {
                nx = 0.0F; ny = 1.0F; nz = 0.0F;
            }
            norm[p3] = nx; norm[p3 + 1] = ny; norm[p3 + 2] = nz;

            float cx = (x0 + x1 + x2) * (1.0F / 3.0F);
            float cy = (y0 + y1 + y2) * (1.0F / 3.0F);
            float cz = (z0 + z1 + z2) * (1.0F / 3.0F);
            center[p3] = cx; center[p3 + 1] = cy; center[p3 + 2] = cz;

            for (int v = 0; v < 3; v++) {
                int vo = p9 + v * 3;
                body[vo] = Mth.clamp((pos[vo] - midX) / spanX, -1.0F, 1.0F);
                body[vo + 1] = Mth.clamp((pos[vo + 1] - minY) / spanY, 0.0F, 1.0F);
                body[vo + 2] = Mth.clamp((pos[vo + 2] - midZ) / spanZ, -1.0F, 1.0F);
            }

            int gx = (int) Math.floor(cx * invCell);
            int gy = (int) Math.floor(cy * invCell);
            int gz = (int) Math.floor(cz * invCell);
            cellCenter[p3] = (gx + 0.5F) * cellScale;
            cellCenter[p3 + 1] = (gy + 0.5F) * cellScale;
            cellCenter[p3 + 2] = (gz + 0.5F) * cellScale;
            cellHash[t] = hashU32(gx * 73856093 ^ gy * 19349663 ^ gz * 83492791 ^ seedInt);
            triHash[t] = hashU32(t * 0x9E3779B9 ^ seedInt);
        }

        return new CapturedMesh(n, pos, uv, skinTex, norm, body, center, cellCenter, cellHash, triHash, width, height, bodyYaw, proxy);
    }

    private static float dist(float ax, float ay, float az, float bx, float by, float bz) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static float bilerp(float v00, float v10, float v01, float v11, float s, float t) {
        float a = v00 + (v10 - v00) * s;
        float b = v01 + (v11 - v01) * s;
        return a + (b - a) * t;
    }

    private static final class TriAccumulator {
        float[] pos;
        float[] uv;
        int count;

        TriAccumulator(int initialCap) {
            int cap = Math.max(32, initialCap);
            this.pos = new float[cap * 9];
            this.uv = new float[cap * 6];
        }

        void addTriangle(float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2) {
            addTriangleUv(x0, y0, z0, x1, y1, z1, x2, y2, z2, 0.0F, 0.0F, 1.0F, 0.0F, 0.5F, 1.0F);
        }

        void addTriangleUv(
                float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
                float u0, float v0, float u1, float v1, float u2, float v2
        ) {
            if (this.count >= MAX_TRIS) {
                return;
            }
            int cap = this.pos.length / 9;
            if (this.count >= cap) {
                int nextCap = Math.min(MAX_TRIS, cap * 2);
                this.pos = Arrays.copyOf(this.pos, nextCap * 9);
                this.uv = Arrays.copyOf(this.uv, nextCap * 6);
            }
            int o9 = this.count * 9;
            this.pos[o9] = x0; this.pos[o9 + 1] = y0; this.pos[o9 + 2] = z0;
            this.pos[o9 + 3] = x1; this.pos[o9 + 4] = y1; this.pos[o9 + 5] = z1;
            this.pos[o9 + 6] = x2; this.pos[o9 + 7] = y2; this.pos[o9 + 8] = z2;
            int o6 = this.count * 6;
            this.uv[o6] = u0; this.uv[o6 + 1] = v0;
            this.uv[o6 + 2] = u1; this.uv[o6 + 3] = v1;
            this.uv[o6 + 4] = u2; this.uv[o6 + 5] = v2;
            this.count++;
        }
    }

    private static final class QuadCollector implements VertexConsumer {
        private float[] pos = new float[256 * 12];
        private float[] uv = new float[256 * 8];
        private int vertCount;
        private boolean hasPending;
        private float curX, curY, curZ;
        private float curU, curV;

        int quadCount() {
            return this.vertCount / 4;
        }

        float[] copyQuads() {
            return Arrays.copyOf(this.pos, this.quadCount() * 12);
        }

        float[] copyUvs() {
            return Arrays.copyOf(this.uv, this.quadCount() * 8);
        }

        void finish() {
            this.flushPending();
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.flushPending();
            this.curX = x;
            this.curY = y;
            this.curZ = z;
            this.curU = 0.0F;
            this.curV = 0.0F;
            this.hasPending = true;
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setColor(int argb) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { this.curU = u; this.curV = v; return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
        @Override public VertexConsumer setLineWidth(float width) { return this; }

        private void flushPending() {
            if (!this.hasPending) {
                return;
            }
            this.hasPending = false;
            if (this.vertCount >= MAX_RAW_QUADS * 4) {
                return;
            }
            int posCap = this.pos.length / 3;
            if (this.vertCount >= posCap) {
                int nextCap = Math.min(MAX_RAW_QUADS * 4, posCap * 2);
                this.pos = Arrays.copyOf(this.pos, nextCap * 3);
                this.uv = Arrays.copyOf(this.uv, nextCap * 2);
            }
            int o3 = this.vertCount * 3;
            this.pos[o3] = this.curX;
            this.pos[o3 + 1] = this.curY;
            this.pos[o3 + 2] = this.curZ;
            int o2 = this.vertCount * 2;
            this.uv[o2] = this.curU;
            this.uv[o2 + 1] = this.curV;
            this.vertCount++;
        }
    }
}
