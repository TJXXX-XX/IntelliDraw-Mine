import os
from pathlib import Path
from typing import Optional

import numpy as np
from sentence_transformers import SentenceTransformer
from sklearn.metrics.pairwise import cosine_similarity


MODEL_NAME = "BAAI/bge-small-zh-v1.5"
DEFAULT_EMBEDDING_DIM = 512
DEFAULT_MODEL_DIR = Path(__file__).resolve().parents[1] / "models_cache" / "bge-small-zh-v1.5"


class VectorService:
    def __init__(self):
        self.model: Optional[SentenceTransformer] = None
        self.available = False
        self.embedding_dim = DEFAULT_EMBEDDING_DIM
        self.model_source = self._resolve_model_source()
        self._load_model()

    def _resolve_model_source(self) -> str:
        env_path = os.getenv("VECTOR_MODEL_PATH", "").strip()
        if env_path:
            return env_path
        return str(DEFAULT_MODEL_DIR)

    def _load_model(self) -> None:
        print(f"正在加载本地段落向量模型: {self.model_source}")
        os.environ["HF_ENDPOINT"] = "https://hf-mirror.com"

        try:
            self.model = SentenceTransformer(self.model_source, local_files_only=True)
            self.available = True
            self.embedding_dim = self.model.get_sentence_embedding_dimension() or DEFAULT_EMBEDDING_DIM
            print("本地向量模型加载完成！")
        except Exception as exc:
            self.model = None
            self.available = False
            print(f"本地向量模型不可用，已跳过题库向量检索: {exc}")

    def get_embedding(self, text: str) -> np.ndarray:
        if not text or not self.available or self.model is None:
            return np.zeros(self.embedding_dim)

        embeddings = self.model.encode([text], normalize_embeddings=True)
        return embeddings[0]

    def calculate_similarity(self, vec1: np.ndarray, vec2: np.ndarray) -> float:
        if not self.available:
            return 0.0
        return float(cosine_similarity([vec1], [vec2])[0][0])


vector_service = VectorService()
