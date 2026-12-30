"""Build SayLess locally with JDK 17, Android platform 34 and Build Tools 34.0.0."""
from pathlib import Path
import os, re, subprocess, zipfile, tempfile, hashlib
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent
ANDROID = ROOT / 'android'
BUILD = ROOT / 'build'
SDK = Path(os.environ.get('ANDROID_HOME') or os.environ['ANDROID_SDK_ROOT'])
JDK = Path(os.environ['JAVA_HOME'])
BT = SDK / 'build-tools/34.0.0'
PLATFORM = SDK / 'platforms/android-34/android.jar'
TOOL = JDK / 'bin'
JAVA = TOOL / 'java.exe'
SIGN = BT / 'lib/apksigner.jar'
VERSION = ET.parse(ANDROID / 'AndroidManifest.xml').getroot().get('{http://schemas.android.com/apk/res/android}versionName')
OUTPUT = BUILD / ('SayLess-' + VERSION + '.apk')
ALIGNED = BUILD / ('SayLess-' + VERSION + '-unsigned.apk')
NS = 'http://schemas.android.com/apk/res/android'

def run(*args, stdin=None, verbose=False):
    p = subprocess.run([str(x) for x in args], cwd=ROOT, input=stdin,
                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=300)
    body = p.stdout.decode('utf-8','replace')
    if stdin is not None and p.returncode:
        raise RuntimeError('Signing failed. Check keystore and local signing settings.')
    if p.returncode or verbose:
        print(body[-18000:])
    if p.returncode:
        raise RuntimeError(Path(args[0]).name + ' failed, code ' + str(p.returncode))
    return body

def files(root,pattern='*'):
    return sorted(f for f in root.rglob(pattern) if f.is_file())

def compile_app():
    from restore_assets import ENTRIES
    missing = [n for n in ENTRIES if not (ANDROID / n).is_file()]
    if missing:
        raise FileNotFoundError('Run python restore_assets.py first. Missing asset: ' + missing[0])
    BUILD.mkdir(exist_ok=True)
    for f in (PLATFORM, JAVA, BT/'aapt2.exe', BT/'lib/d8.jar',BT/'zipalign.exe'):
        if not f.exists():raise FileNotFoundError(f)
    # A fresh directory avoids stale classes or resources when rebuilding an update.
    with tempfile.TemporaryDirectory(dir=BUILD,prefix='stage-') as name:
        d=Path(name)
        obj=d/'obj'
        obj.mkdir()
        dex=d/'dex'
        dex.mkdir()
        gen=d/'gen'
        gen.mkdir()
        base=d/'base.apk'
        run(BT/'aapt2.exe', 'compile','--dir',ANDROID/'res','-o',d/'res.zip')
        run(BT/'aapt2.exe','link','-o',base,'-I',PLATFORM,'--manifest',
            ANDROID/'AndroidManifest.xml','--java',gen,d/'res.zip')
        jars=files(ANDROID/'libs','*.jar')
        sources=files(ANDROID/'src','*.java')+files(gen,'*.java')
        pathlist=d/'sources.txt'
        pathlist.write_text(''.join('"'+f.as_posix()+'"\n' for f in sources),'utf-8')
        print('Java',len(sources),'sources,',len(jars),'local libraries',flush=True)
        run(TOOL/'javac.exe','-J-Dfile.encoding=UTF-8','-J-Duser.language=en',
            '-encoding','UTF-8','-proc:none','-source','8','-target','8','-Xlint:-options',
            '-bootclasspath',os.pathsep.join(map(str,[PLATFORM,BT/'core-lambda-stubs.jar'])),
            '-classpath',os.pathsep.join(map(str,jars)),'-d',obj,'@'+str(pathlist))
        run(TOOL/'jar.exe','cf',d/'classes.jar','-C',obj,'.')
        print('D8 for API 24+',flush=True)
        run(JAVA,'-Xmx1200m','-cp',BT/'lib/d8.jar','com.android.tools.r8.D8',
            '--release','--lib',PLATFORM,'--min-api','24','--output',dex,d/'classes.jar',*jars,verbose=True)
        assert (dex/'classes.dex').exists()
        # Windows aapt2 may use backslashes with -A. Use explicit portable APK names.
        with zipfile.ZipFile(base,'a',compression=zipfile.ZIP_DEFLATED) as z:
            seen=set(z.namelist())
            def put(path,entry,mode=zipfile.ZIP_DEFLATED):
                if entry in seen or '\\' in entry: raise ValueError(entry)
                seen.add(entry)
                z.write(path,entry,compress_type=mode)
            for path in files(dex,'*.dex'):put(path,path.name)
            for folder in (ROOT/'web',ANDROID/'assets'):
                for path in files(folder):
                    put(path,'assets/'+path.relative_to(folder).as_posix())
            for path in files(ANDROID/'lib','*.so'):
                put(path,path.relative_to(ANDROID).as_posix(),zipfile.ZIP_STORED)
            with zipfile.ZipFile(next(p for p in jars if p.name.startswith('okhttp-'))) as lib:
                for file in ('publicsuffixes.gz','NOTICE'):
                    k='okhttp3/internal/publicsuffix/'+file
                    z.writestr(k,lib.read(k))
        run(BT/'zipalign.exe','-p','-f','4',base,d/'aligned.apk')
        run(BT/'zipalign.exe','-p','-c','4',d/'aligned.apk')
        (d/'classes.jar').replace(BUILD/'classes.jar')
        (d/'aligned.apk').replace(ALIGNED)
    print(ALIGNED.name,ALIGNED.stat().st_size,flush=True)
    return ALIGNED

def certificate(apk):
    out=run(JAVA,'-jar',SIGN,'verify','--verbose','--print-certs',apk)
    match=re.search(r'Signer #1 certificate SHA-256 digest:\s*([0-9a-f]{64})',out)
    if not match: raise RuntimeError('Cannot identify signing certificate')
    return match.group(1)

def sign(store,store_pass,key_pass,reference=None):
    if not store or not store_pass or not key_pass:raise RuntimeError('Missing signing material')
    with tempfile.TemporaryDirectory(dir=BUILD,prefix='sign-') as name:
        target=Path(name)/'signed.apk'
        run(JAVA,'-jar',SIGN,'sign','--ks',store,'--ks-pass','stdin','--key-pass','stdin',
            '--v1-signing-enabled','true','--v2-signing-enabled','true','--v3-signing-enabled','true',
            '--v4-signing-enabled','false','--out',target,ALIGNED,
            stdin=(store_pass+'\n'+key_pass+'\n').encode())
        sig=certificate(target)
        if reference and certificate(reference)!=sig:
            raise RuntimeError('Signer mismatch. Refusing to produce an update.')
        run(BT/'zipalign.exe','-p','-c','4',target)
        target.replace(OUTPUT)
    print(OUTPUT.name, OUTPUT.stat().st_size,hashlib.sha256(OUTPUT.read_bytes()).hexdigest())

if __name__=='__main__':
    store=os.environ.pop('SAYLESS_KEYSTORE',None)
    sp=os.environ.pop('SAYLESS_STORE_PASS',None)
    kp=os.environ.pop('SAYLESS_KEY_PASS',sp)
    compile_app()
    if store:sign(store,sp,kp,os.environ.get('SAYLESS_REFERENCE_APK'))


