"""
Manim video rendering service.
"""
import os
import re
import shutil
import uuid
from typing import Optional

from config import EXTERNAL_URL, TEMP_DIR, VIDEO_OUTPUT_DIR, normalize_base_url


class ManimService:
    _UNICODE_FALLBACK_MAP = str.maketrans(
        {
            "\u2080": "0",
            "\u2081": "1",
            "\u2082": "2",
            "\u2083": "3",
            "\u2084": "4",
            "\u2085": "5",
            "\u2086": "6",
            "\u2087": "7",
            "\u2088": "8",
            "\u2089": "9",
            "\u208a": "+",
            "\u208b": "-",
            "\u208c": "=",
            "\u2070": "0",
            "\u00b9": "1",
            "\u00b2": "2",
            "\u00b3": "3",
            "\u2074": "4",
            "\u2075": "5",
            "\u2076": "6",
            "\u2077": "7",
            "\u2078": "8",
            "\u2079": "9",
            "\u207a": "+",
            "\u207b": "-",
            "\u207c": "=",
        }
    )

    def __init__(self):
        self.video_output_dir = VIDEO_OUTPUT_DIR
        self.temp_dir = TEMP_DIR

    async def render_video(self, manim_code: str, public_base_url: Optional[str] = None) -> Optional[str]:
        video_id = str(uuid.uuid4())[:8]
        script_path = os.path.join(self.temp_dir, f"scene_{video_id}.py")

        try:
            cleaned_code = self._sanitize_manim_code(manim_code)
            if not cleaned_code:
                print("Manim code is empty after sanitization.")
                return None

            with open(script_path, "w", encoding="utf-8") as file_obj:
                file_obj.write(cleaned_code)

            scene_name = self._extract_scene_name(cleaned_code) or "SolutionScene"
            output_file = await self._run_manim(script_path, scene_name, video_id)

            if output_file and os.path.exists(output_file):
                final_filename = f"solution_{video_id}.mp4"
                final_path = os.path.join(self.video_output_dir, final_filename)
                shutil.move(output_file, final_path)
                base_url = normalize_base_url(public_base_url or EXTERNAL_URL)
                return f"{base_url}/static/videos/{final_filename}"
            return None
        except Exception as exc:
            print(f"Manim render failed: {exc}")
            return None
        finally:
            if os.path.exists(script_path):
                os.remove(script_path)

    def _sanitize_manim_code(self, raw_code: str) -> str:
        code = (raw_code or "").replace("\ufeff", "").strip()
        if not code:
            return ""

        fenced = re.search(r"```(?:python|py)?\s*([\s\S]*?)```", code, flags=re.IGNORECASE)
        if fenced:
            code = fenced.group(1).strip()
        code = re.sub(r"^```[a-zA-Z]*\s*", "", code)
        code = re.sub(r"\s*```$", "", code)
        if code.lower().startswith("python\n"):
            code = code.split("\n", 1)[1].strip()

        code = code.translate(self._UNICODE_FALLBACK_MAP)
        code = code.replace("\ufffd", "")
        code = code.replace("\u25a1\u25a1", " perp ")
        code = code.replace("\u25a1", "1")
        code = code.replace("\u25a0", "1")
        code = code.replace("\u25fb", "1")
        code = code.replace("\u25fc", "1")
        code = re.sub(r"([A-Za-z])\u25a1(?=[A-Za-z])", r"\g<1>1", code)
        code = re.sub(r"([A-Za-z])\u25a1(?![A-Za-z])", r"\g<1>1", code)

        return self._apply_manim_compat_fallbacks(code).strip()

    def _apply_manim_compat_fallbacks(self, code: str) -> str:
        code = re.sub(r"\bself\.add_fixed_in_frame_mobjects\s*\(", "self.add(", code)
        code = re.sub(r"\bself\.add_fixed_orientation_mobjects\s*\(", "self.add(", code)

        guarded_calls = [
            "set_camera_orientation",
            "move_camera",
            "begin_ambient_camera_rotation",
            "stop_ambient_camera_rotation",
        ]
        for method in guarded_calls:
            code = re.sub(
                rf"(?m)^(\s*)self\.{method}\((.*)\)\s*$",
                rf"\1if hasattr(self, '{method}'):\n\1    self.{method}(\2)",
                code,
            )
        return self._inject_safe_text_and_tex_fallback(code)

    def _inject_safe_text_and_tex_fallback(self, code: str) -> str:
        if re.search(r"\b(Text|Tex|MathTex)\s*\(", code) is None:
            return code

        transformed = re.sub(r"\bMathTex\s*\(", "SafeMathTex(", code)
        transformed = re.sub(r"\bTex\s*\(", "SafeTex(", transformed)
        transformed = re.sub(r"\bText\s*\(", "SafeText(", transformed)

        wrapper = """
# ---- auto compatibility: safe Text/Tex fallback ----
import re

def _safe_plain_text(*parts):
    text = "".join(str(p) for p in parts)
    text = text.replace("\\uFFFD", "")
    text = text.replace("\\u25A1\\u25A1", " perp ")
    text = text.replace("\\u25A1", "1")
    text = text.replace("\\u25A0", "1")
    text = text.replace("\\u25FB", "1")
    text = text.replace("\\u25FC", "1")

    replacements = {
        "\\u22a5": " perp ",
        "\\u2225": " parallel ",
        "\\u2220": " angle ",
        "\\u25b3": " triangle ",
        "\\u2218": " circ ",
        "\\u2282": " subset ",
        "\\u2286": " subseteq ",
        "\\u2283": " supset ",
        "\\u2287": " supseteq ",
        "\\u2229": " cap ",
        "\\u222a": " cup ",
        "\\u03b1": "alpha",
        "\\u03b2": "beta",
        "\\u03b3": "gamma",
        "\\u03b8": "theta",
        "\\u03bb": "lambda",
        "\\u03c0": "pi",
    }
    for src, target in replacements.items():
        text = text.replace(src, target)

    # \alpha / \theta -> α / θ
    greek_map = {
        "alpha": "\\u03b1",
        "beta": "\\u03b2",
        "gamma": "\\u03b3",
        "theta": "\\u03b8",
        "lambda": "\\u03bb",
        "pi": "\\u03c0",
    }
    for k, v in greek_map.items():
        text = re.sub(rf"(?i)\\\\{k}\\b", v, text)

    text = re.sub(
        r"(?i)\\b(sin|cos|tan|cot|sec|csc)\\s*\\\\?(alpha|beta|gamma|theta|lambda|pi)(?![a-z])",
        lambda m: m.group(1).lower() + greek_map[m.group(2).lower()],
        text,
    )

    # \vec{DC1} / vecDC1 -> →DC1
    text = re.sub(r"(?i)\\\\vec\\s*\\{\\s*([A-Za-z][A-Za-z0-9]*)\\s*\\}", lambda m: "\\u2192" + m.group(1), text)
    text = re.sub(r"(?i)\\bvec\\s*([A-Za-z][A-Za-z0-9]*)\\b", lambda m: "\\u2192" + m.group(1), text)

    # \sqrt{2} / sqrt2 -> √2
    text = re.sub(r"(?i)\\\\sqrt\\s*\\{\\s*([^{}\\s]+)\\s*\\}", lambda m: "\\u221a" + m.group(1), text)
    text = re.sub(r"(?i)\\bsqrt\\s*([A-Za-z0-9]+)\\b", lambda m: "\\u221a" + m.group(1), text)

    token_map = {
        "triangle": "\\u25b3",
        "circ": "\\u00b0",
        "deg": "\\u00b0",
        "times": "\\u00d7",
        "cdot": "\\u00b7",
        "div": "\\u00f7",
        "pm": "\\u00b1",
        "mp": "\\u2213",
        "leq": "\\u2264",
        "geq": "\\u2265",
        "neq": "\\u2260",
        "approx": "\\u2248",
        "infty": "\\u221e",
        "therefore": "\\u2234",
        "because": "\\u2235",
        "rightarrow": "\\u2192",
        "leftarrow": "\\u2190",
        "leftrightarrow": "\\u2194",
        "subset": "\\u2282",
        "subseteq": "\\u2286",
        "supset": "\\u2283",
        "supseteq": "\\u2287",
        "cap": "\\u2229",
        "cup": "\\u222a",
        "alpha": "\\u03b1",
        "beta": "\\u03b2",
        "gamma": "\\u03b3",
        "theta": "\\u03b8",
        "lambda": "\\u03bb",
        "pi": "\\u03c0",
    }
    for k, v in token_map.items():
        text = re.sub(rf"(?i)\\b{k}\\b", v, text)

    text = text.replace("*", "\\u00d7")
    text = re.sub(r"\\((\\d+)\\)\\s*/\\s*\\((\\d+)\\)", r"\\1/\\2", text)
    text = re.sub(r"\\((\\d+/\\d+)\\)", r"\\1", text)

    supers = str.maketrans("0123456789+-=()n", "\\u2070\\u00b9\\u00b2\\u00b3\\u2074\\u2075\\u2076\\u2077\\u2078\\u2079\\u207a\\u207b\\u207c\\u207d\\u207e\\u207f")
    subs = str.maketrans("0123456789+-=()", "\\u2080\\u2081\\u2082\\u2083\\u2084\\u2085\\u2086\\u2087\\u2088\\u2089\\u208a\\u208b\\u208c\\u208d\\u208e")

    text = re.sub(
        r"(?<!\\w)(\\d{1,3})\\s*/\\s*(\\d{1,3})(?!\\w)",
        lambda m: m.group(1).translate(supers) + "\\u2044" + m.group(2).translate(subs),
        text,
    )

    text = re.sub(r"(\\d)\\^(?=\\s|$|[,.;:!?\\)])", r"\\1\\u00b0", text)
    text = text.replace("^\\u00b0", "\\u00b0")

    text = re.sub(
        r"([A-Za-z0-9\\)\\]])\\^\\{([0-9+\\-=()n]{1,8})\\}",
        lambda m: m.group(1) + m.group(2).translate(supers),
        text,
    )
    text = re.sub(
        r"([A-Za-z0-9\\)\\]])\\^([0-9+\\-=()n]{1,8})",
        lambda m: m.group(1) + m.group(2).translate(supers),
        text,
    )
    return text

def SafeText(*args, **kwargs):
    text_cls = globals().get("Text")
    if text_cls is None:
        raise RuntimeError("Text class is not available in generated scene.")
    safe_args = tuple(_safe_plain_text(a) for a in args)
    return text_cls(*safe_args, **kwargs)

def SafeTex(*args, **kwargs):
    tex_cls = globals().get("Tex")
    if tex_cls is not None:
        try:
            return tex_cls(*args, **kwargs)
        except Exception:
            pass
    return SafeText(*args, **kwargs)

def SafeMathTex(*args, **kwargs):
    mathtex_cls = globals().get("MathTex")
    if mathtex_cls is not None:
        try:
            return mathtex_cls(*args, **kwargs)
        except Exception:
            pass
    return SafeTex(*args, **kwargs)
# ---- end auto compatibility ----
"""
        if "from manim import *" in transformed:
            return transformed.replace("from manim import *", "from manim import *\n" + wrapper, 1)
        return wrapper + "\n" + transformed

    def _extract_scene_name(self, code: str) -> Optional[str]:
        pattern = r"class\s+(\w+)\s*\([^)]*Scene[^)]*\)"
        match = re.search(pattern, code)
        return match.group(1) if match else None

    async def _run_manim(self, script_path: str, scene_name: str, video_id: str) -> Optional[str]:
        try:
            import asyncio
            import sys

            render_media_dir = os.path.join(self.temp_dir, f"media_{video_id}")
            os.makedirs(render_media_dir, exist_ok=True)

            cmd = [
                sys.executable,
                "-m",
                "manim",
                "--renderer=opengl",
                "--write_to_movie",
                "--media_dir",
                render_media_dir,
                "-r",
                "1280,720",
                "--fps",
                "30",
                "--format",
                "mp4",
                "-o",
                f"solution_{video_id}",
                script_path,
                scene_name,
            ]

            process = await asyncio.create_subprocess_exec(
                *cmd,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.PIPE,
                limit=1024 * 1024,
            )
            stdout, stderr = await process.communicate()
            output_log = stdout.decode("utf-8", errors="replace")
            error_log = stderr.decode("utf-8", errors="replace")

            if process.returncode != 0:
                print(f"Manim execution error: {error_log}")
                return None
            if output_log.strip():
                print(f"Manim output: {output_log[-500:]}")
            if error_log.strip():
                print(f"Manim stderr: {error_log[-500:]}")

            candidate_dir = os.path.join(render_media_dir, "videos")
            mp4_files = []
            if os.path.isdir(candidate_dir):
                for root, _, files in os.walk(candidate_dir):
                    for file_name in files:
                        if file_name.endswith(".mp4"):
                            mp4_files.append(os.path.join(root, file_name))

            if not mp4_files:
                print("Manim finished but no mp4 output file was found.")
                return None

            prioritized = [
                p
                for p in mp4_files
                if video_id in os.path.basename(p) or scene_name.lower() in os.path.basename(p).lower()
            ]
            chosen = max(prioritized or mp4_files, key=os.path.getmtime)
            print(f"Manim picked output file: {chosen}")
            return chosen
        except Exception as exc:
            print(f"Manim execution exception: {exc}")
            return None

    def get_mock_video_url(self, public_base_url: Optional[str] = None) -> str:
        base_url = normalize_base_url(public_base_url or EXTERNAL_URL)
        return f"{base_url}/static/videos/error.mp4"


manim_service = ManimService()
