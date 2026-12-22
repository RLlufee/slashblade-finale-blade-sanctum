package qwq.qingyi.annihilationblade.client.annihilation_blade;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import mods.flammpfeil.slashblade.registry.SlashArtsRegistry;
import mods.flammpfeil.slashblade.registry.SpecialEffectsRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusPoemDirector;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusShardField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusStickyTooltipController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipShowcaseController.LawType;
import qwq.qingyi.annihilationblade.common.SlashBladeStateSupport;

/**
 * 交互式黑洞碎镜 Tooltip · Tooltip 数据读取、布局计算与碎镜规格构建器（26.1.2 {@link SlashBladeStateSupport} 适配版）。
 */
final class TerminusTooltipContentBuilder {
    private static final Pattern LEGACY_COLOR_PATTERN = Pattern.compile("§[0-9a-fA-Fk-oK-OrR]");

    private static final String[] ARCHIVE_CODES = new String[]{
            "[REDACTED]",
            "r_s = 2GM/c²",
            "0x00 // TERMINUS"
    };

    private static final float[][] SE_SPIRAL_SLOTS = new float[][]{
            {-0.44F,  0.86F, 0.0F},
            { 0.44F,  0.86F, 1.0F},
            { 0.98F,  0.50F, 0.0F},
            {-0.10F,  1.14F, 1.0F},
            { 0.72F,  1.08F, 1.0F},
            { 1.08F,  0.18F, 0.0F},
            {-0.72F,  0.98F, 1.0F},
            { 1.08F,  0.84F, 0.0F}
    };

    private static ItemStack cachedEnchantStack = ItemStack.EMPTY;
    @Nullable private static ItemEnchantments cachedEnchantData;
    private static String cachedEnchantLang = "";
    private static List<String> cachedEnchantTexts = List.of();

    private TerminusTooltipContentBuilder() {
    }

    static TerminusTooltipRenderer.ComputedLayout computeLayout(int screenW, int screenH, Font font, ItemStack stack, int mouseX, int mouseY) {
        float R = Mth.clamp(Math.min(screenW * 0.24F, screenH * 0.34F), 100.0F, 144.0F);
        float safePadX = Math.min(screenW * 0.44F, R * 1.48F + 24.0F);
        float safePadY = Math.min(screenH * 0.44F, R * 1.24F + 20.0F);

        float cx = mouseX + R * 0.42F;
        if (cx + safePadX > screenW - 8.0F) {
            cx = mouseX - R * 0.42F;
        }
        cx = Mth.clamp(cx, safePadX, Math.max(safePadX, screenW - safePadX));
        float cy = Mth.clamp((float) mouseY, safePadY, Math.max(safePadY, screenH - safePadY));

        int mainW = Math.round(R * 2.18F);
        int mainH = Math.round(R * 1.88F);
        int mainX = Math.round(cx - mainW * 0.5F);
        int mainY = Math.round(cy - mainH * 0.5F);

        TerminusTooltipRenderer.BladeStats stats = readBladeStats(stack);
        List<Identifier> activeEffects = readActiveSpecialEffects(stack);
        List<String> enchantTexts = readCleanEnchantTexts(stack);
        List<TerminusPoemDirector.PoemClauseEntry> poemEntries = TerminusPoemDirector.INSTANCE.poemEntries();

        TerminusStickyTooltipController.PinnedGeometry geom = new TerminusStickyTooltipController.PinnedGeometry(
                mainX, mainY, mainW, mainH, screenW, screenH, mouseX, mouseY
        );
        return new TerminusTooltipRenderer.ComputedLayout(cx, cy, R, mainX, mainY, mainW, mainH, stats, activeEffects, enchantTexts, poemEntries, geom);
    }

    static TerminusTooltipRenderer.ComputedLayout computeCenteredDebugLayout(int screenW, int screenH, Font font, ItemStack stack) {
        TerminusTooltipRenderer.ComputedLayout base = computeLayout(screenW, screenH, font, stack, screenW / 2, screenH / 2);
        float cx = screenW * 0.5F;
        float cy = screenH * 0.5F;
        int mainX = Math.round(cx - base.mainW() * 0.5F);
        int mainY = Math.round(cy - base.mainH() * 0.5F);
        TerminusStickyTooltipController.PinnedGeometry geom = new TerminusStickyTooltipController.PinnedGeometry(
                mainX, mainY, base.mainW(), base.mainH(), screenW, screenH, cx, cy
        );
        return new TerminusTooltipRenderer.ComputedLayout(
                cx, cy, base.clusterRadius(), mainX, mainY, base.mainW(), base.mainH(),
                base.stats(), base.activeEffects(), base.enchantTexts(), base.poemEntries(), geom
        );
    }

