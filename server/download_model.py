import os
from pathlib import Path

os.environ["HF_ENDPOINT"] = "https://hf-mirror.com"

from huggingface_hub import snapshot_download


MODEL_REPO = "BAAI/bge-small-zh-v1.5"
LOCAL_DIR = Path(__file__).resolve().parent / "models_cache" / "bge-small-zh-v1.5"


def main():
    LOCAL_DIR.mkdir(parents=True, exist_ok=True)
    print(f"Downloading model to: {LOCAL_DIR}")
    model_path = snapshot_download(
        repo_id=MODEL_REPO,
        local_dir=str(LOCAL_DIR),
        local_dir_use_symlinks=False,
        resume_download=True,
    )
    print(f"Model downloaded to {model_path}")
    print(f"Set VECTOR_MODEL_PATH={LOCAL_DIR} if you want to override the default path explicitly.")


if __name__ == "__main__":
    main()
