package com.hihhi.skcoach;

import java.util.List;
import java.util.Locale;

/**
 * 보스 이름과 공략. 나무위키·더위키·Fandom·디시 소울나이트 갤러리에서 확인된 내용만 적는다.
 * 대처법을 확인하지 못한 보스는 tip을 비워 두고, 화면에는 일반 요령이라고 밝혀 보여 준다.
 */
final class Bosses {
    /** names: 화면에서 찾을 다른 표기. 표기가 문서마다 달라 여러 개를 둔다. */
    record Boss(String area, String name, String tip, String... names) {
        String text() {
            return name + (tip.isEmpty() ? " (일반 요령)\n" + COMMON : "\n" + tip);
        }
    }

    static final String COMMON = "공격이 끝난 뒤의 빈틈에 쏘세요\n기둥을 사이에 두고 돌며 피하세요";

    static final List<Boss> ALL = List.of(
        new Boss("숲", "고블린 제사장", "나무 뒤에 숨어 멀리서 쏘세요\n화나면 사방으로 퍼지는 충격파 조심", "고블린제사자", "Goblin Priest"),
        new Boss("숲", "만다라 마 꽃", "입구 옆 벽에 붙으면 탄이 안 와요\n거기서 멀리 쏘세요", "만다라꽃", "Devil's Snare"),
        new Boss("숲", "크리스마스 나무정령", "", "Christmas Treant"),
        new Boss("숲", "부활절 토끼", ""),
        new Boss("설원", "눈의 유인원 왕", "뛰어오르면 얼음 균열 3개가 따라와요\n제자리 충격파도 있으니 떨어지세요", "유인원왕", "Snow Ape King"),
        new Boss("설원", "거대한 수정 게", "기절시키는 무기나 저격총이 잘 통해요\n멀리서 상대하세요", "거대수정게", "Crystal Snapclaw", "Crystal Crab"),
        new Boss("설원", "거대 황금 게", "", "황금게"),
        new Boss("설원", "눈사람 왕", "세 갈래 탄을 두 번 연달아 쏴요\n두 번째까지 피하고 공격하세요"),
        new Boss("기사 왕국", "그랜드 나이트", "찌르기 탄이 빠르고 아파요\n물러나며 기둥이나 탁자 뒤로 숨으세요", "그랜드기사", "Grand Knight"),
        new Boss("기사 왕국", "대암흑기사", "탁자를 사이에 두고 돌며 피하세요\n2단계 튕기는 탄은 근접 무기로 지우기", "대암흑그림자기사", "Dark Grand Knight"),
        new Boss("기사 왕국", "그랜드 주술사", "지팡이를 고쳐 잡으면 레이저 신호예요\n벽 뒤로 숨고, 쏘는 동안 반대쪽에서 공격", "Grand Wizard", "Grand Sorcerer"),
        new Boss("기사 왕국", "거대 슬라임", "부하가 많이 나와요\n여럿을 한꺼번에 잡는 무기를 쓰세요", "Giant Slime"),
        new Boss("던전", "해골왕", "부하 소환이나 유도탄 때는 가만히 있어요\n그때 집중 공격하세요", "스켈레톤킹", "Skeleton King"),
        new Boss("던전", "C6H8O6", "", "C6H806", "C6H8O6(비타민 메카)", "비타민메카"),
        new Boss("묘지", "망령왕", "끌어당기면 빨리 붙어 근접 공격하세요\n사라진 동안은 무적이니 쏘지 마세요"),
        new Boss("묘지", "머리없는 기사", "벽을 끼고 돌며 중거리에서 쏘세요\n말이 크게 울면 곧 레이저예요", "암흑군마"),
        new Boss("늪", "무한 암흑 군주", "화면 전체 섬광은 잔상에 겹쳐 서서 피하기\n맞을수록 보스가 회복하니 피하기 먼저", "Lord of the Infinite Dark"),
        new Boss("우주선", "바콜린 지도자", "삐익 소리가 나면 레이저예요\n멀수록 피하기 어려우니 가까이 도세요", "바르콜린지도자", "바르콜린", "Varkolyn Leader"),
        new Boss("우주선", "거상 쥴란", "탄이 아주 많아요\n근접 무기로 탄을 막거나 튕기면 쉬워요", "거수콜란", "거상줄란", "쥴란", "Zulan"),
        new Boss("우주선", "레이저 UFO", "돌진 길에서 비키고 그때 공격하세요\n외계인 5마리가 뜨면 정면을 피하세요", "Laser UFO"),
        new Boss("화산", "아누비스", "도는 레이저는 같은 방향으로 도세요\n비석과 미라를 먼저 부수세요", "Anubis"),
        new Boss("화산", "아기 드래곤 형제", "한 마리만 집중해서 먼저 잡으세요\n레이저를 휘두르며 돌진하면 피하기", "아기드래곤", "Dragon Brothers"),
        new Boss("화산", "화산 갯지렁이", "숨어 있을 때는 쏘지 마세요\n나온 뒤에 공격해 에너지를 아끼세요", "화산갯지렁"),
        new Boss("고대 전장", "화웅", ""),
        new Boss("고대 전장", "이각", "", "Li Jue"),
        new Boss("고대 전장", "동탁", ""),
        new Boss("특수", "퀸", "조준선이 보이면 바로 벗어나세요\n탄이 많아 근접 무기가 꼭 필요해요", "Queen"),
        new Boss("특수", "킹", "", "King"),
        new Boss("특수", "강철 해적왕", "", "Iron Pirate King"),
        new Boss("특수", "Night Wanderer", "멀리서 쏘는 무기로 상대하세요"),
        new Boss("특수", "The Giant", "공격을 근접 무기로 막기 어려워요\n빠르게 쏘는 무기를 쓰세요"),
        new Boss("특수", "Sir Sangria", ""));

    /** 화면에서 읽은 줄에서 보스를 찾는다. 없으면 null. */
    static Boss find(List<Guide.Line> lines) {
        // 정확히 맞는 이름을 먼저 찾아야 비슷한 이름끼리 헷갈리지 않는다
        for (boolean loose : new boolean[]{false, true})
            for (Boss b : ALL) {
                if (seen(lines, b.name(), loose)) return b;
                for (String n : b.names()) if (seen(lines, n, loose)) return b;
            }
        return null;
    }

    private static boolean seen(List<Guide.Line> lines, String name, boolean loose) {
        String n = key(name);
        // 짧은 이름과 영어 이름은 다른 말에 섞여 나오기 쉬워 한 줄 전체가 같을 때만 인정한다
        boolean whole = n.length() <= 2 || n.chars().allMatch(c -> c < 128);
        for (Guide.Line l : lines) {
            String t = key(l.text());
            if (whole ? !loose && t.equals(n) : loose ? Guide.has(t, n) : t.contains(n)) return true;
        }
        return false;
    }

    private static String key(String s) { return Guide.squash(s).replaceAll("['’]", "").toLowerCase(Locale.ROOT); }

    /** 설정 화면에서 보여 줄 전체 목록. */
    static String book() {
        StringBuilder sb = new StringBuilder();
        String area = "";
        for (Boss b : ALL) {
            if (!b.area().equals(area)) sb.append("■ ").append(area = b.area()).append("\n\n");
            sb.append(b.name()).append('\n').append(b.tip().isEmpty() ? "(확인된 공략이 아직 없어요)" : b.tip()).append("\n\n");
        }
        return sb.toString().trim();
    }
}
