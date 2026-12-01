/**
 * 메신저봇R - 오픈채팅 링크 자동 게시 봇 (레거시 API)
 *
 * - 5시간마다 AD_TEXT 를 방에 올림
 * - 카톡 봇은 알림이 와야 말할 수 있어서, 5시간이 지난 뒤
 *   누군가 처음 채팅을 칠 때 올라감
 * - 마지막 게시 시각을 파일에 저장 (재컴파일·재부팅해도 주기 유지)
 */

var AD_TEXT = "https://open.kakao.com/o/pj2Ch1Ei";
var AD_EVERY = 5 * 60 * 60 * 1000;   // 5시간
var AD_PATH = "/sdcard/msgbot/adtime.json";

// 알림에 방 이름 대신 보낸 사람 이름이 들어오면 이 이름 하나로 묶음
var DEFAULT_ROOM = "우리방";

var adTime = load();                 // { 방이름: 마지막으로 올린 시각 }

function load() {
  try {
    var raw = FileStream.read(AD_PATH);
    if (raw) return JSON.parse(raw);
  } catch (e) {
    Log.e("링크 시간 불러오기 실패: " + e);
  }
  return {};
}

function save() {
  try {
    FileStream.write(AD_PATH, JSON.stringify(adTime));
  } catch (e) {
    Log.e("링크 시간 저장 실패: " + e);
  }
}

function response(room, msg, sender, isGroupChat, replier, imageDB, packageName) {
  if (!room || room == sender) room = DEFAULT_ROOM;
  var now = Date.now();

  if (!adTime[room]) {               // 처음 켰을 때는 지금부터 5시간 뒤에 첫 게시
    adTime[room] = now;
    save();
    return;
  }

  if (now - adTime[room] >= AD_EVERY) {
    replier.reply(AD_TEXT);
    adTime[room] = now;
    save();
  }
}