    static List<TerminusShardField.CoreSpec> buildCoreSpecs(Font font, TerminusTooltipRenderer.ComputedLayout layout, String cleanTitle) {
        float R = layout.clusterRadius();
        List<TerminusShardField.CoreSpec> list = new ArrayList<>(12);

        String sub = titleSubtitle(false);
        int subWidth = Math.max(font.width(sub), font.width(titleSubtitle(true)));
        float titleW = Mth.clamp(Math.max(font.width(cleanTitle) + 74.0F, subWidth + 36.0F), 146.0F, 198.0F);
        list.add(new TerminusShardField.CoreSpec(
                TerminusShardField.CoreRole.TITLE, "title", "", cleanTitle, sub,
                titleW, 32.0F, -0.72F * R, -0.84F * R, 0.04F, false, null, LawType.NONE, -1
        ));

        Identifier saId = layout.stats().slashArtId();
        String saName = stripLegacyColorCodes(resolveSlashArtName(saId).getString());
        float saW = Mth.clamp(font.width(saName) + 34.0F, 92.0F, 148.0F);
        list.add(new TerminusShardField.CoreSpec(
                TerminusShardField.CoreRole.SA, "sa", "SA", saName, "",
                saW, 20.0F, 0.74F * R, -0.78F * R, 0.08F, true, saId, LawType.fromId(saId), -1
        ));

        String authRaw = stripLegacyColorCodes(Component.translatable("item.annihilationbladeex.passive").getString());
        String authClean = authRaw.replaceFirst("^权柄\\s*[：:]\\s*", "").replaceFirst("^Authority\\s*:\\s*", "");
        String dmgClean = stripLegacyColorCodes(Component.translatable("item.annihilationbladeex.infinite_damage").getString());
        float authW = Mth.clamp(Math.max(font.width(authClean) + 28.0F, font.width(dmgClean) + 28.0F), 124.0F, 166.0F);
        list.add(new TerminusShardField.CoreSpec(
                TerminusShardField.CoreRole.AUTH_DMG, "auth_dmg", "AUTH", authClean, dmgClean,
                authW, 28.0F, 1.04F * R, -0.22F * R, 0.34F, true, null, LawType.NONE, -1
        ));

        String kLbl = stripLegacyColorCodes(Component.translatable("item.annihilationbladeex.tooltip.stat.kills").getString());
        String kVal = formatNumber(layout.stats().killCount());
        list.add(new TerminusShardField.CoreSpec(
                TerminusShardField.CoreRole.STAT_KILLS, "kills", kLbl, kVal, "",
                Math.max(66.0F, font.width(kLbl) + font.width(kVal) + 18.0F), 18.0F,
                -1.02F * R, -0.02F * R, 0.06F, true, null, LawType.NONE, -1
        ));

        String sLbl = stripLegacyColorCodes(Component.translatable("item.annihilationbladeex.tooltip.stat.souls").getString());
        String sVal = formatNumber(layout.stats().proudSoul());
        list.add(new TerminusShardField.CoreSpec(
                TerminusShardField.CoreRole.STAT_SOULS, "souls", sLbl, sVal, "",
                Math.max(66.0F, font.width(sLbl) + font.width(sVal) + 18.0F), 18.0F,
                -0.96F * R, 0.30F * R, 0.36F, false, null, LawType.NONE, -1
        ));

        String rLbl = stripLegacyColorCodes(Component.translatable("item.annihilationbladeex.tooltip.stat.refine").getString());
        String rVal = formatNumber(layout.stats().refine());
        list.add(new TerminusShardField.CoreSpec(
                TerminusShardField.CoreRole.STAT_REFINE, "refine", rLbl, rVal, "",
                Math.max(66.0F, font.width(rLbl) + font.width(rVal) + 18.0F), 18.0F,
                -0.82F * R, 0.60F * R, 0.22F, true, null, LawType.NONE, -1
        ));

        List<Identifier> effects = layout.activeEffects();
        int seLimit = Math.min(effects.size(), SE_SPIRAL_SLOTS.length);
        for (int i = 0; i < seLimit; i++) {
            Identifier eid = effects.get(i);
            String ename = stripLegacyColorCodes(resolveEffectDisplayName(eid).getString());
            LawType law = LawType.fromId(eid);
            float[] slot = SE_SPIRAL_SLOTS[i];
            float seW = Mth.clamp(font.width(ename) + 18.0F, 74.0F, 118.0F);
            float tint = (i % 3 == 0) ? 0.10F : ((i % 3 == 1) ? 0.38F : 0.62F);
            list.add(new TerminusShardField.CoreSpec(
                    TerminusShardField.CoreRole.SE, eid.toString(), "", ename, "",
                    seW, 18.0F, slot[0] * R, slot[1] * R, tint, slot[2] > 0.5F, eid, law, i
            ));
        }

        return list;
    }

