"""
PeopleAnalytics Live - Lightweight Desktop App (ONNX Runtime Edition)
Uses bundled yolov8n.onnx + genderage.onnx (no PyTorch / TensorFlow / DeepFace required).
"""

import os
import sys
import time
import cv2
import numpy as np
import onnxruntime as ort

from utils.tracker import CentroidTracker
from utils.statistics import DailyStats
from utils.visualizer import Visualizer


def get_bundle_dir():
    """Directory containing bundled assets (PyInstaller _MEIPASS or source root)."""
    if getattr(sys, "frozen", False) and hasattr(sys, "_MEIPASS"):
        return sys._MEIPASS
    return os.path.dirname(os.path.abspath(__file__))


def get_app_dir():
    """Directory where the executable (or script) lives — used for saving reports."""
    if getattr(sys, "frozen", False):
        return os.path.dirname(sys.executable)
    return os.path.dirname(os.path.abspath(__file__))


class YoloOnnxPersonDetector:
    def __init__(self, model_path, conf_threshold=0.45, iou_threshold=0.45, input_size=320):
        self.conf_threshold = conf_threshold
        self.iou_threshold = iou_threshold
        self.input_size = input_size
        self.session = ort.InferenceSession(model_path, providers=["CPUExecutionProvider"])
        self.input_name = self.session.get_inputs()[0].name

    def detect(self, frame):
        h, w = frame.shape[:2]
        scale = min(self.input_size / w, self.input_size / h)
        new_w, new_h = int(w * scale), int(h * scale)
        pad_x = (self.input_size - new_w) // 2
        pad_y = (self.input_size - new_h) // 2

        resized = cv2.resize(frame, (new_w, new_h), interpolation=cv2.INTER_LINEAR)
        canvas = np.full((self.input_size, self.input_size, 3), 114, dtype=np.uint8)
        canvas[pad_y:pad_y + new_h, pad_x:pad_x + new_w] = resized

        blob = cv2.cvtColor(canvas, cv2.COLOR_BGR2RGB).astype(np.float32) / 255.0
        blob = np.transpose(blob, (2, 0, 1))[None, ...]

        output = self.session.run(None, {self.input_name: blob})[0][0]  # (84, 2100)
        scores = output[4]  # class 0 = person
        mask = scores >= self.conf_threshold
        if not np.any(mask):
            return []

        cx = output[0, mask]
        cy = output[1, mask]
        bw = output[2, mask]
        bh = output[3, mask]
        confs = scores[mask]

        x1 = np.clip((cx - bw / 2 - pad_x) / scale, 0, w)
        y1 = np.clip((cy - bh / 2 - pad_y) / scale, 0, h)
        x2 = np.clip((cx + bw / 2 - pad_x) / scale, 0, w)
        y2 = np.clip((cy + bh / 2 - pad_y) / scale, 0, h)

        boxes_xywh = np.stack([x1, y1, x2 - x1, y2 - y1], axis=1).tolist()
        indices = cv2.dnn.NMSBoxes(
            boxes_xywh, confs.tolist(), self.conf_threshold, self.iou_threshold
        )
        if len(indices) == 0:
            return []

        results = []
        for idx in np.array(indices).flatten():
            bx1, by1, bx2, by2 = int(x1[idx]), int(y1[idx]), int(x2[idx]), int(y2[idx])
            if bx2 - bx1 >= 20 and by2 - by1 >= 30:
                results.append((bx1, by1, bx2, by2))
        return results


class HaarFaceDetectorFallback:
    """Lightweight OpenCV Haar cascade fallback if MediaPipe isn't available."""

    def __init__(self):
        xml_path = os.path.join(cv2.data.haarcascades, "haarcascade_frontalface_default.xml")
        self.cascade = cv2.CascadeClassifier(xml_path)

    def detect_faces_in_rois(self, frame, tracked_objects):
        faces_by_person = {}
        gray = cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY)
        for person_id, (_, _, x1, y1, x2, y2) in tracked_objects.items():
            x1 = max(0, x1)
            y1 = max(0, y1)
            x2 = min(frame.shape[1], x2)
            y2 = min(frame.shape[0], y2)
            if x2 <= x1 or y2 <= y1:
                continue
            roi_y2 = y1 + int((y2 - y1) * 0.65)
            roi = gray[y1:roi_y2, x1:x2]
            if roi.size == 0:
                continue
            rects = self.cascade.detectMultiScale(roi, scaleFactor=1.1, minNeighbors=4, minSize=(30, 30))
            faces = []
            for (fx, fy, fw, fh) in rects:
                pad_x, pad_y = int(fw * 0.25), int(fh * 0.25)
                fx1 = max(0, x1 + fx - pad_x)
                fy1 = max(0, y1 + fy - pad_y)
                fx2 = min(frame.shape[1], x1 + fx + fw + pad_x)
                fy2 = min(frame.shape[0], y1 + fy + fh + pad_y)
                faces.append((fx1, fy1, fx2, fy2))
            faces_by_person[person_id] = faces
        return faces_by_person

    def get_face_crops(self, frame, faces_by_person):
        crops_by_person = {}
        for person_id, faces in faces_by_person.items():
            crops = []
            for (fx1, fy1, fx2, fy2) in faces:
                if fx2 > fx1 and fy2 > fy1:
                    crop = frame[fy1:fy2, fx1:fx2].copy()
                    if crop.size > 0 and crop.shape[0] >= 30 and crop.shape[1] >= 30:
                        crops.append(crop)
            crops_by_person[person_id] = crops
        return crops_by_person

    def close(self):
        pass


