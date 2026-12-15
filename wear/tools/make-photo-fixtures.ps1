<#
Builds the three photo fixtures the adaptive-dim screenshots are taken with:

  bright.png   a pale, near-white sky over a snowy peak
  sun.png      the dark photo with a small sun inside the top lane
  dark.png     the plain dark photo

It also prints the tone and dim the face should choose for each, using the same
arithmetic as PhotoFaceRenderer.laneTone and valueScrim, so a run can be checked
against the screenshots without the watch in front of you. (The output is a
prediction: the face reads its own decode of the same file, and the two can
differ by a pixel level or two.)

The sun is composited rather than generated so its position is exact: the dial
is a centred crop of the photo, and the top lane covers y 0.09-0.22 of the dial,
so dial (227, 70) on a 454 px dial is source (700, 116) on these 1392x752 photos.
At the default 12 px diameter the disc is about 7 dial px across — small enough
to hide behind a digit, which is the case the lane sampler has to catch.

Usage:
  powershell -NoProfile -ExecutionPolicy Bypass -File make-photo-fixtures.ps1
  powershell ... -OutDir ..\..\.tmp\fixtures -SunDiameter 20
#>

[CmdletBinding()]
param(
    [string]$OutDir = (Join-Path $PSScriptRoot 'fixtures'),
    [string]$BrightUrl = 'https://www.codebuff.com/api/v1/generate-image/36fa1255-f66f-424b-acad-a907a24408f5.jpg',
    [string]$DarkUrl = 'https://www.codebuff.com/api/v1/generate-image/066e0b12-f557-4339-8b4b-c236b8d05694.jpg',
    [int]$SunDiameter = 12,
    [int]$SunX = 700,
    [int]$SunY = 116
)

Add-Type -AssemblyName System.Drawing

# The lanes as fractions of the dial, in reading order; keep in step with
# slotBounds in KeepsakeWatchFaceService.kt.
$lanes = @(
    @(0.24, 0.09, 0.76, 0.22),
    @(0.21, 0.72, 0.47, 0.81),
    @(0.53, 0.72, 0.79, 0.81),
    @(0.24, 0.83, 0.47, 0.92),
    @(0.53, 0.83, 0.76, 0.92)
)
$greyLimit = 107.0

function Save-AsPng([string]$url, [string]$path) {
    $jpg = [System.IO.Path]::ChangeExtension($path, '.jpg')
    if (-not (Test-Path $jpg)) { Invoke-WebRequest -Uri $url -OutFile $jpg | Out-Null }
    $src = [System.Drawing.Image]::FromFile($jpg)
    $bmp = New-Object System.Drawing.Bitmap($src.Width, $src.Height, [System.Drawing.Imaging.PixelFormat]::Format24bppRgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.DrawImage($src, 0, 0, $src.Width, $src.Height)
    $g.Dispose(); $src.Dispose()
    $bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()
}

function Add-Sun([string]$from, [string]$to, [int]$diameter, [int]$x, [int]$y) {
    $base = New-Object System.Drawing.Bitmap($from)
    $bmp = New-Object System.Drawing.Bitmap($base.Width, $base.Height, [System.Drawing.Imaging.PixelFormat]::Format24bppRgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.DrawImage($base, 0, 0, $base.Width, $base.Height)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
    $r = $diameter / 2.0
    $disc = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 255, 254, 250))
    $g.FillEllipse($disc, [single]($x - $r), [single]($y - $r), [single]$diameter, [single]$diameter)
    $disc.Dispose(); $g.Dispose()
    $bmp.Save($to, [System.Drawing.Imaging.ImageFormat]::Png)
    $base.Dispose(); $bmp.Dispose()
}

function Get-LaneTone([string]$path) {
    $bmp = New-Object System.Drawing.Bitmap($path)
    $across = [Math]::Max(1.0, $bmp.Width / $bmp.Height)
    $down = [Math]::Max(1.0, $bmp.Height / $bmp.Width)
    $tone = 0.0
    foreach ($lane in $lanes) {
        $left = [int](((($lane[0] - 0.5) / $across) + 0.5) * $bmp.Width)
        $right = [int](((($lane[2] - 0.5) / $across) + 0.5) * $bmp.Width)
        $top = [int](((($lane[1] - 0.5) / $down) + 0.5) * $bmp.Height)
        $bottom = [int](((($lane[3] - 0.5) / $down) + 0.5) * $bmp.Height)
        $histogram = New-Object 'int[]' 256
        $counted = 0
        for ($y = $top; $y -lt $bottom; $y += 2) {
            for ($x = $left; $x -lt $right; $x += 2) {
                $c = $bmp.GetPixel($x, $y)
                $grey = [int](0.2126 * $c.R + 0.7152 * $c.G + 0.0722 * $c.B)
                if ($grey -lt 0) { $grey = 0 }
                if ($grey -gt 255) { $grey = 255 }
                $histogram[$grey]++
                $counted++
            }
        }
        $slice = [Math]::Max(4, [int]($counted / 400))
        $grey = 255
        $sum = 0.0
        $taken = 0
        while ($grey -ge 0 -and $slice -gt 0) {
            $take = [Math]::Min($slice, $histogram[$grey])
            $sum += $take * $grey
            $taken += $take
            $slice -= $take
            $grey--
        }
        if ($taken -gt 0 -and ($sum / $taken) -gt $tone) { $tone = $sum / $taken }
    }
    $bmp.Dispose()
    return $tone
}

function Get-Dim([double]$tone) {
    if ($tone -le $greyLimit) { return 0 }
    return [int]((1 - $greyLimit / $tone) * 255)
}

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$bright = Join-Path $OutDir 'bright.png'
$dark = Join-Path $OutDir 'dark.png'
$sun = Join-Path $OutDir 'sun.png'

Save-AsPng $BrightUrl $bright
Save-AsPng $DarkUrl $dark
Add-Sun $dark $sun $SunDiameter $SunX $SunY

foreach ($name in @('bright', 'sun', 'dark')) {
    $path = Join-Path $OutDir "$name.png"
    $tone = Get-LaneTone $path
    $dim = Get-Dim $tone
    '{0,-7} tone {1,3}  dim {2,3}/255  ({3:P0})' -f $name, [Math]::Round($tone), $dim, ($dim / 255)
}
