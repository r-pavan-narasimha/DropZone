$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$target = Join-Path $root '.env'
$template = Get-Content -LiteralPath (Join-Path $root '.env.example')
$random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try {
    $lines = foreach ($line in $template) {
        if ($line -match '^(MYSQL_PASSWORD|MYSQL_ROOT_PASSWORD|RABBITMQ_DEFAULT_PASS)=$') {
            $bytes = New-Object byte[] 32
            $random.GetBytes($bytes)
            $line + [BitConverter]::ToString($bytes).Replace('-', '')
        } else {
            $line
        }
    }
    $lines | Out-File -LiteralPath $target -Encoding ascii -NoClobber
    Write-Host 'Created .env with local development credentials.'
} finally {
    $random.Dispose()
}
