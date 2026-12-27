package kr.gyulbit.gyulphone;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class GyulPhoneScreen extends Screen {
    private static final int PHONE_W = 166;
    private static final int PHONE_H = 308;
    private static final int MARGIN = 12;

    private enum Page {
        LOCK, PIN_UNLOCK, PIN_SET, HOME, APPSTORE, GYULSTAGRAM, MAP, CALL, SMS, CALC, MEMO, WEATHER, SETTINGS
    }

    private Page page;
    private long openMillis;
    private String pinBuffer = "";
    private String pinFeedback = "";
    private String calcDisplay = "0";
    private double calcAcc = 0;
    private String calcOp = "";
    private boolean calcResetNext = false;
    private String selectedPlayer = "";

    private EditBox inputBox;
    private final List<HitRect> hits = new ArrayList<>();

    private record HitRect(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }
    }

    private record AppMeta(String id, String label, int color, boolean core) {}

    private static final Map<String, AppMeta> ALL_APPS = new LinkedHashMap<>();
    static {
        ALL_APPS.put("settings",    new AppMeta("settings",    "설정",     0xFF64748B, true));
        ALL_APPS.put("appstore",    new AppMeta("appstore",    "귤스토어", 0xFF0EA5E9, true));
        ALL_APPS.put("gyulstagram", new AppMeta("gyulstagram", "귤스타",   0xFFEC4899, false));
        ALL_APPS.put("map",         new AppMeta("map",         "지도",     0xFF22C55E, false));
        ALL_APPS.put("calc",        new AppMeta("calc",        "계산기",   0xFFF59E0B, false));
        ALL_APPS.put("memo",        new AppMeta("memo",        "메모",     0xFFEAB308, false));
        ALL_APPS.put("weather",     new AppMeta("weather",     "날씨",     0xFF38BDF8, false));
        ALL_APPS.put("music",       new AppMeta("music",       "음악",     0xFFF43F5E, false));
        ALL_APPS.put("bank",        new AppMeta("bank",        "은행",     0xFF10B981, false));
        ALL_APPS.put("loan",        new AppMeta("loan",        "대출",     0xFF8B5CF6, false));
        ALL_APPS.put("gyulpay",     new AppMeta("gyulpay",     "귤페이",   0xFFF97316, false));
    }

    public GyulPhoneScreen() {
        super(Component.literal("귤폰 18 프로"));
        this.openMillis = Util.getMillis();
        PhoneConfig cfg = PhoneConfig.get();
        if (cfg.pinEnabled && !GyulPhoneMod.sessionUnlocked) {
            this.page = Page.LOCK;
        } else {
            this.page = Page.HOME;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        rebuildInputBox();
    }

    private int phoneX() {
        return this.width - PHONE_W - MARGIN;
    }

    private int phoneY() {
        long elapsed = Util.getMillis() - openMillis;
        float t = Math.min(1.0f, elapsed / 180.0f);
        float ease = 1.0f - (1.0f - t) * (1.0f - t);
        int targetY = this.height - PHONE_H - MARGIN;
        int startY = this.height + 20;
        return (int) (startY + (targetY - startY) * ease);
    }

    private void switchPage(Page next) {
        this.page = next;
        this.pinBuffer = "";
        this.pinFeedback = "";
        rebuildInputBox();
    }

    private void rebuildInputBox() {
        if (this.inputBox != null) {
            this.removeWidget(this.inputBox);
            this.inputBox = null;
        }
        boolean needInput = (page == Page.GYULSTAGRAM || page == Page.SMS || page == Page.MEMO);
        if (needInput) {
            int px = phoneX();
            int py = this.height - PHONE_H - MARGIN;
            this.inputBox = new EditBox(this.font, px + 10, py + PHONE_H - 54, PHONE_W - 52, 18, Component.literal("입력"));
            this.inputBox.setMaxLength(120);
            this.addRenderableWidget(this.inputBox);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        // 배경을 어둡게 덮지 않음 -> 실제 마크 월드가 뒤로 그대로 보임!
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        hits.clear();
        PhoneConfig cfg = PhoneConfig.get();
        int px = phoneX();
        int py = phoneY();

        // 1) 티타늄 외곽 베젤 + 액정 배경
        int bezel = cfg.darkMode ? 0xFF1E2028 : 0xFFD4D7DE;
        int innerBg = cfg.darkMode ? 0xFF0E1016 : 0xFFF4F6FA;
        int textCol = cfg.darkMode ? 0xFFFFFFFF : 0xFF14161D;
        int subText = cfg.darkMode ? 0xFFA1A7B8 : 0xFF5A6173;

        g.fill(px - 3, py - 3, px + PHONE_W + 3, py + PHONE_H + 3, bezel);
        g.fill(px - 1, py - 1, px + PHONE_W + 1, py + PHONE_H + 1, 0xFF08090C);
        g.fill(px, py, px + PHONE_W, py + PHONE_H, innerBg);

        // 홈/잠금화면 감성 그라데이션 배경
        if (page == Page.LOCK || page == Page.HOME) {
            int topGrad = cfg.darkMode ? 0xFF5B21B6 : 0xFFFDBA74;
            int midGrad = cfg.darkMode ? 0xFF0F172A : 0xFF93C5FD;
            g.fillGradient(px, py, px + PHONE_W, py + 120, topGrad, midGrad);
            g.fillGradient(px, py + 120, px + PHONE_W, py + PHONE_H, midGrad, innerBg);
        }

        // 2) 상단 상태바 + 다이나믹 아일랜드
        String hm = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        g.text(this.font, hm, px + 10, py + 7, 0xFFFFFFFF, false);
        g.fill(px + PHONE_W / 2 - 22, py + 5, px + PHONE_W / 2 + 22, py + 15, 0xFF050608);
        g.text(this.font, "5G 100", px + PHONE_W - 42, py + 7, 0xFFFFFFFF, false);

        // 3) 페이지별 화면 렌더링
        switch (page) {
            case LOCK -> renderLock(g, px, py);
            case PIN_UNLOCK -> renderPin(g, px, py, false, textCol);
            case PIN_SET -> renderPin(g, px, py, true, textCol);
            case HOME -> renderHome(g, px, py, cfg);
            case APPSTORE -> renderAppStore(g, px, py, cfg, textCol, subText);
            case GYULSTAGRAM -> renderGyulstagram(g, px, py, textCol, subText);
            case MAP -> renderLiveMap(g, px, py, textCol);
            case CALL -> renderCall(g, px, py, textCol, subText);
            case SMS -> renderSms(g, px, py, textCol, subText);
            case CALC -> renderCalc(g, px, py, textCol);
            case MEMO -> renderMemo(g, px, py, textCol, subText);
            case WEATHER -> renderWeather(g, px, py, textCol, subText);
            case SETTINGS -> renderSettings(g, px, py, cfg, textCol, subText);
        }

        // 4) 하단 홈 바 (누르면 홈으로 복귀)
        int barX = px + PHONE_W / 2 - 26;
        int barY = py + PHONE_H - 9;
        g.fill(barX, barY, barX + 52, barY + 3, 0xCCFFFFFF);
        if (page != Page.LOCK && page != Page.PIN_UNLOCK) {
            hits.add(new HitRect(barX - 10, barY - 6, 72, 14, () -> switchPage(Page.HOME)));
        }

        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    private void renderLock(GuiGraphicsExtractor g, int px, int py) {
        LocalDate d = LocalDate.now();
        String dow = d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.KOREAN);
        String dateLine = dow + ", " + d.getDayOfMonth() + " " + d.getMonthValue() + "월";
        String timeLine = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));

        g.centeredText(this.font, "🔒", px + PHONE_W / 2, py + 28, 0xFFFFFFFF);
        g.centeredText(this.font, dateLine, px + PHONE_W / 2, py + 44, 0xFFE2E8F0);
        g.centeredText(this.font, "§l" + timeLine, px + PHONE_W / 2, py + 62, 0xFFFFFFFF);

        // 알림 배너 카드 (귤스타그램 / 문자)
        int ny = py + 100;
        if (GyulPhoneMod.NOTIFICATIONS.isEmpty()) {
            g.fill(px + 10, ny, px + PHONE_W - 10, ny + 34, 0xAA1E293B);
            g.text(this.font, "귤폰 18 프로", px + 18, ny + 6, 0xFFFDBA74, false);
            g.text(this.font, "터치하여 잠금 해제", px + 18, ny + 19, 0xFFE2E8F0, false);
        } else {
            for (int i = 0; i < Math.min(2, GyulPhoneMod.NOTIFICATIONS.size()); i++) {
                String n = GyulPhoneMod.NOTIFICATIONS.get(i);
                if (n.length() > 20) n = n.substring(0, 20) + "...";
                int cy = ny + i * 38;
                g.fill(px + 10, cy, px + PHONE_W - 10, cy + 34, 0xCC1E293B);
                g.text(this.font, "알림", px + 16, cy + 6, 0xFFF472B6, false);
                g.text(this.font, n, px + 16, cy + 19, 0xFFFFFFFF, false);
            }
        }

        // 하단 잠금 해제 버튼
        int ux = px + 24, uy = py + PHONE_H - 42, uw = PHONE_W - 48, uh = 22;
        g.fill(ux, uy, ux + uw, uy + uh, 0xCC2563EB);
        g.centeredText(this.font, "PIN 입력하여 열기", px + PHONE_W / 2, uy + 7, 0xFFFFFFFF);
        hits.add(new HitRect(px, py + 24, PHONE_W, PHONE_H - 36, () -> {
            if (PhoneConfig.get().pinEnabled) {
                switchPage(Page.PIN_UNLOCK);
            } else {
                GyulPhoneMod.sessionUnlocked = true;
                switchPage(Page.HOME);
            }
        }));
    }

    private void renderPin(GuiGraphicsExtractor g, int px, int py, boolean settingMode, int textCol) {
        g.centeredText(this.font, settingMode ? "새 4자리 PIN 설정" : "암호 입력", px + PHONE_W / 2, py + 32, textCol);
        StringBuilder dots = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            dots.append(i < pinBuffer.length() ? "● " : "○ ");
        }
        g.centeredText(this.font, dots.toString().trim(), px + PHONE_W / 2, py + 52, 0xFF38BDF8);
        if (!pinFeedback.isEmpty()) {
            g.centeredText(this.font, pinFeedback, px + PHONE_W / 2, py + 68, 0xFFF87171);
        }

        String[][] keys = {{"1","2","3"},{"4","5","6"},{"7","8","9"},{"←","0","취소"}};
        int startX = px + 20, startY = py + 92;
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 3; c++) {
                String k = keys[r][c];
                int bx = startX + c * 44;
                int by = startY + r * 42;
                g.fill(bx, by, bx + 36, by + 34, 0xFF262B38);
                g.centeredText(this.font, k, bx + 18, by + 13, 0xFFFFFFFF);
                final String key = k;
                hits.add(new HitRect(bx, by, 36, 34, () -> handlePinKey(key, settingMode)));
            }
        }
    }

    private void handlePinKey(String key, boolean settingMode) {
        if (key.equals("취소")) {
            switchPage(settingMode ? Page.SETTINGS : Page.LOCK);
            return;
        }
        if (key.equals("←")) {
            if (!pinBuffer.isEmpty()) pinBuffer = pinBuffer.substring(0, pinBuffer.length() - 1);
            return;
        }
        if (pinBuffer.length() < 4) {
            pinBuffer += key;
        }
        if (pinBuffer.length() == 4) {
            PhoneConfig cfg = PhoneConfig.get();
            if (settingMode) {
                cfg.pinCode = pinBuffer;
                cfg.pinEnabled = true;
                PhoneConfig.save();
                GyulPhoneMod.sessionUnlocked = true;
                switchPage(Page.HOME);
            } else {
                if (pinBuffer.equals(cfg.pinCode)) {
                    GyulPhoneMod.sessionUnlocked = true;
                    switchPage(Page.HOME);
                } else {
                    pinFeedback = "암호가 틀렸습니다!";
                    pinBuffer = "";
                }
            }
        }
    }

    private void renderHome(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg) {
        List<AppMeta> gridApps = new ArrayList<>();
        for (String id : cfg.installedApps) {
            if (ALL_APPS.containsKey(id)) gridApps.add(ALL_APPS.get(id));
        }

        int startX = px + 11, startY = py + 28;
        int colW = 37, rowH = 44;
        for (int i = 0; i < Math.min(16, gridApps.size()); i++) {
            AppMeta app = gridApps.get(i);
            int c = i % 4;
            int r = i / 4;
            int ax = startX + c * colW;
            int ay = startY + r * rowH;
            g.fill(ax + 3, ay, ax + 31, ay + 28, app.color());
            g.fill(ax + 5, ay + 2, ax + 29, ay + 8, 0x44FFFFFF);
            String shortGlyph = app.label().substring(0, Math.min(2, app.label().length()));
            g.centeredText(this.font, shortGlyph, ax + 17, ay + 11, 0xFFFFFFFF);
            g.centeredText(this.font, app.label(), ax + 17, ay + 31, 0xFFFFFFFF);
            hits.add(new HitRect(ax + 2, ay, 30, 38, () -> openApp(app.id())));
        }

        // 하단 반투명 Dock (전화 · 문자 · 귤스타 · 지도)
        int dockY = py + PHONE_H - 52;
        g.fill(px + 8, dockY, px + PHONE_W - 8, dockY + 36, 0x55FFFFFF);
        String[][] dock = {
                {"전화", "call", "0xFF22C55E"},
                {"문자", "sms", "0xFF3B82F6"},
                {"귤스타", "gyulstagram", "0xFFEC4899"},
                {"지도", "map", "0xFF10B981"}
        };
        for (int i = 0; i < 4; i++) {
            int dx = px + 14 + i * 36;
            int dy = dockY + 4;
            int col = (int) Long.parseLong(dock[i][2].substring(2), 16);
            g.fill(dx, dy, dx + 28, dy + 28, col);
            g.centeredText(this.font, dock[i][0].substring(0, 1), dx + 14, dy + 10, 0xFFFFFFFF);
            final String appId = dock[i][1];
            hits.add(new HitRect(dx, dy, 28, 28, () -> openApp(appId)));
        }
    }

    private void openApp(String id) {
        switch (id) {
            case "settings" -> switchPage(Page.SETTINGS);
            case "appstore" -> switchPage(Page.APPSTORE);
            case "gyulstagram" -> switchPage(Page.GYULSTAGRAM);
            case "map" -> switchPage(Page.MAP);
            case "call" -> switchPage(Page.CALL);
            case "sms" -> switchPage(Page.SMS);
            case "calc" -> switchPage(Page.CALC);
            case "memo" -> switchPage(Page.MEMO);
            case "weather" -> switchPage(Page.WEATHER);
            case "bank" -> { this.onClose(); GyulPhoneMod.sendServerCommand("은행"); }
            case "loan" -> { this.onClose(); GyulPhoneMod.sendServerCommand("대출"); }
            case "music" -> { this.onClose(); GyulPhoneMod.sendServerCommand("노래"); }
            case "gyulpay" -> { this.onClose(); GyulPhoneMod.sendServerCommand("폰"); }
        }
    }

    private void renderAppHeader(GuiGraphicsExtractor g, int px, int py, String title, int textCol) {
        g.fill(px, py + 20, px + PHONE_W, py + 38, 0x33000000);
        g.text(this.font, "<", px + 8, py + 25, 0xFF38BDF8, false);
        hits.add(new HitRect(px + 4, py + 20, 22, 18, () -> switchPage(Page.HOME)));
        g.centeredText(this.font, title, px + PHONE_W / 2, py + 25, textCol);
    }

    private void renderAppStore(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg, int textCol, int subText) {
        renderAppHeader(g, px, py, "귤스토어 (App Store)", textCol);
        int y = py + 44;
        for (AppMeta app : ALL_APPS.values()) {
            if (app.core()) continue;
            if (y > py + PHONE_H - 34) break;
            boolean installed = cfg.installedApps.contains(app.id());
            g.fill(px + 8, y, px + PHONE_W - 8, y + 22, 0x22FFFFFF);
            g.fill(px + 12, y + 4, px + 26, y + 18, app.color());
            g.text(this.font, app.label(), px + 32, y + 7, textCol, false);

            int bx = px + PHONE_W - 46;
            g.fill(bx, y + 3, bx + 34, y + 19, installed ? 0xFF475569 : 0xFF0EA5E9);
            g.centeredText(this.font, installed ? "삭제" : "받기", bx + 17, y + 7, 0xFFFFFFFF);
            final String appId = app.id();
            hits.add(new HitRect(bx, y + 3, 34, 16, () -> {
                if (cfg.installedApps.contains(appId)) cfg.installedApps.remove(appId);
                else cfg.installedApps.add(appId);
                PhoneConfig.save();
            }));
            y += 25;
        }
    }

    private void renderGyulstagram(GuiGraphicsExtractor g, int px, int py, int textCol, int subText) {
        renderAppHeader(g, px, py, "📷 귤스타그램", 0xFFF472B6);
        int y = py + 44;
        if (GyulPhoneMod.GYULSTAGRAM_FEED.isEmpty()) {
            g.centeredText(this.font, "새 게시물을 올려보세요!", px + PHONE_W / 2, y + 40, subText);
        } else {
            for (int i = 0; i < Math.min(6, GyulPhoneMod.GYULSTAGRAM_FEED.size()); i++) {
                String post = GyulPhoneMod.GYULSTAGRAM_FEED.get(i);
                if (post.length() > 21) post = post.substring(0, 21) + "..";
                g.fill(px + 8, y, px + PHONE_W - 8, y + 26, 0x22EC4899);
                g.text(this.font, post, px + 12, y + 9, textCol, false);
                y += 29;
            }
        }
        int bx = px + PHONE_W - 38, by = py + PHONE_H - 54;
        g.fill(bx, by, bx + 30, by + 18, 0xFFEC4899);
        g.centeredText(this.font, "게시", bx + 15, by + 5, 0xFFFFFFFF);
        hits.add(new HitRect(bx, by, 30, 18, () -> {
            if (inputBox != null && !inputBox.getValue().isBlank()) {
                GyulPhoneMod.sendServerCommand("귤스타 글 " + inputBox.getValue().trim());
                inputBox.setValue("");
            }
        }));
    }

    private void renderLiveMap(GuiGraphicsExtractor g, int px, int py, int textCol) {
        renderAppHeader(g, px, py, "🗺 귤빛 실시간 지도", 0xFF22C55E);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        Level lvl = mc.level;
        BlockPos center = mc.player.blockPosition();
        int mapX = px + 11, mapY = py + 46;
        int radius = 24;
        int cell = 3; // (49 * 3) = 147px -> 딱 폰 화면 안에 꽉 참!

        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                int wx = center.getX() + dx;
                int wz = center.getZ() + dz;
                int wy = lvl.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz) - 1;
                BlockPos bp = new BlockPos(wx, Math.max(lvl.getMinY(), wy), wz);
                MapColor mcCol = lvl.getBlockState(bp).getMapColor(lvl, bp);
                int rgb = (mcCol != null && mcCol.col != 0) ? (0xFF000000 | mcCol.col) : 0xFF1E293B;
                int drawX = mapX + (dx + radius) * cell;
                int drawY = mapY + (dz + radius) * cell;
                g.fill(drawX, drawY, drawX + cell, drawY + cell, rgb);
            }
        }
        // 중앙 내 위치 마커 (빨간 점)
        int mx = mapX + radius * cell;
        int my = mapY + radius * cell;
        g.fill(mx - 1, my - 1, mx + 4, my + 4, 0xFFFF2244);

        String coords = String.format("X:%d  Y:%d  Z:%d", center.getX(), center.getY(), center.getZ());
        g.centeredText(this.font, coords, px + PHONE_W / 2, mapY + 154, textCol);

        int bx = px + 24, by = mapY + 172;
        g.fill(bx, by, bx + PHONE_W - 48, by + 20, 0xFF16A34A);
        g.centeredText(this.font, "네비게이션 열기", px + PHONE_W / 2, by + 6, 0xFFFFFFFF);
        hits.add(new HitRect(bx, by, PHONE_W - 48, 20, () -> {
            this.onClose();
            GyulPhoneMod.sendServerCommand("네비");
        }));
    }

    private void renderCall(GuiGraphicsExtractor g, int px, int py, int textCol, int subText) {
        renderAppHeader(g, px, py, "📞 개인 전화", 0xFF22C55E);
        Minecraft mc = Minecraft.getInstance();
        int y = py + 44;
        if (mc.getConnection() != null) {
            for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                String name = info.getProfile().name();
                if (mc.player != null && name.equals(mc.player.getName().getString())) continue;
                if (y > py + PHONE_H - 76) break;
                g.fill(px + 8, y, px + PHONE_W - 8, y + 22, 0x2222C55E);
                g.text(this.font, name, px + 14, y + 7, textCol, false);
                g.text(this.font, "통화", px + PHONE_W - 34, y + 7, 0xFF4ADE80, false);
                hits.add(new HitRect(px + 8, y, PHONE_W - 16, 22, () -> GyulPhoneMod.sendServerCommand("전화 " + name)));
                y += 25;
            }
        }
        int by = py + PHONE_H - 46;
        g.fill(px + 10, by, px + 56, by + 20, 0xFF16A34A);
        g.centeredText(this.font, "수락", px + 33, by + 6, 0xFFFFFFFF);
        hits.add(new HitRect(px + 10, by, 46, 20, () -> GyulPhoneMod.sendServerCommand("전화 수락")));

        g.fill(px + 60, by, px + 106, by + 20, 0xFFEA580C);
        g.centeredText(this.font, "거절", px + 83, by + 6, 0xFFFFFFFF);
        hits.add(new HitRect(px + 60, by, 46, 20, () -> GyulPhoneMod.sendServerCommand("전화 거절")));

        g.fill(px + 110, by, px + 156, by + 20, 0xFFDC2626);
        g.centeredText(this.font, "끊기", px + 133, by + 6, 0xFFFFFFFF);
        hits.add(new HitRect(px + 110, by, 46, 20, () -> GyulPhoneMod.sendServerCommand("전화 끊기")));
    }

    private void renderSms(GuiGraphicsExtractor g, int px, int py, int textCol, int subText) {
        renderAppHeader(g, px, py, "💬 문자 (" + (selectedPlayer.isEmpty() ? "대상 선택" : selectedPlayer) + ")", 0xFF38BDF8);
        Minecraft mc = Minecraft.getInstance();
        int y = py + 42;
        if (selectedPlayer.isEmpty() && mc.getConnection() != null) {
            for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                String name = info.getProfile().name();
                if (mc.player != null && name.equals(mc.player.getName().getString())) continue;
                if (y > py + PHONE_H - 70) break;
                g.fill(px + 8, y, px + PHONE_W - 8, y + 20, 0x2238BDF8);
                g.text(this.font, name, px + 14, y + 6, textCol, false);
                hits.add(new HitRect(px + 8, y, PHONE_W - 16, 20, () -> selectedPlayer = name));
                y += 23;
            }
        } else {
            for (int i = 0; i < Math.min(6, GyulPhoneMod.SMS_LOG.size()); i++) {
                String s = GyulPhoneMod.SMS_LOG.get(i);
                if (s.length() > 21) s = s.substring(0, 21) + "..";
                g.fill(px + 8, y, px + PHONE_W - 8, y + 22, 0x22FFFFFF);
                g.text(this.font, s, px + 12, y + 7, textCol, false);
                y += 25;
            }
        }
        int bx = px + PHONE_W - 38, by = py + PHONE_H - 54;
        g.fill(bx, by, bx + 30, by + 18, 0xFF0EA5E9);
        g.centeredText(this.font, "전송", bx + 15, by + 5, 0xFFFFFFFF);
        hits.add(new HitRect(bx, by, 30, 18, () -> {
            if (!selectedPlayer.isEmpty() && inputBox != null && !inputBox.getValue().isBlank()) {
                GyulPhoneMod.sendServerCommand("문자 " + selectedPlayer + " " + inputBox.getValue().trim());
                inputBox.setValue("");
            }
        }));
    }

    private void renderCalc(GuiGraphicsExtractor g, int px, int py, int textCol) {
        renderAppHeader(g, px, py, "🧮 계산기", 0xFFF59E0B);
        g.fill(px + 10, py + 46, px + PHONE_W - 10, py + 76, 0x33000000);
        g.text(this.font, calcDisplay, px + 16, py + 58, 0xFFFFFFFF, false);
        String[][] keys = {{"7","8","9","/"},{"4","5","6","*"},{"1","2","3","-"},{"C","0","=","+"}};
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 4; c++) {
                String k = keys[r][c];
                int bx = px + 12 + c * 36;
                int by = py + 88 + r * 38;
                int col = (c == 3 || k.equals("=")) ? 0xFFF59E0B : 0xFF334155;
                g.fill(bx, by, bx + 32, by + 32, col);
                g.centeredText(this.font, k, bx + 16, by + 12, 0xFFFFFFFF);
                hits.add(new HitRect(bx, by, 32, 32, () -> pressCalc(k)));
            }
        }
    }

    private void pressCalc(String k) {
        if (k.equals("C")) { calcDisplay = "0"; calcAcc = 0; calcOp = ""; return; }
        if ("+-*/".contains(k)) {
            calcAcc = Double.parseDouble(calcDisplay);
            calcOp = k;
            calcResetNext = true;
            return;
        }
        if (k.equals("=")) {
            double cur = Double.parseDouble(calcDisplay);
            double res = switch (calcOp) {
                case "+" -> calcAcc + cur;
                case "-" -> calcAcc - cur;
                case "*" -> calcAcc * cur;
                case "/" -> cur == 0 ? 0 : calcAcc / cur;
                default -> cur;
            };
            calcDisplay = (res == (long) res) ? String.valueOf((long) res) : String.format("%.2f", res);
            calcOp = "";
            calcResetNext = true;
            return;
        }
        if (calcResetNext || calcDisplay.equals("0")) {
            calcDisplay = k;
            calcResetNext = false;
        } else if (calcDisplay.length() < 12) {
            calcDisplay += k;
        }
    }

    private void renderMemo(GuiGraphicsExtractor g, int px, int py, int textCol, int subText) {
        renderAppHeader(g, px, py, "📝 메모", 0xFFEAB308);
        PhoneConfig cfg = PhoneConfig.get();
        int y = py + 44;
        for (int i = 0; i < Math.min(7, cfg.memos.size()); i++) {
            String m = cfg.memos.get(i);
            if (m.length() > 19) m = m.substring(0, 19) + "..";
            g.fill(px + 8, y, px + PHONE_W - 8, y + 22, 0x22EAB308);
            g.text(this.font, m, px + 12, y + 7, textCol, false);
            final int idx = i;
            g.text(this.font, "X", px + PHONE_W - 18, y + 7, 0xFFF87171, false);
            hits.add(new HitRect(px + PHONE_W - 22, y + 2, 14, 18, () -> {
                cfg.memos.remove(idx);
                PhoneConfig.save();
            }));
            y += 25;
        }
        int bx = px + PHONE_W - 38, by = py + PHONE_H - 54;
        g.fill(bx, by, bx + 30, by + 18, 0xFFEAB308);
        g.centeredText(this.font, "저장", bx + 15, by + 5, 0xFF000000);
        hits.add(new HitRect(bx, by, 30, 18, () -> {
            if (inputBox != null && !inputBox.getValue().isBlank()) {
                cfg.memos.add(0, inputBox.getValue().trim());
                PhoneConfig.save();
                inputBox.setValue("");
            }
        }));
    }

    private void renderWeather(GuiGraphicsExtractor g, int px, int py, int textCol, int subText) {
        renderAppHeader(g, px, py, "🌤 귤빛 날씨", 0xFF38BDF8);
        Minecraft mc = Minecraft.getInstance();
        String wTxt = "맑음 ☀";
        long dayTime = 0;
        if (mc.level != null) {
            if (mc.level.isThundering()) wTxt = "뇌우 ⛈";
            else if (mc.level.isRaining()) wTxt = "비 🌧";
            dayTime = mc.level.getGameTime() % 24000;
        }
        int hour = (int) ((dayTime / 1000 + 6) % 24);
        int min = (int) ((dayTime % 1000) * 60 / 1000);
        g.centeredText(this.font, wTxt, px + PHONE_W / 2, py + 78, textCol);
        g.centeredText(this.font, String.format("월드 시각 %02d:%02d", hour, min), px + PHONE_W / 2, py + 100, subText);
    }

    private void renderSettings(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg, int textCol, int subText) {
        renderAppHeader(g, px, py, "⚙ 설정", textCol);
        int y = py + 48;

        drawSettingRow(g, px, y, "테마 모드", cfg.darkMode ? "다크" : "라이트", 0xFF6366F1, textCol, () -> {
            cfg.darkMode = !cfg.darkMode;
            PhoneConfig.save();
        });
        y += 32;
        drawSettingRow(g, px, y, "잠금화면 PIN", cfg.pinEnabled ? "ON" : "OFF", cfg.pinEnabled ? 0xFF16A34A : 0xFF475569, textCol, () -> {
            cfg.pinEnabled = !cfg.pinEnabled;
            PhoneConfig.save();
        });
        y += 32;
        drawSettingRow(g, px, y, "4자리 PIN 변경", "설정", 0xFF0EA5E9, textCol, () -> switchPage(Page.PIN_SET));
        y += 32;
        drawSettingRow(g, px, y, "지금 화면 잠그기", "잠금", 0xFFDC2626, textCol, () -> {
            GyulPhoneMod.sessionUnlocked = false;
            switchPage(Page.LOCK);
        });
    }

    private void drawSettingRow(GuiGraphicsExtractor g, int px, int y, String label, String btn, int col, int textCol, Runnable act) {
        g.fill(px + 8, y, px + PHONE_W - 8, y + 26, 0x22FFFFFF);
        g.text(this.font, label, px + 14, y + 9, textCol, false);
        int bx = px + PHONE_W - 48;
        g.fill(bx, y + 4, bx + 36, y + 22, col);
        g.centeredText(this.font, btn, bx + 18, y + 9, 0xFFFFFFFF);
        hits.add(new HitRect(bx, y + 4, 36, 18, act));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        double mx = event.x();
        double my = event.y();
        for (int i = hits.size() - 1; i >= 0; i--) {
            HitRect r = hits.get(i);
            if (r.contains(mx, my)) {
                r.action().run();
                return true;
            }
        }
        return false;
    }
}
