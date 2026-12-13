package com.example.nametageditor;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** config.json, language files and saved identities, all in config/nametageditor/. */
public final class Settings {
    public static final class Config {
        public String language = "en";
        public boolean allowDuplicateNicknames = true;
        public boolean nicknameCommandTargets = true;
        public boolean skinOverrideEnabled = false;
        public int maxNicknameLength = 16;
        public String nicknamePattern = "^[A-Za-z0-9_]+$";
        public boolean joinQuitMessageEnabled = true;
        public String joinFormat = "%name% joined the Game";
        public String quitFormat = "%name% left the Game";
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("nametageditor");
    public static Config config = new Config();
    private static final Map<String, String> lang = new HashMap<>();

    public static void load() {
        try {
            Files.createDirectories(DIR.resolve("lang"));
            Path file = DIR.resolve("config.json");
            if (Files.exists(file)) config = GSON.fromJson(Files.readString(file), Config.class);
            if (config == null) config = new Config();
            Files.writeString(file, GSON.toJson(config));

            lang.clear();
            try (InputStream in = Settings.class.getResourceAsStream("/assets/nametageditor/en.json")) {
                merge(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
            Path en = DIR.resolve("lang/en.json");
            if (!Files.exists(en)) Files.writeString(en, GSON.toJson(lang));
            Path chosen = DIR.resolve("lang").resolve(config.language.replaceAll("[^A-Za-z_-]", "") + ".json");
            if (Files.exists(chosen)) merge(Files.readString(chosen));
        } catch (IOException | JsonParseException e) {
            NametagEditorMod.LOG.error("Could not load NametagEditor config", e);
        }
    }

    private static void merge(String json) {
        JsonParser.parseString(json).getAsJsonObject().entrySet()
            .forEach(e -> lang.put(e.getKey(), e.getValue().getAsString()));
    }

    /** tr("key", "placeholder", "value", ...) */
    public static String tr(String key, String... pairs) {
        String s = lang.getOrDefault(key, key);
        for (int i = 0; i + 1 < pairs.length; i += 2) s = s.replace("%" + pairs[i] + "%", pairs[i + 1]);
        return s;
    }

    static Path identitiesFile() { return DIR.resolve("identities.json"); }
    static Gson gson() { return GSON; }
}
