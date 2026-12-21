package qwq.qingyi.annihilationblade.render_engine.target;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.FxCompat;

/**
 * 光影阴影同步玩家附着层（26.1.2 {@link AvatarRenderState} + {@link SubmitNodeCollector} 适配版，通过 Fabric
 * {@code LivingEntityRenderLayerRegistrationCallback} 挂载至 {@code AvatarRenderer}）。
 * <p>
 * <ul>
 *   <li>主场景渲染与非光影环境下首行 {@code if (!FxCompat.shadowPass())} 立即 0 开销返回，绝不在正常画面中画出白模；</li>
 *   <li>仅当 Iris 执行 Shadow Pass 且当前玩家持有无尽星空极星翼时，以单批 {@code RenderTypes.entityCutout(SOLID_WHITE_TEX, false)}
 *       重放 {@link ShadowProxy} 双缓冲前台轮廓四边形，让背后浑天仪与 6 翼在地面实时投射物理阴影。</li>
 * </ul>
 */
public final class ShadowProxyLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    /** 原版纯白不透明方块贴图（Alpha 恒为 1.0，在 entityCutout 阴影通道中 100% 实心遮光）。 */
    private static final Identifier SOLID_WHITE_TEX =
            Identifier.fromNamespaceAndPath("minecraft", "textures/block/white_concrete.png");

    public ShadowProxyLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @Override
    public void submit(
            PoseStack poseStack,
            SubmitNodeCollector submitNodeCollector,
            int packedLight,
            AvatarRenderState state,
            float yRot,
            float xRot
    ) {
        // 严禁在主场景可见通道绘制代理几何：仅 Iris Shadow Pass 放行
        if (!FxCompat.shadowPass() || !EngineConfigSnapshot.current().auraEnabled()) {
            return;
        }
        ShadowProxy.PlayerSlot slot = ShadowProxy.INSTANCE.findFrontSlot(state.id);
        if (slot == null) {
            return;
        }
        final int quadCount = slot.frontQuadCount();
        if (quadCount <= 0) {
            return;
        }
        final float[] verts = slot.frontBuffer();
        submitNodeCollector.submitCustomGeometry(
                poseStack,
                RenderTypes.entityCutout(SOLID_WHITE_TEX, false),
                (pose, vc) -> {
                    Matrix4f poseMat = pose.pose();
                    for (int q = 0; q < quadCount; q++) {
                        int o = q * 12;
                        vc.addVertex(poseMat, verts[o], verts[o + 1], verts[o + 2])
                                .setColor(255, 255, 255, 255).setUv(0.0F, 0.0F)
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight)
                                .setNormal(pose, 0.0F, 1.0F, 0.0F);
                        vc.addVertex(poseMat, verts[o + 3], verts[o + 4], verts[o + 5])
                                .setColor(255, 255, 255, 255).setUv(1.0F, 0.0F)
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight)
                                .setNormal(pose, 0.0F, 1.0F, 0.0F);
                        vc.addVertex(poseMat, verts[o + 6], verts[o + 7], verts[o + 8])
                                .setColor(255, 255, 255, 255).setUv(1.0F, 1.0F)
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight)
                                .setNormal(pose, 0.0F, 1.0F, 0.0F);
                        vc.addVertex(poseMat, verts[o + 9], verts[o + 10], verts[o + 11])
                                .setColor(255, 255, 255, 255).setUv(0.0F, 1.0F)
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight)
                                .setNormal(pose, 0.0F, 1.0F, 0.0F);
                    }
                }
        );
    }
}
