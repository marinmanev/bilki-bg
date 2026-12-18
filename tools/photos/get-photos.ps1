# Сваля по една снимка с отворен лиценз за всяко растение от Wikimedia Commons.
# Заявките са на групи (до 50 заглавия), за да не се натоварват сървърите.
# overrides.json (по избор): {"id":"File:Име.jpg"} - ръчно избрана снимка.
param([string]$Only = '')
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$photos = Join-Path $root 'photos'
New-Item -ItemType Directory -Force $photos | Out-Null
$ua = 'BilkiBG/1.0 (educational Android app)'
$bad = 'map|distribution|herbari|BHL|k(ö|o|oe)hler|illustration|drawing|plate|tafel'
$okLic = '^(CC0|CC[ -]BY([ -]SA)?([ -]\d.*)?$|Public domain|PD)'
$info = 'prop=imageinfo&iiprop=url%7Cextmetadata%7Cmime&iiurlwidth=800&iiextmetadatafilter=Artist%7CLicenseShortName%7CLicenseUrl'

$list = Get-Content (Join-Path $PSScriptRoot 'plants.txt') -Encoding utf8 | Where-Object { $_ -match '\|' } |
    ForEach-Object { $a = $_.Trim().Split('|'); [pscustomobject]@{ id = $a[0]; name = $a[1] } }
if ($Only) { $sel = $Only.Split(','); $list = @($list | Where-Object { $sel -contains $_.id }) }

function Invoke-Polite([string]$Url, [string]$OutFile) {
    for ($i = 1; $i -le 5; $i++) {
        Start-Sleep -Milliseconds 700
        $p = @{ Uri = $Url; UserAgent = $ua; TimeoutSec = 60; SkipHttpErrorCheck = $true }
        if ($OutFile) { $p.OutFile = $OutFile; $p.PassThru = $true }
        $r = Invoke-WebRequest @p
        if ($r.StatusCode -eq 200) { if ($OutFile) { return $true } else { $j = $r.Content | ConvertFrom-Json; if ($j.query) { return $j }; Write-Host "API: $($j.error.code)" } }
        $ra = 0; [void][int]::TryParse("$($r.Headers['Retry-After'])", [ref]$ra)
        $wait = [Math]::Min(120, [Math]::Max($ra, 10 * $i))
        Write-Host "HTTP $($r.StatusCode), wait ${wait}s"
        Start-Sleep $wait
    }
    throw "Failed: $Url"
}
function Test-Ok($page) {
    $i = $page.imageinfo.Count ? $page.imageinfo[0] : $null
    $i -and $i.thumburl -and $i.mime -in 'image/jpeg', 'image/png' -and $i.extmetadata.LicenseShortName.value -match $okLic -and $page.title -notmatch $bad
}

$chosen = @{}
$file = @{}
$ovPath = Join-Path $PSScriptRoot 'overrides.json'
$ov = (Test-Path $ovPath) ? (Get-Content $ovPath -Raw -Encoding utf8 | ConvertFrom-Json -AsHashtable) : @{}
foreach ($p in $list) { if ($ov[$p.id]) { $file[$p.id] = $ov[$p.id] -replace '^File:', '' } }

