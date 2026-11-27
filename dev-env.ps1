# Use Java 21 and Maven in the current PowerShell session only.
# Usage (note the leading dot):  . .\dev-env.ps1
$env:JAVA_HOME = Join-Path $env:USERPROFILE 'tools\jdk-21.0.13.1+2'
$mavenBin = Join-Path $env:USERPROFILE 'tools\apache-maven-3.9.16\bin'

if (-not (Test-Path "$env:JAVA_HOME\bin\java.exe")) { Write-Warning "JDK 21 not found at $env:JAVA_HOME" }
if (-not (Test-Path "$mavenBin\mvn.cmd")) { Write-Warning "Maven not found at $mavenBin" }

$env:Path = "$env:JAVA_HOME\bin;$mavenBin;$env:Path"
