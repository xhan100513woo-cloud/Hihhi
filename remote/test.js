"use strict";
// 시그널링 서버 테스트: node test.js
const assert = require("assert");
const WebSocket = require("ws");
const { server } = require("./server");

function client(port) {
  return new Promise((resolve) => {
    const ws = new WebSocket(`ws://localhost:${port}/ws`);
    const inbox = [], waiters = [];
    ws.on("message", (raw) => {
      const m = JSON.parse(raw);
      const w = waiters.findIndex((x) => x.type === m.type);
      if (w >= 0) waiters.splice(w, 1)[0].resolve(m); else inbox.push(m);
    });
    const c = {
      ws,
      send: (m) => ws.send(JSON.stringify(m)),
      next: (type) => new Promise((res, rej) => {
        const i = inbox.findIndex((x) => x.type === type);
        if (i >= 0) return res(inbox.splice(i, 1)[0]);
        waiters.push({ type, resolve: res });
        setTimeout(() => rej(new Error(`timeout waiting for ${type}`)), 2000);
      }),
    };
    c.next("hello").then((m) => { c.id = m.id; resolve(c); });
  });
}

(async () => {
  await new Promise((r) => server.listen(0, r));
  const port = server.address().port;
  const host = await client(port), viewer = await client(port), other = await client(port);

  assert.match(host.id, /^[\w-]{16}$/);
  assert.notStrictEqual(host.id, viewer.id);

  viewer.send({ type: "request", to: "nobody-here" });
  assert.match((await viewer.next("error")).text, /없어요/);

  viewer.send({ type: "request", to: viewer.id });
  assert.match((await viewer.next("error")).text, /내가 만든 링크/);

  // 거절
  viewer.send({ type: "request", to: host.id, name: "테스터" });
  await viewer.next("waiting");
  const req = await host.next("request");
  assert.strictEqual(req.from, viewer.id);
  assert.strictEqual(req.name, "테스터");
  host.send({ type: "reject", to: viewer.id });
  await viewer.next("rejected");

  // 짝이 아닌 사람에게는 offer 가 중계되지 않음
  other.send({ type: "offer", data: { x: 1 } });

  // 수락 → 중계
  viewer.send({ type: "request", to: host.id });
  await host.next("request");
  host.send({ type: "accept", to: viewer.id, name: "호스트" });
  const acc = await viewer.next("accepted");
  assert.strictEqual(acc.from, host.id);
  assert.strictEqual(acc.name, "호스트");

  // 연결 중인 사람에게 다른 요청
  other.send({ type: "request", to: host.id });
  assert.match((await other.next("error")).text, /이미/);

  host.send({ type: "offer", data: { sdp: "o" } });
  assert.deepStrictEqual((await viewer.next("offer")).data, { sdp: "o" });
  viewer.send({ type: "answer", data: { sdp: "a" } });
  assert.deepStrictEqual((await host.next("answer")).data, { sdp: "a" });
  viewer.send({ type: "ice", data: { c: 1 } });
  assert.deepStrictEqual((await host.next("ice")).data, { c: 1 });

  // 끊기면 상대에게 알림
  viewer.ws.close();
  await host.next("hangup");

  // 끊긴 뒤에는 다시 요청 받을 수 있음
  other.send({ type: "request", to: host.id });
  await host.next("request");

  // 비밀번호 전달 + 안내 문구
  const pwHost = await client(port), pwViewer = await client(port);
  pwViewer.send({ type: "request", to: pwHost.id, name: "v", pw: "1234" });
  assert.strictEqual((await pwHost.next("request")).pw, "1234");
  pwHost.send({ type: "notice", to: pwViewer.id, text: "비밀번호가 틀렸어요" });
  assert.strictEqual((await pwViewer.next("notice")).text, "비밀번호가 틀렸어요");
  other.send({ type: "notice", to: pwViewer.id, text: "spoof" }); // 요청 대상이 아니면 전달 안 됨

  // 고정 링크: 같은 key 로 다시 붙으면 같은 id, 다른 key 면 새 id
  const fixed = "Fixed_Link_ID_123456", key = "secret-key-abcdefghij";
  const withId = (k) => new Promise((resolve) => {
    const w = new WebSocket(`ws://localhost:${port}/ws?id=${fixed}&key=${k}`);
    w.on("message", (raw) => { const m = JSON.parse(raw); if (m.type === "hello") resolve({ w, id: m.id }); });
  });
  const a1 = await withId(key);
  assert.strictEqual(a1.id, fixed);
  const thief = await withId("other-key-zzzzzzzzzzzz");
  assert.notStrictEqual(thief.id, fixed);
  const a2 = await withId(key); // 앱 재연결
  assert.strictEqual(a2.id, fixed);
  await new Promise((r) => (a1.w.readyState === 3 ? r() : a1.w.on("close", r)));
  const v2 = await client(port);
  v2.send({ type: "request", to: fixed });
  const got = await new Promise((r) => a2.w.on("message", (raw) => { const m = JSON.parse(raw); if (m.type === "request") r(m); }));
  assert.strictEqual(got.from, v2.id);
  a1.w.close(); thief.w.close();

  // 정적 파일 + 경로 탈출 차단
  const get = (p) => new Promise((r) => require("http").get({ port, path: p }, (res) => r(res.statusCode)));
  assert.strictEqual(await get("/"), 200);
  assert.strictEqual(await get("/app.js"), 200);
  assert.notStrictEqual(await get("/../server.js"), 200);
  assert.notStrictEqual(await get("/%2e%2e/server.js"), 200);

  // 도우미 스크립트에 사이트 주소가 들어가는지 + 이상한 Host 거부
  const fetchText = (p, headers) => new Promise((r) => require("http").get({ port, path: p, headers }, (res) => {
    let b = ""; res.on("data", (d) => (b += d)); res.on("end", () => r({ status: res.statusCode, body: b }));
  }));
  const bat = await fetchText("/download/start-windows.bat", { Host: "remote.example.com", "X-Forwarded-Proto": "https" });
  assert.strictEqual(bat.status, 200);
  assert.ok(bat.body.includes('set "SITE=https://remote.example.com"'));
  assert.ok(!bat.body.includes("__SITE__"));
  assert.ok(/\r\n/.test(bat.body) && !/[^\r]\n/.test(bat.body));
  const sh = await fetchText("/download/start.sh", { Host: "localhost:8080" });
  assert.ok(sh.body.includes('SITE="http://localhost:8080"'));
  assert.strictEqual((await fetchText("/download/start.sh", { Host: 'evil";rm -rf ~;"' })).status, 400);
  assert.strictEqual((await fetchText("/download/agent.py")).status, 200);

  console.log("모든 테스트 통과");
  process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });
