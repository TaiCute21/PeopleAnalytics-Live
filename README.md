# PeopleAnalytics Live

Hệ thống phát hiện, theo dõi và đếm số lượng người ra/vào thời gian thực bằng camera, kết hợp nhận dạng giới tính, ước lượng nhóm tuổi, xuất báo cáo Excel tự động và hiển thị Dashboard trực quan bằng Streamlit.

> **Tải bản cài đặt sẵn (chạy offline bằng ONNX Runtime — không cần cài môi trường):**
> - **Android (APK):** [`DemNguoiThongMinh.apk` (v1.0.0, ~44.2 MB)](https://github.com/TaiCute21/PeopleAnalytics-Live/releases/download/v1.0.0-apk/DemNguoiThongMinh.apk) — [Trang Release](https://github.com/TaiCute21/PeopleAnalytics-Live/releases/tag/v1.0.0-apk)
> - **Windows (EXE):** [`DemNguoiThongMinh-Windows.zip` (v1.0.0, ~87.5 MB)](https://github.com/TaiCute21/PeopleAnalytics-Live/releases/download/v1.0.0-win/DemNguoiThongMinh-Windows.zip) — [Trang Release](https://github.com/TaiCute21/PeopleAnalytics-Live/releases/tag/v1.0.0-win) *(giải nén rồi click đúp `DemNguoiThongMinh.exe`)*

---

## 1. Tính năng chính

- **Phát hiện & theo dõi người (`YOLOv8n` + `CentroidTracker`):** Nhận dạng người theo thời gian thực và đếm lượt `IN`, `OUT`, `INSIDE` qua vạch kẻ dọc.
- **Phát hiện khuôn mặt (`MediaPipe`):** Chỉ quét khuôn mặt trong vùng bounding box của người để tối ưu tốc độ.
- **Nhận dạng giới tính & độ tuổi (`DeepFace`):**
  - Giới tính: `Male`, `Female`
  - Nhóm tuổi: `<12`, `13-25`, `26-45`, `46-60`, `>60`
  - Hỗ trợ chạy bất đồng bộ ở background thread và cache theo ID người.
- **Thống kê & xuất báo cáo Excel (`openpyxl`):** Ghi nhận theo giờ/ngày, giới tính, độ tuổi và lưu tự động ra thư mục `reports/report_YYYY-MM-DD.xlsx`.
- **Dashboard thời gian thực (`Streamlit` + `Plotly`):** Xem luồng camera trực tiếp, bộ đếm `IN`/`OUT`/`INSIDE`, biểu đồ tròn giới tính/độ tuổi, biểu đồ lưu lượng theo giờ và nút tải báo cáo Excel mới nhất.

---

## 2. Cần cài những chương trình gì trên máy mới?

| Phần mềm | Phiên bản khuyến nghị | Mục đích | Bắt buộc |
| --- | --- | --- | --- |
| **Hệ điều hành** | Windows 10 / 11 (64-bit) | Môi trường chạy (các file `.bat` viết cho Windows) | Có |
| **Python** | **3.11 (64-bit)** (vd: `3.11.4` – `3.11.9`) | Chạy code & tương thích tốt nhất với `mediapipe==0.10.21` và `tensorflow==2.19.1` | **Có** |
| **Git** | Bản mới nhất | Clone repo về máy | Khuyên dùng |
| **Microsoft Visual C++ Redistributable** | 2015–2022 (x64) | Thư viện nền cho OpenCV / TensorFlow / MediaPipe (máy Windows thường đã có sẵn) | Nếu gặp lỗi thiếu `.dll` |
| **Webcam / Camera RTSP** | USB/Laptop webcam hoặc URL RTSP | Nguồn hình ảnh đầu vào (có thể thay bằng file video `.mp4`) | Có |
| **Internet** | Ổn định ở lần cài & chạy đầu | Cài package pip (~1 GB+) và để DeepFace tải model giới tính/tuổi (~1.1 GB) | Lần đầu |

> **Quan trọng khi cài Python 3.11:** Ở màn hình đầu tiên của bộ cài Python, **nhớ tick vào ô `Add python.exe to PATH`** rồi mới bấm `Install Now`.
>
> **Không khuyến nghị Python 3.12 / 3.13 / 3.14** vì `mediapipe==0.10.21` và bộ `tensorflow==2.19.1` đã ghim trong project được kiểm thử chạy ổn định nhất trên **Python 3.11 (64-bit)**.

Kiểm tra sau khi cài xong:
```powershell
python --version
# Kết quả mong đợi: Python 3.11.x

git --version
```

---

## 3. Các thư viện môi trường Python được cài (trong `.venv`)

Project sử dụng môi trường ảo `.venv` riêng để không ảnh hưởng Python hệ thống. Toàn bộ phiên bản đã được ghim trong [`requirements.txt`](requirements.txt):

| Thư viện | Phiên bản | Vai trò |
| --- | --- | --- |
| `ultralytics` | `8.4.193` | Chạy mô hình `yolov8n.pt` phát hiện người (kèm PyTorch) |
| `opencv-python` | `4.11.0.86` | Đọc camera/video, vẽ khung và hiển thị cửa sổ `cv2.imshow` (GUI) |
| `mediapipe` | `0.10.21` | Phát hiện khuôn mặt (`mp.solutions.face_detection`) |
| `deepface` | `0.0.96` | Phân tích giới tính và độ tuổi khuôn mặt |
| `tensorflow` | `2.19.1` | Backend chạy model DeepFace |
| `tf-keras` | `2.19.0` | Tầng Keras tương thích cho DeepFace trên TensorFlow 2.19 |
| `numpy` | `1.26.4` | Xử lý mảng/ảnh (tương thích MediaPipe & TensorFlow) |
| `protobuf` | `4.25.9` | Ghim phiên bản tương thích với MediaPipe `0.10.21` |
| `openpyxl` | `3.1.2` | Xuất báo cáo Excel `.xlsx` |
| `streamlit` | `1.51.0` | Giao diện Web Dashboard thời gian thực |
| `plotly` | `6.5.0` | Biểu đồ tương tác trên Dashboard |

> **Lưu ý về OpenCV GUI:** Khi cài `deepface`, pip có thể tự kéo theo `opencv-contrib-python-headless` hoặc `opencv-python-headless` và ghi đè lên `opencv-python`, gây mất hàm `cv2.imshow`. Script `setup.bat` đã tự động gỡ bản headless và cài lại `opencv-python==4.11.0.86` có GUI.

---

## 4. Hướng dẫn tải về và cài đặt từng bước

### Bước 1: Tải mã nguồn về máy
```powershell
git clone https://github.com/TaiCute21/PeopleAnalytics-Live.git
cd PeopleAnalytics-Live
```
*(Hoặc tải file ZIP từ GitHub rồi giải nén ra thư mục không có dấu tiếng Việt quá dài.)*

### Bước 2: Cài đặt môi trường ảo & thư viện

#### Cách A — Tự động (Khuyên dùng trên Windows)
Click đúp vào file **`setup.bat`**. Script sẽ tự thực hiện 4 bước:
1. Tìm Python 3.11 và tạo môi trường ảo `.venv`.
2. Nâng cấp `pip`.
3. Cài toàn bộ thư viện đúng phiên bản từ `requirements.txt`.
4. Gỡ bản OpenCV headless (nếu có) và cài lại `opencv-python==4.11.0.86` có GUI.

#### Cách B — Thủ công bằng PowerShell
```powershell
# 1. Tạo môi trường ảo Python 3.11
python -m venv .venv

# 2. Nâng cấp pip
.\.venv\Scripts\python.exe -m pip install --upgrade pip

# 3. Cài thư viện đúng phiên bản
.\.venv\Scripts\python.exe -m pip install --prefer-binary -r requirements.txt

# 4. Đảm bảo OpenCV có GUI (tránh lỗi cv2.imshow)
.\.venv\Scripts\python.exe -m pip uninstall -y opencv-contrib-python-headless opencv-python-headless
.\.venv\Scripts\python.exe -m pip install --no-deps --force-reinstall opencv-python==4.11.0.86
```

### Bước 3: Lưu ý ở lần chạy đầu tiên
- File model `yolov8n.pt` (phát hiện người) **đã có sẵn** trong repo.
- Khi phát hiện **khuôn mặt đầu tiên**, **DeepFace** sẽ tự động tải 2 file trọng số về máy:
  - `gender_model_weights.h5` (~537 MB)
  - `age_model_weights.h5` (~539 MB)
  - Thư mục lưu: `C:\Users\<TenUser>\.deepface\weights\`
- Lần đầu sẽ hơi chậm vì tải file; **từ lần chạy thứ 2 trở đi dùng cache sẵn**, khởi động nhanh hơn nhiều.

---

## 5. Hướng dẫn sử dụng

### Cách 1: Chạy trực tiếp bằng cửa sổ Camera (`main.py`)
Click đúp **`run_camera.bat`** hoặc chạy trong PowerShell:
```powershell
.\.venv\Scripts\python.exe main.py
```

**Phím điều khiển trong cửa sổ camera (`PeopleAnalytics Live`):**
| Phím | Chức năng |
| --- | --- |
| `q` | Thoát chương trình và tự động lưu báo cáo Excel |
| `r` | Reset bộ đếm `IN` / `OUT` / `INSIDE` |
| `f` | Bật / tắt nhận diện khuôn mặt |
| `c` | Xóa cache giới tính/độ tuổi để phân tích lại |
| `s` | Lưu báo cáo Excel ngay lập tức |

Báo cáo sẽ được lưu tại thư mục `reports/report_YYYY-MM-DD.xlsx`.

### Cách 2: Chạy giao diện Web Dashboard (`run_dashboard.py`)
Click đúp **`run_dashboard.bat`** hoặc chạy trong PowerShell:
```powershell
.\.venv\Scripts\python.exe run_dashboard.py
```
Mở trình duyệt tại địa chỉ hiển thị trên console (mặc định **`http://localhost:8501`**).

Trên Dashboard bạn có thể:
- Bấm **Start / Stop** để bật/tắt luồng phân tích camera.
- Xem bộ đếm trực tiếp **IN / OUT / INSIDE**, video live kèm nhãn ID/giới tính/độ tuổi.
- Xem biểu đồ tròn phân bố **Giới tính**, **Độ tuổi**, và biểu đồ **Lưu lượng theo giờ**.
- Xem thông tin **Debug** (`Male`, `Female`, `Pending`) và bấm **Refresh** để cập nhật.
- Bấm **Download Latest Report** để tải file báo cáo Excel mới nhất trong `reports/`.

> **Lưu ý:** Không chạy đồng thời cả `main.py` và `run_dashboard.py` trên cùng một webcam (`CAMERA_SOURCE = 0`), vì Windows chỉ cho 1 chương trình giữ webcam tại một thời điểm.

---

## 6. Cấu hình (`config.py`)

Mở file [`config.py`](config.py) để tùy chỉnh:

| Tham số | Mặc định | Ý nghĩa |
| --- | --- | --- |
| `CAMERA_SOURCE` | `0` | `0` = webcam mặc định, `1` = webcam phụ, `"rtsp://..."` = camera IP, hoặc đường dẫn video `"video.mp4"` |
| `WINDOW_NAME` | `"PeopleAnalytics Live"` | Tên cửa sổ OpenCV |
| `CONFIDENCE_THRESHOLD` | `0.5` | Ngưỡng tin cậy tối thiểu để phát hiện người |
| `MAX_DISAPPEARED` | `30` | Số frame tối đa trước khi xóa ID mất dấu |
| `MAX_DISTANCE` | `50` | Khoảng cách pixel tối đa khi ghép tâm (centroid) |
| `LINE_POSITION` | `0.5` | Vị trí vạch đếm dọc theo tỉ lệ chiều rộng khung hình (`0.5` = ở giữa) |
| `ENABLE_FACE_DETECTION` | `True` | Bật/tắt nhận diện khuôn mặt |
| `FACE_DETECTION_CONFIDENCE` | `0.4` | Ngưỡng tin cậy phát hiện khuôn mặt |
| `RETRY_ANALYSIS_FRAMES` | `30` | Số frame thử phân tích lại nếu độ tin cậy thấp |
| `FACE_DETECTION_INTERVAL` | `2` | Chạy phát hiện khuôn mặt mỗi N frame |
| `GENDER_AGE_INTERVAL` | `3` | Chạy phân tích giới tính/tuổi mỗi N frame |
| `USE_THREADED_ANALYSIS` | `True` | Chạy DeepFace trên luồng nền để tăng FPS |

**Ví dụ test bằng file video thay vì webcam:**
```python
CAMERA_SOURCE = r"D:\videos\test.mp4"
```

---

## 7. Khắc phục các lỗi thường gặp

1. **`No Python at 'C:\Python312\python.exe'` hoặc `.venv not found`**
   → Xóa thư mục venv cũ nếu có, chạy lại `setup.bat` để tạo `.venv` mới bằng Python 3.11 trên máy bạn.

2. **`ModuleNotFoundError: No module named 'deepface'` (hoặc `'streamlit'`, `'plotly'`)**
   → Bạn đang chạy bằng `python` hệ thống thay vì `.venv`. Hãy chạy qua `run_camera.bat`, `run_dashboard.bat` hoặc `.\.venv\Scripts\python.exe main.py`.

3. **`AttributeError: module 'mediapipe' has no attribute 'solutions'`**
   → Đang cài `mediapipe` bản 1.x+. Chạy trong `.venv`:
   ```powershell
   .\.venv\Scripts\python.exe -m pip install mediapipe==0.10.21
   ```

4. **`cv2.error: ... The function is not implemented` khi gọi `cv2.imshow`**
   → Bản OpenCV headless đã ghi đè lên `opencv-python`. Sửa lại bằng:
   ```powershell
   .\.venv\Scripts\python.exe -m pip uninstall -y opencv-contrib-python-headless opencv-python-headless
   .\.venv\Scripts\python.exe -m pip install --no-deps --force-reinstall opencv-python==4.11.0.86
   ```

5. **`Error: Could not open camera`**
   → Kiểm tra webcam đã cắm/không bị ứng dụng khác (Zoom, Teams, Chrome, Dashboard...) chiếm dụng, cấp quyền Camera trong Windows Settings → Privacy & security → Camera, hoặc đổi `CAMERA_SOURCE` sang `1` / file `.mp4`.

6. **Lỗi thiếu file `.dll` khi import `cv2` / `tensorflow` / `mediapipe`**
   → Cài thêm **Microsoft Visual C++ 2015–2022 Redistributable (x64)** rồi khởi động lại máy.

7. **Các cảnh báo `FutureWarning`, `RequestsDependencyWarning`, `tf_keras ... deprecated`**
   → Đây là cảnh báo không nghiêm trọng, chương trình vẫn hoạt động bình thường.

---

## 8. Ứng dụng Android APK (`Đếm Người Thông Minh`) — ONNX Runtime Mobile

Thư mục [`android/`](android/) là ứng dụng Android native chạy **AI offline trực tiếp trên điện thoại** bằng [ONNX Runtime Mobile](https://onnxruntime.ai/docs/tutorials/mobile/) (`com.microsoft.onnxruntime:onnxruntime-android:1.20.0`), không cần kết nối máy tính:

- **Phát hiện người:** `android/app/src/main/assets/yolov8n.onnx` (`320×320`, xuất từ `yolov8n.pt`, ~12.1 MB).
- **Phát hiện khuôn mặt:** Google ML Kit Face Detection (`16.1.7`, bundled offline).
- **Giới tính & độ tuổi:** `android/app/src/main/assets/genderage.onnx` (`96×96`, ~1.3 MB).
- **Theo dõi & đếm người:** `CentroidTracker` (cổng từ `utils/tracker.py`) đếm `VÀO` / `RA` / `TRONG` qua vạch kẻ dọc.
- **Tính năng app:** đổi camera trước/sau, bật/tắt nhận dạng khuôn mặt, xem thống kê giới tính/độ tuổi/theo giờ, lưu & chia sẻ báo cáo CSV, reset bộ đếm.

### Cách tải & cài file APK
1. Tải trực tiếp file APK: [DemNguoiThongMinh.apk (v1.0.0, ~44.2 MB)](https://github.com/TaiCute21/PeopleAnalytics-Live/releases/download/v1.0.0-apk/DemNguoiThongMinh.apk)
   *(hoặc mở trang [Releases](https://github.com/TaiCute21/PeopleAnalytics-Live/releases/tag/v1.0.0-apk))*
2. Mở file `.apk` trên điện thoại Android (Android 7.0 trở lên), cho phép cài đặt từ nguồn không xác định và cấp quyền **Camera**.

### Tự build lại APK trên GitHub Actions
Mỗi lần push thay đổi trong `android/` hoặc chạy thủ công tab **Actions → Build Android APK → Run workflow**, GitHub sẽ tự build `DemNguoiThongMinh.apk` và xuất bản trong **Artifacts** & **Releases**.

---

## 9. Bản Windows EXE (`desktop_app.py` — ONNX Runtime)

Ngoài bản Python đầy đủ (`main.py` / `run_dashboard.py`), project có thêm bản **Windows EXE siêu gọn** dùng **ONNX Runtime** (`yolov8n.onnx` + `genderage.onnx` + OpenCV Haar Cascade), **không cần cài Python / PyTorch / TensorFlow**:

- **Tải trực tiếp:** [`DemNguoiThongMinh-Windows.zip` (v1.0.0, ~87.5 MB)](https://github.com/TaiCute21/PeopleAnalytics-Live/releases/download/v1.0.0-win/DemNguoiThongMinh-Windows.zip)
- **Cách dùng:** Giải nén và click đúp `DemNguoiThongMinh\DemNguoiThongMinh.exe`.
- **Truyền camera/video khác:** `DemNguoiThongMinh.exe 1` hoặc `DemNguoiThongMinh.exe D:\video.mp4`.
- **Báo cáo Excel:** tự động lưu vào thư mục `reports/` cạnh file `.exe`.

---

## 10. Cấu trúc thư mục

```text
PeopleAnalytics-Live/
├── .github/workflows/
│   └── build-apk.yml      # Tự động build file Android APK trên GitHub Actions
├── android/               # Mã nguồn app Android "Đếm Người Thông Minh" (ONNX Runtime)
│   └── app/src/main/assets/
│       ├── yolov8n.onnx   # Model phát hiện người (320x320)
│       └── genderage.onnx # Model nhận dạng giới tính & độ tuổi (96x96)
├── desktop_app.py         # Bản desktop nhẹ chạy ONNX Runtime (dùng để đóng gói EXE)
├── app_icon.ico           # Icon Windows cho file EXE
├── config.py              # Cấu hình camera, ngưỡng nhận diện, vạch đếm
├── main.py                # Chạy trực tiếp bằng cửa sổ OpenCV
├── run_dashboard.py       # Khởi chạy Streamlit Dashboard
├── requirements.txt       # Danh sách thư viện đã ghim phiên bản (Python 3.11)
├── setup.bat              # Tự động tạo .venv và cài đặt môi trường (Windows)
├── run_camera.bat         # Click đúp chạy cửa sổ camera
├── run_dashboard.bat      # Click đúp chạy Web Dashboard
├── yolov8n.pt             # Trọng số YOLOv8n phát hiện người
├── dashboard/
│   ├── __init__.py
│   └── app.py             # Mã nguồn giao diện Streamlit & Plotly
├── reports/               # Thư mục lưu báo cáo Excel theo ngày (gitignored)
└── utils/
    ├── __init__.py
    ├── face_detector.py   # Phát hiện khuôn mặt bằng MediaPipe
    ├── gender_age.py      # Nhận dạng giới tính & độ tuổi bằng DeepFace
    ├── statistics.py      # Thống kê ngày/giờ và xuất báo cáo Excel
    ├── tracker.py         # Centroid tracker & đếm người qua vạch
    └── visualizer.py      # Vẽ bounding box, vạch đếm, bảng thông số
```
