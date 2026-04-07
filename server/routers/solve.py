"""
Solve API routes.
"""

import asyncio
import json
import os
import re
import uuid
from typing import Dict, List, Optional, Tuple

import numpy as np
from fastapi import APIRouter, BackgroundTasks, Depends, File, HTTPException, Request, UploadFile
from sqlalchemy.orm import Session

from config import EXTERNAL_URL, IMAGE_OUTPUT_DIR, normalize_base_url
from database import SessionLocal, get_db
from models import db_models
from models.schemas import SolutionResponse, SolutionStep, VideoStatusResponse, InteractiveStatusResponse
from routers.auth import get_current_user
from services.dify_service import dify_service
from services.manim_service import manim_service
from services.ocr_service import extract_text_from_image
from services.vector_service import vector_service

router = APIRouter(prefix="/api", tags=["solve"])

video_tasks: Dict[str, dict] = {}
interactive_tasks: Dict[str, dict] = {}
MATCH_THRESHOLD = 0.78


def _public_base_url(request: Optional[Request] = None) -> str:
    if request is not None:
        return normalize_base_url(str(request.base_url))
    return normalize_base_url(EXTERNAL_URL)


def _static_url(path: str, request: Optional[Request] = None, base_url: Optional[str] = None) -> str:
    current_base = normalize_base_url(base_url) if base_url else _public_base_url(request)
    normalized_path = path if path.startswith("/") else f"/{path}"
    return f"{current_base}{normalized_path}"


def _prepare_text_for_match(text: str) -> str:
    if not text:
        return ""

    lines: List[str] = []
    for raw_line in text.splitlines():
        line = raw_line.strip()
        if not line:
            continue
        if re.fullmatch(r"[A-Za-z0-9\.\(\)\[\]\{\}:]+", line) and len(line) <= 2:
            continue
        line = re.sub(r"\s+", "", line)
        line = re.sub(r"[。；;:]+$", "", line)
        lines.append(line)

    if not lines:
        return re.sub(r"\s+", "", text)

    return "".join(lines[:2])[:300]


def _char_ngram_jaccard(left: str, right: str, n: int = 2) -> float:
    left_text = re.sub(r"\s+", "", left or "")
    right_text = re.sub(r"\s+", "", right or "")
    if len(left_text) < n or len(right_text) < n:
        return 0.0

    left_ngrams = {left_text[i : i + n] for i in range(len(left_text) - n + 1)}
    right_ngrams = {right_text[i : i + n] for i in range(len(right_text) - n + 1)}
    if not left_ngrams or not right_ngrams:
        return 0.0
    return len(left_ngrams & right_ngrams) / len(left_ngrams | right_ngrams)


def _number_overlap_score(left: str, right: str) -> float:
    left_numbers = set(re.findall(r"\d+(?:\.\d+)?", left or ""))
    right_numbers = set(re.findall(r"\d+(?:\.\d+)?", right or ""))
    if not left_numbers or not right_numbers:
        return 0.0
    return len(left_numbers & right_numbers) / max(len(left_numbers), len(right_numbers))


def _cache_match_score(query_text: str, candidate_text: str, semantic_score: float) -> Tuple[float, float, float]:
    lexical_score = _char_ngram_jaccard(query_text, candidate_text)
    number_score = _number_overlap_score(query_text, candidate_text)
    combined_score = semantic_score * 0.65 + lexical_score * 0.25 + number_score * 0.10
    return combined_score, lexical_score, number_score


