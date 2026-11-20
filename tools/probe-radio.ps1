# Reads the transmitter as Windows sees it, without the game: device name, how many axes, and
# live values. Switch the radio to USB Joystick (HID) mode first, then run this and move the
# sticks while it samples.
#
#   powershell -NoProfile -File tools\probe-radio.ps1
#
# It only reads. Windows' own joystick API gives the first six axes, which is enough to see the
# channel order (AETR or TAER) and where each stick rests; in the game GLFW gives all of them.

$cs = @'
using System;
using System.Runtime.InteropServices;

public class Joy {
    [StructLayout(LayoutKind.Sequential)]
    public struct JOYINFOEX {
        public uint dwSize, dwFlags, dwXpos, dwYpos, dwZpos, dwRpos, dwUpos, dwVpos;
        public uint dwButtons, dwButtonNumber, dwPOV, dwReserved1, dwReserved2;
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    public struct JOYCAPS {
        public ushort wMid, wPid;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)] public string szPname;
        public uint wXmin, wXmax, wYmin, wYmax, wZmin, wZmax, wNumButtons, wPeriodMin, wPeriodMax;
        public uint wRmin, wRmax, wUmin, wUmax, wVmin, wVmax, wCaps, wMaxAxes, wNumAxes, wMaxButtons;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)] public string szRegKey;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 260)] public string szOEMVxD;
    }

    [DllImport("winmm.dll")] public static extern uint joyGetNumDevs();
    [DllImport("winmm.dll")] public static extern uint joyGetPosEx(uint id, ref JOYINFOEX info);
    [DllImport("winmm.dll", CharSet = CharSet.Unicode)]
    public static extern uint joyGetDevCapsW(uint id, ref JOYCAPS caps, uint size);

    public static JOYCAPS Caps(uint id, out uint rc) {
        JOYCAPS c = new JOYCAPS();
        rc = joyGetDevCapsW(id, ref c, (uint)Marshal.SizeOf(typeof(JOYCAPS)));
        return c;
    }

    public static JOYINFOEX Pos(uint id, out uint rc) {
        JOYINFOEX i = new JOYINFOEX();
        i.dwSize = (uint)Marshal.SizeOf(typeof(JOYINFOEX));
        i.dwFlags = 0xFF;                       // JOY_RETURNALL
        rc = joyGetPosEx(id, ref i);
        return i;
    }
}
'@
Add-Type -TypeDefinition $cs | Out-Null

$found = @()
for ($id = 0; $id -lt 16; $id++) {
    $rc = 0
    $caps = [Joy]::Caps($id, [ref]$rc)
    if ($rc -ne 0) { continue }
    $pos = [Joy]::Pos($id, [ref]$rc)
    if ($rc -ne 0) { continue }
    $found += $id
    Write-Host ("device {0}: '{1}'  axes={2} (max {3})  buttons={4}  vid=0x{5:X4} pid=0x{6:X4}" -f `
        $id, $caps.szPname.Trim(), $caps.wNumAxes, $caps.wMaxAxes, $caps.wNumButtons, $caps.wMid, $caps.wPid)
    Write-Host ("            ranges X {0}..{1}  Y {2}..{3}  Z {4}..{5}  R {6}..{7}  U {8}..{9}  V {10}..{11}" -f `
        $caps.wXmin, $caps.wXmax, $caps.wYmin, $caps.wYmax, $caps.wZmin, $caps.wZmax,
        $caps.wRmin, $caps.wRmax, $caps.wUmin, $caps.wUmax, $caps.wVmin, $caps.wVmax)
}

if ($found.Count -eq 0) {
    Write-Host "No joystick found. On the radio: SYS (or MDL) -> USB mode -> USB Joystick (HID), then replug."
    exit 1
}

$id = $found[0]
$seconds = if ($args.Count -gt 0) { [int]$args[0] } else { 12 }
$names = @("X", "Y", "Z", "R", "U", "V")
$min = @(); $max = @(); $seen = @()
for ($a = 0; $a -lt 6; $a++) { $min += 999999; $max += -1; $seen += @{} }

Write-Host ""
Write-Host "sampling device $id for $seconds seconds - move every stick to both ends, then each switch"
$deadline = (Get-Date).AddSeconds($seconds)
$samples = 0
while ((Get-Date) -lt $deadline) {
    $rc = 0
    $p = [Joy]::Pos([uint32]$id, [ref]$rc)
    if ($rc -eq 0) {
        $v = @($p.dwXpos, $p.dwYpos, $p.dwZpos, $p.dwRpos, $p.dwUpos, $p.dwVpos)
        for ($a = 0; $a -lt 6; $a++) {
            if ($v[$a] -lt $min[$a]) { $min[$a] = $v[$a] }
            if ($v[$a] -gt $max[$a]) { $max[$a] = $v[$a] }
            $seen[$a][[int]($v[$a] / 512)] = 1
        }
        $samples++
    }
    Start-Sleep -Milliseconds 50
}

Write-Host ""
Write-Host "$samples samples. axis: range seen, how many distinct steps, verdict"
for ($a = 0; $a -lt 6; $a++) {
    $span = $max[$a] - $min[$a]
    $verdict = if ($span -lt 1000) { "still (parked at $($min[$a]))" }
               elseif ($span -gt 50000) { "full travel - a stick or a pot" }
               else { "partly moved" }
    Write-Host ("  {0}: {1,6}..{2,6}  steps {3,4}  {4}" -f $names[$a], $min[$a], $max[$a], $seen[$a].Count, $verdict)
}
Write-Host "done."
