package com.hihhi.skcoach;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 무기 피해량 계산. 표는 assets/weapons.tsv 에 있다. 안드로이드 기능을 쓰지 않아 따로 시험할 수 있다. */
final class Weapons {
    static final int BY_DPS = 0, BY_ENERGY = 1, BY_HIT = 2;
    static final String[] SORTS = {"초당 피해 높은 순", "에너지 아끼는 순", "한 번 공격 피해 높은 순"};
    private static final int BOSS_HP = 1000;

    /**
     * low~high: 한 발 피해. 모으는 정도나 형태에 따라 다르면 범위다. shots: 한 번 공격에 나가는 발수.
     * realName: 한국어판에서 쓰는 이름을 확인했는지. 아니면 뜻을 옮긴 이름이다.
     * rate: 초당 공격 횟수, 모르면 0. measured: 실제로 잰 횟수인지. simple: 위력이 하나로 정해진 무기인지.
     */
    record Weapon(String name, String grade, String type, double low, double high, double shots, double energyLow, double energy,
                  double crit, String critKind, double spread, double rate, boolean measured, String effects, boolean simple, boolean realName) {
        /** 치명타가 두 배 피해인 무기만 평균에 넣는다. 치명타가 얼리기 같은 효과인 무기는 피해가 늘지 않는다. */
        double average() { return critKind.equals("두배") ? 1 + Math.max(-1, Math.min(crit, 100) / 100) : 1; }
        double hit() { return high * shots * average(); }
        double dps() { return hit() * rate; }
        /** 에너지 1로 주는 피해. 에너지를 안 쓰면 무한대. */
        double perEnergy() { return energy == 0 ? Double.POSITIVE_INFINITY : hit() / energy; }

        /** 신화 무기는 등급과 종류가 같은 말이라 한 번만 쓴다. */
        String kind() { return type.startsWith(grade) ? type : grade + " " + type; }

        String line() {
            return name + (realName ? "" : " ※") + "  [" + kind() + "]\n"
                + (rate > 0 ? "초당 약 " + n(dps()) : "한 번에 " + (simple ? "" : "최대 ") + n(hit()))
                + " · " + (energy == 0 ? "에너지 안 씀" : "에너지 1당 " + n(perEnergy()));
        }
    }

    private static String n(double v) { return v >= 20 || v == Math.rint(v) ? String.valueOf(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v); }

    static List<Weapon> parse(String tsv) {
        List<Weapon> out = new ArrayList<>();
        for (String l : tsv.split("\n")) {
            String[] c = l.split("\t", -1);
            if (c.length != 16) continue;
            out.add(new Weapon(c[0], c[1], c[2], d(c[3]), d(c[4]), d(c[5]), d(c[6]), d(c[7]), d(c[8]), c[9], d(c[10]), d(c[11]),
                c[12].equals("측정"), c[13], c[14].equals("1"), c[15].equals("1")));
        }
        return out;
    }

    private static double d(String s) { return Double.parseDouble(s); }

    /** query: 이름 일부, 또는 게임에 보이는 숫자를 "피해 에너지 치명타 퍼짐" 순서로. 숫자는 앞의 몇 개만 적어도 된다. */
    static List<Weapon> find(List<Weapon> all, String query, String type, int sort) {
        String q = query.trim();
        boolean numbers = q.matches("-?\\d+([\\s,/]+-?\\d+)*");
        String[] v = q.split("[\\s,/]+");
        String key = Guide.squash(q).toLowerCase(Locale.ROOT);
        List<Weapon> out = new ArrayList<>();
        for (Weapon w : all) {
            if (type != null && !w.type().equals(type)) continue;
            boolean ok = Guide.squash(w.name()).toLowerCase(Locale.ROOT).contains(key);
            // 숫자 하나는 "40미터"나 "MP5" 같은 이름일 수도 있어 둘 다 찾는다
            if (numbers && !ok) {
                ok = in(d(v[0]), w.low(), w.high());
                if (v.length > 1) ok &= in(d(v[1]), w.energyLow(), w.energy());
                if (v.length > 2) ok &= d(v[2]) == w.crit();
                if (v.length > 3) ok &= d(v[3]) == w.spread();
            }
            if (ok) out.add(w);
        }
        Comparator<Weapon> c = sort == BY_ENERGY ? Comparator.comparingDouble(Weapon::perEnergy).thenComparingDouble(Weapon::hit)
            : sort == BY_HIT ? Comparator.comparingDouble(Weapon::hit)
            : Comparator.comparingDouble(Weapon::dps).thenComparingDouble(Weapon::hit);
        out.sort(c.reversed());
        return out;
    }

