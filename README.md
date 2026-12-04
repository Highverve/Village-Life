# Village Life

[![A walled desert city at dawn, made with Village Life]](https://github.com/user-attachments/assets/6018274a-9f61-4c82-a168-18b991742958)


Three interlinked NeoForge mods for Minecraft 1.21.1.

| Mod | Folder | What it does |
|---|---|---|
| **Action Text** | `action_text/` | Speech bubbles over mobs and blocks, with scripted lines for vanilla and many popular mods. |
| **Village Life** | `village_life/` | Villages that grow, build, hold votes, keep records, and defend themselves, with a Ledger to manage it all. |
| **Village Voices** | `village_voices/` | Conversations and reactions for villagers. Needs Action Text and Village Life. |

## Requirements

All three need **Minecraft 1.21.1** and **NeoForge 21.1** or newer.

### Action Text (client only)

- No other mods needed.
- It has speech-bubble lines for many mods (Naturalist, Mowzie's Mobs, Friends & Foes, Guard Villagers, Aether and more). They're only used when those mods are installed.

### Village Life (client and server)

- No other mods are required.
- Recommended:
  - **[Guard Villagers](https://modrinth.com/mod/guard-villagers)**. The village's guards (patrols, arrests, jails and target hunting) are Guard Villagers' guards. Without it, iron golems are the village's only defenders.
  - **Action Text** and **Village Voices**, so villagers speak their reactions.
- Optional:
  - **[Jade](https://modrinth.com/mod/jade)** shows your regard with a villager or guard, and a village's name, population and your standing when you look at its bell.
  - **[Waystones](https://modrinth.com/mod/waystones)** names a village after the waystone that stands in it.
- Recognised when installed:
  - **Towns and Towers**, **Oh The Biomes We've Gone** and **Biomes O' Plenty** villages and building styles.
  - **Friends & Foes** and **Golem Overhaul** golems.

### Village Voices (client only, singleplayer)

- Requires **Action Text** and **Village Life**.
- Needs a **local AI model server** for conversations, using an OpenAI-compatible API:
  - **[LM Studio](https://lmstudio.ai)** is the default, at `http://127.0.0.1:1234/v1`. Ollama (`http://127.0.0.1:11434/v1`), llama.cpp and similar servers also work.
  - The default model setting is a model loaded under the id `action-text`. It's tuned for **Qwen3 8B**: replies get Qwen3's `/no_think` switch.
  - Settings are in `config/village_voices/settings.json`: `aiUrl`, `aiModel`, `aiNoThink`, `aiStartCommand` and others.
  - On Windows with LM Studio, the mod can write `config/action_text/start-ai.ps1`. That script starts the server and loads the model on the CPU, so it doesn't compete with Minecraft for the GPU.
- Without a model server, the scripted lines (greetings, crowd chatter, reactions) still work. Only the AI conversations are off.

### Recommended companions

None of these are required, but village life plays best with them:

- **Better Days** for longer days, so villagers have time to work, build, gather and hold their events. Twice as long is a good fit: set `daySpeed = 0.5` in `config/betterdays-common.toml`. Longer nights are optional (`nightSpeed = 0.5` doubles them, `0.6667` makes them half again as long).
- **Enhanced Celestials 2** (Core and Default Lunar Events), plus add-ons like **Horde Moon 2**, **Spider Moon 2** and **Ender Moon 2**, for lunar events that bring harder nights, giving the guards, militia and night watch something to face.
- **Improved Mobs**, so monsters pick up and use weapons and armor, making raids on the village more dangerous.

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
