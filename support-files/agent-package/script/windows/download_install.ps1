$install_type = "##installType##"

function Unzip-File {
    param(
        [string]$ZipFile,
        [string]$Destination
    )
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $archive = [System.IO.Compression.ZipFile]::OpenRead($ZipFile)
    try {
        foreach ($entry in $archive.Entries) {
            $destPath = Join-Path $Destination $entry.FullName
            if ($entry.FullName.EndsWith('/') -or $entry.FullName.EndsWith('\')) {
                New-Item -ItemType Directory -Force -Path $destPath | Out-Null
                continue
            }
            $destDir = Split-Path -Parent $destPath
            if (-not (Test-Path $destDir)) {
                New-Item -ItemType Directory -Force -Path $destDir | Out-Null
            }
            try {
                $stream = $entry.Open()
                $file = [System.IO.File]::Create($destPath)
                $stream.CopyTo($file)
                $file.Close()
                $stream.Close()
            } catch {
                Write-Host "[WARN] skip locked file: $($entry.FullName) ($($_.Exception.Message))" -ForegroundColor Yellow
            }
        }
    } finally {
        $archive.Dispose()
    }
}

$ProgressPreference = 'SilentlyContinue'

# Use the same directory for validation, extraction and installation. Allow the installer itself.
$installer = $MyInvocation.MyCommand.Path
if ($installer) {
    Set-Location -LiteralPath (Split-Path -Parent $installer) -ErrorAction Stop
}
$work_dir = (Get-Location).Path
$existing = Get-ChildItem -LiteralPath $work_dir -File -Force -ErrorAction Stop |
    Where-Object { $_.FullName -ne $installer } | Select-Object -First 1
if ($existing) { throw "Installation directory is not empty" }

$Uri = '##agent_url##'
$InvalidHeaders = @{
    'X-DEVOPS-PROJECT-ID' = '##projectId##'
}
Write-Host "start download agent.zip"
try {
    $response = Invoke-WebRequest -Uri $Uri -Headers $InvalidHeaders -OutFile agent.zip -PassThru -UseBasicParsing
    Write-Host "download complete (HTTP $($response.StatusCode))" -ForegroundColor Green
} catch {
    $statusCode = $_.Exception.Response.StatusCode.value__
    Write-Host "download agent.zip failed (HTTP $statusCode)" -ForegroundColor Red
    try {
        $errStream = $_.Exception.Response.GetResponseStream()
        if ($errStream) {
            $reader = New-Object System.IO.StreamReader($errStream)
            $errBody = $reader.ReadToEnd()
            $reader.Close()
            Write-Host "server response:" -ForegroundColor Yellow
            Write-Host $errBody
        }
    } catch {
        Write-Host "error detail: $($_.Exception.Message)" -ForegroundColor Yellow
    }
    Remove-Item -Path agent.zip -Force -ErrorAction SilentlyContinue
    if ($install_type -eq "TASK") { throw "Agent package preparation failed" }
    Pause
    return
}

Write-Host "agent.zip downloaded. start unzip it"
Unzip-File "$PWD/agent.zip" "$PWD"
if (-not $?) {
    Write-Host "unzip agent.zip error" -ForegroundColor Red
    if ($install_type -eq "TASK") { throw "Agent package preparation failed" }
    Pause
    return
}
Write-Host "unzip agent.zip succ" -ForegroundColor Green

Write-Host "start install devops agent"
$agent_id = "##agentId##"
Write-Host "agent_id=$agent_id"
$service_name = "devops_agent_$agent_id"
Write-Host "service_name=$service_name"
Write-Host "install_type=$install_type"

Write-Host "work_dir: $work_dir"

if (Test-Path "jdk17.zip") {
    if (Test-Path "jdk17") {
        Write-Host "jdk17 already exists, skip unzip"
    } else {
        Write-Host "unzip jdk17"
        Unzip-File "$work_dir\jdk17.zip" "$work_dir\jdk17"
    }
} else {
    Write-Host "'jdk17.zip' is not exist" -ForegroundColor Yellow
}

if (Test-Path "jre.zip") {
    if (Test-Path "jdk") {
        Write-Host "jdk already exists, skip unzip"
    } else {
        Write-Host "unzip jdk"
        Unzip-File "$work_dir\jre.zip" "$work_dir\jdk"
    }
} else {
    Write-Host "'jre.zip' is not exist" -ForegroundColor Yellow
}

New-Item -ItemType Directory -Force -Path "$work_dir\logs" | Out-Null
New-Item -ItemType Directory -Force -Path "$work_dir\workspace" | Out-Null

$agent_exe = "$work_dir\devopsAgent.exe"
Write-Host "Installing agent via CLI..."
if ([string]::IsNullOrEmpty($install_type) -or $install_type -eq "SERVICE") {
    # Limit credential variables to this scope, including when run via Invoke-Expression.
    & {
        $ErrorActionPreference = 'Stop'
        # A literal prefix prevents a leading '@ in either value from ending a here-string.
        $service_username = (@'
x##serviceUsername##
'@).Substring(1)
        $service_password = (@'
x##servicePassword##
'@).Substring(1)
        if ([string]::IsNullOrEmpty($service_username) -and [string]::IsNullOrEmpty($service_password)) {
            & $agent_exe install
            if ($LASTEXITCODE -ne 0) { throw "Service installation failed (exit $LASTEXITCODE)" }
            return
        }
        if ([string]::IsNullOrWhiteSpace($service_username) -or [string]::IsNullOrEmpty($service_password)) {
            throw "Both the service account and password are required"
        }
        # Send only ASCII over native stdin, even under a profile that emits a BOM.
        $OutputEncoding = [Text.Encoding]::ASCII
        $credentials = ConvertTo-Json -Compress -InputObject @{ username = $service_username; password = $service_password }
        [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($credentials)) | & $agent_exe install service-account
        if ($LASTEXITCODE -ne 0) { throw "Service account installation failed (exit $LASTEXITCODE)" }
    }
} elseif ($install_type -eq "TASK") {
    & {
        # Windows PowerShell 5.1 treats redirected native stderr as error records.
        # Keep the CLI diagnostics and check the native exit code explicitly.
        $ErrorActionPreference = 'Continue'
        & $agent_exe install task 2>&1 | ForEach-Object {
            if ($_ -is [System.Management.Automation.ErrorRecord] -and
                $_.FullyQualifiedErrorId -notlike 'NativeCommandError*') {
                throw $_
            }
            $_.ToString()
        }
        if ($LASTEXITCODE -ne 0) {
            throw "Task registration failed (exit $LASTEXITCODE)"
        }
    }
    Write-Host "Agent task registered" -ForegroundColor Green
    return
} else {
    Write-Host "Unknown install_type: $install_type install failed" -ForegroundColor Red
    Pause
    return
}
if ($LASTEXITCODE -eq 0) {
    Write-Host "agent service installed and started" -ForegroundColor Green
} else {
    Write-Host "agent install failed (exit $LASTEXITCODE)" -ForegroundColor Red
}

Pause
