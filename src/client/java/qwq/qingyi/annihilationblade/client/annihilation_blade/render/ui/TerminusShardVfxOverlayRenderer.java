package qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import net.minecraft.util.Mth;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;

/**
 * 交互式黑洞碎镜 Tooltip · 碎镜 2D 叠加微光批处理渲染器（26.1.2 {@link TerminusGuiColorPass} 版）。
 */
final class TerminusShardVfxOverlayRenderer {
    private TerminusShardVfxOverlayRenderer() {
    }

    static void renderShardMeteorTrails(
            EngineGuiBridge.GuiPassContext ctx,
            TerminusShardField field,
            float masterAlpha,
            boolean bpVisual,
            boolean frontLayer,
            float poseTx,
            float poseTy
    ) {
        if (ctx == null || masterAlpha <= 0.01F) {
            return;
        }
        int total = field.activeCount();
        boolean anyTrail = false;
        for (int i = 0; i < total; i++) {
            TerminusShardField.Shard s = field.shardAt(i);
            if (s.active && s.effectiveFront == frontLayer && s.trailCount >= 2 && s.meteorIntensity > 0.025F && s.shardAlpha > 0.02F) {
                anyTrail = true;
                break;
            }
        }
        if (!anyTrail) {
            return;
        }

        BufferBuilder bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        int triCount = 0;

        for (int i = 0; i < total; i++) {
            TerminusShardField.Shard s = field.shardAt(i);
            if (!s.active || s.effectiveFront != frontLayer || s.trailCount < 2 || s.meteorIntensity <= 0.025F || s.shardAlpha <= 0.02F) {
                continue;
            }
            float inten = s.meteorIntensity * masterAlpha * Math.min(1.0F, s.shardAlpha * 1.25F);
            if (inten <= 0.015F) {
                continue;
            }

            float r;
            float g;
            float b;
            if (bpVisual) {
                r = 0.94F; g = 0.97F; b = 1.00F;
            } else if (s.tintCode < 0.34F) {
                float u = s.tintCode / 0.34F;
                r = Mth.lerp(u, 0.20F, 0.48F);
                g = Mth.lerp(u, 0.92F, 0.36F);
                b = 1.00F;
            } else if (s.tintCode < 0.68F) {
                float u = (s.tintCode - 0.34F) / 0.34F;
                r = Mth.lerp(u, 0.48F, 0.94F);
                g = Mth.lerp(u, 0.36F, 0.28F);
                b = Mth.lerp(u, 1.00F, 0.86F);
            } else if (s.tintCode >= 0.76F && s.tintCode <= 0.88F) {
                r = 0.98F; g = 0.84F; b = 0.52F;
            } else {
                r = 0.90F; g = 0.96F; b = 1.00F;
            }

            float headHaloW = s.kind == TerminusShardField.ShardKind.CORE ? 4.4F
                    : (s.kind == TerminusShardField.ShardKind.LORE ? 3.2F : (1.6F + s.kaleidoSeed * 2.2F));
            float headCoreW = headHaloW * 0.34F;
            int n = s.trailCount;

            for (int k = 0; k < n - 1; k++) {
                float x0 = s.trailX[k];
                float y0 = s.trailY[k];
                float x1 = s.trailX[k + 1];
                float y1 = s.trailY[k + 1];
                float dx = x1 - x0;
                float dy = y1 - y0;
                float segLen = Mth.sqrt(dx * dx + dy * dy);
                if (segLen < 0.25F) {
                    continue;
                }
                float nx = -dy / segLen;
                float ny = dx / segLen;

                float f0 = 1.0F - (float) k / (n - 1);
                float f1 = 1.0F - (float) (k + 1) / (n - 1);
                float a0 = f0 * f0 * inten;
                float a1 = f1 * f1 * inten;

                emitTaperedQuad(bb, x0, y0, x1, y1, nx, ny, headHaloW * f0, headHaloW * f1, r, g, b, a0 * 0.42F, a1 * 0.42F);
                float cr = Mth.lerp(0.68F, r, 1.0F);
                float cg = Mth.lerp(0.68F, g, 1.0F);
                float cb = Mth.lerp(0.68F, b, 1.0F);
                emitTaperedQuad(bb, x0, y0, x1, y1, nx, ny, headCoreW * f0, headCoreW * f1, cr, cg, cb, a0 * 0.92F, a1 * 0.85F);
                triCount += 4;
            }

            if (inten > 0.22F) {
                float hx = s.trailX[0];
                float hy = s.trailY[0];
                float tx = hx - s.trailX[1];
                float ty = hy - s.trailY[1];
                float tLen = Mth.sqrt(tx * tx + ty * ty);
                float dirX = tLen > 0.01F ? (tx / tLen) : 1.0F;
                float dirY = tLen > 0.01F ? (ty / tLen) : 0.0F;
                float perpX = -dirY;
                float perpY = dirX;
                float rayLong = headHaloW * (1.9F + inten * 1.6F);
                float rayShort = rayLong * 0.52F;
                float coreW = Math.max(0.75F, headHaloW * 0.32F);
                float sa = inten * 0.90F;
                emitTaperedQuad(bb, hx, hy, hx + dirX * rayLong * 0.55F, hy + dirY * rayLong * 0.55F, perpX, perpY, coreW, 0.0F, 0.98F, 0.99F, 1.0F, sa, 0.0F);
                emitTaperedQuad(bb, hx, hy, hx - dirX * rayLong, hy - dirY * rayLong, perpX, perpY, coreW, 0.0F, r, g, b, sa * 0.85F, 0.0F);
                emitTaperedQuad(bb, hx, hy, hx + perpX * rayShort, hy + perpY * rayShort, -dirX, -dirY, coreW * 0.65F, 0.0F, 0.96F, 0.99F, 1.0F, sa * 0.72F, 0.0F);
                emitTaperedQuad(bb, hx, hy, hx - perpX * rayShort, hy - perpY * rayShort, -dirX, -dirY, coreW * 0.65F, 0.0F, 0.96F, 0.99F, 1.0F, sa * 0.72F, 0.0F);
                triCount += 8;
            }
        }

        MeshData rendered = bb.build();
        if (rendered != null) {
            if (triCount > 0) {
                TerminusGuiColorPass.drawMesh(ctx, rendered, poseTx, poseTy, true);
            } else {
                rendered.close();
            }
        }
    }