@router.post("/solve", response_model=SolutionResponse)
async def solve_problem(
    request: Request,
    image: UploadFile = File(...),
    background_tasks: BackgroundTasks = None,
    db: Session = Depends(get_db),
    current_user: db_models.User = Depends(get_current_user),
):
    public_base_url = _public_base_url(request)
    print(f"[DEBUG] Public base URL: {public_base_url}")

    if not image.content_type or not image.content_type.startswith("image/"):
        raise HTTPException(status_code=400, detail="Uploaded file must be an image.")

    try:
        image_data = await image.read()

        image_filename = f"{uuid.uuid4()}.jpg"
        image_path = os.path.join(IMAGE_OUTPUT_DIR, image_filename)
        with open(image_path, "wb") as file_obj:
            file_obj.write(image_data)

        print("Running OCR on uploaded image...")
        ocr_text = extract_text_from_image(image_path)
        print(f"OCR result preview: {ocr_text[:80]}...")

        search_text = _prepare_text_for_match(ocr_text)
        print(f"[MATCH] search_text={search_text[:120]}")

        target_vec = None
        if search_text:
            try:
                target_vec = vector_service.get_embedding(search_text)
                if vector_service.available:
                    db_questions = (
                        db.query(db_models.QuestionBank)
                        .filter(db_models.QuestionBank.problem_vector != None)
                        .all()
                    )
                    print(
                        f"[MATCH] vector_enabled={vector_service.available} "
                        f"target_dim={target_vec.shape[0]} "
                        f"question_count={len(db_questions)}"
                    )

                    best_match = None
                    best_score = 0.0
                    best_semantic_score = 0.0
                    best_lexical_score = 0.0
                    best_number_score = 0.0
                    vectors_updated = False

                    for question in db_questions:
                        try:
                            question_vec = np.array(json.loads(question.problem_vector))

                            if question_vec.shape[0] != target_vec.shape[0]:
                                if not question.problem_text:
                                    print(f"[MATCH] skip question {question.id}: missing problem_text")
                                    continue

                                rebuilt_vec = vector_service.get_embedding(
                                    _prepare_text_for_match(question.problem_text)
                                )
                                question.problem_vector = json.dumps(rebuilt_vec.tolist())
                                question_vec = rebuilt_vec
                                vectors_updated = True
                                print(f"[MATCH] rebuilt vector for question {question.id}: dim={question_vec.shape[0]}")

                            semantic_score = vector_service.calculate_similarity(target_vec, question_vec)
                            candidate_text = _prepare_text_for_match(question.problem_text or "")
                            score, lexical_score, number_score = _cache_match_score(
                                search_text,
                                candidate_text,
                                semantic_score,
                            )
                            if score > best_score:
                                best_score = score
                                best_match = question
                                best_semantic_score = semantic_score
                                best_lexical_score = lexical_score
                                best_number_score = number_score
                        except Exception as exc:
                            print(f"[MATCH] failed to inspect question {question.id}: {exc}")

                    if vectors_updated:
                        db.commit()

                    print(
                        f"[MATCH] best_score={best_score:.4f} "
                        f"(semantic={best_semantic_score:.4f}, "
                        f"lexical={best_lexical_score:.4f}, "
                        f"number={best_number_score:.4f})"
                    )

                    if best_score > MATCH_THRESHOLD and best_match:
                        print(
                            f"[MATCH] hit id={best_match.id} "
                            f"title={best_match.problem_title or 'Untitled problem'} "
                            f"score={best_score:.4f} "
                            f"(semantic={best_semantic_score:.4f}, "
                            f"lexical={best_lexical_score:.4f}, "
                            f"number={best_number_score:.4f})"
                        )

                        new_history = db_models.UserHistory(
                            user_id=current_user.id,
                            question_id=best_match.id,
                        )
                        db.add(new_history)
                        db.commit()

                        steps_data = json.loads(best_match.solution_steps)
                        steps = [SolutionStep(**step) for step in steps_data]
                        status = "ready" if best_match.video_url else "rendering"
                        cached_interactive_json = getattr(best_match, "interactive_json", None)

                        if cached_interactive_json:
                            return SolutionResponse(
                                problemTitle=best_match.problem_title or "Cached solution",
                                solutionSteps=steps,
                                solutionVideoUrl=best_match.video_url,
                                videoTaskId="done_from_cache",
                                videoStatus=status,
                                interactiveJson=cached_interactive_json,
                                interactiveStatus="ready",
                            )

                        # 缓存命中但交互 JSON 还没落库：后台补生成，避免 3D 入口无数据
                        interactive_task_id = str(uuid.uuid4())[:8]
                        interactive_tasks[interactive_task_id] = {
                            "status": "rendering",
                            "progress": 0,
                            "interactive_json": None,
                            "message": "Waiting for Dify JSON_GENERATOR...",
                        }

                        steps_queue: asyncio.Queue = asyncio.Queue()
                        manim_code_queue: asyncio.Queue = asyncio.Queue()
                        interactive_json_queue: asyncio.Queue = asyncio.Queue()

                        dify_stream_task = asyncio.create_task(
                            dify_service.solve_problem_stream(
                                image_data,
                                steps_queue,
                                manim_code_queue,
                                interactive_json_queue,
                            )
                        )

                        # 避免 dify_stream_task 异常无人消费导致的 warning
                        def _consume_task_result(t: asyncio.Task):
                            try:
                                t.result()
                            except Exception as exc:
                                print(f"[DifyStream] cache-interactive task finished with error: {exc}")

                        dify_stream_task.add_done_callback(_consume_task_result)

                        if background_tasks:
                            background_tasks.add_task(
                                _render_interactive_background_wait_json,
                                interactive_task_id,
                                interactive_json_queue,
                                best_match.id,
                            )
                        else:
                            asyncio.create_task(
                                _render_interactive_background_wait_json(
                                    interactive_task_id,
                                    interactive_json_queue,
                                    best_match.id,
                                )
                            )

                        return SolutionResponse(
                            problemTitle=best_match.problem_title or "Cached solution",
                            solutionSteps=steps,
                            solutionVideoUrl=best_match.video_url,
                            videoTaskId="done_from_cache",
                            videoStatus=status,
                            interactiveTaskId=interactive_task_id,
                            interactiveStatus="rendering",
                        )

                    print("[MATCH] no cache hit, continue to Dify workflow")
                else:
                    print("[MATCH] vector model unavailable, skip cache retrieval")
            except Exception as exc:
                print(f"[MATCH] cache matching failed: {exc}")

        # 生成统一的任务 ID
        task_id = str(uuid.uuid4())[:8]
        
        # 初始化全局状态字典
        video_tasks[task_id] = {
            "status": "rendering", 
            "steps": [], 
            "problemTitle": "AI 正在思考...",
            "progress": 0,
            "video_url": None,
            "manim_code": None,
            "message": "Waiting for Dify QUESTION_SOLVER...",
            "question_id": None,  # 后面再设置
            "public_base_url": public_base_url,
        }
        interactive_tasks[task_id] = {
            "status": "rendering", 
            "interactive_json": None,
            "progress": 0,
            "message": "Waiting for Dify JSON_GENERATOR...",
        }
        
        # 异步启动 Dify 流，但不 await 它
        steps_queue = asyncio.Queue()
        manim_code_queue = asyncio.Queue()
        interactive_json_queue = asyncio.Queue()

        # 启动后台监听任务
        dify_stream_task = asyncio.create_task(
            dify_service.solve_problem_stream(
                image_data,
                steps_queue,
                manim_code_queue,
                interactive_json_queue,
            )
        )

        # 避免 dify_stream_task 异常无人消费导致的 warning
        def _consume_task_result(t: asyncio.Task):
            try:
                t.result()
            except Exception as exc:
                print(f"[DifyStream] task finished with error: {exc}")

        dify_stream_task.add_done_callback(_consume_task_result)
        
        # 启动后台消费者，负责把 Queue 里的东西塞进视频和交互任务状态中
        async def update_task_status_from_queues(task_id, steps_queue, manim_code_queue, interactive_json_queue):
            try:
                # 1. 独立任务：监听状态和解题步骤
                async def listen_for_steps():
                    question_id = None
                    final_dify_result = None
                    
                    while True:
                        try:
                            msg = await asyncio.wait_for(steps_queue.get(), timeout=2.0)
                            if msg is None: 
                                # 检查步骤列表是否为空，如果为空则设为错误状态
                                if len(video_tasks[task_id]["steps"]) == 0:
                                    print(f"[Stream] 未收到任何解题步骤，设置状态为 error")
                                    video_tasks[task_id]["status"] = "error"
                                break
                                
                            # 🛑 增加兼容性：如果传进来的是 DifyResult 对象，主动帮它包一层字典
                            if hasattr(msg, "steps") and not isinstance(msg, dict):
                                msg = {"steps": msg}
                                
                            if isinstance(msg, dict):
                                # 处理状态更新（前端会显示在 Loading 界面）
                                if "status" in msg:
                                    # 只有在还没真正出步骤之前，才用状态覆盖 problemTitle
                                    if len(video_tasks[task_id]["steps"]) == 0:
                                        video_tasks[task_id]["problemTitle"] = msg["status"]
                                        print(f"[Stream] 状态更新 -> {msg['status']}")

                                # 处理真正生成的步骤
                                if "steps" in msg:
                                    final_dify_result = msg["steps"]
                                    current_steps = _convert_steps(final_dify_result.steps)
                                    video_tasks[task_id]["steps"] = current_steps
                                    print(f"[Stream] 已写入解题步骤到 video_tasks, step_count={len(current_steps)}")
                                    
                                    # 替换为真实的题目标题
                                    real_title = _extract_title(final_dify_result.analysis)
                                    video_tasks[task_id]["problemTitle"] = real_title
                                    print(f"[Stream] 解题步骤生成完成，标题已生成: {real_title}")
                                    
                                    # 获取原始题目文本和解析后的答案文本
                                    raw_question = search_text or final_dify_result.analysis
                                    # 将步骤列表合并成一个长文本作为助教的参考答案
                                    full_answer_text = "\n".join([f"步骤{s.stepNumber}: {s.stepText}" for s in current_steps])
                                    
                                    # 【核心修改点】：实时更新 AI 助教的上下文
                                    from services.ai_tutor_service import ai_tutor_service
                                    ai_tutor_service.set_context(raw_question, full_answer_text)
                                    print(f"[AI助教] 已同步新题目的上下文")
                                    
                                    # 核心：拿到步骤瞬间立刻落库，不要等视频！
                                    if question_id is None:
                                        steps_json = json.dumps([{"stepNumber": s.stepNumber, "stepText": s.stepText, "videoTimestamp": s.videoTimestamp} for s in current_steps], ensure_ascii=False)
                                        vec_json = json.dumps(target_vec.tolist()) if target_vec is not None and vector_service.available else None
                                        
                                        db_session = SessionLocal()
                                        try:
                                            new_question = db_models.QuestionBank(
                                                problem_text=search_text or final_dify_result.analysis,
                                                problem_title=real_title,
                                                solution_steps=steps_json,
                                                video_url="",
                                                image_url=_static_url(f"/static/images/{image_filename}", base_url=public_base_url),
                                                problem_vector=vec_json,
                                            )
                                            db_session.add(new_question)
                                            db_session.commit()
                                            db_session.refresh(new_question)
                                            question_id = new_question.id
                                            video_tasks[task_id]["question_id"] = question_id
                                            
                                            new_history = db_models.UserHistory(user_id=current_user.id, question_id=question_id)
                                            db_session.add(new_history)
                                            db_session.commit()
                                            print(f"[DB] 步骤保存成功，question_id={question_id}")
                                        except Exception as exc:
                                            db_session.rollback()
                                            print(f"[DB Error] {exc}")
                                        finally:
                                            db_session.close()

                        except asyncio.TimeoutError:
                            if video_tasks[task_id]["status"] != "rendering":
                                break
                                 
                    return question_id

                steps_task = asyncio.create_task(listen_for_steps())

                # 2. 独立任务：监听 3D 交互 JSON (一拿到立马解锁，不跟视频掺和)
                async def listen_for_json():
                    try:
                        interactive_json = await interactive_json_queue.get()
                        if interactive_json:
                            print(f"[Stream] 成功获取 3D JSON，立即解锁前端交互按钮！")
                            interactive_tasks[task_id].update({
                                "status": "ready",
                                "progress": 100,
                                "interactive_json": interactive_json,
                                "message": "3D 交互已就绪",
                            })
                            # 等待步骤落库后，把 3D 数据也更新到对应的题目上
                            question_id = await steps_task
                            if question_id:
                                db_session = SessionLocal()
                                try:
                                    question = db_session.query(db_models.QuestionBank).filter_by(id=question_id).first()
                                    if question:
                                        question.interactive_json = interactive_json
                                        db_session.commit()
                                finally:
                                    db_session.close()
                        else:
                            # 拿到了 None (提取失败)，安全标记为 error，不报错
                            interactive_tasks[task_id].update({"status": "error"})
                    except Exception as e:
                        print(f"[Stream Isolation] 3D JSON 监听任务出现异常，已安全拦截防止波及视频: {e}")
                        interactive_tasks[task_id].update({"status": "error"})

                # 3. 独立任务：监听视频代码并渲染
                async def listen_for_manim():
                    try:
                        manim_code = await manim_code_queue.get()
                        question_id = await steps_task
                        if manim_code and question_id:
                            video_tasks[task_id]["message"] = "正在渲染视频..."
                            try:
                                video_url = await manim_service.render_video(manim_code, public_base_url)
                                if not video_url:
                                    video_url = manim_service.get_mock_video_url(public_base_url)
                                
                                video_tasks[task_id].update({"status": "ready", "video_url": video_url})
                                
                                db_session = SessionLocal()
                                try:
                                    question = db_session.query(db_models.QuestionBank).filter_by(id=question_id).first()
                                    if question:
                                        question.video_url = video_url
                                        db_session.commit()
                                finally:
                                    db_session.close()
                            except Exception as exc:
                                print(f"[Stream Isolation] 视频渲染阶段异常: {exc}")
                                video_tasks[task_id].update({"status": "error", "video_url": manim_service.get_mock_video_url(public_base_url)})
                        else:
                            video_tasks[task_id].update({"status": "ready", "video_url": manim_service.get_mock_video_url(public_base_url)})
                    except Exception as e:
                        print(f"[Stream Isolation] 视频代码监听任务出现异常，已安全拦截: {e}")
                        video_tasks[task_id].update({"status": "error", "video_url": manim_service.get_mock_video_url(public_base_url)})

                # 齐头并进，谁先好谁就通知前端
                await asyncio.gather(steps_task, listen_for_json(), listen_for_manim())

            except Exception as exc:
                print(f"[Background] 处理失败: {exc}")
                import traceback
                traceback.print_exc()
                video_tasks[task_id].update({"status": "error"})
                interactive_tasks[task_id].update({"status": "error"})
        
        # 启动后台消费者任务
        asyncio.create_task(update_task_status_from_queues(task_id, steps_queue, manim_code_queue, interactive_json_queue))
        
        # 5. 立即返回！
        print(f"[INFO] Returning immediately with task_id={task_id}")
        return SolutionResponse(
            problemTitle="AI 正在思考...",
            solutionSteps=[],  # 初始为空
            solutionVideoUrl=None,
            videoTaskId=task_id,
            videoStatus="rendering",
            interactiveTaskId=task_id,
            interactiveStatus="rendering"
        )
    except Exception as exc:
        print(f"Solve route failed: {exc}")
        return _get_mock_response(public_base_url)


