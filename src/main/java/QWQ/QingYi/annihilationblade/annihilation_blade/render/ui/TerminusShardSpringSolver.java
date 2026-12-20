package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 交互式黑洞碎镜 Tooltip · 碎镜真 3D 实体压按二阶弹簧、表面法线刷新与 E 键奇点全吸推进器（0-GC 包内辅助）。
 * <p>
 * 由 {@link TerminusShardField} 持有并委派：
 * <ul>
 *   <li>在每帧刚体物理与临时错位完成后，统一求解全部碎镜的 3D 压按弹簧、法线与透视投影命中多边形；</li>
 *   <li>推进 E 键奇点全吸闭幕演出中 280+ 片碎镜的螺旋意大利面化坠落与 10 点流星光丝。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusShardSpringSolver {
   private final float[] projScratch = new float[2];

   /** 在最终真实物理位置上统一求解 3D 实体压按二阶弹簧、法线与 3D 透视投影命中多边形。 */
   void solvePostPhysicsSpringsAndNormals(
      TerminusShardField f,
      float centerX,
      float centerY,
      float mouseGuiX,
      float mouseGuiY,
      float timeSec,
      float dt,
      boolean interactiveReady
   ) {
      for (int i = 0; i < f.activeCount; i++) {
         TerminusShardField.Shard s = f.shards[i];
         if (!s.active) {
            continue;
         }
         this.updateShard3DSpring(f, s, centerX, centerY, mouseGuiX, mouseGuiY, timeSec, dt, interactiveReady, f.hoveredCoreFlags[i], f.localUFlags[i]);

         float burstRotDelta = f.burstRotFlags[i];
         float meteorGlow = Math.max(f.meteorGlowFlags[i], s.meteorIntensity);
         float angGl = (float)Math.atan2(-(s.curY - centerY), s.curX - centerX);
         s.polarAngle = angGl;

         float wobbleX = Mth.sin(timeSec * (1.2F + s.kaleidoSeed * 1.4F) + s.floatPhase + burstRotDelta * 0.85F)
            * (s.kind == TerminusShardField.ShardKind.MICRO ? 0.38F : (0.06F + meteorGlow * 0.30F));
         float wobbleY = Mth.cos(timeSec * (1.0F + s.kaleidoSeed * 1.1F) + s.floatPhase * 1.3F - burstRotDelta * 0.75F)
            * (s.kind == TerminusShardField.ShardKind.MICRO ? 0.38F : (0.06F + meteorGlow * 0.30F));
         float cosTY = Mth.cos(s.tiltY);
         float sinTY = Mth.sin(s.tiltY);
         float cosTX = Mth.cos(s.tiltX);
         float sinTX = Mth.sin(s.tiltX);
         float fnx = sinTY + wobbleX + s.cursorTiltX + Mth.cos(angGl) * (s.pulseKick * 0.35F);
         float fny = cosTY * sinTX + wobbleY + s.cursorTiltY - Mth.sin(angGl) * (s.pulseKick * 0.35F);
         float fnz = Math.max(0.25F, cosTY * cosTX);
         float invN = 1.0F / Mth.sqrt(fnx * fnx + fny * fny + fnz * fnz);
         s.nx = fnx * invN;
         s.ny = fny * invN;
         s.nz = fnz * invN;

         if (s.kind != TerminusShardField.ShardKind.MICRO) {
            s.refreshProjectedPolygon(this.projScratch);
         }
         // 碰撞/吞噬瞬间叠加最高棱边闪耀能量
         if (s.impactFlash > 0.01F || s.tidalIntensity > 0.01F) {
            s.highlightEnergy = Mth.clamp(Math.max(s.highlightEnergy, s.impactFlash + s.tidalIntensity * 0.85F), 0.0F, 1.0F);
         }
      }
   }

   /**
    * 更新单片碎镜的真 3D 实体压按二阶阻尼弹簧（tiltX 俯仰、tiltY 偏航、liftZ 悬浮高度）：
    * <ul>
    *   <li><b>常态三维纵深</b>：围绕黑洞中心自然呈轻微碗状引力内倾 + 失重呼吸波，每片水晶始终露出微妙的 3D 厚度切面；</li>
    *   <li><b>实体压按倾斜</b>：光标移入碎镜任意角落时，按压侧自然下沉、对侧翘起并浮升脱离背层（黄金阻尼比 ζ≈0.70 沉稳回弹）。</li>
    * </ul>
    */
   private void updateShard3DSpring(
      TerminusShardField f,
      TerminusShardField.Shard s,
      float centerX,
      float centerY,
      float mouseGuiX,
      float mouseGuiY,
      float timeSec,
      float dt,
      boolean interactiveReady,
      boolean isHoveredCore,
      float localU
   ) {
      if (s.kind == TerminusShardField.ShardKind.MICRO) {
         // 微镜星屑直接受光标引力拨动与自转驱动 3D 翻面闪烁
         float mTargetY = Mth.clamp(s.cursorTiltX * 0.65F + Mth.sin(timeSec * 1.4F + s.floatPhase) * 0.24F, -0.75F, 0.75F);
         float mTargetX = Mth.clamp(s.cursorTiltY * 0.65F + Mth.cos(timeSec * 1.2F + s.floatPhase * 1.3F) * 0.24F, -0.75F, 0.75F);
         float mk = 1.0F - (float)Math.exp(-dt * 9.0);
         s.tiltY = Mth.lerp(mk, s.tiltY, mTargetY);
         s.tiltX = Mth.lerp(mk, s.tiltX, mTargetX);
         s.liftZ = s.defaultFront ? 3.0F : -2.5F;
         return;
      }

      // 1. 常态黑洞引力碗状微倾（离奇点越远，越朝视界方向微微内倾，形成环绕球面纵深感）+ 慢速失重起伏
      float normR = Math.max(f.lastRadius, 96.0F);
      float relBhX = Mth.clamp((s.curX - centerX) / (normR * 1.35F), -1.2F, 1.2F);
      float relBhY = Mth.clamp((s.curY - centerY) / (normR * 1.25F), -1.2F, 1.2F);
      float bowlTiltY = -relBhX * 0.088F; // 右侧碎镜左沉右翘，呈环抱黑洞弧面感
      float bowlTiltX =  relBhY * 0.082F; // 下侧碎镜上沉下翘，同样面向中心奇点
      float idleWaveY = Mth.sin(timeSec * 0.72F + s.floatPhase) * 0.042F;
      float idleWaveX = Mth.cos(timeSec * 0.86F + s.floatPhase * 1.29F) * 0.038F;

      float targetTiltY = bowlTiltY + idleWaveY;
      float targetTiltX = bowlTiltX + idleWaveX;
      float targetLiftZ = (s.defaultFront ? 2.8F : -2.2F) + Mth.sin(timeSec * 0.95F + s.floatPhase) * 1.4F;

      // 2. 光标实体压按倾斜（鼠标压哪一侧，哪一侧下沉、对侧翘起，同时整片水晶轻盈浮升）
      if (interactiveReady && localU > 0.75F && s.swallowPhase == TerminusShardField.SwallowPhase.NORMAL) {
         float dx = mouseGuiX - s.curX;
         float dy = mouseGuiY - s.curY;
         float cosR = Mth.cos(-s.curRotRad);
         float sinR = Mth.sin(-s.curRotRad);
         float invS = 1.0F / Math.max(s.curScale, 0.35F);
         float lx = (dx * cosR - dy * sinR) * invS;
         float ly = (dx * sinR + dy * cosR) * invS;

         float hw = Math.max(s.boxW * 0.50F + 6.0F, 16.0F);
         float hh = Math.max(s.boxH * 0.54F + 4.0F, 11.0F);
         float outX = Math.max(0.0F, Math.abs(lx) - hw);
         float outY = Math.max(0.0F, Math.abs(ly) - hh);
         float edgeDist = Mth.sqrt(outX * outX + outY * outY);

         float pressWeight = 0.0F;
         if (s.dragged) {
            pressWeight = 1.0F;
         } else if (isHoveredCore || edgeDist <= 2.0F) {
            pressWeight = 1.0F;
         } else if (edgeDist < 24.0F) {
            pressWeight = (1.0F - TerminusShardField.smoothstep(2.0F, 24.0F, edgeDist)) * 0.55F;
         }

         if (pressWeight > 0.005F) {
            float u = Mth.clamp(lx / hw, -1.0F, 1.0F);
            float v = Mth.clamp(ly / hh, -1.0F, 1.0F);
            // 实体压按感：u>0(压右侧)->tiltY>0(右沉左翘)；v>0(压下侧)->tiltX<0(下沉上翘)
            float maxY = s.kind == TerminusShardField.ShardKind.CORE ? 0.31F : 0.36F;
            float maxX = s.kind == TerminusShardField.ShardKind.CORE ? 0.28F : 0.33F;
            float pressY = u * maxY;
            float pressX = -v * maxX;
            targetTiltY = Mth.lerp(pressWeight, targetTiltY, pressY + idleWaveY * 0.35F);
            targetTiltX = Mth.lerp(pressWeight, targetTiltX, pressX + idleWaveX * 0.35F);
            float liftBoost = s.dragged ? 21.0F : (s.kind == TerminusShardField.ShardKind.LORE ? 13.5F : 11.5F);
            targetLiftZ = Mth.lerp(pressWeight, targetLiftZ, liftBoost);
         }
      }

      // 3. 临界偏欠阻尼二阶弹簧积分（ζ ≈ 0.70，赋予厚水晶沉稳压按与细腻弹性回摆）
      float stiff = s.dragged ? 190.0F : 152.0F;
      float damp = s.dragged ? 20.0F : 17.4F;
      float subDt = Math.min(dt, 0.033F);

      float accX = (targetTiltX - s.tiltX) * stiff - s.tiltVelX * damp;
      s.tiltVelX = Mth.clamp(s.tiltVelX + accX * subDt, -6.5F, 6.5F);
      s.tiltX = Mth.clamp(s.tiltX + s.tiltVelX * subDt, -0.44F, 0.44F);

      float accY = (targetTiltY - s.tiltY) * stiff - s.tiltVelY * damp;
      s.tiltVelY = Mth.clamp(s.tiltVelY + accY * subDt, -6.5F, 6.5F);
      s.tiltY = Mth.clamp(s.tiltY + s.tiltVelY * subDt, -0.44F, 0.44F);

      float accZ = (targetLiftZ - s.liftZ) * 145.0F - s.liftZVel * 18.5F;
      s.liftZVel = Mth.clamp(s.liftZVel + accZ * subDt, -180.0F, 180.0F);
      s.liftZ = Mth.clamp(s.liftZ + s.liftZVel * subDt, -14.0F, 34.0F);
   }

   /**
    * E 键奇点全吸闭幕推进（absorbPhase ∈ [0, 1]，对应 0.00 -> 0.74s）：
    * 全部已出生碎镜错峰高速螺旋坠向黑洞中心、沿向心轴意大利面化拉长并拖曳 10 点炽亮流星尾；
    * 0.74s 之后全部没入黑暗，交由白点、细刃与落句接棒。
    */
   void stepAllShardsSingularityAbsorb(TerminusShardField f, float absorbPhaseIn, float centerX, float centerY, float dt) {
      f.physics.stepParticlesOnly(dt, centerX, centerY, f.lastRadius);
      float absorbPhase = Mth.clamp(absorbPhaseIn, 0.0F, 1.0F);

      for (int i = 0; i < f.activeCount; i++) {
         TerminusShardField.Shard s = f.shards[i];
         if (!s.active) {
            continue;
         }
         if (absorbPhase >= 0.999F || s.absorbStartAlpha <= 0.001F) {
            s.curX = centerX;
            s.curY = centerY;
            s.shardAlpha = 0.0F;
            s.textAlpha = 0.0F;
            s.trailCount = 0;
            s.meteorIntensity = 0.0F;
            continue;
         }
         float span = Math.max(0.45F, 1.0F - s.absorbDelay);
         float u = Mth.clamp((absorbPhase - s.absorbDelay) / span, 0.0F, 1.0F);
         float easeIn = u * u * u;
         float swirlTotal = s.kind == TerminusShardField.ShardKind.MICRO ? 5.2F : (s.kind == TerminusShardField.ShardKind.LORE ? 4.1F : 3.4F);
         float swirlSign = (s.kaleidoSeed > 0.5F) ? 1.0F : -1.0F;
         float curR = s.absorbStartR * (1.0F - easeIn);
         float curAng = s.absorbStartAng + swirlSign * (u * u * swirlTotal);

         s.curX = centerX + Mth.cos(curAng) * curR;
         s.curY = centerY + Mth.sin(curAng) * curR;
         s.polarAngle = (float)Math.atan2(-(s.curY - centerY), s.curX - centerX);

         // 意大利面化沿向心方向极速拉伸并螺旋狂翻
         s.stretchDirAng = curAng + (float)Math.PI;
         s.curStretchX = 1.0F + u * (s.kind == TerminusShardField.ShardKind.MICRO ? 2.8F : 2.15F);
         s.curStretchY = Math.max(0.15F, 1.0F - u * 0.85F);
         s.curRotRad = s.absorbStartRot + swirlSign * u * u * (s.kind == TerminusShardField.ShardKind.MICRO ? 8.5F : 4.6F);
         s.curScale = Mth.lerp(easeIn, s.absorbStartScale, 0.08F);
         s.tiltX = Mth.sin(curAng) * (0.42F * u);
         s.tiltY = -Mth.cos(curAng) * (0.42F * u);
         s.liftZ = -10.0F * easeIn;

         float cosTY = Mth.cos(s.tiltY);
         float sinTY = Mth.sin(s.tiltY);
         float cosTX = Mth.cos(s.tiltX);
         float sinTX = Mth.sin(s.tiltX);
         s.nx = sinTY;
         s.ny = cosTY * sinTX;
         s.nz = Math.max(0.25F, cosTY * cosTX);

         float alphaFade = 1.0F - TerminusShardField.smoothstep(0.76F, 1.0F, u);
         s.shardAlpha = alphaFade * s.absorbStartAlpha;
         // 文字在吸入前段干脆隐去，避免高速螺旋拉伸糊字
         s.textAlpha = s.absorbStartTextAlpha * alphaFade * (1.0F - TerminusShardField.smoothstep(0.04F, 0.34F, u));
         s.highlightEnergy = Mth.clamp(0.45F + u * 0.85F, 0.0F, 1.0F);
         s.effectiveFront = true;

         // 10 点弯曲螺旋流星光丝，呈现万象归墟奔涌吸入黑洞的电影级星河洪流！
         float tailEnv = TerminusShardField.smoothstep(0.02F, 0.14F, u) * (1.0F - TerminusShardField.smoothstep(0.84F, 1.0F, u));
         if (tailEnv > 0.02F) {
            s.meteorIntensity = tailEnv * (s.kind == TerminusShardField.ShardKind.MICRO ? 0.82F : 0.96F);
            s.trailCount = TerminusShardField.TRAIL_SAMPLES;
            float trailWin = s.kind == TerminusShardField.ShardKind.MICRO ? 0.28F : 0.24F;
            for (int k = 0; k < TerminusShardField.TRAIL_SAMPLES; k++) {
               float frac = (float)k / (TerminusShardField.TRAIL_SAMPLES - 1);
               float pu = Math.max(0.0F, u - frac * trailWin);
               float pe = pu * pu * pu;
               float pr = s.absorbStartR * (1.0F - pe);
               float pa = s.absorbStartAng + swirlSign * (pu * pu * swirlTotal);
               s.trailX[k] = centerX + Mth.cos(pa) * pr;
               s.trailY[k] = centerY + Mth.sin(pa) * pr;
            }
         } else {
            s.trailCount = 0;
            s.meteorIntensity = 0.0F;
         }
      }
   }
}
