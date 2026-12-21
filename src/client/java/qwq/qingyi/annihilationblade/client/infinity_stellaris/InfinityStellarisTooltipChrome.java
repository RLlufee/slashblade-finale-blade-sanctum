package qwq.qingyi.annihilationblade.client.infinity_stellaris;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.StellarisStickyTooltipController;
import qwq.qingyi.annihilationblade.client.render.GuiRenderHelper;

/**
 * 无尽星空 Tooltip 经典星图底板、外域浑天仪、旋转轨道框与几何星符渲染辅助
 * （MC 26.1.2 100% 原生 {@link GuiGraphicsExtractor} + {@link GuiRenderHelper} 适配版，零 Tesselator/BufferUploader）。
 */
final class InfinityStellarisTooltipChrome {
    private InfinityStellarisTooltipChrome() {
    }

    /** 经典星海古仪风格（完整保留双手绘原画、72 刻度浑天仪、巡游星符与右上蓄力锁环）。 */
    static void renderClassicAstralFrame(
            GuiGraphicsExtractor graphics,
            int x,
            int y,
            int width,
            int height,
            int screenWidth,
            int screenHeight,
            int outerPadX,
            int outerPadY,
            float time,
            float driftY,
            StellarisStickyTooltipController.FrameInteraction interaction
    ) {
        int driftInt = Math.round(driftY);
        int backdropPad = Math.min(12, Math.min(outerPadX, outerPadY));
        int outerX = x - outerPadX;
        int outerY = y - outerPadY;
        int outerWidth = width + outerPadX * 2;
        int outerHeight = height + outerPadY * 2;
        int backdropX = Math.max(0, outerX - backdropPad);
        int backdropY = Math.max(0, outerY - backdropPad);
        int backdropRight = Math.min(screenWidth, outerX + outerWidth + backdropPad);
        int backdropBottom = Math.min(screenHeight, outerY + outerHeight + backdropPad);
        int backdropWidth = Math.max(1, backdropRight - backdropX);
        int backdropHeight = Math.max(1, backdropBottom - backdropY);

        // 1. 外延深空黑洞衬底 + 四边柔边暗角
        graphics.enableScissor(
                backdropX,
                Mth.clamp(backdropY + driftInt, 0, screenHeight),
                backdropRight,
                Mth.clamp(backdropBottom + driftInt, 0, screenHeight)
        );
        blitCover(
                graphics, InfinityStellarisTooltipRenderer.BLACK_HOLE_BACKGROUND, backdropX, backdropY, backdropWidth, backdropHeight,
                InfinityStellarisTooltipRenderer.BLACK_HOLE_TEXTURE_WIDTH, InfinityStellarisTooltipRenderer.BLACK_HOLE_TEXTURE_HEIGHT, -10.0F, time * 0.24F, 0.86F
        );
        graphics.nextStratum();
        graphics.fillGradient(backdropX, backdropY, backdropRight, backdropBottom, scaleArgb(0x3E02040D), scaleArgb(0x7A02040D));
        int feather = Math.min(18, Math.min(backdropWidth, backdropHeight) / 4);
        if (feather > 2) {
            graphics.fillGradient(backdropX, backdropY, backdropRight, backdropY + feather, scaleArgb(0xC402040D), 0x0002040D);
            graphics.fillGradient(backdropX, backdropBottom - feather, backdropRight, backdropBottom, 0x0002040D, scaleArgb(0xCC02040D));
            int edgeDark = scaleArgb(0xC202040D);
            int edgeClear = 0x0002040D;
            drawQuad(graphics, backdropX, backdropY, backdropX + feather, backdropY, backdropX + feather, backdropBottom, backdropX, backdropBottom, edgeDark, edgeClear, edgeClear, edgeDark);
            drawQuad(graphics, backdropRight - feather, backdropY, backdropRight, backdropY, backdropRight, backdropBottom, backdropRight - feather, backdropBottom, edgeClear, edgeDark, edgeDark, edgeClear);
        }
        graphics.disableScissor();

        // 2. 外层浑天仪 72 刻度星盘 + 轨道细框 + 巡游星符
        graphics.nextStratum();
        graphics.enableScissor(0, 0, screenWidth, screenHeight);
        drawOuterArmillary(graphics, x + width * 0.5F, y + height * 0.5F, outerWidth, outerHeight, time);
        if (outerPadX >= 8 && outerPadY >= 8) {
            renderOrbitBorder(graphics, outerX, outerY, outerWidth, outerHeight, time);
            drawOrbitingSigils(graphics, outerX, outerY, outerWidth, outerHeight, time);
        }
        graphics.disableScissor();

        // 3. 观测终端主体深空底板 + 星图叠加
        graphics.nextStratum();
        graphics.fillGradient(x, y, x + width, y + height, scaleArgb(0xC602040D), scaleArgb(0xD80A1128));
        graphics.nextStratum();
        graphics.enableScissor(
                x + 2,
                Mth.clamp(y + 2 + driftInt, 0, screenHeight),
                x + width - 2,
                Mth.clamp(y + height - 2 + driftInt, 0, screenHeight)
        );
        graphics.fillGradient(x + 2, y + 2, x + width - 2, y + height - 2, scaleArgb(0xAE020512), scaleArgb(0xDF090F22));
        graphics.nextStratum();
        blitCover(
                graphics, InfinityStellarisTooltipRenderer.STAR_MAP_OVERLAY, x, y, width, height,
                InfinityStellarisTooltipRenderer.STAR_MAP_TEXTURE_WIDTH, InfinityStellarisTooltipRenderer.STAR_MAP_TEXTURE_HEIGHT, 8.0F, time * 0.36F, 0.20F
        );
        graphics.nextStratum();
        graphics.fillGradient(x + 4, y + 4, x + width - 4, y + 46, scaleArgb(0x8C02040D), scaleArgb(0x2402040D));
        graphics.fillGradient(x + 5, y + 132, x + width - 5, y + height - 5, scaleArgb(0x4402040D), scaleArgb(0xBE02040D));
        drawMovingAccents(graphics, x, y, width, height, time);
        graphics.disableScissor();

        // 4. 纯深空蓝青金白流彩边框 + 观测终端四角卡尺 + 右上蓄力锁环
        graphics.nextStratum();
        renderGradientBorder(graphics, x, y, width, height, time);
        if (interaction.pinProgress() > 0.01F || interaction.pinned()) {
            drawClassicPinIndicator(graphics, x + width - 19.0F, y + 19.0F, 7.2F, interaction.pinProgress(), interaction.pinned(), time);
        }
    }