async def _render_video_background(
    task_id: str,
    manim_code: str,
    question_id: int = None,
    public_base_url: Optional[str] = None,
):
    try:
        print(f"[BACKGROUND] Start rendering task {task_id}")
        video_tasks[task_id]["progress"] = 10

        video_url = await manim_service.render_video(manim_code, public_base_url)
        if not video_url:
            video_url = manim_service.get_mock_video_url(public_base_url)
            message = "Video render failed, using fallback video."
        else:
            message = "Video rendered successfully."

        video_tasks[task_id].update(
            {
                "status": "ready",
                "progress": 100,
                "video_url": video_url,
                "message": message,
            }
        )

        if question_id is not None:
            db_session = SessionLocal()
            try:
                question = (
                    db_session.query(db_models.QuestionBank)
                    .filter(db_models.QuestionBank.id == question_id)
                    .first()
                )
                if question:
                    question.video_url = video_url
                    db_session.commit()
                    print(f"[BACKGROUND] Updated question {question_id} with video URL.")
            finally:
                db_session.close()
    except Exception as exc:
        print(f"[BACKGROUND] Render task {task_id} failed: {exc}")
        fallback_url = manim_service.get_mock_video_url(public_base_url)
        video_tasks[task_id].update(
            {
                "status": "error",
                "progress": 100,
                "video_url": fallback_url,
                "message": f"Render failed: {exc}",
            }
        )


