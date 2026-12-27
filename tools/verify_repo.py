#!/usr/bin/env python3
"""
拔刀剑：终焉藏刀阁（1.20.1 Forge）仓库静态资源与着色器门禁校验脚本。

供本地开发与 GitHub Actions 共用，零第三方依赖（仅使用 Python 3.9+ 标准库）：
  1. 全仓受跟踪文本文件 UTF-8 无 BOM 校验；
  2. 全仓 JSON 语法校验；
  3. 四语言 lang/{zh_cn,en_us,zh_tw,zh_hk}.json 键集合 100% 对齐；
  4. sounds.json 与 sounds/**/*.ogg 双向 1:1 映射及 OggS 文件头校验；
  5. model/*.obj 0 重名分组、0 零长度法线、流式顶点/纹理/法线索引边界校验；
  6. shaders/core/**/*.json 必含 "blend"、vsh/fsh 存在性、无孤儿着色器与 #moj_import 引用闭环；
  7. 可选 --check-glsl：调用 glslangValidator 对展开 #moj_import 后的全部着色器程序执行离线编译与跨阶段链接校验。
"""

from __future__ import annotations

import argparse
import concurrent.futures
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from typing import Dict, List, Optional, Sequence, Set, Tuple

ROOT = pathlib.Path(__file__).resolve().parent.parent
ASSETS_ROOT = ROOT / "src" / "main" / "resources" / "assets" / "annihilationblade"
LANG_DIR = ASSETS_ROOT / "lang"
SOUNDS_JSON = ASSETS_ROOT / "sounds.json"
SOUNDS_DIR = ASSETS_ROOT / "sounds"
MODEL_DIR = ASSETS_ROOT / "model"
SHADERS_ROOT = ASSETS_ROOT / "shaders"
SHADERS_CORE_DIR = SHADERS_ROOT / "core"
SHADERS_INCLUDE_DIR = SHADERS_ROOT / "include"
SHADERS_TBO_DIRS = (SHADERS_ROOT / "stellaris", SHADERS_ROOT / "nightfall")

TEXT_EXTENSIONS = {
    ".java",
    ".json",
    ".glsl",
    ".fsh",
    ".vsh",
    ".toml",
    ".yml",
    ".yaml",
    ".md",
    ".obj",
    ".properties",
    ".txt",
    ".ps1",
    ".py",
}

EXPECTED_LANGS = ("zh_cn.json", "en_us.json", "zh_tw.json", "zh_hk.json")
MOJ_IMPORT_RE = re.compile(r"^\s*#moj_import\s*<([^>]+)>\s*$", re.MULTILINE)
VERSION_DIRECTIVE_RE = re.compile(r"^\s*#version\s+.*$", re.MULTILINE)

# 仅在 Gradle 缓存尚无 client-extra.jar（冷缓存）时使用的原版头文件最小签名桩
VANILLA_INCLUDE_STUBS: Dict[str, str] = {
    "fog.glsl": (
        "vec4 linear_fog(vec4 inColor, float vertexDistance, float fogStart, float fogEnd, vec4 fogColor) {\n"
        "    if (vertexDistance <= fogStart) { return inColor; }\n"
        "    float f = vertexDistance < fogEnd ? smoothstep(fogStart, fogEnd, vertexDistance) : 1.0;\n"
        "    return vec4(mix(inColor.rgb, fogColor.rgb, f * fogColor.a), inColor.a);\n"
        "}\n"
        "float linear_fog_fade(float vertexDistance, float fogStart, float fogEnd) {\n"
        "    if (vertexDistance <= fogStart) { return 1.0; }\n"
        "    if (vertexDistance >= fogEnd) { return 0.0; }\n"
        "    return smoothstep(fogEnd, fogStart, vertexDistance);\n"
        "}\n"
        "float fog_distance(mat4 modelViewMat, vec3 pos, int shape) {\n"
        "    return length((modelViewMat * vec4(pos, 1.0)).xyz);\n"
        "}\n"
    ),
    "light.glsl": (
        "#define MINECRAFT_LIGHT_POWER (0.6)\n"
        "#define MINECRAFT_AMBIENT_LIGHT (0.4)\n"
        "vec4 minecraft_mix_light(vec3 lightDir0, vec3 lightDir1, vec3 normal, vec4 color) {\n"
        "    return color;\n"
        "}\n"
        "vec4 minecraft_sample_lightmap(sampler2D lightMap, ivec2 uv) {\n"
        "    return texture(lightMap, clamp(vec2(uv) / 256.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0)));\n"
        "}\n"
    ),
}


