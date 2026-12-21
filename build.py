"""Build a generic release; signing credentials must be supplied locally."""
from pathlib import Path
import os, shutil, subprocess, zipfile, re
ROOT=Path(__file__).resolve().parent
SDK=Path(os.environ['ANDROID_HOME']);JDK=Path(os.environ['JAVA_HOME'])/'bin'
BT=SDK/'build-tools/36.1.0';ANDROID=SDK/'platforms/android-36/android.jar';BUILD=ROOT/'build'
EXE='.exe' if os.name=='nt' else ''
def run(*args,**kwargs):subprocess.run([str(a) for a in args],check=True,**kwargs)
def main():
    if BUILD.exists():
        assert BUILD.resolve().parent==ROOT and BUILD.name=='build'
        shutil.rmtree(BUILD)
    (BUILD/'classes').mkdir(parents=True);(BUILD/'dex').mkdir();(ROOT/'dist').mkdir(exist_ok=True)
    run(BT/('aapt2'+EXE),'compile','--dir',ROOT/'android/res','-o',BUILD/'res.zip')
    run(BT/('aapt2'+EXE),'link','-I',ANDROID,'--manifest',ROOT/'android/AndroidManifest.xml','-A',ROOT/'android/assets','-o',BUILD/'unsigned.apk',BUILD/'res.zip')
    libraries=sorted((ROOT/'android/libs').glob('*.jar'))
    run(JDK/('javac'+EXE),'-encoding','UTF-8','-source','8','-target','8','-bootclasspath',str(ANDROID)+os.pathsep+str(BT/'core-lambda-stubs.jar'),'-classpath',os.pathsep.join(map(str,libraries)),'-d',BUILD/'classes',*sorted((ROOT/'android/src').rglob('*.java')))
    run(JDK/('java'+EXE),'-cp',BT/'lib/d8.jar','com.android.tools.r8.D8','--lib',ANDROID,'--min-api','26','--output',BUILD/'dex',*sorted((BUILD/'classes').rglob('*.class')),*libraries)
    with zipfile.ZipFile(BUILD/'unsigned.apk','a',zipfile.ZIP_DEFLATED) as apk:
        for dex in (BUILD/'dex').glob('*.dex'):apk.write(dex,dex.name)
    run(BT/('zipalign'+EXE),'-f','4',BUILD/'unsigned.apk',BUILD/'aligned.apk')
    run(JDK/('java'+EXE),'-jar',BT/'lib/apksigner.jar','sign','--ks',os.environ['ORBITA_KEYSTORE'],'--ks-pass','env:ORBITA_KEYSTORE_PASSWORD','--ks-key-alias','pc-remote','--out',ROOT/'dist/Orbita.apk',BUILD/'aligned.apk')
    run(JDK/('java'+EXE),'-jar',BT/'lib/apksigner.jar','verify','--verbose',ROOT/'dist/Orbita.apk')
if __name__=='__main__':main()
