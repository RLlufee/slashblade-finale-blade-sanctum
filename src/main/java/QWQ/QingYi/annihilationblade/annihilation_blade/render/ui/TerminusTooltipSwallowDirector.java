package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中终焉 6.0 · 碎镜吞噬法则提交、物理反馈汇流与 E 键奇点闭幕演出导演（0-GC 包内辅助）。
 * <p>
 * 由 {@link TerminusStickyTooltipController} 持有并委派：
 * <ul>
 *   <li>响应碎镜碰撞、穿越外环、潮汐拉扯、奇点吞噬（7 种法则与六律共鸣同步提交）与流星吐出反馈；</li>
 *   <li>完整导演 E 键「万象归墟 · 奇点全吸坍缩」五幕闭幕演出及其向「暂时禁用特殊 Tooltip」态的收口。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusTooltipSwallowDirector {
   void pushRipple(TerminusStickyTooltipController c, float guiX, float guiY, float strength) {
      c.pinFlash = Math.max(c.pinFlash, Mth.clamp(strength * 0.72F, 0.0F, 1.0F));
      c.addShake(Mth.clamp(strength * 0.78F, 0.42F, 0.96F));
      TerminusStickyTooltipController.PinnedGeometry g = c.lockedGeometry != null ? c.lockedGeometry : c.lastRenderedGeometry;
      if (g != null) {
         TerminusStickyTooltipController.RingSample rs = c.cameraDynamics.sampleOuterRing(c, g, guiX, guiY);
         c.ringPulseAge = 0.001F;
         c.ringPulseOriginAng = rs.angleRad();
      }
   }

   void addSealImpulse(TerminusStickyTooltipController c, float velImpulse) {
      c.orbitYawVel = Mth.clamp(c.orbitYawVel + velImpulse * 0.14F, -3.5F, 3.5F);
   }

   void triggerPrismPulse(TerminusStickyTooltipController c, float strength) {
      c.pinFlash = Math.max(c.pinFlash, Mth.clamp(strength, 0.0F, 1.0F));
   }

   void triggerBlueprintSweep(TerminusStickyTooltipController c) {
      c.blueprintScanEdge = 1.0F;
   }

   void onShardCollided(
      TerminusStickyTooltipController c,
      TerminusShardField.Shard a,
      TerminusShardField.Shard b,
      float contactGuiX,
      float contactGuiY,
      float impulse
   ) {
      // 极克制微触感震屏反馈（高冲量碰撞才有微妙震动，绝不晃眼）
      if (impulse > 0.22F) {
         c.addShake(Mth.clamp(impulse * 0.24F, 0.08F, 0.28F));
      }
   }

   void onShardCrossedRing(TerminusStickyTooltipController c, TerminusShardField.Shard shard, float ringAngleRad, float speedGuiPerSec) {
      c.pinFlash = Math.max(c.pinFlash, 0.28F);
      if (c.ringPulseAge <= 0.001F) {
         c.ringPulseAge = 0.001F;
         c.ringPulseOriginAng = ringAngleRad;
      }
   }

   void onShardTidalEnter(TerminusStickyTooltipController c, TerminusShardField.Shard shard) {
      if (shard != null && shard.isFinalVerse()) {
         c.pinFlash = Math.max(c.pinFlash, 0.12F);
         return;
      }
      c.pinFlash = Math.max(c.pinFlash, 0.36F);
      c.addShake(0.24F);
   }

   void onShardSwallowed(TerminusStickyTooltipController c, TerminusShardField.Shard shard, boolean triggerLaw) {
      // 终章诗句「执此刃者」静默入渊：收掉爆闪、震屏、外环猛脉冲与法则直爆，令黑洞短暂屏息
      if (shard != null && shard.isFinalVerse()) {
         c.orbitYawVel *= 0.45F;
         c.orbitPitchVel *= 0.45F;
         return;
      }

      // 碎镜坠入中央黑洞视界：爆出光子环冲击波、奇点微坍缩与黑洞角动量跃升！
      c.pinFlash = 1.0F;
      c.lockRecoil = 0.88F;
      c.addShake(triggerLaw ? 0.86F : 0.64F);
      c.ringPulseAge = 0.001F;
      c.ringPulseOriginAng = shard.polarAngle;
      c.orbitYawVel = Mth.clamp(c.orbitYawVel + (Mth.cos(shard.swallowStartAng) >= 0.0F ? 1.8F : -1.8F), -4.5F, 4.5F);

      // 核心玩法闭环：吞掉 SA 或 SE 技能碎镜时，在唯一生效点同步写入持久空间干涉场（T1.6-D）并触发法则演出！
      if (triggerLaw && shard.lawType != TerminusTooltipShowcaseController.LawType.NONE) {
         TerminusShardField field = TerminusShardField.INSTANCE;
         float bhCx = field.centerX();
         float bhCy = field.centerY();
         float clusterR = Math.max(field.clusterRadius(), 64.0F);
         // 还原碎镜被吸入事件视界刹那的真实入点规范坐标（GL Y-up）
         float entryNormX = Mth.cos(shard.swallowStartAng) * (shard.swallowStartR / clusterR);
         float entryNormY = -Mth.sin(shard.swallowStartAng) * (shard.swallowStartR / clusterR);
         float dirNormX = shard.swallowDirX;
         float dirNormY = -shard.swallowDirY;

         // T1.6-F 隐藏「六律共鸣」会话追踪（投入全部 6 枚不同 SE 自动点亮和谐法典态）
         boolean newlyHarmonic = TerminusResonanceField.INSTANCE.recordSwallowedSe(shard.lawType);

         if (shard.lawType == TerminusTooltipShowcaseController.LawType.SPATIAL_FRACTURE) {
            TerminusResonanceField.FractureCommitResult res = TerminusResonanceField.INSTANCE.commitSpatialFracture(
               TerminusCausalField.INSTANCE, entryNormX, entryNormY, dirNormX, dirNormY
            );
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               TerminusTooltipShowcaseController.LawType.SPATIAL_FRACTURE,
               bhCx, bhCy, dirNormX, dirNormY, c
            );
            if (res.usedExistingCuts()) {
               // 「断空 → 空间破碎」拓扑联动：沿既有真断口崩分板块并迸发切面星尘
               field.physics().spawnCausalResonanceBurst(bhCx, bhCy, 0.52F, clusterR * 0.72F, 24);
            }
         } else if (shard.lawType == TerminusTooltipShowcaseController.LawType.DANKONG) {
            TerminusCausalField.DankongCommitResult res = TerminusCausalField.INSTANCE.commitDankong(
               entryNormX, entryNormY, dirNormX, dirNormY
            );
            TerminusTooltipShowcaseController.INSTANCE.triggerLawWithBend(
               TerminusTooltipShowcaseController.LawType.DANKONG,
               bhCx, bhCy, res.dirNormX(), res.dirNormY(), res.bendAngleRad(), c
            );
            if (res.deflectedByVortex()) {
               // 「裂界 → 断空」引力弯折联动：在涡眼剪切干涉节点迸发切伦科夫品红×冰青共振波！
               float hitGuiX = bhCx + res.impactNormX() * clusterR;
               float hitGuiY = bhCy - res.impactNormY() * clusterR;
               field.physics().spawnCausalResonanceBurst(hitGuiX, hitGuiY, 0.56F, clusterR * 0.62F, 22);
            }
         } else if (shard.lawType == TerminusTooltipShowcaseController.LawType.WORLD_RIFT) {
            TerminusCausalField.WorldRiftCommitResult res = TerminusCausalField.INSTANCE.commitWorldRift(
               entryNormX, entryNormY, dirNormX, dirNormY
            );
            float vGuiX = bhCx + res.vortexNormX() * clusterR;
            float vGuiY = bhCy - res.vortexNormY() * clusterR;
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               TerminusTooltipShowcaseController.LawType.WORLD_RIFT,
               vGuiX, vGuiY, res.guideDirX(), res.guideDirY(), c
            );
            if (res.anchoredToCut()) {
               // 「断空 → 裂界」沿旧痕坍缩吸附：在旧断口涡心爆发靛紫引力吸附环与星屑
               field.physics().spawnCausalResonanceBurst(vGuiX, vGuiY, 0.44F, clusterR * 0.56F, 18);
            }
         } else if (shard.lawType == TerminusTooltipShowcaseController.LawType.CAUSALITY_COLLAPSE) {
            TerminusResonanceField.TimeWindowCommitResult res = TerminusResonanceField.INSTANCE.commitCausalityCollapse(
               TerminusCausalField.INSTANCE, field, TerminusCausalHistory.INSTANCE,
               entryNormX, entryNormY, dirNormX, dirNormY
            );
            float wGuiX = bhCx + res.normX() * clusterR;
            float wGuiY = bhCy - res.normY() * clusterR;
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               TerminusTooltipShowcaseController.LawType.CAUSALITY_COLLAPSE,
               wGuiX, wGuiY, dirNormX, dirNormY, c
            );
            field.physics().spawnCausalResonanceBurst(wGuiX, wGuiY, TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED, clusterR * 0.56F, 20);
         } else if (shard.lawType == TerminusTooltipShowcaseController.LawType.TERMINUS_ECHO) {
            TerminusCausalField.UndoResult undoRes = TerminusCausalField.INSTANCE.undoLastIntervention();
            float echoNormX = undoRes.undone() ? undoRes.anchorNormX() : 0.0F;
            float echoNormY = undoRes.undone() ? undoRes.anchorNormY() : 0.0F;
            TerminusCausalHistory.INSTANCE.beginRewind(field, shard.slotIndex, field.lastTimeSec(), echoNormX, echoNormY);
            boolean chained = TerminusResonanceField.INSTANCE.triggerEchoCausalChainIfResonant(
               TerminusCausalField.INSTANCE, echoNormX, echoNormY
            );
            if (undoRes.undone()) {
               float undoGuiX = bhCx + echoNormX * clusterR;
               float undoGuiY = bhCy - echoNormY * clusterR;
               field.physics().spawnCausalResonanceBurst(undoGuiX, undoGuiY, TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED, clusterR * 0.58F, 20);
            } else if (chained) {
               field.physics().spawnCausalResonanceBurst(bhCx, bhCy, TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED, clusterR * 0.62F, 18);
            }
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               TerminusTooltipShowcaseController.LawType.TERMINUS_ECHO,
               bhCx, bhCy, dirNormX, dirNormY, c
            );
         } else if (shard.lawType == TerminusTooltipShowcaseController.LawType.PHANTOM_JUDGEMENT) {
            TerminusResonanceField.PhantomCommitResult res = TerminusResonanceField.INSTANCE.commitPhantomJudgement(
               TerminusCausalField.INSTANCE, field, entryNormX, entryNormY
            );
            float oGuiX = bhCx + res.originNormX() * clusterR;
            float oGuiY = bhCy - res.originNormY() * clusterR;
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               TerminusTooltipShowcaseController.LawType.PHANTOM_JUDGEMENT,
               oGuiX, oGuiY, dirNormX, dirNormY, c
            );
            if (res.emergedFromWindow()) {
               // 「因果坍缩 × 幻影审判」门扉破出：Ψ-0k 时窗裂隙口爆出冰青×星金双色脉冲
               field.physics().spawnCausalResonanceBurst(oGuiX, oGuiY, 0.56F, clusterR * 0.64F, 26);
            }
         } else if (shard.lawType == TerminusTooltipShowcaseController.LawType.VOID_DOMINION) {
            TerminusResonanceField.VoidZoneCommitResult res = TerminusResonanceField.INSTANCE.commitVoidDominion(
               TerminusCausalField.INSTANCE, entryNormX, entryNormY, dirNormX, dirNormY
            );
            float zGuiX = bhCx + res.normX() * clusterR;
            float zGuiY = bhCy - res.normY() * clusterR;
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               TerminusTooltipShowcaseController.LawType.VOID_DOMINION,
               zGuiX, zGuiY, dirNormX, dirNormY, c
            );
            field.physics().spawnCausalResonanceBurst(zGuiX, zGuiY, 0.08F, clusterR * 0.68F, 18);
         } else {
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               shard.lawType,
               bhCx,
               bhCy,
               dirNormX,
               dirNormY,
               c
            );
         }

         if (newlyHarmonic || TerminusResonanceField.INSTANCE.consumePendingHarmonicBurst()) {
            // 隐藏互动「六律共鸣」激活刹那：外环金白波澜与视界谐振爆发
            c.pinFlash = 1.0F;
            c.ringPulseAge = 0.001F;
            c.ringPulseOriginAng = shard.polarAngle;
            field.physics().spawnCausalResonanceBurst(bhCx, bhCy, TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED, clusterR * 0.92F, 30);
         }
      }
   }

   void onShardEjected(TerminusStickyTooltipController c, TerminusShardField.Shard shard) {
      if (shard != null && shard.isFinalVerse()) {
         c.pinFlash = Math.max(c.pinFlash, 0.18F);
         return;
      }
      c.pinFlash = Math.max(c.pinFlash, 0.65F);
      c.addShake(0.42F);
   }

   void onClusterReassemble(TerminusStickyTooltipController c) {
      c.pinFlash = Math.max(c.pinFlash, 0.56F);
      c.addShake(0.32F);
   }

   /** 锁定态按下 E 键：启动黑洞吸收全部元素 → 缩小成奇点原点 → 消失并暂时禁用特殊 Tooltip 的闭幕演出。 */
   void beginSingularityDismiss(TerminusStickyTooltipController c) {
      if (c.lockedGeometry != null && !c.pinnedStack.isEmpty()) {
         c.lastRenderedGeometry = c.lockedGeometry;
         c.lastRenderedStack = c.pinnedStack.copy();
         c.lastRenderedTitle = c.pinnedTitle;
         if (c.ownerScreen != null) {
            c.lastRenderedScreen = c.ownerScreen;
         }
      }
      if (c.draggingShardMode) {
         TerminusShardField.INSTANCE.endDragShard(c);
      }
      c.phase = TerminusStickyTooltipController.PinPhase.IDLE;
      c.ownerScreen = null;
      c.lockedGeometry = null;
      c.pinnedStack = ItemStack.EMPTY;
      c.pinnedTitle = List.of();
      c.leftDown = false;
      c.draggingOrbit = false;
      c.draggingShardMode = false;
      c.pressedControlBadge = false;
      c.pressedShard = null;
      c.pressedOnRing = false;
      c.pressedDuringCoast = false;
      c.pureGazeLocked = false;
      c.dragCoasting = false;
      c.postDragHoldSec = 0.0F;
      c.postCoastFreezeLeave = false;
      c.dismissStartScale = c.blackHoleBirthScale();
      TerminusPoemDirector.INSTANCE.snapshotClosingEchoState();
      c.visibilityProgress = 1.0F;
      c.singularityDismissActive = true;
      c.singularityDismissSec = 0.0F;
      c.singularityAbsorbBurstDone = false;
      c.pinFlash = 1.0F;
      c.addShake(0.75F);
      c.ringPulseAge = 0.001F;
      c.ringPulseOriginAng = (float)Math.PI;
      TerminusTooltipShowcaseController.INSTANCE.stopLaw();
      TerminusCausalField.INSTANCE.beginSoftClearAll();
      TerminusCausalHistory.INSTANCE.clear();
      TerminusBlueprintInspector.INSTANCE.clearPinnedFocus();
      TerminusShardField.INSTANCE.beginSingularityAbsorbAll();
   }

   /** 推进 E 键奇点全吸闭幕演出帧逻辑；返回 true 表示继续由 Post 层绘制，false 表示已结束并进入暂时禁用态。 */
   boolean tickSingularityDismiss(TerminusStickyTooltipController c) {
      if (c.lastRenderedGeometry == null || c.lastRenderedStack.isEmpty()) {
         this.finishSingularityDismissToDisabled(c);
         return false;
      }
      float dtDismiss = c.stepClock();
      TerminusCausalField.INSTANCE.tick(dtDismiss);
      TerminusResonanceField.INSTANCE.tick(dtDismiss);
      TerminusCausalHistory.INSTANCE.tickPulse(dtDismiss);
      TerminusTooltipShowcaseController.INSTANCE.tick(dtDismiss, -9999.0F, -9999.0F, false, null);
      float prevSec = c.singularityDismissSec;
      c.singularityDismissSec += dtDismiss;
      TerminusPoemDirector.ClosingSnapshot closing = c.closingSnapshot();

      // 0.00 -> 1.30s：黑洞伴随吸收海量碎镜加速旋卷坍缩；1.30s 进入停顿后彻底归于沉静
      float spinPhase = Mth.clamp(c.singularityDismissSec / TerminusPoemDirector.DISMISS_COLLAPSE_END_SEC, 0.0F, 1.0F);
      if (c.singularityDismissSec < TerminusPoemDirector.DISMISS_COLLAPSE_END_SEC) {
         c.orbitYaw += dtDismiss * (1.2F + spinPhase * 4.8F);
         c.targetOrbitYaw = c.orbitYaw;
         c.orbitSpinEnergy = Mth.clamp(0.45F + spinPhase * 0.65F, 0.0F, 1.0F);
         c.camDist = Mth.clamp(
            c.camDist + dtDismiss * (c.singularityDismissSec > 0.66F ? 6.5F : 1.2F),
            TerminusStickyTooltipController.MIN_CAM_DIST, TerminusStickyTooltipController.MAX_CAM_DIST
         );
         c.targetCamDist = c.camDist;
      } else {
         c.orbitSpinEnergy *= (float)Math.exp(-dtDismiss * 8.0);
      }

      c.ringAlphaScale = closing.ringAlphaScale();
      c.panelOpacity = 1.0F;
      c.ringHoveredNow = false;
      c.ringHoverStrength = 0.0F;

      if (c.pinFlash > 0.001F) {
         c.pinFlash *= (float)Math.exp(-dtDismiss * 3.8);
      }
      if (c.ringPulseAge > 0.0F) {
         c.ringPulseAge += dtDismiss / TerminusStickyTooltipController.RING_PULSE_DURATION_SEC;
         if (c.ringPulseAge >= 1.0F) {
            c.ringPulseAge = 0.0F;
         }
      }
      if (c.shakeTrauma > 0.001F && c.singularityDismissSec < TerminusPoemDirector.DISMISS_COLLAPSE_END_SEC) {
         c.shakeTrauma *= (float)Math.exp(-dtDismiss * 10.5);
         c.shakePhase += dtDismiss * 68.0F;
         float amp = c.shakeTrauma * c.shakeTrauma * 3.8F;
         c.shakeOffsetX = (Mth.sin(c.shakePhase) * 0.68F + Mth.cos(c.shakePhase * 1.73F + 1.1F) * 0.32F) * amp;
         c.shakeOffsetY = (Mth.cos(c.shakePhase * 1.17F + 0.4F) * 0.68F + Mth.sin(c.shakePhase * 2.11F) * 0.32F) * amp;
      } else {
         c.shakeTrauma = 0.0F;
         c.shakeOffsetX = 0.0F;
         c.shakeOffsetY = 0.0F;
      }

      // 0.68s 拍点：全部碎镜刚刚没入黑洞视界刹那，引爆收缩冲击环与 32 颗奇点星火！
      if (!c.singularityAbsorbBurstDone
         && prevSec < TerminusPoemDirector.DISMISS_ABSORB_BURST_SEC
         && c.singularityDismissSec >= TerminusPoemDirector.DISMISS_ABSORB_BURST_SEC) {
         c.singularityAbsorbBurstDone = true;
         c.pinFlash = 1.0F;
         c.lockRecoil = 1.0F;
         c.addShake(0.74F);
         TerminusShardField.INSTANCE.triggerSingularityAbsorbCompleteBurst();
      }

      if (c.singularityDismissSec >= TerminusStickyTooltipController.SINGULARITY_DISMISS_DURATION_SEC) {
         this.finishSingularityDismissToDisabled(c);
         return false;
      }
      return true;
   }

   /** 闭幕演出结束：黑洞奇点彻底消失，正式置位「暂时禁用特殊 Tooltip」。 */
   void finishSingularityDismissToDisabled(TerminusStickyTooltipController c) {
      c.singularityDismissActive = false;
      c.singularityDismissSec = 0.0F;
      c.singularityAbsorbBurstDone = false;
      c.temporarilyDisabled = true;
      c.chargeProgress = 0.0F;
      c.visibilityProgress = 0.0F;
      c.enterTimelineSec = 0.0F;
      c.act2BurstTriggered = false;
      c.lockExpand = 0.0F;
      c.pinFlash = 0.0F;
      c.ringHoverStrength = 0.0F;
      c.ringPulseAge = 0.0F;
      c.panelOpacity = 1.0F;
      c.ringAlphaScale = 1.0F;
      c.shakeTrauma = 0.0F;
      c.shakeOffsetX = 0.0F;
      c.shakeOffsetY = 0.0F;
      c.resetCameraImmediate();
      TerminusTooltipShowcaseController.INSTANCE.reset();
      TerminusShardField.INSTANCE.resetDynamics();
      TerminusPoemDirector.INSTANCE.resetSession();
      TerminusCausalField.INSTANCE.resetSessionImmediate();
      TerminusResonanceVfxRenderer.INSTANCE.invalidatePastSnapshot();
      TerminusCausalHistory.INSTANCE.clear();
      TerminusBlueprintInspector.INSTANCE.reset();
      c.clearFadeCache();
   }
}
