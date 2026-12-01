/**
 * 메신저봇R - 2호점 링크 홍보 봇 (레거시 API, 좌표봇과 별도)
 *
 * - ROOMS 에 적은 방에만 AD_TEXT 를 올림
 * - 한 방에 5시간에 한 번만 (5시간이 안 지났으면 절대 안 보냄)
 * - 마지막으로 보낸 시각을 파일에 저장 → 재컴파일·재부팅해도 5시간 규칙 유지
 *
 * 보내는 방법 두 가지 (먼저 되는 쪽으로 한 번만 보냄)
 *  1) 1분마다 시간을 확인해서 5시간이 지났으면 Api.replyRoom 으로 바로 보냄
 *  2) 1)이 실패하면(봇이 켜진 뒤 그 방 알림을 아직 못 받은 경우)
 *     그 방에 누가 채팅을 칠 때 답장으로 보냄
 */

// ▼ 여기에 방 이름을 넣으세요. 방 이름의 일부만 적어도 됩니다. 여러 개면 쉼표로 추가.
var ROOMS = ["포고 레이드"];

var AD_TEXT = "2호점입니다. 많은 참여 부탁드립니다! https://open.kakao.com/o/pj2Ch1Ei";
var AD_EVERY = 5 * 60 * 60 * 1000;   // 5시간
var SAVE_PATH = "/sdcard/msgbot/openlink.json";

var state = load();   // { last: { 방이름: 마지막으로 보낸 시각 }, names: { 방이름: true } }

function load() {
  try {
    var raw = FileStream.read(SAVE_PATH);
    if (raw) {
      var s = JSON.parse(raw);
      if (!s.last) s.last = {};
      if (!s.names) s.names = {};
      return s;
    }
  } catch (e) {
    Log.e("링크봇 불러오기 실패: " + e);
  }
  return { last: {}, names: {} };
}

function save() {
  try {
    FileStream.write(SAVE_PATH, JSON.stringify(state));
  } catch (e) {
    Log.e("링크봇 저장 실패: " + e);
  }
}

// ROOMS 중 하나라도 방 이름에 들어 있으면 그 키워드를 돌려줌
function matchRoom(room) {
  if (!room) return null;
  for (var i = 0; i < ROOMS.length; i++) {
    if (String(room).indexOf(ROOMS[i]) != -1) return ROOMS[i];
  }
  return null;
}

// 5시간이 지났는지 (한 번도 안 보냈으면 바로 보낼 수 있음)
function isDue(key, now) {
  var last = state.last[key];
  return !last || now - last >= AD_EVERY;
}

function markSent(key, now) {
  state.last[key] = now;
  save();
}

// 1) 1분마다: 알고 있는 진짜 방 이름으로 직접 보내기
function tick() {
  var now = Date.now();
  for (var name in state.names) {
    var key = matchRoom(name);
    if (!key || !isDue(key, now)) continue;
    var ok = false;
    try { ok = Api.replyRoom(name, AD_TEXT); } catch (e) { ok = false; }
    if (ok) markSent(key, now);
  }
}

var timer = new java.lang.Thread(new java.lang.Runnable({
  run: function () {
    try {
      while (true) {
        tick();
        java.lang.Thread.sleep(60 * 1000);
      }
    } catch (e) {
      // 재컴파일하면 여기로 와서 종료
    }
  }
}));
timer.start();

// 2) 알림이 왔을 때: 진짜 방 이름을 기억하고, 때가 됐으면 답장으로 보내기
function response(room, msg, sender, isGroupChat, replier, imageDB, packageName) {
  var key = matchRoom(room);
  if (!key) return;

  if (!state.names[room]) {
    state.names[room] = true;
    save();
  }

  var now = Date.now();
  if (isDue(key, now)) {
    replier.reply(AD_TEXT);
    markSent(key, now);
  }
}

// 재컴파일 직전에 1분 타이머 정리 (안 하면 타이머가 겹침)
function onStartCompile() {
  try { timer.interrupt(); } catch (e) {}
}
