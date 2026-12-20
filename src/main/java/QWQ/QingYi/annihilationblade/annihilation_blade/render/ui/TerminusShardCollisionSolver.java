package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 交互式黑洞碎镜 Tooltip · 碎镜 0-GC 凸多边形 SAT 刚体碰撞、破冰尾波、屏幕软墙与 360° 外环穿越求解器（包内辅助）。
 * <p>
 * 由 {@link TerminusShardPhysics} 持有并委派，集中承载刚体几何碰撞与空间边界接触计算，保持主物理状态机精简清晰。
 */
@OnlyIn(Dist.CLIENT)
final class TerminusShardCollisionSolver {
   private final float[] satAx = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] satAy = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] satBx = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] satBy = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] satResult = new float[5]; // [0]=pen, [1]=nx, [2]=ny, [3]=cx, [4]=cy

   /** 凸多边形分离轴定理（SAT）刚体碰撞检测与冲量/角动量交换（2 轮迭代防堆叠穿模）。 */
   void solveShardCollisions(
      TerminusShardPhysics physics,
      TerminusShardField field,
      int loreEnd,
      float cx,
      float cy,
      float timeSec,
      TerminusTooltipFeedbackSink sink
   ) {
      for (int iter = 0; iter < 2; iter++) {
         for (int i = 0; i < loreEnd; i++) {
            TerminusShardField.Shard a = field.shardAt(i);
            if (!isCollidable(a)) {
               continue;
            }
            for (int j = i + 1; j < loreEnd; j++) {
               TerminusShardField.Shard b = field.shardAt(j);
               if (!isCollidable(b)) {
                  continue;
               }
               // 至少有一方处于自由运动/拖拽态才进行刚体碰撞（静态星轨碎镜不互相自触发）
               if (!a.freeMode && !b.freeMode) {
                  continue;
               }
               // LORE 与未觉醒的静止 CORE 不强行撞醒核心布局，除非 LORE 速度极快或正被拖拽
               if (a.kind == TerminusShardField.ShardKind.CORE && !a.freeMode && b.kind == TerminusShardField.ShardKind.LORE && !b.dragged) {
                  float bSp2 = b.velX * b.velX + b.velY * b.velY;
                  if (bSp2 < 140.0F * 140.0F) {
                     continue;
                  }
               }
               if (b.kind == TerminusShardField.ShardKind.CORE && !b.freeMode && a.kind == TerminusShardField.ShardKind.LORE && !a.dragged) {
                  float aSp2 = a.velX * a.velX + a.velY * a.velY;
                  if (aSp2 < 140.0F * 140.0F) {
                     continue;
                  }
               }

               // 宽相外接圆快速剔除
               float dx = b.curX - a.curX;
               float dy = b.curY - a.curY;
               float rSum = (a.boundRadius * a.curScale + b.boundRadius * b.curScale) * 0.94F;
               if (dx * dx + dy * dy > rSum * rSum) {
                  continue;
               }

               if (!this.testConvexSAT(a, b)) {
                  continue;
               }

               float pen = this.satResult[0];
               float nx = this.satResult[1];
               float ny = this.satResult[2];
               float contactX = this.satResult[3];
               float contactY = this.satResult[4];

               // 唤醒被撞到的星轨碎镜进入自由太空悬浮刚体！
               if (!a.freeMode) {
                  wakeIntoFreeMode(a, cx, cy);
               }
               if (!b.freeMode) {
                  wakeIntoFreeMode(b, cx, cy);
               }

               // 被玩家抓在手里的碎片作为“高惯性推土机”，不被轻松撞偏
               float invMA = a.dragged ? (a.invMass * 0.06F) : a.invMass;
               float invMB = b.dragged ? (b.invMass * 0.06F) : b.invMass;
               float invIA = a.dragged ? (a.invInertia * 0.12F) : a.invInertia;
               float invIB = b.dragged ? (b.invInertia * 0.12F) : b.invInertia;
               float invSum = Math.max(1.0E-5F, invMA + invMB);

               // 位置分离修正（带微小柔和余量防止颤抖）
               float corr = Math.max(0.0F, pen - 0.35F) * 0.82F;
               float sepX = nx * corr / invSum;
               float sepY = ny * corr / invSum;
               if (!a.dragged) {
                  a.freeOffX -= sepX * invMA;
                  a.freeOffY -= sepY * invMA;
                  a.curX -= sepX * invMA;
                  a.curY -= sepY * invMA;
               }
               if (!b.dragged) {
                  b.freeOffX += sepX * invMB;
                  b.freeOffY += sepY * invMB;
                  b.curX += sepX * invMB;
                  b.curY += sepY * invMB;
               }

               // 仅在第 0 轮执行动量交换与火星迸发，防止双轮叠加过强冲量
               if (iter == 0) {
                  float rAx = contactX - a.curX;
                  float rAy = contactY - a.curY;
                  float rBx = contactX - b.curX;
                  float rBy = contactY - b.curY;

                  float vAx = a.velX - a.angVel * rAy;
                  float vAy = a.velY + a.angVel * rAx;
                  float vBx = b.velX - b.angVel * rBy;
                  float vBy = b.velY + b.angVel * rBx;

                  float rvX = vBx - vAx;
                  float rvY = vBy - vAy;
                  float velAlongN = rvX * nx + rvY * ny;
                  if (velAlongN < 0.0F) {
                     float rACrossN = rAx * ny - rAy * nx;
                     float rBCrossN = rBx * ny - rBy * nx;
                     float denom = invMA + invMB + (rACrossN * rACrossN) * invIA + (rBCrossN * rBCrossN) * invIB;
                     float jImp = -(1.0F + TerminusShardPhysics.COLLISION_RESTITUTION) * velAlongN / Math.max(1.0E-5F, denom);
                     float impX = jImp * nx;
                     float impY = jImp * ny;

                     if (!a.dragged) {
                        a.velX = Mth.clamp(a.velX - impX * invMA, -TerminusShardPhysics.MAX_LINEAR_SPEED, TerminusShardPhysics.MAX_LINEAR_SPEED);
                        a.velY = Mth.clamp(a.velY - impY * invMA, -TerminusShardPhysics.MAX_LINEAR_SPEED, TerminusShardPhysics.MAX_LINEAR_SPEED);
                        a.angVel = Mth.clamp(a.angVel - (rAx * impY - rAy * impX) * invIA, -TerminusShardPhysics.MAX_ANGULAR_SPEED, TerminusShardPhysics.MAX_ANGULAR_SPEED);
                     }
                     if (!b.dragged) {
                        b.velX = Mth.clamp(b.velX + impX * invMB, -TerminusShardPhysics.MAX_LINEAR_SPEED, TerminusShardPhysics.MAX_LINEAR_SPEED);
                        b.velY = Mth.clamp(b.velY + impY * invMB, -TerminusShardPhysics.MAX_LINEAR_SPEED, TerminusShardPhysics.MAX_LINEAR_SPEED);
                        b.angVel = Mth.clamp(b.angVel + (rBx * impY - rBy * impX) * invIB, -TerminusShardPhysics.MAX_ANGULAR_SPEED, TerminusShardPhysics.MAX_ANGULAR_SPEED);
                     }

                     // 碰撞冲击注入 3D 实体倾斜弹簧 + 棱边闪耀 + 冰青星白玻璃火星！
                     float hitStrength = Mth.clamp(Math.abs(velAlongN) / 360.0F, 0.0F, 1.0F);
                     if (hitStrength > 0.06F) {
                        float tiltKick = hitStrength * 3.8F;
                        a.tiltVelY = Mth.clamp(a.tiltVelY - nx * tiltKick, -6.5F, 6.5F);
                        a.tiltVelX = Mth.clamp(a.tiltVelX + ny * tiltKick, -6.5F, 6.5F);
                        b.tiltVelY = Mth.clamp(b.tiltVelY + nx * tiltKick, -6.5F, 6.5F);
                        b.tiltVelX = Mth.clamp(b.tiltVelX - ny * tiltKick, -6.5F, 6.5F);

                        boolean hushedFinalVerse = (a.isFinalVerse() && (a.dragged || a.swallowPhase == TerminusShardField.SwallowPhase.TIDAL_PULL))
                           || (b.isFinalVerse() && (b.dragged || b.swallowPhase == TerminusShardField.SwallowPhase.TIDAL_PULL));
                        if (hushedFinalVerse) {
                           // 送入视界途中的终章诗句碎镜收掉刺眼强闪与密集火星，保持沉静仪式感
                           a.impactFlash = Math.max(a.impactFlash, 0.14F + hitStrength * 0.16F);
                           b.impactFlash = Math.max(b.impactFlash, 0.14F + hitStrength * 0.16F);
                           physics.spawnImpactRing(contactX, contactY, 3.0F, 12.0F + hitStrength * 10.0F, TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED, 0.24F, 0.26F);
                        } else {
                           a.impactFlash = Math.max(a.impactFlash, 0.35F + hitStrength * 0.65F);
                           b.impactFlash = Math.max(b.impactFlash, 0.35F + hitStrength * 0.65F);

                           int sparkN = 4 + Math.round(hitStrength * 10.0F);
                           float mixTint = (a.tintCode + b.tintCode) * 0.5F;
                           physics.spawnCollisionSparks(contactX, contactY, nx, ny, hitStrength, mixTint, sparkN, a.effectiveFront || b.effectiveFront);
                           physics.spawnImpactRing(contactX, contactY, 3.0F, 16.0F + hitStrength * 26.0F, mixTint, 0.45F + hitStrength * 0.55F, 0.28F + hitStrength * 0.14F);
                           TerminusCausalHistory.INSTANCE.noteCollision(timeSec, a.slotIndex, b.slotIndex);
                           sink.onShardCollided(a, b, contactX, contactY, hitStrength);
                        }
                     }
                  }
               }
            }
         }
      }
   }

   /** 精确凸多边形分离轴测试（SAT，带 0.90 紧致碰撞系数防止空气墙）。 */
   private boolean testConvexSAT(TerminusShardField.Shard a, TerminusShardField.Shard b) {
      int nA = Math.min(a.vertexCount, TerminusShardField.MAX_POLY_VERTS);
      int nB = Math.min(b.vertexCount, TerminusShardField.MAX_POLY_VERTS);
      if (nA < 3 || nB < 3
         || !Float.isFinite(a.curX) || !Float.isFinite(a.curY)
         || !Float.isFinite(b.curX) || !Float.isFinite(b.curY)) {
         return false;
      }

      float scaleA = a.curScale * 0.90F;
      float cosA = Mth.cos(a.curRotRad);
      float sinA = Mth.sin(a.curRotRad);
      for (int i = 0; i < nA; i++) {
         float lx = a.polyX[i] * scaleA;
         float ly = a.polyY[i] * scaleA;
         this.satAx[i] = a.curX + (lx * cosA - ly * sinA);
         this.satAy[i] = a.curY + (lx * sinA + ly * cosA);
      }

      float scaleB = b.curScale * 0.90F;
      float cosB = Mth.cos(b.curRotRad);
      float sinB = Mth.sin(b.curRotRad);
      for (int i = 0; i < nB; i++) {
         float lx = b.polyX[i] * scaleB;
         float ly = b.polyY[i] * scaleB;
         this.satBx[i] = b.curX + (lx * cosB - ly * sinB);
         this.satBy[i] = b.curY + (lx * sinB + ly * cosB);
      }

      float minOverlap = Float.MAX_VALUE;
      float bestNx = 1.0F;
      float bestNy = 0.0F;

      // 遍历 A 和 B 的全部边法线作为分离轴
      for (int shape = 0; shape < 2; shape++) {
         float[] vx = (shape == 0) ? this.satAx : this.satBx;
         float[] vy = (shape == 0) ? this.satAy : this.satBy;
         int count = (shape == 0) ? nA : nB;
         for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            float ex = vx[j] - vx[i];
            float ey = vy[j] - vy[i];
            float len = Mth.sqrt(ex * ex + ey * ey);
            if (len < 1.0E-4F) {
               continue;
            }
            float ax = -ey / len;
            float ay = ex / len;

            float minA = Float.MAX_VALUE, maxA = -Float.MAX_VALUE;
            for (int k = 0; k < nA; k++) {
               float p = this.satAx[k] * ax + this.satAy[k] * ay;
               if (p < minA) minA = p;
               if (p > maxA) maxA = p;
            }
            float minB = Float.MAX_VALUE, maxB = -Float.MAX_VALUE;
            for (int k = 0; k < nB; k++) {
               float p = this.satBx[k] * ax + this.satBy[k] * ay;
               if (p < minB) minB = p;
               if (p > maxB) maxB = p;
            }

            float overlap = Math.min(maxA, maxB) - Math.max(minA, minB);
            if (overlap <= 0.0F) {
               return false;
            }
            if (overlap < minOverlap) {
               minOverlap = overlap;
               bestNx = ax;
               bestNy = ay;
            }
         }
      }

      if (minOverlap == Float.MAX_VALUE || !Float.isFinite(minOverlap)) {
         return false;
      }

      // 确保法线指向由 A -> B
      float dCx = b.curX - a.curX;
      float dCy = b.curY - a.curY;
      if (dCx * bestNx + dCy * bestNy < 0.0F) {
         bestNx = -bestNx;
         bestNy = -bestNy;
      }

      // 估算接触点：取 A 沿 +bestN 最深入顶点与 B 沿 -bestN 最深入顶点的中点
      float bestAProj = -Float.MAX_VALUE;
      float suppAx = a.curX, suppAy = a.curY;
      for (int i = 0; i < nA; i++) {
         float p = this.satAx[i] * bestNx + this.satAy[i] * bestNy;
         if (p > bestAProj) {
            bestAProj = p;
            suppAx = this.satAx[i];
            suppAy = this.satAy[i];
         }
      }
      float bestBProj = Float.MAX_VALUE;
      float suppBx = b.curX, suppBy = b.curY;
      for (int i = 0; i < nB; i++) {
         float p = this.satBx[i] * bestNx + this.satBy[i] * bestNy;
         if (p < bestBProj) {
            bestBProj = p;
            suppBx = this.satBx[i];
            suppBy = this.satBy[i];
         }
      }

      this.satResult[0] = minOverlap;
      this.satResult[1] = bestNx;
      this.satResult[2] = bestNy;
      this.satResult[3] = (suppAx + suppBx) * 0.5F;
      this.satResult[4] = (suppAy + suppBy) * 0.5F;
      return true;
   }

   /** 高速/被拖拽碎镜穿过外围 260 片微镜群时产生的“破冰船尾波”冲散效应。 */
   void applyMicroWakePush(TerminusShardField field, int loreEnd, float dt) {
      int total = field.activeCount();
      if (total <= loreEnd) {
         return;
      }
      for (int i = 0; i < loreEnd; i++) {
         TerminusShardField.Shard big = field.shardAt(i);
         if (!big.active || !big.freeMode || big.swallowPhase == TerminusShardField.SwallowPhase.SWALLOWED) {
            continue;
         }
         float sp2 = big.velX * big.velX + big.velY * big.velY;
         if (!big.dragged && sp2 < 900.0F) {
            continue;
         }
         float wakeR = big.boundRadius * big.curScale + 42.0F;
         float wakeR2 = wakeR * wakeR;
         float speedNorm = Mth.clamp(Mth.sqrt(sp2) / 360.0F, 0.25F, 1.4F);

         for (int m = loreEnd; m < total; m++) {
            TerminusShardField.Shard micro = field.shardAt(m);
            if (!micro.active) {
               continue;
            }
            float dx = micro.curX - big.curX;
            float dy = micro.curY - big.curY;
            float d2 = dx * dx + dy * dy;
            if (d2 > 1.0F && d2 < wakeR2) {
               float d = Mth.sqrt(d2);
               float fall = 1.0F - d / wakeR;
               float fall2 = fall * fall;
               float invD = 1.0F / d;
               float pushMag = (26.0F * speedNorm) * fall2;
               float kPush = Math.min(1.0F, dt * 16.0F);
               float prevPx = micro.cursorPushX;
               float prevPy = micro.cursorPushY;
               micro.cursorPushX = Mth.clamp(micro.cursorPushX + (dx * invD * pushMag + big.velX * 0.025F * fall) * kPush, -46.0F, 46.0F);
               micro.cursorPushY = Mth.clamp(micro.cursorPushY + (dy * invD * pushMag + big.velY * 0.025F * fall) * kPush, -46.0F, 46.0F);
               micro.curX += (micro.cursorPushX - prevPx);
               micro.curY += (micro.cursorPushY - prevPy);
               micro.cursorTiltX = Mth.clamp(micro.cursorTiltX + dx * invD * fall * 0.9F, -1.2F, 1.2F);
               micro.cursorTiltY = Mth.clamp(micro.cursorTiltY - dy * invD * fall * 0.9F, -1.2F, 1.2F);
               micro.pulseKick = Math.max(micro.pulseKick, fall * 0.85F * speedNorm);
            }
         }
      }
   }

   /** 屏幕四边弹性软墙反弹（防止碎片甩出屏幕找不回来）。 */
   void resolveScreenWallBounce(TerminusShardPhysics physics, TerminusShardField.Shard s, float cx, float cy, float sw, float sh) {
      float padX = s.boxW * 0.50F + TerminusShardPhysics.SCREEN_WALL_MARGIN;
      float padY = s.boxH * 0.52F + TerminusShardPhysics.SCREEN_WALL_MARGIN;
      float minX = Math.min(padX, sw * 0.5F);
      float maxX = Math.max(sw - padX, sw * 0.5F);
      float minY = Math.min(padY, sh * 0.5F);
      float maxY = Math.max(sh - padY, sh * 0.5F);
      float wx = cx + s.freeOffX;
      float wy = cy + s.freeOffY;
      boolean hit = false;
      float nx = 0.0F, ny = 0.0F;
      float hitSpeed = 0.0F;

      if (wx < minX) {
         wx = minX;
         if (s.velX < 0.0F) {
            hitSpeed = Math.abs(s.velX);
            s.velX = -s.velX * 0.55F;
            nx = 1.0F; hit = true;
         }
      } else if (wx > maxX) {
         wx = maxX;
         if (s.velX > 0.0F) {
            hitSpeed = Math.abs(s.velX);
            s.velX = -s.velX * 0.55F;
            nx = -1.0F; hit = true;
         }
      }
      if (wy < minY) {
         wy = minY;
         if (s.velY < 0.0F) {
            hitSpeed = Math.max(hitSpeed, Math.abs(s.velY));
            s.velY = -s.velY * 0.55F;
            ny = 1.0F; hit = true;
         }
      } else if (wy > maxY) {
         wy = maxY;
         if (s.velY > 0.0F) {
            hitSpeed = Math.max(hitSpeed, Math.abs(s.velY));
            s.velY = -s.velY * 0.55F;
            ny = -1.0F; hit = true;
         }
      }
      s.freeOffX = wx - cx;
      s.freeOffY = wy - cy;
      if (hit && hitSpeed > 85.0F) {
         float str = Mth.clamp(hitSpeed / 420.0F, 0.15F, 0.85F);
         s.impactFlash = Math.max(s.impactFlash, str * 0.65F);
         physics.spawnCollisionSparks(wx - nx * (s.boxW * 0.45F), wy - ny * (s.boxH * 0.45F), nx, ny, str, s.tintCode, 5, true);
      }
   }

   /** 监测自由态/拖拽碎镜穿越 360° 星渊外环瞬间，激起局部电弧火星。 */
   void trackOuterRingCrossing(
      TerminusShardPhysics physics,
      TerminusShardField field,
      TerminusShardField.Shard s,
      TerminusStickyTooltipController.FrameInteraction inter,
      float speedNow,
      TerminusTooltipFeedbackSink sink
   ) {
      if (inter.ringAlphaScale() < 0.35F) {
         return;
      }
      float panelHw = field.clusterRadius() * 1.09F;
      float panelHh = field.clusterRadius() * 0.94F;
      float panelDiag = Mth.sqrt(panelHw * panelHw + panelHh * panelHh);
      float relX = s.curX - field.centerX();
      float relYGl = -(s.curY - field.centerY());
      float roll = 0.55F + Mth.sin(inter.orbitYawRad()) * 0.14F;
      float cosR = Mth.cos(roll);
      float sinR = Mth.sin(roll);
      float qx = cosR * relX - sinR * relYGl;
      float qy = sinR * relX + cosR * relYGl;
      float rx = panelDiag * 1.44F;
      float ry = panelHh * (0.60F + 0.14F * Math.abs(Mth.sin(inter.orbitPitchRad())));
      float er = Mth.sqrt((qx / Math.max(rx, 1.0F)) * (qx / Math.max(rx, 1.0F)) + (qy / Math.max(ry, 1.0F)) * (qy / Math.max(ry, 1.0F)));
      boolean insideNow = er < 1.0F;
      if (!s.ringSideInit) {
         s.ringSideInit = true;
         s.wasInsideRing = insideNow;
         return;
      }
      if (insideNow != s.wasInsideRing) {
         s.wasInsideRing = insideNow;
         if ((s.freeMode || s.dragged) && (s.dragged || speedNow > 120.0F) && s.ringSparkCooldown <= 0.0F) {
            s.ringSparkCooldown = 0.24F;
            float ringAng = (float)Math.atan2(qy / Math.max(ry, 1.0F), qx / Math.max(rx, 1.0F));
            s.impactFlash = Math.max(s.impactFlash, 0.72F);
            physics.spawnCollisionSparks(s.curX, s.curY, Mth.cos(ringAng), -Mth.sin(ringAng), 0.75F, 0.08F, 7, true);
            physics.spawnImpactRing(s.curX, s.curY, 4.0F, 22.0F, 0.08F, 0.62F, 0.26F);
            sink.onShardCrossedRing(s, ringAng, speedNow);
         }
      }
   }

   private static boolean isCollidable(TerminusShardField.Shard s) {
      return s.active && s.shardAlpha > 0.12F && s.curScale > 0.35F
         && !s.reassembling
         && s.swallowPhase != TerminusShardField.SwallowPhase.SWALLOWED
         && s.swallowPhase != TerminusShardField.SwallowPhase.EJECTING;
   }

   private static void wakeIntoFreeMode(TerminusShardField.Shard s, float cx, float cy) {
      s.freeMode = true;
      s.freeOffX = s.curX - cx;
      s.freeOffY = s.curY - cy;
      s.freeRotRad = s.curRotRad;
      s.velX = 0.0F;
      s.velY = 0.0F;
      s.angVel = 0.0F;
   }
}
