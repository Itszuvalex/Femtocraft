#!/usr/bin/env bash
# Sets up and runs Femtocraft with its sibling ItszuLib checkout, from a fresh clone of this repository.
#
#   tools/dev.sh                       run the dev client
#   tools/dev.sh -b <branch>           switch both repositories to <branch> first, then run the client
#   tools/dev.sh build                 any Gradle tasks and arguments instead, e.g. tools/dev.sh runGameTestServer
#   tools/dev.sh -Pshowcase            only options: they go to runClient
#   tools/dev.sh --setup [-b <branch>] clone, switch and allow direnv, but run nothing
#
# Clones ItszuLib next to this checkout if it is missing. With -b, both repositories are fetched, switched and
# fast-forwarded; one that has no such branch goes to main. It stops before changing anything if either has
# uncommitted changes. Without -b, ItszuLib alone is switched to the branch this checkout is on, if it has one by that
# name, and that branch or main is fast-forwarded to origin's. Any other branch, or one with uncommitted changes or
# commits of its own, stays as it is. On NixOS, or when there is no Java but Nix is installed, Gradle runs in the dev shell
# (flake.nix), which brings both JDKs; inside that shell already (direnv, nix develop) it runs directly.
#
# To keep your ItszuLib checkout as it is and only build against another ref, see tools/itszulib-ref.sh.
#
# Environment: ITSZULIB_DIR  the ItszuLib checkout (default ../ItszuLib)
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
itszulib="${ITSZULIB_DIR:-$root/../ItszuLib}"

say() { echo "dev: $*" >&2; }
die() { say "$*"; exit 1; }
has() { command -v "$1" >/dev/null 2>&1; }

clone_itszulib() {
  [ ! -f "$itszulib/settings.gradle" ] || return 0
  # The same host and protocol as this checkout's origin.
  local url
  url="$(git -C "$root" remote get-url origin 2>/dev/null | sed -nE 's#^(.*[/:])[Ff]emtocraft(\.git)?/?$#\1ItszuLib.git#p')" || true
  say "cloning ItszuLib into $itszulib"
  git clone "${url:-https://github.com/Itszuvalex/ItszuLib.git}" "$itszulib"
}

has_branch() { # <repo> <branch>
  git -C "$1" show-ref --verify --quiet "refs/remotes/origin/$2" || git -C "$1" show-ref --verify --quiet "refs/heads/$2"
}

switch_both() { # <branch>
  local repo target
  for repo in "$itszulib" "$root"; do
    [ -z "$(git -C "$repo" status --porcelain --untracked-files=no)" ] ||
      die "$repo has uncommitted changes; commit or stash them, or leave out -b"
    git -C "$repo" fetch --quiet origin || die "could not fetch $repo"
  done
  has_branch "$itszulib" "$1" || has_branch "$root" "$1" || die "neither repository has a branch '$1'"
  for repo in "$itszulib" "$root"; do
    target="$1"
    has_branch "$repo" "$target" || target=main
    git -C "$repo" switch --quiet "$target" || die "could not switch $repo to $target"
    if git -C "$repo" show-ref --verify --quiet "refs/remotes/origin/$target"; then
      git -C "$repo" merge --quiet --ff-only "origin/$target" ||
        say "could not update $target to origin's (see above); using it as it is"
    fi
    say "$(basename "$(cd "$repo" && pwd)") on $target at $(git -C "$repo" log -1 --format='%h %s')"
  done
}

