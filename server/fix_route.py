import re

with open('routers/solve.py', 'r', encoding='utf-8') as f:
    text = f.read()

pattern = r'                return SolutionResponse\(\s*steps=steps,\s*videoUrl=best_match\.video_url,\s*videoId=task_id,\s*videoStatus=status,\s*questionId=best_match\.id\s*\)'
replacement = """                return SolutionResponse(
                    problemTitle=best_match.problem_title or "题库命中题目",
                    solutionSteps=steps,
                    solutionVideoUrl=best_match.video_url,
                    videoTaskId=task_id,
                    videoStatus=status
                )"""

new_text = re.sub(pattern, replacement, text)

# Just verifying we replaced matched content successfully
if text != new_text:
    with open('routers/solve.py', 'w', encoding='utf-8') as f:
        f.write(new_text)
    print("Success")
else:
    print("Failed")
