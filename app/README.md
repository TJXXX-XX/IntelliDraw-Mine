# IntelliDrawer Solver - Android App（前端）
---

### 1. 核心功能

前端应用的核心功能是提供用户友好的界面，与后端服务进行交互，完成数学题的拍照、解析、结果展示和视频播放。

---

### 2. 应用架构与文件结构

#### 2.1 应用入口与导航
- **`MainActivity.kt`** - 应用主入口
  - 检查用户登录状态（Token验证）
  - 有Token则进入主页，无Token则跳转登录页
  - 基于Jetpack Compose的现代化UI架构

- **`InteractiveActivity.kt`** - WebView渲染引擎
  - 负责2D/3D数学模型的WebView渲染
  - 拍照或选择图片后将解析结果注入HTML页面
  - 支持`assets/2D.html`和`assets/3D.html`两种渲染模式

#### 2.2 网络通信层
- **`RetrofitInstance.kt`** - 网络请求管理器
  - 配置Retrofit客户端和HTTP拦截器
  - 自动从`BuildConfig.SERVER_BASE_URL`获取后端地址
  - 处理请求认证和错误重试

- **`ApiService.kt`** - API接口定义
  - 用户认证：`/api/auth/login`、`/api/auth/register`
  - 题目解析：`/api/solve`（图片上传和解题）
  - 视频状态：`/api/video/status/{taskId}`（轮询视频渲染进度）
  - 历史记录：`/api/history/*`（用户解题历史管理）

#### 2.3 数据管理与本地存储
- **`TokenManager.kt`** - 认证令牌管理
  - 本地安全存储`jwt_token`
  - 自动在请求头中添加`Authorization: Bearer ...`
  - 支持令牌刷新和过期处理

#### 2.4 用户界面组件
- **`ui/screens/`目录** - 各功能页面
  - **Auth** - 登录/注册页面
  - **Home** - 主界面和功能导航
  - **Camera** - 拍照和图片选择
  - **Result** - 解题结果展示
  - **History** - 解题历史记录
  - **Settings** - 应用设置
  - **AITutor** - AI辅导功能

- **`ResultViewModel.kt`** - 解题流程管理
  - 发起`/api/solve`请求处理图片解析
  - 监控视频渲染任务状态（轮询机制）
  - 管理解题步骤和视频播放

#### 2.5 渲染引擎
- **`assets/2D.html`** - 2D数学公式渲染页面
- **`assets/3D.html`** - 3D数学模型渲染页面
  - WebView中实际渲染数学内容的HTML页面
  - 支持LaTeX公式和动态图形展示

---

### 3. 后端地址配置

#### 3.1 一键配置（只需修改一处）

应用的后端地址配置非常简便，只需修改`server/.env`文件中的`EXTERNAL_URL`即可：

```env
EXTERNAL_URL=http://your-server-address:port
```