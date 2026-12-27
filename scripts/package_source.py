#!/usr/bin/env python3
"""Create the compact, rebuildable source handoff without local/private files."""
from pathlib import Path
import zipfile,argparse
ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser();p.add_argument('output');a=p.parse_args()
output=Path(a.output).resolve();output.parent.mkdir(parents=True,exist_ok=True)
blocked={'build','.gradle','.kotlin','.git','.signing','__pycache__'}
with zipfile.ZipFile(output,'w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
    for f in sorted(ROOT.rglob('*')):
        if not f.is_file():continue
        rel=f.relative_to(ROOT)
        if any(x in blocked for x in rel.parts):continue
        if f.name in {'local.properties'} or f.suffix in {'.keystore','.p12','.jks','.wav','.part'}:continue
        if rel.parts[:5] in [('app','src','main','assets','voice'),('app','src','main','assets','matcha'),('app','src','main','assets','streaming')]:continue
        z.write(f,Path('calliope-tts')/rel)
with zipfile.ZipFile(output) as z:
    assert z.testzip() is None
    assert not any(n.endswith(('.keystore','.p12','.jks')) or '/build/' in n for n in z.namelist())
print(output.name,output.stat().st_size)