    static List<TerminusShardField.LoreSpec> buildLoreSpecs(Font font, TerminusTooltipRenderer.ComputedLayout layout, int screenW) {
        List<TerminusShardField.LoreSpec> list = new ArrayList<>(TerminusShardField.MAX_LORE_SHARDS);
        float poemMaxBoxW = Mth.clamp(screenW * 0.44F, 128.0F, 206.0F);
        boolean mutatedNow = TerminusPoemDirector.INSTANCE.isFinalVerseMutated();

        List<TerminusPoemDirector.PoemClauseEntry> poemEntries = layout.poemEntries();
        for (int i = 0; i < poemEntries.size() && list.size() < TerminusShardField.MAX_LORE_SHARDS; i++) {
            TerminusPoemDirector.PoemClauseEntry entry = poemEntries.get(i);
            if (entry.finalVerse()) {
                int maxPx = Math.max(font.width(entry.initialText()), font.width(entry.mutatedText()));
                float w = Mth.clamp(maxPx * 0.88F + 16.0F, 56.0F, poemMaxBoxW);
                String curText = entry.textForState(mutatedNow);
                float tint = mutatedNow ? TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED : TerminusPoemDirector.FINAL_VERSE_TINT_INITIAL;
                list.add(new TerminusShardField.LoreSpec(
                        curText, entry.initialText(), w, 15.0F, tint,
                        TerminusShardField.LoreCategory.POEM_FINAL_VERSE,
                        entry.poemLine(), entry.clauseIndex(), entry.totalClauses()
                ));
            } else {
                String c = entry.initialText();
                float w = Mth.clamp(font.width(c) * 0.86F + 14.0F, 52.0F, poemMaxBoxW);
                float tint = (entry.poemLine() % 2 == 0) ? 0.44F : 0.64F;
                list.add(new TerminusShardField.LoreSpec(
                        c, "", w, 14.0F, tint,
                        TerminusShardField.LoreCategory.POEM_VERSE,
                        entry.poemLine(), entry.clauseIndex(), entry.totalClauses()
                ));
            }
        }

        List<String> enchants = layout.enchantTexts();
        int enchCap = Math.min(enchants.size(), 16);
        for (int i = 0; i < enchCap && list.size() < TerminusShardField.MAX_LORE_SHARDS - ARCHIVE_CODES.length; i++) {
            String e = enchants.get(i);
            float w = Mth.clamp(font.width(e) * 0.82F + 12.0F, 48.0F, 108.0F);
            list.add(new TerminusShardField.LoreSpec(
                    e, "", w, 13.0F, 0.14F + (i % 3) * 0.08F,
                    TerminusShardField.LoreCategory.ENCHANT, -1, -1, 0
            ));
        }

        for (int i = 0; i < ARCHIVE_CODES.length && list.size() < TerminusShardField.MAX_LORE_SHARDS; i++) {
            String code = ARCHIVE_CODES[i];
            float w = Mth.clamp(font.width(code) * 0.80F + 12.0F, 48.0F, 92.0F);
            list.add(new TerminusShardField.LoreSpec(
                    code, "", w, 12.0F, 0.92F,
                    TerminusShardField.LoreCategory.ARCHIVE, -1, -1, 0
            ));
        }

        return list;
    }

    static int computeTopologyHash(TerminusTooltipRenderer.ComputedLayout layout, String cleanTitle, List<TerminusShardField.CoreSpec> coreSpecs, int loreN) {
        int h = Math.round(layout.clusterRadius()) * 31 + cleanTitle.hashCode();
        h = h * 31 + safeSelectedLanguage().hashCode();
        h = h * 31 + Float.floatToIntBits(coreSpecs.get(0).boxW());
        h = h * 31 + coreSpecs.size() * 17 + loreN;
        h = h * 31 + layout.stats().killCount() + layout.stats().proudSoul() * 7 + layout.stats().refine() * 13;
        for (Identifier id : layout.activeEffects()) {
            h = h * 31 + id.hashCode();
        }
        for (String e : layout.enchantTexts()) {
            h = h * 31 + e.hashCode();
        }
        return h;
    }

