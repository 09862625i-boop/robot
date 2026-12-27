# ניקיון למחשב – הפעולות עצמן, בלי מסך. נטען גם בחלון וגם ברקע.
$ErrorActionPreference = 'Stop'
$KIND = @{}
foreach ($p in @{ img = 'jpg jpeg png gif bmp webp heic tif tiff'; vid = 'mp4 mov avi mkv wmv m4v 3gp webm mpg mpeg'; aud = 'mp3 wav m4a ogg opus wma flac aac amr'
    doc = 'pdf doc docx xls xlsx xlsm csv ppt pptx pps ppsx txt rtf odt'; zip = 'zip rar 7z iso'; app = 'exe msi msix apk' }.GetEnumerator()) { foreach ($e in $p.Value.Split(' ')) { $KIND[".$e"] = $p.Key } }

function Get-Roots {
  $r = New-Object System.Collections.ArrayList
  foreach ($n in 'Desktop', 'MyDocuments', 'MyPictures', 'MyVideos', 'MyMusic') { [void]$r.Add([Environment]::GetFolderPath($n)) }
  $up = [Environment]::GetFolderPath('UserProfile')
  foreach ($d in (New-Object IO.DirectoryInfo $up).GetDirectories()) {
    if ($d.Name -eq 'AppData' -or $d.Name[0] -eq '.' -or ($d.Attributes -band [IO.FileAttributes]'Hidden, System')) { continue }
    [void]$r.Add($d.FullName)
  }
  $r = @($r | Where-Object { $_ -and (Test-Path -LiteralPath $_) } | Sort-Object -Unique)
  # a folder that is inside another folder of the list is scanned only once
  return @($r | Where-Object { $me = $_; -not @($r | Where-Object { $me -ne $_ -and $me.StartsWith($_.TrimEnd('\') + '\', 'OrdinalIgnoreCase') }).Count })
}

function Get-DownloadsPath {
  $v = $null
  try { $v = (Get-ItemProperty 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\User Shell Folders').'{374DE290-123F-4565-9164-39C4925E467B}' } catch {}
  if (-not $v) { $v = '%USERPROFILE%\Downloads' }
  return [Environment]::ExpandEnvironmentVariables($v)
}

function Scan-Files([string[]]$roots, $progress) {
  $out = New-Object System.Collections.ArrayList
  $dl = (Get-DownloadsPath).TrimEnd('\') + '\'
  $stack = New-Object System.Collections.Stack
  foreach ($r in $roots) { $stack.Push((New-Object IO.DirectoryInfo $r)) }
  $skip = [IO.FileAttributes]'Hidden, System'
  while ($stack.Count) {
    $d = $stack.Pop()
    try { $subs = $d.GetDirectories(); $fs = $d.GetFiles() } catch { continue }
    $names = @{}; foreach ($f in $fs) { $names[$f.Name] = 1 }
    # an unpacked browser extension (such as the home filter) must stay whole
    if ($names['manifest.json'] -or $d.Name -match 'mesanen|mishmeret') { continue }
    foreach ($s in $subs) {
      if (($s.Attributes -band $skip) -or $s.Name[0] -eq '.' -or $s.Name -eq 'node_modules' -or $s.Name -eq 'AppData') { continue }
      if ($s.Attributes -band [IO.FileAttributes]::ReparsePoint) { try { if ((Get-Item -LiteralPath $s.FullName -Force).LinkType) { continue } } catch { continue } }
      $stack.Push($s)
    }
    foreach ($f in $fs) {
      $a = [int]$f.Attributes
      # 0x400000 / 0x1000: kept only in the cloud, takes no room here
      if (($a -band 6) -or ($a -band 0x401000)) { continue }
      $x = $f.Extension.ToLowerInvariant()
      if ($x -eq '.lnk' -or $x -eq '.url' -or $f.Length -eq 0) { continue }
      $k = $KIND[$x]; if (-not $k) { $k = 'other' }
      [void]$out.Add([pscustomobject]@{ path = $f.FullName; name = $f.Name; dir = $d.FullName; size = [long]$f.Length; time = $f.LastWriteTime; kind = $k; dl = $f.FullName.StartsWith($dl, 'OrdinalIgnoreCase'); grp = 0; extra = $false })
    }
    if ($progress) { $progress.n = $out.Count }
  }
  return , $out
}

function Get-Hash([string]$path, [bool]$full) {
  $s = New-Object IO.FileStream($path, 'Open', 'Read', 'ReadWrite', 1048576)
  try {
    $h = [Security.Cryptography.SHA256]::Create()
    if ($full) { return [Convert]::ToBase64String($h.ComputeHash($s)) }
    $b = New-Object byte[] 65536; $n = $s.Read($b, 0, 65536)
    return [Convert]::ToBase64String($h.ComputeHash($b, 0, $n))
  } finally { $s.Dispose() }
}

# exact copies only: same size, same beginning, same everything
function Find-Dups($files, $progress) {
  $bySize = @{}; $groups = New-Object System.Collections.ArrayList
  foreach ($f in $files) { if ($f.kind -eq 'other') { continue }; if (-not $bySize[$f.size]) { $bySize[$f.size] = New-Object System.Collections.ArrayList }; [void]$bySize[$f.size].Add($f) }
  $c = @($bySize.Values | Where-Object { $_.Count -gt 1 }); $i = 0
  foreach ($g in $c) {
    $i++; if ($progress) { $progress.n = $i; $progress.of = $c.Count }
    $parts = @(, @($g))
    foreach ($full in $false, $true) {
      $next = @()
      foreach ($p in $parts) {
        $m = @{}
        foreach ($f in $p) { try { $h = Get-Hash $f.path $full } catch { continue }; if (-not $m[$h]) { $m[$h] = New-Object System.Collections.ArrayList }; [void]$m[$h].Add($f) }
        foreach ($v in $m.Values) { if ($v.Count -gt 1) { $next += , @($v) } }
      }
      $parts = $next
      if (-not $parts.Count) { break }
    }
    foreach ($p in $parts) {
      # the one to keep: not named "(1)" or "copy", not in Downloads, the oldest
      $s = @($p | Sort-Object @{ e = { [int]($_.name -match '\(\d+\)|עותק|copy') } }, @{ e = { [int]$_.dl } }, time, @{ e = { $_.path.Length } })
      [void]$groups.Add($s)
    }
  }
  return , $groups
}

function Remove-ToBin([string[]]$paths, $progress) {
  Add-Type -AssemblyName Microsoft.VisualBasic
  $ok = New-Object System.Collections.ArrayList; $bad = New-Object System.Collections.ArrayList
  foreach ($p in $paths) {
    try { if (Test-Path -LiteralPath $p) { [Microsoft.VisualBasic.FileIO.FileSystem]::DeleteFile($p, 'OnlyErrorDialogs', 'SendToRecycleBin', 'ThrowException') } } catch {}
    if (Test-Path -LiteralPath $p) { [void]$bad.Add($p) } else { [void]$ok.Add($p) }
    if ($progress) { $progress.n = $ok.Count + $bad.Count; $progress.of = $paths.Count }
  }
  return [pscustomobject]@{ ok = @($ok); bad = @($bad) }
}

function Get-BinInfo {
  $sid = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value; $n = 0; $s = [long]0
  foreach ($d in [IO.DriveInfo]::GetDrives()) {
    if ($d.DriveType -ne 'Fixed' -or -not $d.IsReady) { continue }
    $p = Join-Path $d.Name "`$Recycle.Bin\$sid"
    foreach ($i in @(Get-ChildItem -LiteralPath $p -Force -ErrorAction SilentlyContinue | Where-Object { $_.Name -like '$R*' })) {
      $n++; if ($i.PSIsContainer) { $m = Get-ChildItem -LiteralPath $i.FullName -Recurse -File -Force -ErrorAction SilentlyContinue | Measure-Object Length -Sum; $s += [long]$m.Sum } else { $s += $i.Length }
    }
  }
  return [pscustomobject]@{ count = $n; size = $s }
}
function Clear-Bin { try { Clear-RecycleBin -Force -ErrorAction Stop } catch {}; return (Get-BinInfo) }

# ---- leftovers that Windows and Chrome no longer need ----
function Get-JunkFiles {
  $la = $env:LOCALAPPDATA; $old = (Get-Date).AddDays(-2)
  $src = @([IO.Path]::GetTempPath(), (Join-Path $la 'CrashDumps'), (Join-Path $la 'Microsoft\Windows\WER\ReportArchive'), (Join-Path $la 'Microsoft\Windows\WER\ReportQueue'))
  $chrome = @()
  if (-not (Get-Process chrome -ErrorAction SilentlyContinue)) {
    foreach ($p in @(Get-ChildItem -LiteralPath (Join-Path $la 'Google\Chrome\User Data') -Directory -ErrorAction SilentlyContinue)) { foreach ($c in 'Cache\Cache_Data', 'Code Cache', 'GPUCache') { $chrome += (Join-Path $p.FullName $c) } }
  }
  $out = New-Object System.Collections.ArrayList
  $stack = New-Object System.Collections.Stack
  foreach ($s in $src) { if (Test-Path -LiteralPath $s) { $stack.Push(@($s, $true)) } }
  foreach ($s in $chrome) { if (Test-Path -LiteralPath $s) { $stack.Push(@($s, $false)) } }
  while ($stack.Count) {
    $q = $stack.Pop(); $d = New-Object IO.DirectoryInfo $q[0]
    try { $subs = $d.GetDirectories(); $fs = $d.GetFiles() } catch { continue }
    foreach ($s in $subs) { if (-not ($s.Attributes -band [IO.FileAttributes]::ReparsePoint)) { $stack.Push(@($s.FullName, $q[1])) } }
    foreach ($f in $fs) { if (-not $q[1] -or ($f.LastWriteTime -lt $old -and $f.CreationTime -lt $old)) { [void]$out.Add([pscustomobject]@{ path = $f.FullName; size = [long]$f.Length }) } }
  }
  return , $out
}
function Remove-Junk {
  $freed = [long]0
  foreach ($f in (Get-JunkFiles)) { try { [IO.File]::Delete($f.path); $freed += $f.size } catch {} }
  return $freed
}

# ---- installed programs ----
$KEEP = 'Google Chrome|WebView2|Microsoft Edge|Visual C\+\+|\.NET|Windows |Driver|Realtek|Intel|NVIDIA|AMD |Synaptics|Dolby|Update Health|OneDrive|Claude'
function Get-Programs {
  $out = New-Object System.Collections.ArrayList; $seen = @{}
  foreach ($k in 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall', 'HKLM:\SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall', 'HKCU:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall') {
    foreach ($i in @(Get-ChildItem $k -ErrorAction SilentlyContinue)) {
      $n = "$($i.GetValue('DisplayName'))".Trim(); $u = "$($i.GetValue('UninstallString'))".Trim()
      if (-not $n -or -not $u -or $i.GetValue('SystemComponent') -eq 1 -or $i.GetValue('ParentKeyName') -or $n -match '\(KB\d+\)' -or $seen[$n]) { continue }
      $seen[$n] = 1; $s = [long]0; try { $s = [long]$i.GetValue('EstimatedSize') * 1024 } catch {}
      [void]$out.Add([pscustomobject]@{ name = $n; size = $s; type = 'win'; id = $u; lock = [bool]($n -match $KEEP) })
    }
  }
  $start = @{}; try { foreach ($a in Get-StartApps) { if ($a.AppID -match '^(.+)!') { $start[$Matches[1]] = $a.Name } } } catch {}
  try {
    foreach ($a in Get-AppxPackage) {
      $n = $start[$a.PackageFamilyName]
      if (-not $n -or $a.IsFramework -or $a.NonRemovable -or $a.SignatureKind -eq 'System' -or $seen[$n]) { continue }
      $seen[$n] = 1
      [void]$out.Add([pscustomobject]@{ name = $n; size = [long]0; type = 'store'; id = $a.PackageFullName; lock = [bool]("$n $($a.Name)" -match "$KEEP|WindowsStore|DesktopAppInstaller|SecHealthUI") })
    }
  } catch {}
  return , @($out | Sort-Object name)
}
# splits an uninstall line to a program and its arguments
function Split-Command([string]$c) {
  $c = [Environment]::ExpandEnvironmentVariables($c)
  if ($c -match '^\s*"([^"]+)"\s*(.*)$' -or $c -match '^\s*(.+?\.exe)\b\s*(.*)$') { $f = $Matches[1]; $a = $Matches[2] } else { $f = $c; $a = '' }
  if ($f -match 'msiexec') { $a = $a -replace '(?i)/I\s*\{', '/X{' }
  return @($f, $a)
}

# ---- notifications ----
$NKEY = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Notifications\Settings'
$PKEY = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\PushNotifications'
$SYSN = @{ 'Windows.SystemToast.SecurityAndMaintenance' = 'אבטחה ותחזוקה של המחשב'; 'Windows.Defender.SecurityCenter' = 'אנטי וירוס של Windows'; 'Microsoft.Windows.Defender' = 'אנטי וירוס של Windows'
  'Windows.SystemToast.AutoPlay' = 'חיבור דיסק-און-קי או מצלמה'; 'Windows.SystemToast.Suggested' = 'הצעות וטיפים של Windows'; 'Windows.SystemToast.StartupApp' = 'תוכנות שנפתחות לבד'
  'Windows.SystemToast.BdeUnlock' = 'נעילת כוננים'; 'Windows.SystemToast.LowDisk' = 'המקום במחשב עומד להיגמר'; 'Windows.SystemToast.Print.Notification' = 'מדפסת'; 'Windows.SystemToast.BthQuickPair' = 'בלוטוס' ; 'Windows.SystemToast.WindowsUpdate.MoNotification' = 'עדכוני Windows'; 'Windows.ActionCenter.SmartOptOut' = 'הצעות לכיבוי התראות' }
# "Enabled=0" is the switch of Windows itself. It must not be written from here: Windows remembers it and only its own settings page can undo it.
# Hiding the pop-up, the list and the sound does the same for the user, works at once, and can be undone at once (tested on Windows 11).
$NSUB = 'Software\Microsoft\Windows\CurrentVersion\Notifications\Settings'
function Test-WinOff([string]$id) { $k = Get-Item -LiteralPath "$NKEY\$id" -ErrorAction SilentlyContinue; return [bool]($k -and $k.GetValue('Enabled') -eq 0) }
function Test-NotifOn([string]$id) {
  $k = Get-Item -LiteralPath "$NKEY\$id" -ErrorAction SilentlyContinue
  return -not ($k -and ($k.GetValue('Enabled') -eq 0 -or $k.GetValue('ShowBanner') -eq 0))
}
function Set-Notif([string[]]$ids, [bool]$on) {
  foreach ($id in $ids) {
    $sub = [Microsoft.Win32.Registry]::CurrentUser.CreateSubKey("$NSUB\$id")
    try {
      $sub.SetValue('ShowBanner', [int]$on, 'DWord'); $sub.SetValue('ShowInActionCenter', [int]$on, 'DWord')
      if ($on) { $sub.DeleteValue('SoundFile', $false) } else { $sub.SetValue('SoundFile', '', 'String') }
    } finally { $sub.Close() }
  }
}
function Test-AllNotif { $k = Get-Item $PKEY -ErrorAction SilentlyContinue; return -not ($k -and $k.GetValue('ToastEnabled') -eq 0) }
# everyone at once: remembers who was on, and brings back exactly them
function Set-AllNotif([bool]$on) {
  $my = [Microsoft.Win32.Registry]::CurrentUser.CreateSubKey('Software\NikayonPC')
  $k = [Microsoft.Win32.Registry]::CurrentUser.CreateSubKey('Software\Microsoft\Windows\CurrentVersion\PushNotifications')
  try {
    if ($on) { $l = @($my.GetValue('Muted') | Where-Object { $_ }); if ($l.Count) { Set-Notif $l $true }; $my.DeleteValue('Muted', $false) }
    elseif (Test-AllNotif) {
      $ids = @(); try { $ids += @(Get-StartApps | ForEach-Object { $_.AppID }) } catch {}
      $r = [Microsoft.Win32.Registry]::CurrentUser.OpenSubKey($NSUB); if ($r) { $ids += $r.GetSubKeyNames(); $r.Close() }
      $ids = @($ids | Sort-Object -Unique | Where-Object { Test-NotifOn $_ })
      $my.SetValue('Muted', [string[]]$ids, 'MultiString'); Set-Notif $ids $false
    }
    $k.SetValue('ToastEnabled', [int]$on, 'DWord')
  } finally { $k.Close(); $my.Close() }
}
function Get-NotifApps {
  $names = @{}; try { foreach ($a in Get-StartApps) { $names[$a.AppID] = $a.Name } } catch {}
  $ids = New-Object System.Collections.ArrayList; $used = @{}
  $root = [Microsoft.Win32.Registry]::CurrentUser.OpenSubKey('Software\Microsoft\Windows\CurrentVersion\Notifications\Settings')
  if ($root) { foreach ($i in $root.GetSubKeyNames()) { $used[$i] = 1; [void]$ids.Add($i) }; $root.Close() }
  foreach ($i in $names.Keys) { if (-not $used[$i]) { [void]$ids.Add($i) } }
  $by = @{}
  foreach ($i in $ids) {
    $n = $SYSN[$i]; if (-not $n) { $n = $names[$i] }
    if (-not $n) { $k = Get-Item -LiteralPath "HKCU:\Software\Classes\AppUserModelId\$i" -ErrorAction SilentlyContinue; if ($k) { $n = "$($k.GetValue('DisplayName'))"; if ($n -match '^@|ms-resource') { $n = '' } } }
    if (-not $n -and $i -match '^Chrome') { $n = 'Google Chrome' }
    if (-not $n) { continue }
    # things that never notify: help pages, uninstallers, web links
    if (-not $used[$i] -and ($i -match '\.(url|chm|txt|html?|msc|cpl)$|^https?:' -or $n -match 'Uninstall|הסרת|Help|Readme')) { continue }
    if (-not $by[$n]) { $by[$n] = [pscustomobject]@{ name = $n; ids = @(); on = $true; main = $false; wa = $false } }
    $o = $by[$n]; $o.ids += $i
    if (-not (Test-NotifOn $i)) { $o.on = $false }
    # an app that really sent something has more in its key than the three values that are written from here
    if ($used[$i]) { $q = Get-Item -LiteralPath "$NKEY\$i" -ErrorAction SilentlyContinue; if ($SYSN[$i] -or ($q -and @($q.GetValueNames() | Where-Object { $_ -notin 'ShowBanner', 'ShowInActionCenter', 'SoundFile' }).Count)) { $o.main = $true } }
    if ("$n $i" -match 'WhatsApp|וואטסאפ') { $o.main = $true; $o.wa = $true }
    if ("$n" -match '^(Google Chrome|Claude|Outlook|Telegram|Zoom|Microsoft Teams)') { $o.main = $true }
  }
  return , @($by.Values | Sort-Object @{ e = { -not $_.wa } }, name)
}

# sites that asked, inside Chrome, to show notifications
function Get-ChromeBlocked { $k = Get-Item 'HKCU:\Software\Policies\Google\Chrome\NotificationsBlockedForUrls' -ErrorAction SilentlyContinue; if ($k) { return @($k.GetValueNames() | ForEach-Object { "$($k.GetValue($_))" }) } else { return @() } }
$SITES = @{ 'https://web.whatsapp.com' = 'וואטסאפ (בתוך כרום)'; 'https://mail.google.com' = 'ג׳ימייל'; 'https://calendar.google.com' = 'יומן גוגל'; 'https://claude.ai' = 'קלוד (בתוך כרום)'; 'https://meet.google.com' = 'שיחות וידאו של גוגל' }
function Get-NotifSites {
  Add-Type -AssemblyName System.Web.Extensions
  $u = @{}; $blocked = @(Get-ChromeBlocked)
  foreach ($b in $blocked) { if ($b) { $u[$b] = $false } }
  foreach ($f in @(Get-ChildItem (Join-Path $env:LOCALAPPDATA 'Google\Chrome\User Data\*\Preferences') -ErrorAction SilentlyContinue)) {
    try {
      $j = New-Object System.Web.Script.Serialization.JavaScriptSerializer; $j.MaxJsonLength = [int]::MaxValue; $j.RecursionLimit = 1000
      $p = $j.DeserializeObject([IO.File]::ReadAllText($f.FullName, [Text.Encoding]::UTF8))
      $n = $p['profile']['content_settings']['exceptions']['notifications']
      foreach ($e in @($n.Keys)) { if ($n[$e]['setting'] -eq 1 -and $e -match '^(https://[^,/]+?)(:443)?,') { $s = $Matches[1]; if (-not $u.ContainsKey($s)) { $u[$s] = $true } } }
    } catch {}
  }
  return , @($u.Keys | ForEach-Object { $n = $SITES[$_]; if (-not $n) { $n = $_ -replace '^https://(www\.)?', '' }; [pscustomobject]@{ name = $n; url = $_; on = $u[$_] } } | Sort-Object @{ e = { $_.url -notmatch 'whatsapp' } }, name)
}

function Size-Text([double]$b) {
  if ($b -ge 1e9) { return ('{0:0.0} ג׳יגה' -f ($b / 1e9)) }; if ($b -ge 1e6) { return ('{0:0} מגה' -f ($b / 1e6)) }
  if ($b -le 0) { return '0' }; return ('{0:0} ק״ב' -f [Math]::Max(1, $b / 1e3))
}
function Count-Text([int]$n, [string]$one, [string]$many) { if ($n -eq 1) { return $one }; return ('{0:N0} {1}' -f $n, $many) }

$BASE = 'https://09862625i-boop.github.io/robot/updates/pc-nikayon/'
function Get-Update([string]$dir) {
  [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
  $v = (Invoke-WebRequest -UseBasicParsing -Uri ($BASE + 'version.json?t=' + [DateTime]::UtcNow.Ticks) -TimeoutSec 20).Content | ConvertFrom-Json
  $mine = [IO.File]::ReadAllText((Join-Path $dir 'version.txt')).Trim()
  if ([version]$v.version -gt [version]$mine) { return $v }
}
function Install-Update([string]$dir, $v) {
  $t = Join-Path ([IO.Path]::GetTempPath()) ('nikayon-' + [guid]::NewGuid().ToString('N')); [void](New-Item -ItemType Directory $t)
  try {
    [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
    $z = Join-Path $t 'files.zip'
    Invoke-WebRequest -UseBasicParsing -Uri ($BASE + 'files.zip?t=' + [DateTime]::UtcNow.Ticks) -OutFile $z -TimeoutSec 120
    if ((Get-FileHash -LiteralPath $z -Algorithm SHA256).Hash -ne $v.sha256) { throw 'hash' }
    Expand-Archive -LiteralPath $z -DestinationPath (Join-Path $t 'f') -Force
    if (-not (Test-Path (Join-Path $t 'f\app.ps1'))) { throw 'files' }
    Copy-Item (Join-Path $t 'f\*') $dir -Force
    return $true
  } finally { Remove-Item -LiteralPath $t -Recurse -Force -ErrorAction SilentlyContinue }
}
