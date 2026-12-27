# מכין מחשב מדומה: קבצים, תוכנה בשם WhatsApp, פרופיל כרום. ואז מתקין ובודק.
$ErrorActionPreference = 'Stop'; $f = 0
function Ok($t, $c) { if ($c) { Write-Host "ok   $t" } else { Write-Host "FAIL $t"; $script:f++ } }
$env:SHOTS = "$PWD\shots"; [void](mkdir $env:SHOTS -Force); $u = $env:USERPROFILE
Add-Type -AssemblyName System.Drawing
foreach ($d in 'Desktop', 'Documents', 'Pictures', 'Downloads', 'Videos', 'תיקייה שלי') { [void](mkdir "$u\$d" -Force) }
$i = 0; foreach ($n in 'חתונה של דוד', 'טיול לכנרת', 'חנוכה תשפז') { $i++; $b = New-Object Drawing.Bitmap 900, 700; $g = [Drawing.Graphics]::FromImage($b); $g.Clear([Drawing.Color]::FromArgb(60 * $i, 120, 200 - 50 * $i)); $g.FillEllipse([Drawing.Brushes]::Gold, 200, 150, 400, 400); $b.Save("$u\Pictures\$n.jpg", 'Jpeg') }
Copy-Item -LiteralPath "$u\Pictures\חתונה של דוד.jpg" "$u\Downloads\חתונה של דוד (1).jpg"
[IO.File]::WriteAllText("$u\Documents\מבחן [כיתה ז].docx", 'abc' * 5000); Copy-Item -LiteralPath "$u\Documents\מבחן [כיתה ז].docx" -Destination "$u\Desktop\מבחן כיתה ז - עותק.docx"; Copy-Item -LiteralPath "$u\Documents\מבחן [כיתה ז].docx" -Destination "$u\Downloads\מבחן כיתה ז (2).docx"
[IO.File]::WriteAllText("$u\Documents\תכנית.pdf", 'x' * 90000); [IO.File]::WriteAllBytes("$u\Videos\סרטון.mp4", (New-Object byte[] 60MB)); [IO.File]::WriteAllText("$u\תיקייה שלי\זמירות.mp3", 'y' * 7000)
[void](mkdir "$u\Downloads\mesanen\x" -Force); [IO.File]::WriteAllText("$u\Downloads\mesanen\parochet.jpg", 'zzz'); [void](mkdir "$u\Downloads\ext" -Force); '{}' | Set-Content "$u\Downloads\ext\manifest.json"; [IO.File]::WriteAllText("$u\Downloads\ext\p.jpg", 'zzz')
$old = "$env:TEMP\old.tmp"; [IO.File]::WriteAllBytes($old, (New-Object byte[] 5MB)); (Get-Item $old).LastWriteTime = (Get-Item $old).CreationTime = (Get-Date).AddDays(-9); $new = "$env:TEMP\new.tmp"; 'a' | Set-Content $new
[void](New-Item 'HKCU:\Software\Classes\AppUserModelId\WhatsApp.Test' -Force); New-ItemProperty 'HKCU:\Software\Classes\AppUserModelId\WhatsApp.Test' DisplayName -Value 'WhatsApp' | Out-Null
[void](New-Item 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Notifications\Settings\WhatsApp.Test' -Force); [void](New-Item 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Notifications\Settings\Windows.SystemToast.SecurityAndMaintenance' -Force)
$pd = "$env:LOCALAPPDATA\Google\Chrome\User Data\Default"; [void](mkdir $pd -Force)
[IO.File]::WriteAllText("$pd\Preferences", '{"a":{"X":1,"x":2},"profile":{"content_settings":{"exceptions":{"notifications":{"https://web.whatsapp.com:443,*":{"setting":1},"https://mail.google.com:443,*":{"setting":1},"https://spam.example.com:443,*":{"setting":2}}}}}}')

