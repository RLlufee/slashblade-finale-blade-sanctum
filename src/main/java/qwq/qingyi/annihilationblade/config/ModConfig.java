package qwq.qingyi.annihilationblade.config;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.TranslatableEnum;

/**
 * 模组 3.0 全量配置中心（基于 ForgeConfigApiPort 的 {@link ModConfigSpec} TOML 双配置体系）。
 * <p>
 * <ul>
 *   <li>完整保留 {@code COMMON} / {@code CLIENT} 层级结构、{@code SpecSupplier} 延迟防 NPE 封装与 {@code getValue()} 兼容读取；</li>
 *   <li>全部 23 个配置分组与 215 项配置均显式绑定 {@code config.annihilationbladeex.<section>[.<key>]} 嵌套翻译键；</li>
 *   <li>全部 7 个配置枚举均实现 {@link TranslatableEnum}，在 ModMenu / {@code ConfigurationScreen} 中完整本地化显示；</li>
 *   <li>保留 {@code ClientTooltips#enableNightfallDragonRenderer} 与旧版配置键兼容字段。</li>
 * </ul>
 */
public final class ModConfig {
    private static final String CONFIG_KEY_PREFIX = "config.annihilationbladeex.";

    private static final ModConfigSpec.Builder COMMON_BUILDER = new ModConfigSpec.Builder();
    private static final ModConfigSpec.Builder CLIENT_BUILDER = new ModConfigSpec.Builder();

    private interface SpecSupplier {
        ModConfigSpec getSpec();
    }

    private static final SpecSupplier COMMON_SPEC_REF = ModConfig::getCommonSpec;
    private static final SpecSupplier CLIENT_SPEC_REF = ModConfig::getClientSpec;

    public static final Common COMMON = new Common(COMMON_BUILDER);
    public static final ModConfigSpec COMMON_SPEC = COMMON_BUILDER.build();

    public static final Client CLIENT = new Client(CLIENT_BUILDER);
    public static final ModConfigSpec CLIENT_SPEC = CLIENT_BUILDER.build();

    private static ModConfigSpec getCommonSpec() {
        return COMMON_SPEC;
    }

    private static ModConfigSpec getClientSpec() {
        return CLIENT_SPEC;
    }

    private ModConfig() {
    }

    public static final class Common {
        public final AnnihilationBlade annihilationBlade;
        public final BloodPrison bloodPrison;
        public final InfinityStellaris infinityStellaris;
        public final NightfallDragon nightfallDragon;
        public final LoliBlade loliBlade;

        // 扁平快捷别名（直接指向对应子分组实例）
        public final SpatialFracture spatialFracture;
        public final Dankong dankong;
        public final WorldRift worldRift;
        public final TerminusEcho terminusEcho;
        public final VoidDominion voidDominion;
        public final CausalityCollapse causalityCollapse;
        public final PhantomJudgement phantomJudgement;
        public final Domain bloodPrisonDomain;
        public final PhantomBurst bloodPrisonPhantomBurst;
        public final EntropyDissolutionConfig entropyDissolution;
        public final CosmicStringCutConfig cosmicStringCut;
        public final GammaThunderburstConfig gammaThunderburst;
        public final CurvatureRuptureConfig curvatureRupture;
        public final VacuumDecayConfig vacuumDecay;

        private Common(ModConfigSpec.Builder builder) {
            this.annihilationBlade = new AnnihilationBlade(builder);
            this.bloodPrison = new BloodPrison(builder);
            this.infinityStellaris = new InfinityStellaris(builder);
            this.nightfallDragon = new NightfallDragon(builder);
            this.loliBlade = new LoliBlade(builder);

            this.spatialFracture = this.annihilationBlade.spatialFracture;
            this.dankong = this.annihilationBlade.dankong;
            this.worldRift = this.annihilationBlade.worldRift;
            this.terminusEcho = this.annihilationBlade.terminusEcho;
            this.voidDominion = this.annihilationBlade.voidDominion;
            this.causalityCollapse = this.annihilationBlade.causalityCollapse;
            this.phantomJudgement = this.annihilationBlade.phantomJudgement;
            this.bloodPrisonDomain = this.bloodPrison.domain;
            this.bloodPrisonPhantomBurst = this.bloodPrison.phantomBurst;
            this.entropyDissolution = this.infinityStellaris.entropyDissolution;
            this.cosmicStringCut = this.infinityStellaris.cosmicStringCut;
            this.gammaThunderburst = this.infinityStellaris.gammaThunderburst;
            this.curvatureRupture = this.infinityStellaris.curvatureRupture;
            this.vacuumDecay = this.infinityStellaris.vacuumDecay;
        }
    }

    public static final class Client {
        public final ClientTooltips clientTooltips;
        public final ClientRenderer clientRenderer;
        public final StellarisEngine stellarisEngine;
        public final TerminusEngine terminusEngine;

        private Client(ModConfigSpec.Builder builder) {
            this.clientTooltips = new ClientTooltips(builder);
            this.clientRenderer = new ClientRenderer(builder);
            this.stellarisEngine = new StellarisEngine(builder);
            this.terminusEngine = new TerminusEngine(builder);
        }
    }

    // ==================== 3.0 客户端枚举 ====================

    /** 星穹渲染引擎画质预设枚举。 */
    public enum StellarisQualityPreset implements TranslatableEnum {
        FALLBACK("config.annihilationbladeex.stellaris_engine.quality.fallback"),
        BALANCED("config.annihilationbladeex.stellaris_engine.quality.balanced"),
        CINEMATIC("config.annihilationbladeex.stellaris_engine.quality.cinematic"),
        ULTIMATE("config.annihilationbladeex.stellaris_engine.quality.ultimate");

        private final String translationKey;

        StellarisQualityPreset(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return this.translationKey;
        }

        @Override
        public Component getTranslatedName() {
            return Component.translatable(this.translationKey);
        }
    }

    /** 12fps 冲击帧光敏安全档位枚举（默认 SAFE）。 */
    public enum ImpactFrameMode implements TranslatableEnum {
        OFF("config.annihilationbladeex.stellaris_engine.impact_frames.off"),
        SAFE("config.annihilationbladeex.stellaris_engine.impact_frames.safe"),
        FULL("config.annihilationbladeex.stellaris_engine.impact_frames.full");

        private final String translationKey;

        ImpactFrameMode(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return this.translationKey;
        }

        @Override
        public Component getTranslatedName() {
            return Component.translatable(this.translationKey);
        }
    }

    /** 无尽星空 SA「真空衰变·坍缩」导演过场模式。 */
    public enum SaCinematicMode implements TranslatableEnum {
        OFF("config.annihilationbladeex.stellaris_engine.sa_cinematic.off"),
        EPIC_9S("config.annihilationbladeex.stellaris_engine.sa_cinematic.epic_9s"),
        SPACE_ONLY_9S("config.annihilationbladeex.stellaris_engine.sa_cinematic.space_only_9s");

        private final String translationKey;

        SaCinematicMode(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return this.translationKey;
        }

        @Override
        public Component getTranslatedName() {
            return Component.translatable(this.translationKey);
        }
    }

    /** 第一人称护手双法阵环显示模式。 */
    public enum FirstPersonGuardRingMode implements TranslatableEnum {
        REFINED("config.annihilationbladeex.stellaris_engine.guard_ring.refined"),
        HIDDEN("config.annihilationbladeex.stellaris_engine.guard_ring.hidden");

        private final String translationKey;

        FirstPersonGuardRingMode(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return this.translationKey;
        }

        @Override
        public Component getTranslatedName() {
            return Component.translatable(this.translationKey);
        }
    }

    /** 无尽星空观测终端 Tooltip 视觉风格枚举。 */
    public enum TooltipVisualStyle implements TranslatableEnum {
        LIQUID_GLASS_STAR_MAP("config.annihilationbladeex.stellaris_engine.tooltip_style.liquid_glass_star_map"),
        LIQUID_GLASS_PURE("config.annihilationbladeex.stellaris_engine.tooltip_style.liquid_glass_pure"),
        CLASSIC_ASTRAL("config.annihilationbladeex.stellaris_engine.tooltip_style.classic_astral");

