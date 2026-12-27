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
    private static final int PHONE_W = 176;
    private static final int PHONE_H = 326;
    private static final int MARGIN = 12;

    private enum Page {
        LOCK, PIN_UNLOCK, PIN_SET, HOME, APPSTORE, GYULSTAGRAM, MAP,
        CALL, CONTACTS, SMS, CALC, MEMO, WEATHER, SETTINGS, RINGTONES
    }

    private Page page;
    private long openMillis;
    private String pinBuffer = "";
    private String pinFeedback = "";
    private String statusToast = "";
    private long statusToastUntil = 0;

    private String calcDisplay = "0";
    private double calcAcc = 0;
    private String calcOp = "";
    private boolean calcResetNext = false;

    private int callTab = 0; // 0: 연락처, 1: 접속중, 2: 직접걸기
    private String selectedPlayer = "";

    private EditBox inputBox;
    private final List<HitRect> hits = new ArrayList<>();

    private record HitRect(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }
    }

    private record AppMeta(String id, String label, int topCol, int botCol, boolean core) {}

    private static final Map<String, AppMeta> ALL_APPS = new LinkedHashMap<>();
    static {
        ALL_APPS.put("settings",    new AppMeta("settings",    "설정",     0xFF64748B, 0xFF334155, true));
        ALL_APPS.put("appstore",    new AppMeta("appstore",    "귤스토어", 0xFF38BDF8, 0xFF1D4ED8, true));
        ALL_APPS.put("gyulstagram", new AppMeta("gyulstagram", "귤스타",   0xFFEC4899, 0xFFF97316, false));
        ALL_APPS.put("map",         new AppMeta("map",         "지도",     0xFF34D399, 0xFF0284C7, false));
        ALL_APPS.put("calc",        new AppMeta("calc",        "계산기",   0xFF334155, 0xFF0F172A, false));
        ALL_APPS.put("memo",        new AppMeta("memo",        "메모",     0xFFFDE047, 0xFFEAB308, false));
        ALL_APPS.put("weather",     new AppMeta("weather",     "날씨",     0xFF38BDF8, 0xFF2563EB, false));
        ALL_APPS.put("music",       new AppMeta("music",       "음악",     0xFFFB7185, 0xFFBE123C, false));
        ALL_APPS.put("bank",        new AppMeta("bank",        "은행",     0xFF34D399, 0xFF047857, false));
        ALL_APPS.put("loan",        new AppMeta("loan",        "대출",     0xFFA78BFA, 0xFF6D28D9, false));
        ALL_APPS.put("gyulpay",     new AppMeta("gyulpay",     "귤페이",   0xFFFB923C, 0xFFEA580C, false));
    }

    public GyulPhoneScreen() {
        super(Component.literal("귤폰 18 프로"));
        this.openMillis = Util.getMillis();
        // 폰을 켤 때마다 무조건 잠금화면부터 시작!
        this.page = Page.LOCK;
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
        int startY = this.height + 24;
        return (int) (startY + (targetY - startY) * ease);
    }

    private void showToast(String msg) {
        this.statusToast = msg;
        this.statusToastUntil = Util.getMillis() + 2200L;
    }

    private void switchPage(Page next) {
        this.page = next;
        this.pinBuffer = "";
        this.pinFeedback = "";
        GyulPhoneMod.playTap();
        rebuildInputBox();
    }

    private void rebuildInputBox() {
        if (this.inputBox != null) {
            this.removeWidget(this.inputBox);
            this.inputBox = null;
        }
        boolean needInput = (page == Page.GYULSTAGRAM || page == Page.SMS || page == Page.MEMO
                || page == Page.CONTACTS || (page == Page.CALL && callTab == 2));
        if (needInput) {
            int px = phoneX();
            int py = this.height - PHONE_H - MARGIN;
            int iy = (page == Page.CALL) ? py + 94 : py + PHONE_H - 52;
            int iw = (page == Page.CALL) ? PHONE_W - 24 : PHONE_W - 60;
            this.inputBox = new EditBox(this.font, px + 12, iy, iw, 18, Component.literal("입력"));
            this.inputBox.setMaxLength(100);
            this.addRenderableWidget(this.inputBox);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        // 배경을 어둡게 덮지 않음 -> 마크 월드가 그대로 보임!
    }

    // ==================== 둥근 도형 & 그라데이션 렌더링 헬퍼 ====================

    private static int lerpColor(int c1, int c2, float t) {
        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >>> 16) & 0xFF, g1 = (c1 >>> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF, r2 = (c2 >>> 16) & 0xFF, g2 = (c2 >>> 8) & 0xFF, b2 = c2 & 0xFF;
        int a = (int) (a1 + (a2 - a1) * t);
        int r = (int) (r1 + (r2 - r1) * t);
        int g = (int) (g1 + (g2 - g1) * t);
        int b = (int) (b1 + (b2 - b1) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private void fillRoundedRect(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
        if (w <= 0 || h <= 0) return;
        int rad = Math.min(r, Math.min(w / 2, h / 2));
        if (rad <= 0) {
            g.fill(x, y, x + w, y + h, color);
            return;
        }
        // 중앙 본체
        g.fill(x, y + rad, x + w, y + h - rad, color);
        // 상단/하단 둥근 스캔라인
        for (int i = 0; i < rad; i++) {
            double dy = rad - i - 0.5;
            int inset = (int) Math.round(rad - Math.sqrt(Math.max(0.0, rad * rad - dy * dy)));
            g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - 1 - i, x + w - inset, y + h - i, color);
        }
    }

    private void fillRoundedGradient(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int topCol, int botCol) {
        if (w <= 0 || h <= 0) return;
        int rad = Math.min(r, Math.min(w / 2, h / 2));
        for (int row = 0; row < h; row++) {
            int inset = 0;
            if (row < rad) {
                double dy = rad - row - 0.5;
                inset = (int) Math.round(rad - Math.sqrt(Math.max(0.0, rad * rad - dy * dy)));
            } else if (row >= h - rad) {
                double dy = row - (h - rad) + 0.5;
                inset = (int) Math.round(rad - Math.sqrt(Math.max(0.0, rad * rad - dy * dy)));
            }
            float t = (h <= 1) ? 0f : (float) row / (float) (h - 1);
            g.fill(x + inset, y + row, x + w - inset, y + row + 1, lerpColor(topCol, botCol, t));
        }
    }

    private void fillCircle(GuiGraphicsExtractor g, int cx, int cy, int r, int color) {
        if (r <= 0) return;
        for (int dy = -r; dy <= r; dy++) {
            int dx = (int) Math.round(Math.sqrt(Math.max(0.0, r * r - dy * dy)));
            g.fill(cx - dx, cy + dy, cx + dx + 1, cy + dy + 1, color);
        }
    }

    private void drawToggleSwitch(GuiGraphicsExtractor g, int x, int y, boolean on) {
        fillRoundedRect(g, x, y, 28, 14, 7, on ? 0xFF22C55E : 0xFF475569);
        int knobX = on ? x + 21 : x + 7;
        fillCircle(g, knobX, y + 7, 5, 0xFFFFFFFF);
    }

    // ==================== 커스텀 벡터 스쿼클 앱 아이콘 ====================

    private void drawAppIcon(GuiGraphicsExtractor g, String id, int x, int y, int sz, int topCol, int botCol) {
        // 1) 둥근 스쿼클 배경 그라데이션 + 상단 광택
        fillRoundedGradient(g, x, y, sz, sz, 7, topCol, botCol);
        fillRoundedRect(g, x + 3, y + 1, sz - 6, 2, 1, 0x44FFFFFF);

        int cx = x + sz / 2;
        int cy = y + sz / 2;

        switch (id) {
            case "call" -> {
                // 흰색 수화기 모양
                fillRoundedRect(g, x + 7, y + 7, 5, 6, 2, 0xFFFFFFFF);
                fillRoundedRect(g, x + 15, y + 16, 6, 5, 2, 0xFFFFFFFF);
                fillRoundedRect(g, x + 9, y + 10, 4, 9, 2, 0xFFFFFFFF);
                fillRoundedRect(g, x + 11, y + 15, 7, 4, 2, 0xFFFFFFFF);
            }
            case "sms" -> {
                // 흰색 말풍선 + 점 3개
                fillRoundedRect(g, x + 5, y + 7, sz - 10, 12, 5, 0xFFFFFFFF);
                g.fill(x + 8, y + 18, x + 12, y + 21, 0xFFFFFFFF);
                g.fill(x + 7, y + 20, x + 10, y + 22, 0xFFFFFFFF);
                g.fill(cx - 5, cy - 1, cx - 3, cy + 1, topCol);
                g.fill(cx - 1, cy - 1, cx + 1, cy + 1, topCol);
                g.fill(cx + 3, cy - 1, cx + 5, cy + 1, topCol);
            }
            case "contacts" -> {
                // 주소록 사람 실루엣 + 옆 컬러 탭
                g.fill(x + sz - 4, y + 5, x + sz - 2, y + 10, 0xFFFB923C);
                g.fill(x + sz - 4, y + 11, x + sz - 2, y + 16, 0xFF34D399);
                g.fill(x + sz - 4, y + 17, x + sz - 2, y + 22, 0xFF38BDF8);
                fillCircle(g, cx - 1, y + 10, 3, 0xFFFFFFFF);
                fillRoundedRect(g, cx - 7, y + 15, 12, 7, 3, 0xFFFFFFFF);
            }
            case "gyulstagram" -> {
                // 카메라 프레임 + 원형 렌즈 + 플래시 점
                fillRoundedRect(g, x + 5, y + 5, sz - 10, sz - 10, 5, 0xFFFFFFFF);
                fillRoundedGradient(g, x + 7, y + 7, sz - 14, sz - 14, 3, topCol, botCol);
                fillCircle(g, cx, cy, 4, 0xFFFFFFFF);
                fillCircle(g, cx, cy, 2, topCol);
                g.fill(x + sz - 10, y + 8, x + sz - 8, y + 10, 0xFFFFFFFF);
            }
            case "map" -> {
                // 도로 + 빨간 위치 핀
                g.fill(x + 4, y + 18, x + sz - 4, y + 21, 0x99FFFFFF);
                g.fill(x + 12, y + 5, x + 15, y + sz - 5, 0x77FFFFFF);
                fillCircle(g, cx, y + 11, 5, 0xFFEF4444);
                g.fill(cx - 2, y + 15, cx + 3, y + 18, 0xFFEF4444);
                g.fill(cx - 1, y + 18, cx + 2, y + 20, 0xFFEF4444);
                fillCircle(g, cx, y + 11, 2, 0xFFFFFFFF);
            }
            case "appstore" -> {
                // 쇼핑백 / 스토어 아이콘
                fillRoundedRect(g, x + 7, y + 10, sz - 14, 12, 3, 0xFFFFFFFF);
                g.fill(x + 10, y + 6, x + sz - 10, y + 8, 0xFFFFFFFF);
                g.fill(x + 10, y + 7, x + 12, y + 11, 0xFFFFFFFF);
                g.fill(x + sz - 12, y + 7, x + sz - 10, y + 11, 0xFFFFFFFF);
                fillCircle(g, cx, y + 16, 2, topCol);
            }
            case "bank" -> {
                // 은행 지붕 + 기둥 3개 + 받침
                g.fill(x + 6, y + 10, x + sz - 6, y + 12, 0xFFFFFFFF);
                g.fill(x + 9, y + 8, x + sz - 9, y + 10, 0xFFFFFFFF);
                g.fill(x + 12, y + 6, x + sz - 12, y + 8, 0xFFFFFFFF);
                g.fill(x + 8, y + 13, x + 10, y + 20, 0xFFFFFFFF);
                g.fill(cx - 1, y + 13, cx + 1, y + 20, 0xFFFFFFFF);
                g.fill(x + sz - 10, y + 13, x + sz - 8, y + 20, 0xFFFFFFFF);
                g.fill(x + 6, y + 20, x + sz - 6, y + 22, 0xFFFFFFFF);
            }
            case "loan" -> {
                // 신용카드 + 마그네틱 바 + 금색 칩
                fillRoundedRect(g, x + 5, y + 8, sz - 10, 13, 3, 0xFFFFFFFF);
                g.fill(x + 5, y + 11, x + sz - 5, y + 14, 0xFF4C1D95);
                fillRoundedRect(g, x + 8, y + 16, 5, 3, 1, 0xFFFACC15);
            }
            case "gyulpay" -> {
                // 귤 코인 + 초록 잎사귀
                fillCircle(g, cx, cy + 2, 7, 0xFFFFEDD5);
                fillCircle(g, cx, cy + 2, 5, 0xFFF97316);
                fillRoundedRect(g, cx - 1, y + 4, 4, 3, 1, 0xFF22C55E);
                g.fill(cx - 2, cy + 1, cx + 3, cy + 3, 0xFFFFFFFF);
            }
            case "music" -> {
                // 8분음표 2개 연결
                g.fill(x + 11, y + 7, x + 20, y + 9, 0xFFFFFFFF);
                g.fill(x + 11, y + 8, x + 13, y + 18, 0xFFFFFFFF);
                g.fill(x + 18, y + 8, x + 20, y + 16, 0xFFFFFFFF);
                fillCircle(g, x + 10, y + 19, 3, 0xFFFFFFFF);
                fillCircle(g, x + 17, y + 17, 3, 0xFFFFFFFF);
            }
            case "memo" -> {
                // 노란 헤더 + 흰 줄노트
                fillRoundedRect(g, x + 5, y + 10, sz - 10, sz - 14, 3, 0xFFFFFFFF);
                g.fill(x + 8, y + 14, x + sz - 8, y + 15, 0xFFCBD5E1);
                g.fill(x + 8, y + 18, x + sz - 10, y + 19, 0xFFCBD5E1);
                g.fill(x + 8, y + 21, x + sz - 12, y + 22, 0xFFCBD5E1);
            }
            case "calc" -> {
                // 미니 계산기 디스플레이 + 오렌지 버튼
                fillRoundedRect(g, x + 6, y + 6, sz - 12, 5, 2, 0xFF94A3B8);
                fillCircle(g, x + 9, y + 15, 2, 0xFF64748B);
                fillCircle(g, x + 14, y + 15, 2, 0xFF64748B);
                fillCircle(g, x + 19, y + 15, 2, 0xFFF97316);
                fillCircle(g, x + 9, y + 21, 2, 0xFF64748B);
                fillCircle(g, x + 14, y + 21, 2, 0xFF64748B);
                fillCircle(g, x + 19, y + 21, 2, 0xFFF97316);
            }
            case "weather" -> {
                // 해 + 뭉게구름
                fillCircle(g, x + 18, y + 11, 4, 0xFFFACC15);
                fillCircle(g, x + 11, y + 17, 4, 0xFFFFFFFF);
                fillCircle(g, x + 16, y + 16, 5, 0xFFFFFFFF);
                fillRoundedRect(g, x + 8, y + 17, 12, 5, 2, 0xFFFFFFFF);
            }
            case "settings" -> {
                // 톱니바퀴
                fillCircle(g, cx, cy, 7, 0xFFE2E8F0);
                g.fill(cx - 2, y + 5, cx + 2, y + sz - 5, 0xFFE2E8F0);
                g.fill(x + 5, cy - 2, x + sz - 5, cy + 2, 0xFFE2E8F0);
                fillCircle(g, cx, cy, 3, botCol);
            }
        }
    }

    // ==================== 메인 프레임 렌더링 ====================

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        hits.clear();
        PhoneConfig cfg = PhoneConfig.get();
        int px = phoneX();
        int py = phoneY();

        // 0) 부드러운 그림자 + 측면 티타늄 하드웨어 버튼
        fillRoundedRect(g, px - 2, py - 1, PHONE_W + 8, PHONE_H + 9, 24, 0x55000000);
        // 왼쪽 음소거/볼륨 버튼
        fillRoundedRect(g, px - 6, py + 52, 3, 14, 1, 0xFF94A3B8);
        fillRoundedRect(g, px - 6, py + 74, 3, 24, 1, 0xFF94A3B8);
        fillRoundedRect(g, px - 6, py + 104, 3, 24, 1, 0xFF94A3B8);
        // 오른쪽 전원 버튼
        fillRoundedRect(g, px + PHONE_W + 3, py + 84, 3, 34, 1, 0xFF94A3B8);

        // 1) 둥글둥글한 티타늄 외곽 베젤 + OLED 이너 베젤 + 액정
        int outerRim = cfg.darkMode ? 0xFF4B5563 : 0xFFE2E8F0;
        int bezel = cfg.darkMode ? 0xFF1F2430 : 0xFFCBD5E1;
        int innerBg = cfg.darkMode ? 0xFF0B0E17 : 0xFFF1F5F9;
        int textCol = cfg.darkMode ? 0xFFFFFFFF : 0xFF0F172A;
        int subText = cfg.darkMode ? 0xFF94A3B8 : 0xFF475569;

        fillRoundedRect(g, px - 4, py - 4, PHONE_W + 8, PHONE_H + 8, 23, outerRim);
        fillRoundedRect(g, px - 3, py - 3, PHONE_W + 6, PHONE_H + 6, 22, bezel);
        fillRoundedRect(g, px - 1, py - 1, PHONE_W + 2, PHONE_H + 2, 19, 0xFF05070B);

        // 2) 화면 배경 (잠금/홈은 둥근 그라데이션 월페이퍼 + 보케 원형 장식)
        if (page == Page.LOCK || page == Page.HOME || page == Page.PIN_UNLOCK || page == Page.PIN_SET) {
            int topGrad = cfg.darkMode ? 0xFF4C1D95 : 0xFFFB923C;
            int botGrad = cfg.darkMode ? 0xFF0F172A : 0xFF60A5FA;
            fillRoundedGradient(g, px, py, PHONE_W, PHONE_H, 18, topGrad, botGrad);
            // 감성 보케 원
            fillCircle(g, px + 36, py + 88, 28, cfg.darkMode ? 0x22EC4899 : 0x33FEF08A);
            fillCircle(g, px + PHONE_W - 30, py + 180, 34, cfg.darkMode ? 0x2238BDF8 : 0x28FFFFFF);
        } else {
            fillRoundedRect(g, px, py, PHONE_W, PHONE_H, 18, innerBg);
        }

        // 3) 상단 상태바 + 알약형 다이나믹 아일랜드 + 시그널/배터리 아이콘
        String hm = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        int statusTextCol = (page == Page.LOCK || page == Page.HOME || page == Page.PIN_UNLOCK || page == Page.PIN_SET || cfg.darkMode)
                ? 0xFFFFFFFF : 0xFF0F172A;
        g.text(this.font, hm, px + 14, py + 8, statusTextCol, false);

        // 다이나믹 아일랜드 (둥근 알약형 + 카메라 렌즈 점)
        int diX = px + PHONE_W / 2 - 24;
        fillRoundedRect(g, diX, py + 6, 48, 12, 6, 0xFF05070B);
        fillCircle(g, diX + 37, py + 12, 2, 0xFF1E3A8A);

        // 신호 바 4칸 + 배터리 아이콘
        int sx = px + PHONE_W - 44;
        for (int b = 0; b < 4; b++) {
            int bh = 3 + b * 2;
            g.fill(sx + b * 3, py + 15 - bh, sx + b * 3 + 2, py + 15, statusTextCol);
        }
        int bx = px + PHONE_W - 28;
        fillRoundedRect(g, bx, py + 8, 16, 8, 2, statusTextCol);
        fillRoundedRect(g, bx + 1, py + 9, 12, 6, 1, 0xFF22C55E);
        g.fill(bx + 16, py + 10, bx + 18, py + 14, statusTextCol);

        // 4) 페이지별 렌더링
        switch (page) {
            case LOCK -> renderLock(g, px, py, cfg);
            case PIN_UNLOCK -> renderPin(g, px, py, false);
            case PIN_SET -> renderPin(g, px, py, true);
            case HOME -> renderHome(g, px, py, cfg);
            case APPSTORE -> renderAppStore(g, px, py, cfg, textCol, subText);
            case GYULSTAGRAM -> renderGyulstagram(g, px, py, cfg, textCol, subText);
            case MAP -> renderLiveMap(g, px, py, textCol);
            case CALL -> renderCall(g, px, py, cfg, textCol, subText);
            case CONTACTS -> renderContacts(g, px, py, cfg, textCol, subText);
            case SMS -> renderSms(g, px, py, cfg, textCol, subText);
            case CALC -> renderCalc(g, px, py, cfg, textCol);
            case MEMO -> renderMemo(g, px, py, cfg, textCol, subText);
            case WEATHER -> renderWeather(g, px, py, cfg, textCol, subText);
            case SETTINGS -> renderSettings(g, px, py, cfg, textCol, subText);
            case RINGTONES -> renderRingtones(g, px, py, cfg, textCol, subText);
        }

        // 5) 토스트 알림 배너 (다이나믹 아일랜드 아래)
        if (Util.getMillis() < statusToastUntil && !statusToast.isEmpty()) {
            fillRoundedRect(g, px + 18, py + 24, PHONE_W - 36, 18, 9, 0xEE0F172A);
            g.centeredText(this.font, statusToast, px + PHONE_W / 2, py + 29, 0xFFFDBA74);
        }

        // 6) 하단 둥근 홈 바 (터치 시 홈 복귀)
        int barX = px + PHONE_W / 2 - 28;
        int barY = py + PHONE_H - 9;
        fillRoundedRect(g, barX, barY, 56, 4, 2, 0xCCFFFFFF);
        if (page != Page.LOCK && page != Page.PIN_UNLOCK) {
            hits.add(new HitRect(barX - 12, barY - 6, 80, 14, () -> switchPage(Page.HOME)));
        }

        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    // ==================== 잠금화면 ====================

    private void renderLock(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg) {
        LocalDate d = LocalDate.now();
        String dow = d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.KOREAN);
        String dateLine = d.getMonthValue() + "월 " + d.getDayOfMonth() + "일 " + dow;
        String timeLine = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));

        // 미니 자물쇠 아이콘
        int lx = px + PHONE_W / 2;
        fillRoundedRect(g, lx - 4, py + 34, 8, 7, 2, 0xDDFFFFFF);
        g.fill(lx - 2, py + 30, lx + 2, py + 31, 0xDDFFFFFF);
        g.fill(lx - 3, py + 31, lx - 2, py + 34, 0xDDFFFFFF);
        g.fill(lx + 2, py + 31, lx + 3, py + 34, 0xDDFFFFFF);

        // 날짜 + 시계 유리 카드
        g.centeredText(this.font, dateLine, lx, py + 48, 0xFFE2E8F0);
        fillRoundedRect(g, px + 36, py + 62, PHONE_W - 72, 26, 13, 0x33FFFFFF);
        g.centeredText(this.font, "§l" + timeLine, lx, py + 71, 0xFFFFFFFF);

        // 알림 배너 카드 (둥근 글래스 카드)
        int ny = py + 104;
        if (GyulPhoneMod.NOTIFICATIONS.isEmpty()) {
            fillRoundedRect(g, px + 12, ny, PHONE_W - 24, 42, 12, 0x550F172A);
            fillCircle(g, px + 26, ny + 21, 7, 0xFFF97316);
            g.text(this.font, "귤폰 18 프로", px + 38, ny + 10, 0xFFFDBA74, false);
            String sub = cfg.pinEnabled ? "PIN 잠금이 활성화됨" : "새 알림이 없습니다";
            g.text(this.font, sub, px + 38, ny + 23, 0xFFE2E8F0, false);
        } else {
            for (int i = 0; i < Math.min(3, GyulPhoneMod.NOTIFICATIONS.size()); i++) {
                String n = GyulPhoneMod.NOTIFICATIONS.get(i);
                if (n.length() > 19) n = n.substring(0, 19) + "..";
                int cy = ny + i * 42;
                fillRoundedRect(g, px + 12, cy, PHONE_W - 24, 36, 11, 0x770F172A);
                int dotCol = n.startsWith("전화") ? 0xFF22C55E : (n.startsWith("문자") ? 0xFF38BDF8 : 0xFFEC4899);
                fillCircle(g, px + 23, cy + 18, 4, dotCol);
                g.text(this.font, "새 알림", px + 33, cy + 7, dotCol, false);
                g.text(this.font, n, px + 33, cy + 20, 0xFFFFFFFF, false);
            }
        }

        // 하단 둥근 잠금 해제 필 버튼
        int ux = px + 24, uy = py + PHONE_H - 46, uw = PHONE_W - 48, uh = 24;
        fillRoundedRect(g, ux, uy, uw, uh, 12, 0x55FFFFFF);
        g.centeredText(this.font, cfg.pinEnabled ? "PIN 입력하여 잠금 해제" : "터치하여 잠금 해제", px + PHONE_W / 2, uy + 8, 0xFFFFFFFF);
        hits.add(new HitRect(ux, uy, uw, uh, () -> {
            if (cfg.pinEnabled) {
                switchPage(Page.PIN_UNLOCK);
            } else {
                GyulPhoneMod.sessionUnlocked = true;
                switchPage(Page.HOME);
            }
        }));
    }

    // ==================== 4자리 PIN 키패드 (둥근 원형 버튼!) ====================

    private void renderPin(GuiGraphicsExtractor g, int px, int py, boolean isSetMode) {
        g.centeredText(this.font, isSetMode ? "새 4자리 PIN 설정" : "암호 입력", px + PHONE_W / 2, py + 34, 0xFFFFFFFF);

        // 4개 동그라미 인디케이터
        int dotStartX = px + PHONE_W / 2 - 27;
        for (int i = 0; i < 4; i++) {
            int dx = dotStartX + i * 18;
            fillCircle(g, dx, py + 56, 5, i < pinBuffer.length() ? 0xFFFFFFFF : 0x44FFFFFF);
        }

        if (!pinFeedback.isEmpty()) {
            g.centeredText(this.font, pinFeedback, px + PHONE_W / 2, py + 68, 0xFFFCA5A5);
        }

        // 3x4 원형 키패드
        String[] keys = {"1","2","3","4","5","6","7","8","9","←","0","취소"};
        int startX = px + 38;
        int startY = py + 104;
        for (int i = 0; i < keys.length; i++) {
            int col = i % 3;
            int row = i / 3;
            int cx = startX + col * 50;
            int cy = startY + row * 44;
            String k = keys[i];

            fillCircle(g, cx, cy, 17, 0x38FFFFFF);
            g.centeredText(this.font, k, cx, cy - 4, 0xFFFFFFFF);
            hits.add(new HitRect(cx - 17, cy - 17, 34, 34, () -> handlePinKey(k, isSetMode)));
        }
    }

    private void handlePinKey(String k, boolean isSetMode) {
        GyulPhoneMod.playTap();
        if (k.equals("취소")) {
            switchPage(isSetMode ? Page.SETTINGS : Page.LOCK);
            return;
        }
        if (k.equals("←")) {
            if (!pinBuffer.isEmpty()) pinBuffer = pinBuffer.substring(0, pinBuffer.length() - 1);
            return;
        }
        if (pinBuffer.length() < 4) {
            pinBuffer += k;
            if (pinBuffer.length() == 4) {
                PhoneConfig cfg = PhoneConfig.get();
                if (isSetMode) {
                    cfg.pinCode = pinBuffer;
                    cfg.pinEnabled = true;
                    PhoneConfig.save();
                    GyulPhoneMod.sessionUnlocked = true;
                    showToast("PIN이 설정되었어요!");
                    switchPage(Page.HOME);
                } else {
                    if (pinBuffer.equals(cfg.pinCode)) {
                        GyulPhoneMod.sessionUnlocked = true;
                        switchPage(Page.HOME);
                    } else {
                        pinFeedback = "암호가 일치하지 않습니다";
                        pinBuffer = "";
                    }
                }
            }
        }
    }

    // ==================== 홈 화면 (둥근 스쿼클 앱 + 프로스트 독) ====================

    private void renderHome(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg) {
        // 상단 미니 날짜/날씨 위젯 카드
        LocalDate d = LocalDate.now();
        String widgetTxt = d.getMonthValue() + "월 " + d.getDayOfMonth() + "일 · 귤빛마을";
        fillRoundedRect(g, px + 12, py + 26, PHONE_W - 24, 24, 11, 0x33FFFFFF);
        g.centeredText(this.font, widgetTxt, px + PHONE_W / 2, py + 34, 0xFFFFFFFF);

        // 설치된 앱 그리드 (4열, 28x28 둥근 스쿼클 아이콘)
        List<AppMeta> gridApps = new ArrayList<>();
        for (String id : cfg.installedApps) {
            AppMeta m = ALL_APPS.get(id);
            if (m != null) gridApps.add(m);
        }

        int gx = px + 14;
        int gy = py + 60;
        int cellW = 38;
        int cellH = 48;
        for (int i = 0; i < gridApps.size() && i < 12; i++) {
            AppMeta app = gridApps.get(i);
            int col = i % 4;
            int row = i / 4;
            int ax = gx + col * cellW;
            int ay = gy + row * cellH;
            drawAppIcon(g, app.id(), ax + 3, ay, 28, app.topCol(), app.botCol());
            g.centeredText(this.font, app.label(), ax + 17, ay + 31, 0xFFFFFFFF);
            hits.add(new HitRect(ax + 1, ay, 32, 42, () -> launchApp(app.id())));
        }

        // 하단 반투명 프로스트 글래스 Dock (전화 · 문자 · 연락처 · 지도)
        int dockY = py + PHONE_H - 58;
        fillRoundedRect(g, px + 10, dockY, PHONE_W - 20, 42, 15, 0x44FFFFFF);
        String[][] dock = {
                {"call",     "전화",   "0xFF22C55E", "0xFF15803D"},
                {"sms",      "문자",   "0xFF38BDF8", "0xFF0284C7"},
                {"contacts", "연락처", "0xFF64748B", "0xFF334155"},
                {"map",      "지도",   "0xFF34D399", "0xFF0284C7"}
        };
        for (int i = 0; i < dock.length; i++) {
            int dx = px + 17 + i * 38;
            int topC = (int) Long.parseLong(dock[i][2].substring(2), 16);
            int botC = (int) Long.parseLong(dock[i][3].substring(2), 16);
            String id = dock[i][0];
            drawAppIcon(g, id, dx, dockY + 7, 28, topC, botC);
            hits.add(new HitRect(dx, dockY + 5, 28, 32, () -> launchApp(id)));
        }
    }

    private void launchApp(String id) {
        switch (id) {
            case "settings" -> switchPage(Page.SETTINGS);
            case "appstore" -> switchPage(Page.APPSTORE);
            case "gyulstagram" -> switchPage(Page.GYULSTAGRAM);
            case "map" -> switchPage(Page.MAP);
            case "call" -> switchPage(Page.CALL);
            case "contacts" -> switchPage(Page.CONTACTS);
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

    private void renderAppHeader(GuiGraphicsExtractor g, int px, int py, String title, int accentCol) {
        fillRoundedRect(g, px + 8, py + 24, PHONE_W - 16, 22, 10, 0x22FFFFFF);
        // 뒤로가기 원형 버튼
        fillCircle(g, px + 20, py + 35, 8, 0x33FFFFFF);
        g.centeredText(this.font, "<", px + 20, py + 31, 0xFFFFFFFF);
        hits.add(new HitRect(px + 10, py + 26, 22, 18, () -> {
            if (page == Page.RINGTONES) switchPage(Page.SETTINGS);
            else switchPage(Page.HOME);
        }));
        g.centeredText(this.font, title, px + PHONE_W / 2 + 6, py + 31, accentCol);
    }

    // ==================== 연락처 앱 (저장 / 삭제 / 바로 전화·문자) ====================

    private void renderContacts(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg, int textCol, int subText) {
        renderAppHeader(g, px, py, "연락처", 0xFFFDBA74);
        int cardBg = cfg.darkMode ? 0xFF182032 : 0xFFFFFFFF;

        // 상단: 접속 중인 유저 빠른 저장 칩
        List<String> online = getOnlineOtherPlayers();
        g.text(this.font, "접속 중 (클릭해 저장)", px + 12, py + 52, subText, false);
        int cx = px + 12;
        int shownChips = 0;
        for (String name : online) {
            if (shownChips >= 3) break;
            String shortName = name.length() > 7 ? name.substring(0, 7) : name;
            int cw = this.font.width(shortName) + 12;
            if (cx + cw > px + PHONE_W - 10) break;
            fillRoundedRect(g, cx, py + 64, cw, 16, 8, 0xFF0EA5E9);
            g.text(this.font, shortName, cx + 6, py + 68, 0xFFFFFFFF, false);
            hits.add(new HitRect(cx, py + 64, cw, 16, () -> {
                cfg.addContact(name, name);
                showToast(name + " 저장 완료!");
                GyulPhoneMod.playTap();
            }));
            cx += cw + 4;
            shownChips++;
        }
        if (shownChips == 0) {
            g.text(this.font, "다른 접속 유저가 없어요", px + 12, py + 68, subText, false);
        }

        // 저장된 연락처 목록
        int y = py + 88;
        if (cfg.contacts.isEmpty()) {
            fillRoundedRect(g, px + 12, y, PHONE_W - 24, 44, 10, cardBg);
            g.centeredText(this.font, "저장된 연락처가 없어요", px + PHONE_W / 2, y + 10, subText);
            g.centeredText(this.font, "아래에 닉네임 [별명] 입력!", px + PHONE_W / 2, y + 24, 0xFFFDBA74);
        } else {
            for (int i = 0; i < Math.min(5, cfg.contacts.size()); i++) {
                PhoneConfig.Contact c = cfg.contacts.get(i);
                fillRoundedRect(g, px + 10, y, PHONE_W - 20, 30, 9, cardBg);
                // 원형 아바타
                fillCircle(g, px + 23, y + 15, 9, 0xFFF97316);
                String init = (c.label != null && !c.label.isEmpty()) ? c.label.substring(0, 1) : "?";
                g.centeredText(this.font, init, px + 23, y + 11, 0xFFFFFFFF);

                String disp = c.label != null ? c.label : c.name;
                if (disp.length() > 8) disp = disp.substring(0, 8) + "..";
                g.text(this.font, disp, px + 36, y + 6, textCol, false);
                g.text(this.font, c.name, px + 36, y + 17, subText, false);

                // 바로 전화 버튼 (초록 원)
                int callBx = px + PHONE_W - 56;
                fillCircle(g, callBx, y + 15, 8, 0xFF22C55E);
                g.centeredText(this.font, "전", callBx, y + 11, 0xFFFFFFFF);
                hits.add(new HitRect(callBx - 8, y + 7, 16, 16, () -> {
                    GyulPhoneMod.sendServerCommand("전화 " + c.name);
                    showToast(c.name + "에게 발신 중..");
                }));

                // 바로 문자 버튼 (파랑 원)
                int smsBx = px + PHONE_W - 36;
                fillCircle(g, smsBx, y + 15, 8, 0xFF38BDF8);
                g.centeredText(this.font, "문", smsBx, y + 11, 0xFFFFFFFF);
                hits.add(new HitRect(smsBx - 8, y + 7, 16, 16, () -> {
                    selectedPlayer = c.name;
                    switchPage(Page.SMS);
                }));

                // 삭제 X 버튼
                int delBx = px + PHONE_W - 19;
                g.centeredText(this.font, "x", delBx, y + 11, 0xFFF87171);
                hits.add(new HitRect(delBx - 6, y + 7, 12, 16, () -> {
                    cfg.removeContact(c.name);
                    showToast("연락처 삭제됨");
                    GyulPhoneMod.playTap();
                }));

                y += 34;
            }
        }

        // 하단 저장 버튼 (닉네임 또는 "닉네임 별명")
        int bx = px + PHONE_W - 44, by = py + PHONE_H - 52;
        fillRoundedRect(g, bx, by, 34, 18, 9, 0xFFF97316);
        g.centeredText(this.font, "저장", bx + 17, by + 5, 0xFFFFFFFF);
        hits.add(new HitRect(bx, by, 34, 18, () -> {
            if (inputBox != null && !inputBox.getValue().isBlank()) {
                String[] parts = inputBox.getValue().trim().split("\\s+", 2);
                String name = parts[0];
                String label = parts.length > 1 ? parts[1] : parts[0];
                cfg.addContact(name, label);
                inputBox.setValue("");
                showToast(label + " 저장 완료!");
                GyulPhoneMod.playTap();
            }
        }));
    }

    // ==================== 전화 앱 (연락처 / 접속중 / 직접걸기 탭!) ====================

    private void renderCall(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg, int textCol, int subText) {
        renderAppHeader(g, px, py, "전화", 0xFF4ADE80);
        int cardBg = cfg.darkMode ? 0xFF182032 : 0xFFFFFFFF;

        // 3개 둥근 세그먼트 탭
        String[] tabs = {"연락처", "접속중", "직접걸기"};
        int tabW = (PHONE_W - 24) / 3;
        fillRoundedRect(g, px + 10, py + 52, PHONE_W - 20, 20, 10, 0x22FFFFFF);
        for (int i = 0; i < 3; i++) {
            int tx = px + 12 + i * tabW;
            if (callTab == i) {
                fillRoundedRect(g, tx, py + 54, tabW, 16, 8, 0xFF22C55E);
            }
            g.centeredText(this.font, tabs[i], tx + tabW / 2, py + 58, callTab == i ? 0xFFFFFFFF : subText);
            final int tabIdx = i;
            hits.add(new HitRect(tx, py + 53, tabW, 18, () -> {
                callTab = tabIdx;
                GyulPhoneMod.playTap();
                rebuildInputBox();
            }));
        }

        int y = py + 80;
        if (callTab == 0) {
            // 저장된 연락처에서 전화 걸기
            if (cfg.contacts.isEmpty()) {
                fillRoundedRect(g, px + 12, y, PHONE_W - 24, 52, 10, cardBg);
                g.centeredText(this.font, "저장된 연락처가 없어요", px + PHONE_W / 2, y + 12, subText);
                fillRoundedRect(g, px + 36, y + 28, PHONE_W - 72, 18, 9, 0xFFF97316);
                g.centeredText(this.font, "연락처 추가하러 가기", px + PHONE_W / 2, y + 33, 0xFFFFFFFF);
                hits.add(new HitRect(px + 36, y + 28, PHONE_W - 72, 18, () -> switchPage(Page.CONTACTS)));
            } else {
                for (int i = 0; i < Math.min(5, cfg.contacts.size()); i++) {
                    PhoneConfig.Contact c = cfg.contacts.get(i);
                    fillRoundedRect(g, px + 10, y, PHONE_W - 20, 30, 9, cardBg);
                    g.text(this.font, c.label, px + 18, y + 6, textCol, false);
                    g.text(this.font, c.name, px + 18, y + 17, subText, false);
                    int cx = px + PHONE_W - 28;
                    fillCircle(g, cx, y + 15, 9, 0xFF22C55E);
                    g.centeredText(this.font, "전", cx, y + 11, 0xFFFFFFFF);
                    hits.add(new HitRect(cx - 10, y + 5, 20, 20, () -> {
                        GyulPhoneMod.sendServerCommand("전화 " + c.name);
                        showToast(c.name + "에게 전화 거는 중..");
                    }));
                    y += 34;
                }
            }
        } else if (callTab == 1) {
            // 접속 중인 유저
            List<String> online = getOnlineOtherPlayers();
            if (online.isEmpty()) {
                fillRoundedRect(g, px + 12, y, PHONE_W - 24, 42, 10, cardBg);
                g.centeredText(this.font, "접속 중인 다른 유저가 없어요", px + PHONE_W / 2, y + 17, subText);
            } else {
                for (int i = 0; i < Math.min(5, online.size()); i++) {
                    String name = online.get(i);
                    fillRoundedRect(g, px + 10, y, PHONE_W - 20, 28, 9, cardBg);
                    g.text(this.font, name, px + 18, y + 10, textCol, false);

                    // + 저장 버튼
                    int sx = px + PHONE_W - 50;
                    fillCircle(g, sx, y + 14, 8, 0xFFF97316);
                    g.centeredText(this.font, "+", sx, y + 10, 0xFFFFFFFF);
                    hits.add(new HitRect(sx - 8, y + 6, 16, 16, () -> {
                        cfg.addContact(name, name);
                        showToast(name + " 연락처 저장!");
                        GyulPhoneMod.playTap();
                    }));

                    // 전화 버튼
                    int cx = px + PHONE_W - 26;
                    fillCircle(g, cx, y + 14, 8, 0xFF22C55E);
                    g.centeredText(this.font, "전", cx, y + 10, 0xFFFFFFFF);
                    hits.add(new HitRect(cx - 8, y + 6, 16, 16, () -> {
                        GyulPhoneMod.sendServerCommand("전화 " + name);
                        showToast(name + "에게 전화 거는 중..");
                    }));
                    y += 32;
                }
            }
        } else {
            // 직접 닉네임 입력해서 전화 걸기
            g.text(this.font, "전화 걸 유저 닉네임 입력", px + 14, py + 82, subText, false);
            int btnY = py + 122;
            fillRoundedRect(g, px + 16, btnY, PHONE_W - 32, 24, 12, 0xFF22C55E);
            g.centeredText(this.font, "전화 걸기", px + PHONE_W / 2, btnY + 8, 0xFFFFFFFF);
            hits.add(new HitRect(px + 16, btnY, PHONE_W - 32, 24, () -> {
                if (inputBox != null && !inputBox.getValue().isBlank()) {
                    String target = inputBox.getValue().trim();
                    GyulPhoneMod.sendServerCommand("전화 " + target);
                    showToast(target + "에게 전화 거는 중..");
                }
            }));

            int saveY = py + 154;
            fillRoundedRect(g, px + 26, saveY, PHONE_W - 52, 20, 10, 0xFF0EA5E9);
            g.centeredText(this.font, "+ 연락처에 저장", px + PHONE_W / 2, saveY + 6, 0xFFFFFFFF);
            hits.add(new HitRect(px + 26, saveY, PHONE_W - 52, 20, () -> {
                if (inputBox != null && !inputBox.getValue().isBlank()) {
                    String target = inputBox.getValue().trim();
                    cfg.addContact(target, target);
                    showToast(target + " 저장 완료!");
                    GyulPhoneMod.playTap();
                }
            }));
        }

        // 하단 수신/거절/끊기 둥근 버튼 3종
        int by = py + PHONE_H - 46;
        fillRoundedRect(g, px + 12, by, 46, 22, 11, 0xFF16A34A);
        g.centeredText(this.font, "받기", px + 35, by + 7, 0xFFFFFFFF);
        hits.add(new HitRect(px + 12, by, 46, 22, () -> GyulPhoneMod.sendServerCommand("전화 수락")));

        fillRoundedRect(g, px + 65, by, 46, 22, 11, 0xFFF59E0B);
        g.centeredText(this.font, "거절", px + 88, by + 7, 0xFFFFFFFF);
        hits.add(new HitRect(px + 65, by, 46, 22, () -> GyulPhoneMod.sendServerCommand("전화 거절")));

        fillRoundedRect(g, px + 118, by, 46, 22, 11, 0xFFEF4444);
        g.centeredText(this.font, "끊기", px + 141, by + 7, 0xFFFFFFFF);
        hits.add(new HitRect(px + 118, by, 46, 22, () -> GyulPhoneMod.sendServerCommand("전화 끊기")));
    }

    // ==================== 문자 앱 (연락처/접속중 대상 선택 + 전송 + 문자함) ====================

    private void renderSms(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg, int textCol, int subText) {
        String title = selectedPlayer.isEmpty() ? "문자 (대상 선택)" : "문자 · " + selectedPlayer;
        renderAppHeader(g, px, py, title, 0xFF38BDF8);
        int cardBg = cfg.darkMode ? 0xFF182032 : 0xFFFFFFFF;

        // 받는 사람 선택 칩 (연락처 + 접속중 유저)
        List<String> targets = new ArrayList<>();
        for (PhoneConfig.Contact c : cfg.contacts) {
            if (!targets.contains(c.name)) targets.add(c.name);
        }
        for (String name : getOnlineOtherPlayers()) {
            if (!targets.contains(name)) targets.add(name);
        }

        int cx = px + 10;
        int cy = py + 52;
        int count = 0;
        for (String name : targets) {
            if (count >= 4) break;
            String label = name.length() > 6 ? name.substring(0, 6) : name;
            int cw = this.font.width(label) + 10;
            if (cx + cw > px + PHONE_W - 10) break;
            boolean sel = name.equalsIgnoreCase(selectedPlayer);
            fillRoundedRect(g, cx, cy, cw, 16, 8, sel ? 0xFF0284C7 : 0x33FFFFFF);
            g.text(this.font, label, cx + 5, cy + 4, 0xFFFFFFFF, false);
            hits.add(new HitRect(cx, cy, cw, 16, () -> {
                selectedPlayer = name;
                GyulPhoneMod.playTap();
            }));
            cx += cw + 4;
            count++;
        }

        // 최근 문자함 열기 버튼 + 로그
        fillRoundedRect(g, px + 10, py + 74, PHONE_W - 20, 18, 9, 0x22FFFFFF);
        g.centeredText(this.font, "서버 전체 문자함 보기 (/문자함)", px + PHONE_W / 2, py + 79, 0xFF38BDF8);
        hits.add(new HitRect(px + 10, py + 74, PHONE_W - 20, 18, () -> {
            this.onClose();
            GyulPhoneMod.sendServerCommand("문자함");
        }));

        int ly = py + 98;
        if (GyulPhoneMod.SMS_LOG.isEmpty()) {
            fillRoundedRect(g, px + 10, ly, PHONE_W - 20, 42, 10, cardBg);
            g.centeredText(this.font, "최근 문자가 없습니다", px + PHONE_W / 2, ly + 10, subText);
            g.centeredText(this.font, "위에서 대상을 선택해 보내세요", px + PHONE_W / 2, ly + 24, subText);
        } else {
            for (int i = 0; i < Math.min(5, GyulPhoneMod.SMS_LOG.size()); i++) {
                String line = GyulPhoneMod.SMS_LOG.get(i);
                if (line.length() > 21) line = line.substring(0, 21) + "..";
                fillRoundedRect(g, px + 10, ly, PHONE_W - 20, 24, 8, cardBg);
                g.text(this.font, line, px + 16, ly + 8, textCol, false);
                ly += 28;
            }
        }

        // 하단 전송 버튼
        int bx = px + PHONE_W - 44, by = py + PHONE_H - 52;
        fillRoundedRect(g, bx, by, 34, 18, 9, 0xFF0284C7);
        g.centeredText(this.font, "전송", bx + 17, by + 5, 0xFFFFFFFF);
        hits.add(new HitRect(bx, by, 34, 18, () -> {
            if (inputBox != null && !inputBox.getValue().isBlank()) {
                String val = inputBox.getValue().trim();
                if (!selectedPlayer.isEmpty()) {
                    GyulPhoneMod.sendServerCommand("문자 " + selectedPlayer + " " + val);
                    inputBox.setValue("");
                    showToast(selectedPlayer + "에게 전송!");
                } else if (val.contains(" ")) {
                    GyulPhoneMod.sendServerCommand("문자 " + val);
                    inputBox.setValue("");
                    showToast("문자 전송 완료!");
                } else {
                    showToast("먼저 받을 대상을 선택하세요!");
                }
            }
        }));
    }

    // ==================== 귤스토어 ====================

    private void renderAppStore(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg, int textCol, int subText) {
        renderAppHeader(g, px, py, "귤스토어", 0xFF38BDF8);
        int cardBg = cfg.darkMode ? 0xFF182032 : 0xFFFFFFFF;
        int y = py + 52;
        int drawn = 0;
        for (AppMeta app : ALL_APPS.values()) {
            if (app.core()) continue;
            if (drawn >= 7) break;
            boolean installed = cfg.installedApps.contains(app.id());
            fillRoundedRect(g, px + 10, y, PHONE_W - 20, 30, 10, cardBg);
            drawAppIcon(g, app.id(), px + 14, y + 3, 24, app.topCol(), app.botCol());
            g.text(this.font, app.label(), px + 44, y + 11, textCol, false);

            int bx = px + PHONE_W - 52;
            fillRoundedRect(g, bx, y + 6, 38, 18, 9, installed ? 0xFFEF4444 : 0xFF0EA5E9);
            g.centeredText(this.font, installed ? "삭제" : "받기", bx + 19, y + 11, 0xFFFFFFFF);
            hits.add(new HitRect(bx, y + 6, 38, 18, () -> {
                if (installed) cfg.installedApps.remove(app.id());
                else cfg.installedApps.add(app.id());
                PhoneConfig.save();
                GyulPhoneMod.playTap();
            }));
            y += 34;
            drawn++;
        }
    }

    // ==================== 귤스타그램 ====================

    private void renderGyulstagram(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg, int textCol, int subText) {
        renderAppHeader(g, px, py, "귤스타그램", 0xFFF472B6);
        int cardBg = cfg.darkMode ? 0xFF182032 : 0xFFFFFFFF;
        int y = py + 54;
        if (GyulPhoneMod.GYULSTAGRAM_FEED.isEmpty()) {
            fillRoundedRect(g, px + 12, y, PHONE_W - 24, 46, 10, cardBg);
            g.centeredText(this.font, "아직 피드가 없어요", px + PHONE_W / 2, y + 12, subText);
            g.centeredText(this.font, "아래에서 첫 글을 올려보세요!", px + PHONE_W / 2, y + 26, 0xFFF472B6);
        } else {
            for (int i = 0; i < Math.min(6, GyulPhoneMod.GYULSTAGRAM_FEED.size()); i++) {
                String post = GyulPhoneMod.GYULSTAGRAM_FEED.get(i);
                if (post.length() > 21) post = post.substring(0, 21) + "..";
                fillRoundedRect(g, px + 10, y, PHONE_W - 20, 26, 9, cardBg);
                g.text(this.font, post, px + 16, y + 9, textCol, false);
                y += 30;
            }
        }
        int bx = px + PHONE_W - 44, by = py + PHONE_H - 52;
        fillRoundedRect(g, bx, by, 34, 18, 9, 0xFFEC4899);
        g.centeredText(this.font, "올리기", bx + 17, by + 5, 0xFFFFFFFF);
        hits.add(new HitRect(bx, by, 34, 18, () -> {
            if (inputBox != null && !inputBox.getValue().isBlank()) {
                GyulPhoneMod.sendServerCommand("귤스타 글 " + inputBox.getValue().trim());
                inputBox.setValue("");
                showToast("귤스타그램 게시 완료!");
            }
        }));
    }

    // ==================== 실시간 지형 지도 ====================

    private void renderLiveMap(GuiGraphicsExtractor g, int px, int py, int textCol) {
        renderAppHeader(g, px, py, "실시간 지도", 0xFF34D399);
        Minecraft mc = Minecraft.getInstance();
        int mapX = px + 14;
        int mapY = py + 54;
        int radius = 24;
        int cell = 3;
        int mapSize = (radius * 2 + 1) * cell;
        fillRoundedRect(g, mapX - 3, mapY - 3, mapSize + 6, mapSize + 6, 10, 0xFF1E293B);

        if (mc.player != null && mc.level != null) {
            Level level = mc.level;
            int pxBlock = mc.player.getBlockX();
            int pzBlock = mc.player.getBlockZ();
            BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dx = -radius; dx <= radius; dx++) {
                    int wx = pxBlock + dx;
                    int wz = pzBlock + dz;
                    int topY = level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz) - 1;
                    mpos.set(wx, Math.max(level.getMinY(), topY), wz);
                    MapColor mcCol = level.getBlockState(mpos).getMapColor(level, mpos);
                    int rgb = (mcCol != null && mcCol.col != 0) ? (0xFF000000 | mcCol.col) : 0xFF1E293B;
                    int sx = mapX + (dx + radius) * cell;
                    int sy = mapY + (dz + radius) * cell;
                    g.fill(sx, sy, sx + cell, sy + cell, rgb);
                }
            }
            int cx = mapX + radius * cell + 1;
            int cy = mapY + radius * cell + 1;
            fillCircle(g, cx, cy, 3, 0xFFFFFFFF);
            fillCircle(g, cx, cy, 2, 0xFFEF4444);

            g.centeredText(this.font, String.format("X:%d  Y:%d  Z:%d", pxBlock, mc.player.getBlockY(), pzBlock),
                    px + PHONE_W / 2, mapY + mapSize + 12, textCol);
        }

        int ny = py + PHONE_H - 46;
        fillRoundedRect(g, px + 24, ny, PHONE_W - 48, 22, 11, 0xFF10B981);
        g.centeredText(this.font, "서버 네비게이션 열기", px + PHONE_W / 2, ny + 7, 0xFFFFFFFF);
        hits.add(new HitRect(px + 24, ny, PHONE_W - 48, 22, () -> {
            this.onClose();
            GyulPhoneMod.sendServerCommand("네비");
        }));
    }

    // ==================== 계산기 (둥근 원형 버튼!) ====================

    private void renderCalc(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg, int textCol) {
        renderAppHeader(g, px, py, "계산기", 0xFFF59E0B);
        fillRoundedRect(g, px + 12, py + 54, PHONE_W - 24, 34, 12, cfg.darkMode ? 0xFF182032 : 0xFFE2E8F0);
        g.text(this.font, calcDisplay, px + 20, py + 67, textCol, false);

        String[] btns = {"7","8","9","/","4","5","6","*","1","2","3","-","C","0","=","+"};
        int sx = px + 28, sy = py + 114;
        for (int i = 0; i < btns.length; i++) {
            int col = i % 4;
            int row = i / 4;
            int cx = sx + col * 39;
            int cy = sy + row * 40;
            String b = btns[i];
            int bg = "+-*/=".contains(b) ? 0xFFF59E0B : (b.equals("C") ? 0xFF64748B : 0xFF273043);
            fillCircle(g, cx, cy, 15, bg);
            g.centeredText(this.font, b, cx, cy - 4, 0xFFFFFFFF);
            hits.add(new HitRect(cx - 15, cy - 15, 30, 30, () -> pressCalc(b)));
        }
    }

    private void pressCalc(String b) {
        GyulPhoneMod.playTap();
        if (b.equals("C")) {
            calcDisplay = "0"; calcAcc = 0; calcOp = ""; calcResetNext = false;
            return;
        }
        if ("+-*/".contains(b)) {
            try { calcAcc = Double.parseDouble(calcDisplay); } catch (Exception ignored) {}
            calcOp = b; calcResetNext = true;
            return;
        }
        if (b.equals("=")) {
            try {
                double cur = Double.parseDouble(calcDisplay);
                double res = switch (calcOp) {
                    case "+" -> calcAcc + cur;
                    case "-" -> calcAcc - cur;
                    case "*" -> calcAcc * cur;
                    case "/" -> (cur == 0 ? 0 : calcAcc / cur);
                    default -> cur;
                };
                calcDisplay = (res == Math.floor(res)) ? String.valueOf((long) res) : String.format("%.2f", res);
            } catch (Exception ignored) { calcDisplay = "ERR"; }
            calcOp = ""; calcResetNext = true;
            return;
        }
        if (calcResetNext || calcDisplay.equals("0")) {
            calcDisplay = b; calcResetNext = false;
        } else if (calcDisplay.length() < 12) {
            calcDisplay += b;
        }
    }

    // ==================== 메모장 ====================

    private void renderMemo(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg, int textCol, int subText) {
        renderAppHeader(g, px, py, "메모장", 0xFFEAB308);
        int cardBg = cfg.darkMode ? 0xFF182032 : 0xFFFFFFFF;
        int y = py + 54;
        for (int i = 0; i < Math.min(6, cfg.memos.size()); i++) {
            String m = cfg.memos.get(i);
            if (m.length() > 21) m = m.substring(0, 21) + "..";
            fillRoundedRect(g, px + 10, y, PHONE_W - 20, 26, 9, cardBg);
            g.text(this.font, m, px + 16, y + 9, textCol, false);
            y += 30;
        }
        int bx = px + PHONE_W - 44, by = py + PHONE_H - 52;
        fillRoundedRect(g, bx, by, 34, 18, 9, 0xFFEAB308);
        g.centeredText(this.font, "저장", bx + 17, by + 5, 0xFF111827);
        hits.add(new HitRect(bx, by, 34, 18, () -> {
            if (inputBox != null && !inputBox.getValue().isBlank()) {
                cfg.memos.add(0, inputBox.getValue().trim());
                PhoneConfig.save();
                inputBox.setValue("");
                showToast("메모 저장됨!");
                GyulPhoneMod.playTap();
            }
        }));
    }

    // ==================== 날씨 ====================

    private void renderWeather(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg, int textCol, int subText) {
        renderAppHeader(g, px, py, "귤빛 날씨", 0xFF38BDF8);
        Minecraft mc = Minecraft.getInstance();
        String wTxt = "맑음";
        long dayTime = 0;
        if (mc.level != null) {
            if (mc.level.isThundering()) wTxt = "뇌우";
            else if (mc.level.isRaining()) wTxt = "비 오는 중";
            dayTime = mc.level.getGameTime() % 24000;
        }
        int hour = (int) ((dayTime / 1000 + 6) % 24);
        int min = (int) ((dayTime % 1000) * 60 / 1000);
        fillRoundedGradient(g, px + 14, py + 58, PHONE_W - 28, 96, 14, 0xFF0EA5E9, 0xFF1D4ED8);
        fillCircle(g, px + PHONE_W / 2, py + 86, 12, 0xFFFACC15);
        g.centeredText(this.font, wTxt, px + PHONE_W / 2, py + 112, 0xFFFFFFFF);
        g.centeredText(this.font, String.format("월드 시각 %02d:%02d", hour, min), px + PHONE_W / 2, py + 130, 0xFFE0F2FE);
    }

    // ==================== 설정 + 벨소리 선택 ====================

    private void renderSettings(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg, int textCol, int subText) {
        renderAppHeader(g, px, py, "설정", textCol);
        int cardBg = cfg.darkMode ? 0xFF182032 : 0xFFFFFFFF;
        int y = py + 52;

        // 1) 다크 모드 스위치
        drawToggleRow(g, px, y, "다크 모드", cfg.darkMode, cardBg, textCol, () -> {
            cfg.darkMode = !cfg.darkMode;
            PhoneConfig.save();
            GyulPhoneMod.playTap();
        });
        y += 34;

        // 2) 잠금화면 PIN 스위치
        drawToggleRow(g, px, y, "잠금화면 PIN", cfg.pinEnabled, cardBg, textCol, () -> {
            cfg.pinEnabled = !cfg.pinEnabled;
            PhoneConfig.save();
            GyulPhoneMod.playTap();
        });
        y += 34;

        // 3) 무음 모드 스위치
        drawToggleRow(g, px, y, "무음 모드", cfg.silentMode, cardBg, textCol, () -> {
            cfg.silentMode = !cfg.silentMode;
            PhoneConfig.save();
            GyulPhoneMod.sendServerCommand("무음");
            GyulPhoneMod.playTap();
        });
        y += 34;

        // 4) 벨소리 설정 페이지 열기
        fillRoundedRect(g, px + 10, y, PHONE_W - 20, 28, 10, cardBg);
        g.text(this.font, "벨소리", px + 18, y + 10, textCol, false);
        g.text(this.font, GyulPhoneMod.ringtoneName(cfg.ringtone) + " >", px + PHONE_W - 86, y + 10, 0xFF38BDF8, false);
        hits.add(new HitRect(px + 10, y, PHONE_W - 20, 28, () -> switchPage(Page.RINGTONES)));
        y += 34;

        // 5) 4자리 PIN 변경
        fillRoundedRect(g, px + 10, y, PHONE_W - 20, 28, 10, cardBg);
        g.text(this.font, "4자리 PIN 변경", px + 18, y + 10, textCol, false);
        g.text(this.font, "설정 >", px + PHONE_W - 48, y + 10, 0xFFFDBA74, false);
        hits.add(new HitRect(px + 10, y, PHONE_W - 20, 28, () -> switchPage(Page.PIN_SET)));
        y += 38;

        // 6) 지금 화면 잠그기
        fillRoundedRect(g, px + 22, y, PHONE_W - 44, 24, 12, 0xFFEF4444);
        g.centeredText(this.font, "지금 화면 잠그기", px + PHONE_W / 2, y + 8, 0xFFFFFFFF);
        hits.add(new HitRect(px + 22, y, PHONE_W - 44, 24, () -> {
            GyulPhoneMod.sessionUnlocked = false;
            switchPage(Page.LOCK);
        }));
    }

    private void drawToggleRow(GuiGraphicsExtractor g, int px, int y, String label, boolean on, int cardBg, int textCol, Runnable act) {
        fillRoundedRect(g, px + 10, y, PHONE_W - 20, 28, 10, cardBg);
        g.text(this.font, label, px + 18, y + 10, textCol, false);
        drawToggleSwitch(g, px + PHONE_W - 46, y + 7, on);
        hits.add(new HitRect(px + 10, y, PHONE_W - 20, 28, act));
    }

    private void renderRingtones(GuiGraphicsExtractor g, int px, int py, PhoneConfig cfg, int textCol, int subText) {
        renderAppHeader(g, px, py, "벨소리 설정", 0xFF38BDF8);
        int cardBg = cfg.darkMode ? 0xFF182032 : 0xFFFFFFFF;
        String[][] tones = {
                {"bell",     "클래식 벨"},
                {"chime",    "맑은 차임"},
                {"harp",     "감성 하프"},
                {"amethyst", "자수정 멜로디"},
                {"fanfare",  "경쾌한 팡파르"}
        };
        int y = py + 54;
        for (String[] t : tones) {
            String id = t[0];
            String label = t[1];
            boolean selected = id.equals(cfg.ringtone);
            fillRoundedRect(g, px + 10, y, PHONE_W - 20, 30, 10, selected ? 0xFF0284C7 : cardBg);
            g.text(this.font, label, px + 18, y + 11, selected ? 0xFFFFFFFF : textCol, false);
            g.text(this.font, selected ? "선택됨" : "미리듣기", px + PHONE_W - 58, y + 11, selected ? 0xFFE0F2FE : subText, false);
            hits.add(new HitRect(px + 10, y, PHONE_W - 20, 30, () -> {
                cfg.ringtone = id;
                PhoneConfig.save();
                GyulPhoneMod.playRingtone(id);
                showToast("벨소리: " + label);
            }));
            y += 35;
        }
    }

    private List<String> getOnlineOtherPlayers() {
        List<String> list = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        String self = (mc.player != null) ? mc.player.getName().getString() : "";
        if (mc.getConnection() != null) {
            for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                String n = info.getProfile().name();
                if (n != null && !n.equalsIgnoreCase(self)) list.add(n);
            }
        }
        return list;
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
