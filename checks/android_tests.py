"""Run Android tests on the host. A synthetic PocketDesk loopback service is optional."""
import argparse
import os
from pathlib import Path
import subprocess as sp
from tempfile import TemporaryDirectory

here = Path(__file__).resolve().parent
repo = here.parent
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--dotnet',type=Path)
p.add_argument('--fixture',type=Path)
p.add_argument('--previews',type=Path)
args = p.parse_args()
if bool(args.dotnet) != bool(args.fixture):
    p.error('Pass --dotnet and --fixture together')
jdk = Path(os.environ['JAVA_HOME']) / 'bin'
app = repo / 'build' / 'classes.jar'
libs = here / 'testlibs'
if not app.is_file() or not libs.is_dir():
    p.error('Run build.py and checks/test_deps.py first.')
with TemporaryDirectory(dir=repo/'build',prefix='tests-') as name:
    out=Path(name)
    cp=os.pathsep.join(map(str,[out,app,repo/'android/libs/*',libs/'*']))
    sp.run([jdk/'javac.exe','-J-Dfile.encoding=UTF-8','-proc:none','-encoding','UTF-8',
            '-cp',cp,'-d',str(out),*sorted(here.glob('*.java'))],check=True)
    jvm=[jdk/'java.exe','-Xmx1500m','-Dfile.encoding=UTF-8','-Djava.awt.headless=true',
         '-Duser.language=en','-Drobolectric.offline=true','-Drobolectric.usePreinstrumentedJars=false',
         '-Drobolectric.dependency.dir='+str(libs),'-Drobolectric.graphicsMode=LEGACY',
         '-Drobolectric.sqliteMode=LEGACY']
    if args.previews:
        args.previews.mkdir(exist_ok=True,parents=True)
        jvm.append('-Dtest.previews='+str(args.previews.resolve()))
    if args.dotnet:
        jvm.extend(['-Dtest.dotnet='+str(args.dotnet.resolve(strict=True)),
                    '-Dtest.loopback='+str(args.fixture.resolve(strict=True))])
    else:
        print('No synthetic host supplied. Skipping three PC integration cases.',flush=True)
    jvm.extend(['-cp',cp,'org.junit.runner.JUnitCore','app.homebound.EntryTest',
                'app.homebound.VoiceTest','app.homebound.RecoveryTest','com.yu.pocket.PocketDeskTest'])
    sp.run(jvm,check=True,cwd=out)
