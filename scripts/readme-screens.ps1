# Знімки для README з Paparazzi-знімків дизайну: рамка телефона, банер, акційний цінник.
# Спершу: ./gradlew :app:recordPaparazziDebug
# Запуск:  powershell -ExecutionPolicy Bypass -File scripts/readme-screens.ps1
# Пише docs/screenshots/*.png і docs/media/hero.png.
param([string]$Repo = (Split-Path $PSScriptRoot -Parent))
Add-Type -AssemblyName System.Drawing
$ErrorActionPreference = 'Stop'
$src = Join-Path $Repo 'app\src\test\snapshots\images'
$out = Join-Path $Repo 'docs\screenshots'

function New-RoundPath([float]$x, [float]$y, [float]$w, [float]$h, [float]$r) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $d = $r * 2
    $p.AddArc($x, $y, $d, $d, 180, 90)
    $p.AddArc($x + $w - $d, $y, $d, $d, 270, 90)
    $p.AddArc($x + $w - $d, $y + $h - $d, $d, $d, 0, 90)
    $p.AddArc($x, $y + $h - $d, $d, $d, 90, 90)
    $p.CloseFigure()
    $p
}

# Draws a phone (bezel + rounded screen) with the screenshot at (x,y), screen width sw.
function Draw-Phone($g, $img, [float]$x, [float]$y, [float]$sw, [bool]$shadow) {
    $sh = $sw * $img.Height / $img.Width
    $b = $sw * 0.035
    $rOuter = $sw * 0.13
    $rInner = $rOuter - $b
    if ($shadow) {
        for ($i = 12; $i -ge 1; $i--) {
            $a = [int](6 + (12 - $i) * 1.2)
            $sp = New-RoundPath ($x - $b - $i + $sw * 0.02) ($y - $b - $i + $sw * 0.05) ($sw + 2 * $b + 2 * $i) ($sh + 2 * $b + 2 * $i) ($rOuter + $i)
            $g.FillPath((New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb($a, 40, 15, 0))), $sp)
        }
    }
    $outer = New-RoundPath ($x - $b) ($y - $b) ($sw + 2 * $b) ($sh + 2 * $b) $rOuter
    $g.FillPath((New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, 24, 24, 27))), $outer)
    $g.DrawPath((New-Object System.Drawing.Pen ([System.Drawing.Color]::FromArgb(255, 70, 70, 76)), ($sw * 0.006)), $outer)
    $inner = New-RoundPath $x $y $sw $sh $rInner
    $state = $g.Save()
    $g.SetClip($inner)
    $g.DrawImage($img, $x, $y, $sw, $sh)
    $g.Restore($state)
}

function New-Canvas([int]$w, [int]$h) {
    $bmp = New-Object System.Drawing.Bitmap $w, $h, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'AntiAlias'
    $g.InterpolationMode = 'HighQualityBicubic'
    $g.PixelOffsetMode = 'HighQuality'
    $g.TextRenderingHint = 'AntiAliasGridFit'
    $g.Clear([System.Drawing.Color]::Transparent)
    @($bmp, $g)
}

function Load([string]$name) {
    [System.Drawing.Image]::FromFile((Join-Path $src "ua.chudo.scanner.design_DesignSnapshots_$name.png"))
}

