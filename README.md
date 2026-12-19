# PeopleAnalytics Live

Hệ thống phát hiện, đếm người vào/ra thời gian thực kết hợp nhận dạng giới tính, ước lượng độ tuổi, xuất báo cáo Excel và hiển thị Dashboard trực quan bằng Streamlit.

## Chức năng chính

1. **Phát hiện & đếm người (YOLOv8n + Centroid Tracker):** Phát hiện người qua webcam/RTSP/video và đếm lượt `IN`, `OUT`, `INSIDE` qua vạch kẻ.
2. **Phát hiện khuôn mặt (MediaPipe):** Chạy trong vùng bounding box của người để tăng tốc độ.
3. **Nhận dạng giới tính & độ tuổi (DeepFace):** Phân loại giới tính (`Male` / `Female`) và nhóm tuổi (`<12`, `13-25`, `26-45`, `46-60`, `>60`), chạy bất đồng bộ ở background thread và cache theo ID.
4. **Thống kê & xuất Excel (`openpyxl`):** Lưu báo cáo theo ngày vào thư mục `reports/`.
5. **Giao diện web thời gian thực (Streamlit + Plotly):** Xem video live, bộ đếm, biểu đồ giới tính/độ tuổi, biểu đồ theo giờ và tải báo cáo Excel mới nhất.

## Yêu cầu môi trường

- Windows 10/11 (64-bit)
- **Python 3.11** (khuyên dùng — đã kiểm tra tương thích với `mediapipe==0.10.21` và `tensorflow==2.19.1`)
- Webcam (hoặc nguồn video/RTSP cấu hình trong `config.py`)
- Kết nối internet ở lần chạy đầu để DeepFace tải model trọng số giới tính/tuổi vào `%USERPROFILE%\.deepface\weights`

## Cài đặt nhanh (máy mới)

### Cách 1: Tự động (khuyên dùng)
Click đúp vào file `setup.bat` để tự tạo `.venv`, cài đúng phiên bản trong `requirements.txt` và đảm bảo OpenCV có GUI (`cv2.imshow`).

### Cách 2: Thủ công bằng PowerShell
```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install --upgrade pip
.\.venv\Scripts\python.exe -m pip install --prefer-binary -r requirements.txt
.\.venv\Scripts\python.exe -m pip uninstall -y opencv-contrib-python-headless opencv-python-headless
.\.venv\Scripts\python.exe -m pip install --no-deps --force-reinstall opencv-python==4.11.0.86
```

## Cách chạy

### 1. Chạy cửa sổ camera trực tiếp
Click đúp `run_camera.bat` hoặc chạy:
```powershell
.\.venv\Scripts\python.exe main.py
```

Phím điều khiển trong cửa sổ camera:
- `q` — Thoát và lưu báo cáo Excel
- `r` — Reset bộ đếm
- `f` — Bật/tắt nhận diện khuôn mặt
- `c` — Xóa cache giới tính/tuổi
- `s` — Lưu báo cáo ngay

### 2. Chạy Web Dashboard (Streamlit)
Click đúp `run_dashboard.bat` hoặc chạy:
```powershell
.\.venv\Scripts\python.exe run_dashboard.py
```
Sau đó mở trình duyệt tại địa chỉ Streamlit hiển thị (mặc định `http://localhost:8501`).

## Cấu hình

Chỉnh trong `config.py`:
- `CAMERA_SOURCE`: `0` (webcam mặc định), đường dẫn file `.mp4`, hoặc URL RTSP.
- `LINE_POSITION`: vị trí vạch đếm dọc (mặc định `0.5` = giữa khung hình).
- `ENABLE_FACE_DETECTION`: bật/tắt nhận diện khuôn mặt.
- `FACE_DETECTION_INTERVAL`, `GENDER_AGE_INTERVAL`: số frame bỏ qua để tối ưu FPS.

## Xử lý lỗi thường gặp

- **`AttributeError: module 'mediapipe' has no attribute 'solutions'`**
  → Đang dùng `mediapipe` bản 1.x+. Cài đúng `mediapipe==0.10.21` (trong `.venv`).
- **`cv2.imshow` báo `The function is not implemented`**
  → Bản `opencv-contrib-python-headless` hoặc `opencv-python-headless` đã ghi đè lên `opencv-python`. Chạy lại:
  ```powershell
  .\.venv\Scripts\python.exe -m pip uninstall -y opencv-contrib-python-headless opencv-python-headless
  .\.venv\Scripts\python.exe -m pip install --no-deps --force-reinstall opencv-python==4.11.0.86
  ```
- **`Error: Could not open camera`**
  → Kiểm tra webcam đã cắm/cấp quyền chưa, hoặc đổi `CAMERA_SOURCE` trong `config.py` sang `1` hoặc đường dẫn video `.mp4`.
- **Chạy chậm ở lần phát hiện khuôn mặt đầu tiên**
  → DeepFace đang tự tải file trọng số (`gender_model_weights.h5`, `age_model_weights.h5`). Các lần sau sẽ dùng cache sẵn.

## Đẩy lên GitHub mới

```powershell
git remote add origin https://github.com/TaiCute21/<ten-repo-moi>.git
git branch -M main
git push -u origin main
```

## Cấu trúc thư mục

```text
PeopleAnalytics_Live/
├── config.py           # Cấu hình camera, ngưỡng phát hiện, vạch đếm
├── main.py             # Chạy trực tiếp bằng cửa sổ OpenCV
├── run_dashboard.py    # Script khởi chạy Streamlit dashboard
├── requirements.txt    # Danh sách thư viện đã ghim phiên bản (Python 3.11)
├── setup.bat           # Cài đặt tự động trên Windows
├── run_camera.bat      # Chạy nhanh cửa sổ camera
├── run_dashboard.bat   # Chạy nhanh Streamlit dashboard
├── yolov8n.pt          # Model YOLOv8n phát hiện người
├── dashboard/app.py    # Giao diện Streamlit
├── reports/            # Báo cáo Excel theo ngày
└── utils/              # Tracker, FaceDetector, GenderAgeAnalyzer, DailyStats, Visualizer
```
