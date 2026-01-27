"""
Manim 视频渲染服务
"""
import os
import subprocess
import uuid
import shutil
from typing import Optional

from config import VIDEO_OUTPUT_DIR, TEMP_DIR, EXTERNAL_URL


class ManimService:
    """Manim 脚本执行和视频渲染服务"""
    
    def __init__(self):
        self.video_output_dir = VIDEO_OUTPUT_DIR
        self.temp_dir = TEMP_DIR
    
    async def render_video(self, manim_code: str) -> Optional[str]:
        """
        执行 Manim 脚本并生成视频
        
        Args:
            manim_code: Manim Python 代码
            
        Returns:
            视频文件的 URL，失败返回 None
        """
        # 生成唯一ID
        video_id = str(uuid.uuid4())[:8]
        script_path = os.path.join(self.temp_dir, f"scene_{video_id}.py")
        
        try:
            # 写入临时脚本文件
            with open(script_path, 'w', encoding='utf-8') as f:
                f.write(manim_code)
            
            # 从代码中提取场景类名
            scene_name = self._extract_scene_name(manim_code)
            if not scene_name:
                scene_name = "SolutionScene"  # 默认场景名
            
            # 执行 Manim 命令
            output_file = await self._run_manim(script_path, scene_name, video_id)
            
            if output_file and os.path.exists(output_file):
                # 移动到静态目录
                final_filename = f"solution_{video_id}.mp4"
                final_path = os.path.join(self.video_output_dir, final_filename)
                shutil.move(output_file, final_path)
                
                # 返回可访问的 URL
                return f"{EXTERNAL_URL}/static/videos/{final_filename}"
            
            return None
            
        except Exception as e:
            print(f"Manim渲染失败: {str(e)}")
            return None
        finally:
            # 清理临时文件
            if os.path.exists(script_path):
                os.remove(script_path)
    
    def _extract_scene_name(self, code: str) -> Optional[str]:
        """从代码中提取 Scene 类名"""
        import re
        # 匹配 class XXX(Scene) 或 class XXX(ThreeDScene) 等
        pattern = r'class\s+(\w+)\s*\([^)]*Scene[^)]*\)'
        match = re.search(pattern, code)
        if match:
            return match.group(1)
        return None
    
    async def _run_manim(self, script_path: str, scene_name: str, video_id: str) -> Optional[str]:
        """
        执行 Manim 命令生成视频
        
        Args:
            script_path: Python 脚本路径
            scene_name: 场景类名
            video_id: 视频唯一ID
            
        Returns:
            生成的视频文件路径
        """
        try:
            # Manim 命令
            # -ql: 低质量（快速渲染），生产环境可改为 -qm 或 -qh
            # --format mp4: 输出 MP4 格式
            cmd = [
                "manim",
                "-ql",  # 低质量，快速渲染
                "--format", "mp4",
                "-o", f"solution_{video_id}",
                script_path,
                scene_name
            ]
            
            # 执行命令
            process = subprocess.run(
                cmd,
                capture_output=True,
                text=True,
                timeout=300  # 5分钟超时
            )
            
            if process.returncode != 0:
                print(f"Manim执行错误: {process.stderr}")
                return None
            
            # 查找生成的视频文件
            # Manim 默认输出到 media/videos/场景名/质量/ 目录
            media_dir = os.path.join(os.path.dirname(script_path), "media", "videos")
            
            # 搜索输出文件
            for root, dirs, files in os.walk(media_dir):
                for file in files:
                    if file.endswith(".mp4") and video_id in file:
                        return os.path.join(root, file)
            
            # 如果在默认位置没找到，尝试其他位置
            current_dir = os.getcwd()
            media_dir = os.path.join(current_dir, "media", "videos")
            for root, dirs, files in os.walk(media_dir):
                for file in files:
                    if file.endswith(".mp4") and video_id in file:
                        return os.path.join(root, file)
            
            return None
            
        except subprocess.TimeoutExpired:
            print("Manim执行超时")
            return None
        except Exception as e:
            print(f"Manim执行异常: {str(e)}")
            return None
    
    def get_mock_video_url(self) -> str:
        """返回模拟视频URL（用于测试）"""
        return "http://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"


# 单例
manim_service = ManimService()