class GenderAgeOnnxAnalyzer:
    """Verified InsightFace genderage.onnx (96x96 RGB float32 [0..255], mean=0, std=1)."""

    def __init__(self, model_path):
        self.session = ort.InferenceSession(model_path, providers=["CPUExecutionProvider"])
        self.input_name = self.session.get_inputs()[0].name
        self.cache = {}
        self.age_groups = [
            (0, 12, "<12"),
            (13, 25, "13-25"),
            (26, 45, "26-45"),
            (46, 60, "46-60"),
            (61, 200, ">60"),
        ]

    def _age_to_group(self, age):
        for min_a, max_a, label in self.age_groups:
            if min_a <= age <= max_a:
                return label
        return ">60"

    def analyze_face(self, person_id, face_crop):
        if person_id in self.cache:
            return self.cache[person_id]
        if face_crop is None or face_crop.size == 0:
            return None
        h, w = face_crop.shape[:2]
        if h < 30 or w < 30:
            return None

        resized = cv2.resize(face_crop, (96, 96), interpolation=cv2.INTER_LINEAR)
        rgb = cv2.cvtColor(resized, cv2.COLOR_BGR2RGB).astype(np.float32)
        blob = np.transpose(rgb, (2, 0, 1))[None, ...]

        pred = self.session.run(None, {self.input_name: blob})[0][0]
        gender = "Male" if pred[1] >= pred[0] else "Female"
        age_raw = int(np.clip(round(float(pred[2]) * 100.0), 1, 100))
        age_group = self._age_to_group(age_raw)

        res = {"gender": gender, "age_group": age_group, "age_raw": age_raw}
        self.cache[person_id] = res
        print(f"[GenderAge] ID {person_id}: {gender}, {age_raw}y ({age_group})")
        return res

    def get_cached(self, person_id):
        return self.cache.get(person_id)

    def clear_old_ids(self, active_ids):
        active_set = set(active_ids)
        for pid in [k for k in self.cache if k not in active_set]:
            del self.cache[pid]

    def get_statistics(self):
        stats = {
            "total": len(self.cache),
            "gender": {"Male": 0, "Female": 0},
            "age_groups": {"<12": 0, "13-25": 0, "26-45": 0, "46-60": 0, ">60": 0},
        }
        for data in self.cache.values():
            if data["gender"] in stats["gender"]:
                stats["gender"][data["gender"]] += 1
            if data["age_group"] in stats["age_groups"]:
                stats["age_groups"][data["age_group"]] += 1
        return stats


def resolve_model_path(filename):
    candidates = [
        os.path.join(get_bundle_dir(), filename),
        os.path.join(get_bundle_dir(), "models", filename),
        os.path.join(get_app_dir(), filename),
        os.path.join(get_app_dir(), "android", "app", "src", "main", "assets", filename),
    ]
    for p in candidates:
        if os.path.exists(p):
            return p
    raise FileNotFoundError(f"Model file not found: {filename} (searched: {candidates})")


def parse_camera_source():
    if len(sys.argv) > 1:
        arg = sys.argv[1].strip()
        return int(arg) if arg.isdigit() else arg
    try:
        from config import CAMERA_SOURCE
        return CAMERA_SOURCE
    except Exception:
        return 0


