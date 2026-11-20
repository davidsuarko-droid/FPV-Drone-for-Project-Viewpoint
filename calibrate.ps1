# Transmitter setup, outside the game. Asks for one stick at a time, works out the channel and
# its direction, catches the switches, and writes Zomboid\fpv-radio.cfg for the mod to read.
#
#   .\calibrate.ps1          pick the transmitter automatically
#   .\calibrate.ps1 0        force GLFW joystick 0
#
# The game does not have to be running, but it must be closed when you start it again for the
# new calibration to be picked up.
param([int]$Joystick = -1, [switch]$Console)

$ErrorActionPreference = "Stop"
$root = $PSScriptRoot

$game = "C:\Program Files (x86)\Steam\steamapps\common\ProjectZomboid"
if (-not (Test-Path $game)) { $game = "D:\SteamLibrary\steamapps\common\ProjectZomboid" }
$java = Join-Path $game "jre64\bin\java.exe"
$jar = Join-Path $root "mod\42\media\java\client\FPVDrone.jar"
foreach ($p in @($java, $jar, (Join-Path $game "projectzomboid.jar"))) {
    if (-not (Test-Path $p)) { throw "Cannot find $p - build the mod first with .\build.ps1" }
}

# The game's own Java and its own GLFW, so the channel numbers match what the mod will see.
Push-Location $game
try {
    $cp = "$game\projectzomboid.jar;$jar"
    $main = if ($Console) { "fpv.Calibrate" } else { "fpv.CalibrateUI" }
    if ($Joystick -ge 0) {
        & $java "-Djava.library.path=$game\win64;$game" -cp $cp $main $Joystick
    } else {
        & $java "-Djava.library.path=$game\win64;$game" -cp $cp $main
    }
} finally {
    Pop-Location
}
