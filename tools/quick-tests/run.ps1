$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$testOutput = Join-Path $projectRoot 'build/quick-tests'
New-Item -ItemType Directory -Path $testOutput -Force | Out-Null
& javac -encoding UTF-8 -d $testOutput (Join-Path $projectRoot 'app/src/main/java/com/fadcam/quick/ScheduleTime.java') (Join-Path $projectRoot 'app/src/main/java/com/fadcam/quick/SchedulePolicy.java') (Join-Path $projectRoot 'app/src/main/java/com/fadcam/quick/ClipRange.java') (Join-Path $PSScriptRoot 'QuickToolsTest.java')
if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed' }
& java -cp $testOutput QuickToolsTest
if ($LASTEXITCODE -ne 0) { throw 'Quick tools tests failed' }
