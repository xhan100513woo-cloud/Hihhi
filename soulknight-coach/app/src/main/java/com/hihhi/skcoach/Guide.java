package com.hihhi.skcoach;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 폰 안에서 도는 무료 공략. 화면에서 읽은 글자를 규칙과 맞춘다. 안드로이드 기능을 쓰지 않아 따로 시험할 수 있다. */
final class Guide {
    /** 화면에서 읽은 한 줄. 위치는 화면 크기에 대한 비율(0~1). */
    record Line(String text, float x, float y) {}

    /** 추천을 고르는 데 쓰는 주무기 종류. 설정 화면의 순서와 같다. */
    static final int ANY = 0, GUN = 1, SHOTGUN = 2, LASER = 3, MELEE = 4;
    static final String[] WEAPONS = {"상관없음", "총 (권총·소총)", "샷건", "레이저", "근접 무기"};

    /** best: 이 주무기일 때 특히 좋다. need: 이 주무기가 아니면 쓸모가 적다. */
    private record Buff(String name, int score, int best, boolean need, String why, String... words) {}

    // 버프 이름을 외우는 대신 화면에 적힌 설명 문장의 낱말로 판단한다. 앞에 있는 규칙이 먼저다.
    private static final List<Buff> BUFFS = List.of(
        new Buff("근접 반사", 3, MELEE, true, "근접 공격으로 탄을 막아 훨씬 안전해요", "근접+반사", "근접+튕", "근접+탄환"),
        new Buff("샷건 강화", 3, SHOTGUN, true, "한 번에 여러 발 쏘는 무기가 세져요", "샷건", "삿건", "산탄"), // 도트 글꼴의 샷을 삿으로 읽곤 한다
        new Buff("레이저 강화", 3, LASER, true, "레이저 무기를 쓸 때만 고르세요", "레이저"),
        new Buff("탄환 튕김", 3, GUN, false, "벽에 튕긴 탄도 맞아 좁은 방에서 좋아요", "탄환+튕", "총알+튕", "벽+튕", "탄환+반사", "총알+반사"),
        new Buff("관통", 3, GUN, false, "적이 겹쳐 있을 때 피해가 커져요", "관통"),
        new Buff("방어구 강화", 4, ANY, false, "저절로 차는 방어구라 어떤 캐릭터든 좋아요", "최대방어구", "최대방어력", "최대실드", "최대아머", "실드최대", "방어구최대"),
        new Buff("방어구 회복", 4, ANY, false, "버티는 힘이 늘어 오래 싸울 수 있어요", "실드+회복", "방어구+회복", "아머+회복"),
        new Buff("체력 증가", 3, ANY, false, "실수를 버틸 여유가 생겨 초보에게 무난해요", "최대체력", "체력최대", "최대생명"),
        new Buff("치명타", 3, ANY, false, "빠르게 연사하는 무기와 잘 맞아요", "치명타", "크리티컬"),
        new Buff("상태이상 방지", 3, ANY, false, "독·불·얼음이 많은 지역에서 든든해요", "면역", "원소+차단", "원소+방어"),
        new Buff("스킬 강화", 3, ANY, false, "스킬을 자주 쓰는 캐릭터에게 좋아요", "스킬+대기", "스킬+쿨", "기술+대기", "재사용대기"),
        new Buff("에너지", 2, ANY, false, "에너지를 많이 쓰는 무기일 때 고르세요", "에너지+회복", "에너지+획득", "에너지+증가", "최대에너지"),
        new Buff("할인", 2, ANY, false, "초반에 골라야 이득이 커요", "할인"),
        new Buff("펫·탈것", 1, ANY, false, "펫이나 탈것을 쓰지 않으면 미루세요", "애완", "탈것", "펫+체력", "펫+공격"));

    private static final String[] TIPS = {
        "잠시 안 맞으면 방어구가 다시 차요",
        "체력은 저절로 안 차니 물약을 아껴 두세요",
        "에너지 드는 무기는 센 적에게 쓰세요",
        "두 번째 무기는 에너지가 적게 드는 걸로",
        "작은 적부터 잡으면 피할 곳이 생겨요",
        "기둥 뒤에 숨어 탄을 막으세요",
    };

    // 1/7 처럼 읽혀야 할 빗금이 다른 글자로 읽힐 때가 있다
    private static final Pattern PAIR = Pattern.compile("(?<!\\d)(\\d{1,3})\\s*[/|\\\\]\\s*(\\d{1,3})(?!\\d)");

    private static final int REMEMBER = 8; // 보스를 기억하는 turn 수 (15초 × 8 = 2분)

    private final int weapon;
    private Bosses.Boss boss;
    private int bossTurn;
    private final List<String[]> memos = new ArrayList<>();

    /** memo: 한 줄에 하나씩 "낱말: 조언" */
    Guide(int weapon, String memo) {
        this.weapon = weapon;
        for (String l : memo.split("\n")) {
            int i = l.indexOf(':');
            if (i > 0 && squash(l.substring(0, i)).length() >= 2 && !l.substring(i + 1).isBlank())
                memos.add(new String[]{squash(l.substring(0, i)), l.substring(i + 1).trim()});
        }
    }