async def _render_video_background_wait_code(
    task_id: str,
    manim_code_queue: "asyncio.Queue[Optional[str]]",
    question_id: int = None,
    public_base_url: Optional[str] = None,
):
    """
    Wait for manim_code from dify streaming, then render video.
    This keeps solve_problem from blocking on the full Dify workflow.
    """
    try:
        print(f"[BACKGROUND] Wait manim_code for task {task_id}")
        video_tasks[task_id]["progress"] = 0
        video_tasks[task_id]["message"] = "Waiting for Dify manim code..."

        manim_code = await manim_code_queue.get()
        if manim_code:
            video_tasks[task_id]["message"] = "Rendering video..."
            video_url = await manim_service.render_video(manim_code, public_base_url)
        else:
            video_url = None

        if not video_url:
            video_url = manim_service.get_mock_video_url(public_base_url)
            message = "Video render failed, using fallback video."
        else:
            message = "Video rendered successfully."

        video_tasks[task_id].update(
            {
                "status": "ready",
                "progress": 100,
                "video_url": video_url,
                "message": message,
            }
        )

        if question_id is not None:
            db_session = SessionLocal()
            try:
                question = (
                    db_session.query(db_models.QuestionBank)
                    .filter(db_models.QuestionBank.id == question_id)
                    .first()
                )
                if question:
                    question.video_url = video_url
                    db_session.commit()
                    print(f"[BACKGROUND] Updated question {question_id} with video URL.")
            finally:
                db_session.close()
    except Exception as exc:
        print(f"[BACKGROUND] Render task {task_id} failed: {exc}")
        fallback_url = manim_service.get_mock_video_url(public_base_url)
        video_tasks[task_id].update(
            {
                "status": "error",
                "progress": 100,
                "video_url": fallback_url,
                "message": f"Render failed: {exc}",
            }
        )


