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
    solutionVideoUrl: str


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
