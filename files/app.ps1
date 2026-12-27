param([string]$Test = '')
$Dir = $PSScriptRoot
. (Join-Path $Dir 'lib.ps1')
Add-Type -AssemblyName PresentationFramework, PresentationCore, WindowsBase, System.Data, System.Xaml

$first = $false
$mutex = New-Object Threading.Mutex($true, 'Local\NikayonPC', [ref]$first)
if (-not $first -and -not $Test) { try { [void](New-Object -ComObject WScript.Shell).AppActivate('ניקיון') } catch {}; exit }

$Win = [Windows.Markup.XamlReader]::Parse([IO.File]::ReadAllText((Join-Path $Dir 'ui.xaml'), [Text.Encoding]::UTF8))
foreach ($n in 'Back', 'Again', 'Title', 'Foot', 'Del', 'Clear', 'FootT', 'PageS', 'Page', 'ListP', 'Tools', 'List', 'Wait', 'WaitT', 'WaitN') { Set-Variable -Name "ui$n" -Value $Win.FindName($n) }
try { $Win.Icon = [Windows.Media.Imaging.BitmapFrame]::Create([Uri](Join-Path $Dir 'icon.ico'), 'None', 'OnLoad') } catch {}

$S = @{ view = 'home'; files = $null; groups = $null; dupErr = $false; bin = $null; junk = $null; programs = $null; update = $null; table = $null; thumb = 0; sort = 'size'; allApps = $false; reload = ''; cap = 3000 }
$ICON = @{ img = [string][char]0xEB9F; vid = [string][char]0xE714; aud = [string][char]0xE8D6; doc = [string][char]0xE8A5; zip = [string][char]0xE8B7; app = [string][char]0xE7B8; other = [string][char]0xE7C3 }
$CATS = [ordered]@{
  big  = @(0xE9D9, 'הקבצים הגדולים', 'מעל 50 מגה, מכל הסוגים')
  dup  = @(0xE8C8, 'כפילויות', 'אותו קובץ בדיוק, שמור כמה פעמים')
  dl   = @(0xE896, 'תיקיית ההורדות', 'כל מה שהורדת מהאינטרנט')
  app  = @(0xE7B8, 'קבצי התקנה ישנים', 'אפשר למחוק. התוכנות עצמן יישארו')
  vid  = @(0xE714, 'סרטונים', ''); img = @(0xEB9F, 'תמונות', ''); aud = @(0xE8D6, 'שירים והקלטות', ''); doc = @(0xE8A5, 'מסמכים', ''); zip = @(0xE8B7, 'קבצים דחוסים (ZIP)', '')
}

# ---------- small helpers ----------
# an English name inside a Hebrew line: keeps the brackets and dots in place
function Ltr([string]$t) { if ($t -match '[\u0590-\u05FF]') { return $t }; $m = [string][char]0x200E; return "$m$t$m" }
$FOLD = @{ Downloads = 'הורדות'; Desktop = 'שולחן העבודה'; Documents = 'מסמכים'; Pictures = 'תמונות'; Videos = 'סרטונים'; Music = 'מוזיקה'; Screenshots = 'צילומי מסך' }
function Folder-Name([string]$p) { $n = Split-Path $p -Leaf; if ($FOLD[$n]) { $n = $FOLD[$n] }; return 'בתיקייה ' + (Ltr $n) }
function Res([string]$n) { return $Win.FindResource($n) }
function Brush([string]$c) { return (New-Object Windows.Media.BrushConverter).ConvertFromString($c) }
function Text([string]$t, [double]$size = 17, [string]$color = '#17302F', [string]$weight = 'Normal') {
  $b = New-Object Windows.Controls.TextBlock; $b.Text = $t; $b.FontSize = $size; $b.Foreground = Brush $color; $b.FontWeight = $weight; $b.TextWrapping = 'Wrap'; $b.VerticalAlignment = 'Center'; return $b
}
function Button([string]$t, [string]$style, [string]$act) { $b = New-Object Windows.Controls.Button; $b.Content = $t; $b.Style = Res $style; $b.Tag = $act; $b.Add_Click({ Do-Act $this.Tag }); return $b }
# icon | title + small line | something at the end
function Line-Grid([int]$icon, [string]$t, [string]$sub, $end) {
  $g = New-Object Windows.Controls.Grid
  foreach ($w in '46', '*', 'Auto') { $c = New-Object Windows.Controls.ColumnDefinition; $c.Width = (New-Object Windows.GridLengthConverter).ConvertFromString($w); $g.ColumnDefinitions.Add($c) }
  $i = New-Object Windows.Controls.TextBlock; $i.Style = Res 'Ic'; $i.Text = [string][char]$icon; [void]$g.Children.Add($i)
  $p = New-Object Windows.Controls.StackPanel; $p.VerticalAlignment = 'Center'; $p.Margin = '10,0'; [void]$p.Children.Add((Text $t 18 '#17302F' 'SemiBold'))
  if ($sub) { [void]$p.Children.Add((Text $sub 15 '#5A716F')) }
  [Windows.Controls.Grid]::SetColumn($p, 1); [void]$g.Children.Add($p)
  if ($end -is [string]) { $end = Text $end 18 '#0E4A4C' 'Bold' }
  if ($end) { [Windows.Controls.Grid]::SetColumn($end, 2); [void]$g.Children.Add($end) }
  return $g
}
function Row-Button([int]$icon, [string]$t, [string]$sub, $end, [string]$act) { $b = New-Object Windows.Controls.Button; $b.Style = Res 'Row'; $b.Content = Line-Grid $icon $t $sub $end; $b.Tag = $act; $b.Add_Click({ Do-Act $this.Tag }); return $b }
function Card($child, [string]$bg = 'White', [string]$margin = '0,0,0,8') { $b = New-Object Windows.Controls.Border; $b.Background = Brush $bg; $b.CornerRadius = 11; $b.Padding = '16,12'; $b.Margin = $margin; $b.Child = $child; return $b }
function Add-Page($x) { [void]$uiPage.Children.Add($x) }
function Heading([string]$t) { $h = Text $t 19 '#0E4A4C' 'Bold'; $h.Margin = '4,14,4,8'; return $h }

