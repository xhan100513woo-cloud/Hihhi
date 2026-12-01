/**
 * 메신저봇R - 2호점 링크 홍보 봇 (레거시 API, 좌표봇과 별도)
 *
 * - 방 이름과 상관없이, 봇에 알림이 오는 곳이면 어디서든 동작
 * - 5시간에 한 번만 보냄 (5시간이 안 지났으면 절대 안 보냄)
 * - 5시간이 지난 뒤 누군가 처음 채팅을 칠 때 그 방에 답장으로 올림
 * - 마지막으로 보낸 시각을 파일에 저장 → 재컴파일·재부팅해도 5시간 규칙 유지
 */

var AD_TEXT = "2호점입니다. 많은 참여 부탁드립니다! https://open.kakao.com/o/pj2Ch1Ei";
var AD_EVERY = 5 * 60 * 60 * 1000;   // 5시간
var SAVE_PATH = "/sdcard/msgbot/openlink.json";

var lastSent = load();   // 마지막으로 보낸 시각 (0 이면 아직 안 보냄)

function load() {
  try {
    var raw = FileStream.read(SAVE_PATH);
    if (raw) return Number(JSON.parse(raw).last) || 0;
  } catch (e) {
    Log.e("링크봇 불러오기 실패: " + e);
  }
  return 0;
}

function save() {
  try {
    FileStream.write(SAVE_PATH, JSON.stringify({ last: lastSent }));
  } catch (e) {
    Log.e("링크봇 저장 실패: " + e);
  }
}

function response(room, msg, sender, isGroupChat, replier, imageDB, packageName) {
  var now = Date.now();
  if (lastSent && now - lastSent < AD_EVERY) return;   // 5시간 안 됐으면 안 보냄

  replier.reply(AD_TEXT);
  lastSent = now;
  save();
}
