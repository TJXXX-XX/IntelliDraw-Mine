import re

with open("server/routers/solve.py", "r", encoding="utf-8") as f:
    text = f.read()

old_logic = """        # 1. 存入题库（先不保存真实video_url）
        new_question = db_models.QuestionBank(
            problem_text=dify_result.analysis,
            problem_title=problem_title,
            solution_steps=steps_json,
            video_url="",
            image_url=f"{EXTERNAL_URL}/static/images/{image_filename}"
        )"""

new_logic = """        # 1. 存入题库（先不保存真实video_url）
        vec_json = None
        if target_vec is not None:
            vec_json = json.dumps(target_vec.tolist())
            
        new_question = db_models.QuestionBank(
            problem_text=dify_result.analysis,
            problem_title=problem_title,
            solution_steps=steps_json,
            video_url="",
            image_url=f"{EXTERNAL_URL}/static/images/{image_filename}",
            problem_vector=vec_json
        )"""

text = text.replace(old_logic, new_logic)

with open("server/routers/solve.py", "w", encoding="utf-8") as f:
    f.write(text)
