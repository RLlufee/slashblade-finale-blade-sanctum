package QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.nightfall_dragon.item.NightfallDragonItemSupport;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallRenderModule;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.gui.NightfallGuiItemFboPass;
import QWQ.QingYi.annihilationblade.render.client.core.FxManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.HandPostPass;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationblade.render_engine.gl.HandCompat;
import QWQ.QingYi.annihilationblade.render_engine.gl.SlashBladeRenderCompat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import mods.flammpfeil.slashblade.client.renderer.util.BladeRenderState;
import mods.flammpfeil.slashblade.entity.BladeStandEntity;
import mods.flammpfeil.slashblade.event.client.RenderOverrideEvent;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.item.SwordType;
import java.util.EnumSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * 魔龙夜陨刀体 3.0 外观 {@link RenderOverrideEvent} 监听器。
 * <p>
 * <ul>
 *   <li>拦截 {@code blade} / {@code blade_damaged} 时在同 {@code hardpointA} 伴随补绘 9 节逆鳞与 24 枚封龙锁链；</li>
 *   <li>组合实体载体、主手判定、{@code ISlashBladeState} 拔刀态与同帧鞘位姿分离度，合刀/副手/背刀/刀挂台压回逆鳞外推至 0 防穿鞘；</li>
 *   <li>第一人称无光影经 {@link HandPostPass}（{@code <=4} 槽）输出 4 级线性 HDR Bloom，光影包下 3D 世界转入 Stage 2a 延迟本体与 HDR 通道。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class NightfallBladeRenderer {
   private static final ThreadLocal<Boolean> REENTRY_GUARD = ThreadLocal.withInitial(() -> Boolean.FALSE);
   private static final Matrix4f INV_VIEW_SCRATCH = new Matrix4f();
   private static final Vector4f POS_SCRATCH = new Vector4f();
   private static final long UNSHEATHE_GRACE_TICKS = 45L;

   private static final class PoseTracker {
      float bladeX;
      float bladeY;
      float bladeZ;
      int bladeFrame = -1;
      float sheathX;
      float sheathY;
      float sheathZ;
      int sheathFrame = -1;
      float lastSheathDistSq = -1.0F;
      int distFrame = -100;
   }

   private static final Map<Integer, PoseTracker> SHEATH_POSE_MAP = new HashMap<>();
   private static int worldFrameSeq;

   private NightfallBladeRenderer() {
   }

   public static void beginWorldFrame() {
      worldFrameSeq++;
      if ((worldFrameSeq & 255) == 0 && SHEATH_POSE_MAP.size() > 64) {
         SHEATH_POSE_MAP.clear();
      }
   }

   public static void clearRuntimeTrackers() {
      SHEATH_POSE_MAP.clear();
   }

   @SubscribeEvent
   public static void onRenderOverride(RenderOverrideEvent event) {
      if (REENTRY_GUARD.get()) {
         return;
      }
      ItemStack stack = event.getStack();
      if (!NightfallDragonItemSupport.isNightfallDragon(stack)) {
         return;
      }
      if (!EngineConfigSnapshot.current().rendererEnabled() || !NightfallShaders.bladeReady()) {
         return;
      }
      if (FxCompat.shadowPass()) {
         return;
      }

      String target = event.getTarget();
      if (target == null || target.isEmpty()) {
         return;
      }
      String lower = target.toLowerCase(Locale.ROOT);
      WavefrontObject model = event.getModel();
      ResourceLocation texture = event.getTexture();
      if (model == null || texture == null) {
         return;
      }

      // 新 OBJ 已清除旧版反面 *_luminous 假壳分组，若旧版调用命中且模型无此组则静音取消
      if (lower.endsWith("_luminous") || "item_dragon_halo_luminous".equals(lower)) {
         if (SlashBladeRenderCompat.findGroup(model, target) == null) {
            event.setCanceled(true);
         }
         return;
      }

      Matrix4f activeProj = RenderSystem.getProjectionMatrix();
      boolean isGui = Math.abs(activeProj.m33()) >= 0.5F;
      boolean irisHandActive = !isGui && !HandCompat.renderingLateHand && FxCompat.isIrisHandRendering();
      boolean isFirstPerson = !isGui && (HandCompat.renderingLateHand || irisHandActive || !FxManager.isInLevelRender());
      boolean shaderOverrideActive = !isGui && !HandCompat.renderingLateHand && FxCompat.isOverridingShaders();

      // 仅当第三方界面直接调用 ItemRenderer 绕过离屏 FBO 管线时，在 durability.obj 后以静态 SDF 贴片回退补绘外焰
      if (isGui && !NightfallGuiItemFboPass.isCapturing() && ("color".equals(lower) || "color_r".equals(lower))
         && texture.getPath().contains("durability") && NightfallShaders.itemAuraReady()) {
         REENTRY_GUARD.set(true);
         try {
            event.setCanceled(true);
            PoseStack poseStack = event.getPoseStack();
            MultiBufferSource bufferSource = event.getBuffer();
            MultiBufferSource.BufferSource flushable = (bufferSource instanceof MultiBufferSource.BufferSource bs) ? bs : null;
            int packedLight = resolveBladeLight(poseStack.last().pose(), true);
            BladeRenderState.renderOverrided(stack, model, target, texture, poseStack, bufferSource, packedLight);
            if (flushable != null) {
               flushable.endBatch();
            }

            NightfallBladeStateTracker.RenderState guiState = NightfallBladeStateTracker.INSTANCE.sampleGuiStatic(stack);
            EnumSet<SwordType> swordTypes = SwordType.from(stack);
            boolean itemDamaged = swordTypes.contains(SwordType.BROKEN);
            boolean itemHasSheath = !swordTypes.contains(SwordType.NOSCABBARD);
            int variantCode = NightfallBladeItemAuraRenderer.resolveVariantCode(itemDamaged, itemHasSheath);

            float damageRatio = stack.getMaxDamage() > 0
               ? (float)stack.getDamageValue() / (float)stack.getMaxDamage()
               : 0.0F;
            poseStack.pushPose();
            try {
               // 抵消 SlashBladeTEISR 在绘制 durability.obj 前施加的 (0, 0, +0.1 - 2.0 * damageRatio) 位移，恢复 item_blade 局部坐标系
               poseStack.translate(0.0F, 0.0F, -0.1F + 2.0F * damageRatio);
               RenderType auraRt = NightfallBladeRenderTypes.itemAura(guiState.formBucket, true, variantCode);
               NightfallBladeItemAuraRenderer.emitOuterSilhouetteRim(bufferSource.getBuffer(auraRt), poseStack);
               if (flushable != null) {
                  flushable.endBatch(auraRt);
               }
            } finally {
               poseStack.popPose();
            }
         } finally {
            REENTRY_GUARD.set(false);
            SlashBladeRenderCompat.resetBladeStaticState();
         }
         return;
      }

      NightfallBladeRenderTypes.BladeVariant variant = resolveVariant(lower, isGui, isFirstPerson);
      if (variant == null) {
         return;
      }

      // Iris 光影 GBuffer 阶段会对非 Iris 自定义 Shader 限制 Color/Depth Mask：
      // - 未走延迟重绘的第一人称手部直接放行原版渲染（自动贴新 2K nightfall_dragon.png）；
      // - 3D 世界刀体在引擎活跃且剩余容量可容纳整刀部件（<=3 槽）时转入 Stage 2a 延迟本体 + HDR，否则放行原版
      if (shaderOverrideActive) {
         if (isFirstPerson || !EnginePipeline.INSTANCE.active() || !NightfallBladeRenderQueue.canEnqueue(3)) {
            return;
         }
      }

      REENTRY_GUARD.set(true);
      try {
         PoseStack poseStack = event.getPoseStack();
         Matrix4f currentPose = poseStack.last().pose();
         int packedLight = resolveBladeLight(currentPose, isGui);

         boolean isBladeBody = "blade".equals(lower) || "blade_damaged".equals(lower);
         boolean isDamaged = "blade_damaged".equals(lower);
         boolean isBladeFragment = "blade_fragment".equals(lower);
         boolean isSheath = "sheath".equals(lower);
         boolean isItem = lower.startsWith("item_");

         // 按槽位与载体判定该把刀的形态、拔刀态与是否允许逆鳞外推（合刀/副手/背刀/刀挂台压回至 0 防穿鞘）
         Entity repEntity = stack.getEntityRepresentation();
         LivingEntity owner = resolveOwnerEntity(stack, isFirstPerson);
         int stackKey = NightfallBladeStateTracker.resolveStableStackKey(stack, isFirstPerson, repEntity);
         if (!isGui) {
            recordPartOriginForSheathCheck(stackKey, currentPose, isBladeBody, isSheath);
         }

         NightfallBladeStateTracker.RenderState state;
         if (isGui) {
            state = NightfallBladeStateTracker.INSTANCE.sampleGuiStatic(stack);
         } else {
            boolean allowSpineLift = !isItem && shouldAllowSpineLift(stack, stackKey, repEntity, owner, isFirstPerson);
            state = NightfallBladeStateTracker.INSTANCE.sample(stackKey, stack, allowSpineLift, owner);
         }

         if (isFirstPerson && isBladeBody) {
            NightfallBladeRenderQueue.recordFirstPersonForm(state.formProgress);
         }

         int formBucket = state.formBucket;
         MultiBufferSource bufferSource = event.getBuffer();
         MultiBufferSource.BufferSource flushable = (bufferSource instanceof MultiBufferSource.BufferSource bs) ? bs : null;

         // 1. 取消原版绘制，并按需绘制本体 + 伴随逆鳞与锁链（常规无光影通路支持同形态动态态批次隔离）
         event.setCanceled(true);
         if (!shaderOverrideActive) {
            RenderType bladeRt = NightfallBladeRenderTypes.bladePbr(texture, variant, formBucket);
            boolean dynamicBatch = !isGui && NightfallBladeRenderTypes.isDynamicState(formBucket, state);
            if (!isGui && flushable != null && NightfallBladeRenderTypes.wouldConflictWithBucket(variant, formBucket, state)) {
               flushable.endBatch(bladeRt);
            }
            if (!isGui) {
               NightfallBladeRenderTypes.updateBucketDynamic(variant, formBucket, state);
            }

            // 仅非 GUI 刀鞘允许附魔光，位移刀身/逆鳞/锁链关闭 SLASHBLADE_GLINT 防止附魔光脱壳
            boolean enableGlint = isSheath && !isGui;
            BladeRenderState.renderOverrided(
               stack,
               model,
               target,
               texture,
               poseStack,
               bufferSource,
               packedLight,
               loc -> NightfallBladeRenderTypes.bladePbr(loc, variant, formBucket),
               enableGlint
            );

            // 常规世界、第一人称以及背包 3D 人物立绘均伴随补绘逆鳞与锁链（背包立绘保持静止归位态）
            if (isBladeBody) {
               VertexConsumer consumer = bufferSource.getBuffer(bladeRt);
               NightfallBladeAnchors.INSTANCE.emitSpinesToConsumer(
                  consumer, poseStack, model, state.spineLifts, packedLight, isDamaged
               );
               if (state.showChains) {
                  NightfallBladeAnchors.INSTANCE.emitChainsToConsumer(
                     consumer, poseStack, model, state.chainBurst01, packedLight
                  );
               }
            }

            if (dynamicBatch && flushable != null) {
               flushable.endBatch(bladeRt);
            }

            // 物品图标（GUI/Item Zoom/背包/掉落物）本体直挂贴身特效层：先落盘刀体深度再绘刀鞘封印环/裂纹、主刀独立轮廓流焰与雷弧
            if (isItem && NightfallShaders.itemAuraReady()) {
               if (flushable != null && !dynamicBatch) {
                  flushable.endBatch(bladeRt);
               }
               boolean itemDamaged = "item_damaged".equals(lower);
               boolean itemHasSheath = !"item_bladens".equals(lower);
               int variantCode = NightfallBladeItemAuraRenderer.resolveVariantCode(itemDamaged, itemHasSheath);
               RenderType auraRt = NightfallBladeRenderTypes.itemAura(formBucket, isGui, variantCode);
               NightfallBladeItemAuraRenderer.emitItemAura(
                  bufferSource.getBuffer(auraRt),
                  poseStack,
                  itemDamaged,
                  itemHasSheath,
                  !isGui
               );
               if (flushable != null) {
                  flushable.endBatch(auraRt);
               }
            }
         }

         // 2. 排入第一人称 HandPostPass 或 3D 世界延迟本体/HDR 队列（整刀固定 <= 4 槽）
         if (isFirstPerson) {
            if (HandPostPass.INSTANCE.isCapturing() && (isBladeBody || isSheath)) {
               enqueueHandPart(currentPose, activeProj, model, target, texture, variant.shaderMode, NightfallBladeAnchors.PART_BODY, state);
               if (isBladeBody && !isDamaged) {
                  enqueueHandPart(
                     currentPose, activeProj, model, NightfallBladeAnchors.GROUP_SPINES, texture,
                     1, NightfallBladeAnchors.PART_SPINE, state
                  );
               }
               if (isBladeBody && state.showChains) {
                  enqueueHandPart(
                     currentPose, activeProj, model, NightfallBladeAnchors.GROUP_CHAINS, texture,
                     1, NightfallBladeAnchors.PART_CHAIN, state
                  );
               }
            }
         } else if (!isGui) {
            if (isBladeBody || isBladeFragment || isSheath || isItem) {
               NightfallBladeRenderQueue.enqueue(
                  currentPose, activeProj, model, target, texture,
                  variant.shaderMode, NightfallBladeAnchors.PART_BODY,
                  shaderOverrideActive, packedLight, state
               );
               if (isBladeBody && !isDamaged) {
                  NightfallBladeRenderQueue.enqueue(
                     currentPose, activeProj, model, NightfallBladeAnchors.GROUP_SPINES, texture,
                     1, NightfallBladeAnchors.PART_SPINE,
                     shaderOverrideActive, packedLight, state
                  );
               }
               if (isBladeBody && state.showChains) {
                  NightfallBladeRenderQueue.enqueue(
                     currentPose, activeProj, model, NightfallBladeAnchors.GROUP_CHAINS, texture,
                     1, NightfallBladeAnchors.PART_CHAIN,
                     shaderOverrideActive, packedLight, state
                  );
               }
            }
         }
      } finally {
         REENTRY_GUARD.set(false);
         SlashBladeRenderCompat.resetBladeStaticState();
      }
   }

   private static void enqueueHandPart(
      Matrix4f currentPose,
      Matrix4f activeProj,
      WavefrontObject model,
      String target,
      ResourceLocation texture,
      int shaderMode,
      int partCode,
      NightfallBladeStateTracker.RenderState state
   ) {
      if (!NightfallBladeRenderQueue.recordHandExtra(partCode, state)) {
         return;
      }
      HandPostPass.INSTANCE.enqueueHandMesh(
         NightfallRenderModule.HAND_RENDERER_KEY,
         currentPose,
         activeProj,
         model,
         target,
         texture,
         shaderMode,
         state.swingMomentum
      );
   }

   /**
    * 组合载体、主手归属、拔刀状态与同帧鞘位姿分离度判定刀身是否出鞘（防止合刀/副手/背刀/刀挂台穿鞘）。
    */
   private static boolean shouldAllowSpineLift(
      ItemStack stack,
      int stackKey,
      @Nullable Entity repEntity,
      @Nullable LivingEntity owner,
      boolean isFirstPerson
   ) {
      // 1. 刀挂台一律视为收纳展示态，禁止逆鳞外推穿鞘
      if (repEntity instanceof BladeStandEntity) {
         return false;
      }
      // 2. 非手持（含掉落物与快捷栏 0 号槽背刀）以及副手（SlashBlade 副手恒为合刀收纳渲染）一律禁止外推
      if (owner == null || stack != owner.getMainHandItem()) {
         return false;
      }

      // 3. 若近 2 帧内实测到 blade 与 sheath 原点距离，以物理分离 (>0.16m) 为前提；否则回退 ISlashBladeState 拔刀态
      PoseTracker tracker = SHEATH_POSE_MAP.get(stackKey);
      if (tracker != null && tracker.lastSheathDistSq >= 0.0F && (worldFrameSeq - tracker.distFrame) <= 2) {
         return tracker.lastSheathDistSq > 0.0256F;
      }
      return stack.getCapability(ItemSlashBlade.BLADESTATE).map(NightfallBladeRenderer::isStateUnsheathed).orElse(false);
   }

   private static boolean isStateUnsheathed(ISlashBladeState state) {
      ResourceLocation combo = state.getComboSeq();
      if (combo != null) {
         String path = combo.getPath();
         if (!"none".equals(path) && !path.contains("standby")) {
            return true;
         }
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc != null && mc.level != null) {
         long dt = mc.level.getGameTime() - state.getLastActionTime();
         if (dt >= 0L && dt <= UNSHEATHE_GRACE_TICKS) {
            return true;
         }
      }
      return false;
   }

   private static void recordPartOriginForSheathCheck(int stackKey, Matrix4f pose, boolean isBladeBody, boolean isSheath) {
      if (!isBladeBody && !isSheath) {
         return;
      }
      PoseTracker tracker = SHEATH_POSE_MAP.computeIfAbsent(stackKey, k -> new PoseTracker());
      if (isBladeBody) {
         tracker.bladeX = pose.m30();
         tracker.bladeY = pose.m31();
         tracker.bladeZ = pose.m32();
         tracker.bladeFrame = worldFrameSeq;
         if (tracker.sheathFrame == worldFrameSeq) {
            float dx = tracker.sheathX - tracker.bladeX;
            float dy = tracker.sheathY - tracker.bladeY;
            float dz = tracker.sheathZ - tracker.bladeZ;
            tracker.lastSheathDistSq = dx * dx + dy * dy + dz * dz;
            tracker.distFrame = worldFrameSeq;
         }
      } else if (isSheath) {
         tracker.sheathX = pose.m30();
         tracker.sheathY = pose.m31();
         tracker.sheathZ = pose.m32();
         tracker.sheathFrame = worldFrameSeq;
         if (tracker.bladeFrame == worldFrameSeq) {
            float dx = tracker.sheathX - tracker.bladeX;
            float dy = tracker.sheathY - tracker.bladeY;
            float dz = tracker.sheathZ - tracker.bladeZ;
            tracker.lastSheathDistSq = dx * dx + dy * dy + dz * dz;
            tracker.distFrame = worldFrameSeq;
         }
      }
   }

   @Nullable
   private static LivingEntity resolveOwnerEntity(ItemStack stack, boolean isFirstPerson) {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null) {
         return null;
      }
      if (isFirstPerson) {
         if (mc.player != null && (stack == mc.player.getMainHandItem() || stack == mc.player.getOffhandItem())) {
            return mc.player;
         }
         return null;
      }
      if (mc.level != null) {
         for (Player p : mc.level.players()) {
            if (p != null && (stack == p.getMainHandItem() || stack == p.getOffhandItem())) {
               return p;
            }
         }
      }
      return null;
   }

   private static int resolveBladeLight(Matrix4f currentPose, boolean isGui) {
      if (isGui) {
         return LightTexture.FULL_BRIGHT;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null) {
         return LightTexture.FULL_BRIGHT;
      }
      if (!FxManager.isInLevelRender() && mc.player != null) {
         return LevelRenderer.getLightColor(mc.level, BlockPos.containing(mc.player.getEyePosition()));
      }
      INV_VIEW_SCRATCH.set(FxManager.capturedView());
      if (Math.abs(INV_VIEW_SCRATCH.determinant()) < 1.0E-5F) {
         return LightTexture.FULL_BRIGHT;
      }
      INV_VIEW_SCRATCH.invert();
      POS_SCRATCH.set(0.0F, 0.0F, 0.0F, 1.0F).mul(currentPose).mul(INV_VIEW_SCRATCH);
      Vec3 cam = FxManager.capturedCameraPos();
      return LevelRenderer.getLightColor(
         mc.level,
         BlockPos.containing(cam.x + POS_SCRATCH.x, cam.y + POS_SCRATCH.y, cam.z + POS_SCRATCH.z)
      );
   }

   @Nullable
   private static NightfallBladeRenderTypes.BladeVariant resolveVariant(String lowerTarget, boolean isGui, boolean isFirstPerson) {
      if (isGui) {
         if (lowerTarget.startsWith("item_")) {
            return NightfallBladeRenderTypes.BladeVariant.GUI_ITEM;
         }
         if ("blade".equals(lowerTarget) || "blade_damaged".equals(lowerTarget) || "blade_fragment".equals(lowerTarget)) {
            return NightfallBladeRenderTypes.BladeVariant.GUI_BLADE;
         }
         if ("sheath".equals(lowerTarget)) {
            return NightfallBladeRenderTypes.BladeVariant.GUI_SHEATH;
         }
         return null;
      }
      if ("blade".equals(lowerTarget) || "blade_damaged".equals(lowerTarget) || "blade_fragment".equals(lowerTarget)) {
         return isFirstPerson
            ? NightfallBladeRenderTypes.BladeVariant.FIRST_PERSON_BLADE
            : NightfallBladeRenderTypes.BladeVariant.WORLD_BLADE;
      }
      if ("sheath".equals(lowerTarget)) {
         return isFirstPerson
            ? NightfallBladeRenderTypes.BladeVariant.FIRST_PERSON_SHEATH
            : NightfallBladeRenderTypes.BladeVariant.WORLD_SHEATH;
      }
      if (lowerTarget.startsWith("item_")) {
         return NightfallBladeRenderTypes.BladeVariant.WORLD_ITEM;
      }
      return null;
   }
}
