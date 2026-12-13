# NametagEditor (Fabric, Minecraft 1.21.11)

Server-side mod. Requires Fabric Loader and Fabric API. Players don't need to install it.

## Build
* GitHub: push this folder to a repository, open Actions > build, download the artifact.
* Locally: with JDK 21 and Gradle 9.2 installed, run `gradle build`. The jar is in `build/libs/`
  (use the one without `-sources`).

This source has not been compiled or run yet.

## Differences from the Paper plugin
* Admin = server operator. There are no permission nodes.
* Config and data are JSON in `config/nametageditor/`. Plugin data is not imported.
* Only English text is included (all the plugin's language files were English).
  Add `lang/<code>.json` and set `language` to translate.
* Nicknames work as command targets through name lookup instead of rewriting command text.
* Vanilla player-name tab completion still shows real names.
* Death messages always use nicknames.
* A changed skin is visible to others at once; your own view may not update.
* CustomizableRanks refresh is removed (Paper only).
* The overhead nametag is not changed.
