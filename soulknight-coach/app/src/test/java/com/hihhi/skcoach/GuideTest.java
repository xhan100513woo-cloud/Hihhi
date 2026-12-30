package com.hihhi.skcoach;

import static org.junit.Assert.*;

import com.hihhi.skcoach.Guide.Line;
import java.util.List;
import org.junit.Test;

public class GuideTest {
    private static final List<Line> OK = hud("7/7", "5/6", "180/200");

    private static List<Line> hud(String hp, String armor, String energy) {
        return List.of(new Line(energy, .05f, .14f), new Line(hp, .05f, .03f), new Line(armor, .05f, .08f));
    }

    private static String ask(int weapon, String... t) {
        var l = new java.util.ArrayList<Line>();
        for (int i = 0; i < t.length; i++) l.add(new Line(t[i], .4f, .3f + i * .2f));
        return new Guide(weapon, "").advise(l, 0);
    }

    @Test public void readsHudByPosition() {
        int[][] h = Guide.hud(OK);
        assertArrayEquals(new int[]{7, 7}, h[0]);
        assertArrayEquals(new int[]{5, 6}, h[1]);
        assertArrayEquals(new int[]{180, 200}, h[2]);
    }

    @Test public void warnsWhenLow() {
        String s = new Guide(0, "").advise(hud("2/7", "0/6", "10/200"), 0);
        assertTrue(s, s.contains("체력 2") && s.contains("방어구") && s.contains("에너지"));
    }

    @Test public void doesNotGuessWhichBarIsWhich() {
        String s = new Guide(0, "").advise(List.of(new Line("1/6", .05f, .05f)), 0);
        assertFalse(s, s.contains("체력 1"));
    }

    @Test public void silentOutsideGame() {
        assertNull(ask(0, "안녕하세요", "오늘 날씨 3/4"));
    }

    @Test public void picksBuffForWeapon() {
        String[] two = {"근접 공격으로 탄환을 반사", "최대 체력 +2"};
        assertTrue(ask(Guide.MELEE, two).startsWith("이 중에는 근접 반사"));
        assertTrue(ask(Guide.GUN, two).startsWith("이 중에는 체력 증가"));
        assertTrue(ask(Guide.GUN, "삿건 탄환 수 증가").contains("다른 것이 나음"));
    }

    @Test public void bossSurvivesOneWrongLetter() {
        assertTrue(ask(0, "고블린 제사강").contains("운석"));
        assertTrue(ask(0, "해골왕").contains("힘을 모을"));
    }

    @Test public void memoWins() {
        assertEquals("왼쪽으로 돌기", new Guide(0, "해골왕: 왼쪽으로 돌기\n엉터리 줄").advise(List.of(new Line("해골 왕", .5f, .5f)), 0));
    }

    @Test public void everyBossNameFindsItself() {
        for (Bosses.Boss b : Bosses.ALL) {
            assertSame(b.name(), b, Bosses.find(List.of(new Line(b.name(), .5f, .5f))));
            for (String n : b.names()) assertSame(n, b, Bosses.find(List.of(new Line(n, .5f, .5f))));
        }
    }

    @Test public void shortNamesDoNotMatchInsideOtherWords() {
        assertNull(Bosses.find(List.of(new Line("바이킹 모자", .5f, .5f), new Line("Looking", .5f, .5f), new Line("그랜드 오픈", .5f, .5f))));
    }

    @Test public void remembersBossForAWhile() {
        Guide g = new Guide(0, "");
        g.advise(List.of(new Line("아누비스", .5f, .5f)), 10);
        assertTrue(g.advise(List.of(), 12).startsWith("아누비스")); // 체력 표시를 못 읽어도 기억한다
        assertTrue(g.advise(OK, 12).startsWith("아누비스"));
        assertTrue(g.advise(hud("2/7", "3/6", "180/200"), 12).startsWith("체력 2"));
        assertFalse(g.advise(OK, 30).startsWith("아누비스"));
    }

    @Test public void everyDetailBelongsToABoss() {
        for (String n : Details.names()) assertTrue(n, Bosses.ALL.stream().anyMatch(b -> b.name().equals(n)));
        for (Bosses.Boss b : Bosses.ALL)
            if (b.tip().isEmpty()) assertTrue(b.name(), Details.of(b.name()).isEmpty());
            else assertTrue(b.name(), Details.of(b.name()).size() >= 2);
    }

    @Test public void detailsRotateDuringTheFight() {
        Guide g = new Guide(0, "");
        String a = g.advise(List.of(new Line("아누비스", .5f, .5f)), 10), b = g.advise(OK, 11);
        assertTrue(a.contains("▶") && b.contains("▶"));
        assertNotEquals(a, b);
        assertTrue(g.fighting(11).full().contains("미라와 회복시키는"));
        assertNull(g.fighting(30));
    }

    @Test public void ignoresOurOwnScreen() {
        assertTrue(Guide.ownScreen(List.of(new Line("내 공략 메모 (선택)", .1f, .4f), new Line("해골왕: 왼쪽으로 돌면서 쏘기", .1f, .5f))));
        assertFalse(Guide.ownScreen(List.of(new Line("소울나이트", .4f, .2f), new Line("해골왕", .4f, .5f))));
    }
}
