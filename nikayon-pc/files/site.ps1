# רץ עם אישור מנהל: מוסיף או מוריד אתר אחד מרשימת "אתרים בלי התראות" של כרום. לא נוגע בשום הגדרה אחרת.
param([string]$Sid, [string]$Url, [string]$On)
$ErrorActionPreference = 'Stop'
if ($Sid -notmatch '^S-1-[0-9-]+$' -or $Url -notmatch '^https://[A-Za-z0-9.:-]+$') { exit 1 }
$p = "$Sid\Software\Policies\Google\Chrome\NotificationsBlockedForUrls"
$k = [Microsoft.Win32.Registry]::Users.CreateSubKey($p)
$l = @($k.GetValueNames() | ForEach-Object { "$($k.GetValue($_))" } | Where-Object { $_ -and $_ -ne $Url })
if ($On -ne '1') { $l += $Url }
foreach ($n in $k.GetValueNames()) { $k.DeleteValue($n) }
$i = 0; foreach ($u in $l) { $i++; $k.SetValue("$i", $u, 'String') }
$k.Close()
if (-not $l.Count) { [Microsoft.Win32.Registry]::Users.DeleteSubKey($p, $false) }
