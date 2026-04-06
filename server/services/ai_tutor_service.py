"""
AI tutor integration backed by Dify chat APIs.
"""
import json
import uuid
from typing import Any, Dict

import httpx

from config import AI_TUTOR_API_KEY, DIFY_BASE_URL


def _http_client(timeout: float) -> httpx.AsyncClient:
    return httpx.AsyncClient(timeout=timeout, trust_env=False)


class AITutorService:
    def __init__(self):
        self.api_key = AI_TUTOR_API_KEY
        self.base_url = DIFY_BASE_URL
        self._current_question = ""
        self._current_answer = ""

    def set_context(self, question: str, answer: str):
        self._current_question = question
        self._current_answer = answer

    async def chat_with_ai(self, user_message: str, question_id: str = None, conversation_id: str = None) -> Dict[str, Any]:
        try:
            if question_id:
                # 从数据库查询该题目的 question_text 和 solution_steps
                from database import SessionLocal
                from models import db_models
                db = SessionLocal()
                q = db.query(db_models.QuestionBank).filter_by(id=question_id).first()
                if q:
                    question, answer = q.problem_text, q.solution_steps
                else:
                    question, answer = self._get_question_answer()
                db.close()
            else:
                question, answer = self._get_question_answer()
            return await self._call_dify_api(user_message, question, answer, conversation_id)
        except Exception as exc:
            print(f"AI助教服务异常: {exc}")
            return self._get_fallback_response(user_message, conversation_id)

    def _get_question_answer(self) -> tuple[str, str]:
        # 如果 solve.py 已经同步了数据，直接返回
        if self._current_question and self._current_answer:
            return self._current_question, self._current_answer

        # 只有在完全没有数据时才返回兜底（建议这里可以改为报错或返回空，提示用户先搜题）
        return "请先拍照搜题", "暂无答案详情"

    async def _call_dify_api(
        self,
        user_message: str,
        question: str,
        answer: str,
        conversation_id: str = None,
    ) -> Dict[str, Any]:
        headers = {
            "Authorization": f"Bearer {self.api_key}",
            "Content-Type": "application/json",
        }
        payload = {
            "inputs": {"question": question, "answer": answer},
            "query": user_message,
            "response_mode": "blocking",
            "user": "intellidraw_user",
        }

        if conversation_id and "-" in conversation_id:
            payload["conversation_id"] = conversation_id

        print(f"[AI助教] 发送Dify请求: {json.dumps(payload, ensure_ascii=False)[:300]}...")

        try:
            async with _http_client(60.0) as client:
                response = await client.post(
                    f"{self.base_url}/chat-messages",
                    headers=headers,
                    json=payload,
                )
                print(f"[AI助教] Dify响应状态: {response.status_code}")

                if response.status_code != 200:
                    print(f"[AI助教] Dify API错误: {response.status_code} - {response.text}")
                    raise Exception(f"Dify API返回错误: {response.status_code}")

                result = response.json()
                ai_response = result.get("answer", "")
                new_conversation_id = result.get(
                    "conversation_id", conversation_id or str(uuid.uuid4())
                )
                return {
                    "ai_response": ai_response,
                    "conversation_id": new_conversation_id,
                    "question": question,
                    "answer": answer,
                }
        except httpx.TimeoutException as exc:
            raise Exception("AI助教响应超时，请稍后重试") from exc

    def _get_fallback_response(self, user_message: str, conversation_id: str = None) -> Dict[str, Any]:
        question, answer = self._get_question_answer()
        fallback = {
            "你好": "你好，我是 AI 数学助教。你可以继续问我这道题的思路或某一步为什么成立。",
            "谢谢": "不客气，如果你愿意，我可以继续把这道题拆得更细。",
            "": "请告诉我你对这道题哪一步最困惑。",
        }
        ai_response = fallback.get(
            user_message.strip(),
            f"我理解你的问题是：{user_message}。建议我们先定位题目条件，再逐步验证每一步推导。",
        )
        return {
            "ai_response": ai_response,
            "conversation_id": conversation_id or str(uuid.uuid4()),
            "question": question,
            "answer": answer,
        }

    async def chat_with_ai_stream(self, user_message: str, conversation_id: str = None):
        question, answer = self._get_question_answer()
        headers = {
            "Authorization": f"Bearer {self.api_key}",
            "Content-Type": "application/json",
        }
        payload = {
            "inputs": {"question": question, "answer": answer},
            "query": user_message,
            "response_mode": "streaming",
            "user": "intellidraw_user",
        }
        if conversation_id and "-" in conversation_id:
            payload["conversation_id"] = conversation_id

        print(f"[AI助教流式] 发送Dify请求: {json.dumps(payload, ensure_ascii=False)[:200]}...")

        try:
            async with _http_client(60.0) as client:
                async with client.stream(
                    "POST",
                    f"{self.base_url}/chat-messages",
                    headers=headers,
                    json=payload,
                ) as response:
                    print(f"[AI助教流式] Dify响应状态: {response.status_code}")
                    async for line in response.aiter_lines():
                        if not line or not line.startswith("data:"):
                            continue

                        try:
                            data = json.loads(line[5:])
                            event = data.get("event")
                            if event == "message":
                                answer_text = data.get("answer", "")
                                yield f"data: {json.dumps({'event': 'message', 'answer': answer_text}, ensure_ascii=False)}\n\n"
                            elif event == "message_end":
                                new_conv_id = data.get("conversation_id", "")
                                yield f'data: {{"event": "message_end", "conversation_id": "{new_conv_id}"}}\n\n'
                                break
                        except Exception as exc:
                            yield f'data: {{"event": "error", "message": "解析错误: {str(exc)}"}}\n\n'
        except Exception as exc:
            yield f'data: {{"event": "error", "message": "连接失败: {str(exc)}"}}\n\n'


ai_tutor_service = AITutorService()
