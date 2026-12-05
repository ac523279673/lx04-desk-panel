param(
    [Parameter(Mandatory = $true)][string]$AndroidJar,
    [Parameter(Mandatory = $true)][string]$BuildTools,
    [Parameter(Mandatory = $true)][string]$KeyPk8,
    [Parameter(Mandatory = $true)][string]$CertPem,
    [string]$OutApk = "",
    [int]$VersionCode = 1,
    [string]$VersionName = "1.0"
)

$ErrorActionPreference = "Stop"
$root = $PSScriptRoot
if (-not $OutApk) { $OutApk = Join-Path $root "lx04-autobright.apk" }

foreach ($p in @($AndroidJar, (Join-Path $BuildTools "aapt2.exe"), (Join-Path $BuildTools "zipalign.exe"),
                    (Join-Path $BuildTools "apksigner.bat"), $KeyPk8, $CertPem)) {
    if (-not (Test-Path -LiteralPath $p)) { throw "找不到: $p" }
}

$classes = Join-Path $root "build\classes"
$dexout  = Join-Path $root "build\dex"
Remove-Item (Join-Path $root "build") -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $classes, $dexout | Out-Null

$srcs = Get-ChildItem (Join-Path $root "src") -Recurse -Filter *.java | ForEach-Object { $_.FullName }

Write-Host "[1/6] javac"
& javac -encoding UTF-8 -source 8 -target 8 -nowarn -classpath $AndroidJar -d $classes @srcs
if ($LASTEXITCODE -ne 0) { throw "javac 失败" }

Write-Host "[2/6] d8"
$classFiles = Get-ChildItem $classes -Recurse -Filter *.class | ForEach-Object { $_.FullName }
& (Join-Path $BuildTools "d8.bat") --lib $AndroidJar --min-api 26 --output $dexout @classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 失败" }

Write-Host "[3/6] aapt2 link"
$base = Join-Path $root "build\base.apk"
& (Join-Path $BuildTools "aapt2.exe") link -o $base `
    --manifest (Join-Path $root "AndroidManifest.xml") -I $AndroidJar `
    --min-sdk-version 26 --target-sdk-version 27 `
    --version-code $VersionCode --version-name $VersionName
if ($LASTEXITCODE -ne 0) { throw "aapt2 失败" }

Write-Host "[4/6] 塞入 classes.dex"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($base, 'Update')
try {
    $entry = $zip.CreateEntry('classes.dex', [System.IO.Compression.CompressionLevel]::Optimal)
    $s = $entry.Open()
    $bytes = [IO.File]::ReadAllBytes((Join-Path $dexout "classes.dex"))
    $s.Write($bytes, 0, $bytes.Length)
    $s.Dispose()
} finally { $zip.Dispose() }

Write-Host "[5/6] zipalign"
$aligned = Join-Path $root "build\aligned.apk"
& (Join-Path $BuildTools "zipalign.exe") -f 4 $base $aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign 失败" }

Write-Host "[6/6] apksigner"
& (Join-Path $BuildTools "apksigner.bat") sign --key $KeyPk8 --cert $CertPem `
    --min-sdk-version 26 --out $OutApk $aligned
if ($LASTEXITCODE -ne 0) { throw "签名失败" }

"OK -> $OutApk ($((Get-Item -LiteralPath $OutApk).Length) bytes)"