function Ask([string]$title, [string]$text, [string]$yes, [string]$no = '', [bool]$red = $false) {
  if ($Test) { $script:lastAsk = "$title | $text"; return $true }
  $d = New-Object Windows.Window -Property @{ Title = 'ניקיון'; Owner = $Win; WindowStartupLocation = 'CenterOwner'; SizeToContent = 'Height'; Width = 500; ResizeMode = 'NoResize'; FlowDirection = 'RightToLeft'; Background = (Brush 'White'); FontFamily = 'Segoe UI'; FontSize = 17; ShowInTaskbar = $false }
  $p = New-Object Windows.Controls.StackPanel; $p.Margin = '26,20'
  [void]$p.Children.Add((Text $title 22 '#17302F' 'Bold'))
  $t = Text $text 17; $t.Margin = '0,10,0,20'
  $sv = New-Object Windows.Controls.ScrollViewer; $sv.MaxHeight = 380; $sv.VerticalScrollBarVisibility = 'Auto'; $sv.Content = $t; [void]$p.Children.Add($sv)
  $r = New-Object Windows.Controls.StackPanel; $r.Orientation = 'Horizontal'
  $a = New-Object Windows.Controls.Button; $a.Content = $yes; $a.Style = Res $(if ($red) { 'Red' } else { 'Main' }); $a.Add_Click({ [Windows.Window]::GetWindow($this).DialogResult = $true }); [void]$r.Children.Add($a)
  if ($no) { $b = New-Object Windows.Controls.Button; $b.Content = $no; $b.Style = Res 'Line'; $b.IsCancel = $true; $b.Margin = '12,0'; [void]$r.Children.Add($b) } else { $a.IsCancel = $false }
  [void]$p.Children.Add($r); $d.Content = $p
  return [bool]$d.ShowDialog()
}

# ---------- work in the background, so the window never freezes ----------
$Jobs = New-Object System.Collections.ArrayList
function Start-Job2([string]$code, [object[]]$params, [scriptblock]$done, $progress) {
  $ps = [PowerShell]::Create(); [void]$ps.AddScript("param(`$lib,`$a,`$progress) . `$lib; $code").AddArgument((Join-Path $Dir 'lib.ps1')).AddArgument($params).AddArgument($progress)
  [void]$Jobs.Add(@{ ps = $ps; h = $ps.BeginInvoke(); done = $done; progress = $progress })
}
$Prog = $null
$timer = New-Object Windows.Threading.DispatcherTimer; $timer.Interval = [TimeSpan]::FromMilliseconds(120)
$timer.Add_Tick({
    foreach ($j in @($Jobs)) {
      if (-not $j.h.IsCompleted) { continue }
      $Jobs.Remove($j); $r = $null; $e = $null
      try { $r = $j.ps.EndInvoke($j.h) } catch { $e = $_.Exception; while ($e.InnerException) { $e = $e.InnerException } }
      $j.ps.Dispose()
      & $j.done $r $e
    }
    if ($script:Prog -and $uiWait.Visibility -eq 'Visible') { $uiWaitN.Text = $(if ($Prog.of) { '{0:N0} מתוך {1:N0}' -f $Prog.n, $Prog.of } elseif ($Prog.n) { '{0:N0} קבצים' -f $Prog.n } else { '' }) }
    Load-Thumbs
  })
function Show-Wait([string]$t, $progress) { $uiWaitT.Text = $t; $uiWaitN.Text = ''; $script:Prog = $progress; $uiWait.Visibility = 'Visible'; $uiFoot.Visibility = 'Collapsed'; $uiBack.IsEnabled = $false; $uiAgain.IsEnabled = $false }
function Hide-Wait { $uiWait.Visibility = 'Collapsed'; $script:Prog = $null; $uiBack.IsEnabled = $true; $uiAgain.IsEnabled = $true }
function Fail($e) { [void](Ask 'משהו לא הצליח' "$($e.Message)`n`nצלם את החלון הזה ושלח לקלוד." 'סגור') }

