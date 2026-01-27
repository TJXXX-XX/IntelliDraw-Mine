# IntelliDrawSolver 后端服务器

## 项目结构

```
server/
├── main.py              # FastAPI应用入口
├── config.py            # 配置管理
├── requirements.txt     # Python依赖
├── .env.example         # 环境变量模板
├── routers/
│   └── solve.py         # /api/solve 路由
├── services/
│   ├── dify_service.py  # Dify API调用
│   └── manim_service.py # Manim视频渲染
├── models/
│   └── schemas.py       # 数据模型
├── static/
│   └── videos/          # 生成的视频文件
└── temp/                # 临时文件目录
```

## 本地开发

### 1. 安装依赖

```bash
cd server
pip install -r requirements.txt
```

### 2. 配置环境变量

```bash
cp .env.example .env
# 编辑 .env 文件，填入正确的配置
```

### 3. 启动服务器

```bash
python main.py
```

或使用 uvicorn：

```bash
uvicorn main:app --host 0.0.0.0 --port 8080 --reload
```

### 4. 访问API文档

打开浏览器访问: http://localhost:8080/docs

## Ubuntu服务器部署

### 1. 安装系统依赖

```bash
sudo apt update
sudo apt install python3 python3-pip python3-venv -y
```

### 2. 创建虚拟环境

```bash
cd /path/to/IntelliDrawSolver/server
python3 -m venv venv
source venv/bin/activate
```

### 3. 安装Python依赖

```bash
pip install -r requirements.txt
```

### 4. 安装Manim（可选，用于视频渲染）

```bash
# 安装系统依赖
sudo apt install libcairo2-dev libpango1.0-dev ffmpeg -y

# 安装Manim
pip install manim
```

### 5. 配置环境变量

```bash
cp .env.example .env
nano .env
# 修改 EXTERNAL_URL 为您的服务器公网IP
```

### 6. 使用systemd管理服务

创建服务文件：

```bash
sudo nano /etc/systemd/system/intellidraw.service
```

内容：

```ini
[Unit]
Description=IntelliDrawSolver API Server
After=network.target

[Service]
Type=simple
User=your_username
WorkingDirectory=/path/to/IntelliDrawSolver/server
Environment=PATH=/path/to/IntelliDrawSolver/server/venv/bin
ExecStart=/path/to/IntelliDrawSolver/server/venv/bin/uvicorn main:app --host 0.0.0.0 --port 8080
Restart=always

[Install]
WantedBy=multi-user.target
```

启动服务：

```bash
sudo systemctl daemon-reload
sudo systemctl enable intellidraw
sudo systemctl start intellidraw
```

## API接口

### 健康检查

```
GET /api/health
```

### 解题接口

```
POST /api/solve
Content-Type: multipart/form-data

参数: image (文件)

响应:
{
  "problemTitle": "题目标题",
  "solutionSteps": [
    {
      "stepNumber": 1,
      "stepText": "步骤内容",
      "videoTimestamp": 1000
    }
  ],
  "solutionVideoUrl": "http://..."
}
```

## 注意事项

1. 生产环境请将 `main.py` 中的 `reload=True` 改为 `reload=False`
2. 建议配置 nginx 反向代理并启用 HTTPS
3. Manim 渲染较慢（2核4G服务器可能需要10-30秒），请确保客户端有足够的超时时间
