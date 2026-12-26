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
  const elements = new Map(Array.from(html.matchAll(/\bid="([^"]+)"/g), match=>[match[1],new Element()]));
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
  const window = new Element();
  window.setInterval=fn=>window.tick=fn;
  window.setTimeout=fn=>window.retry=fn;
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
  return { elements, storage, window };
}

test("guest joins the host and sends only a selected cell", () => {
  const { elements, storage } = createClient();
  elements.get("name").value = "Ada";
  elements.get("joinButton").dispatch("click");

  const socket = FakeWebSocket.instances.at(-1);
  assert.equal(socket.url, "ws://192.168.1.3:8080/ws?key=ABC234");
  assert.equal(elements.get("join").classList.contains("hidden"), true);
  socket.open();
  assert.deepEqual(socket.sent[0], {
    type: "join", name: "Ada", avatar: 0, id: "", profileToken: "", seq: 1,
  });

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
  assert.deepEqual(socket.sent.at(-1), { type: "move", cell: 4, seq: 4 });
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
  assert.doesNotMatch(clientSource, /fetch\(["']\/catalog\.json|fetch\(["']\/packs\/[^"']+\.json/);
  assert.doesNotThrow(() => new Function(clientSource));
});

test("card duel sends draw and throw intents, and shows cards only at reveal", () => {
  const { elements } = createClient();
  elements.get("name").value = "Ada";
  elements.get("joinButton").dispatch("click");
  const socket = FakeWebSocket.instances.at(-1);
  socket.open();
  socket.receive({ type: "welcome", id: "player-a" });
  const players = [
    { id: "player-a", name: "Ada", avatar: 0, score: 0, online: true, symbol: "X" },
    { id: "player-b", name: "Kai", avatar: 1, score: 0, online: true, symbol: "O" },
  ];
  const game = {
    type: "cards", started: true, over: false, paused: false, round: 1, rounds: 5,
    poolPackName: "Multiverso", poolCardCount: 300, catalogHash: "hash",
    drawn: [false, false], thrown: [false, false],
  };
  socket.receive({ type: "state", notice: "Ronda activa", players, game });
  assert.equal(elements.get("cardsControls").classList.contains("hidden"), false);
  elements.get("drawButton").dispatch("click");
  assert.deepEqual(socket.sent.at(-1), { type: "draw", seq: 4 });

  const card = { name: "Personaje", rarity: "rara", attack: 250, defense: 120,
    power: "doble", franchise: "Saga", metadataLicense: "CC0-1.0",
    imageLicense: "not-provided", art: "" };
  socket.receive({ type: "private_card", round: 1, card });
  game.drawn = [true, false];
  socket.receive({ type: "state", notice: "Lanza tu carta", players, game });
  assert.equal(elements.get("myCard").classList.contains("hidden"), false);
  assert.equal(elements.get("myCard").children[1].textContent, "Personaje");
  assert.equal(elements.get("throwButton").disabled, false);

  elements.get("zoomBattle").dispatch("click");
  assert.ok(elements.get("chooseFace").classes.has("hidden"));
  assert.equal(elements.get("fullCard").children[1].textContent,"Personaje");
  elements.get("closeViewer").dispatch("click");
  elements.get("throwButton").dispatch("click");
  assert.deepEqual(socket.sent.at(-1), { type: "throw", seq: 5 });
  game.thrown = [true, false];
  socket.receive({ type: "state", notice: "Esperando al rival", players, game });
  assert.equal(elements.get("revealedCards").classList.contains("hidden"), true);

  socket.receive({
    type: "reveal", round: 1, first: card, second: { ...card, name: "Rival" },
    firstScore: 500, secondScore: 120, firstPoints: 100, secondPoints: 0,
  });
  assert.equal(elements.get("revealedCards").classList.contains("hidden"), false);
  assert.equal(elements.get("revealedCards").children.length, 2);
  assert.match(elements.get("battleLog").children[0].textContent,/Ganaste la ronda|La ronda fue para el rival|Empate/);
  assert.match(elements.get("revealedCards").children[0].children[5].textContent,
    /Puntuación del duelo: 500 · puntos: 100/);
  elements.get("revealedCards").children[1].children.at(-1).dispatch("click");
  assert.equal(elements.get("fullCard").children[1].textContent,"Rival");
  elements.get("nextFace").dispatch("click");
  assert.equal(elements.get("fullCard").children[1].textContent,"Personaje");
});

test("collection view requests a bounded page and renders server-owned profile data", () => {
  const { elements } = createClient();
  elements.get("name").value = "Mia";
  elements.get("joinButton").dispatch("click");
  const socket = FakeWebSocket.instances.at(-1);
  socket.open();
  socket.receive({ type: "welcome", id: "player-profile-123456" });
  assert.deepEqual(socket.sent[1], {
    type: "collection_page", query: "", pack: "", status: "owned",
    offset: 0, limit: 30, seq: 2,
  });
  socket.receive({ type: "profile_update", profile: {
    level: 2, uniqueCards: 30, catalogSize: 10352, completion: 0,
    coins: 300, dust: 0, xp: 500, dailyAvailable: true,
  }});
  socket.receive({ type: "collection_page", offset: 0, hasMore: true, profile: {
    level: 2, uniqueCards: 30, catalogSize: 10352, completion: 0,
    coins: 300, dust: 0, xp: 500, dailyAvailable: true,
  }, cards: [{
    id: "WQ42", name: "Example Hero", rarity: "rara", franchise: "Example",
    attack: 240, defense: 120, power: "escudo", owned: true, quantity: 1,
    favorite: false, variant: "normal",
  }] });
  assert.equal(elements.get("profileCoins").textContent, "300");
  assert.equal(elements.get("collectionList").children.length, 1);
  assert.equal(elements.get("collectionList").children[0].children[0].textContent,
    "Example Hero");
});

test("every fixed control exists exactly once in the shipped HTML",()=>{
  const ids=Array.from(html.matchAll(/\bid="([^"]+)"/g),m=>m[1]);
  assert.equal(new Set(ids).size,ids.length);
  for(const [,id] of clientSource.matchAll(/\$\("([^"]+)"\)/g)) assert.ok(ids.includes(id),id);
});

test("starter deck is saved then explicitly equipped before the host starts",()=>{
  const {elements:e}=createClient();
  e.get("name").value="Sol";
  e.get("joinButton").dispatch("click");
  const ws=FakeWebSocket.instances.at(-1);
  ws.open();
  ws.receive({type:"welcome",id:"a",host:true,room:"ABC234"});
  ws.receive({type:"decks",decks:[]});
  assert.equal(e.get("startBattle").disabled,true);
  e.get("quick").dispatch("click");
  assert.equal(ws.sent.at(-1).type,"auto_deck");
  const cards=Array.from({length:10},(_,i)=>"WQ"+(i+1));
  ws.receive({type:"deck_suggestion",cards});
  const save=ws.sent.at(-1);
  assert.equal(save.type,"save_deck");
  assert.deepEqual(save.cards,cards);
  const deck={id:save.deckId,name:save.name,cards};
  ws.receive({type:"decks",decks:[deck]});
  assert.equal(ws.sent.at(-1).type,"select_deck");
  ws.receive({type:"decks",decks:[deck],selected:deck.id});
  ws.receive({type:"state",players:["a","b"].map(id=>({id,online:true,deckSelected:true})),game:{started:false}});
  assert.equal(e.get("startBattle").disabled,false);
  e.get("startBattle").dispatch("click");
  assert.equal(ws.sent.at(-1).mode,"cards-deck");
  assert.equal(ws.sent.at(-1).type,"host_start");
  e.get("toDecks").dispatch("click");
  assert.equal(e.get("builder").classList.contains("hidden"),false);
  e.get("picks").children[0].dispatch("click");
  assert.equal(e.get("picks").children.length,9);
});

test("practice lobby offers training with Nova and explains the shuffled deck",()=>{
  const {elements:e}=createClient();
  e.get("name").value="Luz";
  e.get("joinButton").dispatch("click");
  const ws=FakeWebSocket.instances.at(-1);
  ws.open();
  ws.receive({type:"welcome",id:"a",host:true,room:"ABC234"});
  ws.receive({type:"decks",decks:[{id:"d",name:"Mi mazo",cards:[]}],selected:"d"});
  ws.receive({type:"state",players:["a","training"].map(id=>({id,online:true,deckSelected:true})),game:{practice:true,started:false}});
  assert.equal(e.get("startBattle").disabled,false);
  assert.match(e.get("startBattle").textContent,/Nova/);
  assert.match(e.get("gameHelp").textContent,/barajada/);
  assert.match(e.get("connection").textContent,/Individual/);
});

test("gallery pages include missing cards and switching back restores ownership filtering",()=>{
  const {elements:e}=createClient();
  e.get("name").value="Luz";
  e.get("joinButton").dispatch("click");
  const ws=FakeWebSocket.instances.at(-1);
  ws.open();
  ws.receive({type:"welcome",id:"a"});
  e.get("toGallery").dispatch("click");
  assert.equal(ws.sent.at(-1).status,"all");
  ws.receive({type:"collection_page",total:10845,offset:0,hasMore:true,cards:[
    {id:"ARK0001",name:"Allosaurus",rarity:"comun",attack:125,defense:88,owned:false}
  ]});
  assert.equal(e.get("collectionPageLabel").textContent,"1 / 362");
  e.get("collectionList").children[0].children[0].dispatch("click");
  assert.equal(e.get("fullCard").children[1].textContent,"Allosaurus");
  e.get("jump").value="362";
  e.get("jump").dispatch("change");
  assert.equal(ws.sent.at(-1).offset,10830);
  e.get("toAlbum").dispatch("click");
  assert.equal(ws.sent.at(-1).status,"owned");
  assert.equal(ws.sent.at(-1).offset,0);
});

test("three crowns starts without deck ownership and displays the authoritative tally",()=>{
  const {elements:e}=createClient();
  e.get("name").value="Pau";
  e.get("joinButton").dispatch("click");
  const ws=FakeWebSocket.instances.at(-1);
  ws.open();
  ws.receive({type:"welcome",id:"a",host:true});
  const players=[{id:"a",online:true,symbol:"X"},{id:"b",online:true,symbol:"O"}];
  ws.receive({type:"state",players,game:{started:false}});
  e.get("randomMode").value="cards-crowns";
  e.get("randomMode").dispatch("change");
  assert.equal(e.get("startBattle").disabled,false);
  e.get("startBattle").dispatch("click");
  assert.equal(ws.sent.at(-1).mode,"cards-crowns");
  ws.receive({type:"state",players,game:{type:"cards-crowns",started:true,round:7,crowns:[3,2],winner:"a",over:true}});
  assert.equal(e.get("round").textContent,"Coronas · 3 – 2");
  assert.match(e.get("notice").textContent,/ganado/);
});

test("private hand allows a single swipe with match, round and slot, never client stats",()=>{
  const {elements:e}=createClient();
  e.get("name").value="Luz";
  e.get("joinButton").dispatch("click");
  const ws=FakeWebSocket.instances.at(-1);
  ws.open();
  ws.receive({type:"welcome",id:"a"});
  const players=[{id:"a",symbol:"X",online:true},{id:"b",symbol:"O",online:true}];
  const game={type:"cards-deck",match:8,round:2,handMode:true,started:true,drawn:[true,true],thrown:[false,false]};
  ws.receive({type:"state",players,game});
  const cards=Array.from({length:5},(_,i)=>({id:"WQ"+i,name:"Carta "+i,attack:222,defense:55,power:"azar"}));
  ws.receive({type:"private_hand",match:8,round:1,cards,played:-1});
  assert.equal(e.get("fan").children.length,0);
  ws.receive({type:"private_hand",match:8,round:2,cards,played:-1});
  assert.equal(e.get("fan").children.length,5);
  assert.ok(e.get("arenaRoot").classes.has("combat"));
  e.get("zoomBattle").dispatch("click");
  assert.equal(e.get("fullCard").children[1].textContent,"Carta 0");
  e.get("prevFace").dispatch("click");
  assert.equal(e.get("fullCard").children[1].textContent,"Carta 4");
  e.get("chooseFace").dispatch("click");
  assert.match(e.get("chosen").textContent,/Carta 4/);
  assert.ok(e.get("viewer").classes.has("hidden"));
  assert.equal(ws.sent.filter(m=>m.type==="throw").length,0);
  const card=e.get("fan").children[3];
  card.dispatch("pointerdown",{clientY:320});
  card.dispatch("pointerup",{clientY:220});
  assert.match(e.get("battleLog").children[0].textContent,/Lanzada: Carta 3/);
  e.get("throwButton").dispatch("click");
  assert.deepEqual(ws.sent.at(-1),{type:"throw",slot:3,match:8,round:2,seq:4});
  assert.equal(ws.sent.filter(m=>m.type==="throw").length,1);
});

test("shop season is independent from the gallery filter",()=>{
  const {elements:e}=createClient();
  e.get("name").value="Luz";e.get("joinButton").dispatch("click");
  const ws=FakeWebSocket.instances.at(-1);ws.open();
  e.get("collectionPack").value="ark-creatures";
  e.get("shopSeason").value="duelora-original-fantasy";
  e.get("openPack").dispatch("click");
  assert.equal(ws.sent.at(-1).pack,"duelora-original-fantasy");
});

test("illustrated filter requests portraits and displays host art in the expanded card",()=>{
  const {elements:e}=createClient();
  e.get("name").value="Alba";e.get("joinButton").dispatch("click");
  const ws=FakeWebSocket.instances.at(-1);ws.open();
  ws.receive({type:"welcome",id:"a"});
  e.get("toGallery").dispatch("click");
  e.get("collectionStatus").value="illustrated";
  e.get("collectionStatus").dispatch("change");
  assert.equal(ws.sent.at(-1).status,"illustrated");
  ws.receive({type:"collection_page",total:450,offset:0,cards:[
    {id:"DL001",name:"Iria Kest",portrait:true,art:"/art/heroes/0",rarity:"comun",attack:176,defense:67,owned:false}
  ]});
  e.get("collectionList").children[0].children[0].dispatch("click");
  const card=e.get("fullCard");
  assert.equal(card.children[0].children[0].src,"/art/heroes/0?key=ABC234");
  assert.equal(card.children[1].textContent,"Iria Kest");
});

test("Prisma editions, favorites and rarity work across the full card viewer",()=>{
  const {elements:e}=createClient();
  e.get("name").value="Alba";e.get("joinButton").dispatch("click");
  const ws=FakeWebSocket.instances.at(-1);ws.open();
  ws.receive({type:"welcome",id:"a"});
  e.get("toGallery").dispatch("click");
  e.get("collectionStatus").value="favorites";
  e.get("rarityFilter").value="epica";e.get("rarityFilter").dispatch("change");
  assert.equal(ws.sent.at(-1).rarity,"epica");
  assert.equal(ws.sent.at(-1).status,"favorites");
  const cards=[0,13823].map((edition,i)=>({id:"WQ"+i,name:"Carta "+i,edition,art:"/art/guardians/"+edition%36,attack:150,defense:100,rarity:"epica",owned:true,favorite:true}));
  ws.receive({type:"collection_page",total:2,offset:0,cards});
  e.get("collectionList").children[0].children[0].dispatch("click");
  assert.match(e.get("fullCard").children[5].textContent,/00001/);
  e.get("nextFace").dispatch("click");
  assert.match(e.get("fullCard").children[5].textContent,/13824/);
  e.get("prevFace").dispatch("click");
  assert.equal(e.get("fullCard").children[1].textContent,"Carta 0");
});

test("restoring a cached page resumes the same player and ignores stale sockets",()=>{
  const {elements,window}=createClient();
  elements.get("name").value="Ada";
  elements.get("joinButton").dispatch("click");
  const old=FakeWebSocket.instances.at(-1);
  old.open();
  old.receive({type:"welcome",id:"a",profileToken:"token"});
  window.dispatch("pagehide");
  window.dispatch("pageshow");
  const fresh=FakeWebSocket.instances.at(-1);
  assert.notEqual(fresh,old);
  fresh.open();
  assert.equal(fresh.sent[0].profileToken,"token");
  old.receive({type:"pong",clientTime:0});
  assert.ok(!elements.get("connection").textContent.includes("ms"));
  fresh.close();
  const retry=window.retry;
  window.dispatch("online");
  const current=FakeWebSocket.instances.at(-1);
  retry();
  assert.equal(FakeWebSocket.instances.at(-1),current);
});

test("disconnection keeps the unsent card visible",()=>{
  const {elements:e}=createClient();
  e.get("name").value="Ada";
  e.get("joinButton").dispatch("click");
  const ws=FakeWebSocket.instances.at(-1);
  ws.open();
  ws.receive({type:"welcome",id:"a"});
  ws.receive({type:"state",players:[{id:"a",name:"Ada",avatar:0,online:true,symbol:"X"}],game:{
    type:"cards",started:true,round:1,rounds:5,drawn:[true,false],thrown:[false,false]}});
  ws.receive({type:"private_card",round:1,card:{name:"Sol",rarity:"rara",attack:1,defense:2,power:"doble"}});
  ws.receive({type:"state",players:[{id:"a",name:"Ada",avatar:0,online:true,symbol:"X"}],game:{type:"cards",started:true,round:1,rounds:5,drawn:[true,false],thrown:[false,false]}});
  ws.close();
  e.get("throwButton").dispatch("click");
  assert.match(e.get("notice").textContent,/conexión/);
  assert.ok(!e.get("myCard").classes.has("hidden"));
});
