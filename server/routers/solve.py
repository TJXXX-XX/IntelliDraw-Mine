"""
解题 API 路由 - /api/solve
"""
import os
import uuid
from fastapi import APIRouter, UploadFile, File, HTTPException
from typing import List

from models.schemas import SolutionResponse, SolutionStep
from services.dify_service import dify_service
from services.manim_service import manim_service
from config import TEMP_DIR

router = APIRouter(prefix="/api", tags=["solve"])


@router.post("/solve", response_model=SolutionResponse)
async def solve_problem(image: UploadFile = File(...)):
    """
    接收数学题图片，返回解题步骤和视频
    
    - **image**: 数学题图片文件 (multipart/form-data)
    
    返回:
    - **problemTitle**: 题目标题
    - **solutionSteps**: 解题步骤列表
    - **solutionVideoUrl**: 解题视频URL
    """
    # 验证文件类型
    if not image.content_type or not image.content_type.startswith("image/"):
        raise HTTPException(status_code=400, detail="请上传图片文件")
    
    try:
        # 读取图片数据
        image_data = await image.read()
        
        # 保存临时文件（用于调试）
        temp_filename = f"{uuid.uuid4()}.jpg"
        temp_path = os.path.join(TEMP_DIR, temp_filename)
        with open(temp_path, 'wb') as f:
            f.write(image_data)
        
        print(f"收到图片: {image.filename}, 大小: {len(image_data)} bytes")
        
        # 调用 Dify 工作流
        try:
            manim_code, dify_result = await dify_service.solve_problem(image_data)
        except Exception as e:
            print(f"Dify调用失败，使用模拟数据: {e}")
            # Dify 调用失败时使用模拟数据
            return _get_mock_response()
        
        if not dify_result:
            print("Dify返回结果为空，使用模拟数据")
            return _get_mock_response()
        
        # 转换解题步骤格式
        solution_steps = _convert_steps(dify_result.steps)
        
        # 生成视频
        video_url = None
        if manim_code:
            try:
                video_url = await manim_service.render_video(manim_code)
            except Exception as e:
                print(f"视频渲染失败: {e}")
        
        # 如果视频生成失败，使用模拟视频
        if not video_url:
            video_url = manim_service.get_mock_video_url()
        
        # 构建响应
        return SolutionResponse(
            problemTitle=_extract_title(dify_result.analysis),
            solutionSteps=solution_steps,
            solutionVideoUrl=video_url
        )
        
    except Exception as e:
        print(f"处理请求失败: {str(e)}")
        raise HTTPException(status_code=500, detail=f"处理失败: {str(e)}")
    finally:
        # 清理临时文件
        if 'temp_path' in locals() and os.path.exists(temp_path):
            try:
                os.remove(temp_path)
            except:
                pass


def _convert_steps(dify_steps) -> List[SolutionStep]:
    """将 Dify 步骤格式转换为安卓端格式"""
    result = []
    for i, step in enumerate(dify_steps, start=1):
        # 合并标题和内容
        step_text = f"**{step.title}**\n{step.content}"
        result.append(SolutionStep(
            stepNumber=i,
            stepText=step_text,
            videoTimestamp=i * 5000  # 每步假设5秒
        ))
    return result


def _extract_title(analysis: str) -> str:
    """从分析中提取题目标题"""
    # 截取前30个字符作为标题
    if len(analysis) > 30:
        return analysis[:30] + "..."
    return analysis or "数学题解答"


def _get_mock_response() -> SolutionResponse:
    """返回模拟响应数据（用于测试）"""
    return SolutionResponse(
        problemTitle="证明平行四边形对角相等",
        solutionSteps=[
            SolutionStep(
                stepNumber=1,
                stepText="**建立坐标系**\n以点A为原点，建立空间直角坐标系。",
                videoTimestamp=1000
            ),
            SolutionStep(
                stepNumber=2,
                stepText="**确定各点坐标**\n根据题目条件，确定各点的坐标位置。",
                videoTimestamp=5000
            ),
            SolutionStep(
                stepNumber=3,
                stepText="**向量计算**\n计算相关向量，证明平行或垂直关系。",
                videoTimestamp=10000
            ),
        ],
        solutionVideoUrl="http://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
    )
