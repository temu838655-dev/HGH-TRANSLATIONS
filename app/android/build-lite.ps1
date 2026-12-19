$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$bt="$env:ANDROID_HOME\build-tools\36.0.0"
$jar="$env:ANDROID_HOME\platforms\android-37.0\android.jar"
$env:Path="$env:JAVA_HOME\bin;$bt;$env:Path"
function Assert-BuildStep { if($LASTEXITCODE -ne 0){throw "SDK error $LASTEXITCODE"} }
New-Item -Type Directory -Force build/lite/classes | Out-Null
$src=Get-Content src/main/java/vn/hgh/Main.java -Raw -Encoding UTF8
$src=$src.Remove($src.IndexOf('  Button lab='),$src.IndexOf('  voice=new')-$src.IndexOf('  Button lab='))
$start=$src.IndexOf(' static {')
$end=$src.IndexOf(' TextView result')
$lite=@'
 static int port(boolean v){return v?9302:987;}
 static String search(boolean v){return "SRCH * HTTP/1.1\ndevice-discovery-protocol-version:"+(v?"00030010":"00020020")+"\n";}
 static int status(String s){
  if(!s.contains("host-id:"))return 0;
  return s.startsWith("HTTP/1.1 200 ")?200:s.startsWith("HTTP/1.1 620 ")?620:0;
 }
'@
[IO.File]::WriteAllText("$PSScriptRoot/build/lite/Main.java",$src.Remove($start,$end-$start).Insert($start,$lite))
[xml]$m=Get-Content src/main/AndroidManifest.xml -Raw
$m.manifest.SetAttribute("package","vn.hgh.translations")
$null=$m.manifest.application.RemoveChild($m.manifest.application.activity[0])
$null=$m.manifest.application.RemoveChild($m.manifest.application.activity[0])
$null=$m.manifest.application.RemoveChild($m.manifest.application.activity[0])
$m.manifest.application.activity.SetAttribute("name","http://schemas.android.com/apk/res/android","vn.hgh.Main")
$m.Save("$PSScriptRoot/build/lite/AndroidManifest.xml")
Set-Location build/lite
javac -encoding UTF-8 -source 8 -target 8 -classpath $jar -d classes Main.java
Assert-BuildStep
jar cf code.jar -C classes .
Assert-BuildStep
d8.bat --min-api 26 --lib $jar --output . code.jar
Assert-BuildStep
aapt2 link -I $jar --manifest AndroidManifest.xml --min-sdk-version 26 --target-sdk-version 35 --version-code 1 --version-name 0.1 -o shell.apk
Assert-BuildStep
jar uf shell.apk classes.dex
Assert-BuildStep
zipalign -f 4 shell.apk aligned.apk
Assert-BuildStep
if(!(Test-Path debug.jks)){keytool -genkeypair -keystore debug.jks -storepass android -keypass android -alias androiddebugkey -keyalg RSA -validity 365 -dname "CN=Android Debug"}
Assert-BuildStep
apksigner.bat sign --ks debug.jks --ks-pass pass:android --out HGH.apk aligned.apk
Assert-BuildStep
apksigner.bat verify --verbose HGH.apk
Assert-BuildStep
