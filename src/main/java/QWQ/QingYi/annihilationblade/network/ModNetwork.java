package QWQ.QingYi.annihilationblade.network;

import QWQ.QingYi.annihilationblade.blood_prison.network.BloodPrisonDomainPacket;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.render.network.FxSustainPacket;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ModNetwork {
   /**
    * 2：新增通用特效事件包 FxEventPacket；3：新增持续特效通道 FxSustainPacket；
    * 4：新增特效类型 COSMIC_DESCENT（旧客户端无法识别，且服务端已不再发送对应粒子）；
    * 5：新增血狱特效 BLOOD_DOMAIN / BLOOD_DASH / BLOOD_BURST，魔龙夜陨常驻光环改为客户端绘制；
    * 6：新增 JUDGEMENT_DOMAIN / JUDGEMENT_CUT / SCALE_GUARD / LOLI_JUDGEMENT；
    * 7：迁移湮灭之刃全部 SE 至专属渲染器；
    * 8：移除已废弃的 TERMINUS_MARK（11）与 ABYSSAL_DECREE（17）特效事件；
    * 9：重构幻影审判（PHANTOM_JUDGEMENT）为千刃星流五幕多机位同步协议；
    * 10：虚无权域改为持续阶段同步，并为关联目标附带处决 tick；
    * 11：裂界重制为万花筒神威双模式持续同步协议（独立单链跳跃 + 断空联动残骸扭杀）；
    * 12：因果坍缩重制为多点局部 UV 错位因果裂痕协议（量化逐目标 3D 坐标 + 客户端池化合并，支持神威双模式联动与独立空挥）；
    * 13：归墟回响重制为受击因果反噬协议（偏折镜、因果溯源、玩家虚影同步处决与轻量环境偏折）；
    * 14：移除已废弃的 STARLESS_JUDGEMENT（16）特效事件与 fx_starless_scene 着色器；
    * 15：因果坍缩槽位 14 新增 mode=3（CAUSALITY_MODE_DEVOUR）裂隙核心吞噬绞杀同步包（支持客户端 3D 躯壳潮汐撕裂吸入演出）；
    * 16：新增断空位移开关 S2C 权威回执包（DankongBlinkModeSyncPacket），并扩容裂界神威 intParam 跳序号/最大链长位宽至 7-bit（0..127）。
    * 17：无尽星空 公共底座重构——移除高危 C 键包 InfinityStellarisAiRestorePacket，新增曲率撕裂 S2C 权威回执包 CurvatureRuptureSyncPacket，预留 FxTypes 20..27 星穹引擎编号。
    * 18：新增 SaCutsceneSkipPacket（C2S 跳过奥义 SA 过场）与 FxSustainPacket.SYNC_AGE（S2C 快进持续特效时间轴）。
    * 19：新增 NightfallAscensionPacket（S2C 广播魔龙夜陨 Z 键形态切换演出），扩展 SaCutsceneSkipPacket 槽位 2。
    * 新旧版本客户端/服务端互相拒绝连接，避免解析错乱或特效缺失。
    */
   private static final String PROTOCOL_VERSION = "19";
   private static int messageId;
   public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
      ResourceLocation.fromNamespaceAndPath("annihilationblade", "main"), () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals
   );

   private ModNetwork() {
   }

   public static void register() {
      CHANNEL.registerMessage(
         messageId++,
         BloodPrisonDomainPacket.class,
         BloodPrisonDomainPacket::encode,
         BloodPrisonDomainPacket::decode,
         BloodPrisonDomainPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         messageId++,
         DankongBlinkModePacket.class,
         DankongBlinkModePacket::encode,
         DankongBlinkModePacket::decode,
         DankongBlinkModePacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         messageId++,
         InfinityStellarisAiErasurePacket.class,
         InfinityStellarisAiErasurePacket::encode,
         InfinityStellarisAiErasurePacket::decode,
         InfinityStellarisAiErasurePacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         messageId++,
         CurvatureRuptureSyncPacket.class,
         CurvatureRuptureSyncPacket::encode,
         CurvatureRuptureSyncPacket::decode,
         CurvatureRuptureSyncPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         messageId++,
         NightfallDragonModeSwitchPacket.class,
         NightfallDragonModeSwitchPacket::encode,
         NightfallDragonModeSwitchPacket::decode,
         NightfallDragonModeSwitchPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         messageId++,
         FxEventPacket.class,
         FxEventPacket::encode,
         FxEventPacket::decode,
         FxEventPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         messageId++,
         FxSustainPacket.class,
         FxSustainPacket::encode,
         FxSustainPacket::decode,
         FxSustainPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         messageId++,
         DankongBlinkModeSyncPacket.class,
         DankongBlinkModeSyncPacket::encode,
         DankongBlinkModeSyncPacket::decode,
         DankongBlinkModeSyncPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         messageId++,
         SaCutsceneSkipPacket.class,
         SaCutsceneSkipPacket::encode,
         SaCutsceneSkipPacket::decode,
         SaCutsceneSkipPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         messageId++,
         NightfallAscensionPacket.class,
         NightfallAscensionPacket::encode,
         NightfallAscensionPacket::decode,
         NightfallAscensionPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
   }

   public static void sendSaCutsceneSkip(int saType) {
      CHANNEL.sendToServer(new SaCutsceneSkipPacket(saType));
   }

   public static void sendNightfallAscension(ServerPlayer caster, String fromForm, String toForm, boolean fastPace) {
      double x = caster.getX();
      double y = caster.getY();
      double z = caster.getZ();
      NightfallAscensionPacket packet = new NightfallAscensionPacket(
         caster.getId(),
         NightfallAscensionPacket.encodeForm(fromForm),
         NightfallAscensionPacket.encodeForm(toForm),
         fastPace,
         x,
         y,
         z
      );
      CHANNEL.send(
         PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(x, y, z, 64.0D, caster.level().dimension())),
         packet
      );
   }

   public static void sendBloodPrisonDomain(ServerPlayer player, int durationTicks) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new BloodPrisonDomainPacket(durationTicks));
   }

   public static void sendDankongBlinkModeSync(ServerPlayer player, boolean enabled, boolean showMessage) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new DankongBlinkModeSyncPacket(enabled, showMessage));
   }

   public static void sendCurvatureRuptureSync(ServerPlayer player, boolean enabled, boolean showMessage) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new CurvatureRuptureSyncPacket(enabled, showMessage));
   }
}
