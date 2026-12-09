# Builds both jars into mod\42 and runs the flight model self-check.
#   .\build.ps1            build and test
#   .\build.ps1 -Install   also copy the mod into Zomboid\mods (the game reads it next start)
#   .\build.ps1 -Hot       swap the code into the running game, no restart (debug port 5005)
#   .\build.ps1 -Workshop  also lay the mod out in Zomboid\Workshop for the game's uploader
param([switch]$Install, [switch]$Run, [switch]$Hot, [switch]$Workshop)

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

# ---- -Hot: into the running game, no restart (DVD 27.11.2026)
#
# The Java goes in through the debug port (tools/HotSwap.java), the Lua is copied over the
# installed files for the bench's "reload Lua" button to read. No tests and no version stamp:
# this is for trying a change in a second, and the full build is still what is committed.
# If the JVM refuses (a new field or method), nothing of the Lua is copied either - new Lua
# calling into old Java is the one thing worse than no change at all.
if ($Hot) {
    $hotDir = Join-Path $root "out\hot"
    Remove-Item $hotDir -Recurse -Force -ErrorAction SilentlyContinue
    New-Item -ItemType Directory -Path "$hotDir\zb", "$hotDir\addon" -Force | Out-Null
    & $javac --release 21 -Xlint:-options -nowarn -cp "$zbJar;$vpJar" -d "$hotDir\zb" (Get-ChildItem "$root\src\fpv\*.java").FullName
    if ($LASTEXITCODE) { throw "compile failed" }
    & $javac --release 21 -Xlint:-options -nowarn -cp "$vpJar;$hotDir\zb" -d "$hotDir\addon" (Get-ChildItem "$root\src\fpvaddon\*.java").FullName
    if ($LASTEXITCODE) { throw "compile failed" }
    & $java --add-modules jdk.jdi "$root\tools\HotSwap.java" 5005 "$hotDir\zb" "$hotDir\addon"
    if ($LASTEXITCODE) { exit $LASTEXITCODE }
    # Both installs: with a Workshop copy present the game reads that one, and a reload of the
    # other read the old Lua without a word (DVD 09.12.2026, the log).
    $from = Join-Path $root "mod\42\media\lua"
    $n = 0
    foreach ($dest in @((Join-Path $env:USERPROFILE "Zomboid\mods\ViewpointFPVDrone\42\media\lua"),
                        (Join-Path $env:USERPROFILE "Zomboid\Workshop\ViewpointFPVDrone\Contents\mods\ViewpointFPVDrone\42\media\lua"))) {
        if (-not (Test-Path (Split-Path $dest))) { continue }
        foreach ($f in Get-ChildItem $from -Recurse -File) {
            $to = Join-Path $dest $f.FullName.Substring($from.Length).TrimStart('\')
            if ((Test-Path $to) -and ((Get-FileHash $to).Hash -eq (Get-FileHash $f.FullName).Hash)) { continue }
            New-Item -ItemType Directory -Path (Split-Path $to) -Force | Out-Null
            Copy-Item $f.FullName "$to.new" -Force
            Move-Item "$to.new" $to -Force
            $n++
        }
    }
    Write-Host "Lua files changed and copied: $n - press 'reload Lua' on the F10 bench to read them"
    exit 0
}

# ---- the version, stamped rather than checked
#
# It used to be written out by hand in three files and the build only checked that the three
# agreed. They agreed for weeks - at 0.4.0, through everything - because agreeing is easy and
# remembering to bump is not. So now there is one line in VERSION, the build counts the commits
# itself, and it writes the result into all three. The pilot can tell one build from the next,
# which matters more than it sounds: half an evening has gone to "that is still the old build".
$series = (Get-Content "$root/VERSION" -Raw).Trim()
$build = 0
$hash = "nogit"
try {
    $build = [int](git -C $root rev-list --count HEAD 2>$null)
    $hash = (git -C $root rev-parse --short HEAD 2>$null)
    # Only what goes into the mod and is already known to git: notes and the modeller's files,
    # half laid out, do not make this another build than the commit it was made from.
    if (git -C $root status --porcelain --untracked-files=no -- src test mod build.ps1 2>$null) { $hash = "$hash+" }
} catch { }
$ver = "$series.$build"
Write-Host "version $ver ($hash)"

function Set-Version($file, $pattern, $replacement) {
    $text = Get-Content $file -Raw
    $next = [regex]::Replace($text, $pattern, $replacement)
    if ($next -ne $text) { Set-Content -Path $file -Value $next -NoNewline }
}
Set-Version "$root/src/fpv/Main.java" 'VERSION = "[^"]*"' "VERSION = `"$ver`""
Set-Version "$root/src/fpv/Main.java" 'BUILD = "[^"]*"' "BUILD = `"$hash`""
Set-Version "$root/mod/42/mod.info" '(?m)^modversion=.*$' "modversion=$ver"
Set-Version "$root/mod/42/media/viewpoint/addons/fpv-drone/addon.properties" '(?m)^version=.*$' "version=$ver"

$out = Join-Path $root "out"
Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Path "$out\zb", "$out\addon", "$out\test" -Force | Out-Null

# ---- 1. the ZombieBuddy jar: flight model, transmitter, camera, Lua bridge
Write-Host "compiling fpv (ZombieBuddy jar)..."
& $javac --release 21 -Xlint:-options -nowarn `
    -cp "$zbJar;$vpJar" -d "$out\zb" (Get-ChildItem "$root\src\fpv\*.java").FullName
if ($LASTEXITCODE) { throw "compile failed" }
# What the flying model is drawn from: the mesh tools/mesh.py made, and the modeller's textures.
Copy-Item "$root\src\fpv\airframe.mesh", "$root\mod\42\media\textures\fpv\fpv_drone.png", `
    "$root\mod\42\media\textures\fpv\fpv_drone_alpha.png" "$out\zb\fpv"
# The propellers and their blurred discs in each colour the Looks menu offers.
Copy-Item "$root\mod\42\media\textures\fpv\fpv_prop_*.png", "$root\mod\42\media\textures\fpv\fpv_disc_*.png", `
    "$root\mod\42\media\textures\fpv\fpv_drone_pblack_m*.png" "$out\zb\fpv"
New-Item -ItemType Directory -Path "$out\test\fpv" -Force | Out-Null
Copy-Item "$root\src\fpv\airframe.mesh" "$out\test\fpv"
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
$testSources = (Get-ChildItem "$root\src\fpv\*.java").FullName + (Get-ChildItem "$root\test\fpv\*.java").FullName
& $javac --release 21 -nowarn -cp "$zbJar;$vpJar" -d "$out\test" $testSources
if ($LASTEXITCODE) { throw "test compile failed" }
# The mod's own Lua, run on the game's own engine, before the game runs it. From the project
# root, because it loads the files from mod/.
Push-Location $root
# Under the game's own Java, because the game's classes are built for a newer one than the
# JDK that compiles this project, and neither our javac nor our java can touch them.
$gameJava = Join-Path $game "jre64\bin\java.exe"
if (Test-Path $gameJava) {
    # Kahlua reads stdlib.lua from the working directory, and that file belongs to the game.
    Copy-Item (Join-Path $game "stdlib.lua") (Join-Path $out "stdlib.lua") -Force
    Push-Location $out
    & $gameJava -cp "test;$game\projectzomboid.jar;$vpJar" fpv.LuaSmokeTest $root
    Pop-Location
} else {
    Write-Host "no game Java found, skipping the Lua smoke test"
}
Pop-Location
if ($LASTEXITCODE) { throw "the self-check failed" }
& $java -cp "$out\test;$zbJar;$vpJar" fpv.SoakTest
if ($LASTEXITCODE) { throw "the self-check failed" }
& $java -cp "$out\test;$zbJar;$vpJar" fpv.WorldRulesTest
if ($LASTEXITCODE) { throw "the self-check failed" }
& $java -cp "$out\test;$zbJar;$vpJar" fpv.QuadTest
if ($LASTEXITCODE) { throw "the self-check failed" }
# The model pack's shapes: placed as Viewpoint places them, and flown against the pack's own files.
# Under the game's Java, because Viewpoint's ObjReader and PackBind are what the placement is held to.
if (Test-Path $gameJava) {
    & $gameJava -cp "$out\test;$zbJar;$vpJar;$game\projectzomboid.jar" fpv.MeshesTest "$game"
    if ($LASTEXITCODE) { throw "the self-check failed" }
} else {
    Write-Host "no game Java found, skipping MeshesTest"
}
# The build screen's numbers, which have to keep coming out of the flight model itself.
& $java -cp "$out\test;$zbJar;$vpJar" fpv.PredictTest
if ($LASTEXITCODE) { throw "the self-check failed" }
# The collision view's projection, against matrices built by hand.
& $java -cp "$out\test;$zbJar;$vpJar" fpv.OverlayTest
if ($LASTEXITCODE) { throw "the self-check failed" }
# Where a dropped Payload lands: the arithmetic behind the CCIP mark.
& $java -cp "$out\test;$zbJar;$vpJar" fpv.DropTest
if ($LASTEXITCODE) { throw "the self-check failed" }
# The input chain: channels, calibration, bindings, rates and the diagnostic contract.
& $java -cp "$out\test;$zbJar;$vpJar" fpv.InputTest
if ($LASTEXITCODE) { throw "the self-check failed" }
# The game's own charges, read from the install as the mod reads them in the game.
& $java -cp "$out\test;$zbJar;$vpJar" fpv.VanillaTest "$game"
if ($LASTEXITCODE) { throw "the self-check failed" }
# The Lua half of the seam is read out of the shipped files, so this one runs from the root.
Push-Location $root
& $java -cp "$out\test;$zbJar;$vpJar" fpv.SeamTest "$game\media\scripts"
Pop-Location
if ($LASTEXITCODE) { throw "the self-check failed" }

# ---- 3b. the checklist: what is named there is still there, and what this edit touches
if (Get-Command python -ErrorAction SilentlyContinue) {
    & python "$root/tools/checklist.py"
    if ($LASTEXITCODE) { throw "CHECKLIST.md names something that is gone, or a file it does not know" }
    # crouched, the radio is drawn on Bip01_Prop1 of the _sneak clips: it has to be in the hands
    & python "$root/tools/sneak_props.py" --check
    if ($LASTEXITCODE) { throw "a _sneak clip holds the radio off the hands: python tools/sneak_props.py" }
    # the numbers docs/physics.md quotes still come out of the formulas
    & python "$root/tools/physics_numbers.py" > $null
    if ($LASTEXITCODE) { throw "docs/physics.md quotes a number the formulas no longer give: python tools/physics_numbers.py" }
}

# ---- 4. optional install, and the Workshop layout
# Copies mod\ into $dest. $keep: files in $dest that are not in mod\ and are meant to stay there.
function Copy-Mod([string]$dest, [string[]]$keep = @()) {
    New-Item -ItemType Directory -Path $dest -Force | Out-Null
    $modRoot = Join-Path $root 'mod'
    $files = Get-ChildItem $modRoot -Recurse -File

    # All of it, or none of it.
    #
    # Two things have gone wrong here, and the second is the worse one. Copy-Item writes in
    # place, and the game reads these files while it runs: Viewpoint once caught an addon jar
    # exactly half written and refused it as a broken ZIP. That is why each file goes to a
    # temporary name and is then renamed, which on Windows is atomic - a reader sees the old
    # file or the new one, never the middle of a copy.
    #
    # But a running game holds its jars open, and only its jars. So a copy made while it ran
    # installed every Lua file and left the jar at the old version - and new Lua calling into
    # an old jar is three thousand errors a minute, which is far worse than not installing at
    # all. So nothing is written until every destination has been shown to be replaceable.
    $locked = @()
    foreach ($f in $files) {
        $to = Join-Path $dest $f.FullName.Substring($modRoot.Length).TrimStart('\')
        if (-not (Test-Path $to)) { continue }
        try {
            [System.IO.File]::Open($to, 'Open', 'Write', 'None').Close()
        } catch {
            $locked += $f.FullName.Substring($modRoot.Length).TrimStart('\')
        }
    }
    if ($locked.Count -gt 0) {
        Write-Host "NOT copied to $dest, nothing written: close the game and build again."
        Write-Host "It is holding these open:"
        $locked | ForEach-Object { Write-Host "    $_" }
        return $false
    } else {
        foreach ($f in $files) {
            $rel = $f.FullName.Substring($modRoot.Length).TrimStart('\')
            $to = Join-Path $dest $rel
            New-Item -ItemType Directory -Path (Split-Path $to) -Force | Out-Null
            $tmp = "$to.new"
            Copy-Item $f.FullName $tmp -Force
            Move-Item $tmp $to -Force
        }
        # And what the mod no longer has goes from the installed copy too: a clip taken out of the
        # mod used to stay installed and go on playing (the lying-down clips, 27.11.2026). Only
        # files of ours in our own folder, each one named.
        $want = @{}
        foreach ($f in $files) { $want[$f.FullName.Substring($modRoot.Length).TrimStart('\').ToLower()] = $true }
        foreach ($k in $keep) { $want[$k.ToLower()] = $true }
        foreach ($g in Get-ChildItem $dest -Recurse -File) {
            $rel = $g.FullName.Substring($dest.Length).TrimStart('\')
            if (-not $want.ContainsKey($rel.ToLower())) {
                Write-Host "    no longer in the mod, removed: $rel"
                Remove-Item $g.FullName -Force
            }
        }
    }
    return $true
}

if ($Install) {
    $dest = Join-Path $env:USERPROFILE "Zomboid\mods\ViewpointFPVDrone"
    if (Copy-Mod $dest) {
        Write-Host "installed to $dest - restart the game, enable 'FPV Drone for Project Viewpoint', approve it in ZombieBuddy"
    }
}

# The game reads mods out of Zomboid\Workshop as well, so a copy left there from the last upload
# would be a second, older ViewpointFPVDrone beside the installed one: once it exists, every
# install keeps it current. -Workshop makes it the first time.
$wsDir = Join-Path $env:USERPROFILE "Zomboid\Workshop\ViewpointFPVDrone"
if ($Workshop -or ($Install -and (Test-Path $wsDir))) {
    $content = Join-Path $wsDir "Contents\mods\ViewpointFPVDrone"
    if (Copy-Mod $content @('mod.info')) {
        # B42's layout: the version folder, an empty common beside it, and mod.info on top as well.
        New-Item -ItemType Directory -Path (Join-Path $content 'common') -Force | Out-Null
        Copy-Item (Join-Path $root 'mod\42\mod.info') (Join-Path $content 'mod.info') -Force
        Copy-Item (Join-Path $root 'workshop\preview.png') (Join-Path $wsDir 'preview.png') -Force
        # The uploader writes the item's id into workshop.txt on the first upload: never overwrite it.
        $txt = Join-Path $wsDir 'workshop.txt'
        if (-not (Test-Path $txt)) { Copy-Item (Join-Path $root 'workshop\workshop.txt') $txt }
        Write-Host "Workshop copy in $wsDir - upload it from the game: main menu, Workshop"
    }
}

# ---- 5. and straight back into the game, since the addon list is only read at startup
if ($Run) {
    $exe = Join-Path $game "ProjectZomboid64.exe"
    if (-not (Test-Path $exe)) { throw "Cannot find $exe" }
    Write-Host "starting the game..."
    Start-Process -FilePath $exe -WorkingDirectory $game
}

Write-Host "done."
