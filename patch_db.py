import sqlite3
import os

def add_vector_column():
    db_path = os.path.join('server', 'sql_app.db')
    conn = sqlite3.connect(db_path)
    cursor = conn.cursor()
    try:
        cursor.execute("ALTER TABLE question_bank ADD COLUMN problem_vector TEXT")
        print("Successfully added problem_vector column to question_bank table.")
    except sqlite3.OperationalError as e:
        if "duplicate column name" in str(e):
            print("Column problem_vector already exists.")
        else:
            print(f"Error: {e}")
    conn.commit()
    conn.close()

if __name__ == '__main__':
    add_vector_column()
