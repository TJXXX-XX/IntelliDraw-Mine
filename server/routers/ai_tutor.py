"""
AI助教 API 路由 - /api/ai-tutor
"""
import uuid
from fastapi import APIRouter
from pydantic import BaseModel
from typing import Optional

from services.ai_tutor_service import ai_tutor_service

router = APIRouter(prefix="/api/ai-tutor", tags=["ai-tutor"])


class ChatRequest(BaseModel):
    """AI助教聊天请求"""
    user_message: str
    conversation_id: Optional[str] = None
    question_id: Optional[str] = None


class ChatResponse(BaseModel):
    """AI助教聊天响应"""
    ai_response: str
    conversation_id: str
    question: str
    answer: str
    status: str = "success"


@router.post("/chat", response_model=ChatResponse)
async def chat_with_ai_tutor(request: ChatRequest):
    """
    AI助教聊天接口
    
    与AI助教进行对话，帮助用户理解解题过程。
    """
    print(f"[AI助教] 收到请求: {request.user_message[:100]}...")
    
    try:
        # 调用AI助教服务
        result = await ai_tutor_service.chat_with_ai(
            user_message=request.user_message,
            question_id=request.question_id,
            conversation_id=request.conversation_id
        )
        
        print(f"[AI助教] 响应成功，会话ID: {result['conversation_id'][:8]}...")
        
        return ChatResponse(
            ai_response=result["ai_response"],
            conversation_id=result["conversation_id"],
            question=result["question"],
            answer=result["answer"]
        )
        
    except Exception as e:
        print(f"[AI助教] 对话失败: {str(e)}")
        
        # 返回错误响应
        return ChatResponse(
            ai_response=f"抱歉，AI助教暂时无法响应。错误信息: {str(e)}",
            conversation_id=request.conversation_id or "error_" + str(uuid.uuid4())[:8],
            question="",
            answer="",
            status="error"
        )


@router.get("/test")
async def test_ai_tutor():
    """测试AI助教功能"""
    try:
        # 发送测试消息
        result = await ai_tutor_service.chat_with_ai("你好")
        
        return {
            "status": "success",
            "test_message": "你好",
            "ai_response_preview": result["ai_response"][:100] + "..." if len(result["ai_response"]) > 100 else result["ai_response"],
            "conversation_id": result["conversation_id"],
            "message": "AI助教功能测试成功"
        }
        
    except Exception as e:
        return {
            "status": "error",
            "message": f"AI助教功能测试失败: {str(e)}"
        }


@router.post("/chat-stream")
async def chat_with_ai_tutor_stream(request: ChatRequest):
    """
    流式AI助教聊天接口
    
    返回 Server-Sent Events (SSE) 格式的流式响应，
    前端可以实时显示AI回复。
    """
    from fastapi.responses import StreamingResponse
    
    print(f"[AI助教流式] 收到请求: {request.user_message[:50]}...")
    
    return StreamingResponse(
        ai_tutor_service.chat_with_ai_stream(
            request.user_message,
            request.conversation_id
        ),
        media_type="text/event-stream; charset=utf-8",
        headers={
            "Cache-Control": "no-cache",
            "Connection": "keep-alive",
            "Access-Control-Allow-Origin": "*",
            "Access-Control-Allow-Headers": "*"
        }
    )

