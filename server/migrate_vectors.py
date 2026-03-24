import json

from database import SessionLocal
from models import db_models
from services.vector_service import vector_service


def migrate_old_data():
    if not vector_service.available:
        print("向量模型未启用，无法迁移旧题库向量。请先运行 download_model.py 下载模型。")
        return

    db = SessionLocal()
    try:
        old_questions = (
            db.query(db_models.QuestionBank)
            .filter(db_models.QuestionBank.problem_vector == None)
            .all()
        )

        if not old_questions:
            print("没有需要迁移向量的旧题目。")
            return

        print(f"开始为 {len(old_questions)} 道旧题生成向量...")
        count = 0

        for question in old_questions:
            if not question.problem_text:
                continue
            try:
                vec = vector_service.get_embedding(question.problem_text)
                question.problem_vector = json.dumps(vec.tolist())
                count += 1
            except Exception as exc:
                print(f"ID {question.id} 向量生成失败: {exc}")

        db.commit()
        print(f"迁移完成，成功生成 {count} 条题目向量。")
    finally:
        db.close()


if __name__ == "__main__":
    migrate_old_data()