function Set-Screen([string]$view, [string]$title, [bool]$list) {
  $S.view = $view; $uiTitle.Text = $title; $uiFoot.Visibility = 'Collapsed'
  $uiBack.Visibility = $(if ($view -eq 'home') { 'Collapsed' } else { 'Visible' }); $uiAgain.Visibility = $(if ($view -eq 'home') { 'Visible' } else { 'Collapsed' })
  $uiPageS.Visibility = $(if ($list) { 'Collapsed' } else { 'Visible' }); $uiListP.Visibility = $(if ($list) { 'Visible' } else { 'Collapsed' })
  $uiPage.Children.Clear(); $uiTools.Children.Clear(); $uiList.ItemsSource = $null; $S.table = $null
}

# ---------- home ----------
function Scan {
  $S.files = $null; $S.groups = $null; $S.dupErr = $false; $p = [hashtable]::Synchronized(@{ n = 0; of = 0 })
  Show-Wait 'סורק את הקבצים במחשב' $p
  Start-Job2 '@{ files = (Scan-Files (Get-Roots) $progress); bin = (Get-BinInfo); junk = [long]((Get-JunkFiles) | Measure-Object size -Sum).Sum }' @() {
    param($r, $e); Hide-Wait
    if ($e) { $S.files = @(); Fail $e } else { $o = $r[0]; $S.files = @($o.files); $S.bin = $o.bin; $S.junk = $o.junk }
    Start-Dups; if ($S.view -eq 'home') { Show-Home }
  } $p
}
function Start-Dups {
  $S.dupJob = [guid]::NewGuid().ToString(); $script:dupP = [hashtable]::Synchronized(@{ n = 0; of = 0 })
  Start-Job2 '@{ id = $a[1]; g = (Find-Dups $a[0] $progress) }' @($S.files, $S.dupJob) {
    param($r, $e)
    if ($e) { $S.groups = @(); $S.dupErr = $true } elseif ($r[0].id -ne $S.dupJob) { return } else {
      $S.groups = @($r[0].g); $i = 0
      foreach ($g in $S.groups) { $i++; $k = 0; foreach ($f in $g) { $f.grp = $i; $f.extra = ($k -gt 0); $k++ } }
    }
    if ($S.view -eq 'home') { Show-Home } elseif ($S.view -eq 'dup') { Hide-Wait; Show-Files 'dup' }
  } $dupP
}
function Cat-Files([string]$id) {
  switch ($id) {
    'big' { return @($S.files | Where-Object { $_.size -ge 50e6 }) }
    'dl' { return @($S.files | Where-Object { $_.dl }) }
    'dup' { return @($S.files | Where-Object { $_.grp }) }
    default { return @($S.files | Where-Object { $_.kind -eq $id }) }
  }
}
function Sum-Size($l) { $t = [long]0; foreach ($f in $l) { $t += $f.size }; return $t }
function Show-Home {
  $y = $(if ($S.view -eq 'home') { $uiPageS.VerticalOffset } else { 0 })
  Set-Screen 'home' 'ניקיון' $false
  if ($null -eq $S.files) { return }
  if ($S.update) { Add-Page (Row-Button 0xE895 'יש גרסה חדשה של ניקיון' 'לחץ כאן לעדכון' $null 'update') }
  $dr = New-Object IO.DriveInfo ([IO.Path]::GetPathRoot($env:SystemRoot)); $free = $dr.AvailableFreeSpace; $tot = $dr.TotalSize
  $p = New-Object Windows.Controls.StackPanel; [void]$p.Children.Add((Text "$(Size-Text $free) פנויים במחשב" 27 'White' 'Bold')); [void]$p.Children.Add((Text "מתוך $(Size-Text $tot)" 16 '#CFE3E0'))
  $b = New-Object Windows.Controls.ProgressBar -Property @{ Height = 12; Margin = '0,12,0,2'; Value = (100 - $free / $tot * 100); Foreground = (Brush '#F3C969'); Background = (Brush '#2F6567'); BorderThickness = 0 }; [void]$p.Children.Add($b)
  Add-Page (Card $p '#0E4A4C' '0,0,0,12')
  Add-Page (Row-Button 0xEA8F 'התראות' 'לבחור מי מתריע ומי לא: וואטסאפ, כרום ועוד' $null 'notif')
  Add-Page (Row-Button 0xE945 'ניקוי מהיר' 'קבצים זמניים שהמחשב כבר לא צריך' (Size-Text $S.junk) 'quick')
  Add-Page (Row-Button 0xE71D 'תוכנות' 'לראות מה מותקן ולהסיר' $null 'programs')
  Add-Page (Row-Button 0xE74D 'סל המיחזור' $(if ($S.bin.count) { (Count-Text $S.bin.count 'קובץ אחד' 'קבצים') + ', עדיין תופסים מקום' } else { 'ריק' }) $(if ($S.bin.count) { Size-Text $S.bin.size } else { '' }) 'bin')
  Add-Page (Heading 'הקבצים שלי')
  foreach ($id in $CATS.Keys) {
    $c = $CATS[$id]
    if ($id -eq 'dup') {
      if ($null -eq $S.groups) { Add-Page (Row-Button $c[0] $c[1] 'בודק ברקע...' $null 'cat:dup'); continue }
      $l = @($S.files | Where-Object { $_.extra }); $t = $(if ($S.dupErr) { 'הבדיקה לא הצליחה' } elseif ($l.Count) { Count-Text $l.Count 'עותק מיותר אחד' 'עותקים מיותרים' } else { 'לא נמצאו' })
      Add-Page (Row-Button $c[0] $c[1] $t $(if ($l.Count) { Size-Text (Sum-Size $l) } else { '' }) 'cat:dup'); continue
    }
    $l = @(Cat-Files $id); if (-not $l.Count) { continue }
    Add-Page (Row-Button $c[0] $c[1] ((Count-Text $l.Count 'קובץ אחד' 'קבצים') + $(if ($c[2]) { " · $($c[2])" })) (Size-Text (Sum-Size $l)) "cat:$id")
  }
  $n = Text "שום דבר לא נמחק בלי שתסמן ותאשר. קבצי מערכת לא מופיעים כאן.`nגרסה $([IO.File]::ReadAllText((Join-Path $Dir 'version.txt')).Trim())" 14.5 '#5A716F'; $n.Margin = '6,8'; Add-Page $n
  $uiPageS.ScrollToVerticalOffset($y)
}

