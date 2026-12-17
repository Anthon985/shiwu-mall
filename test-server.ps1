$ErrorActionPreference="Stop"
Set-Location $PSScriptRoot
$jdk = $env:JAVA_HOME
if (-not $jdk) { throw 'Set JAVA_HOME to the JDK 17 installation.' }
$sources = (Get-ChildItem server/src/*.java).FullName
& "$jdk/bin/javac.exe" --release 17 -encoding UTF-8 -classpath 'server/lib/*' -d server/build/test $sources tests/ShopTest.java
if ($LASTEXITCODE -ne 0) {throw 'Java build failed'}
& "$jdk/bin/java.exe" '-Dfile.encoding=UTF-8' -classpath 'server/build/test;server/lib/*' ShopTest
if ($LASTEXITCODE -ne 0) {throw 'Tests failed'}
