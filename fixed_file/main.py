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
from routers import solve, auth, history, ai_tutor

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
app.include_router(auth.router)
app.include_router(history.router)
app.include_router(ai_tutor.router)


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
    import qrcode
    
    # 打印二维码供安卓端扫描
    print("\n" + "="*50)
    print(f"\n🚀 IntelliDrawSolver 后端服务已启动!\n")
    print(f"手机端配置地址请填入或扫描: {EXTERNAL_URL}\n")
    print("="*50 + "\n")
    
    qr = qrcode.QRCode(
        version=1,
        error_correction=qrcode.constants.ERROR_CORRECT_L,
        box_size=1,
        border=2,
    )
    qr.add_data(EXTERNAL_URL)
    qr.make(fit=True)
    qr.print_ascii(invert=True)  # invert=True 适合深色终端背景
    print("\n=================扫描上面的二维码=================\n")

    # 启动应用
    uvicorn.run(
        "main:app",
        host=SERVER_HOST,
        port=SERVER_PORT,
        reload=False
    )
