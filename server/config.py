"""
Configuration for the IntelliDrawSolver backend.
"""
import os
import socket

from dotenv import load_dotenv

load_dotenv()


DIFY_API_KEY = os.getenv("DIFY_API_KEY", "app-ifm1bLgl71QVmSNDPjaXRj0Z")
DIFY_BASE_URL = os.getenv("DIFY_BASE_URL", "https://api.dify.ai/v1")
AI_TUTOR_API_KEY = os.getenv("AI_TUTOR_API_KEY", "app-IPbEszbfrBhyolORsLNiaTG2")

BAIDU_OCR_API_KEY = os.getenv("BAIDU_OCR_API_KEY", "0VbiHhlTZWQu2thAVdPq24MI")
BAIDU_OCR_SECRET_KEY = os.getenv("BAIDU_OCR_SECRET_KEY", "U1FvMVutC6TFrz4JZp74bmzomK7aS9ff")

SERVER_HOST = os.getenv("SERVER_HOST", "0.0.0.0")
SERVER_PORT = int(os.getenv("SERVER_PORT", "8081"))

# 自动获取本机局域网 IPv4 地址
def get_local_ip():
    try:
        # 使用 UDP socket 连接外网地址来获取本机在路由表中的真实局域网 IP
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(('8.8.8.8', 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
STATIC_DIR = os.path.join(BASE_DIR, "static")
VIDEO_OUTPUT_DIR = os.path.join(STATIC_DIR, "videos")
IMAGE_OUTPUT_DIR = os.path.join(STATIC_DIR, "images")
TEMP_DIR = os.path.join(BASE_DIR, "temp")

os.makedirs(VIDEO_OUTPUT_DIR, exist_ok=True)
os.makedirs(IMAGE_OUTPUT_DIR, exist_ok=True)
os.makedirs(TEMP_DIR, exist_ok=True)

# 外部访问地址（用于生成视频URL，配成本机局域网IP）
# 优先使用自动获取的 IP
_local_ip = get_local_ip()
EXTERNAL_URL = f"http://{_local_ip}:{SERVER_PORT}"


def normalize_base_url(url: str) -> str:
    return (url or "").rstrip("/")
