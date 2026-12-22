param(
    [string]$Destination = "dist",
    [switch]$Offline
)
$ErrorActionPreference = "Stop"
Set-Location -LiteralPath $PSScriptRoot
if (-not $env:JAVA_HOME) { throw "Set JAVA_HOME to JDK 27" }
$java = Join-Path $env:JAVA_HOME 'bin/java.exe'
$jpackage = Join-Path $env:JAVA_HOME 'bin/jpackage.exe'
if ((& $java --version | Select-Object -First 1) -notmatch '\b27[. ]') { throw 'Use JDK 27' }
if (Test-Path -LiteralPath $Destination) { throw "Choose a new -Destination. Already exists: $Destination" }
$dist = (New-Item -ItemType Directory -Path $Destination).FullName
$work = Join-Path $PSScriptRoot ("target/build-" + [guid]::NewGuid().ToString("N"))
$jar = "AReceiptPlease.jar"
function Build-ReceiptPackage([string]$Fx, [string]$Folder) {
    $options = @("-q", "-Djavafx.version=$Fx", "-Dmaven.jar.forceCreation=true", "package")
    if ($Offline) { $options = @("-o") + $options }
    & mvn @options
    if ($LASTEXITCODE -ne 0) { throw 'Maven package failed' }
    $lib = New-Item -Path (Join-Path $Folder 'lib') -ItemType Directory -Force
    Copy-Item -LiteralPath "target/$jar" -Destination $Folder
    Get-ChildItem -Path target/lib -Filter '*.jar' | Where-Object {
        $_.Name -notlike 'javafx-*' -or $_.Name -like "javafx-*-$Fx.jar" -or $_.Name -like "javafx-*-$Fx-win.jar"
    } | Copy-Item -Destination $lib.FullName
    foreach ($item in @("assets","wallpaper","music pack")) {
        Copy-Item -LiteralPath $item -Destination $Folder -Recurse
    }
    Copy-Item -LiteralPath "src/main/resources/fonts/OFL.txt" -Destination $Folder
}
Build-ReceiptPackage "21.0.5" (Join-Path $dist 'portable')
Build-ReceiptPackage "27.0.1.1" $work
& $jpackage --type app-image --name ReceiptPlease --app-version 1.0.0 --icon "assets/app-icon.ico" --input $work --dest $dist --main-jar $jar --main-class kz.iitu.banker.Launcher --java-options "--enable-native-access=ALL-UNNAMED" --add-modules "java.se,jdk.unsupported,jdk.unsupported.desktop,jdk.crypto.ec,jdk.charsets,jdk.localedata"
if ($LASTEXITCODE -ne 0) { throw 'jpackage failed' }
Copy-Item -LiteralPath README.md -Destination $dist
Copy-Item -LiteralPath run.bat -Destination "$dist/portable"
@("portable/$jar","ReceiptPlease/ReceiptPlease.exe","ReceiptPlease/app/$jar") | ForEach-Object {
    $hash = Get-FileHash -LiteralPath (Join-Path $dist $_) -Algorithm SHA256
    "$($hash.Hash)  $_"
} | Set-Content -Encoding ascii -LiteralPath (Join-Path $dist "SHA256.txt")
Write-Output "Ready: $dist"
