package QWQ.QingYi.annihilationbladeex.render_engine.audio;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * OpenAL {@link com.mojang.blaze3d.audio.Channel} 内部声源 ID 鸭子访问器接口（由 {@code TerminusOpenAlChannelMixin} 实现）。
 */
@OnlyIn(Dist.CLIENT)
public interface AlChannelSourceAccessor {
   int annihilationbladeex$getAlSourceId();
}
