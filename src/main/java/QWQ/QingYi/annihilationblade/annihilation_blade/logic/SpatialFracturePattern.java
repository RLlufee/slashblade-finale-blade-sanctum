package QWQ.QingYi.annihilationblade.annihilation_blade.logic;

import net.minecraft.util.Mth;

/**
 * 湮灭之刃 3.0 终极 SA「空间破碎·万象裂隙」双端权威 600t（30.00s）时间轴契约（Step T5 重铸版）。
 * <p>
 * 服务端（{@link SpatialFractureExecutor}）与客户端导演过场/实景重铸渲染（{@code TerminusSpatialFractureFx}）
 * 严格共用同一份时间轴与位打包契约（保持 {@code ModNetwork.PROTOCOL_VERSION = "17"} 零协议破坏）：
 * <pre>
 *    0 ─  56t ( 2.80s)  Prologue 实景破界：渊蓝厚壁黑曜双环展开、4 组卡钳合拢、暗芯冰青主光束贯敌、真 3D 碎屏破界切入异空间
 *   56 ─ 136t ( 4.00s)  Act I   万象碎界·镜面裂谷：WorldCapture 真实战场折射进万千旋转碎镜，镜间冰青/洋红居合斩线弹射切碎
 *  136 ─ 220t ( 4.20s)  Act II  高维审视·碎星终焉核：原画冷蓝崩解碎星核 × 三轴黑曜铂银巨环 × 4D 超立方体高维拓扑纵缝
 *  220 ─ 310t ( 4.50s)  Act III 维度降维·现实格式化：中央深红警戒横幅 → 纯白剃刀降维波前刷写为 100% 纯黑瓷白 CAD 蓝图与 [REDACTED] 切片删档
 *  310 ─ 370t ( 3.00s)  Act IV  奇点归零·死寂四连居合：物理 CRT 纵→横压扁针尖（零色散纯白星芒）→ 0.5s 绝对死寂 → 4 拍 12fps 手绘居合劈开黑屏
 *  370 ─ 456t ( 4.30s)  Act V   碎星超新星·破镜回场：冷靛×冰青×铂银×克制洋红碎星超新星，碎镜倒卷重组砸回 Minecraft 真实战场
 *  456 ─ 524t ( 3.40s)  实景终结蓄压：天空碎裂镜穹 × 多块地形刚体浮空错位 × 520t 3D 活体预抓拍 × 518~524t 实景绝对死寂呼吸拍
 *  524 ─ 600t ( 3.80s)  终极实景碎星超新星清算（常规怪零红尸 6 块真皮肤碎解）→ 576t 无缝交接独立 30~60s 余韵 → 600t 总轴收官
 * </pre>
 */
public final class SpatialFracturePattern {
   private SpatialFracturePattern() {
   }

   // ───────────────────────────── Prologue 实景双环破界（0 ~ 56t） ─────────────────────────────
   /** 第一重渊蓝神构厚壁黑曜主炮环展开窗口。 */
   public static final int RING1_OPEN_START = 0;
   public static final int RING1_OPEN_END = 16;

   /** 第二重冰青聚能破界炮膛展开窗口。 */
   public static final int RING2_OPEN_START = 12;
   public static final int RING2_OPEN_END = 28;

   /** 双环反旋蓄能与 4 组卡钳合拢窗口（36~40t 为临界吸气顿挫）。 */
   public static final int CHARGE_START = 24;
   public static final int COMPRESS_START = 36;

   /** 暗芯空间主光束爆射 tick。 */
   public static final int BEAM_FIRE_TICK = 40;
   /** 主光束轰击爆心并触发真 3D 碎屏破界转场的 tick。 */
   public static final int BEAM_HIT_TICK = 46;
   /** 主光束持续压制结束 tick（供 OFF/旁观者实景观赏）。 */
   public static final int BEAM_HOLD_END_TICK = 68;
   /** 炮口双环优雅收束窗口。 */
   public static final int GATE_FADE_START = 62;
   public static final int GATE_FADE_END = 82;

   /** 实景碎屏破界转场完成、正式切入全屏异空间五幕过场的 tick（2.80s）。 */
   public static final int SPACE_ENTRY_TICK = 56;

   // ───────────────────────────── 五幕独立 HDR 异空间过场（56 ~ 456t，20.00s） ─────────────────────────────
   /** Act I 万象碎界·镜面裂谷 [56, 136)。 */
   public static final int ACT1_START_TICK = 56;
   /** Act II 高维审视·碎星终焉核 [136, 220)。 */
   public static final int ACT2_START_TICK = 136;
   /** Act III 中央现实格式化高危告警弹出 tick。 */
   public static final int ALERT_START_TICK = 212;
   /** Act III 维度降维·现实格式化 [220, 310)（240t 纯白剃刀扫描波前撕裂告警）。 */
   public static final int ACT3_START_TICK = 220;
   public static final int BLUEPRINT_SWEEP_TICK = 240;
   /** Act IV 奇点归零·CRT 死寂与四连居合 [310, 370)。 */
   public static final int ACT4_START_TICK = 310;
   /** Act IV 绝对死寂呼吸拍 [336, 346)（0.50s）。 */
   public static final int ACT4_SILENCE_START_TICK = 336;
   /** Act IV 四拍 12fps 日式手绘居合斩裂 [346, 370)。 */
   public static final int ACT4_SLASH_START_TICK = 346;
   /** Act V 碎星超新星·破镜回场 [370, 456)。 */
   public static final int ACT5_START_TICK = 370;
   /** 破镜回场前提前刷新 6 面 WorldCapture 的预热 tick。 */
   public static final int CAPTURE_PREWARM_TICK = 442;
   /** 导演过场结束、归还玩家自由视角的 tick（22.80s）。 */
   public static final int CUTSCENE_END_TICK = 456;