def list_tracked_files() -> List[pathlib.Path]:
    """优先通过 git ls-files 列出已跟踪与未忽略的新建文件，无 Git 环境时回退扫描源码与配置目录。"""
    try:
        out = subprocess.check_output(
            ["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard"],
            cwd=str(ROOT),
            stderr=subprocess.DEVNULL,
        )
        paths: List[pathlib.Path] = []
        for raw in out.split(b"\x00"):
            if not raw:
                continue
            rel = raw.decode("utf-8")
            p = ROOT / rel
            if p.is_file():
                paths.append(p)
        if paths:
            return paths
    except Exception:
        pass

    ignored = {
        ".git",
        ".gradle",
        "build",
        "bin",
        "run",
        "logs",
        "libs",
        "doc",
        "临时",
        ".VSCodeCounter",
        "__pycache__",
    }
    paths = []
    for dirpath, dirnames, filenames in os.walk(ROOT):
        dirnames[:] = [d for d in dirnames if d not in ignored]
        for fn in filenames:
            paths.append(pathlib.Path(dirpath) / fn)
    return sorted(paths)


def rel_str(path: pathlib.Path) -> str:
    return path.relative_to(ROOT).as_posix()


def check_encoding_and_json(tracked: Sequence[pathlib.Path], errors: List[str]) -> Tuple[int, int]:
    text_count = 0
    json_count = 0
    for p in tracked:
        ext = p.suffix.lower()
        if ext not in TEXT_EXTENSIONS:
            continue
        text_count += 1
        raw = p.read_bytes()
        if raw.startswith(b"\xef\xbb\xbf"):
            errors.append(f"[BOM] 发现 UTF-8 BOM: {rel_str(p)}")
        try:
            text = raw.decode("utf-8")
        except UnicodeDecodeError as exc:
            errors.append(f"[UTF-8] 解码失败 {rel_str(p)}: {exc}")
            continue

        if ext == ".json":
            json_count += 1
            try:
                json.loads(text)
            except json.JSONDecodeError as exc:
                errors.append(f"[JSON] 语法错误 {rel_str(p)}: {exc}")
    return text_count, json_count


def check_languages(errors: List[str]) -> int:
    lang_keys: Dict[str, Set[str]] = {}
    for name in EXPECTED_LANGS:
        p = LANG_DIR / name
        if not p.is_file():
            errors.append(f"[LANG] 缺少语言文件: {rel_str(p)}")
            continue
        data = json.loads(p.read_text(encoding="utf-8"))
        if not isinstance(data, dict):
            errors.append(f"[LANG] 根节点不是对象: {rel_str(p)}")
            continue
        lang_keys[name] = set(data.keys())

    if "zh_cn.json" not in lang_keys:
        return 0
    base = lang_keys["zh_cn.json"]
    for name, keys in lang_keys.items():
        missing = sorted(base - keys)
        extra = sorted(keys - base)
        if missing:
            errors.append(f"[LANG] {name} 缺失 {len(missing)} 个键（示例: {missing[:5]}）")
        if extra:
            errors.append(f"[LANG] {name} 多出 {len(extra)} 个键（示例: {extra[:5]}）")
    return len(base)


