import re

with open("server/routers/solve.py", "r", encoding="utf-8") as f:
    text = f.read()

# Add imports
if 'from services.ocr_service import extract_text_from_image' not in text:
    text = text.replace('from services.manim_service import manim_service', 'from services.manim_service import manim_service\nfrom services.ocr_service import extract_text_from_image\nfrom services.vector_service import vector_service\nimport numpy as np')

with open("server/routers/solve.py", "w", encoding="utf-8") as f:
    f.write(text)