# install exactly as a user does: open the ZIP, double click
Expand-Archive "$PWD\out\nikayon-pc.zip" "$PWD\z"; $bat = (Get-ChildItem "$PWD\z" -Filter *.bat).FullName; Ok "bat $bat" ($bat -match 'התקנה')
Start-Process cmd.exe "/c `"$bat`""
$lnk = Join-Path ([Environment]::GetFolderPath('Desktop')) 'ניקיון.lnk'
for ($k = 0; $k -lt 60 -and -not (Test-Path -LiteralPath $lnk); $k++) { Start-Sleep 1 }
Ok 'desktop icon' (Test-Path -LiteralPath $lnk); $app = "$env:LOCALAPPDATA\Nikayon"
Start-Sleep 12; $p = @(Get-CimInstance Win32_Process -Filter "name='powershell.exe'" | Where-Object { $_.CommandLine -match 'Nikayon\\app\.ps1' }); Ok "opened by the icon ($($p.Count))" ($p.Count -eq 1)
if ($p) { Ok "window title: $((Get-Process -Id $p[0].ProcessId).MainWindowTitle)" ((Get-Process -Id $p[0].ProcessId).MainWindowTitle -eq 'ניקיון'); Stop-Process -Id $p[0].ProcessId -Force }

. "$app\lib.ps1"
$r = Get-Roots; Write-Host "roots: $($r -join ' | ')"; $files = Scan-Files $r $null
Ok "scan $($files.Count)" ($files.Count -ge 9); Ok 'filter files untouched' (-not @($files | Where-Object { $_.path -match 'mesanen|\\ext\\' }).Count); Ok 'temp and AppData not listed' (-not @($files | Where-Object { $_.path -match 'AppData' }).Count)
Ok 'msi' ((Split-Command 'MsiExec.exe /I{AB-1}')[1] -eq '/X{AB-1}'); $c = Split-Command 'C:\Program Files\A b\unins000.exe /S'; Ok 'path with spaces' ($c[0] -eq 'C:\Program Files\A b\unins000.exe' -and $c[1] -eq '/S')
# does Windows itself accept the switch?
Get-Service Wpn* | ForEach-Object { Write-Host "service $($_.Name) $($_.Status)"; try { Start-Service $_.Name } catch {} }; Write-Host (Get-CimInstance Win32_OperatingSystem).Caption
[void][Windows.UI.Notifications.ToastNotificationManager, Windows.UI.Notifications, ContentType = WindowsRuntime]
$aid = 'WhatsApp.Test'
[void][Windows.UI.Notifications.ToastNotification, Windows.UI.Notifications, ContentType = WindowsRuntime]; [void][Windows.Data.Xml.Dom.XmlDocument, Windows.Data.Xml.Dom, ContentType = WindowsRuntime]
# sends a real notification and asks Windows whether it was accepted
function St {
  $m = [Windows.UI.Notifications.ToastNotificationManager]; try { $m::History.Clear($aid) } catch {}
  $x = New-Object Windows.Data.Xml.Dom.XmlDocument; $x.LoadXml('<toast><visual><binding template="ToastGeneric"><text>x</text></binding></visual></toast>')
  $n = $m::CreateToastNotifier($aid); try { $n.Show((New-Object Windows.UI.Notifications.ToastNotification $x)) } catch { Write-Host "show: $($_.Exception.Message)" }
  Start-Sleep 2; $h = '?'; try { $h = @($m::History.GetHistory($aid)).Count } catch { $h = $_.Exception.Message }
  $g = '?'; try { $g = [Windows.UI.Notifications.ToastNotifier].GetProperty('Setting').GetValue($n) } catch { $g = $_.Exception.InnerException.Message }
  return "setting=$g arrived=$h"
}
[void](St); $a = St; Ok "windows: on $a" ($a -match 'arrived=1')
Set-Notif $aid $false; $a = St; Ok "windows: off $a" ($a -match 'arrived=0'); Set-Notif $aid $true; $a = St; Ok "windows: on again $a" ($a -match 'arrived=1')
Set-AllNotif $false; $a = St; Ok "windows: all off $a" ($a -match 'arrived=0'); Set-AllNotif $true; $a = St; Ok "windows: all on $a" ($a -match 'arrived=1')
$q = Start-Process powershell.exe "-NoProfile -ExecutionPolicy Bypass -STA -File `"$app\app.ps1`" -Test `"$PWD\test\ui.ps1`"" -PassThru -NoNewWindow; [void]$q.Handle; if (-not $q.WaitForExit(300000)) { Stop-Process -Id $q.Id -Force }; Ok "ui exit $($q.ExitCode)" ($q.ExitCode -eq 0)
Ok 'old temp removed' (-not (Test-Path $old)); Ok 'new temp kept' (Test-Path $new); Ok 'filter files still there' (Test-Path "$u\Downloads\mesanen\parochet.jpg")
Write-Host "TOTAL FAILS $f"; exit $f