# --- 1. Framed single screenshots -------------------------------------------
$shots = [ordered]@{
    '01-home'       = 'homeLight'
    '02-product'    = 'productLikeSite'
    '03-shops'      = 'networkAvailabilityRedesign'
    '04-stock'      = 'stockOverviewRedesign'
    '05-scanner'    = 'scannerRecognized'
    '06-cart'       = 'cartMine'
    '07-orders'     = 'ordersLight'
    '08-print'      = 'printSheetMine'
    '09-home-dark'  = 'homeDark'
    '10-profile'    = 'profileLight'
}
foreach ($k in $shots.Keys) {
    $img = Load $shots[$k]
    $sw = 461; $pad = 30
    $sh = [int]($sw * $img.Height / $img.Width)
    $c = New-Canvas ($sw + 2 * $pad) ($sh + 2 * $pad)
    Draw-Phone $c[1] $img $pad $pad $sw $false
    $c[0].Save((Join-Path $out "$k.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $c[1].Dispose(); $c[0].Dispose(); $img.Dispose()
}

# --- 2. Promo price tag crop ------------------------------------------------
$tag = Load 'tag68x38Promo'
$tb = New-Object System.Drawing.Bitmap 250, 148
$tg = [System.Drawing.Graphics]::FromImage($tb)
$tg.DrawImage($tag, (New-Object System.Drawing.Rectangle 0, 0, 250, 148), (New-Object System.Drawing.Rectangle 0, 0, 250, 148), 'Pixel')
$big = New-Object System.Drawing.Bitmap 750, 444
$bg = [System.Drawing.Graphics]::FromImage($big)
$bg.InterpolationMode = 'HighQualityBicubic'
$bg.DrawImage($tb, 0, 0, 750, 444)
$big.Save((Join-Path $out 'tag-promo.png'), [System.Drawing.Imaging.ImageFormat]::Png)
$bg.Dispose(); $big.Dispose(); $tg.Dispose(); $tb.Dispose(); $tag.Dispose()

# --- 3. Hero banner ---------------------------------------------------------
$W = 1800; $H = 900
$c = New-Canvas $W $H
$bmp = $c[0]; $g = $c[1]
$rect = New-Object System.Drawing.Rectangle 0, 0, $W, $H
$grad = New-Object System.Drawing.Drawing2D.LinearGradientBrush $rect, ([System.Drawing.Color]::FromArgb(255, 255, 140, 40)), ([System.Drawing.Color]::FromArgb(255, 230, 90, 0)), 35.0
$bgPath = New-RoundPath 0 0 $W $H 48
$g.FillPath($grad, $bgPath)
$g.SetClip($bgPath)
# soft decorative circles
$white = { param($a) New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb($a, 255, 255, 255)) }
$g.FillEllipse((& $white 22), -220, 520, 760, 760)
$g.FillEllipse((& $white 16), 1180, -300, 900, 900)
$g.FillEllipse((& $white 12), 620, 640, 420, 420)

# text
$fTitle = New-Object System.Drawing.Font 'Segoe UI', 92, ([System.Drawing.FontStyle]::Bold), ([System.Drawing.GraphicsUnit]::Pixel)
$fSub = New-Object System.Drawing.Font 'Segoe UI Semibold', 38, ([System.Drawing.FontStyle]::Regular), ([System.Drawing.GraphicsUnit]::Pixel)
$fChip = New-Object System.Drawing.Font 'Segoe UI Semibold', 27, ([System.Drawing.FontStyle]::Regular), ([System.Drawing.GraphicsUnit]::Pixel)
$wb = & $white 255
$g.DrawString('ЧудоСкан', $fTitle, $wb, 90, 190)
$g.DrawString("Скан → ціна, залишки`nй цінник за секунду", $fSub, (& $white 240), 96, 330)
$chips = @('Скан', 'Залишки 1С', 'Цінники', 'Кошик', 'Замовлення')
$cx = 96; $cy = 500
foreach ($t in $chips) {
    $sz = $g.MeasureString($t, $fChip)
    $cw = $sz.Width + 36
    if ($cx + $cw -gt 760) { $cx = 96; $cy += 70 }
    $p = New-RoundPath $cx $cy $cw 54 27
    $g.FillPath((& $white 45), $p)
    $g.DrawString($t, $fChip, $wb, ($cx + 18), ($cy + 8))
    $cx += $cw + 14
}
$fSmall = New-Object System.Drawing.Font 'Segoe UI', 26, ([System.Drawing.FontStyle]::Regular), ([System.Drawing.GraphicsUnit]::Pixel)
$g.DrawString('Android · iPhone · веб · Windows', $fSmall, (& $white 210), 98, 700)

# phones: back two, front one
$imgs = @{ l = (Load 'productLikeSite'); c = (Load 'homeLight'); r = (Load 'networkAvailabilityRedesign') }
$sw = 330
Draw-Phone $g $imgs.l 880 150 $sw $true
Draw-Phone $g $imgs.r 1400 150 $sw $true
Draw-Phone $g $imgs.c 1130 70 ($sw * 1.08) $true
$imgs.Values | % { $_.Dispose() }

$bmp.Save((Join-Path $Repo 'docs\media\hero.png'), [System.Drawing.Imaging.ImageFormat]::Png)
$g.Dispose(); $bmp.Dispose()
'ok'