async def _render_interactive_background_wait_json(
    task_id: str,
    interactive_json_queue: "asyncio.Queue[Optional[str]]",
    question_id: int | None = None,
):
    """
    Wait for JSON_GENERATOR output, then mark interactive task ready.
    Front-end renders using the raw JSON string.
    """
    try:
        print(f"[BACKGROUND] Wait interactive json for task {task_id}")
        interactive_tasks[task_id]["progress"] = 0
        interactive_tasks[task_id]["message"] = "Waiting for Dify JSON_GENERATOR..."

        interactive_json = await interactive_json_queue.get()
        if interactive_json:
            interactive_tasks[task_id].update(
                {
                    "status": "ready",
                    "progress": 100,
                    "interactive_json": interactive_json,
                    "message": "Interactive JSON ready.",
                }
            )

            # Persist interactive JSON into cache for future history reuse.
            if question_id is not None:
                db_session = SessionLocal()
                try:
                    question = (
                        db_session.query(db_models.QuestionBank)
                        .filter(db_models.QuestionBank.id == question_id)
                        .first()
                    )
                    if question:
                        question.interactive_json = interactive_json
                        db_session.commit()
                        json_len = len(interactive_json) if interactive_json is not None else 0
                        prefix = (interactive_json[:80].replace("\n", "\\n") if interactive_json else "")
                        print(
                            f"[BACKGROUND] Updated question {question_id} with interactive JSON. "
                            f"json_len={json_len} prefix={prefix}"
                        )
                    else:
                        print(f"[BACKGROUND] question not found for interactive_json update. question_id={question_id}")
                except Exception as exc:
                    print(f"[BACKGROUND] Failed to persist interactive_json. question_id={question_id}, err={exc}")
                finally:
                    db_session.close()
        else:
            interactive_tasks[task_id].update(
                {
                    "status": "error",
                    "progress": 100,
                    "interactive_json": None,
                    "message": "Interactive JSON not available.",
                }
            )
    except Exception as exc:
        print(f"[BACKGROUND] Interactive task {task_id} failed: {exc}")
        interactive_tasks[task_id].update(
            {
                "status": "error",
                "progress": 100,
                "interactive_json": None,
                "message": f"Interactive generation failed: {exc}",
            }
        )