    static void renderCurvedCausalArcs(
            EngineGuiBridge.GuiPassContext ctx,
            TerminusShardField field,
            TerminusShardField.Shard sourceSe,
            float masterAlpha,
            boolean bpVisual,
            float timeSec,
            float poseTx,
            float poseTy
    ) {
        if (ctx == null || sourceSe == null || !sourceSe.active || masterAlpha <= 0.02F) {
            return;
        }
        int coreN = field.coreCount();
        boolean anyLink = false;
        for (int i = 0; i < coreN; i++) {
            TerminusShardField.Shard target = field.shardAt(i);
            if (target != sourceSe && target.active && target.role == TerminusShardField.CoreRole.SE && target.linkedHighlight) {
                anyLink = true;
                break;
            }
        }
        if (!anyLink) {
            return;
        }

        BufferBuilder bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        float bhCx = field.centerX();
        float bhCy = field.centerY();
        float bhR = field.clusterRadius();
        final int segs = 22;

        float cr = bpVisual ? 0.96F : 0.24F;
        float cg = bpVisual ? 0.98F : 0.92F;
        float cb = bpVisual ? 1.00F : 1.00F;
        float mr = bpVisual ? 0.96F : 0.94F;
        float mg = bpVisual ? 0.98F : 0.28F;
        float mb = bpVisual ? 1.00F : 0.84F;

        int drawnLinks = 0;
        int maxLinks = bpVisual ? 2 : 6;
        for (int i = 0; i < coreN && drawnLinks < maxLinks; i++) {
            TerminusShardField.Shard dst = field.shardAt(i);
            if (dst == sourceSe || !dst.active || dst.role != TerminusShardField.CoreRole.SE || !dst.linkedHighlight) {
                continue;
            }
            drawnLinks++;
            float x0 = sourceSe.curX;
            float y0 = sourceSe.curY;
            float x2 = dst.curX;
            float y2 = dst.curY;
            float midX = (x0 + x2) * 0.5F;
            float midY = (y0 + y2) * 0.5F;
            float outX = midX - bhCx;
            float outY = midY - bhCy;
            float outLen = Mth.sqrt(outX * outX + outY * outY);
            float bendDist = Math.max(bhR * 0.42F, 42.0F);
            float x1;
            float y1;
            if (outLen > 2.0F) {
                x1 = midX + (outX / outLen) * bendDist;
                y1 = midY + (outY / outLen) * bendDist;
            } else {
                x1 = midX;
                y1 = midY + bendDist;
            }

            float prevX = x0;
            float prevY = y0;
            for (int s = 1; s <= segs; s++) {
                float t = (float) s / segs;
                float omt = 1.0F - t;
                float px = omt * omt * x0 + 2.0F * omt * t * x1 + t * t * x2;
                float py = omt * omt * y0 + 2.0F * omt * t * y1 + t * t * y2;
                float dx = px - prevX;
                float dy = py - prevY;
                float len = Math.max(0.001F, Mth.sqrt(dx * dx + dy * dy));
                float nx = -dy / len;
                float ny = dx / len;

                float env = Mth.sin(t * (float) Math.PI);
                float pulse = 0.55F + 0.45F * (float) Math.exp(-Math.pow(((t - (timeSec * 0.85F % 1.0F)) + 1.5F) % 1.0F - 0.5F, 2.0) * 32.0);
                float r = Mth.lerp(t, cr, mr);
                float g = Mth.lerp(t, cg, mg);
                float b = Mth.lerp(t, cb, mb);

                float haloW = 2.8F * (0.45F + 0.55F * env);
                float haloA = 0.32F * env * pulse * masterAlpha;
                emitArcQuad(bb, prevX, prevY, px, py, nx * haloW, ny * haloW, r, g, b, haloA);
                float coreW = 0.85F * (0.55F + 0.45F * env);
                float coreA = 0.88F * env * pulse * masterAlpha;
                emitArcQuad(bb, prevX, prevY, px, py, nx * coreW, ny * coreW,
                        Mth.lerp(0.65F, r, 1.0F), Mth.lerp(0.65F, g, 1.0F), Mth.lerp(0.65F, b, 1.0F), coreA);

                prevX = px;
                prevY = py;
            }
        }

        MeshData rendered = bb.build();
        if (rendered != null) {
            TerminusGuiColorPass.drawMesh(ctx, rendered, poseTx, poseTy, true);
        }
    }

