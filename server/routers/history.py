import json
from typing import List
from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session
from sqlalchemy import desc

from database import get_db
from models import db_models, schemas
from routers.auth import get_current_user

router = APIRouter(prefix="/api/history", tags=["history"])

@router.get("/", response_model=List[schemas.HistoryResponse])
def get_user_history(db: Session = Depends(get_db), current_user: db_models.User = Depends(get_current_user)):
    """获取当前用户的历史拍题记录列表"""
    # 查询当前用户的所有历史记录，按时间倒序排列
    histories = db.query(db_models.UserHistory)\
        .filter(db_models.UserHistory.user_id == current_user.id)\
        .order_by(desc(db_models.UserHistory.created_at))\
        .all()
    
    result = []
    for h in histories:
        q = h.question
        if q:
            result.append(schemas.HistoryResponse(
                id=h.id,
                question_id=q.id,
                problem_text=q.problem_text or "",
                problem_title=q.problem_title or "未知题目",
                image_url=q.image_url,
                created_at=h.created_at.strftime("%Y-%m-%d %H:%M:%S")
            ))
    return result


@router.get("/{history_id}", response_model=schemas.HistoryDetailResponse)
def get_history_detail(history_id: int, db: Session = Depends(get_db), current_user: db_models.User = Depends(get_current_user)):
    """获取单条历史记录的详细解题步骤和视频"""
    history = db.query(db_models.UserHistory)\
        .filter(db_models.UserHistory.id == history_id, db_models.UserHistory.user_id == current_user.id)\
        .first()
        
    if not history or not history.question:
        raise HTTPException(status_code=404, detail="未找到该历史记录")
        
    q = history.question

    interactive_json = getattr(q, "interactive_json", None)
    if interactive_json:
        prefix = interactive_json[:80].replace("\n", "\\n")
        print(f"[HISTORY] history_id={history_id} interactiveJson_len={len(interactive_json)} prefix={prefix}")
    else:
        print(f"[HISTORY] history_id={history_id} interactiveJson is empty")
    
    # 解析存储在数据库中的 JSON 字符串回到列表对象
    steps = []
    if q.solution_steps:
        try:
            steps_data = json.loads(q.solution_steps)
            steps = [schemas.SolutionStep(**step) for step in steps_data]
        except json.JSONDecodeError:
            pass

    return schemas.HistoryDetailResponse(
        id=history.id,
        problem_text=q.problem_text or "",
        problem_title=q.problem_title or "未知题目",
        image_url=q.image_url,
        solutionSteps=steps,
        solutionVideoUrl=q.video_url or "",
        interactiveJson=interactive_json,
        created_at=history.created_at.strftime("%Y-%m-%d %H:%M:%S")
    )


@router.delete("/{history_id}")
def delete_history(
    history_id: int,
    db: Session = Depends(get_db),
    current_user: db_models.User = Depends(get_current_user),
):
    """
    删除某条历史记录（同时尽可能删除对应的题目缓存）。

    注意：
    - 列表来自 `UserHistory`
    - 缓存命中来自 `QuestionBank`
    - 为避免你下次还命中同一题缓存，这里在确认没有其它历史引用该 question 后，会一起删除 `QuestionBank`。
    """
    history = (
        db.query(db_models.UserHistory)
        .filter(
            db_models.UserHistory.id == history_id,
            db_models.UserHistory.user_id == current_user.id,
        )
        .first()
    )

    if not history:
        raise HTTPException(status_code=404, detail="未找到该历史记录")

    question_id = history.question_id
    question = history.question

    # 先删历史，避免外键冲突
    db.delete(history)
    db.flush()

    # 如果这个题目缓存没有被其它历史引用，也一并删除（可避免下次命中缓存）
    if question_id is not None:
        remaining = db.query(db_models.UserHistory).filter(db_models.UserHistory.question_id == question_id).count()
        if remaining == 0 and question is not None:
            db.delete(question)

    db.commit()
    return {"status": "ok", "deletedHistoryId": str(history_id)}
