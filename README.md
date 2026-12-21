<div align="center">

# 拔刀剑：终焉藏刀阁

### *SlashBlade: Finale Blade Sanctum*

<p align="center">
  <b>撕裂虚空，执掌法则；八荒破灭，终焉归墟。</b><br>
  <i>融合高维视效、深度机制与多元战斗链路的 SlashBlade: Refabricated 26.1.2 Fabric 扩展模组</i>
</p>

[![Minecraft](https://img.shields.io/badge/Minecraft-26.1.2-2ea44f?style=for-the-badge&logo=minecraft&logoColor=white)](https://www.minecraft.net/)
[![Fabric](https://img.shields.io/badge/Fabric_Loader-0.20.1-DBD0B4?style=for-the-badge&logo=fabric&logoColor=black)](https://fabricmc.net/)
[![Java](https://img.shields.io/badge/Java-25-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)](https://adoptium.net/)
[![Version](https://img.shields.io/badge/Version-2.9.4--hotfix3--26.1.2--fabric-8e44ad?style=for-the-badge&logo=semver&logoColor=white)](#)
[![Mod ID](https://img.shields.io/badge/Mod_ID-annihilationbladeex-0984E3?style=for-the-badge&logo=codefactor&logoColor=white)](#)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge&logo=gnu&logoColor=white)](./LICENSE)
[![Author](https://img.shields.io/badge/Author-青衣__璃-FF7675?style=for-the-badge)](#)

<br>

[📖 模组概览](#-模组概览) • [✨ 核心特性](#-核心特性) • [📋 环境依赖](#-环境与依赖) • [⚔️ 命名刀图鉴](#️-命名刀图鉴) • [🔮 专属 SA](#-sa-slash-art-专属战技) • [🌀 特效 SE](#-se-special-effect-特效体系) • [🎮 操作快捷键](#-控制与快捷键说明) • [⚙️ 配置体系](#️-配置文件体系-forgeconfigapiport) • [🎨 OBJ 制作](#-拔刀剑-obj-模型制作指南) • [🛠️ 源码构建](#️-构建与编译指南) • [💖 赞助支持](#-赞助与支持)

</div>

---

## 📖 模组概览

**拔刀剑：终焉藏刀阁** (*SlashBlade: Finale Blade Sanctum*) 是一款基于 *SlashBlade: Refabricated* 的 26.1.2 Fabric 拔刀剑扩展模组。

本模组围绕 **“终焉、裂界、坍缩、审判、血狱、宇宙法则、混沌魔龙、萝莉法则”** 八大核心主题构建，提供了 **5 把机制独特的顶级命名刀**、完整严谨的 **SA / SE 战斗链路**、支持 ForgeConfigApiPort（TOML 双配置）的 **低风险参数调节**，以及兼具极佳视觉冲击力与流畅实战体验的 **动态渲染与控制体系**。

> [!NOTE]
> 当前 README 对应 `gradle.properties` 版本 **`2.9.4-hotfix3-26.1.2-fabric`**（本分支目前处于 **3.0 移植阶段**，最新存档为 `3.0移植存档3`）。本分支面向 **Fabric 26.1.2 + SlashBlade: Refabricated**，使用 `ForgeConfigApiPort` TOML 双配置与 `Cardinal Components API` 实体组件接口。

---

## ✨ 核心特性

```
┌────────────────────────────────────────────────────────────────────────┐
│                        🌌 终 焉 藏 刀 阁  特 性 矩 阵                   │
├───────────────────┬───────────────────┬────────────────────────────────┤
│ 🗡️ 5 大顶级命名刀  │ 🌀 7 大专属 SA     │ ⚡ 22 项注册 SE 体系           │
│ 湮灭/血狱/星空/魔龙/萝莉│ 空间裂界/绝对坍缩/神陨│ 终焉/血狱/宇宙/魔龙/萝莉法则    │
├───────────────────┼───────────────────┼────────────────────────────────┤
│ 🎨 旗舰级 Tooltip  │ ⚙️ TOML 双配置  │ 🛡️ 萝莉高维守护体系            │
│ 黑洞/六芒星/全息芯片/色差│ 权威服务端 + 客户端视效│ 主人唯一绑定 / 兜底契约重建     │
└───────────────────┴───────────────────┴────────────────────────────────┘
```

- 🗡️ **5 把机制与定位鲜明的顶级命名刀**：湮灭之刃·终焉、魔刀·血狱、最终兵器·无尽星空、魔龙夜陨、萝莉刀「萝莉(。>︿<   。)」。
- 🌀 **7 大专属 SA（Slash Art）**：`空间破碎`、`炼狱·杀戮`、`绝对湮灭圈`、`夜陨次元斩`、`鳞之卫`、`神陨！！！`（神陨·宇宙夜陨降临）、`萝莉审判·Ciallo～(∠・ω< )⌒☆`。
- ⚡ **22 项注册 SE（Special Effect）**：涵盖终焉系 (6)、血狱系 (3)、宇宙法则系 (4)、魔龙系 (8) 与萝莉裁断系 (1)。
- 🎀 **萝莉刀服务端高压防护与契约机制**：主人唯一绑定、原生 SE/SA 主动处决、命中节流音效、多维死锁防护、兜底重建（Theseus Guard）与可选高压对抗项。
- ⚙️ **ForgeConfigApiPort TOML 双配置**：基于 `ModConfigSpec` 提供 `COMMON`（服务端权威控制）与 `CLIENT`（客户端引擎与 Tooltip 视效开关），所有数值均附带安全边界防护。
- 🎨 **旗舰级专属 Tooltip 重绘系统**：湮灭之刃、无尽星空与魔龙夜陨均拥有专属 HUD/Tooltip 面板（流光黑洞、六芒星公转、谱线文字、3x3 龙威权能全效果芯片组、交互式鼠标聚光灯追踪与色差故障错位），支持一键开关回退原版样式。
- 🎮 **人性化按键控制与动作栏反馈**：支持断空闪现模式按键切换（默认 <kbd>Left Ctrl</kbd>）、魔龙夜陨三形态切换（默认 <kbd>Z</kbd>）、无尽星空 AI 删除切换（默认 <kbd>I</kbd>），且攻击判定完美兼容 SlashBlade 原生友伤与 PVP 规则。

---

## 📋 环境与依赖

| 需求项目 | 推荐 / 要求版本 | 依赖类型 | 说明 |
| :--- | :--- | :---: | :--- |
| **Minecraft** | `26.1.2` (`~26.1.2`) | 运行基石 | 目标游戏基准版本 |
| **Fabric Loader** | `>=0.20.1` | 加载器 | 构建基准版本 `0.20.1`（Loom `1.19-SNAPSHOT`） |
| **Fabric API** | `0.155.3+26.1.2` | **必需前置** | Fabric 生命周期、事件、网络与客户端钩子支持 |
| **Java (JDK/JRE)** | `>=25` | 运行时 | 源码编译目标为 `JavaVersion.VERSION_25` |
| **SlashBlade: Refabricated** | `>=26.1.2-1.5.1` | **核心前置** | 拔刀剑 Fabric 移植版（本地构建引用 `Resharped-2.0.5`） |
| **ForgeConfigApiPort** | `>=26.1.4` | **必需前置** | 驱动 `ModConfigSpec` TOML 双配置体系 |
| **Cardinal Components API** | `8.0.0` | **编译/运行依赖** | SlashBlade 实体组件接口所需（`base` / `entity`） |

---

## ⚔️ 命名刀图鉴

<details open>
<summary><b>1. 湮灭之刃 · 终焉 <code>annihilationbladeex:annihilation_blade</code></b></summary>
<br>

> *「撕裂虚空，终焉裁决。万物因果，尽归寂灭。」*

- **数据包定义**：`src/main/resources/data/annihilationbladeex/slashblade/named_blades/annihilation_blade.json`

| 属性维度 | 参数数值 | 属性维度 | 参数数值 |
| :--- | :--- | :--- | :--- |
| **基础攻击力** | `50.0` (高额爆发) | **最大耐久值** | `2000` |
| **绑定 SA** | `spatial_fracture` (空间破碎·万象裂隙) | **挂载 SE 数量** | `6` 项终焉系核心效果 |
| **核心被动能力** | 绝对庇护、虚空飞行、终焉处决、永昼视界 | **专属快捷键** | <kbd>Left Ctrl</kbd> 切换断空 / <kbd>Shift</kbd> 刹车 |

> [!TIP]
> **核心战斗机制**：
> - **永昼视界**：置于背包、主手或副手时，客户端以光照贴图提供夜视级无药水图标照明，杜绝污染玩家常规状态。
> - **因果裂界连锁**：伤害生效 5 tick 后，在受击中心拉开裂隙并对范围目标执行终焉处决；连锁次数与中心扩散半径均可在配置项 `annihilation_blade.world_rift` 灵活调节。

</details>

<br>

<details open>
<summary><b>2. 魔刀 · 血狱 <code>annihilationbladeex:blood_prison</code></b></summary>
<br>

> *「以血养刃，危机与狂暴交织的嗜血之刀。」*

- **数据包定义**：`src/main/resources/data/annihilationbladeex/slashblade/named_blades/blood_prison.json`

| 属性维度 | 参数数值 | 属性维度 | 参数数值 |
| :--- | :--- | :--- | :--- |
| **基础攻击力** | `16.0` | **最大耐久值** | `2400` |
| **绑定 SA** | `infernal_slaughter` (炼狱·杀戮) | **专属挂载 SE** | `blood_leech` / `spirit_shield` / `phantom_mark` / `wither_edge` |
| **战斗机制** | 濒危灵盾、嗜血续航、幻影印记引爆 | **数值平衡** | 核心机制紧凑封装于源码层，兼顾生存与爆发 |

> [!NOTE]
> **血色战斗循环**：围绕低生命风险加成、百分比吸血续航、濒危强效护盾与幻影剑雨爆发展开，专为高压攻坚与长时间近战肉搏打造。

</details>

<br>

<details open>
<summary><b>3. 最终兵器 · 无尽星空 <code>annihilationbladeex:infinity_stellaris</code></b></summary>
<br>

> *「超越常规概念、掌控宇宙法则的终局兵器。」*

- **数据包定义**：`src/main/resources/data/annihilationbladeex/slashblade/named_blades/infinity_stellaris.json`

| 属性维度 | 参数数值 | 属性维度 | 参数数值 |
| :--- | :--- | :--- | :--- |
| **基础攻击力** | `1,000,000.0` (百万恒星级) | **最大耐久值** | `2,147,483,647` (无限近极限) |
| **绑定 SA** | `vacuum_decay_collapse` (绝对湮灭圈) | **专属挂载 SE** | 熵增蚀解、曲率撕裂、伽马霆暴、宇宙弦切 |
| **核心生存被动** | 无敌、飞行、死亡拦截、/kill 级防御、坠落保护、永昼视界 | **专属快捷键** | <kbd>I</kbd> 开关曲率 AI 锁死 |

> [!IMPORTANT]
> **终局仪式合成**：
> 需要 4 枚湮灭核心、1 枚龙蛋、2 座信标、1 枚下界之星，并献祭一把达到 **`5000` 杀敌**、**`25000` 耀魂**、**`50` 精炼** 的魔刀·血狱方可唤醒。
> 
> **星空专属特性**：
> - 拥有专属流光黑洞与六芒星高阶 Tooltip 重绘视效（可在客户端配置中一键切换）。
> - 按 <kbd>I</kbd> 键可开关 **曲率撕裂 (Curvature Rupture)**，开启后将周围 25 格内符合 PVP/友伤判定的合法目标完全冻结 AI。

</details>

<br>

<details open>
<summary><b>4. 魔龙夜陨 <code>annihilationbladeex:nightfall_dragon</code></b></summary>
<br>

> *「融合混沌魔龙之力，随战斗节奏切换姿态的多元拔刀。」*

- **数据包定义**：`src/main/resources/data/annihilationbladeex/slashblade/named_blades/nightfall_dragon.json`

| 属性维度 | 参数数值 | 属性维度 | 参数数值 |
| :--- | :--- | :--- | :--- |
| **基础攻击力** | `22.0` (随形态升阶) | **最大耐久值** | `2400` |
| **形态切换键** | <kbd>Z</kbd> 键 (主/副手持有状态循环切换) | **视效支持** | 全息激光扫描、3x3 权能芯片、色差故障 |

#### 🔄 三大形态切换状态机：

```mermaid
graph LR
    A["【形态一】封印 · 淬血<br>SA: 夜陨次元斩 · 黯星轮舞<br>SE: 魔血寄生 / 外神伤痕"] -->|"按 Z 键切换"| B["【形态二】觉醒 · 龙魂复苏<br>SA: 鳞之卫 · 魔龙剑环<br>SE: 龙威重域 / 逆鳞剑阵"]
    B -->|"按 Z 键切换"| C["【形态三】终焉 · 神陨夜陨<br>SA: 神陨！！！(宇宙降临)<br>SE: 创世神体 / 虚空结界 / 灭世剑阵"]
    C -->|"按 Z 键切换"| A
```

- **【形态一：封印 · 淬血】**：挂载 `demonic_blood_parasite` 与 `outer_god_scar`。命中无上限叠加魔血印记，施加凋零 V、失明并追加目标 5% 最大生命魔法伤害与真实伤害；SA【夜陨次元斩】以玩家为中心扫描 20 格目标生成 20 连高阶次元斩。
- **【形态二：觉醒 · 龙魂复苏】**：继承形态一，追加 `dragon_pressure_domain` 与 `reverse_scale_hunt`。获得速度 III、力量 III、夜视 III 与伤害吸收 III；SA【鳞之卫】召唤 16 柄直立魔龙幻影剑环绕升空重砸，造成 500% 面板 + 10% 最大生命范围重创并引发展幅震屏。
- **【形态三：终焉 · 神陨夜陨】**：继承龙威与魔血，挂载 `dragon_god_body`、`absolute_annihilation_domain`、`myriad_dragon_blade_storm` 与 `world_cleaving_slash`。常驻创世神体兜底与最高 200 点创世龙盾，普通挥刀追加 20 柄灭世龙刃与 72 格撕裂苍穹剑气；SA【神陨！！！】锁定 120 格焦点产生 72 格强力黑洞漩涡，轰炸 15 轮夜陨星雨，内核坍缩释放全屏冲击波并以紫霄落雷处决半血目标。

</details>

<br>

<details open>
<summary><b>5. 萝莉刀 「萝莉(。>︿<   。)」 <code>annihilationbladeex:loli_blade</code></b></summary>
<br>

> *「高维法则附庸，自带可爱外表与绝对防御/处决契约的特别拔刀。」*

- **数据包定义**：`src/main/resources/data/annihilationbladeex/slashblade/named_blades/loli_blade.json`

| 属性维度 | 参数数值 | 属性维度 | 参数数值 |
| :--- | :--- | :--- | :--- |
| **基础攻击力** | `4.0` (高维法则常数) | **最大耐久值** | `1000` |
| **绑定 SA** | `loli_area_execution` (萝莉审判·Ciallo～) | **绑定 SE** | `loli_facing_execution` (萝莉斩·Ciallo～) |
| **原生满配附魔** | 耐久 X、抢夺 X、多重射击 X、力量 X、灵魂疾行 X、摔落缓冲 X、保护 X、击退 X、经验修补 X |

> [!WARNING]
> **高维契约与绝对防御体系**：
> 1. **主人契约绑定**：首次进入玩家背包自动绑定 UUID，非主人手持完全失去法能。
> 2. **主动处决与专属音效**：手持挥刀触发 48 格扇形 SE 处决，释放 SA 触发 128 格广域服务端全清处决；每次造成伤害播放专属 `loli_success` 音效（内置防爆音高频节流）。
> 3. **多维守卫 (Theseus Guard & Mixin)**：拦截所有伤害来源、非自然死亡、硬移除指令与虚空坠落；实体被非法代码破坏时将在 3 tick 内以同等身份重新构建。
> 4. **高压对抗配置**：可在服务端配置（`COMMON`）中自由配置是否开启 `force_death` 兜底与清空背包等深度对抗项。

</details>

---

## 🔮 SA (Slash Art) 专属战技

| SA 战技名称 | 注册标识 (Registry ID) | 适配武器 | 机制简析与视觉演出 |
| :--- | :--- | :---: | :--- |
| **空间破碎** | `annihilationbladeex:spatial_fracture` | 湮灭之刃 | 以视线落点为锚撕开万象裂隙，扫描广域敌对目标逐一处决并铺设高密度因果裂纹。 |
| **炼狱 · 杀戮** | `annihilationbladeex:infernal_slaughter` | 魔刀·血狱 | 展开猩红血狱领域，领域内全速穿梭追猎敌对单位，附带血色覆盖与粒子爆发。 |
| **绝对湮灭圈** | `annihilationbladeex:vacuum_decay_collapse` | 无尽星空 | 展开 `128×128` 正方绝对湮灭圈持续 5 秒，入圈合法目标直接热寂处决且压制掉落物与方块破坏。 |
| **夜陨次元斩** | `annihilationbladeex:nightfall_judgement_cut` | 魔龙 (形态一) | 锁定 20 格内合法目标，每 5 tick 在敌人脚下或随机补位点引爆次元斩，累计 20 连斩。 |
| **鳞之卫** | `annihilationbladeex:scale_guard` | 魔龙 (形态二) | 召唤 16 柄直立魔龙幻影剑环绕旋转，外展 5 格后升空重砸，造成 500% 面板+10% 最大生命伤害与剧烈震屏。 |
| **神陨！！！** | `annihilationbladeex:cosmic_nightfall_descent` | 魔龙 (形态三) | 锁定 120 格焦点展开 72 格黑洞漩涡，轰炸 15 轮夜陨星雨，伴随坍缩冲击波与 24 道落雷处决半血目标。 |
| **萝莉审判** | `annihilationbladeex:loli_area_execution` | 萝莉刀 | 伴随 `Ciallo～(∠・ω< )⌒☆`，以持刀者为中心展开 128 格无死角服务端全清处决并播放音效。 |

---

## 🌀 SE (Special Effect) 特效体系

模组共内建 **24 项系统化注册 SE**，按法则类别归整如下：

| 分类标牌 | SE 注册标识 | 中文正式名称 | 运行机制与实战表现 |
| :---: | :--- | :--- | :--- |
| <kbd>终焉系</kbd> | `dankong` | 断空 · 瞬狱终闪 | 目标间高速闪现斩杀；支持按住 <kbd>Shift</kbd> 刹车返回，按 <kbd>Left Ctrl</kbd> 切换开关 |
| <kbd>终焉系</kbd> | `world_rift` | 裂界 · 因果伤痕 | 命中后在受击点生成拉扯裂隙，触发范围二次处决并支持连锁扩散 |
| <kbd>终焉系</kbd> | `terminus_echo` | 归墟回响 · 终焉余律 | 沿朝向释放多波交替推进的虚空切割带，连续撕裂前方敌群 |
| <kbd>终焉系</kbd> | `void_dominion` | 虚无权域 · 万象湮灭 | 展开前方广域投影，分批次将区域内敌对目标纳入终焉判定逐个抹除 |
| <kbd>终焉系</kbd> | `causality_collapse`| 因果坍缩 · 连锁抹消 | 寻找最近目标建立因果锚点与连接斩线，触发高密连锁爆破 |
| <kbd>终焉系</kbd> | `starless_judgement`| 星寂裁决 · 断天终判 | 沿视线方向释放宽幅星寂裁决波，按投影判定扫过路径目标执行终判 |
| <kbd>终焉系</kbd> | `phantom_judgement` | 幻影审判 · 九剑星轨 | 环绕幻影剑锁定敌群，随后降下密集剑雨集中审判，地面保留剑体标记 |
| <kbd>终焉系</kbd> | `abyssal_decree` | 归墟天诏 · 星冕敕裁 | 在玩家头顶构筑王权星冕，自上而下逐次降下毁灭敕裁光束 |
| <kbd>血狱系</kbd> | `blood_leech` | 嗜血 · 噬血 | 造成伤害时按比例汲取生命，在高压近身搏杀中提供强力续航 |
| <kbd>血狱系</kbd> | `spirit_shield` | 源流 · 灵盾 | 生命值低于濒危阈值时强行构筑灵盾抵御重创，并赋予抗性提升 |
| <kbd>血狱系</kbd> | `phantom_mark` | 幻影 · 印记 | 连续命中叠加印记，叠满层数后召唤幻影剑雨爆发撕裂目标 |
| <kbd>宇宙系</kbd> | `entropy_dissolution`| 熵增蚀解 | 命中追加 10% 最大生命扣除，满 10 层直接触发热寂归零抹除非玩家实体 |
| <kbd>宇宙系</kbd> | `curvature_rupture` | 曲率撕裂 | 按 <kbd>I</kbd> 键切换；手持时将周围 25 格内合法目标的 AI 彻底锁死 |
| <kbd>宇宙系</kbd> | `gamma_thunderburst`| 伽马霆暴 | 伤害触发持刀者周围 128 格内连续 3 tick 随机降下彩色伽马闪电 |
| <kbd>宇宙系</kbd> | `cosmic_string_cut` | 宇宙弦切 | 挥刀触发局部 5x5x5 星线，切断 128 格立方内所有合法目标 |
| <kbd>魔龙系</kbd> | `demonic_blood_parasite`| 魔血寄生 · 黯焰印记 | 叠加魔血印记，施加凋零 V、失明与 5% 最大生命真伤，满 20 层爆发落剑 |
| <kbd>魔龙系</kbd> | `outer_god_scar` | 外神伤痕 (虚空撕裂) | 封印形态挥刀生成暗紫虚空裂隙与追猎幻影剑 |
| <kbd>魔龙系</kbd> | `dragon_pressure_domain`| 龙威重域 · 诸神余压 | 觉醒形态常驻赋予速度 III、力量 III、夜视 III 与伤害吸收 III |
| <kbd>魔龙系</kbd> | `reverse_scale_hunt`| 逆鳞剑阵 · 燃魂追猎 | 觉醒形态挥刀扫出金紫逆鳞剑阵，挥刀期间获得抗性提升 III 庇护 |
| <kbd>魔龙系</kbd> | `dragon_god_body` | 终焉神像 · 创世神体 | 背包常驻提供死锁兜底、飞行、免疫负面、伤害反弹与最高 200 点创世龙盾 |
| <kbd>魔龙系</kbd> | `absolute_annihilation_domain`| 终焉结界 · 虚空湮灭 | 每秒扫描 64 格内合法目标，剥离护盾与冻结 AI 并处决半血目标 |
| <kbd>魔龙系</kbd> | `myriad_dragon_blade_storm`| 万刃龙魂 · 灭世剑阵 | 普通挥刀追加 20 柄暗金/星空紫灭世龙刃自动追猎 96 格内目标 |
| <kbd>魔龙系</kbd> | `world_cleaving_slash`| 灭界龙威 · 撕裂苍穹 | 挥刀施放 72 格撕裂型虚空剑气并附带同源紫霄闪电 |
| <kbd>萝莉系</kbd> | `loli_facing_execution`| 萝莉斩 · Ciallo～ | 接管原生挥刀 SE 事件，沿视线执行 48 格扇形高压服务端处决 |

---

## 🎮 控制与快捷键说明

模组内置了完善且人性化的热键与动作栏即时反馈系统：

| 控制按键 | 适用武器 | 操作类型 | 机制说明与 HUD 反馈 |
| :---: | :---: | :---: | :--- |
| <kbd>Shift</kbd> (按住) | 湮灭之刃 | 紧急制动 | 防误触与强制刹车：按住时拒绝开启新的断空序列；闪现途中按住则立即刹车并回溯至起点。 |
| <kbd>Left Ctrl</kbd> | 湮灭之刃 | 状态切换 | **断空闪现开关**：自由切换开启/关闭闪现，屏幕动作栏显示提示（`当前闪现：开/关`）。 |
| <kbd>Z</kbd> | 魔龙夜陨 | 循环切换 | **形态切换**：在【封印】➔【觉醒】➔【终焉】三态间循环切换，动作栏实时显示当前形态名称。 |
| <kbd>I</kbd> | 无尽星空 | 状态切换 | **曲率 AI 锁死开关**：开启后将周围 25 格目标 AI 完全挂起，动作栏提示开闭状态。 |

> [!TIP]
> **目标合法性判定安全准则**：  
> 所有普通攻击、SA 战技与 SE 特效的目标选取判定均深度遵循 SlashBlade 原生 `pvp_enable` 与 `friendly_enable` 规范，默认情况下绝不误伤玩家自身、同伴驯服宠物与无害友好生物。

---

## ⚙️ 配置文件体系 (ForgeConfigApiPort)

模组 3.0 移植版采用基于 **ForgeConfigApiPort** 的 `ModConfigSpec` **TOML 双配置体系**（`ModConfig.COMMON` / `ModConfig.CLIENT`），保留了完整的层级结构与延迟防 NPE 读取封装：

- **`COMMON`（服务端权威配置）**：涵盖各命名刀与终极刀的搜索距离、领域半径、粒子密度步长、判定冷却 Tick、最大连锁层级、幻影剑数量与安全开关。
- **`CLIENT`（客户端引擎与视效配置）**：涵盖 3.0 客户端渲染引擎分组（`ClientRenderer` / `StellarisEngine` / `TerminusEngine`）及 Tooltip 渲染开关（保留 `ClientTooltips#enableNightfallDragonRenderer`），支持回退原版提示以兼容背包/HUD 模组。

> [!NOTE]
> 部分旧字段在 `ModConfig.java` 中标注为 `@Deprecated`，属于 3.0 移植期间的过渡兼容项，将在后续阶段统一清理。

---

## 🎨 拔刀剑 OBJ 模型制作指南

本章节整理自 MC 百科《适用于“拔刀剑：重锋”的拔刀剑 obj 模型制作教程》，便于附属开发与自制刀剑资产对接。

### 标准分组命名规范 (Groups)

在导出或制作适用于 SlashBlade Resharped 的 OBJ 模型时，必须规范以下材质组名：

| 模型分组 (Group Name) | 呈现形态与生效视角 |
| :--- | :--- |
| `sheath` | 佩戴在玩家腰间或背部的刀鞘模型（第三人称） |
| `blade` | 正常手持时所展现的完整刀身模型（第三人称） |
| `blade_damaged` | 耐久耗尽后的断刀刀身模型（第三人称） |
| `blade_fragment` | 拔刀断裂时飞出并插在地面的断刃碎片 |
| `effect` | 蓄力释放 SA 或长按时的刀身/刀鞘发光特效层 |
| `item_blade` | 物品栏图标、GUI 面板与快捷栏视角的完整刀形态 |
| `item_damaged` | 物品栏中的断刀图标形态 |
| `blade_luminous` / `sheath_luminous` | *[本项目扩展]* 满光能量流动层渲染分组 |

> [!TIP]
> **Blender 建模注意事项**：
> 1. 导入官方基准模型后，**切勿平移、旋转或缩放基准坐标原点**，必须严格以基准为标尺进行对齐。
> 2. 导出 OBJ 时，务必勾选 `Write Groups` (写入组)，且全部面片必须确保为 **三角面 (Triangulate Faces)**。

---

## 🛠️ 构建与编译指南

本项目使用 **Java 25** 与 Fabric Loom（`1.19-SNAPSHOT`）进行编译。构建前需确保本地已准备好 `gradle.properties` 中指定的 `SlashBlade: Refabricated` 产物路径：

```
libs/SlashBlade-Refabricated/build/libs/SlashBlade-Refabricated-26.1.2-1.5.1-Resharped-2.0.5.jar
```

推荐使用 PowerShell 或 Bash 执行构建：

```bash
# 确保使用 JDK 25
./gradlew --no-daemon clean build --console=plain
```

构建成功后产物输出路径（对应 `archives_base_name` + `version`）：
```
build/libs/annihilationbladeex-2.9.4-hotfix3-26.1.2-fabric.jar
```

---

## 💖 赞助与支持

<div align="center">

<img src="./money.png" width="320" alt="赞助二维码" style="border-radius: 8px; box-shadow: 0 4px 12px rgba(0,0,0,0.15);" />

<br>

> **制作不易，如果觉得模组好玩，欢迎支持作者买杯咖啡！**  
> ⚠️ **温馨提示**：若自身经济拮据请**绝对不要**赞助，照顾好自己的生活最重要！祝君安好！

</div>

---

## 📝 版本与移植说明 (26.1.2 Fabric)

- **`2.9.4-hotfix3-26.1.2-fabric`（当前 `gradle.properties` 版本 / 3.0 移植存档阶段）**：
  - 面向 Minecraft `26.1.2`、Fabric Loader `0.20.1`、Java `25` 与 SlashBlade: Refabricated `>=26.1.2-1.5.1`。
  - 使用 `ForgeConfigApiPort`（`ModConfigSpec` TOML 双配置）与 `Cardinal Components API`（`8.0.0`），已接入 3.0 客户端引擎配置分组。
  - 注册 **5 把命名刀**、**7 项 SA** 与 **22 项 SE**；部分代码与文档仍在 3.0 移植完善中。