    private static boolean in(double v, double a, double b) { return v >= a && v <= b; }

    /** 무기 하나의 상세 분석. */
    static String detail(Weapon w, List<Weapon> all) {
        StringBuilder s = new StringBuilder(w.kind() + "\n\n■ 기본 숫자\n");
        s.append("한 발 피해: ").append(n(w.low())).append(w.high() > w.low() ? "~" + n(w.high()) : "");
        if (w.shots() > 1) s.append("  × ").append(n(w.shots())).append("발");
        s.append("\n에너지: ").append(w.energy() == 0 ? "안 씀" : (w.energyLow() < w.energy() ? n(w.energyLow()) + "~" : "") + n(w.energy()));
        s.append("\n치명타: ").append(n(w.crit())).append("%").append(switch (w.critKind()) {
            case "두배" -> " (터지면 피해 2배)";
            case "특수" -> " (터지면 피해 대신 특수 효과)";
            default -> " (이 무기는 치명타가 없음)";
        });
        s.append("\n탄 퍼짐: ").append(n(w.spread()));
        if (!w.effects().isEmpty()) s.append("\n특수 효과: ").append(w.effects().replace(",", ", "));

        s.append("\n\n■ 피해 분석\n");
        s.append(w.simple() ? "한 번 공격: " : "한 번 공격 최대: ").append(n(w.high() * w.shots()));
        if (w.average() != 1) s.append(" (치명타까지 평균 ").append(n(w.hit())).append(")");
        s.append(w.energy() == 0 ? "\n에너지 1당 피해: 에너지를 안 써서 끝없이 공격" : "\n에너지 1당 피해: " + n(w.perEnergy()));
        if (w.rate() > 0) {
            s.append("\n초당 공격: 약 ").append(n(w.rate())).append("번 (").append(w.measured() ? "실제로 잰 값" : "속도 등급으로 추정").append(")");
            s.append("\n초당 피해: 약 ").append(n(w.dps()));
            int rank = 1, count = 0;
            for (Weapon o : all) if (o.rate() > 0) { count++; if (o.dps() > w.dps()) rank++; }
            s.append(" (").append(count).append("종 중 ").append(rank).append("위)");
            if (w.dps() > 0) s.append("\n체력 ").append(BOSS_HP).append(" 보스: 약 ").append(n(Math.ceil(BOSS_HP / w.dps()))).append("초");
        } else s.append("\n초당 피해: 모으는 시간이나 형태에 따라 달라서 계산하지 않았어요");
        if (w.energy() > 0) s.append("\n체력 ").append(BOSS_HP).append(" 보스에 드는 에너지: 약 ").append(n(Math.ceil(BOSS_HP / w.hit()) * w.energy()));

        s.append("\n\n■ 쓰는 법");
        if (w.energy() == 0) s.append("\n· 에너지를 안 써서 두 번째 무기로 좋아요");
        else if (w.perEnergy() < 4) s.append("\n· 에너지를 많이 먹어요. 보스나 센 적에게만 쓰세요");
        else if (w.perEnergy() >= 9) s.append("\n· 에너지에 비해 피해가 커서 오래 싸우기 좋아요");
        if (w.type().equals("근접 무기")) s.append("\n· 휘두르면 적의 탄도 지워요. 레이저는 못 막아요");
        else if (w.shots() >= 4) s.append("\n· 여러 발이 모두 맞아야 이 피해가 나와요. 가까이서 쏘세요");
        else if (w.spread() >= 15) s.append("\n· 탄이 많이 퍼져요. 멀리서는 잘 안 맞아요");
        if (w.critKind().equals("두배") && w.crit() >= 25) s.append("\n· 치명타가 잘 터져요. 치명타 버프와 잘 맞아요");
        if (!w.simple()) s.append("\n· 모으는 정도나 형태에 따라 피해가 달라요");
        if (w.effects().contains("관통")) s.append("\n· 적이 한 줄로 섰을 때 쏘면 여러 마리가 맞아요");
        if (w.effects().contains("기절") || w.effects().contains("얼림")) s.append("\n· 적을 멈출 수 있어 보스전에 도움이 돼요");
        if (!w.realName()) s.append("\n\n※ 뜻을 옮긴 이름이라 게임과 다를 수 있어요");
        return s.toString();
    }
}
