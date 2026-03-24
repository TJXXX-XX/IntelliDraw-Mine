"""
Dify workflow integration.
"""

import json
import re
from typing import Optional, Tuple

import httpx

from config import DIFY_API_KEY, DIFY_BASE_URL
from models.schemas import DifyResult


def _http_client(timeout: float) -> httpx.AsyncClient:
    return httpx.AsyncClient(timeout=timeout, trust_env=False)


class DifyService:
    def __init__(self):
        self.api_key = DIFY_API_KEY
        self.base_url = DIFY_BASE_URL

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
