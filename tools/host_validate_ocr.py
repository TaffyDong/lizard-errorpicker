#!/usr/bin/env python3
"""
Host-side validation for bundled ONNX OCR models (not shipped in APK).
Proves the same weights load on onnxruntime and can really recognize text.

Setup (host, glibc):
  python3 -m venv /tmp/ortenv && /tmp/ortenv/bin/pip install onnxruntime pillow numpy
Run:
  /tmp/ortenv/bin/python tools/host_validate_ocr.py
"""
import os, json, numpy as np
from PIL import Image, ImageDraw, ImageFont
import onnxruntime as ort

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
M = os.path.join(ROOT, "app/src/main/assets/ocr_models")
FONT = "/usr/share/fonts/dejavu/DejaVuSans.ttf"


def rec_line(sess, vocab, text):
    font = ImageFont.truetype(FONT, 44)
    img = Image.new("L", (700, 80), 255)
    ImageDraw.Draw(img).text((10, 12), text, fill=0, font=font)
    a = np.array(img)
    ys, xs = np.where(a < 128)
    if len(xs) == 0:
        return ""
    crop = img.crop((xs.min() - 5, ys.min() - 5, xs.max() + 5, ys.max() + 5))
    w, h = crop.size
    nw = max(8, int(round(w * 32 / h))); nw = ((nw + 7) // 8) * 8
    im2 = crop.resize((nw, 32), Image.BILINEAR)
    g = np.array(im2).astype(np.float32)
    ink = (1.0 - g / 255.0)[None, None, :, :].astype(np.float32)
    widths = np.array([nw], dtype=np.int64)
    ids, lengths, _ = sess.run(["ids", "lengths", "logits"], {"x": ink, "widths": widths})
    toks = [vocab[i - 1] for i in ids[0][:max(0, int(lengths[0]))] if i > 0]
    return "".join(toks)


def main():
    meta = json.load(open(os.path.join(M, "meta.json")))
    vocab = json.loads(meta["vocab_cjk"])["chars"]
    rec = ort.InferenceSession(os.path.join(M, "rec_cjk.onnx"), providers=["CPUExecutionProvider"])
    for t in ["Hello 123", "Math 2024"]:
        print(f"rec_cjk: {t!r} -> {rec_line(rec, vocab, t)!r}")
    det = ort.InferenceSession(os.path.join(M, "det.onnx"), providers=["CPUExecutionProvider"])
    x = np.ones((1, 1, 128, 1024), np.float32)
    out = det.run(["out"], {"x": x})[0]
    print("det.onnx output shape:", out.shape)
    for f in ["math_enc.onnx", "math_dec_init.onnx", "math_dec_step.onnx", "mathcls.onnx"]:
        ort.InferenceSession(os.path.join(M, f), providers=["CPUExecutionProvider"])
        print("session OK:", f)


if __name__ == "__main__":
    main()
