# 소울나이트 코치 (안드로이드)

소울나이트를 하는 동안 화면을 읽고, 공략을 게임 위에 바로 띄워 주는 앱입니다. 안드로이드 8.0 이상.

## 쓰는 법
1. APK를 설치하고 앱을 엽니다. ("출처를 알 수 없는 앱" 허용이 필요합니다)
2. **코치 켜기**를 누르고 "다른 앱 위에 표시"와 화면 공유를 허용합니다.
3. 소울나이트를 켭니다. 게임 언어는 한국어여야 합니다.

동그란 버튼: 누르면 바로 분석하고 읽은 글자를 보여 줌, 길게 누르면 자동 분석 켜기/끄기, 끌면 이동.
공략 창은 터치를 통과시키므로 게임 조작을 막지 않습니다.

## 분석 방식
**무료 (기본)**: 키와 요금이 필요 없습니다. 폰 안에서 화면의 글자를 읽어(Google ML Kit) 앱에 든 규칙과 맞춥니다. 화면은 밖으로 전송되지 않습니다.
- 체력·방어구·에너지가 부족할 때 경고
- 화면에 적힌 버프 설명을 읽고 주무기에 맞춰 추천
- 보스 이름이 보이면 대처법을 띄우고 2분 동안 기억 (목록은 `Bosses.java`, 앱에서도 볼 수 있음)
- 직접 적은 메모(`낱말: 조언`)의 낱말이 보이면 그 조언을 표시
- 글자가 없는 장면, 적의 움직임, 탄막은 알아보지 못합니다

**AI (선택, 유료)**: [Claude API](https://platform.claude.com) 키를 넣으면 그림까지 보고 조언합니다. 켜져 있는 동안 화면이 Anthropic 서버로 전송됩니다.

공략은 틀릴 수 있습니다. 비공식 팬 제작 앱입니다. 무료 규칙은 `Guide.java` 에서 고칠 수 있습니다.

## 빌드
JDK 17 이상, Android SDK 35, Gradle 8.13 이상이 필요합니다.
```
gradle testDebugUnitTest assembleDebug
```
가짜 서버로 시험하려면 `-PbaseUrl=http://10.0.2.2:8787` 을 붙입니다 (디버그 빌드 전용).

## 보스 공략 출처
플레이어가 쓴 글이라 버전에 따라 다를 수 있습니다. 한국어로 요약했습니다.
- [TapTap: 거의 모든 보스 평가 (2025-10)](https://www.taptap.cn/moment/728551354510869764)
- [4399: 보스 도감과 공략 (2017)](https://news.4399.com/lhqs/xinde/m/767233.html)
- [Gamersky: 숲·설원 보스 (2018)](https://www.gamersky.com/handbook/201808/1086957_3.shtml)
- [TapTap: 망령왕](https://www.taptap.cn/moment/15226318090143739), [3DM: 머리없는 기사](https://shouyou.3dmgame.com/gl/147056.html), [3DM: 퀸](https://shouyou.3dmgame.com/gl/403114.html)
- [3DM: 무한 암흑 군주](https://shouyou.3dmgame.com/gl/253379.html), [3DM: 아누비스](https://shouyou.3dmgame.com/gl/147073.html), [18183: 아기 드래곤 형제](https://m.18183.com/yqqs/201808/1154154.html)
- [3DM: 부활절 토끼](https://shouyou.3dmgame.com/gl/162657.html), [ali213: 감시자](https://m.ali213.net/news/gl2208/888273.html)
- [TapTap: 거대 암흑 게](https://www.taptap.cn/moment/178115794717115574), [TapTap: 안개의 마녀](https://www.taptap.cn/moment/736265679375695949), [샤오미: 외계인 우주 모함](https://game.xiaomi.com/viewpoint/1398940959_1659387858456_100)
- 진정한 공허, 에어벤더, 외계 침략자, 그림자 대암흑기사, 나무 마왕, TV 폭군, 허세 부리는 프로듀서는 본문을 열지 못해 검색 요약만 보고 썼습니다. 숲의 악몽은 공략을 찾지 못했습니다.
- 보스 이름과 지역은 나무위키 "소울 나이트/보스" 목차를 따랐습니다.
- 밤의 방랑자(Night Wanderer)는 본문이 아니라 검색 요약으로 확인했습니다.

## 무기 피해량 자료
- 무기 숫자: [모에걸백과 元气骑士/武器装备总汇](https://zh.moegirl.org.cn/元气骑士/武器装备总汇) (2026-12-26 판, [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/)). `app/src/main/assets/weapons.tsv`는 이 표를 한국어로 옮기고 계산에 맞게 고친 것이며 같은 조건을 따릅니다.
- 초당 공격 횟수: [시유 측정](https://www.shiyouhome.com/yqqs/gonglue/319.html) (1.2.2 버전). 잰 값이 없는 무기는 속도 등급별 측정 평균으로 추정합니다.
- 초당 피해 = 한 발 피해 × 발수 × 치명타 평균 × 초당 횟수. 모두 맞았을 때의 값입니다.
- 한국어 이름: [시구이 무기도감](https://blog.naver.com/sigooi/221165369906), 카마쿤 무기 조합 [1탄](https://blog.naver.com/82080510/222116803381)·[2탄](https://blog.naver.com/82080510/222117886219), [gojo 빨강무기](https://blog.naver.com/jiseungu73/223131528811), [FEVER 업데이트 정리](https://blog.naver.com/alclsrhfahr/223851092015), [노바위키](https://novawiki.app/Soul_Knight), 소울나이트 네이버 카페 글의 검색 요약([조합법](https://cafe.naver.com/soulknightcafe12/39170), [신규 무기 정리](https://cafe.naver.com/soulknightcafe12/35586), [융합 용광로 기록](https://cafe.naver.com/soulknightcafe12/77880), [우물 기록](https://cafe.naver.com/soulknightcafe12/78610), [무기 이야기](https://cafe.naver.com/soulknightcafe12/79162), [신비한 무기 티어](https://cafe.naver.com/soulknightcafe12/79699), [낚시 무기](https://cafe.naver.com/soulknightcafe12/60009)). 확인하지 못한 이름은 뜻을 옮긴 것이며 앱에 ※로 표시합니다.
