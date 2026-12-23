import test from "node:test";
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import vm from "node:vm";

const html = await readFile(new URL("../assets/index.html", import.meta.url), "utf8");
const clientSource = html.match(/<script>([\s\S]*?)<\/script>/)?.[1];
assert.ok(clientSource, "the guest app is embedded in the offline HTML page");

class Element {
  constructor() {
    this.children = [];
    this.listeners = {};
    this.classes = new Set();
    this.classList = {
      add: value => this.classes.add(value),
      remove: value => this.classes.delete(value),
      toggle: (value, force) => {
        const enabled = force ?? !this.classes.has(value);
        if (enabled) this.classes.add(value);
        else this.classes.delete(value);
        return enabled;
      },
      contains: value => this.classes.has(value),
    };
  }
  addEventListener(type, callback) { this.listeners[type] = callback; }
  dispatch(type, event = {}) { this.listeners[type]?.(event); }
  append(...elements) { this.children.push(...elements); }
  appendChild(element) { this.children.push(element); return element; }
  replaceChildren(...elements) { this.children = elements; }
  setAttribute() {}
  focus() {}
  querySelectorAll(selector) { return selector === ".cell" ? this.children : []; }
}

class FakeWebSocket {
  static OPEN = 1;
  static instances = [];
  constructor(url) {
    this.url = url;
    this.readyState = 0;
    this.listeners = {};
    this.sent = [];
    FakeWebSocket.instances.push(this);
  }
  addEventListener(type, callback) { this.listeners[type] = callback; }
  open() { this.readyState = FakeWebSocket.OPEN; this.listeners.open(); }
  receive(value) { this.listeners.message({ data: JSON.stringify(value) }); }
  send(value) { this.sent.push(JSON.parse(value)); }
  close() { this.readyState = 3; this.listeners.close(); }
}

function createClient() {
  const elements = new Map(["avatars", "board", "name", "joinButton", "joinError",
    "join", "room", "gameCard", "connection", "connectionDot", "roster", "scoreline",
    "round", "notice"].map(id => [id, new Element()]));
  const storage = new Map();
  const document = {
    getElementById: id => elements.get(id),
    createElement: () => new Element(),
    querySelectorAll(selector) {
      if (selector === ".avatar") return elements.get("avatars").children;
      if (selector === ".cell") return elements.get("board").children;
      return [];
    },
  };
  const window = { addEventListener() {}, setInterval() {}, setTimeout() {} };
  const context = {
    document,
    window,
    location: { host: "192.168.1.3:8080", search: "?key=ABC234" },
    localStorage: {
      getItem: key => storage.get(key) ?? null,
      setItem: (key, value) => storage.set(key, String(value)),
    },
    WebSocket: FakeWebSocket,
    URLSearchParams,
    Date,
    Math,
  };
  vm.runInNewContext(clientSource, context);
  return { elements, storage };
}

test("guest joins the host and sends only a selected cell", () => {
  const { elements, storage } = createClient();
  elements.get("name").value = "Ada";
  elements.get("joinButton").dispatch("click");

  const socket = FakeWebSocket.instances.at(-1);
  assert.equal(socket.url, "ws://192.168.1.3:8080/ws?key=ABC234");
  assert.equal(elements.get("join").classList.contains("hidden"), true);
  socket.open();
  assert.deepEqual(socket.sent[0], { type: "join", name: "Ada", avatar: 0, id: "", seq: 1 });

  socket.receive({ type: "welcome", id: "player-a" });
  socket.receive({
    type: "state",
    notice: "Turno de Ada",
    players: [
      { id: "player-a", name: "Ada", avatar: 0, score: 0, online: true, symbol: "X" },
      { id: "player-b", name: "Kai", avatar: 1, score: 0, online: true, symbol: "O" },
    ],
    game: { started: true, over: false, paused: false, board: Array(9).fill(0),
      turn: "player-a", winner: null, round: 1 },
  });
  assert.equal(storage.get("duelora_player"), "player-a");
  assert.equal(elements.get("board").children.length, 9);
  assert.equal(elements.get("notice").textContent, "Turno de Ada");

  elements.get("board").children[4].dispatch("click");
  assert.deepEqual(socket.sent.at(-1), { type: "move", cell: 4, seq: 2 });
  socket.receive({
    type: "state",
    notice: "Turno de Kai",
    players: [
      { id: "player-a", name: "Ada", avatar: 0, score: 0, online: true, symbol: "X" },
      { id: "player-b", name: "Kai", avatar: 1, score: 0, online: true, symbol: "O" },
    ],
    game: { started: true, over: false, paused: false, board: [0,0,0,0,1,0,0,0,0],
      turn: "player-b", winner: null, round: 1 },
  });
  assert.equal(elements.get("board").children[4].textContent, "X");
  assert.equal(elements.get("board").children[4].disabled, true);
});

test("guest page is self-contained and has no remote asset dependencies", () => {
  assert.doesNotMatch(html, /<script[^>]+src=|<link[^>]+href=["']https?:|@import\s+url\(|url\(["']?https?:/i);
  assert.doesNotThrow(() => new Function(clientSource));
});
