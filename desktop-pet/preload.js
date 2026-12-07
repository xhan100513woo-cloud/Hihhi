const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("pet", {
  ignoreMouse: (ignore) => ipcRenderer.send("pet:ignore-mouse", ignore),
  setBusy: (value) => ipcRenderer.send("pet:busy", value),
  move: (x, y) => ipcRenderer.send("pet:move", { x, y }),
  getPosition: () => ipcRenderer.invoke("pet:get-position"),
  chat: (text) => ipcRenderer.send("pet:chat", text),
  reset: () => ipcRenderer.send("pet:reset"),
  quit: () => ipcRenderer.send("pet:quit"),
  onDelta: (fn) => ipcRenderer.on("pet:chat-delta", (_e, d) => fn(d)),
  onDone: (fn) => ipcRenderer.on("pet:chat-done", (_e, d) => fn(d)),
  onWalk: (fn) => ipcRenderer.on("pet:walk", (_e, d) => fn(d)),
});