    static void renderPoemSequenceArcs(
            EngineGuiBridge.GuiPassContext ctx,
            TerminusShardField field,
            float masterAlpha,
            boolean bpVisual,
            float timeSec,
            float poseTx,
            float poseTy
    ) {
        if (ctx == null) {
            return;
        }
        float presence = field.activePoemPresence();
        int count = field.activePoemLineCount();
        if (presence <= 0.03F || count < 2 || masterAlpha <= 0.02F) {
            return;
        }

        BufferBuilder bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        int triCount = 0;

        float cr = bpVisual ? 0.95F : 0.34F;
        float cg = bpVisual ? 0.98F : 0.90F;
        float cb = 1.00F;
        float lr = bpVisual ? 0.95F : 0.78F;
        float lg = bpVisual ? 0.98F : 0.64F;
        float lb = 1.00F;

        final int segs = 14;
        float flowHead = (timeSec * 0.62F) % 1.0F;

        for (int i = 0; i < count - 1; i++) {
            TerminusShardField.Shard a = field.activePoemLineShard(i);
            TerminusShardField.Shard b = field.activePoemLineShard(i + 1);
            if (a == null || b == null || !a.active || !b.active) {
                continue;
            }
            float segAlpha = Math.min(a.poemArcWeight, b.poemArcWeight) * presence * masterAlpha;
            if (segAlpha <= 0.02F) {
                continue;
            }
            float dirX = b.curX - a.curX;
            float dirY = b.curY - a.curY;
            float dist = Mth.sqrt(dirX * dirX + dirY * dirY);
            if (dist < 14.0F) {
                continue;
            }
            float ux = dirX / dist;
            float uy = dirY / dist;
            float trimA = Math.min(dist * 0.35F, a.boxW * 0.44F);
            float trimB = Math.min(dist * 0.35F, b.boxW * 0.44F);
            float x0 = a.curX + ux * trimA;
            float y0 = a.curY + uy * trimA;
            float x2 = b.curX - ux * trimB;
            float y2 = b.curY - uy * trimB;
            float midX = (x0 + x2) * 0.5F;
            float midY = (y0 + y2) * 0.5F;
            float outY = (midY <= field.centerY()) ? -5.0F : 5.0F;
            float x1 = midX;
            float y1 = midY + outY;

            float prevX = x0;
            float prevY = y0;
            for (int s = 1; s <= segs; s++) {
                float t = (float) s / segs;
                float omt = 1.0F - t;
                float px = omt * omt * x0 + 2.0F * omt * t * x1 + t * t * x2;
                float py = omt * omt * y0 + 2.0F * omt * t * y1 + t * t * y2;
                float dx = px - prevX;
                float dy = py - prevY;
                float len = Math.max(0.01F, Mth.sqrt(dx * dx + dy * dy));
                float nx = -dy / len;
                float ny = dx / len;

                float globalT = ((float) i + t) / (count - 1);
                float bead = (float) Math.exp(-Math.pow(((globalT - flowHead) + 1.5F) % 1.0F - 0.5F, 2.0) * 42.0);
                float env = Mth.sin(t * (float) Math.PI);
                float rr = Mth.lerp(globalT, cr, lr);
                float gg = Mth.lerp(globalT, cg, lg);
                float bbCol = Mth.lerp(globalT, cb, lb);

                float haloA = (0.18F + 0.30F * bead) * env * segAlpha;
                float coreA = (0.48F + 0.46F * bead) * env * segAlpha;
                emitArcQuad(bb, prevX, prevY, px, py, nx * 1.85F, ny * 1.85F, rr, gg, bbCol, haloA);
                emitArcQuad(bb, prevX, prevY, px, py, nx * 0.55F, ny * 0.55F, 0.96F, 0.99F, 1.0F, coreA);
                triCount += 4;
                prevX = px;
                prevY = py;
            }
        }

        TerminusShardField.Shard first = field.activePoemLineShard(0);
        if (first != null && first.active && first.poemArcWeight > 0.25F) {
            float sx = first.curX - first.boxW * 0.54F - 5.5F;
            float sy = first.curY;
            float sa = first.poemArcWeight * presence * masterAlpha * 0.80F;
            float rLong = 4.2F;
            float rShort = 2.6F;
            emitTaperedQuad(bb, sx, sy, sx + rLong, sy, 0.0F, 1.0F, 0.72F, 0.0F, 0.96F, 0.99F, 1.0F, sa, 0.0F);
            emitTaperedQuad(bb, sx, sy, sx - rLong, sy, 0.0F, 1.0F, 0.72F, 0.0F, cr, cg, cb, sa * 0.85F, 0.0F);
            emitTaperedQuad(bb, sx, sy, sx, sy + rShort, 1.0F, 0.0F, 0.62F, 0.0F, 0.96F, 0.99F, 1.0F, sa * 0.8F, 0.0F);
            emitTaperedQuad(bb, sx, sy, sx, sy - rShort, 1.0F, 0.0F, 0.62F, 0.0F, 0.96F, 0.99F, 1.0F, sa * 0.8F, 0.0F);
            triCount += 8;
        }

        MeshData rendered = bb.build();
        if (rendered != null) {
            if (triCount > 0) {
                TerminusGuiColorPass.drawMesh(ctx, rendered, poseTx, poseTy, true);
            } else {
                rendered.close();
            }
        }
    }

