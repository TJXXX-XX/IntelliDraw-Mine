""" Manim video rendering service (Full Merged Version - Fixed Symbols) """
import os
import re
import shutil
import asyncio
import uuid
import sys
from typing import Optional
from config import EXTERNAL_URL, TEMP_DIR, VIDEO_OUTPUT_DIR, normalize_base_url

class ManimService:
    # 1. 恢复队友完整的 Unicode 映射表 (包含上下标、运算符、几何符号)
    _UNICODE_FALLBACK_MAP = str.maketrans({
        "\u2080": "0", "\u2081": "1", "\u2082": "2", "\u2083": "3", "\u2084": "4",
        "\u2085": "5", "\u2086": "6", "\u2087": "7", "\u2088": "8", "\u2089": "9",
        "\u208a": "+", "\u208b": "-", "\u208c": "=",
        "\u2070": "0", "\u00b9": "1", "\u00b2": "2", "\u00b3": "3", "\u2074": "4",
        "\u2075": "5", "\u2076": "6", "\u2077": "7", "\u2078": "8", "\u2079": "9",
        "\u207a": "+", "\u207b": "-", "\u207c": "=",
    })

    def __init__(self):
        self.video_output_dir = VIDEO_OUTPUT_DIR
        self.temp_dir = TEMP_DIR
        os.makedirs(self.video_output_dir, exist_ok=True)
        os.makedirs(self.temp_dir, exist_ok=True)

    async def render_video(self, manim_code: str, public_base_url: Optional[str] = None) -> Optional[str]:
        print(f"[ManimService DEBUG] 开始渲染视频，原始代码长度: {len(manim_code)}")
        video_id = str(uuid.uuid4())[:8]
        script_path = os.path.join(self.temp_dir, f"scene_{video_id}.py")
        try:
            # 2. 清洗逻辑 (Markdown 提取 + 符号预处理)
            cleaned_code = self._sanitize_manim_code(manim_code)
            if not cleaned_code:
                print("[ManimService] 清洗后代码为空")
                return None

            # 3. 注入关键的 SafeText 处理逻辑 (这是符号正常显示的核心)
            final_code = self._apply_manim_compat_fallbacks(cleaned_code)

            with open(script_path, "w", encoding="utf-8") as file_obj:
                file_obj.write(final_code)

            scene_name = self._extract_scene_name(final_code) or "SolutionScene"
            output_file = await self._run_manim(script_path, scene_name, video_id)

            if output_file and os.path.exists(output_file):
                final_filename = f"solution_{video_id}.mp4"
                final_path = os.path.join(self.video_output_dir, final_filename)
                shutil.move(output_file, final_path)
                base_url = normalize_base_url(public_base_url or EXTERNAL_URL)
                return f"{base_url}/static/videos/{final_filename}"
            return None
        except Exception as exc:
            print(f"[ManimService] 严重异常: {exc}")
            return None
        finally:
            if os.path.exists(script_path):
                os.remove(script_path)

    # --- 核心：符号预处理与代码清洗 ---
    def _sanitize_manim_code(self, raw_code: str) -> str:
        code = (raw_code or "").replace("\ufeff", "").strip()
        fenced = re.search(r"```(?:python|py)?\s*([\s\S]*?)```", code, flags=re.IGNORECASE)
        if fenced:
            code = fenced.group(1).strip()

        # 移除多余的标签
        code = re.sub(r"^```[a-zA-Z]*\s*", "", code)
        code = re.sub(r"\s*```$", "", code)

        # 转换上下标数字
        code = code.translate(self._UNICODE_FALLBACK_MAP)

        # 队友的特殊占位符处理 (解决渲染出不来的方块符号)
        code = code.replace("\ufffd", "")
        code = code.replace("\u25a1\u25a1", " perp ")
        code = code.replace("\u25a1", "1")
        code = code.replace("\u25a0", "1")
        code = code.replace("\u25fb", "1")
        code = code.replace("\u25fc", "1")

        return code

    def _apply_manim_compat_fallbacks(self, code: str) -> str:
        """
        注入 API 兼容性补丁和 SafeText 逻辑。
        核心修复：确保注入的 Python 脚本中正则转义字符在 write() 写入文件后依然有效。
        """
        # 1. 处理相机 API 差异 (针对不同 Manim 版本)
        guarded_calls = [
            "set_camera_orientation",
            "move_camera",
            "begin_ambient_camera_rotation",
            "stop_ambient_camera_rotation"
        ]
        for method in guarded_calls:
            code = re.sub(
                rf"(?m)^(\s*)self\.{method}\((.*)\)\s*$",
                rf"\1if hasattr(self, '{method}'):\n\1 self.{method}(\2)",
                code
            )

        # 2. 转换所有的文本调用为 Safe 版本
        transformed = re.sub(r"\bMathTex\s*\(", "SafeMathTex(", code)
        transformed = re.sub(r"\bTex\s*\(", "SafeTex(", transformed)
        transformed = re.sub(r"\bText\s*\(", "SafeText(", transformed)

        # 3. 注入庞大的替换表逻辑 (Wrapper)
        # 注意：这里的反斜杠经过了特殊处理，确保写入 .py 文件后正则依然是正确的 \\triangle
        wrapper = r"""
# ---- auto compatibility: safe Text/Tex fallback ----
import re

def _safe_plain_text(*parts):
    text = "".join(str(p) for p in parts)
    
    # Unicode 符号直接替换
    replacements = {
        "\u22a5": " perp ", 
        "\u2225": " parallel ", 
        "\u2220": " angle ", 
        "\u25b3": " triangle ", 
        "\u2218": " circ ", 
        "\u03c0": "pi",
        "\u2264": " leq ", 
        "\u2265": " geq ", 
        "\u2260": " neq ",
        "\u2248": " approx ",
        "\u221e": " infty "
    }
    for src, target in replacements.items():
        text = text.replace(src, target)
    
    # 核心：将 LaTeX 关键字转回 Unicode 以便在 Text 中显示
    # 使用原始字符串 r"" 配合四反斜杠，确保生成的文件里是 re.sub(r"\\triangle", ...)
        # 建议直接替换 wrapper 字符串内部的 token_map 部分
        token_map = {
        # --- 复合几何 ---
        "rttriangle": "Rt\u25b3", "rt": "Rt",
        "isosceles": "\u7b49\u8170\u25b3", "equilateral": "\u7b49\u8fb9\u25b3", # 等腰/等边
        
        # --- 基础几何 ---
        "triangle": "\u25b3", "angle": "\u2220", "perp": "\u22a5", "parallel": "\u2225",
        "circ": "\u2218", "square": "\u25fb", "rect": "\u25ad", "odot": "\u2299",
        "arc": "\u2312", "degree": "\u00b0", "sim": "\u223d", "cong": "\u2245",
        "prime": "\u2032",

        # --- 希腊字母 ---
        "alpha": "\u03b1", "beta": "\u03b2", "gamma": "\u03b3", "delta": "\u03b4",
        "epsilon": "\u03b5", "zeta": "\u03b6", "eta": "\u03b7", "theta": "\u03b8",
        "lambda": "\u03bb", "mu": "\u03bc", "pi": "\u03c0", "sigma": "\u03c3", 
        "phi": "\u03c6", "omega": "\u03c9", "Delta": "\u0394", "Omega": "\u03a9",

        # --- 逻辑与运算 ---
        "times": "\u00d7", "div": "\u00f7", "cdot": "\u00b7", "pm": "\u00b1",
        "leq": "\u2264", "geq": "\u2265", "neq": "\u2260", "approx": "\u2248",
        "infty": "\u221e", "because": "\u2235", "therefore": "\u2234",
        "in": "\u2208", "notin": "\u2209", "cup": "\u222a", "cap": "\u2229",
        "sqrt": "\u221a"
    }
    
    for k, v in token_map.items():
        # 这里动态构造正则，匹配带反斜杠的关键字，如 \triangle
        reg_pattern = r"\\" + k + r"\b"
        text = re.sub(reg_pattern, v, text)
        
    # 处理 * 转乘号
    text = text.replace("*", "\u00d7")
    return text

def SafeText(*args, **kwargs):
    from manim import Text
    # 过滤掉不支持的参数
    kwargs.pop("tex_environment", None)
    safe_args = tuple(_safe_plain_text(a) for a in args)
    return Text(*safe_args, **kwargs)

def SafeTex(*args, **kwargs):
    from manim import Tex
    try:
        return Tex(*args, **kwargs)
    except Exception:
        return SafeText(*args, **kwargs)

def SafeMathTex(*args, **kwargs):
    from manim import MathTex
    try:
        return MathTex(*args, **kwargs)
    except Exception:
        # 如果 MathTex 失败，尝试退回到 Tex，最后退回到 Text
        return SafeTex(*args, **kwargs)
# ---- end auto compatibility ----
"""
        # 4. 插入到代码中 (确保在所有类定义之前)
        if "from manim import *" in transformed:
            return transformed.replace("from manim import *", "from manim import *\n" + wrapper, 1)

        return wrapper + "\n" + transformed

    async def _run_manim(self, script_path: str, scene_name: str, video_id: str) -> Optional[str]:
        try:
            # 采用你原来的稳定执行命令
            cmd = [sys.executable, "-m", "manim", "-ql", "--format", "mp4", "-o", f"solution_{video_id}", script_path, scene_name]
            process = await asyncio.create_subprocess_exec(*cmd, stdout=asyncio.subprocess.PIPE, stderr=asyncio.subprocess.PIPE)
            await process.communicate()

            # 采用你的双重路径搜索逻辑
            media_dir = os.path.join(os.path.dirname(script_path), "media", "videos")
            if os.path.exists(media_dir):
                for root, _, files in os.walk(media_dir):
                    for f in files:
                        if f.endswith(".mp4") and video_id in f: return os.path.join(root, f)

            media_dir_alt = os.path.join(os.getcwd(), "media", "videos")
            if os.path.exists(media_dir_alt):
                for root, _, files in os.walk(media_dir_alt):
                    for f in files:
                        if f.endswith(".mp4") and video_id in f: return os.path.join(root, f)
            return None
        except Exception: return None

    def _extract_scene_name(self, code: str) -> Optional[str]:
        match = re.search(r"class\s+(\w+)\s*\([^)]*Scene[^)]*\)", code)
        return match.group(1) if match else None

manim_service = ManimService()