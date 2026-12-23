# Where Project Zomboid is, whichever Steam library it is in. Dot-source it: . tools\find-game.ps1
# Sets $game and $workshopMods (the folder with the game's Workshop mods). PZ_DIR, when set, wins.
$steam = (Get-ItemProperty "HKCU:\Software\Valve\Steam" -ErrorAction SilentlyContinue).SteamPath
if (-not $steam) { $steam = "C:\Program Files (x86)\Steam" }
$libraries = @($steam)
$list = Join-Path $steam "steamapps\libraryfolders.vdf"
if (Test-Path $list) {
    $libraries += [regex]::Matches((Get-Content $list -Raw), '"path"\s+"([^"]+)"') | ForEach-Object { $_.Groups[1].Value -replace '\\\\', '\' }
}
$game = $env:PZ_DIR
if (-not $game) {
    $game = $libraries | ForEach-Object { [IO.Path]::GetFullPath("$_\steamapps\common\ProjectZomboid") } |
            Where-Object { Test-Path $_ } | Select-Object -First 1
}
if (-not $game) { throw "Project Zomboid was not found in any Steam library. Set PZ_DIR to its folder." }
$workshopMods = [IO.Path]::GetFullPath("$game\..\..\workshop\content\108600")
