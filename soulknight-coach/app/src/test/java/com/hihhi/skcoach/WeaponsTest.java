package com.hihhi.skcoach;

import static org.junit.Assert.*;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class WeaponsTest {
    private final List<Weapons.Weapon> all;
    public WeaponsTest() throws Exception { all = Weapons.parse(String.join("\n", Files.readAllLines(Path.of("src/main/assets/weapons.tsv")))); }

    private Weapons.Weapon get(String n) { return all.stream().filter(w -> w.name().equals(n)).findFirst().orElseThrow(); }

    @Test public void tableIsComplete() throws Exception {
        assertEquals(Files.readAllLines(Path.of("src/main/assets/weapons.tsv")).size(), all.size());
        assertTrue(all.size() > 500);
        assertEquals(all.size(), all.stream().map(Weapons.Weapon::name).distinct().count());
    }

    @Test public void matchesPublishedDamagePerEnergy() {
        assertEquals(14.7, get("샷건 M2").perEnergy(), 0.01);
        assertEquals(2.75 * 14.7, get("샷건 M2").dps(), 0.01);
    }

    @Test public void effectCritsDoNotDoubleDamage() {
        assertEquals("특수", get("얼음검").critKind());
        assertEquals(get("얼음검").high() * get("얼음검").shots(), get("얼음검").hit(), 0);
    }

    @Test public void findsByNameAndByNumbers() {
        assertTrue(Weapons.find(all, "스노우폭스", null, 0).size() >= 4);
        assertTrue(Weapons.find(all, "2 1 5 0", null, 0).contains(get("샷건 M2")));
        assertFalse(Weapons.find(all, "2 1 5 9", null, 0).contains(get("샷건 M2")));
        assertTrue(Weapons.find(all, "40", null, 0).stream().anyMatch(w -> w.name().startsWith("40m")));
        assertTrue(get("구닥다리 권총").realName() && !get("구닥다리 권총").line().contains("※"));
        assertTrue(Weapons.find(all, "없는무기", null, 0).isEmpty());
    }

    @Test public void sortsAndExplainsEveryWeapon() {
        var d = Weapons.find(all, "", null, Weapons.BY_DPS);
        for (int i = 1; i < d.size(); i++) assertTrue(d.get(i - 1).dps() >= d.get(i).dps());
        assertEquals(0, Weapons.find(all, "", null, Weapons.BY_ENERGY).get(0).energy(), 0);
        for (var w : all) {
            String s = Weapons.detail(w, all) + w.line();
            assertFalse(w.name(), s.contains("NaN") || s.contains("Infinity") || s.contains(String.valueOf(Long.MAX_VALUE)));
        }
    }
}
