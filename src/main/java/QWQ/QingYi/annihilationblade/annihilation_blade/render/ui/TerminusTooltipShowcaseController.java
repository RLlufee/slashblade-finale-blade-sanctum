package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃掌中终焉档案终端交互编排器（Step T1）：
 * <ul>
 *   <li><b>零 GC 64 槽命中框表</b>：覆盖 SA、权能、攻击力、三项刀体记录、全部动态 SE 芯片、附魔、棱镜观测舱与蓝图切态徽章；</li>
 *   <li><b>6 SE 因果联动图谱</b>：悬停任意 SE 芯片时高亮显示与之存在战斗联动的关联芯片与发光因果连线；</li>
 *   <li><b>1 SA + 6 SE 全屏微缩法则演示状态机</b>（纯视觉 0 UI 音效，只读绝不触碰 NBT）。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusTooltipShowcaseController {
   public static final TerminusTooltipShowcaseController INSTANCE = new TerminusTooltipShowcaseController();

   private static final int MAX_HIT_ENTRIES = 64;
   private static final float CAST_DEBOUNCE_SEC = 0.14F;

   public static final int RGB_VOID_PURPLE = 0x6E3BFF;
   public static final int RGB_RIFT_MAGENTA = 0xE838C8;
   public static final int RGB_SPACE_CYAN = 0x38E8FF;
   public static final int RGB_STAR_BLUE = 0x2878FF;
   public static final int RGB_PORCELAIN = 0xF5FAFF;

   public enum HitKind {
      SA,
      TAG,
      STAT,
      SE,
      ENCHANT,
      BLUEPRINT_TOGGLE,
      GAZE_TOGGLE
   }

   /** 1 SA + 6 SE 微缩法则演示类型，shaderCode 直接映射至 ab_tooltip_blackhole / ab_tooltip_law_post / ab_tooltip_overlay。 */
   public enum LawType {
      NONE(0, 0.0F, "", RGB_SPACE_CYAN),
      SPATIAL_FRACTURE(1, 2.60F, "spatial_fracture", RGB_RIFT_MAGENTA),
      DANKONG(2, 1.95F, "dankong", RGB_SPACE_CYAN),
      WORLD_RIFT(3, 2.25F, "world_rift", RGB_VOID_PURPLE),
      CAUSALITY_COLLAPSE(4, 2.30F, "causality_collapse", RGB_STAR_BLUE),
      TERMINUS_ECHO(5, 2.15F, "terminus_echo", RGB_SPACE_CYAN),
      PHANTOM_JUDGEMENT(6, 2.35F, "phantom_judgement", RGB_VOID_PURPLE),
      VOID_DOMINION(7, 2.75F, "void_dominion", RGB_PORCELAIN);

      public final int shaderCode;
      public final float durationSec;
      public final String slug;
      public final int accentRgb;

      LawType(int shaderCode, float durationSec, String slug, int accentRgb) {
         this.shaderCode = shaderCode;
         this.durationSec = durationSec;
         this.slug = slug;
         this.accentRgb = accentRgb;
      }

      public static LawType fromId(@Nullable ResourceLocation id) {
         if (id == null) {
            return SPATIAL_FRACTURE;
         }
         return switch (id.getPath()) {
            case "spatial_fracture" -> SPATIAL_FRACTURE;
            case "dankong" -> DANKONG;
            case "world_rift" -> WORLD_RIFT;
            case "causality_collapse" -> CAUSALITY_COLLAPSE;
            case "terminus_echo" -> TERMINUS_ECHO;
            case "phantom_judgement" -> PHANTOM_JUDGEMENT;
            case "void_dominion" -> VOID_DOMINION;
            default -> CAUSALITY_COLLAPSE;
         };
      }
   }

   /** 供控制器在法则演出关键拍点回调水波、镜片冲量与棱镜震颤的接口。 */
   public interface StageCallback {
      void pushRipple(float guiX, float guiY, float strength);

      void addSealImpulse(float velImpulse);

      void triggerPrismPulse(float strength);

      void triggerBlueprintSweep();
   }

   /** 预分配 0-GC 命中区条目。 */
   public static final class HitEntry {
      HitKind kind = HitKind.TAG;
      boolean circle;
      float x;
      float y;
      float w;
      float h;
      String id = "";
      String label = "";
      int accentRgb = RGB_SPACE_CYAN;
      @Nullable String noteKey;
      @Nullable ResourceLocation effectId;
      LawType lawType = LawType.NONE;

      void setRect(
         float x, float y, float w, float h,
         HitKind kind, String id, String label, int accentRgb,
         @Nullable String noteKey, @Nullable ResourceLocation effectId, LawType lawType
      ) {
         this.circle = false;
         this.x = x;
         this.y = y;
         this.w = w;
         this.h = h;
         this.kind = kind;
         this.id = id;
         this.label = label;
         this.accentRgb = accentRgb;
         this.noteKey = noteKey;
         this.effectId = effectId;
         this.lawType = lawType;
      }

      void setCircle(float cx, float cy, float radius, String id, String label, int accentRgb) {
         this.circle = true;
         this.x = cx;
         this.y = cy;
         this.w = radius;
         this.h = radius;
         this.kind = HitKind.GAZE_TOGGLE;
         this.id = id;
         this.label = label;
         this.accentRgb = accentRgb;
         this.noteKey = "item.annihilationblade.terminus.tooltip.rift.hint";
         this.effectId = null;
         this.lawType = LawType.NONE;
      }

      boolean contains(float mx, float my) {
         if (this.circle) {
            float dx = mx - this.x;
            float dy = my - this.y;
            return dx * dx + dy * dy <= this.w * this.w;
         }
         return mx >= this.x && mx <= this.x + this.w && my >= this.y && my <= this.y + this.h;
      }

      public float centerX() {
         return this.circle ? this.x : (this.x + this.w * 0.5F);
      }

      public float centerY() {
         return this.circle ? this.y : (this.y + this.h * 0.5F);
      }

      public HitKind kind() {
         return this.kind;
      }

      public String id() {
         return this.id;
      }

      public String label() {
         return this.label;
      }

      public int accentRgb() {
         return this.accentRgb;
      }

      public LawType lawType() {
         return this.lawType;
      }

      @Nullable
      public String noteKey() {
         return this.noteKey;
      }
   }

   /** 不可变每帧展示快照，直接传递给 TerminusLiquidGlassPass 与渲染器。 */
   public record ShowcaseState(
      LawType activeLaw,
      float progress,
      float intensity,
      float seed,
      float originGuiX,
      float originGuiY,
      float dirX,
      float dirY,
      @Nullable HitEntry hoveredEntry
   ) {
      public static final ShowcaseState IDLE = new ShowcaseState(LawType.NONE, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.7071F, 0.7071F, null);

      public boolean isLawActive() {
         return this.activeLaw != LawType.NONE && this.intensity > 0.002F;
      }
   }

   private final HitEntry[] hitPool = new HitEntry[MAX_HIT_ENTRIES];
   private int hitCount;

   private LawType activeLaw = LawType.NONE;
   private float lawElapsed;
   private float lawSeed = 1.0F;
   private float originGuiX;
   private float originGuiY;
   private float dirX = 0.7071F;
   private float dirY = 0.7071F;
   private boolean beatTriggered;
   private float lastCastClock = -10.0F;
   private float clockSec;
   @Nullable
   private HitEntry hoveredEntry;

   private TerminusTooltipShowcaseController() {
      for (int i = 0; i < MAX_HIT_ENTRIES; i++) {
         this.hitPool[i] = new HitEntry();
      }
   }

   public void beginHitCollection() {
      this.hitCount = 0;
   }

   public void registerRect(
      float x, float y, float w, float h,
      HitKind kind, String id, String label, int accentRgb,
      @Nullable String noteKey, @Nullable ResourceLocation effectId, LawType lawType
   ) {
      if (this.hitCount >= MAX_HIT_ENTRIES) {
         return;
      }
      this.hitPool[this.hitCount++].setRect(x, y, w, h, kind, id, label, accentRgb, noteKey, effectId, lawType);
   }

   public void registerPod(float cx, float cy, float radius) {
      if (this.hitCount >= MAX_HIT_ENTRIES) {
         return;
      }
      String label = Component.translatable("item.annihilationblade.terminus.tooltip.rift.label").getString();
      this.hitPool[this.hitCount++].setCircle(cx, cy, radius, "terminus_gaze", label, RGB_SPACE_CYAN);
   }

   public void tick(float dtSec, float mouseGuiX, float mouseGuiY, @Nullable StageCallback cb) {
      this.clockSec += dtSec;
      this.hoveredEntry = this.hitTest(mouseGuiX, mouseGuiY);

      if (this.activeLaw != LawType.NONE) {
         this.lawElapsed += dtSec;
         float dur = Math.max(0.4F, this.activeLaw.durationSec);
         float prog = this.lawElapsed / dur;
         if (!this.beatTriggered && prog >= 0.48F && cb != null) {
            this.beatTriggered = true;
            cb.pushRipple(this.originGuiX, this.originGuiY, 1.05F);
            cb.triggerPrismPulse(1.0F);
            cb.addSealImpulse(this.activeLaw == LawType.VOID_DOMINION ? -3.4F : 2.8F);
         }
         if (prog >= 1.0F) {
            this.activeLaw = LawType.NONE;
            this.lawElapsed = 0.0F;
            this.beatTriggered = false;
         }
      }
   }

   @Nullable
   public HitEntry hitTest(float mouseGuiX, float mouseGuiY) {
      for (int i = this.hitCount - 1; i >= 0; i--) {
         if (this.hitPool[i].contains(mouseGuiX, mouseGuiY)) {
            return this.hitPool[i];
         }
      }
      return null;
   }

   /** 触发指定微缩法则演示（用于点击 SA/SE 芯片或调试指令）。 */
   public boolean triggerLaw(LawType law, float originX, float originY, @Nullable StageCallback cb) {
      if (law == null || law == LawType.NONE) {
         return false;
      }
      if (this.clockSec - this.lastCastClock < CAST_DEBOUNCE_SEC && this.activeLaw == law) {
         return false;
      }
      this.lastCastClock = this.clockSec;
      this.activeLaw = law;
      this.lawElapsed = 0.0F;
      this.lawSeed = (this.lawSeed * 1.618034F + 0.731F) % 97.0F;
      this.originGuiX = originX;
      this.originGuiY = originY;
      float ang = this.lawSeed * 1.13F;
      this.dirX = Mth.cos(ang);
      this.dirY = Mth.sin(ang);
      this.beatTriggered = false;
      if (cb != null) {
         cb.pushRipple(originX, originY, 0.92F);
         cb.addSealImpulse(1.9F);
         cb.triggerPrismPulse(0.75F);
         if (law == LawType.VOID_DOMINION) {
            cb.triggerBlueprintSweep();
         }
      }
      return true;
   }

   public void stopLaw() {
      this.activeLaw = LawType.NONE;
      this.lawElapsed = 0.0F;
      this.beatTriggered = false;
   }

   public void reset() {
      this.stopLaw();
      this.hitCount = 0;
      this.hoveredEntry = null;
   }

   public ShowcaseState snapshot() {
      if (this.activeLaw == LawType.NONE) {
         return new ShowcaseState(LawType.NONE, 0.0F, 0.0F, this.lawSeed, this.originGuiX, this.originGuiY, this.dirX, this.dirY, this.hoveredEntry);
      }
      float prog = Mth.clamp(this.lawElapsed / Math.max(0.4F, this.activeLaw.durationSec), 0.0F, 1.0F);
      float fadeIn = Mth.clamp(prog / 0.10F, 0.0F, 1.0F);
      float fadeOut = Mth.clamp((1.0F - prog) / 0.14F, 0.0F, 1.0F);
      float intensity = fadeIn * fadeOut;
      return new ShowcaseState(
         this.activeLaw, prog, intensity, this.lawSeed,
         this.originGuiX, this.originGuiY, this.dirX, this.dirY,
         this.hoveredEntry
      );
   }

   /**
    * 查询 6 SE 因果联动图谱：判断两个技能（按 LawType）是否存在官方联动共振关系。
    * <ul>
    *   <li>断空 ↔ 裂界·神威（群体残骸拧杀联动）；</li>
    *   <li>断空 ↔ 归墟回响（空间反击斩联动）；</li>
    *   <li>因果坍缩 ↔ 归墟回响（裂隙多段穿斩）；</li>
    *   <li>因果坍缩 ↔ 幻影审判（八方裂隙齐射千刃）；</li>
    *   <li>虚无权域 ↔ 其余全部 SE（领域内蓝图覆写变体）。</li>
    * </ul>
    */
   public static boolean areLawsLinked(LawType a, LawType b) {
      if (a == LawType.NONE || b == LawType.NONE || a == b) {
         return false;
      }
      if (a == LawType.VOID_DOMINION || b == LawType.VOID_DOMINION) {
         return a != LawType.SPATIAL_FRACTURE && b != LawType.SPATIAL_FRACTURE;
      }
      if ((a == LawType.DANKONG && (b == LawType.WORLD_RIFT || b == LawType.TERMINUS_ECHO))
         || (b == LawType.DANKONG && (a == LawType.WORLD_RIFT || a == LawType.TERMINUS_ECHO))) {
         return true;
      }
      return (a == LawType.CAUSALITY_COLLAPSE && (b == LawType.TERMINUS_ECHO || b == LawType.PHANTOM_JUDGEMENT))
         || (b == LawType.CAUSALITY_COLLAPSE && (a == LawType.TERMINUS_ECHO || a == LawType.PHANTOM_JUDGEMENT));
   }

   /** 收集当前悬停技能对应的全部关联芯片条目（用于渲染发光因果连线与底栏共振提示）。 */
   public List<HitEntry> collectLinkedEntries(@Nullable HitEntry focus) {
      if (focus == null || focus.lawType == LawType.NONE) {
         return List.of();
      }
      List<HitEntry> result = new ArrayList<>(6);
      for (int i = 0; i < this.hitCount; i++) {
         HitEntry candidate = this.hitPool[i];
         if (candidate != focus && candidate.kind == HitKind.SE && areLawsLinked(focus.lawType, candidate.lawType)) {
            result.add(candidate);
         }
      }
      return result;
   }

   /** 生成底部读数微胶囊文案（严格面向玩家，零版本号/零开发代号）。 */
   public Component resolveReadoutText(boolean pinned, boolean blueprintMode, float pinProgress) {
      HitEntry hovered = this.hoveredEntry;
      if (hovered != null) {
         if (hovered.kind == HitKind.SE || hovered.kind == HitKind.SA) {
            String key = hovered.lawType != LawType.NONE
               ? ("item.annihilationblade.terminus.tooltip.law." + hovered.lawType.slug)
               : "item.annihilationblade.terminus.tooltip.law.generic";
            List<HitEntry> linked = this.collectLinkedEntries(hovered);
            if (!linked.isEmpty()) {
               StringBuilder sb = new StringBuilder(Component.translatable("item.annihilationblade.terminus.tooltip.linkage_prefix").getString());
               int shown = Math.min(linked.size(), 3);
               for (int i = 0; i < shown; i++) {
                  if (i > 0) {
                     sb.append(" · ");
                  }
                  sb.append(linked.get(i).label);
               }
               if (linked.size() > shown) {
                  sb.append(" +").append(linked.size() - shown);
               }
               return Component.literal(sb.toString());
            }
            return Component.translatable(key);
         }
         if (hovered.noteKey != null) {
            return Component.translatable(hovered.noteKey);
         }
      }
      if (pinned) {
         return Component.translatable("item.annihilationblade.terminus.tooltip.hint.pinned");
      }
      return Component.translatable("item.annihilationblade.terminus.tooltip.hint.charge");
   }

   public String statusTag() {
      return this.activeLaw == LawType.NONE ? "IDLE" : this.activeLaw.name();
   }
}
