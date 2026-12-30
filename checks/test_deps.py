"""Download test-only dependencies into the private working directory."""
import io, urllib.request as net, zipfile, time, concurrent.futures as cf
from pathlib import Path
from xml.etree import ElementTree as ET
import hashlib, sys
here=Path(__file__).parent
deps=here/'testlibs'
deps.mkdir(exist_ok=True)
central="https://repo.maven.apache.org/maven2/"
google="https://dl.google.com/dl/android/maven2/"
def download(url):
    for i in range(3):
        try:
            with net.urlopen(url,timeout=65) as f:
                data=f.read()
                if f.status!=200 or (f.getheader("Content-Length") and len(data)!=int(f.getheader("Content-Length"))):raise ValueError((len(data),f.status))
            return data
        except Exception:
            if i==2:raise
            time.sleep(i+1)

def get(row):
    g,n,v,t=row
    f=deps/(n+'-'+v+'.jar')
    if f.exists():return
    prefix=google if g.startswith('androidx') else central
    rel=g.replace('.','/')+'/'+n+'/'+v+'/'+n+'-'+v+'.'+t
    try:
        data=download(prefix+rel)
        checksum=download(prefix+rel+'.sha1').decode().strip().split()[0]
        if hashlib.sha1(data).hexdigest()!=checksum: raise ValueError('repository checksum mismatch')
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            if t=='aar':data=z.read('classes.jar')
            else:assert 'META-INF/MANIFEST.MF' in z.namelist() or len(z.namelist())>1
        f.write_bytes(data)
        print(f.name,len(data),flush=True)
    except Exception as e:
        print('ERROR',n,v,repr(e),flush=True)
        raise
def pom(a):
    version="4.14.1"
    root=ET.fromstring(download(central+'org/robolectric/'+a+'/'+version+'/'+a+'-'+version+'.pom'))
    return {(q.findtext('{*}groupId'),q.findtext('{*}artifactId'),q.findtext('{*}version'),q.findtext('{*}type') or 'jar') for q in root.findall('./{*}dependencies/{*}dependency') if q.findtext('{*}scope') not in ('test','provided')}
if __name__=='__main__':
    stub=('org.robolectric','android-all','14-robolectric-10818077','jar')
    other=[('junit','junit','4.13.2','jar'),('org.hamcrest','hamcrest-core','1.3','jar'),('com.google.guava','failureaccess','1.0.2','jar'),('org.ow2.asm','asm-commons','9.7.1','jar'),('org.ow2.asm','asm-tree','9.7.1','jar'),('org.ow2.asm','asm-analysis','9.7.1','jar'),('org.ow2.asm','asm-util','9.7.1','jar')]
    with cf.ThreadPoolExecutor(5) as pool:
        initial=pool.submit(get,stub)
        next_sdk=pool.submit(get,('org.robolectric','android-all','15-robolectric-12650502','jar'))
        mods='robolectric annotations junit pluginapi resources sandbox utils utils-reflector plugins-maven-dependency-resolver shadows-framework shadowapi nativeruntime'.split()
        jars=set(other)|{('org.robolectric',n,'4.14.1','jar') for n in mods}
        for values in pool.map(pom,mods):
            jars.update(values)
        list(pool.map(get,sorted(jars)))
        initial.result()
        next_sdk.result()

