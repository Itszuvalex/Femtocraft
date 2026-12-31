# Sets up and runs Femtocraft with its sibling ItszuLib checkout, from a fresh clone of this repository.
# Windows twin of tools/dev.sh, without the Nix and direnv parts: it needs a JDK 17 or newer to start Gradle, which
# downloads the JDKs the build uses.
#
#   tools\dev.ps1                       run the dev client
#   tools\dev.ps1 -b <branch>           switch both repositories to <branch> first (main where it is missing)
#   tools\dev.ps1 build                 any Gradle tasks and arguments instead
#   tools\dev.ps1 --setup [-b <branch>] clone and switch, but run nothing
#
# Without -b, ItszuLib alone is switched to the branch this checkout is on, if it has one by that name; otherwise, or
# with uncommitted changes in it, it stays as it is.
#
# Environment: ITSZULIB_DIR  the ItszuLib checkout (default ..\ItszuLib)
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$itszulib = if ($env:ITSZULIB_DIR) { $env:ITSZULIB_DIR } else { Join-Path (Split-Path -Parent $root) 'ItszuLib' }

function Die($message) { Write-Host "dev: $message"; exit 1 }
function Test-Ref($repo, $ref) { git -C $repo show-ref --verify --quiet $ref; return $LASTEXITCODE -eq 0 }
function Test-Branch($repo, $name) {
    return (Test-Ref $repo "refs/remotes/origin/$name") -or (Test-Ref $repo "refs/heads/$name")
}

$branch = $null
$setup = $false
$rest = @($args)
while ($rest.Count -gt 0) {
    if ($rest[0] -in '-b', '--branch') {
        if ($rest.Count -lt 2) { Die "$($rest[0]) needs a branch name" }
        $branch = $rest[1]
        $rest = @($rest | Select-Object -Skip 2)
    } elseif ($rest[0] -eq '--setup') {
        $setup = $true
        $rest = @($rest | Select-Object -Skip 1)
    } else { break }
}
if (-not ($rest | Where-Object { $_ -notlike '-*' })) { $rest = @('runClient') + $rest }

if (-not (Test-Path (Join-Path $itszulib 'settings.gradle'))) {
    # The same host and protocol as this checkout's origin.
    $origin = "$(git -C $root remote get-url origin)"
    $url = if ($origin -match '^(.*[/:])femtocraft(\.git)?/?$') { "$($Matches[1])ItszuLib.git" }
           else { 'https://github.com/Itszuvalex/ItszuLib.git' }
    Write-Host "dev: cloning ItszuLib into $itszulib"
    git clone $url $itszulib
    if ($LASTEXITCODE -ne 0) { Die 'clone failed' }
}

if ($branch) {
    foreach ($repo in $itszulib, $root) {
        if (git -C $repo status --porcelain --untracked-files=no) {
            Die "$repo has uncommitted changes; commit or stash them, or leave out -b"
        }
        git -C $repo fetch --quiet origin
        if ($LASTEXITCODE -ne 0) { Die "could not fetch $repo" }
    }
    if (-not ((Test-Branch $itszulib $branch) -or (Test-Branch $root $branch))) {
        Die "neither repository has a branch '$branch'"
    }
    foreach ($repo in $itszulib, $root) {
        $target = if (Test-Branch $repo $branch) { $branch } else { 'main' }
        git -C $repo switch --quiet $target
        if ($LASTEXITCODE -ne 0) { Die "could not switch $repo to $target" }
        if (Test-Ref $repo "refs/remotes/origin/$target") {
            git -C $repo merge --quiet --ff-only "origin/$target"
            if ($LASTEXITCODE -ne 0) { Write-Host "dev: could not update $target to origin's (see above); using it as it is" }
        }
        Write-Host "dev: $(Split-Path -Leaf $repo) on $target at $(git -C $repo log -1 --format='%h %s')"
    }
} else {
    # Never stops the run.
    $branch = git -C $root symbolic-ref --quiet --short HEAD
    $current = git -C $itszulib symbolic-ref --quiet --short HEAD
    if (-not $current) { $current = 'a detached commit' }
    if ($branch -and $branch -ne $current) {
        git -C $itszulib fetch --quiet origin
        if ($LASTEXITCODE -ne 0) { Write-Host 'dev: could not fetch ItszuLib; looking at the branches it has' }
        if (-not (Test-Branch $itszulib $branch)) {
            Write-Host "dev: ItszuLib has no branch $branch; staying on $current"
        } elseif (git -C $itszulib status --porcelain --untracked-files=no) {
            Write-Host "dev: ItszuLib has a branch $branch, but also uncommitted changes; staying on $current"
        } else {
            git -C $itszulib switch --quiet $branch
            if ($LASTEXITCODE -ne 0) {
                Write-Host "dev: could not switch ItszuLib to $branch; staying on $current"
            } else {
                if (Test-Ref $itszulib "refs/remotes/origin/$branch") {
                    git -C $itszulib merge --quiet --ff-only "origin/$branch"
                    if ($LASTEXITCODE -ne 0) { Write-Host "dev: could not update $branch to origin's (see above); using it as it is" }
                }
                Write-Host "dev: ItszuLib switched from $current to $branch, to match this checkout"
            }
        }
    }
}

if ($setup) { Write-Host 'dev: ready: tools\dev.ps1 runs the client'; exit 0 }
if (-not ($env:JAVA_HOME -or (Get-Command java -ErrorAction SilentlyContinue))) {
    Die 'no Java found: install a JDK 17 or newer (for example: winget install EclipseAdoptium.Temurin.25.JDK)'
}
$gradleArgs = @($rest)
if ($env:ITSZULIB_DIR) { $gradleArgs = @("-Pitszulib_dir=$((Resolve-Path $itszulib).Path)") + $gradleArgs }
Set-Location $root
& .\gradlew.bat @gradleArgs
exit $LASTEXITCODE
