"""电脑端离线交叉验证。仅分析传入的本地截图，和手机端 ML Kit 相互独立。

python -m pip install rapidocr-onnxruntime==1.4.4
python tools/locate.py screen.png
"""
import argparse
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / ".local" / "pc" / "lib"))
import cv2
import numpy as np
from rapidocr_onnxruntime import RapidOCR

TARGET = "小队突袭"


def locate(engine, frame):
    results = []
    # 复查竖排标题。保留原画面的像素坐标，同一位置只取置信度最高的一项。
    for rotated in (False, True):
        image = cv2.rotate(frame, cv2.ROTATE_90_COUNTERCLOCKWISE) if rotated else frame
        rows, _ = engine(image, use_cls=False)
        for points, text, score in rows or []:
            if "".join(text.split()) != TARGET or score < 0.80:
                continue
            if rotated:
                points = [(frame.shape[1] - 1 - y, x) for x, y in points]
            xs, ys = zip(*points)
            box = [round(n) for n in (min(xs), min(ys), max(xs), max(ys))]
            cx, cy = (box[0]+box[2]) // 2, (box[1]+box[3]) // 2
            candidate = {"box": box, "score": round(float(score), 3)}
            for hit in results:
                left, top, right, bottom = hit["box"]
                if left <= cx <= right and top <= cy <= bottom:
                    if score > hit["score"]:
                        hit.update(candidate)
                    break
            else:
                results.append(candidate)
    return results


def main():
    parser = argparse.ArgumentParser(description="在本地截图中定位小队突袭，生成标记预览")
    parser.add_argument("image", type=Path)
    parser.add_argument("-o", "--output", type=Path, help="PNG 预览文件路径")
    args = parser.parse_args()
    path = args.image
    preview = args.output or path.with_name(path.stem + ".marked.png")
    if not path.is_file():
        parser.error("请提供本地截图文件")
    if preview.suffix.lower() != ".png" or (preview.exists() and preview.samefile(path)):
        parser.error("请将预览保存到不同的 PNG 文件")
    data = np.fromfile(path, np.uint8)
    frame = cv2.imdecode(data, cv2.IMREAD_COLOR) if len(data) else None
    if frame is None:
        parser.error("无法读取截图")
    engine = RapidOCR(intra_op_num_threads=4, inter_op_num_threads=1)
    hits = locate(engine, frame)
    height, width = frame.shape[:2]
    summary = {"size": [width, height], "matches": hits, "center": None}
    color = (95, 242, 45) if len(hits) == 1 else (0, 154, 255)
    for hit in hits:
        left, top, right, bottom = hit["box"]
        cv2.rectangle(frame, (left, top), (right, bottom), color, max(2, height // 350))
        if len(hits) == 1:
            summary["center"] = [(left + right) // 2, (top + bottom) // 2]
    cv2.imencode(".png", frame)[1].tofile(preview)
    summary["preview"] = str(preview)
    print(json.dumps(summary, ensure_ascii=False))
    return 0 if len(hits) == 1 else 1


if __name__ == "__main__":
    raise SystemExit(main())
