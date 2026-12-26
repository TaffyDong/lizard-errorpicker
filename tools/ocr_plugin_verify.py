#!/usr/bin/env python3
"""校验 .locrp 高精度 OCR 插件包（等价于 ocr_plugin_pack.py --verify）。"""
import sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from ocr_plugin_pack import verify

if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit("用法: python3 tools/ocr_plugin_verify.py <plugin.locrp>")
    verify(sys.argv[1])