def check_sounds(errors: List[str]) -> Tuple[int, int]:
    if not SOUNDS_JSON.is_file():
        errors.append(f"[SOUND] 缺少 {rel_str(SOUNDS_JSON)}")
        return 0, 0
    sounds_data = json.loads(SOUNDS_JSON.read_text(encoding="utf-8"))
    referenced: Set[str] = set()
    for event_name, body in sounds_data.items():
        if not isinstance(body, dict) or not isinstance(body.get("sounds"), list):
            errors.append(f"[SOUND] sounds.json 事件格式异常: {event_name}")
            continue
        for entry in body["sounds"]:
            raw_name = entry if isinstance(entry, str) else entry.get("name", "")
            if not isinstance(raw_name, str) or not raw_name:
                errors.append(f"[SOUND] sounds.json 事件 {event_name} 含空音频项")
                continue
            if raw_name.startswith("annihilationblade:"):
                referenced.add(raw_name.split(":", 1)[1] + ".ogg")

    actual_files = sorted(SOUNDS_DIR.rglob("*.ogg")) if SOUNDS_DIR.is_dir() else []
    actual: Set[str] = set()
    for p in actual_files:
        rel = p.relative_to(SOUNDS_DIR).as_posix()
        actual.add(rel)
        head = p.read_bytes()[:4]
        if head != b"OggS":
            errors.append(f"[SOUND] 非法 Ogg 文件头（{head!r}）: {rel_str(p)}")

    missing = sorted(referenced - actual)
    unreferenced = sorted(actual - referenced)
    if missing:
        errors.append(f"[SOUND] sounds.json 引用但缺失 .ogg（{len(missing)}）: {missing[:10]}")
    if unreferenced:
        errors.append(f"[SOUND] 存在未在 sounds.json 注册的孤儿 .ogg（{len(unreferenced)}）: {unreferenced[:10]}")
    return len(sounds_data), len(actual)


def check_obj_models(errors: List[str]) -> int:
    obj_files = sorted(MODEL_DIR.glob("*.obj")) if MODEL_DIR.is_dir() else []
    for obj in obj_files:
        v_count = 0
        vt_count = 0
        vn_count = 0
        groups: List[str] = []
        zero_normals = 0
        oob_errors = 0

        for line_no, raw_line in enumerate(obj.read_text(encoding="utf-8").splitlines(), 1):
            line = raw_line.strip()
            if not line or line.startswith("#"):
                continue
            parts = line.split()
            tag = parts[0]
            if tag == "v":
                v_count += 1
            elif tag == "vt":
                vt_count += 1
            elif tag == "vn":
                vn_count += 1
                if len(parts) < 4:
                    errors.append(f"[OBJ] {obj.name}:{line_no} 法线分量不足")
                    continue
                nx, ny, nz = float(parts[1]), float(parts[2]), float(parts[3])
                if nx * nx + ny * ny + nz * nz < 1e-8:
                    zero_normals += 1
            elif tag == "g":
                groups.append(line[2:].strip())
            elif tag == "f":
                for vert in parts[1:]:
                    tokens = vert.split("/")
                    # 检查流式索引：必须指向当前行之前已经声明的 v/vt/vn
                    checks = (
                        (0, v_count, "v"),
                        (1, vt_count, "vt"),
                        (2, vn_count, "vn"),
                    )
                    for idx_pos, limit, kind in checks:
                        if idx_pos < len(tokens) and tokens[idx_pos]:
                            val = int(tokens[idx_pos])
                            if val == 0 or (val > 0 and val > limit) or (val < 0 and -val > limit):
                                oob_errors += 1
                                if oob_errors <= 3:
                                    errors.append(
                                        f"[OBJ] {obj.name}:{line_no} {kind} 索引越界（{val} / 当前已定义 {limit}）"
                                    )

        dups = sorted({g for g in groups if groups.count(g) > 1})
        if dups:
            errors.append(f"[OBJ] {obj.name} 存在重名分组 g: {dups}")
        if zero_normals > 0:
            errors.append(f"[OBJ] {obj.name} 存在 {zero_normals} 条零长度法线 vn")
        if oob_errors > 3:
            errors.append(f"[OBJ] {obj.name} 共发现 {oob_errors} 处索引越界")
    return len(obj_files)


