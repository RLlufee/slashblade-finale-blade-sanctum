package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃·终焉 Tooltip 5.0 交互与物理事件回调总线（预留音效与外部触感扩展槽）。
 * <p>
 * 当前版本严格遵循纯视觉 0 音效规范，默认使用 {@link #NOOP} 或仅驱动视觉冲击（微震、星环脉冲、法则直爆）的桥接实现；
 * 后续接入程序化晶体碰撞声、引力潮汐低鸣与奇点吞噬音效时，只需在此接口挂接声音实现即可零侵入接入。
 */
@OnlyIn(Dist.CLIENT)
public interface TerminusTooltipFeedbackSink {
   TerminusTooltipFeedbackSink NOOP = new TerminusTooltipFeedbackSink() {
   };

   /** 光标悬停/移出碎镜时触发。 */
   default void onShardHoverChanged(TerminusShardField.Shard shard, boolean entered) {
   }

   /** 玩家按下并开始拖拽某片碎镜时触发。 */
   default void onShardGrabbed(TerminusShardField.Shard shard) {
   }

   /** 玩家松手甩出碎镜时触发（{@code speedGuiPerSec} 为甩出初速度，单位 GUI 像素/秒）。 */
   default void onShardReleased(TerminusShardField.Shard shard, float speedGuiPerSec) {
   }

   /** 两片碎镜发生刚体弹性碰撞时触发。 */
   default void onShardCollided(
      TerminusShardField.Shard a,
      TerminusShardField.Shard b,
      float contactGuiX,
      float contactGuiY,
      float impulse
   ) {
   }

   /** 碎镜高速掠过 360° 星渊外环边界时触发。 */
   default void onShardCrossedRing(TerminusShardField.Shard shard, float ringAngleRad, float speedGuiPerSec) {
   }

   /** 碎镜逼近中央黑洞事件视界触发潮汐拉扯警告时触发（仅进入阈值瞬间回调一次）。 */
   default void onShardTidalEnter(TerminusShardField.Shard shard) {
   }

   /** 碎镜被黑洞事件视界吞噬时触发；若 {@code triggerLaw} 为 true 表示命中 SA/SE 并应立即引爆对应法则全屏特效。 */
   default void onShardSwallowed(TerminusShardField.Shard shard, boolean triggerLaw) {
   }

   /** 被吞噬碎镜 1 秒后自黑洞另一侧流星喷射弹出时触发。 */
   default void onShardEjected(TerminusShardField.Shard shard) {
   }

   /** 玩家按 R 或双击空白黑洞触发全部碎镜“引力重聚复原”时触发。 */
   default void onClusterReassemble() {
   }
}