        private final String translationKey;

        TooltipVisualStyle(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return this.translationKey;
        }

        @Override
        public Component getTranslatedName() {
            return Component.translatable(this.translationKey);
        }
    }

    /** 湮灭之刃 SA「空间破碎·万象裂隙」导演过场模式。 */
    public enum TerminusSaCinematicMode implements TranslatableEnum {
        OFF("config.annihilationbladeex.terminus_engine.sa_cinematic.off"),
        EPIC_HYBRID("config.annihilationbladeex.terminus_engine.sa_cinematic.epic_hybrid"),
        SPACE_ONLY("config.annihilationbladeex.terminus_engine.sa_cinematic.space_only");

        private final String translationKey;

        TerminusSaCinematicMode(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return this.translationKey;
        }

        @Override
        public Component getTranslatedName() {
            return Component.translatable(this.translationKey);
        }
    }

    /** 湮灭之刃交互式黑洞碎镜 Tooltip 视觉风格枚举。 */
    public enum TerminusTooltipStyle implements TranslatableEnum {
        PRISM_LIQUID_GLASS("config.annihilationbladeex.terminus_engine.tooltip_style.prism_liquid_glass"),
        BLUEPRINT_ARCHIVE("config.annihilationbladeex.terminus_engine.tooltip_style.blueprint_archive"),
        CLASSIC_VOID("config.annihilationbladeex.terminus_engine.tooltip_style.classic_void");

        private final String translationKey;

        TerminusTooltipStyle(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return this.translationKey;
        }

        @Override
        public Component getTranslatedName() {
            return Component.translatable(this.translationKey);
        }
    }

    // ==================== 客户端配置节 ====================

    public static final class ClientTooltips {
        private static final String SECTION = "client_tooltips";
        public final BooleanEntry enableAnnihilationBladeRenderer;
        public final BooleanEntry enableInfinityStellarisRenderer;
        public final BooleanEntry enableNightfallDragonRenderer;

