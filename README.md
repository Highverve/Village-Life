# Village Life

Three interlinked NeoForge mods for Minecraft 1.21.1.

| Mod | Folder | What it does |
|---|---|---|
| **Action Text** | `action_text/` | Speech bubbles over mobs and blocks, with scripted lines for vanilla and many popular mods. |
| **Village Life** | `village_life/` | Villages that grow, build, hold votes, keep records, and defend themselves, with a Ledger to manage it all. |
| **Village Voices** | `village_voices/` | Conversations and reactions for villagers. Needs Action Text and Village Life. |

## Building

The mods build with plain `javac` against the libraries the vanilla launcher installs, without Gradle.

Requirements:
- Windows with Git Bash
- A Java 21 JDK (set `JAVA_HOME`, or `JDK` to its `bin` folder)
- NeoForge 21.1.267 installed through the vanilla launcher, so its libraries are in `%APPDATA%\.minecraft\libraries`
- For Village Life: Jade and Waystones jars in a mods folder (`%APPDATA%\.minecraft-neoforge\mods` by default)

Build Action Text and Village Life before Village Voices, which compiles against them:

```bash
(cd action_text && ./build.sh)
(cd village_life && ./build.sh)
(cd village_voices && ./build.sh)
```

Each jar lands in `<mod>/build/`. See `build-env.sh` to point the build at other folders.

## License

MIT. See [LICENSE](LICENSE).
