package kr.gyulbit.gyulphone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class PhoneConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("gyulphone.json");

    public boolean darkMode = true;
    public boolean pinEnabled = false;
    public String pinCode = "0000";
    public boolean silentMode = false;
    public List<String> installedApps = new ArrayList<>(Arrays.asList(
            "settings", "appstore", "gyulstagram", "map", "bank", "loan", "gyulpay"
    ));
    public List<String> memos = new ArrayList<>(Arrays.asList(
            "귤빛마을 귤폰 18 프로에 오신 걸 환영해요!"
    ));

    private static PhoneConfig INSTANCE;

    public static PhoneConfig get() {
        if (INSTANCE == null) {
            load();
        }
        return INSTANCE;
    }

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                String json = Files.readString(CONFIG_PATH);
                INSTANCE = GSON.fromJson(json, PhoneConfig.class);
                if (INSTANCE != null) return;
            } catch (Exception ignored) {
            }
        }
        INSTANCE = new PhoneConfig();
        save();
    }

    public static void save() {
        if (INSTANCE == null) return;
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Files.writeString(CONFIG_PATH, GSON.toJson(INSTANCE));
        } catch (IOException ignored) {
        }
    }
}
