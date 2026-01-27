"""
Dify API 服务 - 调用 Dify 工作流
"""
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
    
    async def solve_problem(self, image_data: bytes) -> Tuple[Optional[str], Optional[DifyResult]]:
        """
        调用 Dify 工作流解题
        
        Args:
            image_data: 图片二进制数据
            
        Returns:
            Tuple[manim_code, dify_result]: Manim代码和解题结果
        """
        try:
            # 第一步：上传文件到 Dify
            file_id = await self._upload_file(image_data)
            if not file_id:
                raise Exception("文件上传失败")
            
            print(f"文件上传成功，file_id: {file_id}")
            
            # 第二步：调用工作流
            result = await self._run_workflow(file_id)
            return result
            
        except Exception as e:
            print(f"Dify调用失败: {str(e)}")
            raise
    
    async def _upload_file(self, image_data: bytes) -> Optional[str]:
        """
        上传文件到 Dify 获取 file_id
        
        Returns:
            file_id 或 None
        """
        headers = {
            "Authorization": f"Bearer {self.api_key}"
        }
        
        # 使用 multipart/form-data 格式上传
        files = {
            "file": ("math_problem.png", image_data, "image/png")
        }
        data = {
            "user": "android-app-user"
        }
        
        try:
            async with httpx.AsyncClient(timeout=180.0) as client:
                response = await client.post(
                    f"{self.base_url}/files/upload",
                    headers=headers,
                    files=files,
                    data=data
                )
                
                print(f"文件上传响应状态: {response.status_code}")
                print(f"文件上传响应内容: {response.text[:500]}")
                
                response.raise_for_status()
                result = response.json()
                
                # 返回 file_id
                return result.get("id")
                
        except httpx.HTTPStatusError as e:
            print(f"文件上传HTTP错误: {e.response.status_code} - {e.response.text}")
            return None
        except Exception as e:
            print(f"文件上传异常: {str(e)}")
            return None
    
    async def _run_workflow(self, file_id: str) -> Tuple[Optional[str], Optional[DifyResult]]:
        """
        调用 Dify 工作流 - 使用流式响应避免超时
        
        Args:
            file_id: 上传的文件ID
            
        Returns:
            Tuple[manim_code, dify_result]
        """
        headers = {
            "Authorization": f"Bearer {self.api_key}",
            "Content-Type": "application/json"
        }
        
        # 使用 streaming 模式避免网关超时
        payload = {
            "inputs": {
                "image_input": {
                    "type": "image",
                    "transfer_method": "local_file",
                    "upload_file_id": file_id
                }
            },
            "response_mode": "streaming",
            "user": "android-app-user"
        }
        
        print(f"发送工作流请求 (streaming模式): {payload}")
        
        try:
            async with httpx.AsyncClient(timeout=300.0) as client:
                async with client.stream(
                    "POST",
                    f"{self.base_url}/workflows/run",
                    headers=headers,
                    json=payload
                ) as response:
                    
                    print(f"工作流响应状态: {response.status_code}")
                    
                    if response.status_code >= 400:
                        error_text = await response.aread()
                        error_detail = error_text.decode('utf-8')
                        print(f"===== Dify API 错误详情 =====")
                        print(error_detail[:2000])
                        print(f"=============================")
                        raise Exception(f"Dify工作流错误({response.status_code}): {error_detail[:500]}")
                    
                    # 收集所有流式事件
                    full_response = ""
                    workflow_outputs = {}
                    
                    async for line in response.aiter_lines():
                        if line.startswith("data: "):
                            data_str = line[6:]  # 移除 "data: " 前缀
                            try:
                                event_data = json.loads(data_str)
                                event_type = event_data.get("event", "")
                                
                                print(f"收到事件: {event_type}")
                                
                                if event_type == "workflow_finished":
                                    # 工作流完成，获取输出
                                    outputs = event_data.get("data", {}).get("outputs", {})
                                    workflow_outputs = outputs
                                    print(f"工作流完成，outputs: {json.dumps(outputs, ensure_ascii=False)[:1000]}")
                                    break
                                elif event_type == "error":
                                    error_msg = event_data.get("message", "未知错误")
                                    raise Exception(f"Dify工作流执行错误: {error_msg}")
                                    
                            except json.JSONDecodeError:
                                continue
                    
                    if not workflow_outputs:
                        raise Exception("未收到工作流完成事件")
                    
                    # 解析输出
                    return self._parse_workflow_outputs(workflow_outputs)
                
        except httpx.RequestError as e:
            print(f"工作流调用请求错误: {str(e)}")
            raise Exception(f"Dify工作流请求失败: {str(e)}")
    
    def _parse_workflow_outputs(self, outputs: dict) -> Tuple[Optional[str], Optional[DifyResult]]:
        """解析工作流输出"""
        print(f"解析outputs: {list(outputs.keys())}")
        
        manim_code = outputs.get("manim_code", "")
        answer_data = outputs.get("ANSWER", "")
        
        print(f"manim_code长度: {len(manim_code) if manim_code else 0}")
        print(f"ANSWER内容: {str(answer_data)[:500]}")
        
        # 解析 ANSWER JSON
        json_result = None
        if answer_data:
            try:
                if isinstance(answer_data, dict):
                    json_result = DifyResult(**answer_data)
                else:
                    json_data = json.loads(answer_data)
                    json_result = DifyResult(**json_data)
                print(f"成功解析JSON结果: {len(json_result.steps)} 个步骤")
            except Exception as e:
                print(f"ANSWER解析失败: {e}")
                # 尝试从字符串中提取 JSON
                json_result = self._extract_json_from_string(str(answer_data))
                
                # 如果还是失败，尝试从 <think> 标签中提取内容生成步骤
                if not json_result:
                    json_result = self._create_fallback_result_from_think(str(answer_data))
        
        return manim_code if manim_code else None, json_result
    
    def _create_fallback_result_from_think(self, text: str) -> Optional[DifyResult]:
        """从 <think> 文本中创建兜底的解题结果"""
        try:
            # 移除 <think> 标签
            content = re.sub(r'<think>|</think>', '', text).strip()
            
            if not content:
                return None
            
            # 尝试按段落分割成步骤
            paragraphs = [p.strip() for p in content.split('\n\n') if p.strip()]
            
            if not paragraphs:
                paragraphs = [p.strip() for p in content.split('\n') if p.strip() and len(p.strip()) > 20]
            
            # 取前 5 个段落作为步骤
            steps = []
            for i, para in enumerate(paragraphs[:5]):
                # 截取前 200 字符
                step_text = para[:200] + "..." if len(para) > 200 else para
                steps.append({
                    "step_number": i + 1,
                    "step_title": f"解题步骤 {i + 1}",
                    "step_content": step_text
                })
            
            if steps:
                print(f"从think文本创建了 {len(steps)} 个兜底步骤")
                return DifyResult(
                    analysis=content[:300] if len(content) > 300 else content,
                    steps=steps,
                    final_answer="详见解题步骤"
                )
            
            return None
        except Exception as e:
            print(f"创建兜底结果失败: {e}")
            return None
    
    def _parse_dify_response(self, response: dict) -> Tuple[Optional[str], Optional[DifyResult]]:
        """
        解析 Dify 工作流返回的结果
        
        输出变量：
        - manim_code: Python代码
        - ANSWER: JSON格式的解题步骤
        """
        try:
            # 获取工作流输出
            outputs = response.get("data", {}).get("outputs", {})
            
            if not outputs:
                print(f"Dify返回的outputs为空，完整响应: {response}")
                raise Exception("Dify返回结果为空")
            
            print(f"Dify outputs keys: {list(outputs.keys())}")
            print(f"Dify outputs: {json.dumps(outputs, ensure_ascii=False)[:2000]}")
            
            # 直接从指定的变量名获取内容
            manim_code = outputs.get("manim_code", "")
            answer_data = outputs.get("ANSWER", "")
            
            print(f"manim_code长度: {len(manim_code) if manim_code else 0}")
            print(f"ANSWER内容: {str(answer_data)[:500]}")
            
            # 解析 ANSWER JSON
            json_result = None
            if answer_data:
                try:
                    # 如果 ANSWER 已经是dict，直接使用
                    if isinstance(answer_data, dict):
                        json_result = DifyResult(**answer_data)
                    else:
                        # 如果是字符串，解析JSON
                        json_data = json.loads(answer_data)
                        json_result = DifyResult(**json_data)
                    print(f"成功解析JSON结果: {len(json_result.steps)} 个步骤")
                except Exception as e:
                    print(f"ANSWER解析失败: {e}")
                    # 尝试从字符串中提取JSON
                    json_result = self._extract_json_from_string(str(answer_data))
            
            if manim_code:
                print(f"成功获取Manim代码: {len(manim_code)} 字符")
            
            return manim_code if manim_code else None, json_result
            
        except Exception as e:
            print(f"解析Dify响应失败: {str(e)}")
            raise
    
    def _extract_json_from_string(self, text: str) -> Optional[DifyResult]:
        """从字符串中提取JSON"""
        try:
            json_pattern = r'\{[\s\S]*"analysis"[\s\S]*"steps"[\s\S]*"final_answer"[\s\S]*\}'
            json_match = re.search(json_pattern, text)
            if json_match:
                json_data = json.loads(json_match.group())
                return DifyResult(**json_data)
        except Exception as e:
            print(f"从字符串提取JSON失败: {e}")
        return None
    
    def _split_code_and_json(self, raw_output: str) -> Tuple[Optional[str], Optional[DifyResult]]:
        """
        将 Dify 输出分离为 Manim 代码和 JSON 结果
        """
        manim_code = None
        json_result = None
        
        # 尝试找到 JSON 部分
        json_pattern = r'\{[\s\S]*"analysis"[\s\S]*"steps"[\s\S]*"final_answer"[\s\S]*\}'
        json_match = re.search(json_pattern, raw_output)
        
        if json_match:
            json_str = json_match.group()
            try:
                json_data = json.loads(json_str)
                json_result = DifyResult(**json_data)
                print(f"成功解析JSON结果: {len(json_result.steps)} 个步骤")
            except (json.JSONDecodeError, Exception) as e:
                print(f"JSON解析失败: {e}")
        
        # Manim 代码是 JSON 之前的部分
        if json_match:
            manim_code = raw_output[:json_match.start()].strip()
            if manim_code:
                print(f"成功提取Manim代码: {len(manim_code)} 字符")
        else:
            # 如果没找到JSON，尝试提取 Manim 代码
            manim_pattern = r'(from manim import[\s\S]*?)(?=\{[\s\S]*"analysis"|$)'
            manim_match = re.search(manim_pattern, raw_output)
            if manim_match:
                manim_code = manim_match.group(1).strip()
        
        return manim_code, json_result


# 单例
dify_service = DifyService()
