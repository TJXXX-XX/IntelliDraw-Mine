"""
IntelliDrawSolver 后端服务器
FastAPI 应用入口
"""
import os
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles

from config import SERVER_HOST, SERVER_PORT, STATIC_DIR, EXTERNAL_URL
from models.schemas import HealthResponse
from routers import solve

# 启动时打印配置信息
print(f"[CONFIG] EXTERNAL_URL = {EXTERNAL_URL}")

# 创建 FastAPI 应用
app = FastAPI(
    title="IntelliDrawSolver API",
    description="智绘解题后端服务 - 接收数学题图片，返回解题步骤和视频",
    version="1.0.0"
)

# 配置 CORS（允许安卓端访问）
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],  # 生产环境应限制具体域名
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

# 挂载静态文件目录（用于提供视频文件）
os.makedirs(STATIC_DIR, exist_ok=True)
app.mount("/static", StaticFiles(directory=STATIC_DIR), name="static")

# 注册路由
app.include_router(solve.router)


@app.get("/", tags=["root"])
async def root():
    """根路径 - 欢迎信息"""
    return {
        "message": "欢迎使用 IntelliDrawSolver API",
        "docs": "/docs",
        "health": "/api/health"
    }


@app.get("/api/health", response_model=HealthResponse, tags=["health"])
async def health_check():
    """健康检查接口"""
    return HealthResponse(
        status="ok",
        message="服务运行正常"
    )


if __name__ == "__main__":
    import uvicorn
    print(f"🚀 启动服务器: http://{SERVER_HOST}:{SERVER_PORT}")
    print(f"📚 API文档: http://localhost:{SERVER_PORT}/docs")
    uvicorn.run(
        "main:app",
        host=SERVER_HOST,
        port=SERVER_PORT,
        reload=True  # 开发模式，生产环境请设为 False
    )
