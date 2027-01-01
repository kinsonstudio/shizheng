"""Rebuild the standalone CLI with JDK 17, Android SDK 37.0 and pinned D8."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
TARGET = ROOT / 'app/src/main/assets/engine/newpipe.jar'
LOCK = json.loads((HERE / 'dependencies.json').read_text(encoding='utf-8'))


def check(file, digest):
    if hashlib.sha256(file.read_bytes()).hexdigest() != digest:
        raise ValueError(f'Unexpected SHA-256 for {file}')


def build(cache, sdk, verify, offline):
    tool = cache / 'r8.jar'
    jars = cache / 'jars'
    jars.mkdir(parents=True,exist_ok=True)
    for name,data in LOCK.items():
        file = tool if name == 'r8.jar' else jars / name
        if not file.exists():
            if offline:
                raise FileNotFoundError(file)
            with tempfile.TemporaryDirectory(dir=cache) as folder:
                temp = Path(folder)/name
                subprocess.run(['curl','--proto','=https','--proto-redir','=https','--retry','2',
                                '-fLsS',data['url'],'-o',str(temp)],check=True)
                check(temp, data['sha256'])
                temp.replace(file)
        check(file,data['sha256'])
        if file != tool:
            check(HERE/'sources'/(file.stem+'-sources.jar'),data['sourceSha256'])
    libs = [str(jars/name) for name in sorted(LOCK) if name != 'r8.jar']
    cp = os.pathsep.join(libs)
    platform = sdk / 'platforms/android-37.0/android.jar'
    if not platform.exists():
        raise FileNotFoundError(platform)
    with tempfile.TemporaryDirectory() as folder:
        tmp = Path(folder)
        def run(*args,**kwargs):
            subprocess.run(args,check=True,cwd=tmp,**kwargs)
        for path in ['main','test']:
            (tmp/path).mkdir()
        run('javac','--release','17','-encoding','UTF-8','-proc:none','-classpath',cp,
            '-d','main',str(HERE/'PublicResolver.java'))
        run('jar','cf','runner.jar','-C','main','.')
        run('javac','--release','17','-encoding','UTF-8','-proc:none','-classpath','main'+os.pathsep+cp,
            '-d','test',str(HERE/'ResolverTest.java'))
        with (tmp/'sample.json').open('wb') as output:
            run('java','-cp',os.pathsep.join(['test','main',cp]),'xyz.kinsonstudio.resolver.ResolverTest',stdout=output)
        run(sys.executable,'-IBS',str(HERE.parent/'test_public_resolver.py'),
            env=dict(os.environ,NEWPIPE_FIXTURE=str(tmp/'sample.json')))
        run('java','-XX:ActiveProcessorCount=3','-Xmx1000m','-cp',str(tool),'com.android.tools.r8.D8',
            '--min-api','29','--lib',str(platform),'--release','--output','newpipe.jar','runner.jar',*libs)
        archive=tmp/'newpipe.jar'
        with zipfile.ZipFile(archive) as z:
            if z.namelist()!=['classes.dex'] or b'Lxyz/kinsonstudio/resolver/PublicResolver;' not in z.read('classes.dex'):
                raise ValueError('Expected a single dex file with a CLI entry point')
        if verify:
            check(TARGET, hashlib.sha256(archive.read_bytes()).hexdigest())
        else:
            shutil.copyfile(archive,TARGET)
        print('Verified' if verify else 'Built', TARGET, hashlib.sha256(TARGET.read_bytes()).hexdigest())


if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('--cache',type=Path,default=HERE/'build')
    p.add_argument('--sdk',type=Path,default=os.getenv('ANDROID_HOME', str(Path.home()/'Library/Android/sdk')))
    p.add_argument('--verify',action='store_true')
    p.add_argument('--offline',action='store_true')
    args=p.parse_args()
    build(args.cache.resolve(),args.sdk.resolve(),args.verify,args.offline)
