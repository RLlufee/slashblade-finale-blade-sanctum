package QWQ.QingYi.annihilationblade.annihilation_blade.client;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusPoemDirector;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusShardField;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusStickyTooltipController;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipShowcaseController.LawType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.registry.SpecialEffectsRegistry;
import mods.flammpfeil.slashblade.slasharts.SlashArts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.RegistryManager;

/**
 * 交互式黑洞碎镜 Tooltip · Tooltip 数据读取、布局计算与碎镜规格构建器（包内辅助）。
 * <p>
 * 由 {@link TerminusTooltipRenderer} 委派：
 * 负责读取拔刀剑 Capability/NBT 数据与附魔缓存、计算星群安全锚位布局、
 * 生成对数旋臂核心碎镜规格（{@code CoreSpec}）与中层流动铭文规格（{@code LoreSpec}），以及清洗老式 {@code §} 颜色码。
 */
@OnlyIn(Dist.CLIENT)
final class TerminusTooltipContentBuilder {
   private static final Pattern LEGACY_COLOR_PATTERN = Pattern.compile("§[0-9a-fA-Fk-oK-OrR]");

   private static final String[] ARCHIVE_CODES = new String[]{
      "[REDACTED]",
      "r_s = 2GM/c²",
      "0x00 // TERMINUS"
   };

   // 底部至右下 6 枚 SE 顺黑洞右翼冰青旋臂的双弧非对称锚位 (xMul, yMul, defaultFront)
   private static final float[][] SE_SPIRAL_SLOTS = new float[][]{
      {-0.44F,  0.86F, 0.0F}, // BACK：故意让 360° 外环前半圈斜劈过，悬停即浮升至前层
      { 0.44F,  0.86F, 1.0F}, // FRONT：与 SE 0 形成鲜明前后夹层穿插
      { 0.98F,  0.50F, 0.0F}, // BACK
      {-0.10F,  1.14F, 1.0F}, // FRONT
      { 0.72F,  1.08F, 1.0F}, // FRONT
      { 1.08F,  0.18F, 0.0F}, // BACK
      {-0.72F,  0.98F, 1.0F}, // 扩展槽 7
      { 1.08F,  0.84F, 0.0F}  // 扩展槽 8
   };

   private static ItemStack cachedEnchantStack = ItemStack.EMPTY;
   @Nullable private static CompoundTag cachedEnchantTag;
   private static String cachedEnchantLang = "";
   private static List<String> cachedEnchantTexts = List.of();

   private TerminusTooltipContentBuilder() {
   }

   static TerminusTooltipRenderer.ComputedLayout computeLayout(int screenW, int screenH, Font font, ItemStack stack, int mouseX, int mouseY) {
      float R = Mth.clamp(Math.min(screenW * 0.24F, screenH * 0.34F), 100.0F, 144.0F);
      float safePadX = Math.min(screenW * 0.44F, R * 1.48F + 24.0F);
      float safePadY = Math.min(screenH * 0.44F, R * 1.24F + 20.0F);

      // 星群中心智能避让屏幕四边，避免贴边格子裁断外圈碎镜
      float cx = mouseX + R * 0.42F;
      if (cx + safePadX > screenW - 8.0F) {
         cx = mouseX - R * 0.42F;
      }
      cx = Mth.clamp(cx, safePadX, Math.max(safePadX, screenW - safePadX));
      float cy = Mth.clamp((float)mouseY, safePadY, Math.max(safePadY, screenH - safePadY));

      int mainW = Math.round(R * 2.18F);
      int mainH = Math.round(R * 1.88F);
      int mainX = Math.round(cx - mainW * 0.5F);
      int mainY = Math.round(cy - mainH * 0.5F);

      TerminusTooltipRenderer.BladeStats stats = readBladeStats(stack);
      List<ResourceLocation> activeEffects = readActiveSpecialEffects(stack);
      List<String> enchantTexts = readCleanEnchantTexts(stack);
      List<TerminusPoemDirector.PoemClauseEntry> poemEntries = TerminusPoemDirector.INSTANCE.poemEntries();

      TerminusStickyTooltipController.PinnedGeometry geom = new TerminusStickyTooltipController.PinnedGeometry(
         mainX, mainY, mainW, mainH, screenW, screenH, mouseX, mouseY
      );
      return new TerminusTooltipRenderer.ComputedLayout(cx, cy, R, mainX, mainY, mainW, mainH, stats, activeEffects, enchantTexts, poemEntries, geom);
   }

