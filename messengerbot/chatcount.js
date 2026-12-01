/**
 * 메신저봇R - 채팅 횟수 봇 (레거시 API)
 *
 * - 방마다 따로 셈 (여러 방 지원)
 * - 하루가 지나도 초기화되지 않음 (파일에 누적 저장)
 * - /채팅      : 내 채팅 횟수
 * - /채팅순위  : 채팅 많은 순서 TOP 10
 * - /방확인    : 봇이 인식한 방 이름 확인
 * - /좌표      : 내 위치 10진법 좌표 링크 (Railway 서버의 /kloc 페이지)
 * - 5시간마다 AD_TEXT(오픈채팅 링크) 자동 게시
 *
 * 저장 위치: SAVE_PATH (봇을 재컴파일하거나 폰을 꺼도 유지됨)
 */

var SAVE_PATH = "/sdcard/msgbot/chatcount.json";
var SAVE_EVERY = 10;          // 메시지 10개마다 저장
var SAVE_INTERVAL = 60000;    // 또는 마지막 저장 후 60초가 지나면 저장

// 카톡 알림에서 방 이름 대신 보낸 사람 이름이 들어오는 경우가 있어요.
// 그럴 땐 방을 구분할 수 없으니 아래 이름 하나로 모아서 셉니다.
var DEFAULT_ROOM = "우리방";

// 좌표 페이지 주소 (Railway → Settings → Networking 의 도메인 + /kloc)
var LOC_ADDR = "hihhi-production.up.railway.app/kloc";

// 5시간마다 올릴 글
var AD_TEXT = "https://open.kakao.com/o/pj2Ch1Ei";
var AD_EVERY = 5 * 60 * 60 * 1000;   // 5시간
var AD_PATH = "/sdcard/msgbot/adtime.json";
var adTime = loadAdTime();           // { 방이름: 마지막으로 올린 시각 }

var data = load();            // { 방이름: { 보낸사람: 횟수 } }
migrate();
var unsaved = 0;
var lastSave = Date.now();

function load() {
  try {
    var raw = FileStream.read(SAVE_PATH);
    if (raw) return JSON.parse(raw);
  } catch (e) {
    Log.e("채팅횟수 불러오기 실패: " + e);
  }
  return {};
}

function save() {
  try {
    FileStream.write(SAVE_PATH, JSON.stringify(data));
    unsaved = 0;
    lastSave = Date.now();
  } catch (e) {
    Log.e("채팅횟수 저장 실패: " + e);
  }
}

// 예전 버전에서 '방이름 = 보낸사람' 으로 잘못 쌓인 기록을 DEFAULT_ROOM 으로 합침
function migrate() {
  var moved = false;
  for (var key in data) {
    var counts = data[key];
    var names = Object.keys(counts);
    if (key != DEFAULT_ROOM && names.length == 1 && names[0] == key) {
      if (!data[DEFAULT_ROOM]) data[DEFAULT_ROOM] = {};
      data[DEFAULT_ROOM][key] = (data[DEFAULT_ROOM][key] || 0) + counts[key];
      delete data[key];
      moved = true;
    }
  }
  if (moved) save();
}

// 방 이름이 제대로 들어왔는지 확인
function roomKey(room, sender, isGroupChat) {
  if (!room || room == sender) return DEFAULT_ROOM;
  return room;
}

function loadAdTime() {
  try {
    var raw = FileStream.read(AD_PATH);
    if (raw) return JSON.parse(raw);
  } catch (e) {
    Log.e("링크 시간 불러오기 실패: " + e);
  }
  return {};
}

// 카톡 봇은 받은 알림에만 답장할 수 있어서, 방에 채팅이 올라올 때
// 마지막 게시 후 5시간이 지났으면 그 자리에서 링크를 올림
function checkAd(room, replier) {
  var now = Date.now();
  if (!adTime[room]) {             // 처음 켰을 때는 지금부터 5시간 뒤에 첫 게시
    adTime[room] = now;
  } else if (now - adTime[room] >= AD_EVERY) {
    replier.reply(AD_TEXT);
    adTime[room] = now;
  } else {
    return;
  }
  try {
    FileStream.write(AD_PATH, JSON.stringify(adTime));
  } catch (e) {
    Log.e("링크 시간 저장 실패: " + e);
  }
}

function addCount(room, sender) {
  if (!data[room]) data[room] = {};
  data[room][sender] = (data[room][sender] || 0) + 1;
  unsaved++;
  if (unsaved >= SAVE_EVERY || Date.now() - lastSave >= SAVE_INTERVAL) save();
}

// 많이 친 순서로 정렬된 [이름, 횟수] 목록
function ranking(room) {
  var counts = data[room] || {};
  var list = [];
  for (var name in counts) list.push([name, counts[name]]);
  list.sort(function (a, b) { return b[1] - a[1]; });
  return list;
}

function fmt(n) {
  return String(n).replace(/\B(?=(\d{3})+(?!\d))/g, ",");
}

function response(room, msg, sender, isGroupChat, replier, imageDB, packageName) {
  var cmd = msg.trim();
  var rawRoom = room;
  room = roomKey(room, sender, isGroupChat);
  checkAd(room, replier);

  if (cmd == "/방확인") {
    replier.reply("알림 방이름: " + rawRoom + "\n집계 방: " + room + "\n보낸사람: " + sender + "\n단톡방: " + isGroupChat);
    return;
  }

  if (cmd == "/좌표") {
    // 이 방은 관리자 외 링크 열람이 막혀 있어서, 주소를 복사해 브라우저에 붙여넣게 안내
    replier.reply(
      "📍 내 위치 좌표 보는 법\n" +
      "━━━━━━━━━━━━\n" +
      "1. 아래 주소를 길게 눌러 복사\n" +
      "2. 크롬(인터넷) 주소창에 붙여넣기\n" +
      "3. [내 위치 가져오기] → 위치 허용\n" +
      "4. [카톡방에 보내기] 로 좌표 공유\n\n" +
      LOC_ADDR
    );
    return;
  }

  if (cmd == "/채팅") {
    var list = ranking(room);
    var mine = (data[room] && data[room][sender]) || 0;
    var rank = 0;
    for (var i = 0; i < list.length; i++) {
      if (list[i][0] == sender) { rank = i + 1; break; }
    }
    var total = 0;
    for (var j = 0; j < list.length; j++) total += list[j][1];

    replier.reply(
      "💬 " + sender + "님의 채팅량\n" +
      "━━━━━━━━━━━━\n" +
      "채팅 횟수: " + fmt(mine) + "회\n" +
      "방 순위: " + (rank ? rank + "위 / " + list.length + "명" : "기록 없음") + "\n" +
      "방 전체: " + fmt(total) + "회"
    );
    return;
  }

  if (cmd == "/채팅순위") {
    var top = ranking(room).slice(0, 10);
    if (top.length == 0) {
      replier.reply("아직 채팅 기록이 없어요.");
      return;
    }
    var lines = ["💯 " + room + " 채팅 순위 TOP 10", "━━━━━━━━━━━━"];
    for (var k = 0; k < top.length; k++) {
      lines.push((k + 1) + ". " + top[k][0] + " - " + fmt(top[k][1]) + "회");
    }
    replier.reply(lines.join("\n"));
    return;
  }

  // 명령어가 아닌 일반 채팅만 셈
  addCount(room, sender);
}

// 재컴파일/봇 끄기 직전에 저장
function onStartCompile() {
  save();
}
