"""
Dify workflow integration.
"""

import asyncio
import json
import re
import time
from typing import Optional, Tuple, Any, Dict

import httpx
from tenacity import retry, stop_after_attempt, wait_exponential

from config import DIFY_API_KEY, DIFY_BASE_URL
from models.schemas import DifyResult


def _http_client(timeout: float) -> httpx.AsyncClient:
    return httpx.AsyncClient(timeout=timeout, trust_env=False)


class DifyService:
    def __init__(self):
        self.api_key = DIFY_API_KEY
        self.base_url = DIFY_BASE_URL

    def _extract_node_title_and_outputs(self, event_data: dict) -> tuple[Optional[str], Dict[str, Any]]:
        """
        Dify streaming event payload varies between versions/workflow types.
        This helper tries a few common places to get node title + outputs.
        """
        data = event_data.get("data") or {}

        # Typical shapes:
        # - data: { "title": "...", "outputs": {...} }
        # - data: { "node": { "title": "..." }, "outputs": {...} }
        node_title = data.get("title")
        if not node_title and isinstance(data.get("node"), dict):
            node_title = data.get("node", {}).get("title")

        outputs = data.get("outputs") or {}
        if not isinstance(outputs, dict):
            outputs = {}
        return node_title, outputs

    def _pick_first_present(self, outputs: Dict[str, Any], keys: tuple[str, ...]) -> Any:
        for k in keys:
            if k in outputs and outputs[k] is not None:
                return outputs[k]
        return None

    def _extract_valid_interactive_json(self, payload: Any) -> Optional[str]:
        """
        提取并进行强校验的 3D 数据。
        必须拦截未转义的 LaTeX 反斜杠，防止前端 JSON.parse 崩溃。
        """
        if payload is None:
            return None

        if isinstance(payload, str):
            cleaned = self._clean_interactive_json_text(payload)
            if not cleaned:
                return None
            
            # 【防线1】：利用反斜杠修复工具，处理 \sqrt 等未转义符号
            cleaned = self._fix_latex_backslashes(cleaned)

            # 【防线2】：重新加回强校验！确保发给前端的是 100% 纯正合法的 JSON
            try:
                parsed = json.loads(cleaned)
                if "model" in parsed and "type" in parsed["model"]:
                    return json.dumps(parsed, ensure_ascii=False, separators=(",", ":"))
            except Exception as e:
                print(f"[DEBUG] JSON 强校验失败: {e}\n截取后的问题字符串为: {cleaned}")
                return None
            
        elif isinstance(payload, (dict, list)):
            try:
                text = json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
                if '"model"' in text:
                    return text
            except Exception:
                pass

        return None

    def _parse_partial_steps(self, text: str) -> Optional[DifyResult]:
        """专门用于流式截取未闭合的 JSON 结构"""
        try:
            # 提取 analysis
            analysis_match = re.search(r'"analysis"\s*:\s*"([^"]*)', text)
            analysis = analysis_match.group(1).replace('\\n', '\n') if analysis_match else ""
            
            steps = []
            # 提取已经完整生成的步骤
            matches = re.finditer(r'"title"\s*:\s*"([^"]*)"\s*,\s*"content"\s*:\s*"([^"]*)', text)
            for m in matches:
                steps.append({"title": m.group(1).replace('\\n', '\n'), "content": m.group(2).replace('\\n', '\n')})
                
            # 提取正在生成中（只有开头没有结尾双引号）的步骤
            trailing_match = re.search(r'"title"\s*:\s*"([^"]*)"\s*,\s*"content"\s*:\s*"([^"]*)$', text)
            if trailing_match:
                steps.append({"title": trailing_match.group(1).replace('\\n', '\n'), "content": trailing_match.group(2).replace('\\n', '\n')})

            if analysis or steps:
                return DifyResult(analysis=analysis, steps=steps, final_answer="")
        except Exception:
            pass
        return None

    async def solve_problem(self, image_data: bytes) -> Tuple[Optional[str], Optional[DifyResult]]:
        file_id = await self._upload_file(image_data)
        if not file_id:
            raise Exception("Failed to upload image to Dify.")

        print(f"Uploaded image to Dify. file_id={file_id}")
        return await self._run_workflow(file_id)

    async def _upload_file(self, image_data: bytes) -> Optional[str]:
        headers = {"Authorization": f"Bearer {self.api_key}"}
        files = {"file": ("math_problem.png", image_data, "image/png")}
        data = {"user": "android-app-user"}

        try:
            async with _http_client(180.0) as client:
                response = await client.post(
                    f"{self.base_url}/files/upload",
                    headers=headers,
                    files=files,
                    data=data,
                )
                print(f"Dify upload status={response.status_code}")
                print(f"Dify upload body={response.text[:500]}")
                response.raise_for_status()
                return response.json().get("id")
        except httpx.HTTPStatusError as exc:
            print(f"Dify upload HTTP error: {exc.response.status_code} - {exc.response.text}")
            return None
        except Exception as exc:
            print(f"Dify upload failed: {exc}")
            return None

    # 添加重试机制：最多重试3次，等待时间指数增长（2秒、4秒、8秒）
    @retry(stop=stop_after_attempt(3), wait=wait_exponential(multiplier=1, min=2, max=10))
    async def _run_workflow(self, file_id: str) -> Tuple[Optional[str], Optional[DifyResult]]:
        headers = {
            "Authorization": f"Bearer {self.api_key}",
            "Content-Type": "application/json",
        }
        payload = {
            "inputs": {
                "image_input": {
                    "type": "image",
                    "transfer_method": "local_file",
                    "upload_file_id": file_id,
                }
            },
            "response_mode": "streaming",
            "user": "android-app-user",
        }

        print(f"Running Dify workflow in streaming mode. payload={payload}")

        try:
            async with _http_client(300.0) as client:
                async with client.stream(
                    "POST",
                    f"{self.base_url}/workflows/run",
                    headers=headers,
                    json=payload,
                ) as response:
                    print(f"Dify workflow status={response.status_code}")

                    if response.status_code >= 400:
                        error_detail = (await response.aread()).decode("utf-8", errors="replace")
                        raise Exception(f"Dify workflow failed ({response.status_code}): {error_detail[:500]}")

                    workflow_outputs = {}
                    async for line in response.aiter_lines():
                        if not line.startswith("data: "):
                            continue

                        try:
                            event_data = json.loads(line[6:])
                        except json.JSONDecodeError:
                            continue

                        event_type = event_data.get("event", "")
                        print(f"Dify event={event_type}")

                        if event_type == "workflow_finished":
                            workflow_outputs = event_data.get("data", {}).get("outputs", {})
                            print(
                                "Workflow finished. outputs="
                                f"{json.dumps(workflow_outputs, ensure_ascii=False)[:1000]}"
                            )
                            break

                        if event_type == "error":
                            raise Exception(event_data.get("message", "Unknown Dify workflow error"))

                    if not workflow_outputs:
                        raise Exception("Workflow finished without outputs.")

                    return self._parse_workflow_outputs(workflow_outputs)
        except httpx.RequestError as exc:
            print(f"Dify request failed: {exc}")
            raise Exception(f"Dify workflow request failed: {exc}")

    # 添加重试机制：最多重试3次，等待时间指数增长（2秒、4秒、8秒）
    @retry(stop=stop_after_attempt(3), wait=wait_exponential(multiplier=1, min=2, max=10))
    async def solve_problem_stream(
        self,
        image_data: bytes,
        steps_queue: "asyncio.Queue[Any]",  # 类型提示改为 Any，因为我们会传字典
        manim_code_queue: "asyncio.Queue[Optional[str]]",
        interactive_json_queue: "asyncio.Queue[Optional[str]]",
        node_steps_title: str = "QUESTION_SOLVER",
        node_interactive_title: str = "JSON_GENERATOR",
    ) -> None:
        upload_start = time.monotonic()
        file_id = await self._upload_file(image_data)
        if not file_id:
            await manim_code_queue.put(None)
            raise Exception("Failed to upload image to Dify.")
        
        # 初始状态推送
        await steps_queue.put({"status": "图片上传成功，正在识别题目内容..."})

        steps_sent = False
        manim_sent = False
        interactive_sent = False

        headers = {
            "Authorization": f"Bearer {self.api_key}",
            "Content-Type": "application/json",
        }
        payload = {
            "inputs": {"image_input": {"type": "image", "transfer_method": "local_file", "upload_file_id": file_id}},
            "response_mode": "streaming",
            "user": "android-app-user",
        }

        try:
            async with _http_client(300.0) as client:
                async with client.stream("POST", f"{self.base_url}/workflows/run", headers=headers, json=payload) as response:
                    
                    if response.status_code >= 400:
                        error_detail = (await response.aread()).decode("utf-8", errors="replace")
                        raise Exception(f"Dify workflow failed ({response.status_code}): {error_detail[:500]}")

                    async for line in response.aiter_lines():
                        if not line.startswith("data: "):
                            continue
                        try:
                            event_data = json.loads(line[6:])
                        except json.JSONDecodeError:
                            continue

                        event_type = event_data.get("event", "")
                        
                        # ---------------------------------------------------------
                        # 【核心修改区】不再处理 text_chunk，全靠 node_finished
                        # ---------------------------------------------------------
                        if event_type == "node_finished":
                            node_title, outputs = self._extract_node_title_and_outputs(event_data)
                            print(f"[DifyStream] 节点完成: {node_title}")

                            # 1. 视觉解析节点完成
                            if node_title == "Vision_Parser":
                                await steps_queue.put({"status": "图片解析成功，正在调用 AI 生成解题步骤..."})

                            # 2. 解题步骤节点完成
                            elif node_title == node_steps_title:
                                answer_payload = self._pick_first_present(outputs, ("text", "ANSWER", "answer", "result"))
                                if answer_payload is not None:
                                    dify_result = self._parse_answer_payload(answer_payload)
                                    if dify_result:
                                        # 将结果打包成字典发送
                                        await steps_queue.put({"status": "解题步骤生成完毕！", "steps": dify_result})
                                        steps_sent = True

                            # 3. 坐标生成节点完成（过渡状态）
                            elif node_title == "Coordinate_Solver":
                                await steps_queue.put({"status": "逻辑推导完成，正在构建 3D 空间交互模型..."})

                            # 4. 3D JSON 节点完成
                            is_interactive_node = (
                                node_title == node_interactive_title
                                or (isinstance(node_title, str) and "json" in node_title.lower())
                                or (isinstance(node_title, str) and "JSON" in node_title)
                            )
                            if is_interactive_node and not interactive_sent:
                                # 【统一逻辑 第一步】：同样优先从 "text" 取值！完全复刻解题步骤的取值器
                                interactive_payload = self._pick_first_present(outputs, ("text", "result", "output", "json"))
                                
                                # 【统一逻辑 第二步】：防空判断
                                if interactive_payload is not None:
                                    # 【统一逻辑 第三步】：调用专属提取器进行强力容错解析 (剥离 markdown, 截取 {} 等)
                                    interactive_json = self._extract_valid_interactive_json(interactive_payload)
                                    
                                    # 【统一逻辑 第四步】：解析成功则入队点亮，失败则扔出 None 阻断异常
                                    if interactive_json:
                                        await interactive_json_queue.put(interactive_json)
                                        interactive_sent = True
                                        await steps_queue.put({"status": "3D 交互数据生成成功，即将解锁引擎..."})
                                        print(f"[DifyStream] 成功提取 3D JSON 数据")
                                        print(f"[DEBUG] 3D JSON 内容: {interactive_json}")
                                    else:
                                        print(f"[DifyStream] 3D JSON 提取失败或格式错误，安全跳过此节点")
                                        await interactive_json_queue.put(None)
                                        interactive_sent = True

                        elif event_type == "workflow_finished":
                            workflow_outputs = event_data.get("data", {}).get("outputs", {}) or {}
                            manim_code, dify_result = self._parse_workflow_outputs(workflow_outputs)

                            if not steps_sent and dify_result:
                                await steps_queue.put({"steps": dify_result})
                                steps_sent = True

                            if not manim_sent:
                                await manim_code_queue.put(manim_code)
                                manim_sent = True

                            if not interactive_sent:
                                interactive_payload = self._pick_first_present(workflow_outputs, ("result", "text"))
                                interactive_json = self._extract_valid_interactive_json(interactive_payload)
                                await interactive_json_queue.put(interactive_json)
                                interactive_sent = True
                                if interactive_json:
                                    print(f"[DifyStream] 从 workflow_finished 中成功提取 3D JSON 数据")
                                    print(f"[DEBUG] workflow_finished 3D JSON 内容: {interactive_json}")
                            
                            await steps_queue.put(None) # 发送结束标记
                            break

                        elif event_type == "error":
                            raise Exception(event_data.get("message", "Workflow error"))

            if not manim_sent: await manim_code_queue.put(None)
            if not interactive_sent: await interactive_json_queue.put(None)
            # 🛑 修复 3：去掉 if not steps_sent 的限制，确保流断开时一定发 None
            await steps_queue.put(None)

        except Exception as exc:
            print(f"[DifyStream] failed: {exc}")
            # ...异常处理保持不变...
            if not manim_sent:
                await manim_code_queue.put(None)
            if not interactive_sent:
                await interactive_json_queue.put(None)
            if not steps_sent:
                fallback = self._create_fallback_result(str(exc))
                if fallback is None:
                    fallback = DifyResult(analysis="解析失败", steps=[], final_answer="")
                # 🛑 修复 1：包装成 dict，否则 solve.py 会忽略它
                await steps_queue.put({"steps": fallback, "status": "AI 生成超时或失败"})
            
            # 🛑 修复 2：极其重要！必须发出 None 结束信号，打破死锁
            await steps_queue.put(None) 
            raise

    def _parse_workflow_outputs(self, outputs: dict) -> Tuple[Optional[str], DifyResult]:
        print(f"Parsing workflow outputs. keys={list(outputs.keys())}")

        manim_code = outputs.get("manim_code", "") or None
        answer_data = self._pick_first_present(outputs, ("ANSWER", "answer", "result", "text"))

        json_result = self._parse_answer_payload(answer_data)
        if json_result:
            print(f"Structured answer parsed successfully. step_count={len(json_result.steps)}")
            return manim_code, json_result

        print("Structured answer parse failed, using fallback extraction.")
        fallback_result = self._create_fallback_result(str(answer_data))
        return manim_code, fallback_result

    def _parse_answer_payload(self, answer_data) -> DifyResult:
        try:
            if isinstance(answer_data, dict):
                print(f"[DEBUG] 原生解题步骤 JSON (dict): {json.dumps(answer_data, ensure_ascii=False)[:200]}...")
                return DifyResult(**answer_data)

            if isinstance(answer_data, str):
                print(f"[DEBUG] 原生解题步骤 JSON (str): {answer_data[:200]}...")
                text = answer_data.strip()
                if not text:
                    return self._create_fallback_result("空响应")

                direct = self._try_parse_json_object(text)
                if direct:
                    # 使用 Pydantic 的 model_dump() 方法序列化
                    print(f"[DEBUG] 清晰后的解题步骤: {json.dumps(direct.model_dump(), ensure_ascii=False)[:200]}...")
                    return direct

                extracted = self._extract_json_from_string(text)
                if extracted:
                    # 使用 Pydantic 的 model_dump() 方法序列化
                    print(f"[DEBUG] 清晰后的解题步骤: {json.dumps(extracted.model_dump(), ensure_ascii=False)[:200]}...")
                    return extracted
        except Exception as exc:
            print(f"Failed to parse ANSWER payload: {exc}")
        
        # 保底机制：绝对不返回None
        fallback = self._create_fallback_result(str(answer_data))
        # 使用 Pydantic 的 model_dump() 方法序列化
        print(f"[DEBUG] 保底解题步骤: {json.dumps(fallback.model_dump(), ensure_ascii=False)[:200]}...")
        return fallback

    def _try_parse_json_object(self, text: str) -> Optional[DifyResult]:
        try:
            return DifyResult(**json.loads(text))
        except Exception as exc:
            print(f"Direct JSON parse failed: {exc}, trying fix...")
            # 二次尝试：修复LaTeX反斜杠
            try:
                fixed_text = self._fix_latex_backslashes(text)
                return DifyResult(**json.loads(fixed_text))
            except Exception as fix_exc:
                print(f"Fixed JSON parse failed: {fix_exc}")
                return None

    def _fix_latex_backslashes(self, json_str: str) -> str:
        """修复LaTeX反斜杠转义问题"""
        # 将非JSON转义符的单反斜杠转换为双反斜杠
        return re.sub(r'\\(?![\\"/bfnrtu])', r'\\\\', json_str)

    def _extract_json_from_string(self, text: str) -> Optional[DifyResult]:
        patterns = [
            r"\{[\s\S]*\"analysis\"[\s\S]*\"steps\"[\s\S]*\"final_answer\"[\s\S]*\}",
            r"\{[\s\S]*\"analysis\"[\s\S]*\"steps\"[\s\S]*\}",
        ]
        for pattern in patterns:
            match = re.search(pattern, text)
            if not match:
                continue
            try:
                data = json.loads(match.group())
                if "final_answer" not in data:
                    data["final_answer"] = ""
                return DifyResult(**data)
            except Exception as exc:
                print(f"Embedded JSON parse failed: {exc}, trying fix...")
                # 二次尝试：修复LaTeX反斜杠
                try:
                    fixed_text = self._fix_latex_backslashes(match.group())
                    data = json.loads(fixed_text)
                    if "final_answer" not in data:
                        data["final_answer"] = ""
                    return DifyResult(**data)
                except Exception as fix_exc:
                    print(f"Fixed JSON parse failed: {fix_exc}")
        return None

    def _clean_interactive_json_text(self, text: str) -> str:
        """
        终极 3D JSON 提取器（基于定点切除）：
        针对大模型在结尾处胡言乱语的情况，精准截取到 model 节点结束，然后强制闭合。
        """
        candidate = (text or "").strip()
        if not candidate:
            return candidate

        # 1) 去除 Markdown 围栏
        import re
        code_fence_match = re.search(r"```(?:json)?\s*([\s\S]*?)```", candidate, flags=re.IGNORECASE)
        if code_fence_match:
            candidate = code_fence_match.group(1).strip()

        # 2) 找到 model 节点的开始位置
        model_start = candidate.find('"model":')
        if model_start == -1:
            # 如果没有找到 model 节点，使用备用方案
            start_index = candidate.find("{")
            if start_index == -1:
                return candidate
            json_part = candidate[start_index:]
            return self._simple_json_cleanup(json_part)

        # 3) 定位到 model 节点的左大括号
        model_brace_start = candidate.find('{', model_start)
        if model_brace_start == -1:
            # 如果没有找到 model 节点的左大括号，使用备用方案
            start_index = candidate.find("{")
            if start_index == -1:
                return candidate
            json_part = candidate[start_index:]
            return self._simple_json_cleanup(json_part)

        # 4) 只数 model 内部的括号
        brace_count = 1
        model_end = -1
        for i in range(model_brace_start + 1, len(candidate)):
            if candidate[i] == '{':
                brace_count += 1
            elif candidate[i] == '}':
                brace_count -= 1
                if brace_count == 0:
                    model_end = i + 1
                    break

        if model_end == -1:
            # 如果没有找到完整的 model 节点，使用备用方案
            start_index = candidate.find("{")
            if start_index == -1:
                return candidate
            json_part = candidate[start_index:]
            return self._simple_json_cleanup(json_part)

        # 5) 外科手术式截取：从第一个左大括号到 model 节点结束
        start_index = candidate.find("{")
        if start_index == -1:
            return candidate

        # 截取到 model 节点结束
        cleaned_json = candidate[start_index:model_end]
        
        # 6) 安全的闭合兜底：确保完整的 JSON 结构
        # 检查是否已经闭合
        left_braces = cleaned_json.count("{")
        right_braces = cleaned_json.count("}")
        if left_braces > right_braces:
            cleaned_json += "}" * (left_braces - right_braces)
            print(f"[DEBUG] 3D JSON 修复：补全了 {left_braces - right_braces} 个缺失的右大括号")
        elif left_braces < right_braces:
            # 如果右括号多了，截断到最后一个完整的 JSON
            last_brace_index = cleaned_json.rfind("}")
            if last_brace_index != -1:
                cleaned_json = cleaned_json[:last_brace_index + 1]

        # 7) 最后再确保是一个完整的 JSON 对象
        if cleaned_json.count("{") == cleaned_json.count("}"):
            return cleaned_json.strip()
        else:
            # 终极兜底：强制闭合
            open_braces = cleaned_json.count("{")
            close_braces = cleaned_json.count("}")
            if open_braces > close_braces:
                cleaned_json += "}" * (open_braces - close_braces)
            return cleaned_json.strip()

    def _simple_json_cleanup(self, json_str: str) -> str:
        """
        简单的 JSON 清理备用方案
        """
        if not json_str:
            return json_str

        # 数括号
        left_braces = json_str.count("{")
        right_braces = json_str.count("}")

        # 补全或截断
        if left_braces > right_braces:
            return json_str + "}" * (left_braces - right_braces)
        elif left_braces < right_braces:
            last_brace_index = json_str.rfind("}")
            if last_brace_index != -1:
                return json_str[:last_brace_index + 1]
        return json_str.strip()

    def _create_fallback_result(self, text: str) -> DifyResult:
        try:
            content = re.sub(r"<think>|</think>", "", text).strip()
            content = re.sub(r'^[\s"\']+|[\s"\']+$', "", content)
            if not content:
                return DifyResult(analysis="解析失败", steps=[], final_answer="")

            paragraphs = [item.strip() for item in content.split("\n\n") if item.strip()]
            if not paragraphs:
                paragraphs = [item.strip() for item in content.split("\n") if item.strip()]

            cleaned_paragraphs = [self._strip_json_labels(item) for item in paragraphs]
            cleaned_paragraphs = [item for item in cleaned_paragraphs if item]
            if not cleaned_paragraphs:
                return DifyResult(analysis="无法提取有效内容", steps=[], final_answer="")

            steps = []
            for index, paragraph in enumerate(cleaned_paragraphs[:5], start=1):
                steps.append(
                    {
                        "title": f"解题步骤 {index}",
                        "content": paragraph[:300],
                    }
                )

            return DifyResult(
                analysis=cleaned_paragraphs[0][:300],
                steps=steps,
                final_answer=cleaned_paragraphs[-1][:120],
            )
        except Exception as exc:
            print(f"Fallback answer extraction failed: {exc}")
            return DifyResult(analysis="解析失败", steps=[], final_answer="")

    def _strip_json_labels(self, text: str) -> str:
        cleaned = text.strip().strip(",")
        cleaned = re.sub(r'^"(analysis|steps|title|content|final_answer)"\s*:\s*', "", cleaned)
        cleaned = cleaned.strip().strip('"')
        return cleaned


dify_service = DifyService()
