import requests
import base64
import urllib.parse
from config import BAIDU_OCR_API_KEY, BAIDU_OCR_SECRET_KEY

def get_access_token():
    url = f"https://aip.baidubce.com/oauth/2.0/token?grant_type=client_credentials&client_id={BAIDU_OCR_API_KEY}&client_secret={BAIDU_OCR_SECRET_KEY}"
    payload = ""
    headers = {
        'Content-Type': 'application/json',
        'Accept': 'application/json'
    }
    response = requests.request("POST", url, headers=headers, data=payload)
    return response.json().get("access_token")

def extract_text_from_image(image_path: str) -> str:
    """
    使用百度通用文字识别（高精度版）提取图片中的题目文本
    """
    try:
        token = get_access_token()
        if not token:
            print("获取百度OCR token失败")
            return ""
            
        url = "https://aip.baidubce.com/rest/2.0/ocr/v1/accurate_basic?access_token=" + token
        
        with open(image_path, "rb") as f:
            image_data = base64.b64encode(f.read()).decode('utf-8')
            
        payload = f"image={urllib.parse.quote(image_data)}"
        headers = {
            'Content-Type': 'application/x-www-form-urlencoded',
            'Accept': 'application/json'
        }
        
        response = requests.request("POST", url, headers=headers, data=payload)
        result = response.json()
        
        if "words_result" in result:
            words = [item.get("words", "") for item in result["words_result"]]
            return "\n".join(words)
        else:
            print(f"OCR识别未返回结果: {result}")
            return ""
    except Exception as e:
        print(f"OCR 服务异常: {e}")
        return ""

if __name__ == '__main__':
    print(get_access_token())