# 导入缓存相关库
import time
from functools import lru_cache
from fastapi import Request

# 缓存装饰器：按0.5秒粒度缓存相同task_id的请求
@lru_cache(maxsize=1000)
def _get_cached_video_status(task_id: str, cache_ts: float):
    """获取缓存的视频状态"""
    if task_id not in video_tasks:
        return None

    task = video_tasks[task_id]
    i_task = interactive_tasks.get(task_id, {})
    
    return {
        "task": task,
        "i_task": i_task
    }

@router.get("/video/status/{task_id}", response_model=SolutionResponse)
async def get_video_status(task_id: str, request: Request):
    # 按0.5秒粒度缓存
    cache_ts = round(time.time() / 0.5) * 0.5
    cached_data = _get_cached_video_status(task_id, cache_ts)
    
    if cached_data is None:
        raise HTTPException(status_code=404, detail="任务不存在")

    task = cached_data["task"]
    i_task = cached_data["i_task"]
    
    # 关键：这里返回全量模型，Steps 只要后台更新了，这里就能查到
    return SolutionResponse(
        problemTitle=task.get("problemTitle", "AI 正在思考..."),
        solutionSteps=task.get("steps", []),
        solutionVideoUrl=task.get("video_url"),
        videoTaskId=task_id,
        videoStatus=task["status"],
        interactiveTaskId=task_id,
        interactiveStatus=i_task.get("status", "rendering"),
        interactiveJson=i_task.get("interactive_json")
    )