def collect_shader_programs(errors: List[str]) -> Tuple[List[Tuple[str, pathlib.Path, pathlib.Path]], int]:
    """校验 core/*.json 与 tbo 着色器元数据、blend 声明、无孤儿文件与 #moj_import 目标。"""
    programs: List[Tuple[str, pathlib.Path, pathlib.Path]] = []
    used_files: Set[pathlib.Path] = set()

    core_jsons = sorted(SHADERS_CORE_DIR.rglob("*.json"))
    for jp in core_jsons:
        rel = jp.relative_to(SHADERS_CORE_DIR).as_posix()
        data = json.loads(jp.read_text(encoding="utf-8"))
        if "blend" not in data or not isinstance(data["blend"], dict):
            errors.append(f"[SHADER] 缺少标准 blend 声明: {rel_str(jp)}")

        resolved: Dict[str, Optional[pathlib.Path]] = {"vertex": None, "fragment": None}
        for key, ext in (("vertex", ".vsh"), ("fragment", ".fsh")):
            val = data.get(key)
            if not isinstance(val, str) or not val:
                errors.append(f"[SHADER] {rel} 缺少 {key} 字段")
                continue
            if val.startswith("annihilationblade:"):
                target = (SHADERS_CORE_DIR / (val.split(":", 1)[1] + ext)).resolve()
                used_files.add(target)
                if not target.is_file():
                    errors.append(f"[SHADER] {rel} 引用的 {key} 文件不存在: {val}{ext}")
                else:
                    resolved[key] = target
        if resolved["vertex"] and resolved["fragment"]:
            programs.append((rel, resolved["vertex"], resolved["fragment"]))

    # 检查 core 目录下是否存在未被引用的孤儿 .vsh / .fsh
    all_core_stages = {
        p.resolve()
        for p in list(SHADERS_CORE_DIR.rglob("*.vsh")) + list(SHADERS_CORE_DIR.rglob("*.fsh"))
    }
    for orphan in sorted(all_core_stages - used_files):
        errors.append(f"[SHADER] 发现未被 JSON 引用的孤儿着色器: {rel_str(orphan)}")

    # 纳入 TBO 实例化着色器（shaders/stellaris/*.vsh + shaders/nightfall/*.vsh）
    tbo_sources: List[pathlib.Path] = []
    for tbo_dir in SHADERS_TBO_DIRS:
        if tbo_dir.is_dir():
            for vp in sorted(tbo_dir.glob("*.vsh")):
                fp = vp.with_suffix(".fsh")
                tbo_sources.append(vp)
                if not fp.is_file():
                    errors.append(f"[SHADER] TBO 顶点着色器缺少配对片元着色器: {rel_str(vp)}")
                else:
                    tbo_sources.append(fp)
                    programs.append((f"{tbo_dir.name}/{vp.stem}", vp.resolve(), fp.resolve()))

    # 校验全部着色器文件的 #version 首行规则与 #moj_import 目标存在性及无循环引用
    include_files = sorted(SHADERS_INCLUDE_DIR.glob("*.glsl")) if SHADERS_INCLUDE_DIR.is_dir() else []
    all_shader_sources = (
        sorted(SHADERS_CORE_DIR.rglob("*.vsh"))
        + sorted(SHADERS_CORE_DIR.rglob("*.fsh"))
        + tbo_sources
        + include_files
    )
    for src_path in all_shader_sources:
        txt = src_path.read_text(encoding="utf-8")
        if src_path.suffix in {".vsh", ".fsh"}:
            first_line = next((ln.strip() for ln in txt.splitlines() if ln.strip()), "")
            if not first_line.startswith("#version"):
                errors.append(f"[SHADER] 首行非 #version 指令: {rel_str(src_path)}")
        for m in MOJ_IMPORT_RE.finditer(txt):
            target_id = m.group(1).strip()
            if target_id.startswith("annihilationblade:"):
                inc_name = target_id.split(":", 1)[1]
                inc_path = SHADERS_INCLUDE_DIR / inc_name
                if not inc_path.is_file():
                    errors.append(f"[SHADER] {rel_str(src_path)} 引用的 include 不存在: {target_id}")
            else:
                inc_name = target_id.split(":", 1)[1] if target_id.startswith("minecraft:") else target_id
                if inc_name not in VANILLA_INCLUDE_STUBS:
                    errors.append(f"[SHADER] {rel_str(src_path)} 引用了未登记的外部 include: {target_id}")

    return programs, len(include_files)


