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
from config import TEMP_DIR, EXTERNAL_URL

router = APIRouter(prefix="/api", tags=["solve"])


@router.post("/solve", response_model=SolutionResponse)
async def solve_problem(image: UploadFile = File(...)):
    print(f"[DEBUG] 当前服务器配置 URL: {EXTERNAL_URL}")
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
            print(f"Dify调用成功! manim_code长度: {len(manim_code) if manim_code else 0}")
        except Exception as e:
            import traceback
            error_details = traceback.format_exc()
            print(f"========== Dify调用失败 ==========")
            print(f"错误类型: {type(e).__name__}")
            print(f"错误信息: {str(e)}")
            print(f"详细堆栈:\n{error_details}")
            print(f"==================================")
            # Dify 调用失败时，使用模拟数据作为兜底
            print("[FALLBACK] Dify调用失败，使用模拟数据...")
            return _get_mock_response()
        
        if not dify_result:
            print("Dify返回结果为空，使用模拟数据...")
            return _get_mock_response()
        
        # 转换解题步骤格式
        solution_steps = _convert_steps(dify_result.steps)
        
        # 生成视频
        video_url = None
        if manim_code:
            print(f"[DEBUG] manim_code 存在，长度: {len(manim_code)}")
            try:
                video_url = await manim_service.render_video(manim_code)
                print(f"[DEBUG] Manim 渲染结果: {video_url}")
            except Exception as e:
                print(f"[ERROR] 视频渲染失败: {e}")
        else:
            print("[DEBUG] manim_code 为空，跳过视频渲染")
        
        # 如果视频生成失败，使用模拟视频
        if not video_url:
            video_url = manim_service.get_mock_video_url()
            print(f"[DEBUG] 使用模拟视频: {video_url}")
        
        print(f"[INFO] 最终返回视频URL: {video_url}")
        
        # 构建响应
        return SolutionResponse(
            problemTitle=_extract_title(dify_result.analysis),
            solutionSteps=solution_steps,
            solutionVideoUrl=video_url
        )
        
    except Exception as e:
        print(f"处理请求失败: {str(e)}")
        # 即使异常也返回模拟数据，保证应用可用
        print("[FALLBACK] 处理失败，使用模拟数据...")
        return _get_mock_response()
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
    try:
        for i, step in enumerate(dify_steps, start=1):
            # 合并标题和内容，并清理 LaTeX
            try:
                title = _clean_latex(step.title)
                content = _clean_latex(step.content)
            except Exception as e:
                print(f"[WARN] LaTeX清理失败 (step {i}): {e}")
                title = step.title
                content = step.content
            
            step_text = f"{title}\n{content}"
            result.append(SolutionStep(
                stepNumber=i,
                stepText=step_text,
                videoTimestamp=i * 5000  # 每步假设5秒
            ))
    except Exception as e:
        print(f"[ERROR] 步骤转换失败: {e}")
        # 如果转换失败，返回原始数据或空列表，避免500
        result = []
    return result


def _clean_latex(text: str) -> str:
    """清理 LaTeX 格式符号，使其在普通文本中可读"""
    import re
    if not text:
        return ""
    
    # 移除 $...$ 和 $$...$$ 格式的 LaTeX 定界符
    # 保留内部内容
    text = re.sub(r'\$\$(.*?)\$\$', r'\1', text, flags=re.DOTALL)
    text = re.sub(r'\$(.*?)\$', r'\1', text)
    
    # 常见 LaTeX 命令替换
    text = text.replace('\\frac{', '(')
    text = text.replace('}{', ')/(')
    text = text.replace('\\cdot', '×')
    text = text.replace('\\times', '×')
    text = text.replace('\\div', '÷')
    text = text.replace('\\pm', '±')
    text = text.replace('\\sqrt', '√')
    text = text.replace('\\leq', '≤')
    text = text.replace('\\geq', '≥')
    text = text.replace('\\neq', '≠')
    text = text.replace('\\pi', 'π')
    text = text.replace('\\alpha', 'α')
    text = text.replace('\\beta', 'β')
    text = text.replace('\\theta', 'θ')
    text = text.replace('\\Delta', 'Δ')
    text = text.replace('\\infty', '∞')
    text = text.replace('\\quad', ' ')
    text = text.replace('\\text{', '')
    text = text.replace('\\left', '')
    text = text.replace('\\right', '')
    
    # 移除剩余的反斜杠命令 (如 \命令{内容} -> 内容)
    text = re.sub(r'\\[a-zA-Z]+\{([^}]*)\}', r'\1', text)
    text = re.sub(r'\\[a-zA-Z]+', '', text)
    
    # 移除多余的花括号
    text = text.replace('{', '').replace('}', '')
    
    return text.strip()


def _extract_title(analysis: str) -> str:
    """从分析中提取题目标题"""
    # 清理 LaTeX 并截取前30个字符作为标题
    clean_text = _clean_latex(analysis) if analysis else ""
    if len(clean_text) > 30:
        return clean_text[:30] + "..."
    return clean_text or "数学题解答"


def _get_mock_response() -> SolutionResponse:
    """返回模拟响应数据（用于测试或兜底）"""
    return SolutionResponse(
        problemTitle="示例：证明平行四边形对角相等",
        solutionSteps=[
            SolutionStep(
                stepNumber=1,
                stepText="建立坐标系\n以点A为原点，建立空间直角坐标系。",
                videoTimestamp=1000
            ),
            SolutionStep(
                stepNumber=2,
                stepText="确定各点坐标\n根据题目条件，确定各点的坐标位置。",
                videoTimestamp=5000
            ),
            SolutionStep(
                stepNumber=3,
                stepText="向量计算\n计算相关向量，证明平行或垂直关系。",
                videoTimestamp=10000
            ),
        ],
        solutionVideoUrl=f"{EXTERNAL_URL}/static/videos/error.mp4"
    )