# 缓存装饰器：按0.5秒粒度缓存相同task_id的交互状态请求
@lru_cache(maxsize=1000)
def _get_cached_interactive_status(task_id: str, cache_ts: float):
    """获取缓存的交互状态"""
    if task_id not in interactive_tasks:
        return None
    return interactive_tasks[task_id]

@router.get("/interactive/status/{task_id}", response_model=InteractiveStatusResponse)
async def get_interactive_status(task_id: str, request: Request):
    # 按0.5秒粒度缓存
    cache_ts = round(time.time() / 0.5) * 0.5
    task = _get_cached_interactive_status(task_id, cache_ts)
    
    if task is None:
        raise HTTPException(status_code=404, detail="Interactive task not found")

    return InteractiveStatusResponse(
        taskId=task_id,
        status=task["status"],
        interactiveJson=task.get("interactive_json"),
        progress=task.get("progress", 0),
        message=task.get("message", ""),
    )


def _convert_steps(dify_steps) -> List[SolutionStep]:
    steps: List[SolutionStep] = []
    try:
        for index, step in enumerate(dify_steps, start=1):
            raw_title = getattr(step, "title", "")
            raw_content = getattr(step, "content", "")
            title = _normalize_step_fragment(raw_title)
            content = _normalize_step_fragment(raw_content)
            display_title = _extract_step_title(title, content)
            display_content = _remove_leading_title(content, display_title)
            step_text = "\n".join(part for part in [display_title, display_content] if part).strip()
            steps.append(
                SolutionStep(
                    stepNumber=index,
                    stepText=step_text,
                    videoTimestamp=index * 5000,
                )
            )
    except Exception as exc:
        print(f"[ERROR] Failed to convert steps: {exc}")
        return []

    return steps


def _normalize_step_fragment(text: str) -> str:
    cleaned = _clean_latex(text or "")
    cleaned = cleaned.replace("\\n", "\n").replace('\\"', '"')
    cleaned = re.sub(r'"\s*(analysis|steps|title|content|final_answer)\s*"\s*:\s*', "", cleaned)
    cleaned = re.sub(r"(?m)^\s*[\{\}\[\],]+\s*$", "", cleaned)
    cleaned = re.sub(r"\n{3,}", "\n\n", cleaned)
    return cleaned.strip().strip('"').strip()


