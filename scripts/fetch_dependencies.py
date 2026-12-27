#!/usr/bin/env python3
"""Restore exact model/native dependencies, with SHA-256 verification."""
import hashlib, json, shutil, tarfile, tempfile, urllib.request
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
LOCK = json.loads((ROOT / 'dependencies.lock.json').read_text())
def digest(p):
    h=hashlib.sha256()
    with p.open('rb') as f:
        for b in iter(lambda:f.read(1024*1024), b''): h.update(b)
    return h.hexdigest()
def download(item, destination):
    if destination.exists() and digest(destination)==item['sha256']: return
    destination.parent.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory() as directory:
        stage=Path(directory)/'download'
        print('Downloading',item['url'],flush=True)
        with urllib.request.urlopen(item['url']) as response,stage.open('wb') as output: shutil.copyfileobj(response,output)
        if digest(stage)!=item['sha256']: raise RuntimeError('Downloaded bytes differ from this build. Upstream may have replaced the asset. Refusing to install an unverified dependency.')
        shutil.copyfile(stage,destination)
custom=ROOT/'app/libs/calliope-sherpa-1.12.14.aar'
if not custom.exists() or digest(custom)!=LOCK['custom_runtime_sha256']:
    raise RuntimeError('The source bundle includes the custom AAR. Restore it, or run scripts/build_native.py to rebuild it.')
voice=ROOT/'app/src/main/assets/voice'
if not all((voice/name).is_file() and digest(voice/name)==sha for name,sha in LOCK['model_files'].items()):
    with tempfile.TemporaryDirectory() as directory:
        archive=Path(directory)/'model.tar.bz2'; download(LOCK['model'],archive)
        assets=ROOT/'app/src/main/assets/voice'
        # Extract only known files. Never extract archive paths or links directly.
        expected_files=LOCK['model_files']
        found=set()
        # Streaming extraction: a random seek in a bzip2 tar can decompress the entire
        # model repeatedly for each dictionary entry.
        with tarfile.open(archive, mode='r|bz2') as tar:
            prefix='kokoro-multi-lang-v1_0/'
            for member in tar:
                if not member.name.startswith(prefix): continue
                relative=member.name[len(prefix):]
                if relative not in expected_files: continue
                if not member.isfile(): raise RuntimeError('Unexpected non-file member')
                target=assets/relative
                target.parent.mkdir(parents=True,exist_ok=True)
                with tar.extractfile(member) as source,target.open('wb') as output: shutil.copyfileobj(source,output)
                if digest(target)!=expected_files[relative]: raise RuntimeError('Model file failed hash check: '+relative)
                found.add(relative)
        if found != set(expected_files): raise RuntimeError('Missing model files: '+str(set(expected_files)-found))
print('Verified native runtime and model assets.')

import gzip
assets=ROOT/'app/src/main/assets/matcha';assets.mkdir(parents=True,exist_ok=True)
for name,expected in LOCK['matcha']['archive_files'].items():
    target=assets/name
    url='https://huggingface.co/'+LOCK['matcha']['repository']+'/resolve/'+LOCK['matcha']['revision']+'/'+name
    if name=='g2p_dict.txt.gz':
        with tempfile.TemporaryDirectory() as directory:
            packed=Path(directory)/name;download({'url':url,'sha256':expected},packed)
            with gzip.open(packed,'rb') as source,(assets/'g2p_dict.txt').open('wb') as output:shutil.copyfileobj(source,output)
    else:download({'url':url,'sha256':expected},target)
for name,expected in LOCK['matcha']['files'].items():
    assert digest(assets/name)==expected, name
print('Verified original and Matcha models and custom runtime.')
