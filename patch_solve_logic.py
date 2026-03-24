import re

with open("server/routers/solve.py", "r", encoding="utf-8") as f:
    text = f.read()

old_logic = """        # 调用 Dify 工作流
        try:
            manim_code, dify_result = await dify_service.solve_problem(image_data)"""

new_logic = """        # ========== 1. 提取文字并进行题库匹配 (OCR + 向量检索) ==========
        print("开始进行图片文字提取 (OCR)...")
        ocr_text = extract_text_from_image(image_path)
        print(f"OCR 提取结果: {ocr_text[:50]}...")
        
        target_vec = None
        if ocr_text:
            try:
                target_vec = vector_service.get_embedding(ocr_text)
                
                # 遍历题库寻找相似题目
                db_questions = db.query(db_models.QuestionBank).filter(db_models.QuestionBank.problem_vector != None).all()
                best_match = None
                best_score = 0.0
                
                for q in db_questions:
                    try:
                        q_vec = np.array(json.loads(q.problem_vector))
                        score = vector_service.calculate_similarity(target_vec, q_vec)
                        if score > best_score:
                            best_score = score
                            best_match = q
                    except Exception as e:
                        print(f"解析向量失败 ID={q.id}: {e}")
                        
                print(f"题库匹配最高分: {best_score:.4f}")
                
                 # 设定相似度阈值
                if best_score > 0.85 and best_match:
                    print(f"💥 题库命中! 相似度: {best_score:.4f}, 题目ID: {best_match.id}")
                    
                    # 1. 记录用户历史
                    new_history = db_models.UserHistory(
                        user_id=current_user.id,
                        question_id=best_match.id
                    )
                    db.add(new_history)
                    db.commit()
                    
                    # 2. 组装返回结果
                    steps_data = json.loads(best_match.solution_steps)
                    steps = [SolutionStep(**step) for step in steps_data]
                    
                    # 如果视频已经生成过了, 直接返回
                    status = "ready"
                    task_id = "done_from_cache"
                    if not best_match.video_url:
                        status = "rendering" # 由于某些历史原因可能没渲染完
                    
                    return SolutionResponse(
                        steps=steps,
                        videoUrl=best_match.video_url,
                        videoId=task_id,
                        videoStatus=status,
                        questionId=best_match.id
                    )
            except Exception as e:
                print(f"向量计算/检索时发生错误: {e}")
                
        # ========== 2. 如果题库未命中, 调用 Dify 工作流 ==========
        try:
            manim_code, dify_result = await dify_service.solve_problem(image_data)"""

text = text.replace(old_logic, new_logic)

with open("server/routers/solve.py", "w", encoding="utf-8") as f:
    f.write(text)
