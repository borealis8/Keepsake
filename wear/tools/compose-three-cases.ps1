<#
Puts the three adaptive-dim screenshots side by side, captioned, as
adaptive-scrim-three-cases.png.

Usage:
  powershell -NoProfile -ExecutionPolicy Bypass -File compose-three-cases.ps1
  powershell ... -Shots ..\..\screenshots -OutFile ..\..\screenshots\three.png
#>

[CmdletBinding()]
param(
    [string]$Shots = (Join-Path $PSScriptRoot '..\..\screenshots'),
    [string]$OutFile = ''
)

Add-Type -AssemblyName System.Drawing

if (-not $OutFile) { $OutFile = Join-Path $Shots 'adaptive-scrim-three-cases.png' }

$items = @(
    @('adaptive-scrim-bright.png', 'Bright photo - dim on'),
    @('adaptive-scrim-sun-in-lane.png', 'Dark photo, sun in top lane - dim on'),
    @('adaptive-scrim-dark.png', 'Dark photo - no dim')
)

$side = 454
$pad = 16
$caption = 46
$w = 3 * $side + 4 * $pad
$h = $side + $caption + $pad
$out = New-Object System.Drawing.Bitmap($w, $h)
$g = [System.Drawing.Graphics]::FromImage($out)
$g.Clear([System.Drawing.Color]::FromArgb(255, 16, 18, 20))
$g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAlias
$font = New-Object System.Drawing.Font('Segoe UI', 17)
$brush = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 232, 228, 220))

for ($i = 0; $i -lt $items.Count; $i++) {
    $path = Join-Path $Shots $items[$i][0]
    if (-not (Test-Path $path)) { throw "missing screenshot: $path" }
    $img = New-Object System.Drawing.Bitmap($path)
    $x = $pad + $i * ($side + $pad)
    $g.DrawImage($img, $x, $pad, $side, $side)
    $g.DrawString($items[$i][1], $font, $brush, [single]$x, [single]($pad + $side + 12))
    $img.Dispose()
}

$out.Save($OutFile, [System.Drawing.Imaging.ImageFormat]::Png)
$g.Dispose(); $out.Dispose()
"wrote $OutFile ({0}x{1})" -f $w, $h
