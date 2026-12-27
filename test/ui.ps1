# רץ ב-GitHub Actions בלבד: מפעיל את החלון האמיתי, לוחץ ומצלם. לא נמצא בהתקנה.
$shots = $env:SHOTS; $script:uiErr = $null; $script:fails = 0
function Pump([scriptblock]$until, [int]$sec = 90) {
  $end = (Get-Date).AddSeconds($sec)
  while ((Get-Date) -lt $end) { $Win.Dispatcher.Invoke([Action] {}, 'ApplicationIdle'); if ($uiErr) { Write-Host "UI ERROR $uiErr"; $script:fails++; $script:uiErr = $null }; if (& $until) { return }; Start-Sleep -Milliseconds 40 }
  Write-Host "TIMEOUT waiting: $until"; $script:fails++
}
function Settle { $e = (Get-Date).AddSeconds(1.5); Pump { (Get-Date) -gt $e } }
function Shot([string]$n) {
  Settle; $r = New-Object Windows.Media.Imaging.RenderTargetBitmap ([int]$Win.ActualWidth), ([int]$Win.ActualHeight), 96, 96, ([Windows.Media.PixelFormats]::Pbgra32); $r.Render($Win)
  $e = New-Object Windows.Media.Imaging.PngBitmapEncoder; $e.Frames.Add([Windows.Media.Imaging.BitmapFrame]::Create($r)); $f = [IO.File]::Create("$shots\$n.png"); $e.Save($f); $f.Close()
}
function Ok([string]$t, $c) { if ($c) { Write-Host "ok   $t" } else { Write-Host "FAIL $t"; $script:fails++ } }
function Idle { $uiWait.Visibility -ne 'Visible' }
$Win.Show(); Pump { $S.files -and (Idle) }; Pump { $null -ne $S.groups }; Shot '1-home'
Ok "no fail on scan $lastAsk" (-not $lastAsk)
Do-Act 'cat:img'; Shot '2-images'
Ok 'thumbs' (@($S.table.Rows | Where-Object { $_['img'] -isnot [DBNull] }).Count -ge 1)
Do-Act 'cat:dup'; Do-Act 'extra'; Shot '3-dups'
$n = @(Get-Marked).Count; $first = [string]@(Get-Marked)[0]['path']; Ok "extras marked $n" ($n -eq 3)
Ok 'original kept' ($first -match '\(1\)|עותק|\(2\)')
$before = $S.bin.count; Delete-Marked; Pump { Idle }; Settle; Write-Host "ask: $lastAsk"
Ok 'deleted' (-not (Test-Path -LiteralPath $first)); Ok "bin $before -> $($S.bin.count)" ($S.bin.count -eq $before + 3); Ok 'no dups left' (-not @($S.files | Where-Object { $_.grp }).Count)
Do-Act 'cat:doc'; Do-Act 'all'; $S.table.Rows[0]['on'] = $false; Update-Foot; Shot '4-docs'; Do-Act 'cat:big'; Shot '4b-big'
Do-Act 'bin'; Shot '5-bin'; Do-Act 'empty'; Pump { Idle }; Ok "bin emptied $($S.bin.count)" ($S.bin.count -eq 0)
$j = $S.junk; Do-Act 'quick'; Pump { Idle }; Ok "junk $j -> $($S.junk)" ($S.junk -lt $j); Write-Host "ask: $lastAsk"
Do-Act 'programs'; Pump { $S.table }; Ok "programs $($S.table.Rows.Count)" ($S.table.Rows.Count -gt 5); Shot '6-programs'
Do-Act 'notif'; Pump { $S.notif -and (Idle) }; Shot '7-notif'
$wa = @($S.notif.apps | Where-Object { $_.wa }); Ok 'whatsapp listed' ($wa.Count -eq 1)
Ok 'chrome site listed' (@($S.notif.sites | Where-Object { $_.url -eq 'https://web.whatsapp.com' }).Count -eq 1)
Ok "short list: $(@($S.notif.apps | Where-Object { $_.main }).Count) of $(@($S.notif.apps).Count)" (@($S.notif.apps | Where-Object { $_.main }).Count -lt 20)
function Sw([string]$name) { foreach ($c in $uiPage.Children) { if ($c.Child -is [Windows.Controls.Grid]) { foreach ($x in $c.Child.Children) { if ($x -is [Windows.Controls.CheckBox] -and [Windows.Automation.AutomationProperties]::GetName($x) -eq $name) { return $x } } } } }
function Click-It($c) { $c.IsChecked = -not $c.IsChecked; $c.RaiseEvent((New-Object Windows.RoutedEventArgs ([Windows.Controls.Primitives.ButtonBase]::ClickEvent))) }
Click-It (Sw $wa[0].name); Ok 'whatsapp off in registry' (-not (Test-NotifOn $wa[0].ids[0]))
Click-It (Sw 'וואטסאפ (בתוך כרום)'); Ok 'site blocked' (@(Get-ChromeBlocked) -contains 'https://web.whatsapp.com')
$uiPageS.ScrollToEnd(); Shot '8-notif-off'
Click-It (Sw 'וואטסאפ (בתוך כרום)'); Ok 'site back' (-not @(Get-ChromeBlocked).Count)
Click-It (Sw $wa[0].name); Ok 'whatsapp on' (Test-NotifOn $wa[0].ids[0])
Click-It (Sw 'כל ההתראות במחשב'); Pump { Idle }; Ok 'whatsapp off with all' (-not (Test-NotifOn $wa[0].ids[0])); Ok 'all off' (-not (Test-AllNotif)); $uiPageS.ScrollToTop(); Shot '9-all-off'; Click-It (Sw 'כל ההתראות במחשב'); Pump { Idle }; Ok 'all on' ((Test-AllNotif) -and (Test-NotifOn $wa[0].ids[0]))
Show-Home; Settle; Ok 'home again' ($uiPage.Children.Count -gt 6)
$dt = New-Object Windows.Threading.DispatcherTimer; $dt.Interval = [TimeSpan]::FromSeconds(3)
$dt.Add_Tick({ $dt.Stop(); $d = $Win.OwnedWindows[0]; $r = New-Object Windows.Media.Imaging.RenderTargetBitmap ([int]$d.ActualWidth), ([int]$d.ActualHeight), 96, 96, ([Windows.Media.PixelFormats]::Pbgra32); $r.Render($d); $e = New-Object Windows.Media.Imaging.PngBitmapEncoder; $e.Frames.Add([Windows.Media.Imaging.BitmapFrame]::Create($r)); $f = [IO.File]::Create("$shots\10-ask.png"); $e.Save($f); $f.Close(); $d.DialogResult = $false })
$dt.Start(); $Test = ''; $ans = Ask 'למחוק 3 קבצים?' 'הם יעברו לסל המיחזור, ואפשר יהיה להחזיר אותם משם.' 'כן, העבר לסל' 'ביטול' $true; Ok 'cancel means no' (-not $ans)
Write-Host "FAILS $fails"; [Environment]::Exit($fails)
