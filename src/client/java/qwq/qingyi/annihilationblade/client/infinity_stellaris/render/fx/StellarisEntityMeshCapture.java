package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.render_engine.mesh.EntityMeshCapture;

/**
 * 无尽星空 3D 活体网格抓拍薄转发入口（直接复用 Phase 3 适配 MC 26.1.2 {@code LivingEntityRenderState} 的 {@link EntityMeshCapture}）。
 */
public final class StellarisEntityMeshCapture {
    public static final int MAX_TRIS = EntityMeshCapture.MAX_TRIS;

    private StellarisEntityMeshCapture() {
    }

    public static void resetDiagnostics() {
        EntityMeshCapture.resetDiagnostics();
    }

    public static int hashU32(int x) {
        return EntityMeshCapture.hashU32(x);
    }

    public static float hashU32Float(int x) {
        return EntityMeshCapture.hashU32Float(x);
    }

    /** 与 1.21.1 保持同字段名的只读网格视图，零拷贝转发自 {@link EntityMeshCapture.CapturedMesh}。 */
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

        private CapturedMesh(EntityMeshCapture.CapturedMesh src) {
            this.triCount = src.triCount;
            this.triPos = src.triPos;
            this.triUv = src.triUv;
            this.textureLocation = src.textureLocation;
            this.triNorm = src.triNorm;
            this.triBodyCoord = src.triBodyCoord;
            this.triCenter = src.triCenter;
            this.cellCenter = src.cellCenter;
            this.cellHash = src.cellHash;
            this.triHash = src.triHash;
            this.width = src.width;
            this.height = src.height;
            this.bodyYaw = src.bodyYaw;
            this.proxy = src.proxy;
        }

        @Nullable
        static CapturedMesh wrap(@Nullable EntityMeshCapture.CapturedMesh src) {
            return src == null ? null : new CapturedMesh(src);
        }
    }

    public static CapturedMesh captureOrProxy(@Nullable LivingEntity entity, float fallbackWidth, float fallbackHeight, long seed) {
        return new CapturedMesh(EntityMeshCapture.captureOrProxy(entity, fallbackWidth, fallbackHeight, seed));
    }

    public static CapturedMesh captureOrProxy(
            @Nullable LivingEntity entity, float fallbackWidth, float fallbackHeight, long seed, boolean lightweight
    ) {
        return new CapturedMesh(EntityMeshCapture.captureOrProxy(entity, fallbackWidth, fallbackHeight, seed, lightweight));
    }

    @Nullable
    public static CapturedMesh captureLiving(LivingEntity entity, long seed) {
        return CapturedMesh.wrap(EntityMeshCapture.captureLiving(entity, seed));
    }

    @Nullable
    public static CapturedMesh captureLiving(LivingEntity entity, long seed, boolean lightweight) {
        return CapturedMesh.wrap(EntityMeshCapture.captureLiving(entity, seed, lightweight));
    }

    @Nullable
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
        return CapturedMesh.wrap(EntityMeshCapture.capturePlayerIaidoPose(
                player, bodyYaw, headYawOffset, headPitch, limbPos, limbSpeed, attackTime, crouching, iaidoLean, slashSwingRad, seed
        ));
    }

    public static CapturedMesh createCrystalProxy(float width, float height, float bodyYaw, long seed) {
        return new CapturedMesh(EntityMeshCapture.createCrystalProxy(width, height, bodyYaw, seed));
    }
}