    /** 지금 화면에 맞는 조언. 할 말이 없으면 null. turn은 일반 팁을 바꿔 가며 보여 줄 때 쓴다. */
    String advise(List<Line> lines, int turn) {
        StringBuilder sb = new StringBuilder();
        for (Line l : lines) sb.append(squash(l.text())).append('\n');
        String all = sb.toString();

        for (String[] m : memos) if (has(all, m[0])) return m[1];
        Bosses.Boss now = Bosses.find(lines);
        if (now != null) { boss = now; bossTurn = turn; return now.text(turn); }
        String pick = buffs(lines);
        if (pick != null) return pick;

        int[][] hud = hud(lines);
        if (hud == null) return remembered(turn);
        List<String> out = new ArrayList<>();
        int[] hp = hud[0], armor = hud[1], energy = hud[2];
        if (hp != null && hp[0] * 10 <= hp[1] * 4) out.add("체력 " + hp[0] + " 남음! 물약이나 회복을 먼저 찾으세요");
        if (armor != null && armor[0] == 0) out.add("방어구가 비었어요. 피하면서 채우세요");
        if (energy != null && energy[0] * 100 <= energy[1] * 15) out.add("에너지 부족! 소모 적은 무기로 바꾸세요");
        if (!out.isEmpty()) return String.join("\n", out);
        // 이름은 등장할 때 잠깐만 보일 수 있어 싸우는 동안 공략을 계속 보여 준다
        String b = remembered(turn);
        return b != null ? b : tip(turn);
    }

    private String remembered(int turn) { return fighting(turn) != null ? boss.text(turn) : null; }

    /** 지금 싸우고 있을 보스. 없으면 null. */
    Bosses.Boss fighting(int turn) { return boss != null && turn - bossTurn <= REMEMBER ? boss : null; }

    static String tip(int turn) { return TIPS[Math.floorMod(turn, TIPS.length)]; }

    private String buffs(List<Line> lines) {
        record Hit(Buff b, int score) {}
        List<Hit> hits = new ArrayList<>();
        // 설명이 두 줄로 나뉠 수 있어 바로 아랫줄까지 이어서 본다
        for (int i = 0; i < lines.size(); i++) {
            String one = squash(lines.get(i).text());
            Buff b = match(one);
            if (b == null && i + 1 < lines.size() && match(squash(lines.get(i + 1).text())) == null && near(lines.get(i), lines.get(i + 1)))
                b = match(one + squash(lines.get(i + 1).text()));
            if (b == null) continue;
            Buff found = b;
            if (hits.stream().anyMatch(h -> h.b() == found)) continue;
            int s = b.score();
            if (weapon != ANY && b.best() == weapon) s = 5;
            else if (b.need() && weapon != ANY) s = 1;
            hits.add(new Hit(b, s));
        }
        if (hits.isEmpty()) return null;
        hits.sort(Comparator.comparingInt((Hit h) -> -h.score()));
        Hit top = hits.get(0);
        String word = top.score() >= 4 ? "추천" : top.score() >= 3 ? "괜찮음" : "다른 것이 나음";
        String out = (hits.size() > 1 ? "이 중에는 " + top.b().name() : top.b().name() + ": " + word) + "\n" + top.b().why();
        if (hits.size() > 1) out += "\n다음: " + hits.get(1).b().name();
        return out;
    }

    private static boolean near(Line a, Line b) { return b.y() - a.y() > 0 && b.y() - a.y() < 0.09f && Math.abs(a.x() - b.x()) < 0.25f; }

    private static Buff match(String s) {
        for (Buff b : BUFFS) for (String w : b.words()) {
            boolean ok = true;
            for (String part : w.split("\\+")) ok &= has(s, part);
            if (ok) return b;
        }
        return null;
    }

    /** 왼쪽 위의 {체력, 방어구, 에너지}. 확실하지 않은 칸은 null, 하나도 없으면 null. */
    static int[][] hud(List<Line> lines) {
        List<int[]> small = new ArrayList<>();
        int[] energy = null;
        List<Line> top = new ArrayList<>(lines);
        top.removeIf(l -> l.x() > 0.33f || l.y() > 0.3f);
        top.sort(Comparator.comparingDouble(Line::y));
        for (Line l : top) {
            Matcher m = PAIR.matcher(l.text());
            while (m.find()) {
                int[] v = {Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))};
                if (v[1] == 0 || v[0] > v[1]) continue;
                if (v[1] >= 80) energy = v; else small.add(v);
            }
        }
        if (small.isEmpty() && energy == null) return null;
        // 둘 다 읽혔을 때만 위가 체력, 아래가 방어구라고 확신할 수 있다
        boolean both = small.size() == 2;
        return new int[][]{both ? small.get(0) : null, both ? small.get(1) : null, energy};
    }

    /** 코치 앱의 설정 화면이나 보스 목록인지. 거기 적힌 보스 이름을 게임으로 착각하지 않게 한다. */
    static boolean ownScreen(List<Line> lines) {
        for (Line l : lines) {
            String t = squash(l.text());
            for (String w : new String[]{"소울나이트코치", "분석방식", "내공략메모", "보스공략", "무기피해량분석", "피해분석"}) if (t.contains(w)) return true;
        }
        return false;
    }

    static String squash(String s) { return s.replaceAll("[\\s·.,]", ""); }

    /** 낱말이 들어 있는지. 네 글자부터는 한 글자쯤 잘못 읽힌 것도 받아 준다. */
    static boolean has(String text, String word) {
        if (text.contains(word)) return true;
        int n = word.length();
        if (n < 4) return false;
        for (int i = 0; i + n <= text.length(); i++) {
            int miss = 0;
            for (int j = 0; j < n && miss < 2; j++) if (text.charAt(i + j) != word.charAt(j)) miss++;
            if (miss < 2) return true;
        }
        return false;
    }
}
