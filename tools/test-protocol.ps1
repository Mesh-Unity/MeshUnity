# SPDX-License-Identifier: GPL-3.0-only
# Equivalente Windows de tools/test-protocol.sh. Usa o javac do JAVA_HOME, ou o do PATH.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$work = Join-Path ([IO.Path]::GetTempPath()) ("mesh-unity-test-" + [Guid]::NewGuid())
New-Item -ItemType Directory $work | Out-Null
try {
    $src = Join-Path $root 'app\src\main\java\org\meshunity\app'
    $names = 'BleProfile','ContactLink','GroupInvite','GroupPacket','Wire','AudioDecClip','LyraClip','MimiClip','Codec2Clip','ImageClip','Voice','ReedSolomon',
             'RadioPackets','Reliable','RadioSession','HardwareNames','PowerPolicy','Gateway','OpenDirect','LoraPlans','AirtimeBudget','BridgeText','UsageHistory','Seal','PublicChannel'
    $sources = @($names | ForEach-Object { Join-Path $src "$_.java" })
    $sources += Join-Path $root 'tests\ProtocolTest.java'
    $sources += Join-Path $root 'tests\HostSessionTest.java'
    $sources += Get-ChildItem (Join-Path $root 'tests\host') -Recurse -Filter *.java | ForEach-Object FullName
    $javac = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\javac.exe' } else { 'javac' }
    $java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }
    # R and the Portuguese texts for tests\host\...\Text.java, from res\values-pt (see tests\gen\StringsGen.java).
    $gen = Join-Path $work 'gen'
    & $javac --release 11 -encoding UTF-8 -d $gen (Join-Path $root 'tests\gen\StringsGen.java')
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao compilar o gerador de textos' }
    & $java -cp $gen StringsGen (Join-Path $root 'app\src\main\res\values-pt\strings.xml') (Join-Path $work 'src')
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao gerar os textos dos testes' }
    $sources += Get-ChildItem (Join-Path $work 'src') -Recurse -Filter *.java | ForEach-Object FullName
    & $javac --release 11 -encoding UTF-8 -d $work @sources
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao compilar os testes' }
    & $java -cp $work org.meshunity.app.ProtocolTest
    if ($LASTEXITCODE -ne 0) { throw 'Testes de protocolo falharam' }
} finally {
    Remove-Item -Recurse -Force $work
}
