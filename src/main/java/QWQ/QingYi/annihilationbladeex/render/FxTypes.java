package QWQ.QingYi.annihilationbladeex.render;

/**
 * 特效事件类型编号（服务端与客户端共用）。
 * <p>
 * 只允许在末尾追加新编号，已有编号不可复用或改值，否则会造成新旧版本客户端解析错乱。
 */
public final class FxTypes {
   /** 湮灭之刃 SA「空间破碎」。 */
   public static final int SPATIAL_FRACTURE = 1;
   /** 旧版无尽星空 SA「真空衰变·坍缩」（遗留过渡编号，留空不复用）。 */
   @Deprecated
   public static final int VACUUM_DECAY = 2;
   /** 魔龙夜陨 SA「神陨·宇宙夜陨降临」（持续特效）。 */
   public static final int COSMIC_DESCENT = 3;
   /** 血狱 SA「炼狱·杀戮」领域（持续特效）。 */
   public static final int BLOOD_DOMAIN = 4;
   /** 血狱领域内的闪击斩（一次性）。direction 字段携带「终点 - 起点」位移。 */
   public static final int BLOOD_DASH = 5;
   /** 血狱十印幻影剑爆破（一次性）。intParam = 剑数 | 命中延迟 << 8。 */
   public static final int BLOOD_BURST = 6;
   /** 魔龙夜陨 SA「夜陨次元斩」整体领域与终幕（持续特效）。intParam = 总斩数。 */
   public static final int JUDGEMENT_DOMAIN = 7;
   /** 夜陨次元斩单次切痕（一次性）。intParam = 斩序号，seed 低 24 位携带刀色。 */
   public static final int JUDGEMENT_CUT = 8;
   /** 魔龙夜陨 SA「鳞之卫」（一次性）。intParam = 剑数。 */
   public static final int SCALE_GUARD = 9;
   /** 萝莉刀审判（一次性）。intParam = 0 锥形（SE）/ 1 范围（SA）；entityIds = 被审判的目标。 */
   public static final int LOLI_JUDGEMENT = 10;
   // 编号 11 原为 TERMINUS_MARK（终焉印记），已移除，留空不复用。
   /** 湮灭之刃 SE「断空·瞬狱终闪」（持续特效）。 */
   public static final int DANKONG = 12;
   /** 湮灭之刃 SE「裂界·因果伤痕（神威空间扭曲处决）」（持续特效）。 */
   public static final int WORLD_RIFT = 13;
   /** 湮灭之刃 SE「因果坍缩·时空裂痕」（一次性发包 + 客户端池化合并）。 */
   public static final int CAUSALITY_COLLAPSE = 14;
   /** 湮灭之刃 SE「归墟回响·因果反噬」（受击触发：持续反噬通道 + 一次性偏折）。 */
   public static final int TERMINUS_ECHO = 15;
   // 编号 16 原为 STARLESS_JUDGEMENT（星寂裁决），已移除，留空不复用。
   // 编号 17 原为 ABYSSAL_DECREE（归墟天诏），已移除，留空不复用。
   /** 湮灭之刃 SE「幻影审判·千刃星流」（持续特效）。 */
   public static final int PHANTOM_JUDGEMENT = 18;
   /** 湮灭之刃 SE「虚无权域·万象湮灭」（持续特效）。 */
   public static final int VOID_DOMINION = 19;
   /** 无尽星空 SE「熵增蚀解」叠层全息标尺与温度读数。 */
   public static final int STELLARIS_ENTROPY_STACK = 20;
   /** 无尽星空 SE「熵增蚀解」满层热寂归零与 Voronoi 晶化瓦解。 */
   public static final int STELLARIS_HEAT_DEATH = 21;
   /** 无尽星空 SE「宇宙弦切」驻波弦网与锥形亏角双像折射。 */
   public static final int STELLARIS_STRING_CUT = 22;
   /** 无尽星空 SE「伽马霆爆」天基轨道炮预警与贯地实心光柱。 */
   public static final int STELLARIS_GAMMA_BURST = 23;
   /** 无尽星空 SE「曲率撕裂」阿库别瑞泡与双层重力漏斗领域（持续特效）。 */
   public static final int STELLARIS_CURVATURE_DOMAIN = 24;
   /** 无尽星空 SE「曲率撕裂」满层度规坍缩与解析引力透镜虫洞。 */
   public static final int STELLARIS_CURVATURE_COLLAPSE = 25;
   /** 无尽星空背后常驻「浑天仪 × 极星观测翼」（客户端保留槽位）。 */
   public static final int STELLARIS_ARMILLARY_PRESENCE = 26;
   /** 无尽星空 SA「真空衰变·坍缩」七幕天灾与测地线黑洞（持续特效）。 */
   public static final int STELLARIS_VACUUM_COLLAPSE = 27;
   /** 湮灭之刃 SA「空间破碎·万象裂隙」破界导演过场与实景超新星通道。 */
   public static final int TERMINUS_SPATIAL_FRACTURE = 28;
   /** 湮灭之刃 SE「断空·瞬狱终闪」3D 空间断面门、因果残影与真实实体剖分通道。 */
   public static final int TERMINUS_DANKONG = 29;
   /** 湮灭之刃 SE「裂界·因果伤痕（神威）」多视口奇点扭曲与活体螺旋绞拧通道。 */
   public static final int TERMINUS_WORLD_RIFT = 30;
   /** 湮灭之刃 SE「因果坍缩·时空裂痕」真 3D 悬停裂隙与异界镜廊通道。 */
   public static final int TERMINUS_CAUSALITY_COLLAPSE = 31;
   /** 湮灭之刃 SE「归墟回响·因果反噬」薄膜干涉偏折镜与因果历史倒演通道。 */
   public static final int TERMINUS_ECHO_V3 = 32;
   /** 湮灭之刃 SE「幻影审判·千刃星流」3D 棱晶剑阵与立体浮雕万刃法阵通道。 */
   public static final int TERMINUS_PHANTOM_JUDGEMENT = 33;
   /** 湮灭之刃 SE「虚无权域·万象湮灭」真实空间蓝图降维覆写与线性 HDR CRT 归零通道。 */
   public static final int TERMINUS_VOID_DOMINION = 34;
   /** 湮灭之刃常驻「断界神明环」与拔刀空间震荡通道。 */
   public static final int TERMINUS_PRESENCE = 35;
   /** 湮灭之刃跨 SE 联动共振与四维空间通道。 */
   public static final int TERMINUS_COMBO_RESONANCE = 36;

   private FxTypes() {
   }
}
