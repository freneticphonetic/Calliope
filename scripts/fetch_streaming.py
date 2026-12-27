#!/usr/bin/env python3
"""Restore StoryShelf's pinned incremental Kokoro model; build-time network only."""
import hashlib,json,urllib.request,os
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
lock=json.loads((ROOT/'streaming-model.lock.json').read_text())
target=ROOT/'app/src/main/assets/streaming/kokoro_int8_gpu_fp16.litertlm'
def valid(p):
    if not p.is_file() or p.stat().st_size!=lock['model_size']: return False
    h=hashlib.sha256()
    with p.open('rb') as f:
        for b in iter(lambda:f.read(1048576),b''): h.update(b)
    return h.hexdigest()==lock['model_sha256']
if not valid(target):
    target.parent.mkdir(parents=True,exist_ok=True)
    stage=target.with_suffix('.part')
    try:
        with urllib.request.urlopen(lock['model_url'],timeout=120) as src,stage.open('wb') as dst:
            while b:=src.read(1048576): dst.write(b)
        if not valid(stage): raise RuntimeError('Streaming model integrity check failed')
        os.replace(stage,target)
    finally: stage.unlink(missing_ok=True)
print('Verified incremental Kokoro model')