# ---------- lists of files and programs ----------
function New-Table {
  $t = New-Object Data.DataTable
  foreach ($c in @('on', [bool]), @('name', [string]), @('info', [string]), @('sizet', [string]), @('size', [long]), @('path', [string]), @('icon', [string]), @('img', [object]), @('tag', [string]), @('tagv', [string]), @('ckv', [string]), @('lkv', [string]), @('showv', [string]), @('kind', [string]), @('grp', [int]), @('extra', [bool]), @('ref', [object])) { [void]$t.Columns.Add($c[0], $c[1]) }
  return , $t
}
function Note([string]$t) { return (Card (Text $t 16 '#4A3800') '#FFF6DD' '0,0,0,10') }
function Tool-Row([object[]]$btns) { $w = New-Object Windows.Controls.WrapPanel; $w.Margin = '0,0,0,10'; foreach ($b in $btns) { if ($b) { $b.Margin = '0,0,8,6'; [void]$w.Children.Add($b) } }; [void]$uiTools.Children.Add($w) }
function Show-Files([string]$id) {
  $c = $CATS[$id]; Set-Screen $id $c[1] $true
  if ($id -eq 'dup' -and $null -eq $S.groups) { Show-Wait 'משווה בין הקבצים' $dupP; $uiBack.IsEnabled = $true; return }
  $l = @(Cat-Files $id)
  if ($id -eq 'dup') { $rank = @{}; foreach ($g in ($l | Group-Object grp)) { $rank[[int]$g.Name] = $g.Group[0].size * ($g.Count - 1) }; $l = @($l | Sort-Object @{ e = { $rank[$_.grp] }; Descending = $true }, grp, extra) }
  elseif ($S.sort -eq 'old') { $l = @($l | Sort-Object time) } elseif ($S.sort -eq 'new') { $l = @($l | Sort-Object time -Descending) } else { $l = @($l | Sort-Object size -Descending) }
  $all = $l.Count
  if ($all -gt $S.cap) {
    $l = @($l[0..($S.cap - 1)])
    if ($id -eq 'dup') { $lg = $l[-1].grp; $l = @($l | Where-Object { $_.grp -ne $lg }) }   # never half a group
  }
  if (-not $l.Count) { [void]$uiTools.Children.Add((Text $(if ($id -eq 'dup') { 'אין כפילויות.' } else { 'אין כאן קבצים.' }) 19)); return }
  if ($id -eq 'dup') { [void]$uiTools.Children.Add((Note 'בכל קבוצה הקובץ הראשון הוא המקור, ומומלץ להשאיר אותו.')); Tool-Row @((Button 'סמן את כל העותקים המיותרים' 'Main' 'extra')) }
  else {
    if ($id -eq 'big') { [void]$uiTools.Children.Add((Note 'אם לא ברור לך מה הקובץ, עדיף להשאיר אותו.')) }
    $o = foreach ($x in @('size', 'גדולים קודם'), @('old', 'ישנים קודם'), @('new', 'חדשים קודם')) { Button $x[1] $(if ($S.sort -eq $x[0]) { 'Main' } else { 'Line' }) "sort:$($x[0])" }
    Tool-Row (@(Button 'סמן הכל' 'Line' 'all') + $o)
  }
  if ($l.Count -lt $all) { [void]$uiTools.Children.Add((Note ('מוצגים {0:N0} הקבצים הראשונים מתוך {1:N0}. אחרי שתמחק, יופיעו הבאים.' -f $l.Count, $all))) }
  $t = New-Table; $t.BeginLoadData()
  foreach ($f in $l) {
    $tag = $(if ($f.extra) { 'עותק כפול' } elseif ($f.grp) { 'המקור' } else { '' })
    [void]$t.Rows.Add($false, (Ltr $f.name), ('{0:d.M.yyyy} · {1}' -f $f.time, (Folder-Name $f.dir)), (Size-Text $f.size), $f.size, $f.path, $ICON[$f.kind], [DBNull]::Value, $tag, $(if ($tag) { 'Visible' } else { 'Collapsed' }), 'Visible', 'Collapsed', 'Visible', $f.kind, $f.grp, $f.extra, $f)
  }
  $t.EndLoadData(); $S.table = $t; $uiList.ItemsSource = $t.DefaultView
}
# small pictures, only for the rows that are on the screen
function Get-Scroll { if (-not $uiList.IsVisible) { return }; $v = $uiList; while ($v -and $v -isnot [Windows.Controls.ScrollViewer]) { if (-not [Windows.Media.VisualTreeHelper]::GetChildrenCount($v)) { return }; $v = [Windows.Media.VisualTreeHelper]::GetChild($v, 0) }; return $v }
function Load-Thumbs {
  if (-not $S.table -or $S.view -eq 'programs') { return }
  $sv = Get-Scroll; if (-not $sv) { return }
  $a = [int][Math]::Floor($sv.VerticalOffset); $n = 0
  for ($i = $a; $i -le $a + $sv.ViewportHeight + 1 -and $i -lt $S.table.DefaultView.Count -and $n -lt 3; $i++) {
    $r = $S.table.DefaultView[$i]; if ($r['kind'] -ne 'img' -or $r['img'] -isnot [DBNull]) { continue }
    $n++
    try {
      $fs = [IO.File]::OpenRead($r['path'])
      try { $b = [Windows.Media.Imaging.BitmapImage]::new(); $b.BeginInit(); $b.DecodePixelWidth = 110; $b.CacheOption = 'OnLoad'; $b.StreamSource = $fs; $b.EndInit(); $b.Freeze() } finally { $fs.Dispose() }
      $r['img'] = $b; $r.EndEdit()
    } catch { $r['kind'] = 'x'; $r.EndEdit() }
  }
}
function Get-Marked { if (-not $S.table) { return @() }; return @($S.table.Rows | Where-Object { $_['on'] }) }
function Update-Foot {
  $m = @(Get-Marked)
  if (-not $m.Count) { $uiFoot.Visibility = 'Collapsed'; return }
  $t = [long]0; foreach ($r in $m) { $t += $r['size'] }
  $pr = $S.view -eq 'programs'
  $uiFootT.Text = $(if ($pr) { Count-Text $m.Count 'תוכנה אחת' 'תוכנות' } else { Count-Text $m.Count 'קובץ אחד' 'קבצים' }) + $(if ($t) { " · $(Size-Text $t)" })
  $uiDel.Content = $(if ($pr) { 'הסר' } else { 'מחק' }); $uiFoot.Visibility = 'Visible'
}
function Mark([scriptblock]$which) { foreach ($r in $S.table.Rows) { $r['on'] = [bool](& $which $r); $r.EndEdit() }; Update-Foot }

