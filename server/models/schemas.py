"""
数据模型定义 - 与安卓端数据结构对应
"""
from typing import List, Optional
from pydantic import BaseModel


class SolutionStep(BaseModel):
    """单个解题步骤"""
    stepNumber: int
    stepText: str
    videoTimestamp: int = 0  # 视频时间戳（毫秒）


class SolutionResponse(BaseModel):
    """解题响应 - 返回给安卓端"""
    problemTitle: str
    solutionSteps: List[SolutionStep]
    solutionVideoUrl: Optional[str] = None  # 可选，视频可能还在渲染
    videoTaskId: Optional[str] = None  # 视频渲染任务ID，用于查询状态
    videoStatus: str = "ready"  # ready, rendering, error
    interactiveTaskId: Optional[str] = None  # 3D 交互 JSON 渲染任务ID，用于查询状态
    interactiveStatus: str = "rendering"  # ready, rendering, error
    interactiveJson: Optional[str] = None  # 3D 交互 JSON（用于直接渲染/历史复用）


class VideoStatusResponse(BaseModel):
    """视频状态查询响应"""
    taskId: str
    status: str  # rendering, ready, error
    videoUrl: Optional[str] = None
    progress: int = 0  # 0-100
    message: str = ""


class InteractiveStatusResponse(BaseModel):
    """3D 交互 JSON 状态查询响应"""
    taskId: str
    status: str  # rendering, ready, error
    interactiveJson: Optional[str] = None  # JSON_GENERATOR 输出的原始 JSON 字符串
    progress: int = 0  # 0-100
    message: str = ""


class DifyStep(BaseModel):
    """Dify返回的步骤格式"""
    title: str
    content: str


class DifyResult(BaseModel):
    """Dify工作流返回的完整结果"""
    analysis: str
    steps: List[DifyStep]
    final_answer: str


class HealthResponse(BaseModel):
    """健康检查响应"""
    status: str
    message: str


class AITutorRequest(BaseModel):
    """AI助教聊天请求"""
    user_message: str
    conversation_id: Optional[str] = None


class AITutorResponse(BaseModel):
    """AI助教聊天响应"""
    ai_response: str
    conversation_id: str
    question: str
    answer: str
    status: str = "success"

class UserCreate(BaseModel):
    """用户注册请求"""
    username: str
    password: str

class UserLogin(BaseModel):
    """用户登录请求"""
    username: str
    password: str

class Token(BaseModel):
    """JWT Token响应"""
    access_token: str
    token_type: str

class HistoryResponse(BaseModel):
    """历史记录单条响应"""
    id: int
    question_id: int
    problem_text: str
    problem_title: str
    image_url: Optional[str] = None
    created_at: str

class HistoryDetailResponse(BaseModel):
    """历史记录详细响应（包含步骤和视频）"""
    id: int
    problem_text: str
    problem_title: str
    image_url: Optional[str] = None
    solutionSteps: list[SolutionStep]
    solutionVideoUrl: str
    created_at: str
    interactiveJson: Optional[str] = None

