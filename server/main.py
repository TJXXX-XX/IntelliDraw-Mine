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
from routers import solve, ai_tutor, auth, history
from models import db_models
from database import engine
from services.vector_service import vector_service

# SQLite: ensure `question_bank.interactive_json` column exists (no migration tool used).
def _ensure_interactive_json_column_exists() -> None:
    try:
        with engine.begin() as conn:
            # Works for SQLite.
            cols = conn.exec_driver_sql("PRAGMA table_info(question_bank)").fetchall()
            col_names = {c[1] for c in cols}  # c[1] is column name
            if "interactive_json" not in col_names:
                print("[DB] Adding column question_bank.interactive_json ...")
                conn.exec_driver_sql("ALTER TABLE question_bank ADD COLUMN interactive_json TEXT")
                conn.commit()
    except Exception as exc:
        # If the DB is not SQLite or column already exists, we don't want to crash.
        print(f"[DB] ensure interactive_json column failed (non-fatal): {exc}")

# 初始化数据库表
_ensure_interactive_json_column_exists()
db_models.Base.metadata.create_all(bind=engine)

# 启动时打印配置信息
print(f"[CONFIG] EXTERNAL_URL = {EXTERNAL_URL}")
print(
    f"[VECTOR] enabled={vector_service.available} "
    f"dim={vector_service.embedding_dim} "
    f"source={vector_service.model_source}"
)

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
app.include_router(ai_tutor.router)
app.include_router(auth.router)
app.include_router(history.router)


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
    import sys

    # 打印服务端地址信息
    print("\n" + "="*50)
    print(f"\n🚀 IntelliDrawSolver 后端服务已启动!\n")
    print(f"手机端配置地址请填入或扫描: {EXTERNAL_URL}\n")
    print("="*50 + "\n")

    if "--qr" in sys.argv:
        try:
            import qrcode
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
        except ImportError:
            print("qrcode 库未安装，略过二维码生成。如果需要生成二维码，可运行: pip install qrcode[pil]")
    else:
        print("提示: 若需在终端生成二维码供手机扫描，请在启动时加上 --qr 参数。\n")

    print(f"Start server: http://{SERVER_HOST}:{SERVER_PORT}")
    print(f"API docs: http://localhost:{SERVER_PORT}/docs")
    uvicorn.run(
        "main:app",
        host=SERVER_HOST,
        port=SERVER_PORT,
        reload=False  # 开发模式，生产环境请设为 False
    )
