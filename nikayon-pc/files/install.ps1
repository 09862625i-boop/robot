param([switch]$Quiet)
$ErrorActionPreference = 'Stop'
if ("$($ExecutionContext.SessionState.LanguageMode)" -ne 'FullLanguage') {
  $t = "$env:TEMP\nikayon.txt"
  Set-Content -LiteralPath $t -Encoding UTF8 -Value 'המחשב חוסם את ההתקנה של ניקיון. צלם את החלון הזה ושלח לקלוד. (שגיאה: 1)'
  Start-Process notepad.exe $t; exit 1
}
try {
  $to = Join-Path $env:LOCALAPPDATA 'Nikayon'
  [void](New-Item -ItemType Directory -Force $to)
  Copy-Item (Join-Path $PSScriptRoot '*') $to -Force
  Get-ChildItem -LiteralPath $to -File | Unblock-File
  $sh = New-Object -ComObject WScript.Shell
  foreach ($d in [Environment]::GetFolderPath('Desktop'), [Environment]::GetFolderPath('Programs')) {
    # the shortcut is made with an English name and then renamed: Windows can't create it in Hebrew on every computer
    $a = Join-Path $d 'nikayon-tmp.lnk'; $l = $sh.CreateShortcut($a)
    $l.TargetPath = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
    $l.Arguments = "-NoProfile -ExecutionPolicy Bypass -STA -WindowStyle Hidden -File `"$to\app.ps1`""
    $l.WorkingDirectory = $to; $l.IconLocation = "$to\icon.ico"; $l.WindowStyle = 7; $l.Save()
    Move-Item -LiteralPath $a -Destination (Join-Path $d 'ניקיון.lnk') -Force
  }
  if (-not $Quiet) { Start-Process -FilePath (Join-Path ([Environment]::GetFolderPath('Desktop')) 'ניקיון.lnk') }
} catch {
  if ($Quiet) { throw }
  $t = Join-Path $env:TEMP 'nikayon.txt'
  Set-Content -LiteralPath $t -Encoding UTF8 -Value "ההתקנה של ניקיון לא הצליחה. צלם את החלון הזה ושלח לקלוד.`r`n$($_.Exception.Message)"
  Start-Process notepad.exe $t; exit 1
}