function Delete-Marked {
  $m = @(Get-Marked); if (-not $m.Count) { return }
  if ($S.view -eq 'programs') { Uninstall-Marked $m; return }
  $paths = @($m | ForEach-Object { [string]$_['path'] }); $w = ''
  $inG = @{}; foreach ($r in $m) { if ($r['grp']) { $inG[$r['grp']] = 1 + $inG[$r['grp']] } }
  $sz = @{}; if ($inG.Count) { foreach ($f in $S.files) { if ($f.grp) { $sz[$f.grp] = 1 + $sz[$f.grp] } } }
  $whole = @($inG.Keys | Where-Object { $inG[$_] -ge $sz[$_] }).Count
  if ($whole) { $w += "`n`nשים לב: " + $(if ($whole -eq 1) { 'בקובץ אחד' } else { "ב-$whole קבצים" }) + ' סימנת את כל העותקים, ולא יישאר אף אחד.' }
  if ($env:OneDrive -and @($paths | Where-Object { $_.StartsWith($env:OneDrive, 'OrdinalIgnoreCase') }).Count) { $w += "`n`nשים לב: חלק מהקבצים שמורים גם בענן של OneDrive, ויימחקו גם משם." }
  if (@($m | Where-Object { $_['size'] -gt 4e9 }).Count) { $w += "`n`nשים לב: קובץ גדול מאוד אולי לא ייכנס לסל, ואז הוא יימחק לתמיד." }
  if (-not (Ask "למחוק $(Count-Text $m.Count 'קובץ אחד' 'קבצים')?" ("הם יעברו לסל המיחזור, ואפשר יהיה להחזיר אותם משם.$w") 'כן, העבר לסל' 'ביטול' $true)) { return }
  $p = [hashtable]::Synchronized(@{ n = 0; of = 0 }); $S.after = $S.view; Show-Wait 'מעביר לסל המיחזור' $p
  Start-Job2 '@{ r = (Remove-ToBin $a[0] $progress); bin = (Get-BinInfo) }' @(, $paths) {
    param($r, $e); Hide-Wait; if ($e) { Fail $e; return }
    $o = $r[0]; $S.bin = $o.bin; $ok = @{}; foreach ($x in $o.r.ok) { $ok[$x] = 1 }
    $freed = Sum-Size @($S.files | Where-Object { $ok[$_.path] }); $S.files = @($S.files | Where-Object { -not $ok[$_.path] })
    # groups that are left with one file are no longer copies
    $c = @{}; foreach ($f in $S.files) { if ($f.grp) { $c[$f.grp] = 1 + $c[$f.grp] } }
    $kept = @{}; foreach ($f in $S.files) { if ($f.grp) { if ($c[$f.grp] -lt 2) { $f.grp = 0; $f.extra = $false } elseif (-not $f.extra) { $kept[$f.grp] = 1 } } }
    foreach ($f in $S.files) { if ($f.grp -and -not $kept[$f.grp]) { $f.extra = $false; $kept[$f.grp] = 1 } }
    Show-Files $S.after
    $bad = @($o.r.bad).Count
    if (Ask 'הקבצים עברו לסל המיחזור' ($(if ($bad) { (Count-Text $bad 'קובץ אחד לא נמחק, כנראה הוא פתוח.' 'קבצים לא נמחקו, כנראה הם פתוחים.') + "`n" }) + "כדי לפנות את $(Size-Text $freed) צריך לרוקן את הסל. אפשר גם להמשיך לנקות ולרוקן בסוף.") 'המשך לנקות' 'פתח את הסל') { if ($Test) { return } } else { Do-Act 'bin' }
  } $p
}