        private ClientTooltips(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "client_tooltips", "客户端专属 Tooltip 特效渲染开关");
            this.enableAnnihilationBladeRenderer = boolValue(builder, CLIENT_SPEC_REF, SECTION, "enable_annihilation_blade_renderer", true, "是否启用湮灭之刃自定义 Tooltip 渲染器");
            this.enableInfinityStellarisRenderer = boolValue(builder, CLIENT_SPEC_REF, SECTION, "enable_infinity_stellaris_renderer", true, "是否启用无尽星空自定义 Tooltip 渲染器");
            this.enableNightfallDragonRenderer = boolValue(builder, CLIENT_SPEC_REF, SECTION, "enable_nightfall_dragon_renderer", true, "是否启用魔龙夜陨自定义 Tooltip 渲染器");
            builder.pop();
        }
    }

    public static final class ClientRenderer {
        private static final String SECTION = "client_renderer";
        public final BooleanEntry enabled;
        public final BooleanEntry volumetric;
        public final IntEntry volumetricQuality;
        public final BooleanEntry bloom;
        public final DoubleEntry bloomStrength;
        public final DoubleEntry screenShake;
        public final DoubleEntry screenShakeMax;
        public final DoubleEntry screenFlash;
        public final DoubleEntry chromaticAberration;
        public final BooleanEntry withShaderPack;
        public final BooleanEntry bladeFullbrightVision;

        private ClientRenderer(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "client_renderer", "专属线性 HDR 特效渲染器全局配置");
            this.enabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "fx_renderer_enabled", true, "启用专属特效渲染引擎");
            this.volumetric = boolValue(builder, CLIENT_SPEC_REF, SECTION, "fx_volumetric_enabled", true, "启用体积光与光线步进着色器");
            this.volumetricQuality = intValue(builder, CLIENT_SPEC_REF, SECTION, "fx_volumetric_quality", 2, 1, 3, "体积光线步进质量档位（1-3）");
            this.bloom = boolValue(builder, CLIENT_SPEC_REF, SECTION, "fx_bloom_enabled", true, "启用线性 HDR 多级 Bloom 泛光");
            this.bloomStrength = doubleValue(builder, CLIENT_SPEC_REF, SECTION, "fx_bloom_strength", 1.0, 0.0, 2.5, "Bloom 泛光强度倍率");
            this.screenShake = doubleValue(builder, CLIENT_SPEC_REF, SECTION, "fx_screen_shake", 1.0, 0.0, 2.0, "屏幕震动总倍率");
            this.screenShakeMax = doubleValue(builder, CLIENT_SPEC_REF, SECTION, "fx_screen_shake_max", 6.0, 0.0, 25.0, "最大允许视角震动角度");
            this.screenFlash = doubleValue(builder, CLIENT_SPEC_REF, SECTION, "fx_screen_flash", 1.0, 0.0, 1.0, "全屏闪白强度上限");
            this.chromaticAberration = doubleValue(builder, CLIENT_SPEC_REF, SECTION, "fx_chromatic_aberration", 1.0, 0.0, 2.0, "色散后处理强度倍率");
            this.withShaderPack = boolValue(builder, CLIENT_SPEC_REF, SECTION, "fx_with_shader_pack", true, "加载 Iris 光影包时保持引擎渲染");
            this.bladeFullbrightVision = boolValue(builder, CLIENT_SPEC_REF, SECTION, "blade_fullbright_vision", true, "持有无尽星空或湮灭之刃时启用无图标永昼夜视");
            builder.pop();
        }
    }

    public static final class StellarisEngine {
        private static final String SECTION = "stellaris_engine";
        public final EnumEntry<StellarisQualityPreset> qualityPreset;
        public final BooleanEntry worldCaptureEnabled;
        public final BooleanEntry anamorphicStreaks;
        public final EnumEntry<ImpactFrameMode> impactFrames;
        public final DoubleEntry impactFrameIntensity;
        public final BooleanEntry fullImpactWarningAcknowledged;
        public final BooleanEntry audioSilencingEnabled;
        public final EnumEntry<SaCinematicMode> saCinematicMode;
        public final BooleanEntry bladeCosmicParallax;
        public final BooleanEntry auraEnabled;
        public final DoubleEntry auraAlpha;
        public final BooleanEntry gpuAdaptive;
        public final BooleanEntry disableHeavyPassesWithShaderPack;
        public final BooleanEntry irisDeferHandWithShaderPack;
        public final BooleanEntry relief3dEnabled;
        public final BooleanEntry firstPersonHandHdrBloom;
        public final EnumEntry<FirstPersonGuardRingMode> firstPersonGuardRingMode;
        public final BooleanEntry replaceVanillaSlashEffect;
        public final BooleanEntry guiRelicHaloEnabled;
        public final BooleanEntry dynamicPhaseShiftEnabled;
        public final BooleanEntry starSeaVeilEnabled;
        public final IntEntry starSeaVeilMaxPanels;
        public final BooleanEntry replaceVanillaSummonedSword;
        public final BooleanEntry celestialNebulaDomeEnabled;
        public final DoubleEntry saAftermathSeconds;
        public final DoubleEntry saCloudScarSeconds;
        public final BooleanEntry saCastBannerEnabled;
        public final BooleanEntry tooltipLiquidGlassEnabled;
        public final BooleanEntry tooltipBlackHolePreviewEnabled;
        public final EnumEntry<TooltipVisualStyle> tooltipVisualStyle;
        public final BooleanEntry tooltipStickyPinEnabled;
        public final DoubleEntry tooltipStickyChargeSeconds;
        public final BooleanEntry stringCutEntitySliceEnabled;
        public final BooleanEntry stringCutCameraRollEnabled;
        public final BooleanEntry blackHoleInteriorEnabled;

        private StellarisEngine(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "stellaris_engine", "无尽星空专属星穹渲染引擎客户端配置");
            this.qualityPreset = enumValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_quality_preset", StellarisQualityPreset.CINEMATIC, "星穹渲染引擎画质预设");
            this.worldCaptureEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_world_capture_enabled", true, "启用周围世界 3x2 立方体环境捕获折射");
            this.anamorphicStreaks = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_anamorphic_streaks", true, "启用电影变形镜头横向拉丝光斑");
            this.impactFrames = enumValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_impact_frames", ImpactFrameMode.SAFE, "12fps 冲击帧光敏安全档位");
            this.impactFrameIntensity = doubleValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_impact_frame_intensity", 1.0, 0.0, 1.0, "冲击帧强度");
            this.fullImpactWarningAcknowledged = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_full_impact_warning_acknowledged", false, "已确认 FULL 冲击帧光敏警告");
            this.audioSilencingEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_audio_silencing_enabled", true, "启用呼吸拍分通道静音与耳鸣余韵");
            this.saCinematicMode = enumValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_sa_cinematic_mode", SaCinematicMode.EPIC_9S, "无尽星空 SA 导演过场模式");
            this.bladeCosmicParallax = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_blade_cosmic_parallax", true, "启用刀体深空视差材质");
            this.auraEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_aura_enabled", true, "启用背后常驻三轴浑天仪与观测翼");
            this.auraAlpha = doubleValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_aura_alpha", 1.0, 0.0, 1.0, "浑天仪常驻光环透明度倍率");
            this.gpuAdaptive = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_gpu_adaptive", true, "启用显卡性能自适应降级保护");
            this.disableHeavyPassesWithShaderPack = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_disable_heavy_passes_with_shader_pack", false, "开启光影包时关闭重型体积/射线通道");
            this.irisDeferHandWithShaderPack = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_iris_defer_hand_with_shader_pack", true, "Iris 光影模式下延后并保护第一人称手部后处理");
            this.relief3dEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_relief_3d_enabled", true, "启用 3D 浮雕与立体法阵细节");
            this.firstPersonHandHdrBloom = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_first_person_hand_hdr_bloom", true, "启用第一人称持刀独立 HDR Bloom");
            this.firstPersonGuardRingMode = enumValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_first_person_guard_ring_mode", FirstPersonGuardRingMode.REFINED, "第一人称护手法阵环模式");
            this.replaceVanillaSlashEffect = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_replace_vanilla_slash_effect", true, "以星穹 HDR 剑气替换原版拔刀剑气");
            this.guiRelicHaloEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_gui_relic_halo_enabled", true, "启用物品栏圣物光环");
            this.dynamicPhaseShiftEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_dynamic_phase_shift_enabled", true, "随拔刀评级动态演化刀体相位色彩");
            this.starSeaVeilEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_star_sea_veil_enabled", true, "启用星海纱幕视口面板");
            this.starSeaVeilMaxPanels = intValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_star_sea_veil_max_panels", 0, 0, 24, "星海纱幕面板硬上限（0 为自动）");
            this.replaceVanillaSummonedSword = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_replace_vanilla_summoned_sword", true, "以星穹光刃替换原版幻影剑");
            this.celestialNebulaDomeEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_celestial_nebula_dome_enabled", true, "启用天穹星云穹顶渲染");
            this.saAftermathSeconds = doubleValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_sa_aftermath_seconds", 30.0, 0.0, 90.0, "真空衰变 SA 余韵停留秒数");
            this.saCloudScarSeconds = doubleValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_sa_cloud_scar_seconds", 0.0, 0.0, 180.0, "天穹云痕残留秒数");
            this.saCastBannerEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_sa_cast_banner_enabled", true, "启用 SA 标题横幅");
            this.tooltipLiquidGlassEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_tooltip_liquid_glass_enabled", true, "启用物理液态玻璃折射 Tooltip");
            this.tooltipBlackHolePreviewEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_tooltip_black_hole_preview_enabled", true, "启用侧挂交互式黑洞预览窗");
            this.tooltipVisualStyle = enumValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_tooltip_visual_style", TooltipVisualStyle.LIQUID_GLASS_STAR_MAP, "无尽星空 Tooltip 视觉风格");
            this.tooltipStickyPinEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_tooltip_sticky_pin_enabled", true, "启用 Tooltip 充能钉住交互");
            this.tooltipStickyChargeSeconds = doubleValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_tooltip_sticky_charge_seconds", 0.65, 0.3, 2.5, "Tooltip 充能钉住所需秒数");
            this.stringCutEntitySliceEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_string_cut_entity_slice_enabled", true, "启用宇宙弦切真实实体网格剖分");
            this.stringCutCameraRollEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_string_cut_camera_roll_enabled", true, "启用宇宙弦切瞬态相机翻滚");
            this.blackHoleInteriorEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "stellaris_blackhole_interior_enabled", true, "启用走入黑洞内部空间与声场演进");
            builder.pop();
        }
    }

    public static final class TerminusEngine {
        private static final String SECTION = "terminus_engine";
        public final BooleanEntry bladeParallaxEnabled;
        public final BooleanEntry presenceEnabled;
        public final DoubleEntry presenceAlpha;
        public final EnumEntry<FirstPersonGuardRingMode> firstPersonGuardMode;
        public final BooleanEntry replaceVanillaSlashEffect;
        public final BooleanEntry replaceVanillaSummonedSword;
        public final BooleanEntry guiRelicHaloEnabled;
        public final BooleanEntry dynamicPhaseShiftEnabled;
        public final BooleanEntry customPoseMixinEnabled;
        public final BooleanEntry multiPortalRefractionEnabled;
        public final BooleanEntry worldSpatialSliceEnabled;
        public final BooleanEntry blueprintOverrideEnabled;
        public final BooleanEntry comboResonanceEnabled;
        public final EnumEntry<TerminusSaCinematicMode> saCinematicMode;
        public final DoubleEntry saAftermathSeconds;
        public final BooleanEntry fractureInteriorEnabled;
        public final EnumEntry<TerminusTooltipStyle> tooltipStyle;
        public final BooleanEntry tooltipStickyPinEnabled;

        private TerminusEngine(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "terminus_engine", "湮灭之刃专属视觉与破界管线客户端配置");
            this.bladeParallaxEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_blade_parallax_enabled", true, "启用湮灭之刃深渊视差刀体");
            this.presenceEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_presence_enabled", true, "启用背后常驻断界神明环");
            this.presenceAlpha = doubleValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_presence_alpha", 1.0, 0.0, 1.0, "断界神明环透明度倍率");
            this.firstPersonGuardMode = enumValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_first_person_guard_mode", FirstPersonGuardRingMode.REFINED, "第一人称护手光环模式");
            this.replaceVanillaSlashEffect = boolValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_replace_vanilla_slash_effect", true, "以终焉裂界剑气替换原版拔刀剑气");
            this.replaceVanillaSummonedSword = boolValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_replace_vanilla_summoned_sword", true, "以棱晶碎刃替换原版幻影剑");
            this.guiRelicHaloEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_gui_relic_halo_enabled", true, "启用物品栏终焉圣晕");
            this.dynamicPhaseShiftEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_dynamic_phase_shift_enabled", true, "随拔刀评级动态演化终焉相位");
            this.customPoseMixinEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_custom_pose_mixin_enabled", true, "启用自定义拔刀/过场持刀姿态");
            this.multiPortalRefractionEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_multi_portal_refraction_enabled", true, "启用多裂隙视口折射渲染");
            this.worldSpatialSliceEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_world_spatial_slice_enabled", true, "启用世界空间深度切片特效");
            this.blueprintOverrideEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_blueprint_override_enabled", true, "启用虚无权域蓝图降维覆写");
            this.comboResonanceEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_combo_resonance_enabled", true, "启用跨 SE 联动共振视觉");
            this.saCinematicMode = enumValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_sa_cinematic_mode", TerminusSaCinematicMode.EPIC_HYBRID, "空间破碎 SA 导演过场模式");
            this.saAftermathSeconds = doubleValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_sa_aftermath_seconds", 30.0, 0.0, 60.0, "空间破碎余韵持续秒数");
            this.fractureInteriorEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_fracture_interior_enabled", true, "启用裂隙内部四维空间视觉");
            this.tooltipStyle = enumValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_tooltip_style", TerminusTooltipStyle.PRISM_LIQUID_GLASS, "掌中终焉 6.0 Tooltip 风格");
            this.tooltipStickyPinEnabled = boolValue(builder, CLIENT_SPEC_REF, SECTION, "terminus_tooltip_sticky_pin_enabled", true, "启用掌中终焉 Tooltip 钉住交互");
            builder.pop();
        }
    }

    // ==================== 公共/服务端配置节 ====================

    public static final class AnnihilationBlade {
        public final SpatialFracture spatialFracture;
        public final Dankong dankong;
        public final WorldRift worldRift;
        public final TerminusEcho terminusEcho;
        public final VoidDominion voidDominion;
        public final CausalityCollapse causalityCollapse;
        public final PhantomJudgement phantomJudgement;

        private AnnihilationBlade(ModConfigSpec.Builder builder) {
            pushSection(builder, "annihilation_blade", "annihilation_blade", "湮灭之刃相关配置");
            this.spatialFracture = new SpatialFracture(builder);
            this.dankong = new Dankong(builder);
            this.worldRift = new WorldRift(builder);
            this.terminusEcho = new TerminusEcho(builder);
            this.voidDominion = new VoidDominion(builder);
            this.causalityCollapse = new CausalityCollapse(builder);
            this.phantomJudgement = new PhantomJudgement(builder);
            builder.pop();
        }
    }

    public static final class LoliBlade {
        private static final String SECTION = "loli_blade";
        public final BooleanEntry attackEnabled;
        public final BooleanEntry defenseEnabled;
        public final BooleanEntry reflectDamage;
        public final BooleanEntry restoreHealth;
        public final BooleanEntry grantFlight;
        public final BooleanEntry voidProtection;
        public final BooleanEntry clearInventory;
        public final BooleanEntry kickPlayer;
        public final BooleanEntry forceDeath;
        public final BooleanEntry removeEntity;
        public final DoubleEntry attackRange;
        public final DoubleEntry slashArtRange;
        public final IntEntry maxTargets;
        public final IntEntry facingCooldownTicks;
        public final IntEntry areaCooldownTicks;
        public final BooleanEntry ultimateObliterate;
        public final BooleanEntry ultimateInvincible;
        public final BooleanEntry ultimateTheseus;

        private LoliBlade(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "loli_blade", "萝莉之刃相关配置");
            this.attackEnabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "attack_enabled", true, "是否启用萝莉之刃攻击效果");
            this.defenseEnabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "defense_enabled", true, "是否启用萝莉之刃防御机制");
            this.reflectDamage = boolValue(builder, COMMON_SPEC_REF, SECTION, "reflect_damage", true, "受到攻击时是否反伤攻击者");
            this.restoreHealth = boolValue(builder, COMMON_SPEC_REF, SECTION, "restore_health", true, "是否持续恢复满血");
            this.grantFlight = boolValue(builder, COMMON_SPEC_REF, SECTION, "grant_flight", true, "持有时是否赋予创造飞行能力");
            this.voidProtection = boolValue(builder, COMMON_SPEC_REF, SECTION, "void_protection", true, "掉入虚空时是否自动拉回并保持飞行");
            this.clearInventory = boolValue(builder, COMMON_SPEC_REF, SECTION, "clear_inventory", false, "攻击目标玩家时是否清空其物品栏");
            this.kickPlayer = boolValue(builder, COMMON_SPEC_REF, SECTION, "kick_player", false, "攻击目标玩家时是否断开其连接");
            this.forceDeath = boolValue(builder, COMMON_SPEC_REF, SECTION, "force_death", true, "是否允许绕过常规保护的强制处决");
            this.removeEntity = boolValue(builder, COMMON_SPEC_REF, SECTION, "remove_entity", false, "终极抹除时是否强制移除非玩家实体");
            this.attackRange = doubleValue(builder, COMMON_SPEC_REF, SECTION, "attack_range", 48.0, 4.0, 128.0, "普通/面对斩击的判定距离");
            this.slashArtRange = doubleValue(builder, COMMON_SPEC_REF, SECTION, "slash_art_range", 128.0, 16.0, 256.0, "大范围处决 SA 覆盖半径");
            this.maxTargets = intValue(builder, COMMON_SPEC_REF, SECTION, "max_targets", 128, 1, 512, "单次最大处决目标数");
            this.facingCooldownTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "facing_cooldown_ticks", 5, 0, 200, "面对斩击冷却（tick）");
            this.areaCooldownTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "area_cooldown_ticks", 10, 0, 200, "大范围 SA 冷却（tick）");
            this.ultimateObliterate = boolValue(builder, COMMON_SPEC_REF, SECTION, "ultimate_obliterate", false, "是否开启不可拦截的物理抹除兜底");
            this.ultimateInvincible = boolValue(builder, COMMON_SPEC_REF, SECTION, "ultimate_invincible", false, "是否开启 Mixin 字节码层方法级无敌");
            this.ultimateTheseus = boolValue(builder, COMMON_SPEC_REF, SECTION, "ultimate_theseus", false, "是否开启每 tick 忒修斯存在守护（单人/服务端均生效）");
            builder.pop();
        }
    }

    public static final class SpatialFracture {
        private static final String SECTION = "annihilation_blade.spatial_fracture";
        public final DoubleEntry maxDistance;
        public final DoubleEntry fractureRadius;
        @Deprecated
        public final DoubleEntry rayStep;
        public final DoubleEntry raySampleRadius;
        public final DoubleEntry entityLockRadius;
        public final DoubleEntry backupRadius;
        public final IntEntry maxTargets;
        public final IntEntry maxVisualizedTargets;
        public final IntEntry fractureSlashes;
        @Deprecated
        public final IntEntry centerSlashes;
        public final BooleanEntry tesseractPortalEnabled;
        public final DoubleEntry tesseractPortalDurationSeconds;
        public final DoubleEntry visualScale;

        private SpatialFracture(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "spatial_fracture", "空间破碎·万象裂隙 SA 配置");
            this.maxDistance = doubleValue(builder, COMMON_SPEC_REF, SECTION, "max_distance", 160.0, 32.0, 256.0, "空间碎裂最大射线距离");
            this.fractureRadius = doubleValue(builder, COMMON_SPEC_REF, SECTION, "fracture_radius", 64.0, 16.0, 128.0, "空间破碎天穹与地表全域判定半径");
            this.rayStep = doubleValue(builder, COMMON_SPEC_REF, SECTION, "ray_step", 4.0, 1.0, 12.0, "兼容保留：射线采样步长");
            this.raySampleRadius = doubleValue(builder, COMMON_SPEC_REF, SECTION, "ray_sample_radius", 8.0, 1.0, 20.0, "射线沿途搜敌半径");
            this.entityLockRadius = doubleValue(builder, COMMON_SPEC_REF, SECTION, "entity_lock_radius", 3.5, 0.5, 10.0, "准星锁敌宽容半径");
            this.backupRadius = doubleValue(builder, COMMON_SPEC_REF, SECTION, "backup_radius", 72.0, 16.0, 128.0, "后备索敌半径");
            this.maxTargets = intValue(builder, COMMON_SPEC_REF, SECTION, "max_targets", 256, 16, 512, "最大命中目标数");
            this.maxVisualizedTargets = intValue(builder, COMMON_SPEC_REF, SECTION, "max_visualized_targets", 48, 0, 128, "最大 3D 真皮肤碎解可视化目标数");
            this.fractureSlashes = intValue(builder, COMMON_SPEC_REF, SECTION, "fracture_slashes", 24, 0, 96, "裂隙风暴斩击线数量");
            this.centerSlashes = intValue(builder, COMMON_SPEC_REF, SECTION, "center_slashes", 12, 0, 48, "兼容保留：中心聚爆斩痕数");
            this.tesseractPortalEnabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "tesseract_portal_enabled", true, "是否在奥义余韵中心开启四维超立方体空间入口裂隙");
            this.tesseractPortalDurationSeconds = doubleValue(builder, COMMON_SPEC_REF, SECTION, "tesseract_portal_duration_seconds", 30.0, 0.0, 60.0, "四维超立方体空间入口裂隙持续秒数");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class Dankong {
        private static final String SECTION = "annihilation_blade.dankong";
        public final BooleanEntry enabled;
        public final DoubleEntry range;
        public final IntEntry maxTargets;
        public final IntEntry stepInterval;
        public final IntEntry cooldownTicks;
        public final DoubleEntry visualScale;

        private Dankong(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "dankong", "断空·瞬狱终闪 SE 配置");
            this.enabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "enabled", true, "是否启用断空·瞬狱终闪");
            this.range = doubleValue(builder, COMMON_SPEC_REF, SECTION, "range", 72.0, 8.0, 256.0, "瞬步距离上限");
            this.maxTargets = intValue(builder, COMMON_SPEC_REF, SECTION, "max_targets", 48, 1, 128, "沿途处决最大目标数");
            this.stepInterval = intValue(builder, COMMON_SPEC_REF, SECTION, "step_interval_ticks", 3, 1, 12, "斩击结算间隔（tick）");
            this.cooldownTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "cooldown_ticks", 12, 0, 100, "冷却时间（tick）");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class WorldRift {
        private static final String SECTION = "annihilation_blade.world_rift";
        public final BooleanEntry enabled;
        public final BooleanEntry dankongLinkage;
        public final DoubleEntry radius;
        public final IntEntry maxTargets;
        public final IntEntry chainCount;
        public final DoubleEntry chainRange;
        public final IntEntry cooldownTicks;
        public final DoubleEntry visualScale;

        private WorldRift(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "world_rift", "裂界·因果伤痕 SE 配置");
            this.enabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "enabled", true, "是否启用裂界·因果伤痕");
            this.dankongLinkage = boolValue(builder, COMMON_SPEC_REF, SECTION, "dankong_linkage", true, "是否启用断空联动神威尸骸扭杀");
            this.radius = doubleValue(builder, COMMON_SPEC_REF, SECTION, "radius", 12.0, 2.0, 32.0, "裂界单链索敌与空间扭曲半径");
            this.maxTargets = intValue(builder, COMMON_SPEC_REF, SECTION, "max_targets", 24, 1, 96, "最大波及目标数");
            this.chainCount = intValue(builder, COMMON_SPEC_REF, SECTION, "chain_count", 3, 1, 10, "断空关闭时独立裂界最大跳跃次数");
            this.chainRange = doubleValue(builder, COMMON_SPEC_REF, SECTION, "chain_range", 256.0, 1.0, 1024.0, "连锁搜寻距离上限");
            this.cooldownTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "cooldown_ticks", 20, 0, 200, "独立裂界触发冷却（tick）");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class TerminusEcho {
        private static final String SECTION = "annihilation_blade.terminus_echo";
        public final BooleanEntry enabled;
        public final BooleanEntry requireHeld;
        public final BooleanEntry interceptProjectiles;
        public final BooleanEntry deflectEnvironmentFx;
        public final DoubleEntry counterRange;
        public final IntEntry cooldownTicks;
        public final IntEntry maxActiveCounters;
        public final DoubleEntry visualScale;

        private TerminusEcho(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "terminus_echo", "归墟回响·因果反噬 SE 配置");
            this.enabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "enabled", true, "是否启用归墟回响·因果反噬");
            this.requireHeld = boolValue(builder, COMMON_SPEC_REF, SECTION, "require_held", true, "是否要求手持湮灭之刃才触发因果反噬");
            this.interceptProjectiles = boolValue(builder, COMMON_SPEC_REF, SECTION, "intercept_projectiles", true, "是否自动拦截敌对投射物并倒演反噬");
            this.deflectEnvironmentFx = boolValue(builder, COMMON_SPEC_REF, SECTION, "deflect_environment_fx", false, "环境伤害触发时是否播放偏折镜特效");
            this.counterRange = doubleValue(builder, COMMON_SPEC_REF, SECTION, "counter_range", 64.0, 8.0, 160.0, "因果逆溯反噬最大距离");
            this.cooldownTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "cooldown_ticks", 10, 0, 200, "因果反噬触发冷却（tick）");
            this.maxActiveCounters = intValue(builder, COMMON_SPEC_REF, SECTION, "max_active_counters", 3, 1, 8, "单玩家同时推进的因果反噬上限");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class VoidDominion {
        private static final String SECTION = "annihilation_blade.void_dominion";
        public final BooleanEntry enabled;
        public final DoubleEntry range;
        public final IntEntry maxTargets;
        public final IntEntry cooldownTicks;
        public final IntEntry chordWindowTicks;
        public final DoubleEntry visualScale;

        private VoidDominion(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "void_dominion", "虚无权域·万象湮灭 SE 配置");
            this.enabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "enabled", true, "是否启用虚无权域·万象湮灭");
            this.range = doubleValue(builder, COMMON_SPEC_REF, SECTION, "range", 26.0, 4.0, 64.0, "虚无权域半径");
            this.maxTargets = intValue(builder, COMMON_SPEC_REF, SECTION, "max_targets", 64, 1, 160, "最大目标数");
            this.cooldownTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "cooldown_ticks", 70, 0, 200, "冷却（tick）");
            this.chordWindowTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "chord_window_ticks", 2, 0, 6, "左键+右键同时按下判定缓冲窗口（tick）");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class CausalityCollapse {
        private static final String SECTION = "annihilation_blade.causality_collapse";
        public final BooleanEntry enabled;
        public final BooleanEntry worldRiftLinkage;
        public final BooleanEntry linkageDevour;
        public final BooleanEntry devourExecution;
        public final BooleanEntry lockOnLinkage;
        public final DoubleEntry lockOnRange;
        public final DoubleEntry aimLockRange;
        public final DoubleEntry aimLockAngle;
        public final DoubleEntry suctionRadius;
        public final IntEntry maxSuctionTargets;
        public final IntEntry scarDurationTicks;
        public final IntEntry cooldownTicks;
        public final DoubleEntry visualScale;

        private CausalityCollapse(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "causality_collapse", "因果坍缩·时空裂痕 SE 配置");
            this.enabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "enabled", true, "是否启用因果坍缩·时空裂痕");
            this.worldRiftLinkage = boolValue(builder, COMMON_SPEC_REF, SECTION, "world_rift_linkage", true, "是否启用与裂界联动");
            this.linkageDevour = boolValue(builder, COMMON_SPEC_REF, SECTION, "linkage_devour", true, "是否启用联动吞噬效果");
            this.devourExecution = boolValue(builder, COMMON_SPEC_REF, SECTION, "devour_execution", true, "吞噬完成时是否直接执行终焉处决");
            this.lockOnLinkage = boolValue(builder, COMMON_SPEC_REF, SECTION, "lock_on_linkage", true, "是否联动原版拔刀剑 Shift 锁敌");
            this.lockOnRange = doubleValue(builder, COMMON_SPEC_REF, SECTION, "lock_on_range", 64.0, 8.0, 128.0, "Shift 锁敌远程狙杀最大距离");
            this.aimLockRange = doubleValue(builder, COMMON_SPEC_REF, SECTION, "aim_lock_range", 32.0, 0.0, 128.0, "免 Shift 准星智能索敌最大距离");
            this.aimLockAngle = doubleValue(builder, COMMON_SPEC_REF, SECTION, "aim_lock_angle", 13.0, 3.0, 35.0, "免 Shift 准星智能索敌最大偏角（度）");
            this.suctionRadius = doubleValue(builder, COMMON_SPEC_REF, SECTION, "suction_radius", 6.0, 0.0, 16.0, "单道时空裂痕引力吸扯半径");
            this.maxSuctionTargets = intValue(builder, COMMON_SPEC_REF, SECTION, "max_suction_targets", 24, 1, 96, "单道裂痕同时牵引最大目标数");
            this.scarDurationTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "scar_duration_ticks", 64, 20, 200, "单道时空裂痕存续时长（tick）");
            this.cooldownTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "cooldown_ticks", 16, 0, 120, "冷却（tick）");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class PhantomJudgement {
        private static final String SECTION = "annihilation_blade.phantom_judgement";
        public final BooleanEntry enabled;
        public final DoubleEntry range;
        public final IntEntry swordCount;
        public final IntEntry subShardsPerMaster;
        public final IntEntry trackerShardsPerSub;
        public final IntEntry maxTotalShards;
        public final IntEntry slashStringsPerTarget;
        public final IntEntry maxTargets;
        public final IntEntry cooldownTicks;
        public final DoubleEntry visualScale;

        private PhantomJudgement(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "phantom_judgement", "幻影审判·千刃星流 SE 配置");
            this.enabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "enabled", true, "是否启用幻影审判·千刃星流");
            this.range = doubleValue(builder, COMMON_SPEC_REF, SECTION, "range", 40.0, 8.0, 96.0, "幻影审判索敌范围");
            this.swordCount = intValue(builder, COMMON_SPEC_REF, SECTION, "search_sword_count", 8, 4, 16, "千刃解离初始母刃数量");
            this.subShardsPerMaster = intValue(builder, COMMON_SPEC_REF, SECTION, "sub_shards_per_master", 4, 0, 6, "每枚母刃分裂出的寒星子刃数");
            this.trackerShardsPerSub = intValue(builder, COMMON_SPEC_REF, SECTION, "tracker_shards_per_sub", 2, 0, 4, "每枚子刃分裂出的追踪碎刃数");
            this.maxTotalShards = intValue(builder, COMMON_SPEC_REF, SECTION, "max_total_shards", 128, 24, 200, "单次千刃星流同屏碎刃总数硬上限");
            this.slashStringsPerTarget = intValue(builder, COMMON_SPEC_REF, SECTION, "slash_strings_per_target", 10, 4, 16, "单目标终幕爆裂斩绝线基础数量");
            this.maxTargets = intValue(builder, COMMON_SPEC_REF, SECTION, "max_targets", 24, 1, 96, "最大目标数");
            this.cooldownTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "cooldown_ticks", 20, 0, 240, "冷却（tick）");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class BloodPrison {
        public final Domain domain;
        public final PhantomBurst phantomBurst;

        private BloodPrison(ModConfigSpec.Builder builder) {
            pushSection(builder, "blood_prison", "blood_prison", "魔刀·血狱相关配置");
            this.domain = new Domain(builder);
            this.phantomBurst = new PhantomBurst(builder);
            builder.pop();
        }
    }

    public static final class Domain {
        private static final String SECTION = "blood_prison.domain";
        public final IntEntry durationTicks;
        public final DoubleEntry radius;
        @Deprecated
        public final IntEntry borderIntervalTicks;
        @Deprecated
        public final IntEntry playerAuraIntervalTicks;
        public final IntEntry pulseIntervalTicks;
        public final DoubleEntry visualScale;

        private Domain(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "domain", "血狱领域配置");
            this.durationTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "duration_ticks", 400, 40, 1200, "血狱领域持续时间（tick）");
            this.radius = doubleValue(builder, COMMON_SPEC_REF, SECTION, "radius", 10.0, 3.0, 32.0, "领域半径");
            this.borderIntervalTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "border_interval_ticks", 10, 2, 40, "兼容保留：边界粒子刷新间隔");
            this.playerAuraIntervalTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "player_aura_interval_ticks", 4, 1, 40, "兼容保留：玩家周身光环刷新间隔");
            this.pulseIntervalTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "pulse_interval_ticks", 20, 4, 80, "领域脉冲判定间隔");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class PhantomBurst {
        private static final String SECTION = "blood_prison.phantom_burst";
        public final IntEntry swordCount;
        public final IntEntry swordDelayTicks;
        public final DoubleEntry burstRadiusScale;
        public final DoubleEntry visualScale;

        private PhantomBurst(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "phantom_burst", "幻影爆裂配置");
            this.swordCount = intValue(builder, COMMON_SPEC_REF, SECTION, "sword_count", 10, 1, 32, "幻影爆裂生成的幻影剑数目");
            this.swordDelayTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "sword_delay_ticks", 18, 0, 80, "引爆延迟（tick）");
            this.burstRadiusScale = doubleValue(builder, COMMON_SPEC_REF, SECTION, "burst_radius_scale", 2.2, 0.5, 5.0, "爆裂半径缩放倍率");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class InfinityStellaris {
        public final EntropyDissolutionConfig entropyDissolution;
        public final CosmicStringCutConfig cosmicStringCut;
        public final GammaThunderburstConfig gammaThunderburst;
        public final CurvatureRuptureConfig curvatureRupture;
        public final VacuumDecayConfig vacuumDecay;

        // 兼容别名：指向子分组同一 Entry 实例（零重复 TOML 键）
        public final DoubleEntry entropyPercent;
        public final IntEntry entropyMarks;
        public final IntEntry entropyBlacklistTicks;
        public final DoubleEntry curvatureRadius;
        public final IntEntry curvatureTickInterval;
        public final IntEntry curvatureMaxTargets;
        public final IntEntry curvatureBurstMarks;

        private InfinityStellaris(ModConfigSpec.Builder builder) {
            pushSection(builder, "infinity_stellaris", "infinity_stellaris", "无尽星空相关配置");
            this.entropyDissolution = new EntropyDissolutionConfig(builder);
            this.cosmicStringCut = new CosmicStringCutConfig(builder);
            this.gammaThunderburst = new GammaThunderburstConfig(builder);
            this.curvatureRupture = new CurvatureRuptureConfig(builder);
            this.vacuumDecay = new VacuumDecayConfig(builder);
            builder.pop();

            this.entropyPercent = this.entropyDissolution.entropyPercent;
            this.entropyMarks = this.entropyDissolution.entropyMarks;
            this.entropyBlacklistTicks = this.entropyDissolution.entropyBlacklistTicks;
            this.curvatureRadius = this.curvatureRupture.curvatureRadius;
            this.curvatureTickInterval = this.curvatureRupture.curvatureTickInterval;
            this.curvatureMaxTargets = this.curvatureRupture.curvatureMaxTargets;
            this.curvatureBurstMarks = this.curvatureRupture.curvatureBurstMarks;
        }
    }

    public static final class EntropyDissolutionConfig {
        private static final String SECTION = "infinity_stellaris.entropy_dissolution";
        public final BooleanEntry enabled;
        public final DoubleEntry entropyPercent;
        public final IntEntry entropyMarks;
        public final IntEntry entropyBlacklistTicks;
        public final BooleanEntry triggerFxOnKill;
        public final IntEntry maxKillHeatDeathPerTick;
        public final DoubleEntry visualScale;

        private EntropyDissolutionConfig(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "entropy_dissolution", "熵增蚀解 SE 配置");
            this.enabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "enabled", true, "是否启用熵增蚀解");
            this.entropyPercent = doubleValue(builder, COMMON_SPEC_REF, SECTION, "entropy_percent", 0.06, 0.0, 1.0, "熵增蚀解每次命中额外削减的目标最大生命比例");
            this.entropyMarks = intValue(builder, COMMON_SPEC_REF, SECTION, "entropy_marks", 5, 1, 100, "触发热寂归零强制处决所需累计熵增层数");
            this.entropyBlacklistTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "entropy_blacklist_ticks", 40, 0, 400, "处决后防重复触发黑名单时长（tick）");
            this.triggerFxOnKill = boolValue(builder, COMMON_SPEC_REF, SECTION, "trigger_fx_on_kill", true, "击杀时是否直接触发热寂归零终幕特效");
            this.maxKillHeatDeathPerTick = intValue(builder, COMMON_SPEC_REF, SECTION, "max_kill_heat_death_per_tick", 4, 1, 12, "单 tick 内击杀直触热寂归零终幕最大并发数");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class CosmicStringCutConfig {
        private static final String SECTION = "infinity_stellaris.cosmic_string_cut";
        public final BooleanEntry enabled;
        public final DoubleEntry range;
        public final DoubleEntry shiftRange;
        public final IntEntry maxTargets;
        public final IntEntry bindTicks;
        public final IntEntry cooldownTicks;
        public final IntEntry entropyMarksApplied;
        public final DoubleEntry visualScale;

        private CosmicStringCutConfig(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "cosmic_string_cut", "宇宙弦切 SE 配置");
            this.enabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "enabled", true, "是否启用宇宙弦切");
            this.range = doubleValue(builder, COMMON_SPEC_REF, SECTION, "range", 48.0, 6.0, 128.0, "常态中远程弦网索敌半径");
            this.shiftRange = doubleValue(builder, COMMON_SPEC_REF, SECTION, "shift_range", 64.0, 12.0, 256.0, "潜行挥刀远距弦网索敌半径");
            this.maxTargets = intValue(builder, COMMON_SPEC_REF, SECTION, "max_targets", 10, 1, 32, "单次宇宙弦网最多锁定目标数");
            this.bindTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "bind_ticks", 20, 2, 60, "弦网束缚至拨弦崩断延迟（tick）");
            this.cooldownTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "cooldown_ticks", 14, 0, 120, "触发冷却（tick）");
            this.entropyMarksApplied = intValue(builder, COMMON_SPEC_REF, SECTION, "entropy_marks_applied", 10, 0, 20, "拨弦结算叠加的熵增印记层数");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class GammaThunderburstConfig {
        private static final String SECTION = "infinity_stellaris.gamma_thunderburst";
        public final BooleanEntry enabled;
        public final IntEntry warningTicks;
        public final IntEntry beamTicks;
        public final DoubleEntry radius;
        public final IntEntry cooldownTicks;
        public final IntEntry entropyMarksApplied;
        public final DoubleEntry visualScale;

        private GammaThunderburstConfig(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "gamma_thunderburst", "伽马霆爆 SE 配置");
            this.enabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "enabled", true, "是否启用伽马霆爆");
            this.warningTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "warning_ticks", 12, 4, 40, "天基轨道炮锁定预警时长（tick）");
            this.beamTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "beam_ticks", 18, 6, 60, "伽马光柱贯地持续时长（tick）");
            this.radius = doubleValue(builder, COMMON_SPEC_REF, SECTION, "radius", 5.5, 2.0, 16.0, "伽马光柱地表打击半径");
            this.cooldownTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "cooldown_ticks", 30, 0, 200, "触发冷却（tick）");
            this.entropyMarksApplied = intValue(builder, COMMON_SPEC_REF, SECTION, "entropy_marks_applied", 2, 0, 10, "命中叠加的熵增印记层数");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class CurvatureRuptureConfig {
        private static final String SECTION = "infinity_stellaris.curvature_rupture";
        public final BooleanEntry enabled;
        public final DoubleEntry curvatureRadius;
        public final IntEntry curvatureTickInterval;
        public final IntEntry curvatureMaxTargets;
        public final IntEntry curvatureBurstMarks;
        public final IntEntry entropyMarksApplied;
        public final BooleanEntry legacyKeepNoAiOnRelease;
        public final DoubleEntry visualScale;

        private CurvatureRuptureConfig(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "curvature_rupture", "曲率撕裂领域 SE 配置");
            this.enabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "enabled", true, "是否启用曲率撕裂领域");
            this.curvatureRadius = doubleValue(builder, COMMON_SPEC_REF, SECTION, "curvature_radius", 22.0, 4.0, 64.0, "曲率撕裂领域作用半径");
            this.curvatureTickInterval = intValue(builder, COMMON_SPEC_REF, SECTION, "curvature_tick_interval", 20, 4, 100, "曲率应力印记叠加间隔（tick）");
            this.curvatureMaxTargets = intValue(builder, COMMON_SPEC_REF, SECTION, "curvature_max_targets", 32, 1, 128, "同时压制最大目标数");
            this.curvatureBurstMarks = intValue(builder, COMMON_SPEC_REF, SECTION, "curvature_burst_marks", 4, 1, 20, "触发度规坍缩所需应力层数");
            this.entropyMarksApplied = intValue(builder, COMMON_SPEC_REF, SECTION, "entropy_marks_applied", 2, 0, 10, "度规坍缩叠加的熵增印记层数");
            this.legacyKeepNoAiOnRelease = boolValue(builder, COMMON_SPEC_REF, SECTION, "legacy_keep_no_ai_on_release", false, "释放领域后是否保留原禁 AI 状态（默认关闭，推荐关闭）");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class VacuumDecayConfig {
        private static final String SECTION = "infinity_stellaris.vacuum_decay";
        public final BooleanEntry enabled;
        public final DoubleEntry castRange;
        public final DoubleEntry zoneRadius;
        public final IntEntry durationTicks;
        public final IntEntry cooldownTicks;
        public final BooleanEntry clearDrops;
        public final DoubleEntry visualScale;

        private VacuumDecayConfig(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "vacuum_decay", "真空衰变·坍缩 SA 配置");
            this.enabled = boolValue(builder, COMMON_SPEC_REF, SECTION, "enabled", true, "是否启用真空衰变·坍缩 SA");
            this.castRange = doubleValue(builder, COMMON_SPEC_REF, SECTION, "cast_range", 160.0, 16.0, 256.0, "最大视线施法距离");
            this.zoneRadius = doubleValue(builder, COMMON_SPEC_REF, SECTION, "zone_radius", 64.0, 16.0, 128.0, "结界水平半径");
            this.durationTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "duration_ticks", 600, 520, 800, "总演出与结界时长（tick）");
            this.cooldownTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "cooldown_ticks", 200, 0, 1200, "施法冷却（tick）");
            this.clearDrops = boolValue(builder, COMMON_SPEC_REF, SECTION, "clear_drops", false, "结界内热寂处决目标是否清空战利品掉落");
            this.visualScale = visualScale(builder, SECTION);
            builder.pop();
        }
    }

    public static final class NightfallDragon {
        private static final String SECTION = "nightfall_dragon";
        public final DoubleEntry judgementCutRange;
        public final IntEntry judgementCutTotalCuts;
        public final IntEntry judgementCutIntervalTicks;
        public final DoubleEntry judgementCutDamage;
        public final DoubleEntry judgementCutScale;
        public final IntEntry scaleGuardSwordCount;
        public final DoubleEntry cosmicDescentMaxDistance;
        public final DoubleEntry cosmicDescentVortexRadius;
        public final DoubleEntry cosmicDescentExplosionRadius;
        public final IntEntry cosmicDescentMeteorWaves;
        public final IntEntry cosmicDescentSwordsPerWave;
        public final DoubleEntry cosmicDescentMeteorDamage;
        public final DoubleEntry cosmicDescentCollapsePanelMultiplier;
        public final DoubleEntry demonicBloodExtraDamagePercent;
        public final IntEntry demonicBloodPhantomBurstMarks;
        public final DoubleEntry absoluteDomainRadius;
        public final IntEntry absoluteDomainMaxTargets;
        public final IntEntry bladeStormSwords;
        public final DoubleEntry worldCleavingRange;

        private NightfallDragon(ModConfigSpec.Builder builder) {
            pushSection(builder, SECTION, "nightfall_dragon", "魔龙夜陨相关配置");
            this.judgementCutRange = doubleValue(builder, COMMON_SPEC_REF, SECTION, "judgement_cut_range", 50.0, 10.0, 200.0, "封印形态次元斩索敌范围");
            this.judgementCutTotalCuts = intValue(builder, COMMON_SPEC_REF, SECTION, "judgement_cut_total_cuts", 100, 10, 500, "总斩击数");
            this.judgementCutIntervalTicks = intValue(builder, COMMON_SPEC_REF, SECTION, "judgement_cut_interval_ticks", 2, 1, 20, "每次斩击间隔 tick");
            this.judgementCutDamage = doubleValue(builder, COMMON_SPEC_REF, SECTION, "judgement_cut_damage", 91.0, 1.0, 1000.0, "单次斩击伤害");
            this.judgementCutScale = doubleValue(builder, COMMON_SPEC_REF, SECTION, "judgement_cut_scale", 8.0, 1.0, 32.0, "次元斩几何缩放倍率");
            this.scaleGuardSwordCount = intValue(builder, COMMON_SPEC_REF, SECTION, "scale_guard_sword_count", 16, 4, 64, "护身逆鳞幻影剑数量");
            this.cosmicDescentMaxDistance = doubleValue(builder, COMMON_SPEC_REF, SECTION, "cosmic_descent_max_distance", 120.0, 20.0, 500.0, "永夜神降最大释放距离");
            this.cosmicDescentVortexRadius = doubleValue(builder, COMMON_SPEC_REF, SECTION, "cosmic_descent_vortex_radius", 72.0, 10.0, 256.0, "引力漩涡吸引半径");
            this.cosmicDescentExplosionRadius = doubleValue(builder, COMMON_SPEC_REF, SECTION, "cosmic_descent_explosion_radius", 72.0, 10.0, 256.0, "终焉坍缩爆破半径");
            this.cosmicDescentMeteorWaves = intValue(builder, COMMON_SPEC_REF, SECTION, "cosmic_descent_meteor_waves", 20, 3, 50, "星陨轰炸波数");
            this.cosmicDescentSwordsPerWave = intValue(builder, COMMON_SPEC_REF, SECTION, "cosmic_descent_swords_per_wave", 5, 1, 20, "每波陨剑数量");
            this.cosmicDescentMeteorDamage = doubleValue(builder, COMMON_SPEC_REF, SECTION, "cosmic_descent_meteor_damage", 78.0, 1.0, 1000.0, "单颗星陨剑伤害");
            this.cosmicDescentCollapsePanelMultiplier = doubleValue(builder, COMMON_SPEC_REF, SECTION, "cosmic_descent_collapse_panel_multiplier", 6.0, 1.0, 50.0, "坍缩核心面板倍率");
            this.demonicBloodExtraDamagePercent = doubleValue(builder, COMMON_SPEC_REF, SECTION, "demonic_blood_extra_damage_percent", 0.05, 0.0, 1.0, "魔血寄生额外目标最大生命百分比伤害");
            this.demonicBloodPhantomBurstMarks = intValue(builder, COMMON_SPEC_REF, SECTION, "demonic_blood_phantom_burst_marks", 20, 1, 100, "魔血寄生附加印记数");
            this.absoluteDomainRadius = doubleValue(builder, COMMON_SPEC_REF, SECTION, "absolute_domain_radius", 64.0, 8.0, 256.0, "绝对湮灭领域半径");
            this.absoluteDomainMaxTargets = intValue(builder, COMMON_SPEC_REF, SECTION, "absolute_domain_max_targets", 12, 1, 64, "绝对湮灭领域每次脉冲最大目标数");
            this.bladeStormSwords = intValue(builder, COMMON_SPEC_REF, SECTION, "blade_storm_swords", 16, 10, 300, "万龙剑阵幻影剑生成数");
            this.worldCleavingRange = doubleValue(builder, COMMON_SPEC_REF, SECTION, "world_cleaving_range", 72.0, 10.0, 300.0, "劈界斩击最大长度");
            builder.pop();
        }
    }

    // ==================== 构造辅助与安全 Entry 封装 ====================

    private static void pushSection(ModConfigSpec.Builder builder, String sectionPath, String name, String comment) {
        builder.comment(comment)
                .translation(CONFIG_KEY_PREFIX + sectionPath + ".title")
                .push(name);
    }

    private static DoubleEntry visualScale(ModConfigSpec.Builder builder, String sectionPath) {
        return doubleValue(builder, COMMON_SPEC_REF, sectionPath, "visual_scale", 1.0, 0.25, 2.0, "视觉特效缩放倍率");
    }

    private static IntEntry intValue(
            ModConfigSpec.Builder builder,
            SpecSupplier specRef,
            String sectionPath,
            String name,
            int defaultValue,
            int min,
            int max,
            String comment
    ) {
        ModConfigSpec.IntValue value = builder
                .comment(comment)
                .translation(CONFIG_KEY_PREFIX + sectionPath + "." + name)
                .defineInRange(name, defaultValue, min, max);
        return new IntEntry(specRef, value, defaultValue);
    }

    private static DoubleEntry doubleValue(
            ModConfigSpec.Builder builder,
            SpecSupplier specRef,
            String sectionPath,
            String name,
            double defaultValue,
            double min,
            double max,
            String comment
    ) {
        ModConfigSpec.DoubleValue value = builder
                .comment(comment)
                .translation(CONFIG_KEY_PREFIX + sectionPath + "." + name)
                .defineInRange(name, defaultValue, min, max);
        return new DoubleEntry(specRef, value, defaultValue);
    }

    private static BooleanEntry boolValue(
            ModConfigSpec.Builder builder,
            SpecSupplier specRef,
            String sectionPath,
            String name,
            boolean defaultValue,
            String comment
    ) {
        ModConfigSpec.BooleanValue value = builder
                .comment(comment)
                .translation(CONFIG_KEY_PREFIX + sectionPath + "." + name)
                .define(name, defaultValue);
        return new BooleanEntry(specRef, value, defaultValue);
    }

    private static <T extends Enum<T>> EnumEntry<T> enumValue(
            ModConfigSpec.Builder builder,
            SpecSupplier specRef,
            String sectionPath,
            String name,
            T defaultValue,
            String comment
    ) {
        ModConfigSpec.EnumValue<T> value = builder
                .comment(comment)
                .translation(CONFIG_KEY_PREFIX + sectionPath + "." + name)
                .defineEnum(name, defaultValue);
        return new EnumEntry<>(specRef, value, defaultValue);
    }

    private static boolean isSpecLoaded(SpecSupplier specRef) {
        if (specRef == null) {
            return false;
        }
        ModConfigSpec spec = specRef.getSpec();
        return spec != null && spec.isLoaded();
    }

    public static final class BooleanEntry {
        private final SpecSupplier specRef;
        private final ModConfigSpec.BooleanValue backing;
        private final boolean defaultValue;

        private BooleanEntry(SpecSupplier specRef, ModConfigSpec.BooleanValue backing, boolean defaultValue) {
            this.specRef = specRef;
            this.backing = backing;
            this.defaultValue = defaultValue;
        }

        public boolean getValue() {
            if (isSpecLoaded(specRef)) {
                return Boolean.TRUE.equals(backing.get());
            }
            return defaultValue;
        }

        public boolean get() {
            return getValue();
        }
    }

    public static final class IntEntry {
        private final SpecSupplier specRef;
        private final ModConfigSpec.IntValue backing;
        private final int defaultValue;

        private IntEntry(SpecSupplier specRef, ModConfigSpec.IntValue backing, int defaultValue) {
            this.specRef = specRef;
            this.backing = backing;
            this.defaultValue = defaultValue;
        }

        public int getValue() {
            if (isSpecLoaded(specRef)) {
                return backing.get();
            }
            return defaultValue;
        }

        public int get() {
            return getValue();
        }
    }

    public static final class DoubleEntry {
        private final SpecSupplier specRef;
        private final ModConfigSpec.DoubleValue backing;
        private final double defaultValue;

        private DoubleEntry(SpecSupplier specRef, ModConfigSpec.DoubleValue backing, double defaultValue) {
            this.specRef = specRef;
            this.backing = backing;
            this.defaultValue = defaultValue;
        }

        public double getValue() {
            if (isSpecLoaded(specRef)) {
                return backing.get();
            }
            return defaultValue;
        }

        public double get() {
            return getValue();
        }
    }

    public static final class EnumEntry<T extends Enum<T>> {
        private final SpecSupplier specRef;
        private final ModConfigSpec.EnumValue<T> backing;
        private final T defaultValue;

        private EnumEntry(SpecSupplier specRef, ModConfigSpec.EnumValue<T> backing, T defaultValue) {
            this.specRef = specRef;
            this.backing = backing;
            this.defaultValue = defaultValue;
        }

        public T getValue() {
            if (isSpecLoaded(specRef)) {
                T val = backing.get();
                return val != null ? val : defaultValue;
            }
            return defaultValue;
        }

        public T get() {
            return getValue();
        }
    }
}
