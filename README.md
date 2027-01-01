# Femtocraft
Femtocraft for Minecraft 26.1.2 / NeoForge, written in Kotlin on [ItszuLib](https://github.com/Itszuvalex/ItszuLib).

GitHub is the home of this repository; the full history from the former GitLab repo (https://gitlab.com/Itszuvalex-Minecraft/Femtocraft) is here.

- `main`: Minecraft 26.1.2 / NeoForge, written in Kotlin (the port of v3, merged from `neoforge-26.1`). Building needs an ItszuLib checkout next to this one (see `settings.gradle` and `AGENTS.md`).
- `develop`, `develop-1.12.2*` and the older `develop-*` branches: the Minecraft 1.12.2 (Forge, Scala) line and older versions.

## Run it

```bash
git clone https://github.com/Itszuvalex/femtocraft
cd femtocraft
tools/dev.sh                # Windows: tools\dev.ps1
```

That clones [ItszuLib](https://github.com/Itszuvalex/ItszuLib) next to this checkout if it is missing and starts the dev client. With [Nix](https://nixos.org/download) nothing else has to be installed: the dev shell in `flake.nix` brings the JDKs and libraries. Without Nix, install a JDK 17 or newer first; Gradle downloads the JDKs the build uses.

| Command | What it does |
|---|---|
| `tools/dev.sh -b <branch>` | switch both repositories to a branch (`main` where one doesn't have it), then run the client |
| `tools/dev.sh` | run the client, with ItszuLib switched to the branch this checkout is on if it has one by that name, and updated from GitHub unless it has local changes |
| `tools/dev.sh build` | run any Gradle task instead of the client, e.g. `build` or `runGameTestServer` |
| `tools/dev.sh --setup` | only set up: clone ItszuLib and allow direnv in both repositories |
| `tools/itszulib-ref.sh <ref> runClient` | run against another ItszuLib branch, tag or commit without touching your ItszuLib checkout |

With [direnv](https://direnv.net) (hooked into your shell), `tools/dev.sh --setup` or `direnv allow` once makes entering the folder load the same dev shell, so plain `./gradlew runClient` works too.

`AGENTS.md` covers the build, tests and code in detail.