$todo = @($list | Where-Object { !$file[$_.id] })
for ($k = 0; $k -lt $todo.Count; $k += 50) {
    $chunk = $todo[$k..([Math]::Min($k + 49, $todo.Count - 1))]
    $t = [uri]::EscapeDataString(($chunk.name -join '|'))
    $q = (Invoke-Polite "https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&prop=pageimages&piprop=name&pilimit=50&redirects=1&titles=$t").query
    foreach ($p in $chunk) {
        $title = $p.name
        foreach ($m in @($q.normalized) + @($q.redirects)) { if ($m -and $m.from -ceq $title) { $title = $m.to } }
        $pg = $q.pages | Where-Object title -CEQ $title | Select-Object -First 1
        if ($pg.pageimage) { $file[$p.id] = $pg.pageimage }
    }
}
$names = @($file.Values | Sort-Object -Unique)
$byTitle = @{}
for ($k = 0; $k -lt $names.Count; $k += 25) {
    $t = [uri]::EscapeDataString((($names[$k..([Math]::Min($k + 24, $names.Count - 1))] | ForEach-Object { "File:$_" }) -join '|'))
    $q = (Invoke-Polite "https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2&titles=$t&$info").query
    foreach ($pg in $q.pages) { $byTitle[($pg.title -replace '_', ' ')] = $pg }
}
foreach ($p in $list) {
    $pg = $file[$p.id] ? $byTitle["File:$($file[$p.id] -replace '_', ' ')"] : $null
    if ($pg -and (Test-Ok $pg)) { $chosen[$p.id] = $pg; continue }
    $s = [uri]::EscapeDataString("`"$($p.name)`" filetype:bitmap")
    $q = (Invoke-Polite "https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrnamespace=6&gsrlimit=15&gsrsearch=$s&$info").query
    $hit = $q.pages | Sort-Object index | Where-Object { Test-Ok $_ } | Select-Object -First 1
    if ($hit) { $chosen[$p.id] = $hit; Write-Host "fallback $($p.id): $($hit.title)" }
}

Add-Type -AssemblyName System.Drawing
$enc = [Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() | Where-Object MimeType -EQ 'image/jpeg'
$credPath = Join-Path $photos 'credits.json'
$cred = [ordered]@{}
if (Test-Path $credPath) { foreach ($c in (Get-Content $credPath -Raw -Encoding utf8 | ConvertFrom-Json)) { $cred[$c.id] = $c } }
$failed = @()
foreach ($p in $list) {
    $pg = $chosen[$p.id]
    if (!$pg) { $failed += $p.id; continue }
    $i = $pg.imageinfo[0]
    $dst = Join-Path $photos "$($p.id).jpg"
    $tmp = Join-Path ([IO.Path]::GetTempPath()) "bilki_$($p.id).tmp"
    try {
        if (!(Test-Path $dst) -or $cred[$p.id].title -ne $pg.title) {
            [void](Invoke-Polite $i.thumburl $tmp)
            $img = [Drawing.Image]::FromFile($tmp)
            try {
                $w = [Math]::Min(800, $img.Width); $h = [int]($img.Height * $w / $img.Width)
                $bmp = [Drawing.Bitmap]::new($w, $h)
                $gr = [Drawing.Graphics]::FromImage($bmp); $gr.InterpolationMode = 'HighQualityBicubic'; $gr.DrawImage($img, 0, 0, $w, $h); $gr.Dispose()
                foreach ($quality in 80, 70, 60, 50) {
                    $ep = [Drawing.Imaging.EncoderParameters]::new(1)
                    $ep.Param[0] = [Drawing.Imaging.EncoderParameter]::new([Drawing.Imaging.Encoder]::Quality, [long]$quality)
                    $bmp.Save($dst, $enc, $ep)
                    if ((Get-Item $dst).Length -le 250KB) { break }
                }
                $bmp.Dispose()
            } finally { $img.Dispose() }
            Remove-Item $tmp
        }
        $au = ([Net.WebUtility]::HtmlDecode(($i.extmetadata.Artist.value -replace '<[^>]*>', '')) -replace '\s+', ' ').Trim()
        if ($au.Length -gt 100) { $au = $au.Substring(0, 100) }
        $cred[$p.id] = [pscustomobject][ordered]@{
            id = $p.id; file = "$($p.id).jpg"; title = $pg.title; author = $au
            license = $i.extmetadata.LicenseShortName.value; licenseUrl = "$($i.extmetadata.LicenseUrl.value)"; source = $i.descriptionurl
        }
    } catch { $failed += $p.id; Write-Host "FAIL $($p.id): $_" }
}
ConvertTo-Json @($cred.Values) -Depth 3 | Set-Content $credPath -Encoding utf8
$files = Get-ChildItem $photos -Filter *.jpg
Write-Host "OK $($cred.Count); files $($files.Count); $([Math]::Round(($files | Measure-Object Length -Sum).Sum / 1MB, 1)) MB; failed: $($failed -join ', ')"