# Fast-forwards ItszuLib's <branch>, which it is on, to origin's, unless that would touch local work. Never stops the run.
update_itszulib() { # <branch>
  local behind
  git -C "$itszulib" show-ref --verify --quiet "refs/remotes/origin/$1" || return 0
  behind="$(git -C "$itszulib" rev-list --count "HEAD..origin/$1")" || return 0
  [ "$behind" != 0 ] || return 0
  if [ -n "$(git -C "$itszulib" status --porcelain --untracked-files=no)" ]; then
    say "ItszuLib's $1 is $behind commits behind origin's, but has uncommitted changes; using it as it is"
  elif git -C "$itszulib" merge --quiet --ff-only "origin/$1"; then
    say "ItszuLib's $1 updated by $behind commits, to $(git -C "$itszulib" log -1 --format='%h %s')"
  else
    say "ItszuLib's $1 is $behind commits behind origin's and could not be updated (see above); using it as it is"
  fi
}

# Without -b: puts ItszuLib on this checkout's branch if it has one by that name, and updates it. Never stops the run.
match_itszulib() {
  local branch current
  branch="$(git -C "$root" symbolic-ref --quiet --short HEAD)" || return 0
  current="$(git -C "$itszulib" symbolic-ref --quiet --short HEAD)" || current="a detached commit"
  git -C "$itszulib" fetch --quiet origin || say "could not fetch ItszuLib; using what it has"
  if [ "$branch" = "$current" ]; then
    update_itszulib "$current"
  elif ! has_branch "$itszulib" "$branch"; then
    say "ItszuLib has no branch $branch; staying on $current"
    [ "$current" != main ] || update_itszulib main
  elif [ -n "$(git -C "$itszulib" status --porcelain --untracked-files=no)" ]; then
    say "ItszuLib has a branch $branch, but also uncommitted changes; staying on $current"
  elif ! git -C "$itszulib" switch --quiet "$branch"; then
    say "could not switch ItszuLib to $branch; staying on $current"
  else
    say "ItszuLib switched from $current to $branch, to match this checkout"
    update_itszulib "$branch"
  fi
}

allow_direnv() {
  if ! has direnv; then
    say "direnv is not installed; that is fine, tools/dev.sh loads the environment itself"
    return
  fi
  local repo
  for repo in "$itszulib" "$root"; do
    [ ! -f "$repo/.envrc" ] || direnv allow "$repo/.envrc"
  done
  say "direnv allowed in both repositories"
}

run_gradle() {
  cd "$root"
  [ -z "${ITSZULIB_DIR:-}" ] || set -- "-Pitszulib_dir=$(cd "$itszulib" && pwd)" "$@"
  local java=no
  if [ -n "${JAVA_HOME:-}" ] || has java; then java=yes; fi
  if [ -z "${JDK_21:-}" ] && has nix && { [ -e /etc/NIXOS ] || [ "$java" = no ]; }; then
    say "entering the Nix dev shell (the first time downloads the JDKs)"
    exec nix --extra-experimental-features 'nix-command flakes' develop "$root" --command ./gradlew "$@"
  fi
  [ "$java" = yes ] || die "no Java found: install Nix (https://nixos.org/download) or a JDK 17 or newer"
  exec ./gradlew "$@"
}

# A function, so that bash has read the whole script before a branch switch replaces this file.
main() {
  local branch="" setup=no arg task=no
  while [ $# -gt 0 ]; do
    case "$1" in
      -h|--help) sed -n '2,/^set /{/^#/s/^# \{0,1\}//p;}' "${BASH_SOURCE[0]}"; exit 0 ;;
      -b|--branch) [ $# -ge 2 ] || die "$1 needs a branch name"; branch="$2"; shift 2 ;;
      --setup) setup=yes; shift ;;
      *) break ;;
    esac
  done
  for arg in "$@"; do case "$arg" in -*) ;; *) task=yes ;; esac; done
  [ "$task" = yes ] || set -- runClient "$@"

  has git || die "git is not installed"
  clone_itszulib
  if [ -n "$branch" ]; then switch_both "$branch"; else match_itszulib; fi
  if [ "$setup" = yes ]; then
    allow_direnv
    say "ready: tools/dev.sh runs the client"
    exit 0
  fi
  run_gradle "$@"
}

main "$@"; exit