    private static TerminusTooltipRenderer.BladeStats readBladeStats(ItemStack stack) {
        Identifier defaultSa = Identifier.fromNamespaceAndPath("annihilationbladeex", "spatial_fracture");
        var saRegistry = SlashArtsRegistry.SLASH_ARTS;
        return SlashBladeStateSupport.state(stack)
                .map(state -> {
                    Identifier sa = state.getSlashArtsKey();
                    if (sa == null || "none".equals(sa.getPath()) || (saRegistry != null && !saRegistry.containsKey(sa))) {
                        sa = defaultSa;
                    }
                    return new TerminusTooltipRenderer.BladeStats(state.getKillCount(), state.getProudSoulCount(), state.getRefine(), sa);
                })
                .orElseGet(() -> new TerminusTooltipRenderer.BladeStats(0, 0, 0, defaultSa));
    }

    private static List<Identifier> readActiveSpecialEffects(ItemStack stack) {
        List<Identifier> effects = new ArrayList<>();
        var seRegistry = SpecialEffectsRegistry.SPECIAL_EFFECT;
        SlashBladeStateSupport.state(stack).ifPresent(state -> {
            for (Identifier id : state.getSpecialEffects()) {
                if (id != null && !effects.contains(id) && (seRegistry == null || seRegistry.containsKey(id))) {
                    effects.add(id);
                }
            }
        });
        return effects;
    }

    private static List<String> readCleanEnchantTexts(ItemStack stack) {
        ItemEnchantments enchants = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        String lang = safeSelectedLanguage();
        if (Objects.equals(cachedEnchantLang, lang)
                && ItemStack.matches(cachedEnchantStack, stack)
                && Objects.equals(cachedEnchantData, enchants)) {
            return cachedEnchantTexts;
        }
        if (enchants.isEmpty()) {
            cachedEnchantStack = stack.copy();
            cachedEnchantData = enchants;
            cachedEnchantLang = lang;
            cachedEnchantTexts = List.of();
            return List.of();
        }
        List<Object2IntMap.Entry<Holder<Enchantment>>> entries = new ArrayList<>(enchants.entrySet());
        entries.sort(Comparator.comparing(e -> e.getKey().unwrapKey().map(ResourceKey::identifier).map(Identifier::toString).orElse("")));
        List<String> list = new ArrayList<>(entries.size());
        for (Object2IntMap.Entry<Holder<Enchantment>> entry : entries) {
            String clean = stripLegacyColorCodes(Enchantment.getFullname(entry.getKey(), entry.getIntValue()).getString()).trim();
            if (!clean.isEmpty()) {
                list.add(clean);
            }
        }
        cachedEnchantStack = stack.copy();
        cachedEnchantData = enchants;
        cachedEnchantLang = lang;
        cachedEnchantTexts = list;
        return list;
    }

    static String titleSubtitle(boolean blueprint) {
        return stripLegacyColorCodes(Component.translatable(blueprint
                ? "item.annihilationbladeex.terminus.tooltip.subtitle_blueprint"
                : "item.annihilationbladeex.terminus.tooltip.subtitle").getString());
    }

    static Component resolveSlashArtName(@Nullable Identifier saId) {
        if (saId == null) {
            return Component.translatable("slash_art.annihilationbladeex.spatial_fracture");
        }
        return Component.translatable("slash_art." + saId.getNamespace() + "." + saId.getPath());
    }

    static Component resolveEffectDisplayName(Identifier id) {
        return Component.translatable("se." + id.getNamespace() + "." + id.getPath());
    }

    static String stripLegacyColorCodes(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return LEGACY_COLOR_PATTERN.matcher(raw).replaceAll("");
    }

    static boolean isBladeAsset(String path) {
        return path != null && path.toLowerCase(Locale.ROOT).contains("annihilation_blade");
    }

    private static String safeSelectedLanguage() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getLanguageManager() == null) {
            return "zh_cn";
        }
        String sel = mc.getLanguageManager().getSelected();
        return sel != null ? sel : "zh_cn";
    }

    static String formatNumber(int value) {
        return String.format(Locale.ROOT, "%,d", value);
    }
}
