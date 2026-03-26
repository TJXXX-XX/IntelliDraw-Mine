from sqlalchemy import Column, Integer, String, Text, ForeignKey, DateTime
from sqlalchemy.orm import relationship
from database import Base
import datetime

class User(Base):
    __tablename__ = "users"

    id = Column(Integer, primary_key=True, index=True)
    username = Column(String, unique=True, index=True)
    hashed_password = Column(String)

    histories = relationship("UserHistory", back_populates="user")

class QuestionBank(Base):
    __tablename__ = "question_bank"

    id = Column(Integer, primary_key=True, index=True)
    problem_text = Column(Text, index=True) # OCR识别后的最终题目文本
    problem_title = Column(String) # 题目的标题
    solution_steps = Column(Text) # JSON 格式的解题步骤
    video_url = Column(String) # 对应的视频 URL
    image_url = Column(String) # 拍照上传的图片URL
    interactive_json = Column(Text) # 3D 交互 JSON（用于渲染，不依赖视频）
    problem_vector = Column(Text) # JSON 格式存储的题向量数组(768维)

    history_records = relationship("UserHistory", back_populates="question")

class UserHistory(Base):
    __tablename__ = "user_histories"

    id = Column(Integer, primary_key=True, index=True)
    user_id = Column(Integer, ForeignKey("users.id"))
    question_id = Column(Integer, ForeignKey("question_bank.id"))
    created_at = Column(DateTime, default=datetime.datetime.utcnow)

    user = relationship("User", back_populates="histories")
    question = relationship("QuestionBank", back_populates="history_records")
