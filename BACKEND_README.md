
# 给 IntelliDraw Solver 后端团队的工作说明

大家好，

为了实现 IntelliDraw Solver 项目，我们需要一个强大的后端来处理所有的核心逻辑。前端安卓 App 已经按照预先定义的客户端-服务器架构进行开发，它会作为一个“轻量级客户端”，依赖服务器来完成所有复杂的计算任务。

以下是后端需要实现的功能、API 接口定义以及需要注意的技术细节。

---

### 1. 核心职责

服务器的核心职责是：接收一张用户拍摄的数学题图片，通过一系列处理，最终返回结构化的解题步骤（文字）和动态的解题过程（视频）。

---

### 2. API 接口定义 (我们的“菜单”)

前端 App 会通过网络调用你们开发的 API。为了保证对接顺利，服务器 **必须** 严格按照以下格式来实现接口：

*   **Endpoint (地址)**: `/api/solve`
*   **HTTP Method (方法)**: `POST`
*   **Request Content-Type (请求类型)**: `multipart/form-data`
    *   这个类型专门用于在一次请求中发送文件（我们的图片）和可能的其他数据。

*   **Request Body (请求体)**:
    *   请求体将包含一个文件部分。前端发送时，这个文件部分的 `name` (或 `key`) 将是 **`image`**。后端需要通过这个 `name` 来获取上传的图片文件。

    *示例 (伪代码)*:
    
    ```http
    POST /api/solve HTTP/1.1
    Host: YOUR_SERVER_ADDRESS
    Content-Type: multipart/form-data; boundary=----WebKitFormBoundary7MA4YWxkTrZu0gW

    ------WebKitFormBoundary7MA4YWxkTrZu0gW
    Content-Disposition: form-data; name="image"; filename="problem.jpg"
    Content-Type: image/jpeg

    (这里是图片的二进制数据)
    ------WebKitFormBoundary7MA4YWxkTrZu0gW--
    ```

*   **Success Response (成功响应)**:
    *   **HTTP Status Code**: `200 OK`
    *   **Content-Type**: `application/json`
    *   **Response Body (JSON 结构)**:
        *   响应的 JSON **必须** 符合以下结构。安卓 App 中的数据类是根据这个结构严格定义的。
        
        ```json
        {
          "solutionSteps": [
            {
              "stepNumber": 1,
              "stepText": "第一步的文字描述..."
            },
            {
              "stepNumber": 2,
              "stepText": "第二步的文字描述..."
            },
            {
              "stepNumber": 3,
              "stepText": "第三步的文字描述..."
            }
          ],
          "solutionVideoUrl": "http://YOUR_SERVER_ADDRESS/videos/generated_video.mp4"
        }
        ```
        *   `solutionSteps`: 一个 JSON 数组，包含多个解题步骤对象。
        *   `stepNumber`: (整数 `Int`) 步骤的序号。
        *   `stepText`: (字符串 `String`) 该步骤的详细文字解释。
        *   `solutionVideoUrl`: (字符串 `String`) 一个 **可公开访问的 URL**，指向服务器上渲染好的解题视频。安卓客户端将直接通过这个 URL 播放视频。

---

### 3. 服务器内部工作流

当服务器收到来自 `/api/solve` 的请求后，建议按以下流程处理：

1.  **接收图片**: 从 `multipart/form-data` 请求中，用 `image` 这个 key 提取出图片文件。
2.  **图像识别 (OCR)**: 调用 OCR 服务或库，将接收到的图片转换成包含数学公式和文字的文本字符串。
3.  **AI 工作流 (Dify)**: 将 OCR 识别出的文本，作为输入传递给你们设计的 Dify 工作流。
4.  **脚本生成**: Dify 工作流处理后，会生成一段用于视频渲染的 Python 脚本 (例如 `manim` 脚本)。
5.  **执行脚本与渲染**: 服务器在自己的环境中执行这段 `manim` 脚本。这会产生两个重要的产物：
    *   最终的解题视频文件 (如 `.mp4`)。
    *   结构化的解题步骤文本 (可能需要从脚本执行的日志或输出中提取)。
6.  **存储与格式化**:
    *   将渲染好的视频文件存储在服务器的一个公共可访问目录中，并生成一个完整的 URL (即 `solutionVideoUrl`)。
    *   将解题步骤文本整理成 `solutionSteps` 数组所要求的格式。
7.  **返回响应**: 将 `solutionSteps` 和 `solutionVideoUrl` 组装成一个 JSON 对象，作为 HTTP 响应返回给客户端。

---

### 4. 开发与测试环境说明

*   **服务器地址**: 安卓客户端目前配置的服务器基础地址 (BASE_URL) 是 `http://10.0.2.2:8081/`。
*   **关于 `10.0.2.2`**: 这是安卓模拟器用来访问其宿主机（也就是你们开发用的电脑）`localhost` 的特殊 IP 地址。
*   **端口**: 请确保你们的服务器在 `8081` 端口上监听请求。

如果你们在开发过程中需要调整端口或 URL 结构，请务必及时通知前端，以便我们同步修改客户端代码。

---

希望这份文档能帮助你们顺利开启后端开发。期待我们合作愉快，成功让 IntelliDraw Solver 跑起来！