def _extract_step_title(title: str, content: str) -> str:
    candidate_lines: List[str] = []
    for source in (title, content):
        if not source:
            continue
        for raw_line in source.splitlines():
            line = raw_line.strip().strip('"').strip(",")
            if not line:
                continue
            if re.fullmatch(r"[\{\}\[\],:]+", line):
                continue
            if any(token in line for token in ('"analysis"', '"steps"', '"title"', '"content"')):
                continue
            line = re.sub(r"^(解题步骤|步骤)\s*\d+\s*", "", line)
            candidate_lines.append(line)

    if not candidate_lines:
        return ""

    first_line = candidate_lines[0]
    if len(first_line) > 28:
        return first_line[:28].rstrip("，。；：,: ") + "..."
    return first_line


def _remove_leading_title(content: str, title: str) -> str:
    if not content:
        return ""
    lines = [line.strip() for line in content.splitlines()]
    non_empty_lines = [line for line in lines if line]
    if title and non_empty_lines and non_empty_lines[0] == title:
        non_empty_lines = non_empty_lines[1:]
    return "\n".join(non_empty_lines).strip()


def _clean_latex(text: str) -> str:
    if not text:
        return ""

    text = re.sub(r"\$\$(.*?)\$\$", r"\1", text, flags=re.DOTALL)
    text = re.sub(r"\$(.*?)\$", r"\1", text)

    while re.search(r"\\frac\{([^{}]+)\}\{([^{}]+)\}", text):
        text = re.sub(r"\\frac\{([^{}]+)\}\{([^{}]+)\}", r"(\1)/(\2)", text)

    for env in ("vmatrix", "bmatrix", "pmatrix", "matrix"):
        text = text.replace(f"\\begin{{{env}}}", f" {env} ")
        text = text.replace(f"\\end{{{env}}}", f" {env} ")

    replacements = {
        "\\cdot": " * ",
        "\\times": " * ",
        "\\div": " / ",
        "\\pm": " +- ",
        "\\sqrt": "sqrt",
        "\\leq": "<=",
        "\\geq": ">=",
        "\\neq": "!=",
        "\\pi": "pi",
        "\\alpha": "alpha",
        "\\beta": "beta",
        "\\theta": "theta",
        "\\Delta": "Delta",
        "\\infty": "infty",
        "\\perp": "⊥",
        "\\parallel": "∥",
        "\\angle": "∠",
        "\\quad": " ",
        "\\,": " ",
        "\\;": " ",
        "\\:": " ",
        "\\!": "",
        "\\left": "",
        "\\right": "",
    }
    for source, target in replacements.items():
        text = text.replace(source, target)

    text = text.replace("\\\\", "\n")
    text = re.sub(r"\\text\{([^}]*)\}", r"\1", text)
    text = re.sub(r"\\operatorname\{([^}]*)\}", r"\1", text)
    text = re.sub(r"\\[a-zA-Z]+\{([^}]*)\}", r"\1", text)
    text = re.sub(r"\\([a-zA-Z]+)", r"\1", text)
    text = text.replace("{", "").replace("}", "")
    text = re.sub(r"[ \t]+", " ", text)
    text = re.sub(r"\n{3,}", "\n\n", text)
    text = text.replace(" \n", "\n").replace("\n ", "\n")
    return text.strip()


def _extract_title(analysis: str) -> str:
    clean_text = _clean_latex(analysis) if analysis else ""
    if len(clean_text) > 30:
        return clean_text[:30] + "..."
    return clean_text or "Untitled problem"


def _get_mock_response(base_url: Optional[str] = None) -> SolutionResponse:
    mock_video_url = _static_url("/static/videos/error.mp4", base_url=base_url)
    return SolutionResponse(
        problemTitle="Fallback solution",
        solutionSteps=[
            SolutionStep(
                stepNumber=1,
                stepText="We could not parse the full answer, so the app returned a fallback result.",
                videoTimestamp=1000,
            ),
            SolutionStep(
                stepNumber=2,
                stepText="Please retry with a clearer image or inspect the upstream workflow output.",
                videoTimestamp=5000,
            ),
            SolutionStep(
                stepNumber=3,
                stepText="If the issue keeps happening, check the Dify ANSWER payload and LaTeX cleanup logic.",
                videoTimestamp=10000,
            ),
        ],
        solutionVideoUrl=mock_video_url,
        videoStatus="ready",
    )
