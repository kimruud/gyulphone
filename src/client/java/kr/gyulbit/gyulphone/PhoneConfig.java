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

    public static class Contact {
        public String name;
        public String label;

        public Contact() {}

        public Contact(String name, String label) {
            this.name = name;
            this.label = label;
        }
    }

    public boolean darkMode = true;
    public boolean pinEnabled = false;
    public String pinCode = "0000";
    public boolean silentMode = false;
    public String ringtone = "bell";
    public List<String> installedApps = new ArrayList<>(Arrays.asList(
            "settings", "appstore", "gyulstagram", "map", "bank", "loan", "gyulpay"
    ));
    public List<String> memos = new ArrayList<>(Arrays.asList(
            "귤빛마을 귤폰 18 프로에 오신 걸 환영해요!"
    ));
    public List<Contact> contacts = new ArrayList<>();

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
                if (INSTANCE != null) {
                    if (INSTANCE.installedApps == null) {
                        INSTANCE.installedApps = new ArrayList<>(Arrays.asList(
                                "settings", "appstore", "gyulstagram", "map", "bank", "loan", "gyulpay"
                        ));
                    }
                    if (INSTANCE.memos == null) INSTANCE.memos = new ArrayList<>();
                    if (INSTANCE.contacts == null) INSTANCE.contacts = new ArrayList<>();
                    if (INSTANCE.ringtone == null || INSTANCE.ringtone.isBlank()) INSTANCE.ringtone = "bell";
                    if (INSTANCE.pinCode == null || INSTANCE.pinCode.length() != 4) INSTANCE.pinCode = "0000";
                    return;
                }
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

    public boolean addContact(String name, String label) {
        String cleanName = name.trim();
        if (cleanName.isEmpty()) return false;
        String cleanLabel = (label == null || label.isBlank()) ? cleanName : label.trim();
        for (Contact c : contacts) {
            if (c.name != null && c.name.equalsIgnoreCase(cleanName)) {
                c.label = cleanLabel;
                save();
                return true;
            }
        }
        contacts.add(0, new Contact(cleanName, cleanLabel));
        save();
        return true;
    }

    public void removeContact(String name) {
        contacts.removeIf(c -> c.name != null && c.name.equalsIgnoreCase(name));
        save();
    }
}
