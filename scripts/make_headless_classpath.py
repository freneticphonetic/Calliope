#!/usr/bin/env python3
"""Copy production DEX unchanged into a tiny app_process classpath archive."""
import argparse,hashlib,json,zipfile
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('apk',type=Path);p.add_argument('output',type=Path);args=p.parse_args()
assert args.apk.resolve()!=args.output.resolve(),'Choose a separate output archive'
hashes={}
with zipfile.ZipFile(args.apk) as src,zipfile.ZipFile(args.output,'w',zipfile.ZIP_DEFLATED) as dst:
 for name in src.namelist():
  if name.startswith('classes') and name.endswith('.dex'):
   data=src.read(name);hashes[name]=hashlib.sha256(data).hexdigest();dst.writestr(name,data)
assert hashes,'APK contains no DEX files'
with zipfile.ZipFile(args.output) as dst:
 assert {n:hashlib.sha256(dst.read(n)).hexdigest() for n in dst.namelist()}==hashes
print(json.dumps({'source_apk':str(args.apk),'classpath':str(args.output),'unchanged_dex_sha256':hashes},indent=2))