    static void renderPhysicsVfx(
            EngineGuiBridge.GuiPassContext ctx,
            TerminusShardField field,
            float masterAlpha,
            boolean bpVisual,
            float timeSec,
            float singularityDismissProgress,
            float poseTx,
            float poseTy
    ) {
        if (ctx == null || (masterAlpha <= 0.01F && singularityDismissProgress <= 0.01F)) {
            return;
        }
        TerminusShardPhysics phys = field.physics();
        TerminusShardPhysics.SparkParticle[] sparks = phys.sparks();
        TerminusShardPhysics.ImpactRing[] rings = phys.impactRings();
        TerminusShardField.Shard dragging = phys.draggingShard();

        boolean anyVfx = (dragging != null);
        if (!anyVfx) {
            for (int i = 0; i < sparks.length; i++) {
                if (sparks[i].active) { anyVfx = true; break; }
            }
        }
        if (!anyVfx) {
            for (int i = 0; i < rings.length; i++) {
                if (rings[i].active) { anyVfx = true; break; }
            }
        }
        int loreEnd = field.coreCount() + field.loreCount();
        if (!anyVfx) {
            for (int i = 0; i < loreEnd; i++) {
                TerminusShardField.Shard s = field.shardAt(i);
                if (s.active && s.swallowPhase == TerminusShardField.SwallowPhase.TIDAL_PULL && s.tidalIntensity > 0.04F) {
                    anyVfx = true;
                    break;
                }
            }
        }
        if (!anyVfx) {
            return;
        }

        BufferBuilder bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        int triCount = 0;

        for (int i = 0; i < sparks.length; i++) {
            TerminusShardPhysics.SparkParticle p = sparks[i];
            if (!p.active) {
                continue;
            }
            float u = Mth.clamp(p.age / Math.max(0.01F, p.maxAge), 0.0F, 1.0F);
            float life = (1.0F - u) * (1.0F - u);
            float a = life * masterAlpha * 0.95F;
            if (a <= 0.01F) {
                continue;
            }
            float spd = Mth.sqrt(p.vx * p.vx + p.vy * p.vy);
            float dirX = spd > 1.0F ? (p.vx / spd) : 1.0F;
            float dirY = spd > 1.0F ? (p.vy / spd) : 0.0F;
            float perpX = -dirY;
            float perpY = dirX;
            float tailLen = Math.min(26.0F, p.size * 2.2F + spd * 0.036F) * (0.45F + 0.55F * life);
            float headLen = p.size * 1.15F;
            float halfW = Math.max(0.55F, p.size * 0.42F * (0.4F + 0.6F * life));

            float r, g, b;
            if (bpVisual) {
                r = 0.96F; g = 0.98F; b = 1.00F;
            } else if (p.tintCode > 0.85F) {
                r = 0.96F; g = 0.99F; b = 1.00F;
            } else if (p.tintCode < 0.34F) {
                r = 0.24F; g = 0.92F; b = 1.00F;
            } else {
                r = 0.84F; g = 0.34F; b = 0.98F;
            }

            emitTaperedQuad(bb, p.x, p.y, p.x + dirX * headLen, p.y + dirY * headLen, perpX, perpY, halfW, 0.0F, 0.98F, 0.99F, 1.0F, a, 0.0F);
            emitTaperedQuad(bb, p.x, p.y, p.x - dirX * tailLen, p.y - dirY * tailLen, perpX, perpY, halfW, 0.0F, r, g, b, a * 0.88F, 0.0F);
            triCount += 4;
        }

        final int ringSegs = 28;
        for (int i = 0; i < rings.length; i++) {
            TerminusShardPhysics.ImpactRing ring = rings[i];
            if (!ring.active) {
                continue;
            }
            float u = Mth.clamp(ring.age / Math.max(0.01F, ring.maxAge), 0.0F, 1.0F);
            float ease = 1.0F - (1.0F - u) * (1.0F - u);
            float rad = Mth.lerp(ease, ring.startR, ring.endR);
            float a = (1.0F - u) * (1.0F - u) * ring.intensity * masterAlpha * 0.68F;
            if (a <= 0.01F || rad <= 1.0F) {
                continue;
            }
            float r = bpVisual ? 0.96F : (ring.tintCode >= 0.76F && ring.tintCode <= 0.88F ? 0.98F : (ring.tintCode < 0.34F ? 0.22F : 0.78F));
            float g = bpVisual ? 0.99F : (ring.tintCode >= 0.76F && ring.tintCode <= 0.88F ? 0.84F : (ring.tintCode < 0.34F ? 0.92F : 0.36F));
            float b = bpVisual ? 1.00F : (ring.tintCode >= 0.76F && ring.tintCode <= 0.88F ? 0.52F : 1.00F);
            float halfW = Math.max(0.55F, 1.35F * (1.0F - u * 0.55F));

            float prevX = ring.x + rad;
            float prevY = ring.y;
            for (int s = 1; s <= ringSegs; s++) {
                float ang = ((float) s / ringSegs) * Mth.TWO_PI;
                float nxP = ring.x + Mth.cos(ang) * rad;
                float nyP = ring.y + Mth.sin(ang) * rad;
                float dx = nxP - prevX;
                float dy = nyP - prevY;
                float len = Math.max(0.01F, Mth.sqrt(dx * dx + dy * dy));
                float ox = -dy / len * halfW;
                float oy = dx / len * halfW;
                emitArcQuad(bb, prevX, prevY, nxP, nyP, ox, oy, r, g, b, a);
                prevX = nxP;
                prevY = nyP;
                triCount += 2;
            }
        }

        if (dragging != null && dragging.active && dragging.dragged) {
            float ax = dragging.curX + phys.dragGrabOffX() * 0.55F;
            float ay = dragging.curY + phys.dragGrabOffY() * 0.55F;
            float bx = phys.dragCursorX();
            float by = phys.dragCursorY();
            float dx = bx - ax;
            float dy = by - ay;
            float dist = Mth.sqrt(dx * dx + dy * dy);
            if (dist > 2.5F) {
                float nx = -dy / dist;
                float ny = dx / dist;
                float r = bpVisual ? 0.96F : 0.28F;
                float g = bpVisual ? 0.99F : 0.92F;
                float b = 1.00F;
                float alpha = Mth.clamp(dist / 24.0F, 0.25F, 0.85F) * masterAlpha;
                emitTaperedQuad(bb, ax, ay, bx, by, nx, ny, 1.8F, 0.9F, r, g, b, alpha * 0.38F, alpha * 0.20F);
                emitTaperedQuad(bb, ax, ay, bx, by, nx, ny, 0.65F, 0.35F, 0.96F, 0.99F, 1.0F, alpha * 0.90F, alpha * 0.55F);
                triCount += 4;
            }
        }

        float bhCx = field.centerX();
        float bhCy = field.centerY();
        float horR = field.clusterRadius() * TerminusShardPhysics.HORIZON_RADIUS_MUL;
        for (int i = 0; i < loreEnd; i++) {
            TerminusShardField.Shard s = field.shardAt(i);
            if (!s.active || s.swallowPhase != TerminusShardField.SwallowPhase.TIDAL_PULL || s.tidalIntensity <= 0.05F) {
                continue;
            }
            float ti = s.tidalIntensity;
            float dx = s.curX - bhCx;
            float dy = s.curY - bhCy;
            float d = Math.max(8.0F, Mth.sqrt(dx * dx + dy * dy));
            float dirX = dx / d;
            float dirY = dy / d;
            float tangX = -dirY;
            float tangY = dirX;
            float arcR = bpVisual ? 0.96F : (dirX >= 0.0F ? 0.22F : 0.90F);
            float arcG = bpVisual ? 0.99F : (dirX >= 0.0F ? 0.92F : 0.34F);
            float arcB = 1.00F;

            for (int strand = 0; strand < 2; strand++) {
                float sign = strand == 0 ? 1.0F : -1.0F;
                float x0 = s.curX + tangX * (sign * Math.min(s.boxW * 0.25F, 16.0F));
                float y0 = s.curY + tangY * (sign * Math.min(s.boxH * 0.25F, 12.0F));
                float x2 = bhCx + dirX * (horR * 0.86F) + tangX * (sign * horR * 0.22F);
                float y2 = bhCy + dirY * (horR * 0.86F) + tangY * (sign * horR * 0.22F);
                float wave = Mth.sin(timeSec * 22.0F + i * 3.1F + strand * 2.4F) * (12.0F * ti);
                float x1 = (x0 + x2) * 0.5F + tangX * (sign * 14.0F * ti + wave);
                float y1 = (y0 + y2) * 0.5F + tangY * (sign * 14.0F * ti + wave);

                float prevX = x0;
                float prevY = y0;
                final int arcSegs = 10;
                for (int k = 1; k <= arcSegs; k++) {
                    float t = (float) k / arcSegs;
                    float omt = 1.0F - t;
                    float px = omt * omt * x0 + 2.0F * omt * t * x1 + t * t * x2;
                    float py = omt * omt * y0 + 2.0F * omt * t * y1 + t * t * y2;
                    float sdx = px - prevX;
                    float sdy = py - prevY;
                    float slen = Math.max(0.01F, Mth.sqrt(sdx * sdx + sdy * sdy));
                    float onx = -sdy / slen;
                    float ony = sdx / slen;
                    float env = Mth.sin(t * (float) Math.PI);
                    float a = env * ti * masterAlpha * 0.85F;
                    emitArcQuad(bb, prevX, prevY, px, py, onx * (2.2F * env), ony * (2.2F * env), arcR, arcG, arcB, a * 0.42F);
                    emitArcQuad(bb, prevX, prevY, px, py, onx * (0.75F * env), ony * (0.75F * env), 0.98F, 0.99F, 1.0F, a);
                    prevX = px;
                    prevY = py;
                    triCount += 4;
                }
            }
        }

        MeshData rendered = bb.build();
        if (rendered != null) {
            if (triCount > 0) {
                TerminusGuiColorPass.drawMesh(ctx, rendered, poseTx, poseTy, true);
            } else {
                rendered.close();
            }
        }
    }

