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

        /** 싸우는 동안 보여 줄 말. 짧은 공략 밑에 상세 내용을 한 줄씩 돌려 보여 준다. */
        String text(int turn) {
            List<String> d = Details.of(name);
            return d.isEmpty() ? text() : text() + "\n▶ " + d.get(Math.floorMod(turn, d.size()));
        }

        /** 짧은 공략과 상세 내용 전부. */
        String full() {
            StringBuilder sb = new StringBuilder(text());
            for (String l : Details.of(name)) sb.append("\n· ").append(l);
            return sb.toString();
        }
    }

    static final String COMMON = "공격이 끝난 뒤의 빈틈에 쏘세요\n기둥을 사이에 두고 돌며 피하세요";

    // 이름과 순서는 나무위키 "소울 나이트/보스" 목차를 따른다
    static final List<Boss> ALL = List.of(
        new Boss("숲", "만다라 마 꽃", "움직이지 않으니 붙어서 근접 공격하세요\n꽃 한가운데서 한 걸음 바깥에 서기", "만다라꽃", "Devil's Snare"),
        new Boss("숲", "고블린 제사장", "천막 둘레를 한 방향으로 계속 도세요\n떨어지는 운석이 제일 아파요", "고블린제사자", "Goblin Priest"),
        new Boss("숲", "크리스마스 나무 정령", "삐삐삐 소리가 나면 굴러서 돌진해요\n유도탄은 방을 크게 돌면 떨어져요", "Christmas Treant"),
        new Boss("숲", "부활절 토끼", "보스 둘레를 돌며 빨리 잡으세요\n알에서 부하가 나올 때 붙어서 공격하기", "Easter Bunny"),
        new Boss("빙하", "눈의 유인원 왕", "너무 붙지 말고 떨어져서 쏘세요\n뛰어내리면 얼음이 따라오니 옆으로 피하기", "유인원왕", "Snow Ape King"),
        new Boss("빙하", "거대한 수정 게", "웅크리면 쏘지 마세요. 맞을수록 회복해요\n엄폐물 뒤에서 쏘고 몸에 닿지 마세요", "거대수정게", "Giant Crystal Crab"),
        new Boss("빙하", "눈사람 왕", "얼면 연달아 맞으니 엄폐물 뒤에서 쏘세요\n작은 눈사람은 범위 무기로 치우기", "Snowman King"),
        new Boss("빙하", "거대 황금 게", "엄폐물 뒤에서 쏘세요. 몸에 닿으면 아파요\n가시를 연달아 맞으면 위험해요", "황금게", "Giant Golden Crab"),
        new Boss("사원", "원시 거인", "쉬운 보스예요\n운석과 충격파만 피하세요", "Prehistoric Colossus"),
        new Boss("사원", "금가면", "아주 빨라서 오래 끌면 불리해요\n기회가 오면 몰아서 공격하세요", "Gold Mask"),
        new Boss("사원", "거인", "엄폐물 뒤에서 충격파와 레이저를 피하세요\n튕기는 탄은 근접 무기로 지우기", "The Giant"),
        new Boss("유적", "유적의 줄란", "거상 쥴란보다 훨씬 약해요\n공격 모양을 익히며 천천히 싸우세요", "유적의쥴란", "Zulan In Ruins"),
        new Boss("기사 왕국", "그랜드 나이트", "엄폐물 뒤에서 방어구를 채우고 나와 쏘기\n큰 탄은 벽에 닿으면 터져서 흩어져요", "그랜드기사", "Grand Knight"),
        new Boss("기사 왕국", "그랜드 주술사", "가까이서 멈추지 말고 빙빙 돌며 쏘세요\n튕기는 탄은 가운데 탁자로 막으세요", "Grand Wizard"),
        new Boss("기사 왕국", "대암흑기사", "탄이 아주 빠르고 체력도 많아요\n욕심내지 말고 피하면서 싸우세요", "Dark Grand Knight"),
        new Boss("기사 왕국", "거대 슬라임", "숨을 곳이 없으니 계속 움직이세요\n근접은 불리해요. 멀리서 쏘기", "Grand Slime"),
        new Boss("던전", "스켈레톤 킹", "멀리 떨어져 엄폐물 뒤에서 쏘세요\n제자리에서 힘을 모을 때가 공격 기회예요", "해골왕", "Skeleton King"),
        new Boss("던전", "C6H8O6", "제자리에서 폭격이나 레이저를 쓸 때 공격!\n계속 움직이면 잘 안 맞아요", "C6H806", "비타민메카"),
        new Boss("할로윈", "망령왕", "사라지면 제자리에 있지 말고 움직이세요\n빨아들일 때 붙어서 근접 공격하기", "Phantom King"),
        new Boss("할로윈", "머리 없는 기사와 그의 말", "빨간 선이 보이면 레이저 3번, 계속 움직이기\n체력 절반부터 말과 둘로 갈라져요", "머리없는기사", "암흑군마", "Headless Knight And His Horse"),
        new Boss("치즐타운", "퀸", "로봇 기사부터 치우고 공격하세요\n절반 뒤에 생기는 전기탑 4개도 치우기", "Queen"),
        new Boss("치즐타운", "킹", "보스보다 방의 전기탑과 폭탄이 위험해요\n주변을 보면서 싸우세요", "King"),
        new Boss("동굴", "얼음 동굴벌레", "바닥이 미끄러우니 미리 움직이세요\n회복하니 오래 끌지 마세요", "Cave Ice Bug"),
        new Boss("무덤", "무덤 수호자 딱정벌레 도토리", "보호막부터 빨리 부수세요\n보호막이 없으면 거의 움직이지 못해요", "무덤수호자", "딱정벌레도토리", "Grave Guard Scarab Archon"),
        new Boss("늪", "무한 암흑 군주", "숫자가 줄어들 땐 쏘지 마세요. 보스가 회복해요\n문양을 밟아 금색 그림자와 크기를 맞춰 들어가기", "Lord of the Infinite Dark"),
        new Boss("구정 시즌", "니엔", "엄폐물 뒤에서 싸우세요\n빨아들여 내려찍으니 붙지 마세요", "Nian"),
        new Boss("우주선", "바콜린 지도자", "레이저를 준비하면 등 뒤로 도세요\n독 웅덩이를 피하고 촉수를 먼저 치우기", "바르콜린지도자", "바르콜린", "Varkolyn Leader"),
        new Boss("우주선", "거상 쥴란", "가장 먼 엄폐물 뒤에서 버티기가 먼저예요\n드론을 곁으로 모을 때 쏘세요", "거상줄란", "쥴란", "Zulan The Colossus"),
        new Boss("우주선", "레이저 UFO", "엄폐물로 버티기 어려워요. 빨리 잡으세요\n들이받으니 바짝 붙지 마세요", "Floating Laser UFO"),
        new Boss("화산", "화산 갯지렁이", "땅에 숨으면 쏘지 말고 기다리세요\n나왔을 때 몰아서 공격하기", "Volcanic Sandworm"),
        new Boss("화산", "아기 드래곤 형제", "검은 용 체력이 절반 되기 전에 흰 용부터!\n흰 용이 지나간 길엔 폭탄이 남으니 피하기", "아기드래곤", "Baby Dragon Bros"),
        new Boss("화산", "아누비스", "비석부터 부수세요. 두면 미라가 계속 나와요\n레이저는 짧으니 거리를 두고 계속 움직이기", "Anubis"),
        new Boss("네오 섬", "강철 해적왕 레벨", "보스보다 같이 나오는 부하가 더 위험해요\n부하부터 잡으세요", "강철해적왕", "Iron Pirate King Level"),
        new Boss("네오 섬", "강철 의자 파괴자", "움직이지 않아요. 부하부터 치우고 쏘세요\n체력이 아주 많으니 에너지를 아껴 쓰기", "강철의지파괴자", "Iron Will Wavebreaker"),
        new Boss("모놀리스 산맥 폐허", "선조의 다리", "밟기와 독을 피하세요\n붙지 말고 떨어져서 쏘는 게 편해요", "Ancestor's Leg"),
        new Boss("모놀리스 산맥 폐허", "훌랄라 몰리 선장", "모두 3단계예요\n마지막 단계에는 보스에게 닿지 마세요", "훌랄라몰리", "Captain Hulala Morley"),
        new Boss("모놀리스 산맥 폐허", "골렘 - 선조", "왼쪽 위나 오른쪽 위 구석에 서세요\n공격 대부분이 거기까지 안 와요", "골렘선조", "Golem - Ancestor"),
        new Boss("모놀리스 산맥 폐허", "골렘 - 안개 용", "절반 전에는 피해가 제한돼요\n서두르지 말고 피하면서 싸우세요", "골렘안개용", "안개용", "Golem - Mist Dragon"),
        new Boss("고대 전장", "화웅", "붙으면 베이니 떨어져서 싸우세요\n에너지가 떨어지지 않게 아껴 쓰기"),
        new Boss("고대 전장", "이각", "가까이선 3연속 베기, 멀리선 검기 3번\n계속 옆으로 움직이며 피하세요"),
        new Boss("고대 전장", "동탁", "체력 절반부터 레이저가 아주 아파요\n방어구를 채워 두고 시녀 소환을 조심하기"),
        new Boss("고대 전장", "궁극 병기: 코드 01", "빨아들이거나 탄을 쏠 때가 공격 기회예요\n절반 뒤에는 공격이 더 까다로워요", "궁극병기", "Ultimate Weapon: Code 01"),
        new Boss("심해", "심해의 잠수부", "갑자기 들이받으니 거리를 두세요\n폭탄과 어뢰에 맞으면 불이 붙어요", "Abyssal Submariner"),
        new Boss("순수함의 시련", "상그리아 경", "부하부터 모두 잡으세요\n보스만 남으면 훨씬 쉬워요", "Sir Sangria"),
        new Boss("순수함의 시련", "바이올렛 경", "체력이 가장 많지만 공격은 피하기 쉬워요\n서두르지 말고 천천히 잡으세요", "Sir Violet"),
        new Boss("순수함의 시련", "버단트 경", "서 있는 자리가 중요해요\n공격보다 피하기를 먼저 생각하세요", "Sir Verdant"),
        new Boss("공허 모드", "공허", "맞히기 쉽고 공격도 피하기 쉬워요\n용암이나 부하 같은 방의 위험을 조심하기", "The Void"),
        new Boss("공허 모드", "진정한 공허", "빨간 표시가 뜨면 바로 벗어나세요\n마법진 위에서는 스킬을 못 쓰니 피하기", "The True Void"),
        new Boss("기원의 장", "에어벤더", "공격이 두 가지뿐이라 쉬운 편이에요\n돌진 주먹과 에너지파만 피하세요", "Airbender"),
        new Boss("기원의 장", "외계 침략자", "레이저 UFO처럼 싸우세요. 탄은 근접으로 지우기\n돌진과 유도 로켓 2발을 조심하세요", "Alien Invaders"),
        new Boss("기원의 장", "외계인 우주 모함", "약점 4곳을 다 부숴야 피해가 들어가요\n빨간 레이저가 켜지면 가운데로 피하기", "Alien Aircraft Carrier"),
        new Boss("몬스터의 각성", "숲의 악몽", "", "Forest Nightmare"),
        new Boss("시즌 모드", "그림자 대암흑기사", "대암흑기사와 같지만 갈라지는 탄이 폭발해요\n부활용 금화를 남겨 두세요", "대암흑그림자기사", "Dark Shadow Grand Knight"),
        new Boss("시즌 모드", "거대 암흑 게", "탄은 사이 틈으로 지나가며 공격하세요\n바닥 가시가 나오면 바로 멀리 떨어지기", "Giant Dark Crab"),
        new Boss("시즌 모드", "감시자", "레이저는 쏘기 시작한 쪽 구석이 안전해요\n못 피하면 가장자리로 떨어져서 넘기세요", "Warden"),
        new Boss("시즌 모드", "나무 마왕", "바위 같은 엄폐물 뒤에 숨으세요\n탄이 멈추면 나와서 몰아서 공격하기", "Dendroid King"),
        new Boss("시즌 모드", "안개의 마녀", "안개꽃부터 부수세요. 두면 체력이 빠져요\n보스 체력이 절반 되기 전에 꽃을 다 치우기", "Witch of the Mist"),
        new Boss("시즌 모드", "밤의 방랑자", "멀리서 쏘는 무기로 상대하세요", "Night Wanderer"),
        new Boss("시즌 모드", "TV 폭군", "체력이 2000 줄 때마다 잠깐 무적이 돼요\n그때 부르는 부하부터 치우세요", "TV폭군", "TV Tyrant"),
        new Boss("시즌 모드", "허세 부리는 프로듀서", "분신은 앞으로 세게 돌진하니 옆으로 피하기\n지팡이를 띄우면 사방으로 탄을 4번 쏴요", "프로듀서분신", "Pretentious Producer"));

    /** 화면에서 읽은 줄에서 보스를 찾는다. 없으면 null. */
    static Boss find(List<Guide.Line> lines) {
        // 정확히 맞는 이름을 먼저 찾아야 비슷한 이름끼리 헷갈리지 않는다
        for (boolean loose : new boolean[]{false, true}) {
            Boss best = null;
            int size = 0;
            for (Boss b : ALL) {
                int n = b.name().length();
                if (!seen(lines, b.name(), loose)) {
                    n = 0;
                    for (String x : b.names()) if (seen(lines, x, loose)) n = Math.max(n, x.length());
                }
                if (n > size) { best = b; size = n; } // 그림자 대암흑기사와 대암흑기사처럼 겹치면 긴 이름이 맞다
            }
            if (best != null) return best;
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
}
