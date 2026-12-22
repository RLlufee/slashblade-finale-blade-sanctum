package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.ui;

import java.util.Locale;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 掌中观测终端法则快照生成与底部悬浮动态读数解析器（自 {@link StellarisTooltipShowcaseController} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class StellarisTooltipReadoutResolver {
   private StellarisTooltipReadoutResolver() {
   }

   /** 根据当前法则演播进度计算平滑的 GPU 参数、黑洞深度响应、流星时间流速、星盘收缩、顶层瞬时叠加与微颤偏移。 */
   static StellarisTooltipShowcaseController.ShowcaseState snapshotState(StellarisTooltipShowcaseController ctrl) {
      if (ctrl.activeLaw == StellarisTooltipShowcaseController.LawType.NONE || ctrl.lawDurationSec <= 0.01F) {
         if (ctrl.soulCaptureGlow <= 0.002F) {
            return StellarisTooltipShowcaseController.ShowcaseState.IDLE;
         }
         return new StellarisTooltipShowcaseController.ShowcaseState(
            0, 0.0F, 0.0F, 0.0F,
            0.0F, 0.0F, 0.7071F, 0.7071F,
            0.0F, 0.0F,
            0.0F, 0.0F, 0.0F,
            0.0F, 0.0F, 0.0F, 0.0F,
            1.0F, 1.0F, 0.0F, 0.0F, 0.0F,
            0.0F,
            ctrl.soulCaptureGlow,
            null, 0,
            0.0F, 0.0F, -1.0F, 0.0F, 0.0F
         );
      }

      float t = ctrl.lawAgeSec;
      float dur = ctrl.lawDurationSec;
      float p = Mth.clamp(t / dur, 0.0F, 1.0F);
      float intensity = smoothstep(0.0F, 0.045F, p) * (1.0F - smoothstep(0.86F, 1.0F, p));

      float shakeX = 0.0F;
      float shakeY = 0.0F;
      float bhSurge = 0.0F;
      float bhJet = 0.0F;
      float bhFrost = 0.0F;
      float bhSpinFreeze = 0.0F;
      float bhCollapsePinch = 0.0F;
      float bhTidalPulse = 0.0F;
      float bhGammaOverdrive = 0.0F;
      float gravBoost = 1.0F;
      float meteorTimeScale = 1.0F;
      float armPinch = 0.0F;
      float frostLock = 0.0F;
      float hexFreeze = 0.0F;
      float topOverlay = 0.0F;

      switch (ctrl.activeLaw) {
         case CURVATURE_RUPTURE -> {
            // 2.0 四幕(2.35s)：0~0.50s 网格波涌 → 0.46~1.12s 三虫洞连开四体共振 → 1.12~1.42s 三奇点满弓捏缩 → 1.42~2.35s 三点齐爆全屏多源干涉
            float squeeze = smoothstep(1.04F, 1.40F, t) * (1.0F - smoothstep(1.415F, 1.48F, t));
            float snapKick = (float)Math.exp(-Math.pow((t - 1.44F) / 0.085F, 2.0));
            armPinch = -0.056F * squeeze + 0.044F * snapKick + 0.024F * Mth.sin(p * Mth.TWO_PI * 2.5F) * intensity * (1.0F - squeeze);
            bhSurge = (0.48F * intensity * (0.65F + 0.35F * Mth.sin(t * 7.8F))) + 0.82F * snapKick;
            bhTidalPulse = Mth.clamp(0.55F * smoothstep(0.18F, 0.72F, t) * (1.0F - smoothstep(1.52F, 2.15F, t)) + 0.96F * snapKick, 0.0F, 1.0F);
            gravBoost = 1.0F + 1.25F * smoothstep(0.20F, 1.15F, t) * (1.0F - smoothstep(1.44F, 1.95F, t));

            // 1.41~1.54s 三虫洞同步崩断短促物理顿挫，其余阶段 0px 保字锐
            if (t >= 1.41F && t <= 1.54F) {
               float uS = (t - 1.41F) / 0.13F;
               float amp = 1.85F * (1.0F - uS) * (1.0F - uS);
               shakeX = Mth.sin(uS * Mth.PI * 3.5F + ctrl.lawSeed * 6.28F) * amp;
               shakeY = Mth.cos(uS * Mth.PI * 3.0F) * amp * 0.82F;
            }
            // Pass 5 仅在 1.40~1.64s 三点齐爆黄金 0.24s 点亮三处崩断刀锋星芒与边缘回闪
            if (t >= 1.40F && t <= 1.64F) {
               topOverlay = smoothstep(1.40F, 1.43F, t) * (1.0F - smoothstep(1.50F, 1.64F, t));
            }
         }
         case COSMIC_STRING_CUT -> {
            // 保持已实机测试定型的 1.95s 三幕宇宙弦切曲线 100% 不动
            float preSqueeze = smoothstep(0.42F, 0.58F, t) * (1.0F - smoothstep(0.60F, 0.65F, t));
            float masterKick = (float)Math.exp(-Math.pow((t - 0.645F) / 0.065F, 2.0));
            float snapKick = (float)Math.exp(-Math.pow((t - 1.375F) / 0.065F, 2.0));
            armPinch = -0.024F * preSqueeze + 0.028F * masterKick + 0.024F * snapKick;
            bhSurge = 0.45F * masterKick + 0.38F * snapKick;

            if (t >= 0.615F && t <= 0.74F) {
               float uJ = (t - 0.615F) / 0.125F;
               float amp = 1.65F * (1.0F - uJ) * (1.0F - uJ);
               float osc = Mth.sin(uJ * Mth.PI * 3.5F);
               shakeX = ctrl.lawDirX * amp * osc;
               shakeY = -ctrl.lawDirY * amp * osc;
            } else if (t >= 1.345F && t <= 1.445F) {
               float uC = (t - 1.345F) / 0.10F;
               float amp = 1.35F * (1.0F - uC) * (1.0F - uC);
               float osc = Mth.cos(uC * Mth.PI * 3.0F);
               shakeX = -ctrl.lawDirX * amp * osc;
               shakeY = ctrl.lawDirY * amp * osc;
            }
         }
         case ENTROPY_DISSOLUTION -> {
            // 第一幕(0~0.68s) 0.00 K 绝对冰封与黑洞减速熄光 → 第二幕(0.68~0.84s)绝对停拍 → 第三幕(0.84~2.25s)全屏 Voronoi 崩碎 + 黑洞冰青复燃闪回
            float freezeIn = smoothstep(0.0F, 0.18F, t);
            float unfreeze = 1.0F - smoothstep(0.83F, 0.90F, t);
            frostLock = freezeIn * unfreeze;
            hexFreeze = frostLock * 0.96F;
            bhSpinFreeze = smoothstep(0.06F, 0.42F, t) * (1.0F - smoothstep(0.83F, 0.92F, t));
            bhFrost = smoothstep(0.05F, 0.36F, t) * (1.0F - smoothstep(1.38F, 2.15F, t));
            // 0.84s 碎裂瞬间触发黑洞冰青→炽星白复燃脉冲！
            float relightSpike = (float)Math.exp(-Math.pow((t - 0.875F) / 0.095F, 2.0));
            bhTidalPulse = relightSpike;
            bhSurge = 0.95F * relightSpike;
            armPinch = -0.022F * smoothstep(0.55F, 0.82F, t) * unfreeze + 0.030F * relightSpike;
            // 流星群在热寂冰封期骤降至 0.09× 近乎悬停，0.84s 碎裂瞬间解冻释放！
            meteorTimeScale = 1.0F - 0.91F * smoothstep(0.08F, 0.32F, t) * unfreeze;

            if (t >= 0.835F && t <= 0.965F) {
               float uE = (t - 0.835F) / 0.13F;
               float amp = 1.85F * (1.0F - uE) * (1.0F - uE);
               shakeX = Mth.sin(uE * Mth.PI * 4.0F + 0.6F) * amp;
               shakeY = Mth.cos(uE * Mth.PI * 3.5F) * amp * 0.85F;
            }
            // Pass 5 在 0.66~1.02s 停拍与爆碎窗口点亮四角冰棱与瞬间水平星芒针线（严格挖空正文）
            if (t >= 0.66F && t <= 1.04F) {
               topOverlay = smoothstep(0.66F, 0.72F, t) * (1.0F - smoothstep(0.90F, 1.04F, t));
            }
         }
         case GAMMA_THUNDERBURST -> {
            // 星穹龙骸轨道炮阵列(3.40s)：追鼠连射 → 环阵净场 → 1.98~2.14s 0.16s 凝时抽光停拍 →
            // 2.14s 双巨兽龙王原地连续轰击 + 2.38s 二次过载暴涨 + 黑洞 2.0× 极轴爆发！
            float wave1Pulse = smoothstep(0.30F, 0.40F, t) * (1.0F - smoothstep(1.30F, 1.56F, t)) * 0.45F;
            float finaleAim = smoothstep(1.66F, 2.10F, t) * (1.0F - smoothstep(2.125F, 2.18F, t));
            float freezeHold = smoothstep(1.96F, 2.00F, t) * (1.0F - smoothstep(2.125F, 2.155F, t));
            float finaleBlast = smoothstep(2.12F, 2.17F, t) * (1.0F - smoothstep(2.86F, 3.32F, t));
            float finaleKick1 = (float)Math.exp(-Math.pow((t - 2.165F) / 0.095F, 2.0));
            float finaleKick2 = (float)Math.exp(-Math.pow((t - 2.405F) / 0.080F, 2.0)) * 0.78F;

            // 1.98~2.14s 凝时抽光停拍：流星骤降至 0.08× 悬停，六芒星与黑洞自旋冻结并向心蓄压，2.14s 爆射瞬间轰然释放！
            meteorTimeScale = 1.0F - 0.92F * freezeHold + 0.48F * finaleKick1;
            hexFreeze = freezeHold * 0.94F;
            bhSpinFreeze = freezeHold * 0.88F;
            bhCollapsePinch = smoothstep(1.74F, 2.10F, t) * (1.0F - smoothstep(2.13F, 2.19F, t)) * 0.78F;

            bhJet = Mth.clamp(0.75F * wave1Pulse + 2.00F * finaleBlast * (1.0F - freezeHold * 0.65F), 0.0F, 2.00F);
            bhSurge = Mth.clamp(0.42F * wave1Pulse + 1.18F * finaleBlast + 0.55F * finaleKick1 + 0.40F * finaleKick2, 0.0F, 1.50F);
            bhGammaOverdrive = Mth.clamp(0.38F * wave1Pulse + 0.58F * finaleAim + 1.00F * finaleBlast, 0.0F, 1.00F);
            bhTidalPulse = Mth.clamp(finaleKick1 + finaleKick2 * 0.72F, 0.0F, 1.0F);
            armPinch = -0.068F * finaleAim + 0.056F * finaleKick1 + 0.036F * finaleKick2;

            // 每波炮击瞬间施加极短促定向顿挫微颤（0.09~0.155s 后严格归 0px，保证面板文字 100% 锐利）
            float kickDur = (ctrl.gammaKickShakeAmp > 1.8F) ? 0.155F : 0.088F;
            if (ctrl.gammaKickShakeAge < kickDur && ctrl.gammaKickShakeAmp > 0.01F) {
               float uK = ctrl.gammaKickShakeAge / kickDur;
               float amp = ctrl.gammaKickShakeAmp * (1.0F - uK) * (1.0F - uK);
               float osc = Mth.sin(uK * Mth.PI * 4.2F);
               shakeX = ctrl.gammaKickShakeX * amp * osc;
               shakeY = ctrl.gammaKickShakeY * amp * osc;
            }

            // Pass 5 精准覆盖「1.97~2.14s 凝时黑丝绒收光边帷」+「2.14s 首爆 & 2.38s 二次过载跨屏宽银幕星芒」
            float finaleOverlay = (t >= 1.96F && t <= 2.74F)
               ? (smoothstep(1.96F, 2.00F, t) * (1.0F - smoothstep(2.54F, 2.74F, t)))
               : 0.0F;
            topOverlay = Mth.clamp(Math.max(finaleOverlay, ctrl.gammaOverlayPulse * 0.74F), 0.0F, 1.0F);
         }
         case VACUUM_DECAY_COLLAPSE -> {
            // 第一幕(0~0.62s)向心引力吞噬 → 第二幕(0.62~0.80s) 0.18s「瞬暗抽光」绝对死寂停拍 → 第三幕(0.80~1.45s)超新星抹除爆发 → 第四幕(0.86~2.95s)6 波长棱镜重绘波
            float inhale = smoothstep(0.0F, 0.16F, t) * (1.0F - smoothstep(0.76F, 0.82F, t));
            float deadSilence = smoothstep(0.60F, 0.635F, t) * (1.0F - smoothstep(0.785F, 0.815F, t));
            float boomKick = (float)Math.exp(-Math.pow((t - 0.83F) / 0.09F, 2.0));

            armPinch = -0.075F * inhale + 0.055F * boomKick;
            gravBoost = 1.0F + 2.60F * smoothstep(0.0F, 0.12F, t) * (1.0F - smoothstep(0.60F, 0.78F, t));
            // 0.62~0.80s 死寂停拍将流星与黑洞瞬间定格，0.80s 爆发瞬间轰然提速！
            meteorTimeScale = 1.0F - 0.94F * deadSilence + 0.55F * boomKick;
            hexFreeze = deadSilence * 0.96F;
            bhSpinFreeze = deadSilence * 0.94F;
            bhCollapsePinch = smoothstep(0.24F, 0.64F, t) * (1.0F - smoothstep(0.795F, 0.845F, t));

            // 第一幕引力吸气微颤(0.08~0.54s，进入 0.62s 死寂停拍前严格归 0!) + 0.80s 超新星爆发瞬震(0.795~0.945s)
            if (t >= 0.08F && t <= 0.54F) {
               float uSh = (t - 0.08F) / 0.46F;
               float amp = 1.40F * smoothstep(0.0F, 0.18F, uSh) * (1.0F - smoothstep(0.65F, 1.0F, uSh));
               shakeX = Mth.sin(t * 78.0F + ctrl.lawSeed * 6.28F) * amp;
               shakeY = Mth.cos(t * 94.0F + 1.3F) * amp * 0.78F;
            } else if (t >= 0.795F && t <= 0.945F) {
               float uB = (t - 0.795F) / 0.15F;
               float amp = 2.25F * (1.0F - uB) * (1.0F - uB);
               shakeX = Mth.sin(uB * Mth.PI * 4.5F + 0.4F) * amp;
               shakeY = Mth.cos(uB * Mth.PI * 4.0F) * amp * 0.82F;
            }

            // 0.80~2.30s 类星体吸积与 3.0× 双极喷流过载（死寂停拍期主动压低吸积留白给针尖奇点！）
            float quasar = smoothstep(0.79F, 0.86F, t) * (1.0F - smoothstep(1.65F, 2.75F, t));
            bhSurge = 1.50F * quasar + 0.35F * smoothstep(0.10F, 0.52F, t) * (1.0F - deadSilence);
            bhJet = 2.00F * quasar;
            bhTidalPulse = boomKick;

            // Pass 5 在 0.61~1.00s 精准覆盖「0.18s 瞬暗抽光边帷 + 0.80s 超新星宽银幕水平耀斑」
            if (t >= 0.605F && t <= 1.02F) {
               topOverlay = smoothstep(0.605F, 0.635F, t) * (1.0F - smoothstep(0.90F, 1.02F, t));
            }
         }
         case GENERIC_RESONANCE -> {
            bhSurge = 0.22F * intensity;
         }
         default -> {
         }
      }

      int activeGammaCount = (ctrl.activeLaw == StellarisTooltipShowcaseController.LawType.GAMMA_THUNDERBURST) ? StellarisTooltipGammaArray.packGammaCannons(ctrl) : 0;

      return new StellarisTooltipShowcaseController.ShowcaseState(
         ctrl.activeLaw.shaderCode,
         p,
         intensity,
         ctrl.lawSeed,
         ctrl.lawOriginGuiX,
         ctrl.lawOriginGuiY,
         ctrl.lawDirX,
         ctrl.lawDirY,
         shakeX,
         shakeY,
         bhSurge,
         bhJet,
         bhFrost,
         bhSpinFreeze,
         bhCollapsePinch,
         bhTidalPulse,
         bhGammaOverdrive,
         gravBoost,
         meteorTimeScale,
         armPinch,
         frostLock,
         hexFreeze,
         topOverlay,
         ctrl.soulCaptureGlow,
         activeGammaCount > 0 ? ctrl.gammaCannonBuf : null,
         activeGammaCount,
         ctrl.gammaFocusGuiX,
         ctrl.gammaFocusGuiY,
         ctrl.gammaImpactAgeSec,
         ctrl.gammaImpactStrength,
         ctrl.gammaCursorHitFlash
      );
   }

   /** 按优先级解析底部悬浮动态检视读数条（Readout Bar）的单帧文本与过渡动效元数据。 */
   static StellarisTooltipShowcaseController.ReadoutInfo resolveReadout(StellarisTooltipShowcaseController ctrl, float podZoom, boolean preferArt, boolean liveBhAllowed) {
      String zoomStr = String.format(Locale.ROOT, "%.2fx", podZoom);

      String targetKey;
      Component targetComp;
      int targetAccentRgb;
      float progress01 = -1.0F;
      boolean castingLaw = false;

      // 优先级 1：正在演播宇宙法则微缩效果
      if (ctrl.activeLaw != StellarisTooltipShowcaseController.LawType.NONE && ctrl.lawDurationSec > 0.01F) {
         progress01 = Mth.clamp(ctrl.lawAgeSec / ctrl.lawDurationSec, 0.0F, 1.0F);
         castingLaw = true;
         String lawName = ctrl.activeLawLabel.isEmpty()
            ? Component.translatable(lawTitleKey(ctrl.activeLaw)).getString()
            : ctrl.activeLawLabel;
         Component sub = Component.translatable("item.annihilationbladeex.infinity_stellaris.tooltip.readout.cast." + ctrl.activeLaw.keySlug);
         targetKey = "CAST:" + ctrl.activeLaw.name() + ":" + ctrl.castSequence;
         targetComp = Component.translatable(
            "item.annihilationbladeex.infinity_stellaris.tooltip.readout.casting",
            lawName,
            sub
         );
         targetAccentRgb = ctrl.activeLaw.accentRgb;
      } else if (ctrl.hoveredKind != null) {
         // 优先级 2：当前光标悬停在锁定面板的具体词条或黑洞观测舱上
         switch (ctrl.hoveredKind) {
            case POD -> {
               boolean artNow = !liveBhAllowed || preferArt;
               Component modeComp = Component.translatable(
                  artNow
                     ? "item.annihilationbladeex.infinity_stellaris.tooltip.readout.pod_mode.art"
                     : "item.annihilationbladeex.infinity_stellaris.tooltip.readout.pod_mode.live"
               );
               targetKey = "POD:" + (artNow ? "ART" : "LIVE");
               targetComp = Component.translatable(
                  "item.annihilationbladeex.infinity_stellaris.tooltip.readout.pod",
                  modeComp,
                  zoomStr
               );
               targetAccentRgb = StellarisTooltipShowcaseController.RGB_ASTRO_GOLD;
            }
            case LAW -> {
               targetKey = "LAW:" + ctrl.hoveredId;
               targetComp = ctrl.hoveredNoteKey != null
                  ? Component.translatable(ctrl.hoveredNoteKey)
                  : Component.translatable("item.annihilationbladeex.infinity_stellaris.tooltip.readout.law_external", ctrl.hoveredLabel);
               targetAccentRgb = ctrl.hoveredAccentRgb;
            }
            case ENCHANT -> {
               targetKey = "ENCHANT:" + ctrl.hoveredId;
               targetComp = ctrl.hoveredNoteKey != null
                  ? Component.translatable(ctrl.hoveredNoteKey)
                  : Component.translatable("item.annihilationbladeex.infinity_stellaris.tooltip.readout.enchant_external", ctrl.hoveredLabel);
               targetAccentRgb = ctrl.hoveredNoteKey != null ? ctrl.hoveredAccentRgb : StellarisTooltipShowcaseController.RGB_ICE_AZURE;
            }
            case AUTHORITY, STAT -> {
               if (ctrl.hoveredNoteKey != null) {
                  targetKey = "NOTE:" + ctrl.hoveredId;
                  targetComp = Component.translatable(ctrl.hoveredNoteKey);
                  targetAccentRgb = ctrl.hoveredAccentRgb;
               } else {
                  targetKey = "DEFAULT";
                  targetComp = Component.translatable("item.annihilationbladeex.infinity_stellaris.tooltip.readout.default", zoomStr);
                  targetAccentRgb = StellarisTooltipShowcaseController.RGB_CYAN;
               }
            }
            default -> {
               targetKey = "DEFAULT";
               targetComp = Component.translatable("item.annihilationbladeex.infinity_stellaris.tooltip.readout.default", zoomStr);
               targetAccentRgb = StellarisTooltipShowcaseController.RGB_CYAN;
            }
         }
      } else {
         // 优先级 3：锁定态默认观测状态
         targetKey = "DEFAULT";
         targetComp = Component.translatable(
            "item.annihilationbladeex.infinity_stellaris.tooltip.readout.default",
            zoomStr
         );
         targetAccentRgb = StellarisTooltipShowcaseController.RGB_CYAN;
      }

      String targetPlain = ChatFormatting.stripFormatting(targetComp.getString());
      if (targetPlain == null) {
         targetPlain = "";
      }

      float dt = ctrl.pendingReadoutDt;
      ctrl.pendingReadoutDt = 0.0F;

      if (ctrl.activeReadoutKey.isEmpty()) {
         ctrl.activeReadoutKey = targetKey;
         ctrl.displayedReadoutText = targetPlain;
         ctrl.visualAccentRgb = targetAccentRgb;
         ctrl.readoutTextAlpha = 1.0F;
         ctrl.readoutFadingOut = false;
         ctrl.readoutMarqueeAgeSec = 0.0F;
      } else {
         if (!Objects.equals(targetKey, ctrl.activeReadoutKey)) {
            ctrl.readoutFadingOut = true;
            ctrl.readoutFadeDir = "DEFAULT".equals(targetKey) ? -1.0F : 1.0F;
         } else {
            if (ctrl.readoutFadingOut) {
               ctrl.readoutFadingOut = false;
            }
            ctrl.displayedReadoutText = targetPlain;
         }

         if (dt > 0.0F) {
            float colorBlend = 1.0F - (float)Math.exp(-dt * StellarisTooltipShowcaseController.READOUT_COLOR_LERP_RATE);
            ctrl.visualAccentRgb = lerpRgb(ctrl.visualAccentRgb, targetAccentRgb, colorBlend);

            if (ctrl.readoutFadingOut) {
               ctrl.readoutTextAlpha = Math.max(0.0F, ctrl.readoutTextAlpha - dt / StellarisTooltipShowcaseController.READOUT_FADE_OUT_SEC);
               if (ctrl.readoutTextAlpha <= 0.001F) {
                  ctrl.activeReadoutKey = targetKey;
                  ctrl.displayedReadoutText = targetPlain;
                  ctrl.readoutTextAlpha = 0.0F;
                  ctrl.readoutFadingOut = false;
                  ctrl.readoutMarqueeAgeSec = 0.0F;
               }
            } else if (ctrl.readoutTextAlpha < 1.0F) {
               ctrl.readoutTextAlpha = Math.min(1.0F, ctrl.readoutTextAlpha + dt / StellarisTooltipShowcaseController.READOUT_FADE_IN_SEC);
            }

            if (!ctrl.readoutFadingOut && ctrl.readoutTextAlpha > 0.25F) {
               ctrl.readoutMarqueeAgeSec += dt;
            }
         }
      }

      float a = Mth.clamp(ctrl.readoutTextAlpha, 0.0F, 1.0F);
      float easedAlpha = a * a * (3.0F - 2.0F * a);
      float textSlidePx = ctrl.readoutFadingOut
         ? -1.5F * (1.0F - easedAlpha) * ctrl.readoutFadeDir
         : 1.8F * (1.0F - easedAlpha) * ctrl.readoutFadeDir;
      float shimmerProgress = ctrl.shimmerAgeSec >= 0.0F
         ? Mth.clamp(ctrl.shimmerAgeSec / StellarisTooltipShowcaseController.SHIMMER_DURATION_SEC, 0.0F, 1.0F)
         : -1.0F;

      return new StellarisTooltipShowcaseController.ReadoutInfo(
         ctrl.displayedReadoutText,
         ctrl.visualAccentRgb,
         progress01,
         castingLaw,
         easedAlpha,
         textSlidePx,
         shimmerProgress,
         ctrl.shimmerAccentRgb,
         ctrl.readoutMarqueeAgeSec
      );
   }

   private static int lerpRgb(int from, int to, float blend) {
      float t = Mth.clamp(blend, 0.0F, 1.0F);
      int r = Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
      int g = Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
      int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
      return r << 16 | g << 8 | b;
   }

   /** 为 5 大原生宇宙法则返回对应的四语言短注键（外部 SE/SA 返回 {@code null} 以触发自动兜底模板）。 */
   @Nullable
   static String noteKeyForLaw(@Nullable ResourceLocation id) {
      if (id == null) {
         return null;
      }
      return switch (id.getPath()) {
         case "curvature_rupture" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.law.curvature_rupture";
         case "cosmic_string_cut" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.law.cosmic_string_cut";
         case "entropy_dissolution" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.law.entropy_dissolution";
         case "gamma_thunderburst" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.law.gamma_thunderburst";
         case "vacuum_decay_collapse" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.law.vacuum_decay_collapse";
         default -> null;
      };
   }

   /** 为无尽星空 15 条原生附魔返回对应的四语言诗意回路短注键（外部附魔返回 {@code null} 自动兜底）。 */
   @Nullable
   static String noteKeyForEnchantment(@Nullable String registryId) {
      if (registryId == null) {
         return null;
      }
      return switch (registryId) {
         case "minecraft:sharpness" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.sharpness";
         case "minecraft:smite" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.smite";
         case "minecraft:bane_of_arthropods" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.bane_of_arthropods";
         case "minecraft:knockback" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.knockback";
         case "minecraft:looting" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.looting";
         case "minecraft:sweeping" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.sweeping";
         case "minecraft:power" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.power";
         case "minecraft:punch" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.punch";
         case "minecraft:infinity" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.infinity";
         case "minecraft:quick_charge" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.quick_charge";
         case "minecraft:multishot" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.multishot";
         case "minecraft:piercing" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.piercing";
         case "minecraft:unbreaking" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.unbreaking";
         case "minecraft:mending" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.mending";
         case "minecraft:thorns" -> "item.annihilationbladeex.infinity_stellaris.tooltip.note.enchant.thorns";
         default -> null;
      };
   }

   static String lawTitleKey(StellarisTooltipShowcaseController.LawType law) {
      return switch (law) {
         case CURVATURE_RUPTURE -> "se.annihilationbladeex.curvature_rupture";
         case COSMIC_STRING_CUT -> "se.annihilationbladeex.cosmic_string_cut";
         case ENTROPY_DISSOLUTION -> "se.annihilationbladeex.entropy_dissolution";
         case GAMMA_THUNDERBURST -> "se.annihilationbladeex.gamma_thunderburst";
         case VACUUM_DECAY_COLLAPSE -> "slash_art.annihilationbladeex.vacuum_decay_collapse";
         default -> "item.annihilationbladeex.infinity_stellaris";
      };
   }

   static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
