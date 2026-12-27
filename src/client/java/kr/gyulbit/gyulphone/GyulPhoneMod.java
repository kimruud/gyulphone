package kr.gyulbit.gyulphone;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public class GyulPhoneMod implements ClientModInitializer {
    public static KeyMapping OPEN_PHONE_KEY;
    public static boolean sessionUnlocked = false;
    public static final List<String> NOTIFICATIONS = new ArrayList<>();
    public static final List<String> GYULSTAGRAM_FEED = new ArrayList<>();
    public static final List<String> SMS_LOG = new ArrayList<>();

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    @Override
    public void onInitializeClient() {
        PhoneConfig.load();

        OPEN_PHONE_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.gyulphone.open",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_P,
                KeyMapping.Category.MISC
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) {
                sessionUnlocked = false;
                return;
            }
            while (OPEN_PHONE_KEY.consumeClick()) {
                client.gui.setScreen(new GyulPhoneScreen());
            }
        });

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) return;
            String raw = message.getString();
            String now = LocalTime.now().format(HM);
            if (raw.contains("[귤스타그램]")) {
                String clean = raw.replace("[귤스타그램]", "").trim();
                addCap(GYULSTAGRAM_FEED, now + " | " + clean, 20);
                addCap(NOTIFICATIONS, "귤스타그램 · " + clean, 5);
            } else if (raw.contains("[새 문자 도착]") || raw.contains("[귤폰]")) {
                String clean = raw.replace("[새 문자 도착]", "").replace("[귤폰]", "").trim();
                addCap(SMS_LOG, now + " | " + clean, 20);
                addCap(NOTIFICATIONS, "문자 · " + clean, 5);
            }
        });
    }

    private static void addCap(List<String> list, String item, int max) {
        list.add(0, item);
        while (list.size() > max) {
            list.remove(list.size() - 1);
        }
    }

    public static void sendServerCommand(String cmdNoSlash) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.connection != null) {
            mc.player.connection.sendCommand(cmdNoSlash);
        }
    }
}
