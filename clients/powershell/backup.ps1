<#
.SYNOPSIS
Backs up a folder to a .zip file and reports the result to backup-monitor.

.DESCRIPTION
Works with Windows PowerShell 5.1, which every Windows Server has, and with PowerShell 7.
The token is read from the BACKUP_TOKEN environment variable.
Exit codes: 0 all good, 1 the backup failed, 2 the backup is good but nobody could be told.

.EXAMPLE
$env:BACKUP_TOKEN = '...'
.\backup.ps1 -Source C:\Data -Destination D:\Backups -Job files
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string] $Source,
    [Parameter(Mandatory)] [string] $Destination,
    [string] $Job = 'files',
    [string] $Server = [Environment]::MachineName,
    [string] $Url = 'http://localhost:8080'
)

$ErrorActionPreference = 'Stop'
if (-not $env:BACKUP_TOKEN) { throw 'Set BACKUP_TOKEN to the token of backup-monitor' }

function Send-Report([string] $Url, [hashtable] $Report) {
    $request = @{
        Uri         = "$Url/api/backups"
        Method      = 'Post'
        Headers     = @{ Authorization = "Bearer $env:BACKUP_TOKEN" }
        ContentType = 'application/json'
        Body        = $Report | ConvertTo-Json
        TimeoutSec  = 10
    }
    for ($attempt = 1; $attempt -le 3; $attempt++) {
        try {
            Invoke-RestMethod @request | Out-Null
            return $true
        } catch {
            Write-Warning "Attempt $attempt to report: $($_.Exception.Message)"
            Start-Sleep -Seconds $attempt
        }
    }
    return $false
}

$report = @{ server = $Server; job = $Job; status = 'failed'; sizeBytes = 0; durationSeconds = 0 }
$timer = [Diagnostics.Stopwatch]::StartNew()
$partial = $null

try {
    # .NET needs complete paths: it doesn't know the current folder of PowerShell.
    $sourcePath = (Resolve-Path -LiteralPath $Source).ProviderPath
    $folder = (New-Item -ItemType Directory -Force -Path $Destination).FullName
    $file = Join-Path $folder "$Job-$(Get-Date -Format 'yyyyMMdd-HHmmss').zip"
    $partial = "$file.partial"

    # Compress-Archive can't handle files over 2 GB in Windows PowerShell 5.1. This class can.
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [IO.Compression.ZipFile]::CreateFromDirectory($sourcePath, $partial)
    # It is renamed at the end, so an interrupted backup can't be mistaken for a good one.
    Move-Item -LiteralPath $partial -Destination $file

    $report.status = 'success'
    $report.sizeBytes = (Get-Item -LiteralPath $file).Length
    $report.checksum = (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash.ToLower()
    Write-Output "Backup created: $file ($($report.sizeBytes) bytes, SHA-256 $($report.checksum))"
} catch {
    if ($partial -and (Test-Path -LiteralPath $partial)) { Remove-Item -LiteralPath $partial }
    Write-Warning "The backup of $Source failed: $($_.Exception.Message)"
}

$report.durationSeconds = [long] $timer.Elapsed.TotalSeconds
$reported = Send-Report $Url $report

if ($report.status -eq 'failed') { exit 1 }
if (-not $reported) { exit 2 }
exit 0
