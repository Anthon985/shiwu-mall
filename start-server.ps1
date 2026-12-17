param(
    [int]$Port=8787,
    [string]$Database="data/shiwu.db",
    [switch]$Public,
    [int]$TunnelPort=8797,
    [string]$Credentials="data/shiwu-public.properties"
)
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
$jdk = $env:JAVA_HOME
if (-not $jdk) { throw 'Set JAVA_HOME to the JDK 17 installation.' }
New-Item -ItemType Directory -Path server/build -Force | Out-Null
$sources = (Get-ChildItem server/src/*.java).FullName
& "$jdk/bin/javac.exe" --release 17 -encoding UTF-8 -classpath 'server/lib/*' -d server/build $sources
if ($LASTEXITCODE -ne 0) {throw 'Java build failed'}
$serverArgs = @($Port, $Database)
if ($Public) { $serverArgs += @($TunnelPort, $Credentials) }
& "$jdk/bin/java.exe" '-Dfile.encoding=UTF-8' -classpath 'server/build;server/lib/*' Server @serverArgs
if ($LASTEXITCODE -ne 0) { throw 'Java service failed' }