    private static void emitTaperedQuad(
            BufferBuilder bb,
            float x0, float y0, float x1, float y1,
            float nx, float ny, float w0, float w1,
            float r, float g, float b, float a0, float a1
    ) {
        float ox0 = nx * w0;
        float oy0 = ny * w0;
        float ox1 = nx * w1;
        float oy1 = ny * w1;
        bb.addVertex(x0 - ox0, y0 - oy0, 0.0F).setColor(r, g, b, a0);
        bb.addVertex(x0 + ox0, y0 + oy0, 0.0F).setColor(r, g, b, a0);
        bb.addVertex(x1 + ox1, y1 + oy1, 0.0F).setColor(r, g, b, a1);
        bb.addVertex(x0 - ox0, y0 - oy0, 0.0F).setColor(r, g, b, a0);
        bb.addVertex(x1 + ox1, y1 + oy1, 0.0F).setColor(r, g, b, a1);
        bb.addVertex(x1 - ox1, y1 - oy1, 0.0F).setColor(r, g, b, a1);
    }

    private static void emitArcQuad(
            BufferBuilder bb,
            float x0, float y0, float x1, float y1,
            float ox, float oy,
            float r, float g, float b, float a
    ) {
        bb.addVertex(x0 - ox, y0 - oy, 0.0F).setColor(r, g, b, a);
        bb.addVertex(x0 + ox, y0 + oy, 0.0F).setColor(r, g, b, a);
        bb.addVertex(x1 + ox, y1 + oy, 0.0F).setColor(r, g, b, a);
        bb.addVertex(x0 - ox, y0 - oy, 0.0F).setColor(r, g, b, a);
        bb.addVertex(x1 + ox, y1 + oy, 0.0F).setColor(r, g, b, a);
        bb.addVertex(x1 - ox, y1 - oy, 0.0F).setColor(r, g, b, a);
    }
}
