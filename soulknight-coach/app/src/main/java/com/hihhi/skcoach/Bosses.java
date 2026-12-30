package com.hihhi.skcoach;

import java.util.List;
import java.util.Locale;

/**
 * 보스 이름과 공략. 출처는 README에 있다. 글에서 직접 확인한 내용만 적는다.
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

    private static final String GUESS = "이름이 다를 수 있는 보스";

    static final List<Boss> ALL = List.of(
        new Boss("숲", "고블린 제사장", "천막 둘레를 한 방향으로 계속 도세요\n떨어지는 운석이 제일 아파요", "고블린제사자", "Goblin Priest"),
        new Boss("숲", "만다라 마 꽃", "움직이지 않으니 붙어서 근접 공격하세요\n꽃 한가운데서 한 걸음 바깥에 서기", "만다라꽃", "Devil's Snare"),
        new Boss("숲", "크리스마스 나무정령", "삐삐삐 소리가 나면 굴러서 돌진해요\n유도탄은 방을 크게 돌면 떨어져요", "Christmas Treant"),
        new Boss("숲", "부활절 토끼", ""),
        new Boss("설원", "눈의 유인원 왕", "너무 붙지 말고 떨어져서 쏘세요\n뛰어내리면 얼음이 따라오니 옆으로 피하기", "유인원왕", "Snow Ape King"),
        new Boss("설원", "거대한 수정 게", "웅크리면 쏘지 마세요. 맞을수록 회복해요\n엄폐물 뒤에서 쏘고 몸에 닿지 마세요", "거대수정게", "Crystal Snapclaw", "Crystal Crab"),
        new Boss("설원", "거대 황금 게", "엄폐물 뒤에서 쏘세요. 몸에 닿으면 아파요\n가시를 연달아 맞으면 위험해요", "황금게"),
        new Boss("설원", "눈사람 왕", "얼면 연달아 맞으니 엄폐물 뒤에서 쏘세요\n작은 눈사람은 범위 무기로 치우기"),
        new Boss("기사 왕국", "그랜드 나이트", "엄폐물 뒤에서 방어구를 채우고 나와 쏘기\n큰 탄은 벽에 닿으면 터져서 흩어져요", "그랜드기사", "Grand Knight"),
        new Boss("기사 왕국", "대암흑기사", "탄이 아주 빠르고 체력도 많아요\n욕심내지 말고 피하면서 싸우세요", "대암흑그림자기사", "Dark Grand Knight"),
        new Boss("기사 왕국", "그랜드 주술사", "가까이서 멈추지 말고 빙빙 돌며 쏘세요\n튕기는 탄은 가운데 탁자로 막으세요", "Grand Wizard", "Grand Sorcerer"),
        new Boss("기사 왕국", "거대 슬라임", "숨을 곳이 없으니 계속 움직이세요\n근접은 불리해요. 멀리서 쏘기", "Giant Slime"),
        new Boss("던전", "해골왕", "멀리 떨어져 엄폐물 뒤에서 쏘세요\n제자리에서 힘을 모을 때가 공격 기회예요", "스켈레톤킹", "Skeleton King"),
        new Boss("던전", "C6H8O6", "제자리에서 폭격이나 레이저를 쓸 때 공격!\n계속 움직이면 잘 안 맞아요", "C6H806", "C6H8O6(비타민 메카)", "비타민메카"),
        new Boss("묘지", "망령왕", "사라지면 제자리에 있지 말고 움직이세요\n빨아들일 때 붙어서 근접 공격하기"),
        new Boss("묘지", "머리없는 기사", "빨간 선이 보이면 레이저 3번, 계속 움직이기\n체력 절반부터 말과 둘로 갈라져요", "암흑군마"),
        new Boss("늪", "무한 암흑 군주", "숫자가 줄어들 땐 쏘지 마세요. 보스가 회복해요\n문양을 밟아 금색 그림자와 크기를 맞춰 들어가기", "Lord of the Infinite Dark"),
        new Boss("우주선", "바콜린 지도자", "레이저를 준비하면 등 뒤로 도세요\n독 웅덩이를 피하고 촉수를 먼저 치우기", "바르콜린지도자", "바르콜린", "Varkolyn Leader"),
        new Boss("우주선", "거상 쥴란", "가장 먼 엄폐물 뒤에서 버티기가 먼저예요\n드론을 곁으로 모을 때 쏘세요", "거수콜란", "거상줄란", "쥴란", "Zulan"),
        new Boss("우주선", "레이저 UFO", "엄폐물로 버티기 어려워요. 빨리 잡으세요\n들이받으니 바짝 붙지 마세요", "Laser UFO"),
        new Boss("화산", "아누비스", "비석부터 부수세요. 두면 미라가 계속 나와요\n레이저는 짧으니 거리를 두고 계속 움직이기", "Anubis"),
        new Boss("화산", "아기 드래곤 형제", "검은 용 체력이 절반 되기 전에 흰 용부터!\n흰 용이 지나간 길엔 폭탄이 남으니 피하기", "아기드래곤", "Dragon Brothers"),
        new Boss("화산", "화산 갯지렁이", "땅에 숨으면 쏘지 말고 기다리세요\n나왔을 때 몰아서 공격하기", "화산갯지렁"),
        new Boss("고대 전장", "화웅", "붙으면 베이니 떨어져서 싸우세요\n에너지가 떨어지지 않게 아껴 쓰기"),
        new Boss("고대 전장", "이각", "가까이선 3연속 베기, 멀리선 검기 3번\n계속 옆으로 움직이며 피하세요", "Li Jue"),
        new Boss("고대 전장", "동탁", "체력 절반부터 레이저가 아주 아파요\n방어구를 채워 두고 시녀 소환을 조심하기"),
        new Boss("특수", "퀸", "로봇 기사부터 치우고 공격하세요\n절반 뒤에 생기는 전기탑 4개도 치우기", "Queen"),
        new Boss("특수", "킹", "보스보다 방의 전기탑과 폭탄이 위험해요\n주변을 보면서 싸우세요", "King"),
        new Boss("특수", "강철 해적왕", "보스보다 같이 나오는 부하가 더 위험해요\n부하부터 잡으세요", "Iron Pirate King"),
        new Boss("특수", "Night Wanderer", "멀리서 쏘는 무기로 상대하세요"),
        new Boss("특수", "The Giant", "엄폐물 뒤에서 충격파와 레이저를 피하세요\n튕기는 탄은 근접 무기로 지우기"),
        new Boss("특수", "Sir Sangria", "부하부터 모두 잡으세요\n보스만 남으면 훨씬 쉬워요"),
        new Boss("특수", "궁극 병기: 코드 01", "빨아들이거나 탄을 쏠 때가 공격 기회예요\n절반 뒤에는 공격이 더 까다로워요", "궁극병기"),
        // 아래는 한국어판 이름을 확인하지 못해 뜻으로 옮긴 이름이다. 화면에서 못 알아볼 수 있다
        new Boss(GUESS, "원숭이 왕", "아주 빨라서 오래 끌면 불리해요\n기회가 오면 몰아서 공격하세요", "금면원숭이왕"),
        new Boss(GUESS, "고대 거상", "쉬운 보스예요\n운석과 충격파만 피하세요"),
        new Boss(GUESS, "갑충왕", "보호막부터 빨리 부수세요\n보호막이 없으면 거의 움직이지 못해요"),
        new Boss(GUESS, "동굴 얼음 벌레", "바닥이 미끄러우니 미리 움직이세요\n회복하니 오래 끌지 마세요", "얼음벌레"),
        new Boss(GUESS, "년수", "엄폐물 뒤에서 싸우세요\n빨아들여 내려찍으니 붙지 마세요"),
        new Boss(GUESS, "심연 잠수함", "갑자기 들이받으니 거리를 두세요\n폭탄과 어뢰에 맞으면 불이 붙어요"),
        new Boss(GUESS, "안개 용", "절반 전에는 피해가 제한돼요\n서두르지 말고 피하면서 싸우세요", "안개룡"));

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