function Show-Programs {
  Set-Screen 'programs' 'תוכנות' $true; Show-Wait 'בודק אילו תוכנות מותקנות' $null
  Start-Job2 'Get-Programs' @() {
    param($r, $e); Hide-Wait; if ($e) { Fail $e; return }; if ($S.view -ne 'programs') { return }
    $t = New-Table
    foreach ($q in @($r | ForEach-Object { $_ } | Sort-Object lock, @{ e = 'size'; Descending = $true }, name)) { [void]$t.Rows.Add($false, (Ltr $q.name), $(if ($q.lock) { 'חשוב למחשב, לא לגעת' } else { '' }), $(if ($q.size) { Size-Text $q.size } else { '' }), $q.size, $q.id, [string][char]0xE71D, [DBNull]::Value, '', 'Collapsed', $(if ($q.lock) { 'Hidden' } else { 'Visible' }), $(if ($q.lock) { 'Visible' } else { 'Collapsed' }), 'Collapsed', $q.type, 0, $false, $q) }
    [void]$uiTools.Children.Add((Note 'סמן רק תוכנה שאתה מכיר ולא צריך. אם לא ברור לך מה היא, עדיף להשאיר.')); $S.table = $t; $uiList.ItemsSource = $t.DefaultView
  } $null
}
function Uninstall-Marked($m) {
  if (-not (Ask "להסיר $(Count-Text $m.Count 'תוכנה אחת' 'תוכנות')?" ((@($m | ForEach-Object { $_['name'] }) -join "`n") + "`n`nההסרה סופית. לכל תוכנה ייפתח החלון שלה, ולפעמים הוא באנגלית. אם משהו לא ברור, צלם ושלח לקלוד.") 'כן, הסר' 'ביטול' $true)) { return }
  $items = @($m | ForEach-Object { $_['ref'] }); Show-Wait 'מסיר. אם נפתח חלון של התוכנה, אשר בו' $null
  Start-Job2 'foreach ($q in $a[0]) { try { if ($q.type -eq "store") { Remove-AppxPackage -Package $q.id } else { $c = Split-Command $q.id; $x = @{ FilePath = $c[0]; PassThru = $true; Wait = $true }; if ($c[1]) { $x.ArgumentList = $c[1] }; [void](Start-Process @x) } } catch { $q.name } }' @(, $items) {
    param($r, $e); Hide-Wait; if ($e) { Fail $e }
    $bad = @($r | Where-Object { $_ }); if ($bad.Count) { [void](Ask 'לא הכול הוסר' ("אלה לא הוסרו:`n" + ($bad -join "`n")) 'סגור') }
    Show-Programs
  } $null
}

