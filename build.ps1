# Builds both jars into mod\42 and runs the flight model self-check.
#   .\build.ps1            build and test
#   .\build.ps1 -Install   also copy the mod into Zomboid\mods (the game reads it next start)
param([switch]$Install, [switch]$Run)

$ErrorActionPreference = "Stop"
$root = $PSScriptRoot

# ---- tools and the jars we compile against
$jdk = Get-ChildItem "C:\Program Files\Java\jdk-*\bin\javac.exe" -ErrorAction SilentlyContinue |
       Sort-Object FullName -Descending | Select-Object -First 1
if (-not $jdk) { throw "No JDK found under C:\Program Files\Java. A JDK 21 is needed to build." }
$javac = $jdk.FullName
$jar = Join-Path $jdk.Directory "jar.exe"
$java = Join-Path $jdk.Directory "java.exe"

# Only ZombieBuddy and Viewpoint are compiled against. The game's own jar is deliberately not:
# Build 42 ships class files newer than this JDK can read, which is why the two places that need
# the game (GLFW for the transmitter, the world around the drone) go through reflection and Lua.
$game = "C:\Program Files (x86)\Steam\steamapps\common\ProjectZomboid"
if (-not (Test-Path $game)) { $game = "D:\SteamLibrary\steamapps\common\ProjectZomboid" }
$zbJar = Join-Path $game "ZombieBuddy.jar"

$vpJar = Join-Path $env:USERPROFILE "Zomboid\mods\Viewpoint\42\media\java\client\Viewpoint.jar"
if (-not (Test-Path $vpJar)) {
    $vpJar = Get-ChildItem "$([IO.Path]::GetDirectoryName($game))\..\workshop\content\108600\*\mods\Viewpoint\42\media\java\client\Viewpoint.jar" -ErrorAction SilentlyContinue |
             Select-Object -First 1 -ExpandProperty FullName
}
if (-not (Test-Path $vpJar)) {
    $vpJar = Get-ChildItem "C:\Program Files (x86)\Steam\steamapps\workshop\content\108600\*\mods\Viewpoint\42\media\java\client\Viewpoint.jar", "D:\SteamLibrary\steamapps\workshop\content\108600\*\mods\Viewpoint\42\media\java\client\Viewpoint.jar" -ErrorAction SilentlyContinue |
             Select-Object -First 1 -ExpandProperty FullName
}
foreach ($p in @($zbJar, $vpJar)) {
    if (-not $p -or -not (Test-Path $p)) { throw "Cannot find $p - are Project Zomboid, ZombieBuddy and Viewpoint installed?" }
}

# ---- the version, in one place
# Main.java holds it; mod.info and addon.properties have to agree. Three copies of a number
# drift apart the moment nobody is looking, and a version that lies is worse than none.
$ver = [regex]::Match((Get-Content "$root/src/fpv/Main.java" -Raw), 'VERSION = "([^"]+)"').Groups[1].Value
$modVer = [regex]::Match((Get-Content "$root/mod/42/mod.info" -Raw), '(?m)^modversion=(.+)$').Groups[1].Value.Trim()
$addonVer = [regex]::Match((Get-Content "$root/mod/42/media/viewpoint/addons/fpv-drone/addon.properties" -Raw), '(?m)^version=(.+)$').Groups[1].Value.Trim()
if ($ver -ne $modVer -or $ver -ne $addonVer) {
    throw "versions disagree: Main.java $ver, mod.info $modVer, addon.properties $addonVer"
}
Write-Host "version $ver"

$out = Join-Path $root "out"
Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Path "$out\zb", "$out\addon", "$out\test" -Force | Out-Null

# ---- 1. the ZombieBuddy jar: flight model, transmitter, camera, Lua bridge
Write-Host "compiling fpv (ZombieBuddy jar)..."
& $javac --release 21 -Xlint:-options -nowarn `
    -cp "$zbJar;$vpJar" -d "$out\zb" (Get-ChildItem "$root\src\fpv\*.java").FullName
if ($LASTEXITCODE) { throw "compile failed" }
& $jar --create --file "$root\mod\42\media\java\client\FPVDrone.jar" -C "$out\zb" .
if ($LASTEXITCODE) { throw "jar failed" }

# ---- 2. the Viewpoint addon jar: the entry that hands the context over
Write-Host "compiling fpvaddon (Viewpoint addon jar)..."
& $javac --release 21 -Xlint:-options -nowarn `
    -cp "$vpJar;$out\zb" -d "$out\addon" (Get-ChildItem "$root\src\fpvaddon\*.java").FullName
if ($LASTEXITCODE) { throw "compile failed" }
& $jar --create --file "$root\mod\42\media\viewpoint\addons\fpv-drone\FPVDroneAddon.jar" -C "$out\addon" .
if ($LASTEXITCODE) { throw "jar failed" }

# ---- 2b. the Lua guard. A gmatch pattern that can match nothing never ends in the game's Lua,
# and the OSD draws on the main thread, so such a pattern freezes the whole game. Every gmatch
# here must end with a literal that has to be consumed.
$bad = Select-String -Path "$root\mod\42\media\lua\client\*.lua" -Pattern 'gmatch\s*\([^)]*\*\)"\s*\)'
if ($bad) {
    $bad | ForEach-Object { Write-Host $_.Line }
    throw "a gmatch pattern can match the empty string - it would hang the game's Lua"
}

# ---- 3. the self-check: the flight model and the hitbox on their own, no game
Write-Host "running the self-check..."
$testSources = (Get-ChildItem "$root\src\fpv\*.java").FullName + "$root\test\fpv\QuadTest.java"
& $javac --release 21 -nowarn -cp "$zbJar;$vpJar" -d "$out\test" $testSources
if ($LASTEXITCODE) { throw "test compile failed" }
& $java -cp "$out\test;$zbJar;$vpJar" fpv.QuadTest
if ($LASTEXITCODE) { throw "the self-check failed" }

# ---- 4. optional install
if ($Install) {
    $dest = Join-Path $env:USERPROFILE "Zomboid\mods\ViewpointFPVDrone"
    New-Item -ItemType Directory -Path $dest -Force | Out-Null
    Copy-Item "$root\mod\*" $dest -Recurse -Force
    Write-Host "installed to $dest - restart the game, enable 'FPV Drone for Project Viewpoint', approve it in ZombieBuddy"
}

# ---- 5. and straight back into the game, since the addon list is only read at startup
if ($Run) {
    $exe = Join-Path $game "ProjectZomboid64.exe"
    if (-not (Test-Path $exe)) { throw "Cannot find $exe" }
    Write-Host "starting the game..."
    Start-Process -FilePath $exe -WorkingDirectory $game
}

Write-Host "done."
