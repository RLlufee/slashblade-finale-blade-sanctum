package qwq.qingyi.annihilationblade.render_engine;

import javax.annotation.Nullable;

/**
 * 渲染引擎通用的持续特效控制包只读契约（{@code START / UPDATE / STOP / SYNC_AGE}）。
 */
public interface EngineSustainPacket {
    int START = 0;
    int UPDATE = 1;
    int STOP = 2;
    int SYNC_AGE = 3;

    int action();

    int handle();

    int elapsed();

    int duration();

    @Nullable
    EngineEventPacket event();
}
