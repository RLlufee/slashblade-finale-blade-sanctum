package qwq.qingyi.annihilationblade.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;

/**
 * 模组全量音效事件注册表（52 组：1 萝莉刀 + 9 无尽星空 + 42 湮灭之刃母带资产）。
 */
public final class ModSounds {
    public static final SoundEvent LOLI_SUCCESS = registerSound("loli_success");

    // 无尽星空星穹引擎全量外部 .ogg 听觉资产（9 组）
    public static final SoundEvent STELLARIS_VACUUM_INHALE = registerSound("stellaris_vacuum_inhale");
    public static final SoundEvent STELLARIS_GRAVITIC_BOOM = registerSound("stellaris_gravitic_boom");
    public static final SoundEvent STELLARIS_AFTERMATH_DRONE = registerSound("stellaris_aftermath_drone");
    public static final SoundEvent STELLARIS_HORIZON_SEAL = registerSound("stellaris_horizon_seal");
    public static final SoundEvent STELLARIS_CUTSCENE_SCORE = registerSound("stellaris_cutscene_score");
    public static final SoundEvent STELLARIS_CUTSCENE_WARP = registerSound("stellaris_cutscene_warp");
    public static final SoundEvent STELLARIS_CUTSCENE_BREACH = registerSound("stellaris_cutscene_breach");
    public static final SoundEvent STELLARIS_BLACKHOLE_ENTER = registerSound("stellaris_blackhole_enter");
    public static final SoundEvent STELLARIS_BLACKHOLE_INTERIOR_DRONE = registerSound("stellaris_blackhole_interior_drone");

    // 湮灭之刃全量外部 .ogg 听觉矩阵（42 组精选母带资产）
    public static final SoundEvent TERMINUS_UNSHEATHE = registerSound("terminus_unsheathe");
    public static final SoundEvent TERMINUS_SHEATHE = registerSound("terminus_sheathe");

    public static final SoundEvent TERMINUS_DANKONG_FLASH = registerSound("terminus_dankong_flash");
    public static final SoundEvent TERMINUS_DANKONG_SHEATHE_CUT = registerSound("terminus_dankong_sheathe_cut");

    public static final SoundEvent TERMINUS_WORLD_RIFT_TWIST = registerSound("terminus_world_rift_twist");
    public static final SoundEvent TERMINUS_WORLD_RIFT_SNAP = registerSound("terminus_world_rift_snap");
    public static final SoundEvent TERMINUS_WORLD_RIFT_IMPLODE = registerSound("terminus_world_rift_implode");

    public static final SoundEvent TERMINUS_CAUSALITY_RIFT_OPEN = registerSound("terminus_causality_rift_open");
    public static final SoundEvent TERMINUS_CAUSALITY_DEVOUR = registerSound("terminus_causality_devour");
    public static final SoundEvent TERMINUS_CAUSALITY_RIFT_CLOSE = registerSound("terminus_causality_rift_close");

    public static final SoundEvent TERMINUS_ECHO_DEFLECT = registerSound("terminus_echo_deflect");
    public static final SoundEvent TERMINUS_ECHO_TRACE_LOCK = registerSound("terminus_echo_trace_lock");
    public static final SoundEvent TERMINUS_ECHO_COUNTER_SLASH = registerSound("terminus_echo_counter_slash");

    public static final SoundEvent TERMINUS_JUDGEMENT_UNSHEATHE = registerSound("terminus_judgement_unsheathe");
    public static final SoundEvent TERMINUS_JUDGEMENT_LAUNCH = registerSound("terminus_judgement_launch");
    public static final SoundEvent TERMINUS_JUDGEMENT_CAGE = registerSound("terminus_judgement_cage");
    public static final SoundEvent TERMINUS_JUDGEMENT_DETONATE = registerSound("terminus_judgement_detonate");
    public static final SoundEvent TERMINUS_JUDGEMENT_SNAP = registerSound("terminus_judgement_snap");
    public static final SoundEvent TERMINUS_JUDGEMENT_RECALL = registerSound("terminus_judgement_recall");

    public static final SoundEvent TERMINUS_VOID_DOMINION_OPEN = registerSound("terminus_void_dominion_open");
    public static final SoundEvent TERMINUS_VOID_DOMINION_CATALOG = registerSound("terminus_void_dominion_catalog");
    public static final SoundEvent TERMINUS_VOID_DOMINION_SWEEP = registerSound("terminus_void_dominion_sweep");
    public static final SoundEvent TERMINUS_VOID_DOMINION_REDACT = registerSound("terminus_void_dominion_redact");
    public static final SoundEvent TERMINUS_VOID_DOMINION_COLLAPSE = registerSound("terminus_void_dominion_collapse");
    public static final SoundEvent TERMINUS_VOID_CRT_ZERO = registerSound("terminus_void_crt_zero");
    public static final SoundEvent TERMINUS_VOID_DOMINION_RESTORE = registerSound("terminus_void_dominion_restore");

    public static final SoundEvent TERMINUS_SPATIAL_CANON_CHARGE = registerSound("terminus_spatial_canon_charge");
    public static final SoundEvent TERMINUS_SPATIAL_BEAM_FIRE = registerSound("terminus_spatial_beam_fire");
    public static final SoundEvent TERMINUS_SPATIAL_SCREEN_BREAK = registerSound("terminus_spatial_screen_break");
    public static final SoundEvent TERMINUS_SPATIAL_CUTSCENE_SCORE = registerSound("terminus_spatial_cutscene_score");
    public static final SoundEvent TERMINUS_SPATIAL_ALERT_CUE = registerSound("terminus_spatial_alert_cue");
    public static final SoundEvent TERMINUS_SPATIAL_BLUEPRINT_SWEEP = registerSound("terminus_spatial_blueprint_sweep");
    public static final SoundEvent TERMINUS_SPATIAL_SOUL_SLAM = registerSound("terminus_spatial_soul_slam");
    public static final SoundEvent TERMINUS_SPATIAL_SUPERNOVA_BOOM = registerSound("terminus_spatial_supernova_boom");
    public static final SoundEvent TERMINUS_SPATIAL_AFTERMATH_DRONE = registerSound("terminus_spatial_aftermath_drone");
    public static final SoundEvent TERMINUS_SPATIAL_AFTERMATH_SEAL = registerSound("terminus_spatial_aftermath_seal");
    public static final SoundEvent TERMINUS_SPATIAL_MIRROR_CLEAVE = registerSound("terminus_spatial_mirror_cleave");
    public static final SoundEvent TERMINUS_SPATIAL_KATANA_BEAT = registerSound("terminus_spatial_katana_beat");
    public static final SoundEvent TERMINUS_SPATIAL_WALL_SHATTER = registerSound("terminus_spatial_wall_shatter");

    public static final SoundEvent TERMINUS_TESSERACT_INTERIOR_DRONE = registerSound("terminus_tesseract_interior_drone");
    public static final SoundEvent TERMINUS_TESSERACT_PORTAL_ENTER = registerSound("terminus_tesseract_portal_enter");
    public static final SoundEvent TERMINUS_TESSERACT_PORTAL_EXIT = registerSound("terminus_tesseract_portal_exit");

    private ModSounds() {
    }

    private static SoundEvent registerSound(String name) {
        Identifier id = AnnihilationBladeex.prefix(name);
        return Registry.register(
                BuiltInRegistries.SOUND_EVENT,
                id,
                SoundEvent.createVariableRangeEvent(id)
        );
    }

    public static void register() {
        // 触发静态初始化完成全部 52 组音效事件注册
    }
}
