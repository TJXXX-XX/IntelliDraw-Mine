"""
Repair historical cached solution steps in question_bank.
"""

from __future__ import annotations

import json
import re
import sqlite3
from pathlib import Path


DB_PATH = Path(__file__).resolve().parent / "sql_app.db"


def unescape_json_like_text(text: str) -> str:
    return (
        text.replace("\\r\\n", "\n")
        .replace("\\n", "\n")
        .replace("\\t", " ")
        .replace('\\"', '"')
        .replace("\\/", "/")
        .strip()
    )


def cleanup_step_text(text: str) -> str:
    cleaned = unescape_json_like_text(text)
    cleaned = re.sub(r"^解题步骤\s*\d+\s*", "", cleaned)
    cleaned = re.sub(r'"(analysis|steps|title|content|final_answer)"\s*:\s*', "", cleaned)
    cleaned = re.sub(r"\$\$(.*?)\$\$", r"\1", cleaned, flags=re.DOTALL)

    replacements = {
        r"\(": "",
        r"\)": "",
        r"\[": "",
        r"\]": "",
        r"\,": " ",
        r"\;": " ",
        r"\:": " ",
        r"\!": "",
        r"\times": "×",
        r"\cdot": "·",
        r"\div": "÷",
        r"\neq": "≠",
        r"\leq": "≤",
        r"\geq": "≥",
        r"\perp": "⊥",
        r"\parallel": "∥",
        r"\theta": "θ",
        r"\alpha": "α",
        r"\beta": "β",
        r"\Delta": "Δ",
        r"\pi": "π",
        r"\sqrt": "sqrt",
        r"\left": "",
        r"\right": "",
    }
    for source, target in replacements.items():
        cleaned = cleaned.replace(source, target)

    while re.search(r"\\frac\{([^{}]+)\}\{([^{}]+)\}", cleaned):
        cleaned = re.sub(r"\\frac\{([^{}]+)\}\{([^{}]+)\}", r"(\1)/(\2)", cleaned)

    cleaned = cleaned.replace("\\\\", "\n")
    cleaned = re.sub(r"[ \t]+", " ", cleaned)
    cleaned = re.sub(r"\n{3,}", "\n\n", cleaned)
    cleaned = cleaned.replace(" \n", "\n").replace("\n ", "\n")
    return cleaned.strip().strip('"').strip(",，")


def extract_structured_steps(raw: str) -> list[str]:
    normalized = unescape_json_like_text(raw)
    markers = ('"analysis"', '"steps"', '"title"', '"content"')
    if not any(marker in normalized for marker in markers):
        return []

    extracted: list[str] = []

    analysis_match = re.search(
        r'"analysis"\s*:\s*"([\s\S]*?)"(?=,\s*"steps"|,\s*"title"|$)',
        normalized,
    )
    if analysis_match:
        analysis = cleanup_step_text(analysis_match.group(1))
        if analysis:
            extracted.append(f"题目分析\n{analysis}")

    title_content_pattern = re.compile(
        r'"title"\s*:\s*"([\s\S]*?)"\s*,\s*"content"\s*:\s*"([\s\S]*?)"(?=\s*,\s*\{|\s*\]|$)'
    )
    for title, content in title_content_pattern.findall(normalized):
        title_text = cleanup_step_text(title)
        content_text = cleanup_step_text(content)
        merged = "\n".join(part for part in (title_text, content_text) if part)
        if merged:
            extracted.append(merged)

    if extracted:
        return extracted

    fallback = cleanup_step_text(normalized)
    return [fallback] if fallback else []


def normalize_steps(raw_steps: str) -> list[dict]:
    parsed = json.loads(raw_steps)
    normalized_steps: list[dict] = []

    for index, step in enumerate(parsed, start=1):
        step_number = int(step.get("stepNumber", index))
        timestamp = int(step.get("videoTimestamp", step_number * 5000))
        raw_text = str(step.get("stepText", ""))

        extracted = extract_structured_steps(raw_text)
        if extracted:
            for item in extracted:
                normalized_steps.append(
                    {
                        "stepNumber": len(normalized_steps) + 1,
                        "stepText": item,
                        "videoTimestamp": timestamp,
                    }
                )
            continue

        cleaned = cleanup_step_text(raw_text)
        if cleaned:
            normalized_steps.append(
                {
                    "stepNumber": len(normalized_steps) + 1,
                    "stepText": cleaned,
                    "videoTimestamp": timestamp,
                }
            )

    if not normalized_steps:
        normalized_steps.append(
            {
                "stepNumber": 1,
                "stepText": "暂无可展示的解题步骤",
                "videoTimestamp": 0,
            }
        )

    return normalized_steps


def normalize_title(title: str, steps: list[dict]) -> str:
    cleaned = cleanup_step_text(title or "")
    if cleaned and not any(token in cleaned for token in ('"analysis"', '"steps"', '"title"', '"content"')):
        return cleaned[:80]

    if steps:
        first_line = steps[0]["stepText"].split("\n", 1)[0].strip()
        if first_line:
            return first_line[:80]

    return "题目解析"


def main() -> None:
    conn = sqlite3.connect(DB_PATH)
    rows = conn.execute("select id, problem_title, solution_steps from question_bank").fetchall()

    updated = 0
    for row_id, title, solution_steps in rows:
        if not solution_steps:
            continue

        try:
            normalized_steps = normalize_steps(solution_steps)
            normalized_title = normalize_title(title or "", normalized_steps)
            normalized_steps_json = json.dumps(normalized_steps, ensure_ascii=False)
        except Exception as exc:
            print(f"skip id={row_id}: {exc}")
            continue

        if normalized_steps_json != solution_steps or normalized_title != (title or ""):
            conn.execute(
                "update question_bank set solution_steps = ?, problem_title = ? where id = ?",
                (normalized_steps_json, normalized_title, row_id),
            )
            updated += 1
            print(f"repaired id={row_id}")

    conn.commit()
    conn.close()
    print(f"done. updated={updated}")


if __name__ == "__main__":
    main()
