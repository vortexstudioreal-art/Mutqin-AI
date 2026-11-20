# Regenerates the legacy launcher PNGs (API 24-25) from the same geometry as
# `app/src/main/res/drawable/ic_launcher_foreground.xml`.
#
# The adaptive icon (API 26+) is a vector and needs no raster copy. These PNGs
# exist only because a device below API 26 cannot read an adaptive icon, and a
# missing legacy icon shows the default green Android robot.
#
# Run from the repository root:
#   powershell -ExecutionPolicy Bypass -File tools/generate_launcher_icons.ps1

Add-Type -AssemblyName System.Drawing

$root = Split-Path -Parent $PSScriptRoot
$res = Join-Path $root "app/src/main/res"

$cream = [System.Drawing.ColorTranslator]::FromHtml("#F7F4ED")
$navy = [System.Drawing.ColorTranslator]::FromHtml("#12333F")
$teal = [System.Drawing.ColorTranslator]::FromHtml("#14B8A6")

# Paths are rebuilt rather than parsed: GDI+ and VectorDrawable share the
# control points, and this keeps the numbers in one readable place.

function Draw-Mark {
    param(
        [System.Drawing.Graphics]$Graphics,
        [double]$Size,
        [double]$Scale
    )
    $s = $Size / 108.0
    # Scale about the grid centre, exactly like the vector's <group>.
    function X([double]$v) { return [single]((54 + ($v - 54) * $Scale) * $s) }
    function Y([double]$v) { return [single]((54 + ($v - 54) * $Scale) * $s) }

    $coverPath = New-Object System.Drawing.Drawing2D.GraphicsPath
    $coverPath.StartFigure()
    $coverPath.AddLine((X 20), (Y 79), (X 20), (Y 27))
    $coverPath.AddBezier((X 20), (Y 27), (X 32), (Y 26), (X 43), (Y 37), (X 54), (Y 53))
    $coverPath.AddBezier((X 54), (Y 53), (X 65), (Y 37), (X 76), (Y 26), (X 88), (Y 27))
    $coverPath.AddLine((X 88), (Y 27), (X 88), (Y 79))
    $coverPath.AddBezier((X 88), (Y 79), (X 77), (Y 78), (X 65), (Y 81), (X 54), (Y 84))
    $coverPath.AddBezier((X 54), (Y 84), (X 43), (Y 81), (X 31), (Y 78), (X 20), (Y 79))
    $coverPath.CloseFigure()
    $Graphics.FillPath((New-Object System.Drawing.SolidBrush($navy)), $coverPath)

    $left = New-Object System.Drawing.Drawing2D.GraphicsPath
    $left.StartFigure()
    $left.AddLine((X 25), (Y 73), (X 25), (Y 35))
    $left.AddBezier((X 25), (Y 35), (X 34), (Y 34), (X 45), (Y 44), (X 51), (Y 56))
    $left.AddLine((X 51), (Y 56), (X 51), (Y 77))
    $left.AddBezier((X 51), (Y 77), (X 44), (Y 74), (X 34), (Y 71), (X 25), (Y 73))
    $left.CloseFigure()
    $Graphics.FillPath((New-Object System.Drawing.SolidBrush($teal)), $left)

    $right = New-Object System.Drawing.Drawing2D.GraphicsPath
    $right.StartFigure()
    $right.AddLine((X 83), (Y 73), (X 83), (Y 35))
    $right.AddBezier((X 83), (Y 35), (X 74), (Y 34), (X 63), (Y 44), (X 57), (Y 56))
    $right.AddLine((X 57), (Y 56), (X 57), (Y 77))
    $right.AddBezier((X 57), (Y 77), (X 64), (Y 74), (X 74), (Y 71), (X 83), (Y 73))
    $right.CloseFigure()
    $Graphics.FillPath((New-Object System.Drawing.SolidBrush($teal)), $right)

    $coverPath.Dispose()
    $left.Dispose()
    $right.Dispose()
}

function New-Icon {
    param(
        [int]$Size,
        [bool]$Round,
        [string]$Path
    )
    $bmp = New-Object System.Drawing.Bitmap($Size, $Size)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.Clear([System.Drawing.Color]::Transparent)

    $brush = New-Object System.Drawing.SolidBrush($cream)
    if ($Round) {
        $g.FillEllipse($brush, 0, 0, $Size, $Size)
    } else {
        # 22% corner radius: the shape Android's own legacy icons use.
        $r = $Size * 0.22
        $bg = New-Object System.Drawing.Drawing2D.GraphicsPath
        $bg.AddArc(0, 0, $r * 2, $r * 2, 180, 90)
        $bg.AddArc($Size - $r * 2, 0, $r * 2, $r * 2, 270, 90)
        $bg.AddArc($Size - $r * 2, $Size - $r * 2, $r * 2, $r * 2, 0, 90)
        $bg.AddArc(0, $Size - $r * 2, $r * 2, $r * 2, 90, 90)
        $bg.CloseFigure()
        $g.FillPath($brush, $bg)
        $bg.Dispose()
    }
    $brush.Dispose()

    Draw-Mark -Graphics $g -Size $Size -Scale $(if ($Round) { 1.02 } else { 1.08 })

    $g.Dispose()
    $bmp.Save($Path, [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()
}

$densities = @{
    "mdpi" = 48
    "hdpi" = 72
    "xhdpi" = 96
    "xxhdpi" = 144
    "xxxhdpi" = 192
}

foreach ($density in $densities.Keys) {
    $size = $densities[$density]
    $dir = Join-Path $res "mipmap-$density"
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    New-Icon -Size $size -Round $false -Path (Join-Path $dir "ic_launcher.png")
    New-Icon -Size $size -Round $true -Path (Join-Path $dir "ic_launcher_round.png")
    Write-Output "mipmap-$density  ${size}x${size}"
}

Write-Output "Legacy launcher icons regenerated."