def load_vanilla_includes() -> Dict[str, str]:
    """优先从本地 Gradle 缓存的 client-extra.jar 读取原版着色器 include，缺省回退标准签名桩。"""
    result = dict(VANILLA_INCLUDE_STUBS)
    candidates: List[pathlib.Path] = []
    gradle_home = os.environ.get("GRADLE_USER_HOME")
    if gradle_home:
        candidates.append(pathlib.Path(gradle_home))
    candidates.append(pathlib.Path.home() / ".gradle")

    for base in candidates:
        jar_path = base / "caches" / "forge_gradle" / "minecraft_repo" / "versions" / "1.20.1" / "client-extra.jar"
        if jar_path.is_file():
            try:
                with zipfile.ZipFile(jar_path, "r") as zf:
                    for name in list(result.keys()):
                        entry = f"assets/minecraft/shaders/include/{name}"
                        if entry in zf.namelist():
                            raw = zf.read(entry).decode("utf-8")
                            result[name] = VERSION_DIRECTIVE_RE.sub("", raw)
                return result
            except Exception:
                pass
    return result


def expand_moj_imports(
    key: str,
    src: str,
    vanilla_includes: Dict[str, str],
    stack: Set[str],
) -> str:
    if key in stack:
        raise ValueError(f"循环 #moj_import: {key}")
    next_stack = set(stack)
    next_stack.add(key)

    def repl(match: re.Match[str]) -> str:
        raw = match.group(1).strip()
        if raw.startswith("annihilationblade:"):
            inc_name = raw.split(":", 1)[1]
            inc_path = (SHADERS_INCLUDE_DIR / inc_name).resolve()
            inc_src = VERSION_DIRECTIVE_RE.sub("", inc_path.read_text(encoding="utf-8"))
            return expand_moj_imports(str(inc_path), inc_src, vanilla_includes, next_stack)
        inc_name = raw.split(":", 1)[1] if raw.startswith("minecraft:") else raw
        if inc_name not in vanilla_includes:
            raise ValueError(f"缺少外部 include: {raw}")
        return expand_moj_imports(f"minecraft:{inc_name}", vanilla_includes[inc_name], vanilla_includes, next_stack)

    return MOJ_IMPORT_RE.sub(repl, src)


def check_glsl_with_glslang(
    programs: Sequence[Tuple[str, pathlib.Path, pathlib.Path]],
    glslang_bin: str,
    errors: List[str],
) -> Tuple[int, int]:
    vanilla_includes = load_vanilla_includes()
    passed = 0
    failed = 0

    with tempfile.TemporaryDirectory(prefix="ab_glsl_verify_") as tmp:
        tmp_dir = pathlib.Path(tmp)

        def verify_one(idx: int, label: str, vpath: pathlib.Path, fpath: pathlib.Path) -> Tuple[str, Optional[str]]:
            try:
                v_src = expand_moj_imports(str(vpath), vpath.read_text(encoding="utf-8"), vanilla_includes, set())
                f_src = expand_moj_imports(str(fpath), fpath.read_text(encoding="utf-8"), vanilla_includes, set())
            except Exception as exc:
                return label, f"预处理失败: {exc}"

            vs_file = tmp_dir / f"p{idx:04d}.vert"
            fs_file = tmp_dir / f"p{idx:04d}.frag"
            vs_file.write_text(v_src, encoding="utf-8", newline="\n")
            fs_file.write_text(f_src, encoding="utf-8", newline="\n")

            proc = subprocess.run(
                [glslang_bin, "-l", str(vs_file), str(fs_file)],
                capture_output=True,
                text=True,
                encoding="utf-8",
                errors="replace",
            )
            if proc.returncode != 0:
                msg = (proc.stdout + "\n" + proc.stderr).strip()
                return label, msg
            return label, None

        workers = min(8, max(2, os.cpu_count() or 4))
        with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as pool:
            futs = [
                pool.submit(verify_one, idx, label, vp, fp)
                for idx, (label, vp, fp) in enumerate(programs)
            ]
            for fut in concurrent.futures.as_completed(futs):
                label, err = fut.result()
                if err is None:
                    passed += 1
                else:
                    failed += 1
                    errors.append(f"[GLSL] {label} 编译/链接失败:\n{err}")

    return passed, failed


