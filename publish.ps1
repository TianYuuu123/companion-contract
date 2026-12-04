# One-shot publish helper for this repository.
# Usage:  powershell -ExecutionPolicy Bypass -File .\publish.ps1
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

if (-not (Get-Command git -ErrorAction SilentlyContinue)) {
    Write-Host 'Git not found. Install it first:' -ForegroundColor Red
    Write-Host '  winget install --id Git.Git -e --source winget'
    Write-Host 'or download from https://git-scm.com/download/win'
    exit 1
}

if (-not (Test-Path '.git')) {
    git init | Out-Host
}

if (-not (git config user.name))  { git config user.name  'TianYuuu123' }
if (-not (git config user.email)) { git config user.email 'TianYuuu123@users.noreply.github.com' }

git add -A
$staged = git diff --cached --name-only
$count = ($staged | Measure-Object).Count
Write-Host ("Staged files: " + $count)

$bad = $staged | Where-Object { $_ -match '^(libs/|build/|\.gradle/|run/)' }
if ($bad) {
    Write-Host 'ERROR: these must not be committed:' -ForegroundColor Red
    $bad | ForEach-Object { Write-Host ('  ' + $_) }
    exit 1
}

if ($count -gt 0) {
    git commit -m 'Initial commit: Companion Contract 1.0.0'
} else {
    Write-Host 'Nothing new to commit.'
}

git branch -M main
$remotes = git remote
if ($remotes -contains 'origin') {
    git remote remove origin
}
git remote add origin https://github.com/TianYuuu123/companion-contract.git

Write-Host ''
Write-Host 'Local commit is ready. Next step (needs your GitHub credentials):' -ForegroundColor Green
Write-Host '  git push -u origin main'
Write-Host ''
Write-Host 'If GitHub asks for a password, paste a Personal Access Token instead.'