    static void drawClassicPinIndicator(
            GuiGraphicsExtractor graphics, float cx, float cy, float radius, float progress, boolean pinned, float time
    ) {
        int segs = 28;
        drawCircle(graphics, cx, cy, radius, 0.0F, segs, 0.55F, withAlpha(InfinityStellarisTooltipRenderer.COLOR_ROYAL_BLUE, 0.32F));
        float frac = pinned ? 1.0F : Mth.clamp(progress, 0.0F, 1.0F);
        int litSegs = Math.max(1, Math.round(segs * frac));
        float startAng = -Mth.HALF_PI;
        InfinityStellarisTooltipRenderer.Point2 prev = radialPoint(cx, cy, radius, startAng);
        for (int i = 1; i <= litSegs; i++) {
            float u = (float) i / segs;
            float ang = startAng + u * Mth.TWO_PI;
            InfinityStellarisTooltipRenderer.Point2 cur = radialPoint(cx, cy, radius, ang);
            int c = pinned
                    ? withAlpha(lerpColor(InfinityStellarisTooltipRenderer.COLOR_CYAN, InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD, 0.5F + 0.5F * Mth.sin(time * 2.4F + u * Mth.TWO_PI)), 0.88F)
                    : withAlpha(lerpColor(InfinityStellarisTooltipRenderer.COLOR_CYAN, InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD, u), 0.92F);
            drawBeam(graphics, prev.x(), prev.y(), cur.x(), cur.y(), 0.90F, c, c);
            prev = cur;
        }
        if (pinned) {
            drawRotatingDiamond(graphics, cx, cy, 2.8F, time * 1.4F, withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.90F));
        }
    }

    static void blitCover(
            GuiGraphicsExtractor graphics,
            Identifier texture,
            int x,
            int y,
            int width,
            int height,
            int textureWidth,
            int textureHeight,
            float biasX,
            float time,
            float alpha
    ) {
        float effectiveAlpha = Mth.clamp(alpha * InfinityStellarisTooltipRenderer.activeMasterAlpha, 0.0F, 1.0F);
        if (effectiveAlpha <= 0.004F) {
            return;
        }
        GuiRenderHelper.blitCover(graphics, texture, x, y, width, height, textureWidth, textureHeight, biasX, time, effectiveAlpha);
    }

    static void drawMovingAccents(GuiGraphicsExtractor graphics, int x, int y, int width, int height, float time) {
        for (int i = 0; i < 6; i++) {
            float phase = (time * 0.08F + i * 0.167F) % 1.0F;
            float sx = x - 34.0F + phase * (width + 68.0F);
            int colorA = withAlpha(sampleSpectrum(i * 0.65F + time * 0.18F), 0.14F);
            int colorB = withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.06F);
            drawBeam(graphics, sx, y + height + 12.0F, sx + 58.0F, y - 16.0F, 0.9F, colorA, colorB);
        }

        for (int i = 0; i < 36; i++) {
            float px = x + 8.0F + noise(i * 18.73F) * (width - 16.0F);
            float py = y + 8.0F + noise(i * 8.39F + 3.0F) * (height - 16.0F);
            float pulse = 0.40F + 0.60F * Mth.sin(time * 1.8F + i * 0.61F);
            int starRgb = i % 6 == 0 ? InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE : (i % 3 == 0 ? InfinityStellarisTooltipRenderer.COLOR_CYAN : InfinityStellarisTooltipRenderer.COLOR_ASTRO_BLUE);
            int color = withAlpha(starRgb, 0.12F + pulse * 0.18F);
            float size = 0.9F + pulse * 0.9F;
            drawQuad(graphics, px, py, px + size, py + size, color);
        }
    }

    static void drawOuterArmillary(GuiGraphicsExtractor graphics, float cx, float cy, int outerWidth, int outerHeight, float time) {
        float radius = Math.max(outerWidth, outerHeight) * 0.51F + 8.0F;
        drawOuterArmillaryScaled(graphics, cx, cy, radius, time, 1.0F);
    }

    static void drawOuterArmillaryScaled(
            GuiGraphicsExtractor graphics, float cx, float cy, float radius, float time, float alphaMul
    ) {
        float a = Mth.clamp(alphaMul, 0.0F, 1.2F);
        if (a <= 0.005F) {
            return;
        }
        float spin = time * 0.14F;
        float counterSpin = -time * 0.10F;
        int cyanGhost = withAlpha(InfinityStellarisTooltipRenderer.COLOR_CYAN, 0.18F * a);
        int whiteSoft = withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, (0.26F + 0.06F * (0.5F + 0.5F * Mth.sin(time * 1.3F))) * a);
        int royalSoft = withAlpha(InfinityStellarisTooltipRenderer.COLOR_ROYAL_BLUE, 0.28F * a);
        int tickBright = withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, (0.52F + 0.10F * (0.5F + 0.5F * Mth.sin(time * 1.9F))) * a);
        int goldTick = withAlpha(InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD, 0.56F * a);

        drawCircle(graphics, cx, cy, radius, spin, 72, 0.65F, whiteSoft);
        drawCircle(graphics, cx, cy, radius * 0.94F, counterSpin, 72, 0.45F, cyanGhost);
        drawCircle(graphics, cx, cy, radius * 0.81F, spin * 1.35F, 48, 0.48F, royalSoft);
        drawPolygon(graphics, cx, cy, radius * 0.86F, 6, spin + Mth.PI / 6.0F, 0.52F, cyanGhost);
        drawSteppedStar(graphics, cx, cy, radius * 0.72F, 12, 5, counterSpin * 0.9F, 0.42F, withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.16F * a));

        for (int i = 0; i < 72; i++) {
            float angle = spin + i * Mth.TWO_PI / 72.0F;
            boolean major = i % 6 == 0;
            boolean cardinal = i % 18 == 0;
            boolean medium = !major && i % 3 == 0;
            float inner = radius * (major ? 0.87F : (medium ? 0.91F : 0.935F));
            float outer = radius * (major ? 1.028F : 0.99F);
            InfinityStellarisTooltipRenderer.Point2 pA = radialPoint(cx, cy, inner, angle);
            InfinityStellarisTooltipRenderer.Point2 pB = radialPoint(cx, cy, outer, angle);
            int color = cardinal ? goldTick : (major ? tickBright : (medium ? withAlpha(InfinityStellarisTooltipRenderer.COLOR_CYAN, 0.30F * a) : withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.14F * a)));
            drawBeam(graphics, pA.x(), pA.y(), pB.x(), pB.y(), major ? 0.68F : 0.34F, color, color);
        }

        for (int i = 0; i < 8; i++) {
            float angle = counterSpin * 1.15F + i * Mth.TWO_PI / 8.0F;
            InfinityStellarisTooltipRenderer.Point2 p = radialPoint(cx, cy, radius * 0.99F, angle);
            int dCol = withAlpha(i % 4 == 0 ? InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD : (i % 2 == 0 ? InfinityStellarisTooltipRenderer.COLOR_CYAN : InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE), 0.46F * a);
            drawRotatingDiamond(graphics, p.x(), p.y(), 4.8F, spin * 1.8F + i, dCol);
        }
    }

    static void renderOrbitBorder(GuiGraphicsExtractor graphics, int x, int y, int width, int height, float time) {
        int glow = withAlpha(InfinityStellarisTooltipRenderer.COLOR_CYAN, 0.11F);
        int base = withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.28F);
        drawBeam(graphics, x, y, x + width, y, 2.2F, glow, glow);
        drawBeam(graphics, x, y + height, x + width, y + height, 2.2F, glow, glow);
        drawBeam(graphics, x, y, x, y + height, 2.2F, glow, glow);
        drawBeam(graphics, x + width, y, x + width, y + height, 2.2F, glow, glow);
        drawBeam(graphics, x, y, x + width, y, 0.65F, base, base);
        drawBeam(graphics, x, y + height, x + width, y + height, 0.65F, base, base);
        drawBeam(graphics, x, y, x, y + height, 0.65F, base, base);
        drawBeam(graphics, x + width, y, x + width, y + height, 0.65F, base, base);

        for (int i = 0; i < 6; i++) {
            float start = (time * 0.052F + i / 6.0F) % 1.0F;
            float length = 0.045F + 0.014F * (0.5F + 0.5F * Mth.sin(time * 1.7F + i));
            int head = withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.76F);
            int tail = withAlpha(i % 2 == 0 ? InfinityStellarisTooltipRenderer.COLOR_CYAN : InfinityStellarisTooltipRenderer.COLOR_ROYAL_BLUE, 0.14F);
            drawBorderTrail(graphics, x, y, width, height, start, length, 1.0F, head, tail);
        }
    }

    static void drawBorderTrail(
            GuiGraphicsExtractor graphics, int x, int y, int width, int height, float start, float length, float thickness, int headColor, int tailColor
    ) {
        int segments = 16;
        for (int i = 0; i < segments; i++) {
            float a = start + length * i / segments;
            float b = start + length * (i + 1) / segments;
            InfinityStellarisTooltipRenderer.Point2 p1 = pointOnBorder(x, y, width, height, a);
            InfinityStellarisTooltipRenderer.Point2 p2 = pointOnBorder(x, y, width, height, b);
            float blend = i / (float) Math.max(1, segments - 1);
            int colorA = lerpArgb(headColor, tailColor, blend);
            int colorB = lerpArgb(headColor, tailColor, Math.min(1.0F, blend + 1.0F / segments));
            drawBeam(graphics, p1.x(), p1.y(), p2.x(), p2.y(), thickness, colorA, colorB);
        }
    }

    static void drawOrbitingSigils(GuiGraphicsExtractor graphics, int x, int y, int width, int height, float time) {
        for (int i = 0; i < 4; i++) {
            float progress = (time * 0.044F + i * 0.25F) % 1.0F;
            InfinityStellarisTooltipRenderer.Point2 point = pointOnBorder(x, y, width, height, progress);
            float radius = 7.2F + (i % 2) * 1.4F;
            float rotation = time * (1.15F + i * 0.13F) + i * 0.9F;
            drawRotatingHexagram(graphics, point.x(), point.y(), radius + 1.8F, rotation, withAlpha(InfinityStellarisTooltipRenderer.COLOR_CYAN, 0.20F));
            drawRotatingHexagram(graphics, point.x(), point.y(), radius, -rotation * 0.78F, withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.82F));
            drawRotatingDiamond(graphics, point.x(), point.y(), radius * 0.76F, rotation * 1.6F, withAlpha(InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD, 0.68F));
        }
    }

    static InfinityStellarisTooltipRenderer.Point2 pointOnBorder(int x, int y, int width, int height, float progress) {
        GuiRenderHelper.Point2 p = GuiRenderHelper.pointOnBorder(x, y, width, height, progress);
        return new InfinityStellarisTooltipRenderer.Point2(p.x(), p.y());
    }

    static void drawRotatingHexagram(GuiGraphicsExtractor graphics, float cx, float cy, float radius, float rotation, int color) {
        float[] xs = new float[6];
        float[] ys = new float[6];
        for (int i = 0; i < 6; i++) {
            float angle = rotation + i * Mth.PI / 3.0F;
            xs[i] = cx + Mth.cos(angle) * radius;
            ys[i] = cy + Mth.sin(angle) * radius;
        }
        drawBeam(graphics, xs[0], ys[0], xs[2], ys[2], 0.42F, color, color);
        drawBeam(graphics, xs[2], ys[2], xs[4], ys[4], 0.42F, color, color);
        drawBeam(graphics, xs[4], ys[4], xs[0], ys[0], 0.42F, color, color);
        drawBeam(graphics, xs[1], ys[1], xs[3], ys[3], 0.42F, color, color);
        drawBeam(graphics, xs[3], ys[3], xs[5], ys[5], 0.42F, color, color);
        drawBeam(graphics, xs[5], ys[5], xs[1], ys[1], 0.42F, color, color);
    }

    static void drawRotatingDiamond(GuiGraphicsExtractor graphics, float cx, float cy, float radius, float rotation, int color) {
        GuiRenderHelper.drawRotatingDiamond(graphics, cx, cy, radius, rotation, color);
    }

    static void drawCircle(
            GuiGraphicsExtractor graphics, float cx, float cy, float radius, float rotation, int segments, float thickness, int color
    ) {
        GuiRenderHelper.drawCircle(graphics, cx, cy, radius, rotation, segments, thickness, color);
    }

    static void drawPolygon(
            GuiGraphicsExtractor graphics, float cx, float cy, float radius, int points, float rotation, float thickness, int color
    ) {
        GuiRenderHelper.drawPolygon(graphics, cx, cy, radius, points, rotation, thickness, color);
    }

    static void drawSteppedStar(
            GuiGraphicsExtractor graphics, float cx, float cy, float radius, int points, int step, float rotation, float thickness, int color
    ) {
        GuiRenderHelper.drawSteppedStar(graphics, cx, cy, radius, points, step, rotation, thickness, color);
    }

    static InfinityStellarisTooltipRenderer.Point2 radialPoint(float cx, float cy, float radius, float angle) {
        return new InfinityStellarisTooltipRenderer.Point2(cx + Mth.cos(angle) * radius, cy + Mth.sin(angle) * radius);
    }

    static void renderGradientBorder(GuiGraphicsExtractor graphics, int x, int y, int width, int height, float time) {
        for (int layer = 3; layer >= 1; layer--) {
            float spread = layer * 1.8F;
            float alpha = 0.08F + (3 - layer) * 0.08F;
            drawSegmentedBorder(graphics, x, y, width, height, spread, 0.75F + layer * 0.16F, time * 0.08F + layer * 0.13F, alpha);
        }
        drawSegmentedBorder(graphics, x, y, width, height, 0.7F, 1.25F, time * 0.11F, 0.90F);
        drawCornerCalipers(graphics, x, y, width, height, time);
    }

    static void drawSegmentedBorder(
            GuiGraphicsExtractor graphics, int x, int y, int width, int height, float spread, float thickness, float drift, float alpha
    ) {
        int segments = 18;
        for (int i = 0; i < segments; i++) {
            float t1 = (float) i / segments;
            float t2 = (float) (i + 1) / segments;
            int c1 = withAlpha(sampleSpectrum(t1 * InfinityStellarisTooltipRenderer.STELLAR_SPECTRUM.length + drift), alpha);
            int c2 = withAlpha(sampleSpectrum(t2 * InfinityStellarisTooltipRenderer.STELLAR_SPECTRUM.length + drift), alpha);
            float sx = x + width * t1;
            float ex = x + width * t2;
            drawQuad(graphics, sx, y - spread, ex, y - spread, ex, y - spread + thickness, sx, y - spread + thickness, c1, c2, c2, c1);
            drawQuad(graphics, sx, y + height + spread, ex, y + height + spread, ex, y + height + spread - thickness, sx, y + height + spread - thickness, c2, c1, c1, c2);
            if (i < segments / 2) {
                float vt1 = (float) i / (segments / 2);
                float vt2 = (float) (i + 1) / (segments / 2);
                int v1 = withAlpha(sampleSpectrum(vt1 * InfinityStellarisTooltipRenderer.STELLAR_SPECTRUM.length - drift), alpha * 0.9F);
                int v2 = withAlpha(sampleSpectrum(vt2 * InfinityStellarisTooltipRenderer.STELLAR_SPECTRUM.length - drift), alpha * 0.9F);
                float sy = y + height * vt1;
                float ey = y + height * vt2;
                drawQuad(graphics, x - spread, sy, x - spread + thickness, sy, x - spread + thickness, ey, x - spread, ey, v1, v1, v2, v2);
                drawQuad(graphics, x + width + spread, sy, x + width + spread - thickness, sy, x + width + spread - thickness, ey, x + width + spread, ey, v2, v2, v1, v1);
            }
        }
    }

    static void drawCornerCalipers(GuiGraphicsExtractor graphics, int x, int y, int width, int height, float time) {
        int cyan = withAlpha(InfinityStellarisTooltipRenderer.COLOR_CYAN, 0.72F + 0.18F * (0.5F + 0.5F * Mth.sin(time * 2.0F)));
        int white = withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.82F);
        int gold = withAlpha(InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD, 0.62F);
        float arm = 10.0F;
        drawBeam(graphics, x + 5.0F, y + 5.0F, x + 5.0F + arm, y + 5.0F, 0.85F, white, cyan);
        drawBeam(graphics, x + 5.0F, y + 5.0F, x + 5.0F, y + 5.0F + arm, 0.85F, white, gold);
        drawBeam(graphics, x + width - 5.0F, y + 5.0F, x + width - 5.0F - arm, y + 5.0F, 0.85F, white, cyan);
        drawBeam(graphics, x + width - 5.0F, y + 5.0F, x + width - 5.0F, y + 5.0F + arm, 0.85F, white, gold);
        drawBeam(graphics, x + 5.0F, y + height - 5.0F, x + 5.0F + arm, y + height - 5.0F, 0.85F, white, cyan);
        drawBeam(graphics, x + 5.0F, y + height - 5.0F, x + 5.0F, y + height - 5.0F - arm, 0.85F, white, gold);
        drawBeam(graphics, x + width - 5.0F, y + height - 5.0F, x + width - 5.0F - arm, y + height - 5.0F, 0.85F, white, cyan);
        drawBeam(graphics, x + width - 5.0F, y + height - 5.0F, x + width - 5.0F, y + height - 5.0F - arm, 0.85F, white, gold);
    }

    static void drawBeam(GuiGraphicsExtractor graphics, float x1, float y1, float x2, float y2, float width, int colorA, int colorB) {
        GuiRenderHelper.drawBeam(graphics, x1, y1, x2, y2, width, colorA, colorB);
    }

    static void drawQuad(GuiGraphicsExtractor graphics, float x1, float y1, float x2, float y2, int color) {
        GuiRenderHelper.drawQuad(graphics, x1, y1, x2, y2, color);
    }

    static void drawQuad(
            GuiGraphicsExtractor graphics,
            float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4,
            int color1, int color2, int color3, int color4
    ) {
        GuiRenderHelper.drawQuad(graphics, x1, y1, x2, y2, x3, y3, x4, y4, color1, color2, color3, color4);
    }

    static int sampleSpectrum(float position) {
        return GuiRenderHelper.sampleSpectrum(InfinityStellarisTooltipRenderer.STELLAR_SPECTRUM, position);
    }

    static int lerpColor(int from, int to, float blend) {
        return GuiRenderHelper.lerpRgb(from, to, blend);
    }

    static int lerpArgb(int from, int to, float blend) {
        return GuiRenderHelper.lerpArgb(from, to, blend);
    }

    static int withAlpha(int rgb, float alpha) {
        int a = Mth.clamp(Math.round(Mth.clamp(alpha * InfinityStellarisTooltipRenderer.activeMasterAlpha, 0.0F, 1.0F) * 255.0F), 0, 255);
        return (rgb & 0xFFFFFF) | a << 24;
    }

    static int scaleArgb(int argb) {
        int a = Mth.clamp(Math.round(((argb >>> 24) & 0xFF) * InfinityStellarisTooltipRenderer.activeMasterAlpha), 0, 255);
        return (argb & 0xFFFFFF) | a << 24;
    }

    static float noise(float seed) {
        return GuiRenderHelper.noise(seed);
    }
}
