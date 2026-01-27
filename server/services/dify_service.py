"""
Dify API 服务 - 调用 Dify 工作流
"""
import base64
import httpx
import json
import re
from typing import Tuple, Optional

from config import DIFY_API_KEY, DIFY_BASE_URL
from models.schemas import DifyResult


class DifyService:
    """Dify 工作流调用服务"""
    
    def __init__(self):
        self.api_key = DIFY_API_KEY
        self.base_url = DIFY_BASE_URL
        self.headers = {
            "Authorization": f"Bearer {self.api_key}",
            "Content-Type": "application/json"
        }
    
    async def solve_problem(self, image_data: bytes) -> Tuple[Optional[str], Optional[DifyResult]]:
        """
        调用 Dify 工作流解题
        
        Args:
            image_data: 图片二进制数据
            
        Returns:
            Tuple[manim_code, dify_result]: Manim代码和解题结果
        """
        # 将图片转为 Base64
        image_base64 = base64.b64encode(image_data).decode('utf-8')
        
        # 构建请求体
        payload = {
            "inputs": {
                "image_input": f"data:image/jpeg;base64,{image_base64}"
            },
            "response_mode": "blocking",
            "user": "android-app-user"
        }
        
        try:
            async with httpx.AsyncClient(timeout=120.0) as client:
                response = await client.post(
                    f"{self.base_url}/workflows/run",
                    headers=self.headers,
                    json=payload
                )
                response.raise_for_status()
                result = response.json()
                
                # 解析 Dify 返回结果
                return self._parse_dify_response(result)
                
        except httpx.HTTPStatusError as e:
            print(f"Dify API HTTP错误: {e.response.status_code} - {e.response.text}")
            raise Exception(f"Dify API调用失败: {e.response.status_code}")
        except httpx.RequestError as e:
            print(f"Dify API请求错误: {str(e)}")
            raise Exception(f"Dify API请求失败: {str(e)}")
    
    def _parse_dify_response(self, response: dict) -> Tuple[Optional[str], Optional[DifyResult]]:
        """
        解析 Dify 工作流返回的结果
        
        Dify返回格式包含:
        1. Manim Python 代码
        2. JSON格式的解题步骤
        """
        try:
            # 获取工作流输出
            outputs = response.get("data", {}).get("outputs", {})
            
            # 假设输出在 text 字段中（根据实际 Dify 配置可能需要调整）
            raw_output = outputs.get("text", "") or outputs.get("result", "")
            
            if not raw_output:
                # 尝试其他可能的输出字段
                for key, value in outputs.items():
                    if isinstance(value, str) and len(value) > 100:
                        raw_output = value
                        break
            
            if not raw_output:
                raise Exception("Dify返回结果为空")
            
            # 分离 Manim 代码和 JSON
            manim_code, json_result = self._split_code_and_json(raw_output)
            
            return manim_code, json_result
            
        except Exception as e:
            print(f"解析Dify响应失败: {str(e)}")
            raise
    
    def _split_code_and_json(self, raw_output: str) -> Tuple[Optional[str], Optional[DifyResult]]:
        """
        将 Dify 输出分离为 Manim 代码和 JSON 结果
        """
        manim_code = None
        json_result = None
        
        # 尝试找到 JSON 部分（以 { 开始，以 } 结束的最后一个大块）
        json_pattern = r'\{[\s\S]*"analysis"[\s\S]*"steps"[\s\S]*"final_answer"[\s\S]*\}'
        json_match = re.search(json_pattern, raw_output)
        
        if json_match:
            json_str = json_match.group()
            try:
                json_data = json.loads(json_str)
                json_result = DifyResult(**json_data)
            except (json.JSONDecodeError, Exception) as e:
                print(f"JSON解析失败: {e}")
        
        # Manim 代码是 JSON 之前的部分
        if json_match:
            manim_code = raw_output[:json_match.start()].strip()
        else:
            # 如果没找到JSON，尝试用其他方式分离
            # 查找 "from manim import" 开始到 JSON 或结尾
            manim_pattern = r'(from manim import[\s\S]*?(?=\{[\s\S]*"analysis"|$))'
            manim_match = re.search(manim_pattern, raw_output)
            if manim_match:
                manim_code = manim_match.group(1).strip()
        
        return manim_code, json_result


# 单例
dify_service = DifyService()