   /** 过场蓄能期服务端三次温和空间潮汐聚敌与禁锢续期拍点（防止敌群逃散并维持旁观者/OFF 档视觉高潮）。 */
   public static final int PRELUDE_PULSE_1 = 150;
   public static final int PRELUDE_PULSE_2 = 250;
   public static final int PRELUDE_PULSE_3 = 350;

   // ───────────────────────────── 实景回归高潮与终焉清算（456 ~ 600t） ─────────────────────────────
   /** 实景领域展开结束（兼容旧常量语义）。 */
   public static final int FIELD_REVEAL_END = 72;
   /** 实景空间斩线风暴起止窗口（供 OFF/旁观者及回场高潮）。 */
   public static final int STORM_START_TICK = 50;
   public static final int STORM_END_TICK = 508;
   /** 实景奇点倒卷坍缩启动 tick。 */
   public static final int COLLAPSE_START_TICK = 486;
   /** 实景临界内爆倒吸启动 tick。 */
   public static final int IMPLOSION_START_TICK = 508;
   /** 实景绝对死寂呼吸拍起点 [518, 524)（0.30s）。 */
   public static final int SILENCE_START_TICK = 518;
   /** 终结前 4 tick 广播待处决活体列表供客户端静默 3D 预抓拍。 */
   public static final int SHATTER_PRECAPTURE_TICK = 520;
   /** 终极实景碎星超新星爆轰与服务端终焉静默处决同步引爆 tick（26.20s）。 */
   public static final int DETONATE_TICK = 524;
   /** 爆炸冲击波球壳主扩散时长（tick）。 */
   public static final int SHOCK_DURATION = 34;
   /** 576t 无缝交接天穹裂隙/悬浮碎镜/深渊地疤至独立 30~60s 余韵（28.80s）。 */
   public static final int AFTERMATH_HANDOFF_TICK = 576;
   /** 双端 SA 权威总寿命（600 tick = 30.00 秒）。 */
   public static final int TOTAL_LIFETIME = 600;

   /** 实景终幕单次预抓拍 3D 活体碎解上限（安全远低于 FxEventPacket.MAX_ENTITIES = 256）。 */
   public static final int MAX_SHATTER_VICTIMS = 48;
   /** 终结清算广播实体 ID 上限（供客户端对 3D 切片外的远距目标同步静默红尸并爆发晶裂粒子）。 */
   public static final int MAX_EXECUTED_BROADCAST = 128;
   /** 3.0 权威全域水平打击半径默认值（与无尽星空 SA 64 格与碎裂天穹覆盖尺度对齐）。 */
   public static final double DEFAULT_DOMAIN_RADIUS = 64.0;
   /** 全域垂直打击半高（覆盖碎裂天穹下方高低空全部空中与地面目标）。 */
   public static final double DOMAIN_HALF_HEIGHT = 64.0;

   // ───────────────────────────── 网络事件种类与位打包（协议 "17" 零破坏） ─────────────────────────────
   public static final int KIND_START = 0;
   public static final int KIND_PRECAPTURE = 1;
   public static final int KIND_DETONATE = 2;
   public static final int KIND_PULSE = 3;

   /**
    * 打包 {@code FxEventPacket.intParam}：
    * <ul>
    *   <li>bits 0..3：事件种类（{@link #KIND_START} / {@link #KIND_PRECAPTURE} / {@link #KIND_DETONATE} / {@link #KIND_PULSE}）；</li>
    *   <li>bits 4..11：配置空间斩线数量（0..255）；</li>
    *   <li>bits 12..19：视觉倍率 × 10（2..25，0 回退 1.0）。</li>
    * </ul>
    */
   public static int packIntParam(int kind, int slashCount, float visualScale) {
      int k = kind & 0xF;
      int slashes = Mth.clamp(slashCount, 0, 255);
      int tenths = Mth.clamp(Math.round(visualScale * 10.0F), 2, 25);
      return k | (slashes << 4) | (tenths << 12);
   }

   public static int unpackKind(int intParam) {
      return intParam & 0xF;
   }

   public static int unpackSlashCount(int intParam) {
      return (intParam >>> 4) & 0xFF;
   }

   public static float unpackVisualScale(int intParam, float fallbackScale) {
      int tenths = (intParam >>> 12) & 0xFF;
      return tenths <= 0 ? Mth.clamp(fallbackScale, 0.25F, 2.5F) : Mth.clamp(tenths / 10.0F, 0.25F, 2.5F);
   }

   /** 打包待清算实体元数据至 {@code targetTicks}：bit 0 = Boss 死亡保护，bits 1..15 = 身高(cm)。 */
   public static int packVictimMeta(boolean preserveBossDeath, float heightMeters) {
      int cm = Mth.clamp(Math.round(heightMeters * 100.0F), 40, 2000);
      return (preserveBossDeath ? 1 : 0) | (cm << 1);
   }

   public static boolean unpackVictimIsBoss(int packed) {
      return (packed & 1) != 0;
   }

   public static float unpackVictimHeightMeters(int packed) {
      int cm = (packed >>> 1) & 0x7FFF;
      return cm <= 0 ? 1.8F : Mth.clamp(cm / 100.0F, 0.4F, 20.0F);
   }
}