def main():
    window_name = "Dem Nguoi Thong Minh (ONNX)"
    camera_source = parse_camera_source()

    print("=" * 52)
    print("  Dem Nguoi Thong Minh - Windows ONNX Edition")
    print("=" * 52)

    yolo_path = resolve_model_path("yolov8n.onnx")
    ga_path = resolve_model_path("genderage.onnx")

    print(f"Loading YOLOv8n ONNX: {yolo_path}")
    detector = YoloOnnxPersonDetector(yolo_path, conf_threshold=0.45)

    print(f"Loading Gender/Age ONNX: {ga_path}")
    ga_analyzer = GenderAgeOnnxAnalyzer(ga_path)

    face_detector = HaarFaceDetectorFallback()
    print("Face detector: OpenCV Haar Cascade")

    if "--self-test" in sys.argv:
        dummy = np.zeros((480, 640, 3), dtype=np.uint8)
        _ = detector.detect(dummy)
        _ = face_detector.detect_faces_in_rois(dummy, {0: (320, 240, 200, 100, 440, 400)})
        _ = ga_analyzer.analyze_face(999, np.zeros((100, 100, 3), dtype=np.uint8))
        print("SELF_TEST_OK")
        return

    tracker = CentroidTracker(max_disappeared=30, max_distance=60)
    report_dir = os.path.join(get_app_dir(), "reports")
    daily_stats = DailyStats(report_dir=report_dir)
    visualizer = Visualizer()

    print(f"Opening camera source: {camera_source}")
    cap = cv2.VideoCapture(camera_source)
    if not cap.isOpened():
        print("ERROR: Could not open camera/video.")
        input("Press Enter to exit...")
        return

    frame_width = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH))
    frame_height = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT))
    line_x = int(frame_width * 0.5)

    print(f"Camera opened: {frame_width}x{frame_height}, Line X={line_x}")
    print("\nControls:")
    print("  'q' - Quit & save Excel report")
    print("  'r' - Reset counts")
    print("  'f' - Toggle face detection")
    print("  'c' - Clear gender/age cache")
    print("  's' - Save Excel report now")

    prev_time = time.time()
    frame_count = 0
    face_detection_enabled = True
    cached_faces = {}
    count_in = count_out = inside = 0

    try:
        while True:
            ret, frame = cap.read()
            if not ret:
                print("End of stream or camera read error.")
                break

            frame_count += 1
            bboxes = detector.detect(frame)
            objects = tracker.update(bboxes, line_x)

            if face_detection_enabled and len(objects) > 0:
                if frame_count % 2 == 0:
                    cached_faces = face_detector.detect_faces_in_rois(frame, objects)
                for person_id, faces in cached_faces.items():
                    if person_id not in ga_analyzer.cache and faces:
                        crops = face_detector.get_face_crops(frame, {person_id: faces})
                        if crops.get(person_id):
                            ga_analyzer.analyze_face(person_id, crops[person_id][0])
                ga_analyzer.clear_old_ids(objects.keys())
            elif not face_detection_enabled:
                cached_faces = {}

            count_in, count_out, inside = tracker.get_counts()
            for crossing in tracker.get_recent_crossings():
                pid = crossing["id"]
                direction = crossing["direction"]
                cached = ga_analyzer.get_cached(pid)
                gender = cached["gender"] if cached else None
                age_group = cached["age_group"] if cached else None
                daily_stats.record_person(pid, direction, gender=gender, age_group=age_group)
                print(f"[Stats] ID {pid} -> {direction.upper()} | {gender or 'Pending'} | {age_group or 'Pending'}")

            if daily_stats.pending_updates:
                for key in list(daily_stats.pending_updates.keys()):
                    parts = key.rsplit("_", 1)
                    if len(parts) == 2 and parts[0].isdigit():
                        pid = int(parts[0])
                        cached = ga_analyzer.get_cached(pid)
                        if cached:
                            daily_stats.update_pending(pid, parts[1], cached["gender"], cached["age_group"])

            now = time.time()
            fps = 1.0 / max(1e-6, now - prev_time)
            prev_time = now

            gender_age_data = {
                pid: ga_analyzer.get_cached(pid)
                for pid in objects.keys()
                if ga_analyzer.get_cached(pid)
            }

            visualizer.draw(frame, {
                "objects": objects,
                "faces": cached_faces if face_detection_enabled else {},
                "gender_age": gender_age_data,
                "count_in": count_in,
                "count_out": count_out,
                "inside": inside,
                "line_x": line_x,
                "fps": fps,
                "face_detection_on": face_detection_enabled,
            })

            cv2.imshow(window_name, frame)
            key = cv2.waitKey(1) & 0xFF
            if key == ord("q"):
                break
            elif key == ord("r"):
                tracker.reset_counts()
                print("Counts reset!")
            elif key == ord("f"):
                face_detection_enabled = not face_detection_enabled
                print(f"Face detection: {'ON' if face_detection_enabled else 'OFF'}")
            elif key == ord("c"):
                ga_analyzer.cache.clear()
                print("Gender/age cache cleared!")
            elif key == ord("s"):
                fp = daily_stats.save_report()
                if fp:
                    print(f"Report saved to: {fp}")
    finally:
        cap.release()
        cv2.destroyAllWindows()
        if face_detector:
            face_detector.close()
        daily_stats.stop()
        fp = daily_stats.save_report()
        if fp:
            print(f"Final report saved to: {fp}")
        print(f"FINAL: IN={count_in}, OUT={count_out}, INSIDE={inside}")


if __name__ == "__main__":
    main()
