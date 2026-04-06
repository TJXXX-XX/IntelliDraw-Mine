"""
Manim video rendering service.
"""
import os
import shutil
import subprocess
import uuid
from typing import Optional

from config import EXTERNAL_URL, TEMP_DIR, VIDEO_OUTPUT_DIR, normalize_base_url


class ManimService:
    def __init__(self):
        self.video_output_dir = VIDEO_OUTPUT_DIR
        self.temp_dir = TEMP_DIR

    async def render_video(self, manim_code: str, public_base_url: Optional[str] = None) -> Optional[str]:
        video_id = str(uuid.uuid4())[:8]
        script_path = os.path.join(self.temp_dir, f"scene_{video_id}.py")

        try:
            with open(script_path, "w", encoding="utf-8") as file_obj:
                file_obj.write(manim_code)

            scene_name = self._extract_scene_name(manim_code) or "SolutionScene"
            output_file = await self._run_manim(script_path, scene_name, video_id)

            if output_file and os.path.exists(output_file):
                final_filename = f"solution_{video_id}.mp4"
                final_path = os.path.join(self.video_output_dir, final_filename)
                shutil.move(output_file, final_path)
                base_url = normalize_base_url(public_base_url or EXTERNAL_URL)
                return f"{base_url}/static/videos/{final_filename}"

            return None
        except Exception as exc:
            print(f"Manim渲染失败: {exc}")
            return None
        finally:
            if os.path.exists(script_path):
                os.remove(script_path)

    def _extract_scene_name(self, code: str) -> Optional[str]:
        import re

        pattern = r"class\s+(\w+)\s*\([^)]*Scene[^)]*\)"
        match = re.search(pattern, code)
        return match.group(1) if match else None

    async def _run_manim(self, script_path: str, scene_name: str, video_id: str) -> Optional[str]:
        try:
            import asyncio
            import sys
            
            cmd = [
                sys.executable,
                "-m",
                "manim",
                "-ql",
                "--format",
                "mp4",
                "-o",
                f"solution_{video_id}",
                script_path,
                scene_name,
            ]

            # 使用asyncio.create_subprocess_exec并显式指定编码处理
            process = await asyncio.create_subprocess_exec(
                *cmd,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.PIPE,
                # 核心：确保输出流不会因为编码问题挂掉
                limit=1024 * 1024
            )

            stdout, stderr = await process.communicate()
            
            # 使用utf-8解码并替换非法字符
            output_log = stdout.decode('utf-8', errors='replace')
            error_log = stderr.decode('utf-8', errors='replace')

            if process.returncode != 0:
                print(f"Manim执行错误: {error_log}")
                return None

            media_dir = os.path.join(os.path.dirname(script_path), "media", "videos")
            for root, _, files in os.walk(media_dir):
                for file_name in files:
                    if file_name.endswith(".mp4") and video_id in file_name:
                        return os.path.join(root, file_name)

            media_dir = os.path.join(os.getcwd(), "media", "videos")
            for root, _, files in os.walk(media_dir):
                for file_name in files:
                    if file_name.endswith(".mp4") and video_id in file_name:
                        return os.path.join(root, file_name)

            return None
        except asyncio.TimeoutError:
            print("Manim执行超时")
            return None
        except Exception as exc:
            print(f"Manim执行异常: {exc}")
            return None

    def get_mock_video_url(self, public_base_url: Optional[str] = None) -> str:
        base_url = normalize_base_url(public_base_url or EXTERNAL_URL)
        return f"{base_url}/static/videos/error.mp4"


manim_service = ManimService()
