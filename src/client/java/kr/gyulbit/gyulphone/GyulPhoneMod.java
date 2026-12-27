package kr.gyulbit.gyulphone;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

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
                InputConstants.KEY_UP,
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

        // 서버 채팅에서 귤스타그램·문자·전화 알림 자동 수집 + 벨소리 재생!
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) return;
            String raw = message.getString();
            String now = LocalTime.now().format(HM);
            PhoneConfig cfg = PhoneConfig.get();

            if (raw.contains("[귤스타그램]")) {
                String clean = raw.replace("[귤스타그램]", "").trim();
                addCap(GYULSTAGRAM_FEED, now + " | " + clean, 20);
                addCap(NOTIFICATIONS, "귤스타그램 · " + clean, 5);
                if (!cfg.silentMode) playRingtone(cfg.ringtone);
            } else if (raw.contains("[전화 수신 중]")) {
                String clean = raw.replace("[전화 수신 중]", "").trim();
                addCap(NOTIFICATIONS, "전화 · " + clean, 5);
                if (!cfg.silentMode) playRingtone(cfg.ringtone);
            } else if (raw.contains("[새 문자 도착]")) {
                String clean = raw.replace("[새 문자 도착]", "").trim();
                addCap(SMS_LOG, now + " | " + clean, 20);
                addCap(NOTIFICATIONS, "문자 · " + clean, 5);
                if (!cfg.silentMode) playRingtone(cfg.ringtone);
            } else if (raw.contains("[문자 전송 완료]")) {
                String clean = raw.replace("[귤폰]", "").replace("[문자 전송 완료]", "나 →").trim();
                addCap(SMS_LOG, now + " | " + clean, 20);
            }
        });
    }

    public static void playRingtone(String id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getSoundManager() == null) return;
        String key = (id == null) ? "bell" : id;
        switch (key) {
            case "chime" -> mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME, 1.4F));
            case "harp" -> mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HARP, 1.25F));
            case "amethyst" -> mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.3F));
            case "fanfare" -> mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.45F));
            default -> mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 1.2F));
        }
    }

    public static void playTap() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getSoundManager() == null) return;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.25F));
    }

    public static String ringtoneName(String id) {
        if (id == null) return "클래식 벨";
        return switch (id) {
            case "chime" -> "맑은 차임";
            case "harp" -> "감성 하프";
            case "amethyst" -> "자수정 멜로디";
            case "fanfare" -> "경쾌한 팡파르";
            default -> "클래식 벨";
        };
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