   /** 居中调试布局（供 /terminus debug test tooltip 直接居中审片）。 */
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

   /** 构建对数旋臂非对称核心碎镜规格（彻底打破上下方框，视界中心 100% 镂空）。 */
   static List<TerminusShardField.CoreSpec> buildCoreSpecs(Font font, TerminusTooltipRenderer.ComputedLayout layout, String cleanTitle) {
      float R = layout.clusterRadius();
      List<TerminusShardField.CoreSpec> list = new ArrayList<>(12);

      // 1. 左上主皇冠碎镜：3D 放大刀体 + 主标题 + 副标题 + 右上角微晶开关区
      // 两态共用一个实体。留足较长副标题的宽度，切换时只换字和材质。
      String sub = titleSubtitle(false);
      int subWidth = Math.max(font.width(sub), font.width(titleSubtitle(true)));
      float titleW = Mth.clamp(Math.max(font.width(cleanTitle) + 74.0F, subWidth + 36.0F), 146.0F, 198.0F);
      list.add(new TerminusShardField.CoreSpec(
         TerminusShardField.CoreRole.TITLE, "title", "", cleanTitle, sub,
         titleW, 32.0F, -0.72F * R, -0.84F * R, 0.04F, false, null, LawType.NONE, -1
      ));

      // 2. 右上 SA 锐角菱镜
      ResourceLocation saId = layout.stats().slashArtId();
      String saName = stripLegacyColorCodes(resolveSlashArtName(saId).getString());
      float saW = Mth.clamp(font.width(saName) + 34.0F, 92.0F, 148.0F);
      list.add(new TerminusShardField.CoreSpec(
         TerminusShardField.CoreRole.SA, "sa", "SA", saName, "",
         saW, 20.0F, 0.74F * R, -0.78F * R, 0.08F, true, saId, LawType.fromId(saId), -1
      ));

      // 3. 右中 AUTH + DMG 权能双行斜切棱镜
      String authRaw = stripLegacyColorCodes(Component.translatable("item.annihilationblade.passive").getString());
      String authClean = authRaw.replaceFirst("^权柄\\s*[：:]\\s*", "").replaceFirst("^Authority\\s*:\\s*", "");
      String dmgClean = stripLegacyColorCodes(Component.translatable("item.annihilationblade.infinite_damage").getString());
      float authW = Mth.clamp(Math.max(font.width(authClean) + 28.0F, font.width(dmgClean) + 28.0F), 124.0F, 166.0F);
      list.add(new TerminusShardField.CoreSpec(
         TerminusShardField.CoreRole.AUTH_DMG, "auth_dmg", "AUTH", authClean, dmgClean,
         authW, 28.0F, 1.04F * R, -0.22F * R, 0.34F, true, null, LawType.NONE, -1
      ));

      // 4. 左下测绘三联阶梯微晶（杀敌 / 耀魂 / 精炼）
      String kLbl = stripLegacyColorCodes(Component.translatable("item.annihilationblade.tooltip.stat.kills").getString());
      String kVal = formatNumber(layout.stats().killCount());
      list.add(new TerminusShardField.CoreSpec(
         TerminusShardField.CoreRole.STAT_KILLS, "kills", kLbl, kVal, "",
         Math.max(66.0F, font.width(kLbl) + font.width(kVal) + 18.0F), 18.0F,
         -1.02F * R, -0.02F * R, 0.06F, true, null, LawType.NONE, -1
      ));

      String sLbl = stripLegacyColorCodes(Component.translatable("item.annihilationblade.tooltip.stat.souls").getString());
      String sVal = formatNumber(layout.stats().proudSoul());
      list.add(new TerminusShardField.CoreSpec(
         TerminusShardField.CoreRole.STAT_SOULS, "souls", sLbl, sVal, "",
         Math.max(66.0F, font.width(sLbl) + font.width(sVal) + 18.0F), 18.0F,
         -0.96F * R, 0.30F * R, 0.36F, false, null, LawType.NONE, -1
      ));

      String rLbl = stripLegacyColorCodes(Component.translatable("item.annihilationblade.tooltip.stat.refine").getString());
      String rVal = formatNumber(layout.stats().refine());
      list.add(new TerminusShardField.CoreSpec(
         TerminusShardField.CoreRole.STAT_REFINE, "refine", rLbl, rVal, "",
         Math.max(66.0F, font.width(rLbl) + font.width(rVal) + 18.0F), 18.0F,
         -0.82F * R, 0.60F * R, 0.22F, true, null, LawType.NONE, -1
      ));

      // 5. 底部至右下动态 SE 因果星簇（完全打破传统表格，顺右翼冰青旋臂放射错落）
      List<ResourceLocation> effects = layout.activeEffects();
      int seLimit = Math.min(effects.size(), SE_SPIRAL_SLOTS.length);
      for (int i = 0; i < seLimit; i++) {
         ResourceLocation eid = effects.get(i);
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

   /** 构建中层千星散花流动铭文碎镜（结构化 4 句诗意分句 + 附魔短条 + 3 枚现实删档符）。 */
   static List<TerminusShardField.LoreSpec> buildLoreSpecs(Font font, TerminusTooltipRenderer.ComputedLayout layout, int screenW) {
      List<TerminusShardField.LoreSpec> list = new ArrayList<>(TerminusShardField.MAX_LORE_SHARDS);
      float poemMaxBoxW = Mth.clamp(screenW * 0.44F, 128.0F, 206.0F);
      boolean mutatedNow = TerminusPoemDirector.INSTANCE.isFinalVerseMutated();

      // 1. 结构化四语言诗句（前三句 7 片漂流分句 + 第 4 句 1 片末句孤片，永不被附魔挤掉）
      List<TerminusPoemDirector.PoemClauseEntry> poemEntries = layout.poemEntries();
      for (int i = 0; i < poemEntries.size() && list.size() < TerminusShardField.MAX_LORE_SHARDS; i++) {
         TerminusPoemDirector.PoemClauseEntry entry = poemEntries.get(i);
         if (entry.finalVerse()) {
            // 末句孤片预留「执此刃者 / 无需胜利」双态较宽者，吞噬改字时零布局重建、零物理丢失！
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

      // 2. 常规附魔拆散为流动小词条碎镜（不再占据大块位置！）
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

      // 3. 现实删档与奇点物理微铭文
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
      for (ResourceLocation id : layout.activeEffects()) {
         h = h * 31 + id.hashCode();
      }
      for (String e : layout.enchantTexts()) {
         h = h * 31 + e.hashCode();
      }
      return h;
   }

   /** 优先读取 ItemSlashBlade.BLADESTATE Capability，回退兼容 SpecialAttackType / SlashArtsKey 等 NBT 键。 */
   private static TerminusTooltipRenderer.BladeStats readBladeStats(ItemStack stack) {
      IForgeRegistry<?> saRegistry = RegistryManager.ACTIVE.getRegistry(SlashArts.REGISTRY_KEY);
      TerminusTooltipRenderer.BladeStats capStats = stack.getCapability(ItemSlashBlade.BLADESTATE)
         .map(state -> {
            ResourceLocation sa = state.getSlashArtsKey();
            if (sa == null || "none".equals(sa.getPath()) || (saRegistry != null && !saRegistry.containsKey(sa))) {
               sa = resolveSlashArtFromTag(stack.getTag(), saRegistry);
            }
            return new TerminusTooltipRenderer.BladeStats(state.getKillCount(), state.getProudSoulCount(), state.getRefine(), sa);
         })
         .orElse(null);
      if (capStats != null) {
         return capStats;
      }

      CompoundTag tag = stack.getTag();
      if (tag == null) {
         return new TerminusTooltipRenderer.BladeStats(0, 0, 0, ResourceLocation.fromNamespaceAndPath("annihilationblade", "spatial_fracture"));
      }
      CompoundTag bladeState = tag.getCompound("bladeState");
      int kills = bladeState.contains("killCount") ? bladeState.getInt("killCount") : tag.getInt("killCount");
      int souls = bladeState.contains("proudSoul") ? bladeState.getInt("proudSoul") : tag.getInt("proudSoul");
      int refine = bladeState.contains("RepairCounter") ? bladeState.getInt("RepairCounter") : tag.getInt("RepairCounter");
      ResourceLocation saId = resolveSlashArtFromTag(tag, saRegistry);
      return new TerminusTooltipRenderer.BladeStats(kills, souls, refine, saId);
   }

   private static ResourceLocation resolveSlashArtFromTag(@Nullable CompoundTag tag, @Nullable IForgeRegistry<?> saRegistry) {
      if (tag != null) {
         CompoundTag bladeState = tag.getCompound("bladeState");
         String[] candidates = new String[]{
            bladeState.getString("SpecialAttackType"),
            bladeState.getString("SlashArtsKey"),
            tag.getString("SpecialAttackType"),
            tag.getString("SlashArts")
         };
         for (String raw : candidates) {
            if (raw != null && !raw.isEmpty()) {
               ResourceLocation parsed = ResourceLocation.tryParse(raw);
               if (parsed != null && !"none".equals(parsed.getPath()) && (saRegistry == null || saRegistry.containsKey(parsed))) {
                  return parsed;
               }
            }
         }
      }
      return ResourceLocation.fromNamespaceAndPath("annihilationblade", "spatial_fracture");
   }

   /** 优先读取 NBT bladeState.SpecialEffects，缺失时自动回退至 BLADESTATE Capability 序列化结果。 */
   private static List<ResourceLocation> readActiveSpecialEffects(ItemStack stack) {
      List<ResourceLocation> effects = new ArrayList<>();
      IForgeRegistry<?> registry = SpecialEffectsRegistry.REGISTRY.get();
      CompoundTag bladeState = null;
      if (stack.hasTag() && stack.getTag().contains("bladeState", 10)) {
         bladeState = stack.getTag().getCompound("bladeState");
      }
      if (bladeState == null || !bladeState.contains("SpecialEffects", 9)) {
         CompoundTag[] capTag = new CompoundTag[1];
         stack.getCapability(ItemSlashBlade.BLADESTATE).ifPresent(state -> capTag[0] = state.serializeNBT());
         if (capTag[0] != null) {
            bladeState = capTag[0];
         }
      }
      if (bladeState == null) {
         return effects;
      }
      ListTag list = bladeState.getList("SpecialEffects", 8);
      for (int i = 0; i < list.size(); i++) {
         ResourceLocation id = ResourceLocation.tryParse(list.getString(i));
         if (id != null && !effects.contains(id) && (registry == null || registry.containsKey(id))) {
            effects.add(id);
         }
      }
      return effects;
   }

   /** 读取清洗后的附魔短词条列表（按语言与 NBT 缓存，零每帧分配）。 */
   private static List<String> readCleanEnchantTexts(ItemStack stack) {
      CompoundTag tag = stack.getTag();
      String lang = safeSelectedLanguage();
      if (Objects.equals(cachedEnchantLang, lang)
         && ItemStack.matches(cachedEnchantStack, stack)
         && Objects.equals(cachedEnchantTag, tag)) {
         return cachedEnchantTexts;
      }
      Map<Enchantment, Integer> enchants = EnchantmentHelper.getEnchantments(stack);
      if (enchants.isEmpty()) {
         cachedEnchantStack = stack.copy();
         cachedEnchantTag = tag != null ? tag.copy() : null;
         cachedEnchantLang = lang;
         cachedEnchantTexts = List.of();
         return List.of();
      }
      List<Entry<Enchantment, Integer>> entries = new ArrayList<>(enchants.entrySet());
      entries.sort(Comparator.comparing(e -> e.getKey().getDescriptionId()));
      List<String> list = new ArrayList<>(entries.size());
      for (Entry<Enchantment, Integer> entry : entries) {
         String clean = stripLegacyColorCodes(entry.getKey().getFullname(entry.getValue()).getString()).trim();
         if (!clean.isEmpty()) {
            list.add(clean);
         }
      }
      cachedEnchantStack = stack.copy();
      cachedEnchantTag = tag != null ? tag.copy() : null;
      cachedEnchantLang = lang;
      cachedEnchantTexts = list;
      return list;
   }

   static String titleSubtitle(boolean blueprint) {
      return stripLegacyColorCodes(Component.translatable(blueprint
         ? "item.annihilationblade.terminus.tooltip.subtitle_blueprint"
         : "item.annihilationblade.terminus.tooltip.subtitle").getString());
   }

   static Component resolveSlashArtName(@Nullable ResourceLocation saId) {
      if (saId == null) {
         return Component.translatable("slash_art.annihilationblade.spatial_fracture");
      }
      return Component.translatable("slash_art." + saId.getNamespace() + "." + saId.getPath());
   }

   static Component resolveEffectDisplayName(ResourceLocation id) {
      return Component.translatable("se." + id.getNamespace() + "." + id.getPath());
   }

   /** 彻底剥离老式 MC § 格式化颜色码（仅作用于 Terminus 碎镜渲染，不修改原版 lang 资产）。 */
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
