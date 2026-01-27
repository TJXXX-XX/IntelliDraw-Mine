"""
配置文件 - IntelliDrawSolver 后端服务器
"""
import os
from dotenv import load_dotenv

# 加载 .env 文件
load_dotenv()

# Dify 配置
DIFY_API_KEY = os.getenv("DIFY_API_KEY", "app-ifm1bLgl71QVmSNDPjaXRj0Z")
DIFY_BASE_URL = os.getenv("DIFY_BASE_URL", "https://api.dify.ai/v1")

# 服务器配置
SERVER_HOST = os.getenv("SERVER_HOST", "0.0.0.0")
SERVER_PORT = int(os.getenv("SERVER_PORT", "8080"))

# 文件路径配置
BASE_DIR = os.path.dirname(os.path.abspath(__file__))
STATIC_DIR = os.path.join(BASE_DIR, "static")
VIDEO_OUTPUT_DIR = os.path.join(STATIC_DIR, "videos")
TEMP_DIR = os.path.join(BASE_DIR, "temp")

# 确保目录存在
os.makedirs(VIDEO_OUTPUT_DIR, exist_ok=True)
os.makedirs(TEMP_DIR, exist_ok=True)

# 外部访问地址（用于生成视频URL）
# 使用局域网 IP，以便手机能访问
EXTERNAL_URL = os.getenv("EXTERNAL_URL", f"http://192.168.1.6:{SERVER_PORT}")
