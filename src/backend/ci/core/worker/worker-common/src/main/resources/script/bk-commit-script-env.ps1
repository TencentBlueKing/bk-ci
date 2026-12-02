# setEnv / setGateValue: write the pipeline result file and emit setter.bat.
# Value never goes through cmd SET with the raw payload; bat passes it as a PS
# argument (@VAR / -Value), from a UTF-8 file, or as empty.
# Multiline values are kept only in the result file (CI cross-step path); CR/LF
# cannot safely be assigned to the current cmd process without delayed expansion.
param(
    [Parameter(Mandatory)][string]$Key,
    [Parameter(Mandatory)][string]$ResultFile,
    [Parameter(Mandatory)][string]$WorkDir,
    [switch]$Assign,
    [string]$Value,
    [string]$FromEnvVar,
    [string]$ValueFile
)

$ErrorActionPreference = 'Stop'

if ([string]::IsNullOrEmpty($Key)) { exit 0 }
if ($Key -notmatch '^[A-Za-z_][A-Za-z0-9_]*$') {
    [Console]::Error.WriteLine('[' + $Key + '] is invalid')
    exit 1
}

$v = ''
if (-not [string]::IsNullOrEmpty($FromEnvVar)) {
    if ($FromEnvVar -notmatch '^[A-Za-z_][A-Za-z0-9_]*$') {
        [Console]::Error.WriteLine('[' + $FromEnvVar + '] is invalid env var name')
        exit 1
    }
    $raw = [Environment]::GetEnvironmentVariable($FromEnvVar, 'Process')
    if ($null -ne $raw) { $v = $raw }
} elseif (-not [string]::IsNullOrEmpty($ValueFile)) {
    $v = [System.IO.File]::ReadAllText($ValueFile, [System.Text.UTF8Encoding]::new($false))
} elseif ($null -ne $Value) {
    $v = $Value
}

$encoded = $v.Replace('%', '%25').Replace(([string][char]13), '%0D').Replace(([string][char]10), '%0A')
$utf8 = New-Object System.Text.UTF8Encoding $false
$record = $Key + '=' + [char]1 + $encoded + [Environment]::NewLine
[System.IO.File]::AppendAllText($ResultFile, $record, $utf8)

if (-not $Assign) { exit 0 }

$hasBreak = $v.IndexOf([char]10) -ge 0 -or $v.IndexOf([char]13) -ge 0
if ($hasBreak) { exit 0 }

if (-not (Test-Path -LiteralPath $WorkDir)) {
    New-Item -ItemType Directory -Path $WorkDir | Out-Null
}
$setter = Join-Path $WorkDir 'setter.bat'
$oem = [System.Text.Encoding]::GetEncoding(
    [System.Globalization.CultureInfo]::CurrentCulture.TextInfo.OEMCodePage
)
$escaped = $v.Replace('%', '%%').Replace('"', '""')
$body = "setlocal DisableDelayedExpansion`r`nendlocal & set `"$Key=$escaped`"`r`n"
[System.IO.File]::WriteAllText($setter, $body, $oem)
exit 0