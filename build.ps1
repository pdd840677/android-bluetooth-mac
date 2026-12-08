# 蓝牙MAC（简化版）APK 构建脚本 — 便携工具链，含 aidl 编译
param(
    [string]$OutApk = "",
    [switch]$SkipSign
)

$ErrorActionPreference = 'Stop'

$proj = Split-Path -Parent $MyInvocation.MyCommand.Path
$tool = 'C:\Users\Administrator\AppData\Local\Doubao\User Data\Default\.doubao\agent_mode\workspace\.toolchain'
$jre  = 'C:\Program Files (x86)\CNPrintTool\jre'
$java = Join-Path $jre 'bin\java.exe'
$java17 = Join-Path $tool 'jre\jdk-17.0.21.1+2-jre\bin\java.exe'
$bt   = Join-Path $tool 'bt\android-14'
$androidJar = Join-Path $tool 'plat\android-13\android.jar'
$ecj  = Join-Path $tool 'ecj-4.6.1.jar'
$aapt2 = Join-Path $bt 'aapt2.exe'
$aidl = Join-Path $bt 'aidl.exe'

# aapt2 / aidl 不认中文路径，先复制到纯英文目录
$work = 'C:\btmac2_build'
Remove-Item $work -Recurse -Force -ErrorAction Ignore
New-Item -ItemType Directory -Force -Path $work | Out-Null
Copy-Item -LiteralPath (Join-Path $proj 'res') -Destination (Join-Path $work 'res') -Recurse -Force
Copy-Item -LiteralPath (Join-Path $proj 'src') -Destination (Join-Path $work 'src') -Recurse -Force
Copy-Item -LiteralPath (Join-Path $proj 'aidl') -Destination (Join-Path $work 'aidl') -Recurse -Force
Copy-Item -LiteralPath (Join-Path $proj 'AndroidManifest.xml') -Destination (Join-Path $work 'AndroidManifest.xml') -Force
Copy-Item -LiteralPath (Join-Path $proj 'release.keystore') -Destination (Join-Path $work 'release.keystore') -Force

$build = Join-Path $work 'build'
New-Item -ItemType Directory -Force -Path "$build\classes", "$build\dex" | Out-Null

Write-Host '[1/7] 编译资源 aapt2 compile'
& $aapt2 compile --dir (Join-Path $work 'res') -o "$build\res.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile 失败' }

Write-Host '[2/7] 链接资源 aapt2 link'
& $aapt2 link -o "$build\base.apk" -I $androidJar `
    --manifest (Join-Path $work 'AndroidManifest.xml') `
    --min-sdk-version 19 --target-sdk-version 33 `
    --version-code 1 --version-name 1.0 `
    --java "$build\gen" `
    --auto-add-overlay "$build\res.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link 失败' }

Write-Host '[3/7] 编译 AIDL'
New-Item -ItemType Directory -Force -Path "$build\aidlgen" | Out-Null
$aidlFiles = Get-ChildItem (Join-Path $work 'aidl') -Recurse -Filter *.aidl | ForEach-Object { $_.FullName }
foreach ($f in $aidlFiles) {
    & $aidl --lang=java "-I$androidJar" "-I$(Join-Path $work 'aidl')" "-o$($build)\aidlgen" $f
    if ($LASTEXITCODE -ne 0) { throw "aidl 编译失败: $f" }
}

Write-Host '[4/7] 编译 Java  ecj'
$srcs = @()
$srcs += (Get-ChildItem (Join-Path $work 'src') -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$srcs += (Get-ChildItem "$build\gen" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$srcs += (Get-ChildItem "$build\aidlgen" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
& $java -cp $ecj org.eclipse.jdt.internal.compiler.batch.Main `
    -source 1.8 -target 1.8 -nowarn `
    -bootclasspath $androidJar `
    -d "$build\classes" @srcs
if ($LASTEXITCODE -ne 0) { throw 'javac(ecj) 编译失败' }

Write-Host '[5/7] 转换 dex  d8'
$classes = Get-ChildItem "$build\classes" -Recurse -Filter *.class | ForEach-Object { $_.FullName }
& $java17 -cp (Join-Path $bt 'lib\d8.jar') com.android.tools.r8.D8 `
    --min-api 19 --lib $androidJar --output "$build\dex" @classes
if ($LASTEXITCODE -ne 0) { throw 'd8 失败' }

Write-Host '[6/7] 打包 dex + zipalign'
$unsigned = "$build\unsigned.apk"
Copy-Item "$build\base.apk" $unsigned -Force
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($unsigned, 'Update')
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
    $zip, "$build\dex\classes.dex", 'classes.dex',
    [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
$zip.Dispose()

$aligned = "$build\aligned.apk"
& (Join-Path $bt 'zipalign.exe') -f -p 4 $unsigned $aligned
if ($LASTEXITCODE -ne 0) { throw 'zipalign 失败' }

if ($SkipSign) { Write-Host "跳过签名: $aligned"; return }

Write-Host '[7/7] 签名 apksigner'
if ([string]::IsNullOrWhiteSpace($OutApk)) { $OutApk = Join-Path $proj '蓝牙MAC.apk' }

& $java17 -jar (Join-Path $bt 'lib\apksigner.jar') sign `
    --ks (Join-Path $work 'release.keystore') --ks-pass pass:123456 --key-pass pass:123456 `
    --min-sdk-version 19 --v1-signing-enabled true --v2-signing-enabled true `
    --out $OutApk $aligned
if ($LASTEXITCODE -ne 0) { throw 'apksigner 签名失败' }

& $java17 -jar (Join-Path $bt 'lib\apksigner.jar') verify --print-certs $OutApk
Write-Host ("完成: {0}  ({1:N1} KB)" -f $OutApk, ((Get-Item $OutApk).Length / 1KB))