def main() -> int:
    parser = argparse.ArgumentParser(description="AnnihilationBlade 1.20.1 Forge 仓库静态与着色器门禁校验")
    parser.add_argument("--check-glsl", action="store_true", help="使用 glslangValidator 校验全部着色器语法与链接")
    parser.add_argument("--glslang", default="", help="显式指定 glslangValidator 可执行文件路径")
    parser.add_argument("--summary-file", default="", help="可选：将 Markdown 摘要追加到指定文件（如 GITHUB_STEP_SUMMARY）")
    args = parser.parse_args()

    errors: List[str] = []
    tracked = list_tracked_files()
    text_count, json_count = check_encoding_and_json(tracked, errors)
    lang_key_count = check_languages(errors)
    sound_events, ogg_count = check_sounds(errors)
    obj_count = check_obj_models(errors)
    programs, include_count = collect_shader_programs(errors)

    glsl_status = "未启用（传入 --check-glsl 可开启）"
    if args.check_glsl:
        glslang_bin = args.glslang or shutil.which("glslangValidator") or shutil.which("glslang") or ""
        if not glslang_bin or not pathlib.Path(glslang_bin).is_file():
            errors.append("[GLSL] 启用了 --check-glsl 但未找到 glslangValidator 可执行文件")
            glsl_status = "缺失 glslangValidator"
        else:
            passed, failed = check_glsl_with_glslang(programs, glslang_bin, errors)
            glsl_status = f"{passed}/{len(programs)} 通过（失败 {failed}）"

    summary_lines = [
        "### 仓库静态与资源校验摘要",
        "",
        "| 校验维度 | 结果 |",
        "| :--- | :--- |",
        f"| UTF-8 无 BOM 文本文件 | `{text_count}` 个文件 |",
        f"| JSON 语法校验 | `{json_count}` 个文件 |",
        f"| 四语言键对齐 (`zh_cn/en_us/zh_tw/zh_hk`) | `{lang_key_count}` 键一致 |",
        f"| 音频映射 (`sounds.json` ↔ `.ogg` + `OggS` 头) | `{sound_events}` 事件 / `{ogg_count}` 音轨 |",
        f"| OBJ 3D 模型（重名组 / 零法线 / 索引边界） | `{obj_count}` 份模型 |",
        f"| 着色器配置（`blend` / 引用 / `#moj_import`） | `{len(programs)}` 组程序 / `{include_count}` 公共库 |",
        f"| GLSL 离线编译链接 (`glslangValidator -l`) | {glsl_status} |",
        f"| 错误总数 | **`{len(errors)}`** |",
        "",
    ]

    print("\n".join(summary_lines))
    if args.summary_file:
        with open(args.summary_file, "a", encoding="utf-8", newline="\n") as fp:
            fp.write("\n".join(summary_lines) + "\n")

    if errors:
        print("发现以下校验失败项：", file=sys.stderr)
        for item in errors:
            print(f"  - {item}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
