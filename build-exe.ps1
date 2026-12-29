# Builds Stash.exe: target\dist\Stash (the program with its own Java runtime) and target\dist\Stash-windows.zip.
# Needs JDK 21 in JAVA_HOME, like the Maven build. Run in PowerShell: .\build-exe.ps1
$ErrorActionPreference = 'Stop'
# Modules found by jdeps, plus Polish date and number formats, TLS to MySQL and all charsets.
$modules = 'java.base,java.desktop,java.management,java.naming,java.scripting,java.security.sasl,java.sql,' +
        'jdk.jfr,jdk.unsupported,jdk.localedata,jdk.crypto.ec,jdk.charsets'

Push-Location $PSScriptRoot
try {
    .\mvnw.cmd -B -q clean package -DskipTests
    if ($LASTEXITCODE -ne 0) { throw 'The Maven build failed.' }
    .\mvnw.cmd -B -q dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/lib
    if ($LASTEXITCODE -ne 0) { throw 'Copying the libraries failed.' }
    $jar = Get-Item target\*.jar
    Copy-Item $jar target\lib

    $jpackage = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\jpackage.exe' } else { 'jpackage' }
    & $jpackage --type app-image --name Stash --app-version 1.0 --description 'Stash - Warehouse Manager' `
        --icon src\main\resources\icons\app-logo.ico --input target\lib --main-jar $jar.Name `
        --main-class pl.warehousemanager.Main --add-modules $modules `
        --java-options '-XX:TieredStopAtLevel=1' --dest target\dist
    if ($LASTEXITCODE -ne 0) { throw 'jpackage failed.' }

    Copy-Item application.example.properties target\dist\Stash
    Compress-Archive target\dist\Stash target\dist\Stash-windows.zip
    Write-Host 'Done: target\dist\Stash\Stash.exe and target\dist\Stash-windows.zip'
} finally {
    Pop-Location
}
