param(
    [Parameter(Mandatory)][ValidateSet('release', 'assets')][string]$Action,
    [Parameter(Mandatory)][int]$Build,
    [string]$Notes,
    [string]$Apk,
    [string]$Extras,
    [string[]]$More,
    [switch]$Experimental
)
# Publishes a build on GitHub Releases (tag build-N, title "Build N").
#   release: creates the release from the current HEAD, then uploads the APK and every file in the add-ons folder.
#   -Experimental: marked as a pre-release titled "Build N (Experimental)"; it never becomes releases/latest, so the
#                  app's updater does not offer it. -More: extra files for this release only.
#   assets:  on an existing release, uploads whatever is missing (APK and add-ons) and, with -Notes, replaces the notes.
# Uses the GitHub login Git already stored (Git Credential Manager); the token is never printed.
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
# From Build 111 on the APK is the release build signed with the project key (app-release.apk copied to this name).
if (-not $Apk) { $Apk = Join-Path (Split-Path $root -Parent) "Mesh-Unity-Build-$Build.apk" }
if (-not $Extras) { $Extras = Join-Path (Split-Path $root -Parent) 'Mesh-Unity-complementos' }
$git = (Get-Command git -ErrorAction SilentlyContinue).Source
if (-not $git) { $git = 'C:\Program Files\Git\cmd\git.exe' }

$env:GCM_INTERACTIVE = 'never'; $env:GIT_TERMINAL_PROMPT = '0'
$psi = New-Object Diagnostics.ProcessStartInfo $git, 'credential fill'
$psi.UseShellExecute = $false; $psi.RedirectStandardInput = $true; $psi.RedirectStandardOutput = $true
$p = [Diagnostics.Process]::Start($psi)
# the first line absorbs the BOM Windows PowerShell puts on redirected input
$p.StandardInput.Write("x-bom=1`nprotocol=https`nhost=github.com`n`n"); $p.StandardInput.Close()
$token = ($p.StandardOutput.ReadToEnd() -split "`n" | Where-Object { $_ -like 'password=*' }) -replace '^password=', ''
$p.WaitForExit()
if (-not $token) { throw 'Nenhum login do GitHub guardado pelo Git. Faça um git push primeiro.' }
$h = @{ Authorization = "Bearer $token"; Accept = 'application/vnd.github+json'; 'X-GitHub-Api-Version' = '2022-11-28'; 'User-Agent' = 'mesh-unity-release' }
$repo = 'https://api.github.com/repos/Mesh-Unity/MeshUnity'

function Send-Json($method, $url, $obj) {
    $body = [Text.Encoding]::UTF8.GetBytes(($obj | ConvertTo-Json -Depth 5))
    Invoke-RestMethod -Method $method -Uri $url -Headers $h -Body $body -ContentType 'application/json; charset=utf-8'
}
function Read-Notes { if ($Notes) { [IO.File]::ReadAllText($Notes, [Text.Encoding]::UTF8) } }

$tag = "build-$Build"
if ($Action -eq 'release') {
    $text = Read-Notes
    if (-not $text) { throw 'Informe -Notes com as notas do release.' }
    $sha = (& $git -C $root rev-parse HEAD).Trim()
    $title = if ($Experimental) { "Build $Build (Experimental)" } else { "Build $Build" }
    $rel = Send-Json 'POST' "$repo/releases" @{ tag_name = $tag; target_commitish = $sha; name = $title; body = $text
        prerelease = [bool]$Experimental; make_latest = $(if ($Experimental) { 'false' } else { 'true' }) }
} else {
    $rel = Invoke-RestMethod -Uri "$repo/releases/tags/$tag" -Headers $h
    $text = Read-Notes
    if ($text) { $rel = Send-Json 'PATCH' "$repo/releases/$($rel.id)" @{ body = $text } }
}

$have = @($rel.assets | ForEach-Object { $_.name })
$files = @(@{ path = $Apk; name = "Mesh-Unity-Build-$Build.apk" })
# The app's updater only offers an APK whose SHA-256 file sits next to it, and checks the download against it.
if (Test-Path $Apk) {
    $hashFile = "$Apk.sha256"
    $hash = (Get-FileHash $Apk -Algorithm SHA256).Hash.ToLower()
    [IO.File]::WriteAllText($hashFile, "$hash  Mesh-Unity-Build-$Build.apk`n", (New-Object Text.UTF8Encoding $false))
    $files += @{ path = $hashFile; name = "Mesh-Unity-Build-$Build.apk.sha256" }
}
foreach ($m in $More) { $files += @{ path = $m; name = [IO.Path]::GetFileName($m) } }
if (Test-Path $Extras) { Get-ChildItem $Extras -File | Sort-Object Name | ForEach-Object { $files += @{ path = $_.FullName; name = $_.Name } } }
$types = @{ '.sha256' = 'text/plain; charset=utf-8'; '.apk' = 'application/vnd.android.package-archive'; '.zip' = 'application/zip'; '.txt' = 'text/plain; charset=utf-8'; '.md' = 'text/markdown; charset=utf-8' }
$up = $rel.upload_url -replace '\{.*\}', ''
foreach ($f in $files) {
    if ($have -contains $f.name) { "já existe: $($f.name)"; continue }
    if (-not (Test-Path $f.path)) { throw "Arquivo não encontrado: $($f.path)" }
    $type = $types[[IO.Path]::GetExtension($f.name).ToLower()]; if (-not $type) { $type = 'application/octet-stream' }
    $a = Invoke-RestMethod -Method POST -Uri "$($up)?name=$([Uri]::EscapeDataString($f.name))" -Headers $h -InFile $f.path -ContentType $type
    "enviado: $($a.name) ($([math]::Round($a.size / 1KB)) KB)"
}
"release: $($rel.html_url)"
