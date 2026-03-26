"""
Dify workflow integration.
"""

import asyncio
import json
import re
import time
from typing import Optional, Tuple, Any, Dict

import httpx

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
        Try to convert payload to a valid interactive JSON string.
        Return None if payload is missing/invalid, so caller can keep waiting.
        """
        if payload is None:
            return None

        if isinstance(payload, str):
            cleaned = self._clean_interactive_json_text(payload)
            if not cleaned:
                return None
            try:
                parsed = json.loads(cleaned)
                if isinstance(parsed, dict) and isinstance(parsed.get("model"), dict):
                    return json.dumps(parsed, ensure_ascii=False, separators=(",", ":"))
            except Exception:
                return None
            return None

        if isinstance(payload, (dict, list)):
            try:
                text = json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
                parsed = json.loads(text)
                if isinstance(parsed, dict) and isinstance(parsed.get("model"), dict):
                    return text
            except Exception:
                return None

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

    async def solve_problem_stream(
        self,
        image_data: bytes,
        steps_queue: "asyncio.Queue[DifyResult]",
        manim_code_queue: "asyncio.Queue[Optional[str]]",
        interactive_json_queue: "asyncio.Queue[Optional[str]]",
        node_steps_title: str = "QUESTION_SOLVER",
        node_interactive_title: str = "JSON_GENERATOR",
    ) -> None:
        """
        Stream Dify workflow and push milestones into queues:
        - When QUESTION_SOLVER node finishes: parse steps JSON and push DifyResult to steps_queue.
        - When JSON_GENERATOR node finishes: push 3D interactive JSON string to interactive_json_queue.
        - When workflow finishes: push manim_code (may be None) to manim_code_queue.

        This enables solve.py to return early (steps first) without waiting for the full workflow.
        """
        upload_start = time.monotonic()
        file_id = await self._upload_file(image_data)
        upload_elapsed = time.monotonic() - upload_start
        if not file_id:
            # Unblock consumers (background tasks) to avoid hanging.
            await manim_code_queue.put(None)
            raise Exception("Failed to upload image to Dify.")
        print(f"[DifyStream] upload done in {upload_elapsed:.2f}s file_id={file_id}")

        steps_sent = False
        manim_sent = False
        interactive_sent = False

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

        try:
            async with _http_client(300.0) as client:
                async with client.stream(
                    "POST",
                    f"{self.base_url}/workflows/run",
                    headers=headers,
                    json=payload,
                ) as response:
                    workflow_start = time.monotonic()
                    print(f"[DifyStream] workflow stream opened after upload. start_t=0.00s")
                    if response.status_code >= 400:
                        error_detail = (await response.aread()).decode("utf-8", errors="replace")
                        raise Exception(
                            f"Dify workflow failed ({response.status_code}): {error_detail[:500]}"
                        )

                    async for line in response.aiter_lines():
                        if not line.startswith("data: "):
                            continue

                        try:
                            event_data = json.loads(line[6:])
                        except json.JSONDecodeError:
                            continue

                        event_type = event_data.get("event", "")

                        if event_type == "node_finished":
                            elapsed = time.monotonic() - workflow_start
                            node_title, outputs = self._extract_node_title_and_outputs(event_data)
                            print(
                                f"[DifyStream] node_finished title={node_title or 'unknown'} t={elapsed:.2f}s "
                                f"outputs_keys={list(outputs.keys())[:8]}"
                            )

                            # 解题步骤：监听 QUESTION_SOLVER
                            if node_title == node_steps_title and not steps_sent:
                                answer_payload = self._pick_first_present(
                                    outputs,
                                    (
                                        "text",
                                        "ANSWER",
                                        "answer",
                                        "value",
                                        "output",
                                        "result",
                                    ),
                                )
                                if answer_payload is not None:
                                    parse_start = time.monotonic()
                                    dify_result = self._parse_answer_payload(answer_payload)
                                    parse_elapsed = time.monotonic() - parse_start
                                    if dify_result:
                                        print(
                                            f"[DifyStream] parsed steps from {node_steps_title} in {parse_elapsed:.2f}s "
                                            f"(since workflow {elapsed:.2f}s), step_count={len(dify_result.steps)}"
                                        )
                                        await steps_queue.put(dify_result)
                                        steps_sent = True

                            # 3D 交互 JSON：监听 JSON_GENERATOR 及常见别名节点（如“json输出”）
                            is_interactive_node = (
                                node_title == node_interactive_title
                                or (isinstance(node_title, str) and "json" in node_title.lower())
                                or (isinstance(node_title, str) and "JSON" in node_title)
                            )
                            if is_interactive_node and not interactive_sent:
                                interactive_payload = self._pick_first_present(
                                    outputs,
                                    (
                                        "result",
                                        "text",
                                        "output",
                                        "value",
                                        "json",
                                        "interactive",
                                    ),
                                )

                                interactive_json = self._extract_valid_interactive_json(interactive_payload)

                                if interactive_json is not None:
                                    await interactive_json_queue.put(interactive_json)
                                    interactive_sent = True
                                    print(
                                        f"[DifyStream] interactive_json captured from node={node_title}, "
                                        f"len={len(interactive_json)}"
                                    )

                        if event_type == "workflow_finished":
                            total_elapsed = time.monotonic() - workflow_start
                            workflow_outputs = event_data.get("data", {}).get("outputs", {}) or {}
                            print(f"[DifyStream] workflow_finished t={total_elapsed:.2f}s")
                            manim_code, dify_result = self._parse_workflow_outputs(workflow_outputs)

                            if not steps_sent and dify_result:
                                await steps_queue.put(dify_result)
                                steps_sent = True

                            if not manim_sent:
                                await manim_code_queue.put(manim_code)
                                manim_sent = True

                            # workflow_finished 时兜底拿 interactive_json
                            if not interactive_sent:
                                interactive_payload = self._pick_first_present(
                                    workflow_outputs,
                                    (
                                        "result",
                                        "text",
                                        "output",
                                        "value",
                                    ),
                                )

                                interactive_json = self._extract_valid_interactive_json(interactive_payload)
                                await interactive_json_queue.put(interactive_json)
                                interactive_sent = True
                                if interactive_json is not None:
                                    print(
                                        f"[DifyStream] interactive_json captured from workflow_finished, "
                                        f"len={len(interactive_json)}"
                                    )
                                else:
                                    print("[DifyStream] workflow_finished interactive payload invalid/empty.")

                            break

                        if event_type == "error":
                            elapsed = time.monotonic() - workflow_start
                            print(f"[DifyStream] workflow error t={elapsed:.2f}s msg={event_data.get('message')}")
                            raise Exception(event_data.get("message", "Unknown Dify workflow error"))

            # In case workflow_finished didn't arrive for some reason, unblock consumers.
            if not manim_sent:
                await manim_code_queue.put(None)
            if not interactive_sent:
                await interactive_json_queue.put(None)
            if not steps_sent:
                # Push a minimal fallback so solve.py won't hang.
                fallback = self._create_fallback_result("")
                if fallback is None:
                    fallback = DifyResult(analysis="", steps=[], final_answer="")
                await steps_queue.put(fallback)
        except Exception as exc:
            print(f"[DifyStream] failed: {exc}")
            if not manim_sent:
                await manim_code_queue.put(None)
            if not interactive_sent:
                await interactive_json_queue.put(None)
            if not steps_sent:
                fallback = self._create_fallback_result(str(exc))
                if fallback is None:
                    fallback = DifyResult(analysis="解析失败", steps=[], final_answer="")
                await steps_queue.put(fallback)
            raise

    def _parse_workflow_outputs(self, outputs: dict) -> Tuple[Optional[str], Optional[DifyResult]]:
        print(f"Parsing workflow outputs. keys={list(outputs.keys())}")

        manim_code = outputs.get("manim_code", "") or None
        answer_data = outputs.get("ANSWER", "") or outputs.get("answer", "")

        json_result = self._parse_answer_payload(answer_data)
        if json_result:
            print(f"Structured answer parsed successfully. step_count={len(json_result.steps)}")
            return manim_code, json_result

        print("Structured answer parse failed, using fallback extraction.")
        fallback_result = self._create_fallback_result(str(answer_data))
        return manim_code, fallback_result

    def _parse_answer_payload(self, answer_data) -> Optional[DifyResult]:
        try:
            if isinstance(answer_data, dict):
                return DifyResult(**answer_data)

            if isinstance(answer_data, str):
                text = answer_data.strip()
                if not text:
                    return None

                direct = self._try_parse_json_object(text)
                if direct:
                    return direct

                extracted = self._extract_json_from_string(text)
                if extracted:
                    return extracted
        except Exception as exc:
            print(f"Failed to parse ANSWER payload: {exc}")
        return None

    def _try_parse_json_object(self, text: str) -> Optional[DifyResult]:
        try:
            return DifyResult(**json.loads(text))
        except Exception:
            return None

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
                print(f"Embedded JSON parse failed: {exc}")
        return None

    def _clean_interactive_json_text(self, text: str) -> str:
        """
        Dify 的 JSON_GENERATOR 可能会返回带 ```json``` 代码围栏或夹杂说明的文本。
        这里尽量提取/规整成可被 `JSON.parse` 的合法 JSON 字符串。
        """
        candidate = (text or "").strip()
        if not candidate:
            return candidate

        # 1) 去掉 ```json ... ``` 围栏
        code_fence_match = re.search(r"```(?:json)?\s*([\s\S]*?)```", candidate, flags=re.IGNORECASE)
        if code_fence_match:
            candidate = code_fence_match.group(1).strip()

        # 2) 如果整体就是合法 JSON，直接规整输出（保证键值分隔符一致）
        try:
            loaded = json.loads(candidate)
            # 有些工作流会把 JSON 再包一层字符串，此时需要再解析一次
            if isinstance(loaded, str):
                inner = loaded.strip()
                if inner.startswith("{") or inner.startswith("["):
                    try:
                        inner_loaded = json.loads(inner)
                        return json.dumps(inner_loaded, ensure_ascii=False, separators=(",", ":"))
                    except Exception:
                        pass
            # 仅当解析结果为对象/数组时，才返回规整后的 JSON 字符串
            if isinstance(loaded, (dict, list)):
                return json.dumps(loaded, ensure_ascii=False, separators=(",", ":"))
        except Exception:
            pass

        # 3) 尝试从第一个 `{` 到最后一个 `}` 裁剪
        start = candidate.find("{")
        end = candidate.rfind("}")
        if start != -1 and end != -1 and end > start:
            sub = candidate[start : end + 1].strip()
            try:
                loaded = json.loads(sub)
                return json.dumps(loaded, ensure_ascii=False, separators=(",", ":"))
            except Exception:
                pass

        # 4) 最后退回原文本（让前端按原逻辑尝试 parse；失败则报错方便定位）
        return (text or "").strip()

    def _create_fallback_result(self, text: str) -> Optional[DifyResult]:
        try:
            content = re.sub(r"<think>|</think>", "", text).strip()
            content = re.sub(r'^[\s"\']+|[\s"\']+$', "", content)
            if not content:
                return None

            paragraphs = [item.strip() for item in content.split("\n\n") if item.strip()]
            if not paragraphs:
                paragraphs = [item.strip() for item in content.split("\n") if item.strip()]

            cleaned_paragraphs = [self._strip_json_labels(item) for item in paragraphs]
            cleaned_paragraphs = [item for item in cleaned_paragraphs if item]
            if not cleaned_paragraphs:
                return None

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
            return None

    def _strip_json_labels(self, text: str) -> str:
        cleaned = text.strip().strip(",")
        cleaned = re.sub(r'^"(analysis|steps|title|content|final_answer)"\s*:\s*', "", cleaned)
        cleaned = cleaned.strip().strip('"')
        return cleaned


dify_service = DifyService()
