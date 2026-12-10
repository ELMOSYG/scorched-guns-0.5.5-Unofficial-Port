# Creates the GitHub labels described in docs/github-labels.md.
#
# Requires the GitHub CLI (https://cli.github.com/) and a one-time `gh auth login`.
# Re-running is safe: `gh label create --force` updates the colour and description of an existing label.
#
#   pwsh tools/setup_github_labels.ps1           # core set
#   pwsh tools/setup_github_labels.ps1 -All      # core set plus the optional groups
#   pwsh tools/setup_github_labels.ps1 -Repo owner/name   # target another repository

param(
    [switch]$All,
    [string]$Repo = ""
)

$ErrorActionPreference = "Stop"

if (-not (Get-Command gh -ErrorAction SilentlyContinue)) {
    Write-Host "gh (GitHub CLI) is not installed. Install it from https://cli.github.com/ and run: gh auth login" -ForegroundColor Red
    exit 1
}

$labels = @(
    # type
    @{ name = "bug";                 color = "d73a4a"; desc = "Behaviour that does not match what is intended" },
    @{ name = "crash";               color = "b60205"; desc = "Game crash or failed start-up" },
    @{ name = "enhancement";         color = "a2eeef"; desc = "Improvement to an existing feature" },
    @{ name = "addon";               color = "ededed"; desc = "Issue involving an addon or third-party content" },
    @{ name = "question";            color = "d876e3"; desc = "Usage or configuration question" },
    @{ name = "documentation";       color = "0075ca"; desc = "Docs, page copy or translation" },
    # status
    @{ name = "needs-info";          color = "fbca04"; desc = "Waiting for version, log or reproduction steps" },
    @{ name = "needs-repro";         color = "f9d0c4"; desc = "Could not reproduce; needs a reliable trigger" },
    @{ name = "confirmed";           color = "0e8a16"; desc = "Reproduced locally" },
    @{ name = "in-progress";         color = "1d76db"; desc = "Being worked on" },
    @{ name = "fixed-in-next";       color = "c2e0c6"; desc = "Fixed, waiting for the next release" },
    @{ name = "wontfix";             color = "ffffff"; desc = "Will not be changed (state the reason)" },
    # priority
    @{ name = "priority: high";      color = "b60205"; desc = "Crashes, save damage or broadly unplayable" },
    @{ name = "priority: medium";    color = "fbca04"; desc = "Hurts the experience, workable around" },
    @{ name = "priority: low";       color = "c5def5"; desc = "Edge case or cosmetic" },
    # areas
    @{ name = "area:guns";           color = "fef2c0"; desc = "Guns, attachments and their numbers" },
    @{ name = "area:raids";          color = "fef2c0"; desc = "Raids, the COG faction and gunner mobs" },
    @{ name = "area:rendering";      color = "d4c5f9"; desc = "Models, animation, particles, shaders" },
    # compatibility
    @{ name = "compat:sable";        color = "bfdadc"; desc = "Sable physical structures" },
    @{ name = "compat:create";       color = "bfdadc"; desc = "Create and its addons: recipes and production lines" },
    # side
    @{ name = "side:client";         color = "c2e0c6"; desc = "Only happens on the client" },
    @{ name = "side:server";         color = "c2e0c6"; desc = "Only happens on the server" }
)

if ($All) {
    $labels += @(
        @{ name = "area:ammo";           color = "fef2c0"; desc = "Ammunition" },
        @{ name = "area:turrets";        color = "fef2c0"; desc = "Turrets" },
        @{ name = "area:machines";       color = "fef2c0"; desc = "Machines and production blocks" },
        @{ name = "area:blueprints";     color = "fef2c0"; desc = "Blueprints and gun bench progression" },
        @{ name = "area:exosuit";        color = "fef2c0"; desc = "Exo-suits" },
        @{ name = "area:networking";     color = "d4c5f9"; desc = "Packets, sync and client-server behaviour" },
        @{ name = "area:config";         color = "d4c5f9"; desc = "Config options" },
        @{ name = "area:localization";   color = "d4c5f9"; desc = "Translations" },
        @{ name = "area:performance";    color = "d4c5f9"; desc = "Lag, tick cost and memory" },
        @{ name = "compat:jei";          color = "bfdadc"; desc = "JEI" },
        @{ name = "compat:maid";         color = "bfdadc"; desc = "Touhou Little Maid" },
        @{ name = "compat:guard-villagers"; color = "bfdadc"; desc = "Guard Villagers" },
        @{ name = "compat:spartan-shields"; color = "bfdadc"; desc = "Spartan Shields Unofficial" },
        @{ name = "compat:modular-golems";  color = "bfdadc"; desc = "Modular Golems" },
        @{ name = "compat:ironslib";        color = "bfdadc"; desc = "IronsLib / Immersive Armors style weapons" },
        @{ name = "compat:shaders";         color = "bfdadc"; desc = "Shader packs and EMF / Fresh Animations" },
        @{ name = "blocked";             color = "5319e7"; desc = "Waiting on an upstream mod or another issue" },
        @{ name = "duplicate";           color = "cfd3d7"; desc = "Already reported elsewhere" },
        @{ name = "invalid";             color = "e4e669"; desc = "Not a bug in this project" },
        @{ name = "good first issue";    color = "7057ff"; desc = "Self-contained and easy to start on" },
        @{ name = "help wanted";         color = "008672"; desc = "Outside help welcome" }
    )
}

$repoArgs = @()
if ($Repo) {
    $repoArgs = @("--repo", $Repo)
}

$created = 0
$updated = 0
foreach ($label in $labels) {
    $out = gh label create $label.name --color $label.color --description $label.desc --force @repoArgs 2>&1
    if ($LASTEXITCODE -ne 0) {
        Write-Host ("failed: {0} - {1}" -f $label.name, ($out -join " ")) -ForegroundColor Red
        continue
    }

    if (($out -join " ") -match "already exists|updated") {
        $updated++
    } else {
        $created++
    }
}

Write-Host ("done: {0} labels created, {1} existing labels refreshed" -f $created, $updated) -ForegroundColor Green
