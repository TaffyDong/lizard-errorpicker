#!/usr/bin/env python3
"""高精度 OCR 插件（.locrp）打包工具（python3 标准库，无第三方依赖）。

用法：
  python3 tools/ocr_plugin_pack.py --model <model.litertlm> --version 1.0.0 \
      --min-app-version-code 12 --min-app-version-name 1.4.4 --commit <sha> \
      --out dist/lizard-ocr-paddleocr-vl-1.6-1.0.0.locrp [--license-file LICENSE]

容器格式：ZIP（所有条目 STORED 不压缩），含 manifest.json + <modelFile> + LICENSE。
"""
import argparse, hashlib, json, os, sys, zipfile

DEFAULT_PLUGIN_ID = "lizard-ocr-paddleocr-vl-1.6"
DEFAULT_PLUGIN_NAME = "PaddleOCR-VL-1.6 高精度识别插件"
SOURCE_URL = "https://huggingface.co/litert-community/PaddleOCR-VL-1.6"


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def pack(args):
    model = os.path.abspath(args.model)
    if not os.path.isfile(model):
        sys.exit("model 不存在: " + model)
    model_name = os.path.basename(model)
    model_size = os.path.getsize(model)
    model_sha = sha256_file(model)
    manifest = {
        "schemaVersion": 1,
        "pluginId": args.plugin_id,
        "pluginName": args.plugin_name,
        "pluginVersion": args.version,
        "minAppVersionCode": args.min_app_version_code,
        "minAppVersionName": args.min_app_version_name,
        "runtime": "litertlm",
        "runtimeVersion": args.runtime_version,
        "modelFile": model_name,
        "modelSize": model_size,
        "modelSha256": model_sha,
        "license": "Apache-2.0",
        "sourceUrl": SOURCE_URL,
        "buildCommit": args.commit,
    }
    out = os.path.abspath(args.out)
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with zipfile.ZipFile(out, "w", compression=zipfile.ZIP_STORED, allowZip64=True) as z:
        z.writestr("manifest.json", json.dumps(manifest, ensure_ascii=False, indent=2))
        z.write(model, model_name)  # STORED，不重压缩
        if args.license_file and os.path.isfile(args.license_file):
            z.write(args.license_file, "LICENSE")
    print("OUT:", out)
    print("SIZE:", os.path.getsize(out))
    print("SHA256:", sha256_file(out))
    print("MANIFEST:", json.dumps(manifest, ensure_ascii=False))


def verify(path):
    path = os.path.abspath(path)
    with zipfile.ZipFile(path) as z:
        names = z.namelist()
        if "manifest.json" not in names:
            sys.exit("不是插件：缺少 manifest.json")
        m = json.loads(z.read("manifest.json").decode("utf-8"))
        mf = m.get("modelFile")
        if mf not in names:
            sys.exit("插件损坏：缺少模型条目 " + str(mf))
        info = z.getinfo(mf)
        h = hashlib.sha256()
        with z.open(mf) as f:
            for chunk in iter(lambda: f.read(1 << 20), b""):
                h.update(chunk)
        ok_size = info.file_size == m.get("modelSize")
        ok_hash = h.hexdigest() == m.get("modelSha256")
        print("PLUGIN_OK:", ok_size and ok_hash)
        print("size_match:", ok_size, "hash_match:", ok_hash)
        print("manifest:", json.dumps(m, ensure_ascii=False))
        if not (ok_size and ok_hash):
            sys.exit(1)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--model")
    ap.add_argument("--version", default="1.0.0")
    ap.add_argument("--min-app-version-code", type=int, default=12)
    ap.add_argument("--min-app-version-name", default="1.4.4")
    ap.add_argument("--commit", default="unknown")
    ap.add_argument("--out")
    ap.add_argument("--license-file")
    ap.add_argument("--plugin-id", default=DEFAULT_PLUGIN_ID)
    ap.add_argument("--plugin-name", default=DEFAULT_PLUGIN_NAME)
    ap.add_argument("--runtime-version", default="0.16.1")
    ap.add_argument("--verify")
    args = ap.parse_args()
    if args.verify:
        verify(args.verify); return
    if not args.model or not args.out:
        sys.exit("需要 --model 与 --out")
    pack(args)


if __name__ == "__main__":
    main()