# ---------- notifications ----------
function Switch-Row([int]$icon, [string]$t, [string]$sub, [bool]$on, $tag, [bool]$enabled) {
  $c = New-Object Windows.Controls.CheckBox; $c.Style = Res 'Switch'; $c.IsChecked = $on; $c.Tag = $tag; $c.IsEnabled = $enabled
  [Windows.Automation.AutomationProperties]::SetName($c, $t); $c.Add_Click({ Flip $this })
  return (Card (Line-Grid $icon (Ltr $t) $sub $c))
}
function Show-Notif {
  Set-Screen 'notif' 'התראות' $false; Show-Wait 'בודק מי מתריע במחשב' $null
  Start-Job2 '@{ apps = (Get-NotifApps); sites = (Get-NotifSites); all = (Test-AllNotif) }' @() {
    param($r, $e); Hide-Wait; if ($e) { Fail $e; return }; if ($S.view -ne 'notif') { return }
    $S.notif = $r[0]; Draw-Notif
  } $null
}
function Draw-Notif {
  $y = $uiPageS.VerticalOffset; $o = $S.notif; $uiPage.Children.Clear()
  Add-Page (Switch-Row 0xEA8F 'כל ההתראות במחשב' $(if ($o.all) { 'כיבוי כאן משתיק את כולם בבת אחת' } else { 'הכול מושתק. הדלק כדי לבחור מי מתריע' }) $o.all @{ k = 'all' } $true)
  $apps = @($o.apps); $main = @($apps | Where-Object { $_.main -or -not $_.on }); $rest = @($apps | Where-Object { -not $_.main -and $_.on })
  Add-Page (Heading 'תוכנות')
  foreach ($a in $main) {
    $sub = $(if ($a.wa) { 'ההודעות ימשיכו להגיע, רק בלי להקפיץ חלון' } elseif ($a.name -eq 'Google Chrome') { 'כל האתרים שבתוך כרום ביחד' } elseif ($a.name -match 'אנטי וירוס|אבטחה|Security') { 'מומלץ להשאיר דלוק' } else { '' })
    Add-Page (Switch-Row $(if ($a.wa) { 0xE8BD } else { 0xE71D }) $a.name $sub $a.on @{ k = 'app'; o = $a } $o.all)
  }
  if ($rest.Count) {
    if ($S.allApps) { foreach ($a in $rest) { Add-Page (Switch-Row 0xE71D $a.name '' $a.on @{ k = 'app'; o = $a } $o.all) } }
    else { $b = Button "הצג עוד $($rest.Count) תוכנות" 'Line' 'moreapps'; $b.HorizontalAlignment = 'Left'; Add-Page $b }
  }
  $sites = @($o.sites)
  if ($sites.Count) {
    Add-Page (Heading 'אתרים בתוך כרום'); Add-Page (Note 'כשמשנים כאן, המחשב שואל אם לאפשר שינוי. לחץ ״כן״.')
    foreach ($a in $sites) { Add-Page (Switch-Row 0xE774 $a.name '' $a.on @{ k = 'site'; o = $a } $o.all) }
  }
  $uiPageS.ScrollToVerticalOffset($y)
}
function Flip($c) {
  $on = [bool]$c.IsChecked; $t = $c.Tag
  try {
    if ($t.k -eq 'all') { Set-AllNotif $on; Show-Notif }
    elseif ($t.k -eq 'app') {
      Set-Notif $t.o.ids $on; $t.o.main = $true; $t.o.on = $on
      if ($on -and @($t.o.ids | Where-Object { Test-WinOff $_ }).Count) {
        $t.o.on = $false; $c.IsChecked = $false
        if (Ask 'צריך להדליק בהגדרות המחשב' "ההתראות של $($t.o.name) כבויות בהגדרות של המחשב עצמו, ורק שם אפשר להדליק אותן.`nבחלון שייפתח, חפש את השם ברשימה והדלק את המתג." 'פתח את ההגדרות' 'ביטול') { Start-Process 'ms-settings:notifications' }
      }
    }
    else {
      $sid = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
      try { Start-Process powershell.exe -Verb RunAs -Wait -WindowStyle Hidden -ArgumentList "-NoProfile -ExecutionPolicy Bypass -File `"$(Join-Path $Dir 'site.ps1')`" -Sid $sid -Url $($t.o.url) -On $([int]$on)" } catch {}
      if ((@(Get-ChromeBlocked) -contains $t.o.url) -eq $on) { $c.IsChecked = -not $on; [void](Ask 'לא השתנה' 'השינוי צריך אישור של המחשב. נסה שוב, ולחץ ״כן״ בחלון שנפתח.' 'סגור') } else { $t.o.on = $on }
    }
  } catch { $c.IsChecked = -not $on; Fail $_.Exception }
}

# ---------- what every button does ----------
function Do-Act([string]$a) {
  switch -Regex ($a) {
    '^cat:(.+)$' { $S.sort = 'size'; Show-Files $Matches[1]; break }
    '^sort:(.+)$' { $S.sort = $Matches[1]; Show-Files $S.view; break }
    '^all$' { Mark { $true }; break }
    '^extra$' { Mark { param($r) $r['extra'] }; break }
    '^notif$' { $S.allApps = $false; Show-Notif; break }
    '^moreapps$' { $S.allApps = $true; Draw-Notif; break }
    '^programs$' { Show-Programs; break }
    '^quick$' {
      if (-not $S.junk) { [void](Ask 'הכול נקי' 'אין כרגע קבצים זמניים למחיקה.' 'סגור'); break }
      if (-not (Ask 'ניקוי מהיר' "יימחקו קבצים זמניים של המחשב, עד $(Size-Text $S.junk).`nהקבצים, התמונות והסיסמאות שלך לא נמחקים." 'נקה' 'ביטול')) { break }
      Show-Wait 'מנקה' $null
      Start-Job2 '@{ f = (Remove-Junk); j = [long]((Get-JunkFiles) | Measure-Object size -Sum).Sum }' @() { param($r, $e); Hide-Wait; if ($e) { Fail $e; return }; $S.junk = $r[0].j; Show-Home; [void](Ask 'הניקוי הסתיים' "התפנו $(Size-Text $r[0].f).$(if ($S.junk) { "`nמה שנשאר נמצא עכשיו בשימוש של תוכנה פתוחה." })" 'סגור') } $null; break
    }
    '^bin$' {
      Set-Screen 'bin' 'סל המיחזור' $false
      if (-not $S.bin.count) { Add-Page (Text 'הסל ריק.' 20); break }
      Add-Page (Card (Text "בסל יש $(Count-Text $S.bin.count 'קובץ אחד' 'קבצים'), והם תופסים $(Size-Text $S.bin.size).`nהמקום מתפנה רק כשמרוקנים את הסל." 19) 'White' '0,0,0,14')
      $x = Button 'פתח את הסל, לראות או להחזיר קובץ' 'Line' 'openbin'; $x.Margin = '0,0,0,10'; Add-Page $x; Add-Page (Button 'רוקן את הסל לתמיד' 'Red' 'empty'); break
    }
    '^openbin$' { Start-Process explorer.exe 'shell:RecycleBinFolder'; break }
    '^empty$' {
      if (-not (Ask 'לרוקן את הסל?' "יימחקו לתמיד $(Count-Text $S.bin.count 'קובץ אחד' 'קבצים'), ואי אפשר יהיה להחזיר אותם." 'כן, רוקן' 'ביטול' $true)) { break }
      $S.before = $S.bin.size; Show-Wait 'מרוקן את הסל' $null
      Start-Job2 'Clear-Bin' @() { param($r, $e); Hide-Wait; if ($e) { Fail $e; return }; $S.bin = $r[0]; Show-Home; [void](Ask 'הסל התרוקן' "התפנו $(Size-Text ($S.before - $S.bin.size))." 'סגור') } $null; break
    }
    '^update$' {
      Show-Wait 'מוריד את הגרסה החדשה' $null
      Start-Job2 'Install-Update $a[0] $a[1]' @($Dir, $S.update) { param($r, $e); Hide-Wait; if ($e) { [void](Ask 'העדכון לא הצליח' 'בדוק שיש אינטרנט ונסה שוב.' 'סגור'); return }
        $mutex.ReleaseMutex(); Start-Process powershell.exe -WindowStyle Hidden -ArgumentList "-NoProfile -ExecutionPolicy Bypass -STA -WindowStyle Hidden -File `"$(Join-Path $Dir 'app.ps1')`""; $Win.Close() } $null; break
    }
  }
}
$uiBack.Add_Click({ if ($S.view -eq 'dup') { Hide-Wait }; if (@(Get-Marked).Count -and -not (Ask 'לצאת בלי למחוק?' 'מה שסימנת כאן יתבטל.' 'צא' 'המשך לסמן')) { return }; Show-Home })
$uiAgain.Add_Click({ Scan })
$uiDel.Add_Click({ Delete-Marked })
$uiClear.Add_Click({ Mark { $false } })
$uiList.AddHandler([Windows.Controls.Primitives.ButtonBase]::ClickEvent, [Windows.RoutedEventHandler] {
    param($s, $e); $x = $e.OriginalSource
    if ($x -is [Windows.Controls.CheckBox]) { $x.DataContext.EndEdit(); Update-Foot } elseif ($x -is [Windows.Controls.Button]) { Start-Process explorer.exe "/select,`"$($x.Tag)`"" }
  })
[Windows.Threading.Dispatcher]::CurrentDispatcher.Add_UnhandledException({ param($s, $e); $e.Handled = $true; if ($Test) { $script:uiErr = "$($e.Exception)" } else { Hide-Wait; Fail $e.Exception } })
$Win.Add_ContentRendered({ $timer.Start(); Scan; Start-Job2 'Get-Update $a[0]' @(, $Dir) { param($r, $e); if (-not $e -and @($r).Count -and $r[0]) { $S.update = $r[0]; if ($S.view -eq 'home') { Show-Home } } } $null })
$Win.Add_Closed({ $timer.Stop() })
if ($Test) { . $Test } else { [void]$Win.ShowDialog(); [Environment]::Exit(0) }
