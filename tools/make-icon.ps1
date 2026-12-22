Add-Type -AssemblyName System.Drawing

$src = 'C:\Users\猫跟铃铛\xwechat_files\wxid_pc9hl401c9uq22_f400\temp\RWTemp\2026-12\e8daa0a86dbec1a27c930595bc9fa692\127229d7293a484f226bc3de5d80bb0d.png'
$root = 'Y:\yu\ApplicationCode\PawPrint\app\src\main\res'

$img = [System.Drawing.Bitmap]::new($src)
$W = $img.Width; $H = $img.Height

# 1. 行列投影找爪印包围盒（背景暖白 #FBF5EE，差值 >120 才算主体）
$rect = [System.Drawing.Rectangle]::new(0, 0, $W, $H)
$data = $img.LockBits($rect, [System.Drawing.Imaging.ImageLockMode]::ReadOnly, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
$buf = New-Object int[] ($W * $H)
[System.Runtime.InteropServices.Marshal]::Copy($data.Scan0, $buf, 0, $buf.Length)
$img.UnlockBits($data)

$col = New-Object int[] $W
$row = New-Object int[] $H
for ($y = 0; $y -lt $H; $y++) {
    $o = $y * $W
    for ($x = 0; $x -lt $W; $x++) {
        $p = $buf[$o + $x]
        $r = ($p -shr 16) -band 255; $g = ($p -shr 8) -band 255; $b = $p -band 255
        $d = [math]::Abs($r - 251) + [math]::Abs($g - 245) + [math]::Abs($b - 238)
        if ($d -gt 120) { $col[$x]++; $row[$y]++ }
    }
}
$minX = -1; $maxX = -1; $minY = -1; $maxY = -1
for ($x = 0; $x -lt $W; $x++) { if ($col[$x] -gt 20) { if ($minX -lt 0) { $minX = $x }; $maxX = $x } }
for ($y = 0; $y -lt $H; $y++) { if ($row[$y] -gt 20) { if ($minY -lt 0) { $minY = $y }; $maxY = $y } }
"bbox: $minX,$minY -> $maxX,$maxY"

# 2. 正方形裁切，四周留 ~10% 呼吸位（爪印占图标 83%）
$side = [math]::Round([math]::Max($maxX - $minX, $maxY - $minY) * 1.20)
$cx = ($minX + $maxX) / 2.0; $cy = ($minY + $maxY) / 2.0
$cropX = [int][math]::Round($cx - $side / 2.0)
$cropY = [int][math]::Round($cy - $side / 2.0)
$cropX = [math]::Max(0, [math]::Min($cropX, $W - $side))
$cropY = [math]::Max(0, [math]::Min($cropY, $H - $side))
$cropRect = [System.Drawing.Rectangle]::new($cropX, $cropY, $side, $side)
"crop: x=$cropX y=$cropY side=$side"

function Draw-Icon {
    param([int]$size, [string]$path, [string]$shape)

    $bmp = [System.Drawing.Bitmap]::new($size, $size, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.Clear([System.Drawing.Color]::Transparent)

    if ($shape -ne 'full') {
        $gp = [System.Drawing.Drawing2D.GraphicsPath]::new()
        if ($shape -eq 'circle') {
            $gp.AddEllipse(0, 0, $size, $size)
        } else {
            $r = [math]::Round($size * 0.22); $d = $r * 2
            $gp.AddArc(0, 0, $d, $d, 180, 90)
            $gp.AddArc($size - $d, 0, $d, $d, 270, 90)
            $gp.AddArc($size - $d, $size - $d, $d, $d, 0, 90)
            $gp.AddArc(0, $size - $d, $d, $d, 90, 90)
            $gp.CloseFigure()
        }
        $g.SetClip($gp)
    }
    $dest = [System.Drawing.Rectangle]::new(0, 0, $size, $size)
    $g.DrawImage($img, $dest, $cropRect, [System.Drawing.GraphicsUnit]::Pixel)
    $g.Dispose()

    $dir = [System.IO.Path]::GetDirectoryName($path)
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
    $bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()
}

$densities = [ordered]@{ 'mdpi' = 48; 'hdpi' = 72; 'xhdpi' = 96; 'xxhdpi' = 144; 'xxxhdpi' = 192 }
foreach ($k in $densities.Keys) {
    $s = $densities[$k]
    Draw-Icon -size $s -path "$root\mipmap-$k\ic_launcher.png" -shape 'roundrect'
    Draw-Icon -size $s -path "$root\mipmap-$k\ic_launcher_round.png" -shape 'circle'
}

# 自适应图标前景：整幅铺到 108dp 画布
$fg = [ordered]@{ 'mdpi' = 108; 'hdpi' = 162; 'xhdpi' = 216; 'xxhdpi' = 324; 'xxxhdpi' = 432 }
foreach ($k in $fg.Keys) {
    Draw-Icon -size $fg[$k] -path "$root\drawable-$k\ic_launcher_fore.png" -shape 'full'
}

Draw-Icon -size 512 -path 'Y:\yu\ApplicationCode\PawPrint\docs\M0-应用图标.png' -shape 'roundrect'
$img.Dispose()
"icons done"
