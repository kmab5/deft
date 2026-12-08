"use strict";

/* Deft website. No dependencies, no network after load. Three layers:
   active (the page moves on its own), reactive (it answers pointer, scroll and stillness),
   interactive (a working reader, reading clock, calendar and shelf). */

const $ = id => document.getElementById(id);
const root = document.documentElement;
const store = {
  get(key, fallback) {
    try { const raw = localStorage.getItem(key); return raw === null ? fallback : JSON.parse(raw); } catch { return fallback; }
  },
  set(key, value) { try { localStorage.setItem(key, JSON.stringify(value)); } catch { /* Storage is optional. */ } }
};
const clamp = (value, low, high) => Math.min(high, Math.max(low, value));
const clock = ms => {
  const total = Math.floor(ms / 1000);
  const h = Math.floor(total / 3600);
  const m = Math.floor(total / 60) % 60;
  const s = String(total % 60).padStart(2, "0");
  return h ? h + ":" + String(m).padStart(2, "0") + ":" + s : m + ":" + s;
};

/* ---------- Motion preference and theme ---------- */

const reduced = matchMedia("(prefers-reduced-motion: reduce)");
const finePointer = matchMedia("(hover: hover) and (pointer: fine)");
let paused = store.get("deft-site-motion", "playing") === "paused";
const still = () => paused || reduced.matches;

function applyMotion() {
  root.dataset.still = String(still());
  const button = $("motion");
  button.hidden = reduced.matches;
  button.setAttribute("aria-pressed", String(paused));
  const label = paused ? "Resume motion" : "Pause motion";
  button.setAttribute("aria-label", label);
  button.title = label;
}
$("motion").addEventListener("click", () => {
  paused = !paused;
  store.set("deft-site-motion", paused ? "paused" : "playing");
  applyMotion();
});
reduced.addEventListener("change", applyMotion);

function applyTheme(theme) {
  root.dataset.theme = theme;
  const paper = theme === "paper";
  $("theme").setAttribute("aria-pressed", String(paper));
  $("theme").setAttribute("aria-label", paper ? "Use the Ink theme" : "Use the Paper theme");
  document.querySelector('meta[name="theme-color"]').content = paper ? "#f4f1ea" : "#0e0e11";
}
$("theme").addEventListener("click", () => {
  const next = root.dataset.theme === "paper" ? "ink" : "paper";
  store.set("deft-site-theme", next);
  applyTheme(next);
});
applyTheme(root.dataset.theme || "ink");

/* ---------- One animation loop ---------- */

const frames = new Set();
let lastFrame = performance.now();
function loop(now) {
  const dt = Math.min(.05, (now - lastFrame) / 1000);
  lastFrame = now;
  if (!still() && !document.hidden) for (const frame of frames) frame(now / 1000, dt);
  requestAnimationFrame(loop);
}
requestAnimationFrame(loop);

const visible = new Map();
const watcher = "IntersectionObserver" in window
  ? new IntersectionObserver(entries => { for (const entry of entries) visible.set(entry.target, entry.isIntersecting); }, { rootMargin: "80px" })
  : null;
function watch(element) { visible.set(element, true); if (watcher) watcher.observe(element); return element; }
const onScreen = element => visible.get(element) !== false;

/* ---------- The visit clock: counts like a Deft session ---------- */

const visit = {
  idleAfter: 10000, lastInput: performance.now(), lastTick: performance.now(),
  asleep: false, speaking: false, stopped: false, active: 0, idle: 0, sessions: 1,
  segments: [{ idle: false, ms: 0 }], wakeListeners: [],
  input() {
    this.lastInput = performance.now();
    if (!this.asleep) return;
    this.asleep = false;
    this.sessions += 1;
    this.segments.push({ idle: false, ms: 0 });
    root.dataset.asleep = "false";
    for (const listener of this.wakeListeners) listener();
  },
  tick() {
    const now = performance.now();
    const dt = now - this.lastTick;
    this.lastTick = now;
    if (document.hidden || dt > 2000 || this.stopped) { this.lastInput = now; return; }
    if (this.speaking) this.lastInput = now;
    const quiet = now - this.lastInput;
    if (!this.asleep && this.idleAfter && quiet >= this.idleAfter) {
      // As in the app, an idle pause takes back the time since the last interaction.
      const current = this.segments[this.segments.length - 1];
      const back = Math.min(current.ms, this.idleAfter);
      current.ms -= back;
      this.active -= back;
      this.idle += back;
      this.segments.push({ idle: true, ms: back });
      this.asleep = true;
      root.dataset.asleep = "true";
    }
    const current = this.segments[this.segments.length - 1];
    current.ms += dt;
    if (this.asleep) this.idle += dt; else this.active += dt;
    if (this.segments.length > 90) this.segments.splice(0, 2);
  }
};
root.dataset.asleep = "false";
for (const type of ["pointermove", "pointerdown", "keydown", "wheel", "touchstart", "scroll"]) {
  addEventListener(type, () => visit.input(), { passive: true, capture: true });
}

function setStopped(on) {
  visit.stopped = on;
  visit.lastInput = performance.now();
  root.dataset.stopped = String(on);
  const label = on ? "Start the clock" : "Stop the clock";
  for (const id of ["session-pause", "clock-pause"]) {
    $(id).setAttribute("aria-pressed", String(on));
    $(id).title = label;
  }
  $("session-pause").setAttribute("aria-label", label);
  $("clock-pause").lastElementChild.textContent = on ? "start the clock" : "stop the clock";
}
$("session-pause").addEventListener("click", () => setStopped(!visit.stopped));
$("clock-pause").addEventListener("click", () => setStopped(!visit.stopped));

/* ---------- Lamp: light that follows the pointer ---------- */

const lamp = $("lamp");
const pointer = { x: innerWidth / 2, y: innerHeight / 3, lx: innerWidth / 2, ly: innerHeight / 3, seen: false };
addEventListener("pointermove", event => {
  if (event.pointerType === "touch") return;
  pointer.x = event.clientX; pointer.y = event.clientY;
  if (!pointer.seen) { pointer.seen = true; pointer.lx = pointer.x; pointer.ly = pointer.y; root.classList.add("lit"); }
}, { passive: true });
frames.add((time, dt) => {
  if (!pointer.seen) return;
  const ease = 1 - Math.exp(-dt * 7);
  pointer.lx += (pointer.x - pointer.lx) * ease;
  pointer.ly += (pointer.y - pointer.ly) * ease;
  lamp.style.transform = "translate3d(" + pointer.lx.toFixed(1) + "px," + pointer.ly.toFixed(1) + "px,0)";
});

/* ---------- Headline: an unseen reader marks one word after another ---------- */

const cover = watch($("cover"));
const words = Array.from(document.querySelectorAll("#headline .word"));
const inks = ["var(--hl-purple)", "var(--hl-green)", "var(--hl-amber)", "var(--hl-gray)"];
let wordIndex = -1;
setInterval(() => {
  if (still() || visit.asleep || !onScreen(cover) || document.hidden) return;
  const previous = words[wordIndex];
  if (previous) {
    previous.classList.add("fading");
    previous.classList.remove("lit");
    setTimeout(() => previous.classList.remove("fading"), 600);
  }
  wordIndex = (wordIndex + 1) % words.length;
  const word = words[wordIndex];
  word.style.setProperty("--hl", inks[wordIndex % inks.length]);
  word.classList.add("lit");
}, 1500);

/* ---------- Sample books ---------- */

const books = [
  {
    title: "The Night Garden", author: "A Deft sample", cover: "garden.webp", chapter: "Through the gate",
    pages: [
      ["At dusk the little iron gate began to tick. Mara had always thought it was the latch cooling in the evening air. Tonight, with her ear against the metal, she could hear footsteps on the other side.", "She pushed it open. Every flower in the garden had turned toward the moon."],
      ["The path ended at a bench she had never seen before. On the seat lay a pair of gardening gloves, warm inside, and a packet of seeds. Someone had drawn a tiny constellation on the envelope.", "Above her, between the apple branches, there was a patch of sky with precisely that shape missing."],
      ["Mara pressed the first seed into the black earth. Far above the gate a point of light blinked on. Then another.", "By the time the streetlamps went out, the packet was empty and the garden was bright enough to read by."]
    ]
  },
  {
    title: "Moby-Dick", author: "Herman Melville", cover: "covers/moby-dick.svg", chapter: "Loomings",
    pages: [
      ["Call me Ishmael. Some years ago—never mind how long precisely—having little or no money in my purse, and nothing particular to interest me on shore, I thought I would sail about a little and see the watery part of the world.", "It is a way I have of driving off the spleen and regulating the circulation."],
      ["Whenever I find myself growing grim about the mouth; whenever it is a damp, drizzly November in my soul; whenever I find myself involuntarily pausing before coffin warehouses, and bringing up the rear of every funeral I meet; then, I account it high time to get to sea as soon as I can."]
    ]
  },
  {
    title: "A Tidal Atlas", author: "A Deft sample", cover: "tide.webp", chapter: "The chartmaker",
    pages: [
      ["Each morning the chartmaker walked the length of the quay with a stick of blue chalk. Where the tide touched the stone, she drew a line. The harbour slowly filled with a handwriting nobody else could read.", "On Tuesday the water stopped one step short of yesterday’s mark."],
      ["By noon a sandbar had appeared beyond the ferry posts. A child went out in yellow boots and came back carrying a teacup. It had a painted handle and a chip along the rim.", "The chartmaker recognised it. She had dropped it from her father’s boat forty years ago."],
      ["She rinsed it in a bucket and brewed some tea. The water climbed back up the quay, washing her morning mark away.", "In the margin of the atlas she drew a cup, exactly large enough to hold the afternoon."]
    ]
  },
  {
    title: "Pride and Prejudice", author: "Jane Austen", cover: "covers/pride-and-prejudice.svg", chapter: "Chapter 1",
    pages: [
      ["It is a truth universally acknowledged, that a single man in possession of a good fortune, must be in want of a wife.", "However little known the feelings or views of such a man may be on his first entering a neighbourhood, this truth is so well fixed in the minds of the surrounding families, that he is considered the rightful property of some one or other of their daughters."],
      ["“My dear Mr. Bennet,” said his lady to him one day, “have you heard that Netherfield Park is let at last?”", "Mr. Bennet replied that he had not.", "“But it is,” returned she; “for Mrs. Long has just been here, and she told me all about it.”", "Mr. Bennet made no answer."]
    ]
  },
  {
    title: "After Hours", author: "A Deft sample", cover: "hours.webp", chapter: "The last tram",
    pages: [
      ["From his window above the bakery, Leo counted the lit windows across the square. The seamstress was awake. So was the old man with the telescope. Beyond them the last tram waited on its tracks.", "Its destination board simply read Home."],
      ["He pulled on his shoes and hurried down. The driver nodded as if someone had reserved the front seat for him. The tram moved so quietly that the pigeons stayed asleep on the wires.", "At each crossing another kitchen light came on."],
      ["When the tram stopped, dawn had turned the windows silver. The bakery door was open and someone was setting warm rolls on the counter.", "Leo crossed the square with two rolls in a paper bag. Upstairs, for the first time all night, he turned on his own light."]
    ]
  }
];

/* ---------- The shelf: a ring of jackets that turns on its own ---------- */

const ringArea = $("ring-area");
const ring = $("ring");
const step = Math.PI * 2 / books.length;
const shelf = { angle: 0, velocity: .26, target: null, dragging: false, moved: 0, front: 0, tiltX: 0, tiltY: 0, hold: 0 };
const jackets = books.map((book, index) => {
  const jacket = document.createElement("button");
  jacket.className = "book";
  jacket.type = "button";
  const image = new Image();
  image.src = "assets/" + book.cover;
  image.alt = "";
  image.draggable = false;
  jacket.append(image);
  jacket.setAttribute("aria-label", book.title + " by " + book.author);
  jacket.addEventListener("click", () => {
    if (shelf.moved > 6) return;
    if (index === shelf.front) openBook(index); else turnTo(index);
  });
  jacket.addEventListener("focus", () => { if (jacket.matches(":focus-visible")) turnTo(index); });
  ring.append(jacket);
  return jacket;
});

function turnTo(index) {
  const wanted = -index * step;
  const turns = Math.round((shelf.angle - wanted) / (Math.PI * 2));
  shelf.target = wanted + turns * Math.PI * 2;
  shelf.hold = 4;
}
function frontIndex() {
  let best = 0; let depth = -2;
  for (let i = 0; i < books.length; i += 1) {
    const z = Math.cos(shelf.angle + i * step);
    if (z > depth) { depth = z; best = i; }
  }
  return best;
}
function placeShelf(time) {
  const radius = Math.min(ringArea.clientWidth * .34, 270);
  const front = frontIndex();
  for (let i = 0; i < jackets.length; i += 1) {
    const a = shelf.angle + i * step;
    const x = Math.sin(a) * radius;
    const z = Math.cos(a) * radius - radius;
    const bob = Math.sin(time * .9 + i * 1.7) * 7;
    const depth = (Math.cos(a) + 1) / 2;
    const jacket = jackets[i];
    jacket.style.transform = "translate3d(" + x.toFixed(1) + "px," + bob.toFixed(1) + "px," + z.toFixed(1) + "px) rotateY(" + (-Math.sin(a) * 34).toFixed(1) + "deg)";
    jacket.style.zIndex = String(Math.round(depth * 100));
    jacket.style.filter = "brightness(" + (.42 + .58 * depth).toFixed(2) + ")";
    jacket.classList.toggle("front", i === front);
  }
  if (front !== shelf.front) {
    shelf.front = front;
    $("ring-title").textContent = books[front].title;
  }
}
frames.add((time, dt) => {
  if (!onScreen(cover)) return;
  if (shelf.dragging) {
    // The drag handler moves the angle directly.
  } else if (shelf.target !== null) {
    const gap = shelf.target - shelf.angle;
    shelf.velocity += (gap * 26 - shelf.velocity * 9) * dt;
    shelf.angle += shelf.velocity * dt;
    if (Math.abs(gap) < .002 && Math.abs(shelf.velocity) < .02) { shelf.angle = shelf.target; shelf.target = null; shelf.velocity = 0; }
  } else {
    shelf.hold = Math.max(0, shelf.hold - dt);
    const cruise = visit.asleep || shelf.hold > 0 ? 0 : .26;
    shelf.velocity += (cruise - shelf.velocity) * Math.min(1, dt * 1.6);
    shelf.angle += shelf.velocity * dt;
  }
  const box = ringArea.getBoundingClientRect();
  const inside = pointer.seen && finePointer.matches && pointer.y > box.top - 80 && pointer.y < box.bottom + 80;
  const wantY = inside ? clamp((pointer.x - (box.left + box.width / 2)) / box.width, -1, 1) * 10 : 0;
  const wantX = inside ? clamp((pointer.y - (box.top + box.height / 2)) / box.height, -1, 1) * -7 : 0;
  shelf.tiltY += (wantY - shelf.tiltY) * Math.min(1, dt * 5);
  shelf.tiltX += (wantX - shelf.tiltX) * Math.min(1, dt * 5);
  ring.style.transform = "rotateX(" + shelf.tiltX.toFixed(2) + "deg) rotateY(" + shelf.tiltY.toFixed(2) + "deg)";
  placeShelf(time);
});
let dragX = 0; let dragTime = 0;
ring.addEventListener("pointerdown", event => {
  shelf.dragging = true; shelf.moved = 0; shelf.target = null;
  dragX = event.clientX; dragTime = performance.now();
  ring.classList.add("dragging");
});
addEventListener("pointermove", event => {
  if (!shelf.dragging) return;
  const dx = event.clientX - dragX;
  const now = performance.now();
  const turn = dx / Math.max(160, ringArea.clientWidth * .34);
  shelf.angle += turn;
  shelf.velocity = clamp(turn / Math.max(.008, (now - dragTime) / 1000), -6, 6);
  shelf.moved += Math.abs(dx);
  dragX = event.clientX; dragTime = now;
  if (still()) placeShelf(0);
});
function endDrag() {
  if (!shelf.dragging) return;
  shelf.dragging = false;
  ring.classList.remove("dragging");
  if (shelf.moved > 6 && still()) turnTo(frontIndex());
}
addEventListener("pointerup", endDrag);
addEventListener("pointercancel", endDrag);
$("ring-prev").addEventListener("click", () => turnTo((shelf.front - 1 + books.length) % books.length));
$("ring-next").addEventListener("click", () => turnTo((shelf.front + 1) % books.length));
$("ring-open").addEventListener("click", () => openBook(shelf.front, false));
visit.wakeListeners.push(() => { if (shelf.target === null) shelf.velocity = .9; });
function settleShelf() {
  if (shelf.target !== null) { shelf.angle = shelf.target; shelf.target = null; }
  placeShelf(0);
}

/* ---------- Motes: slow lights that drift, and lean toward the pointer ---------- */

const motes = $("motes");
const paint = motes.getContext("2d");
let dots = [];
function seedMotes() {
  const box = cover.getBoundingClientRect();
  const ratio = Math.min(2, devicePixelRatio || 1);
  motes.width = Math.round(box.width * ratio);
  motes.height = Math.round(box.height * ratio);
  paint.setTransform(ratio, 0, 0, ratio, 0, 0);
  const count = box.width < 700 ? 22 : 54;
  dots = Array.from({ length: count }, (unused, i) => ({
    x: Math.random() * box.width, y: Math.random() * box.height,
    vx: (Math.random() - .5) * 10, vy: -4 - Math.random() * 9,
    size: .8 + Math.random() * 2.2, phase: Math.random() * 6.28, kind: i % 5
  }));
}
function drawMotes(time, dt) {
  const box = cover.getBoundingClientRect();
  const width = box.width; const height = box.height;
  paint.clearRect(0, 0, width, height);
  const style = getComputedStyle(root);
  const tones = [style.getPropertyValue("--accent"), style.getPropertyValue("--paused"), style.getPropertyValue("--muted")];
  const px = pointer.lx - box.left; const py = pointer.ly - box.top;
  const calm = visit.asleep ? .15 : 1;
  for (const dot of dots) {
    if (pointer.seen && dt) {
      const dx = px - dot.x; const dy = py - dot.y;
      const distance = Math.hypot(dx, dy) || 1;
      if (distance < 240) {
        const pull = (1 - distance / 240) * 60 * dt;
        dot.vx += (dx / distance) * pull - (dy / distance) * pull * .8;
        dot.vy += (dy / distance) * pull + (dx / distance) * pull * .8;
      }
    }
    dot.vx += ((dot.kind - 2) * 2 - dot.vx) * dt * .5;
    dot.vy += (-7 - dot.vy) * dt * .5;
    dot.x += dot.vx * dt * calm; dot.y += dot.vy * dt * calm;
    if (dot.y < -10) { dot.y = height + 10; dot.x = Math.random() * width; }
    if (dot.x < -10) dot.x = width + 10; else if (dot.x > width + 10) dot.x = -10;
    paint.globalAlpha = (.25 + .45 * (.5 + .5 * Math.sin(time * 1.3 + dot.phase))) * (visit.asleep ? .5 : 1);
    paint.fillStyle = tones[dot.kind % 3];
    paint.beginPath();
    paint.arc(dot.x, dot.y, dot.size, 0, 6.2832);
    paint.fill();
  }
}
frames.add((time, dt) => { if (onScreen(cover)) drawMotes(time, dt); });

const formats = $("formats");
formats.append(...Array.from(formats.children, node => { const copy = node.cloneNode(true); copy.setAttribute("aria-hidden", "true"); return copy; }));

/* ---------- The reader ---------- */

const device = $("device");
const pageBox = $("rd-page");
const text = $("rd-text");
const toolbar = $("rd-hl");
const sheet = $("rd-sheet");
const readerSection = watch($("reader"));
const saved = store.get("deft-site-reader", {});
const reader = {
  book: Number.isInteger(saved.book) && books[saved.book] ? saved.book : 0,
  page: 0,
  positions: books.map((book, i) => clamp(Number(saved.positions && saved.positions[i]) || 0, 0, book.pages.length - 1)),
  marks: saved.marks && typeof saved.marks === "object" ? saved.marks : {},
  bookmarks: new Set(Array.isArray(saved.bookmarks) ? saved.bookmarks : []),
  theme: ["light", "sepia", "dark", "black"].includes(saved.theme) ? saved.theme : "light",
  face: ["Literata", "Bitter", "Lato", "OpenDyslexic"].includes(saved.face) ? saved.face : "Literata",
  size: clamp(Number(saved.size) || 100, 85, 150),
  leading: clamp(Number(saved.leading) || 160, 130, 200),
  auto: true, spoken: null, pending: null
};
reader.page = reader.positions[reader.book];
const pageKey = () => reader.book + ":" + reader.page;
const pageMarks = () => reader.marks[pageKey()] || [];
function saveReader() {
  store.set("deft-site-reader", {
    book: reader.book, positions: reader.positions, marks: reader.marks, bookmarks: Array.from(reader.bookmarks),
    theme: reader.theme, face: reader.face, size: reader.size, leading: reader.leading
  });
}
function markCount() { return Object.values(reader.marks).reduce((sum, list) => sum + list.length, 0); }

function renderPage(direction) {
  const book = books[reader.book];
  const marks = pageMarks();
  const nodes = book.pages[reader.page].map((content, p) => {
    const paragraph = document.createElement("p");
    const mine = marks.filter(mark => mark.p === p);
    const spoken = reader.spoken && reader.spoken.p === p ? reader.spoken : null;
    const cuts = new Set([0, content.length]);
    for (const range of mine.concat(spoken ? [spoken] : [])) { cuts.add(range.s); cuts.add(range.e); }
    const points = Array.from(cuts).sort((a, b) => a - b);
    for (let i = 0; i < points.length - 1; i += 1) {
      const start = points[i]; const end = points[i + 1];
      let node = document.createTextNode(content.slice(start, end));
      const mark = mine.find(item => item.s <= start && item.e >= end);
      if (mark) {
        const wrap = document.createElement("mark");
        wrap.dataset.color = mark.c; wrap.dataset.p = String(p); wrap.dataset.s = String(mark.s); wrap.dataset.e = String(mark.e);
        wrap.append(node); node = wrap;
      }
      if (spoken && spoken.s <= start && spoken.e >= end) {
        const wrap = document.createElement("span");
        wrap.className = "spoken"; wrap.append(node); node = wrap;
      }
      paragraph.append(node);
    }
    return paragraph;
  });
  text.replaceChildren(...nodes);
  $("rd-title").textContent = book.title;
  $("rd-chapter").textContent = book.chapter;
  $("rd-where").textContent = "page " + (reader.page + 1) + " of " + book.pages.length;
  $("rd-bar").style.width = ((reader.page + 1) / book.pages.length * 100) + "%";
  $("rd-prev").disabled = reader.page === 0;
  $("rd-next").disabled = reader.page === book.pages.length - 1;
  const marked = reader.bookmarks.has(pageKey());
  $("rd-mark").setAttribute("aria-pressed", String(marked));
  $("rd-mark").setAttribute("aria-label", marked ? "Remove bookmark" : "Bookmark this page");
  for (const tab of $("shelf-tabs").children) tab.setAttribute("aria-selected", String(Number(tab.dataset.book) === reader.book));
  if (direction && !still() && text.animate) {
    pageBox.scrollTop = 0;
    text.animate([{ opacity: 0, transform: "translateX(" + direction * 28 + "px)" }, { opacity: 1, transform: "none" }], { duration: 320, easing: "cubic-bezier(.2,.75,.2,1)" });
  }
}
function applyReaderLook() {
  device.dataset.theme = reader.theme;
  text.style.setProperty("--face", reader.face);
  text.style.setProperty("--size", String(reader.size / 100));
  text.style.setProperty("--leading", String(reader.leading / 100));
  for (const button of sheet.querySelectorAll("[data-theme]")) button.setAttribute("aria-checked", String(button.dataset.theme === reader.theme));
  for (const button of sheet.querySelectorAll("[data-face]")) button.setAttribute("aria-checked", String(button.dataset.face === reader.face));
  $("rd-size").value = String(reader.size);
  $("rd-leading").value = String(reader.leading);
}
function hideToolbar() { toolbar.hidden = true; reader.pending = null; }
function turnPage(direction, wrap) {
  const count = books[reader.book].pages.length;
  let next = reader.page + direction;
  if (next < 0 || next >= count) { if (!wrap) return false; next = (next + count) % count; }
  reader.page = next;
  reader.positions[reader.book] = next;
  reader.spoken = null;
  hideToolbar();
  renderPage(direction);
  saveReader();
  return true;
}
function showBook(index) {
  stopSpeech();
  reader.book = index;
  reader.page = reader.positions[index];
  hideToolbar();
  renderPage(1);
  saveReader();
}
function openBook(index, scroll = true) {
  takeOver();
  showBook(index);
  if (scroll) $("reader").scrollIntoView({ behavior: still() ? "auto" : "smooth" });
  $("reader-status").textContent = "Opened " + books[index].title + (reader.page ? " at your saved page." : ".");
}
function setAuto(on) {
  reader.auto = on;
  const chip = $("rd-auto");
  chip.setAttribute("aria-pressed", String(on));
  chip.lastElementChild.textContent = on ? "turning pages on its own" : "you have the book";
}
function takeOver() { if (reader.auto) setAuto(false); }

for (const [index, book] of books.entries()) {
  const tab = document.createElement("button");
  tab.type = "button"; tab.setAttribute("role", "tab"); tab.dataset.book = String(index); tab.textContent = book.title;
  tab.addEventListener("click", () => { takeOver(); showBook(index); });
  $("shelf-tabs").append(tab);
}
device.addEventListener("pointerdown", takeOver);
device.addEventListener("keydown", takeOver);
$("rd-auto").addEventListener("click", () => setAuto(!reader.auto));
$("rd-prev").addEventListener("click", () => turnPage(-1));
$("rd-next").addEventListener("click", () => turnPage(1));
pageBox.addEventListener("keydown", event => {
  if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
  event.preventDefault();
  turnPage(event.key === "ArrowRight" ? 1 : -1);
});
let swipe = null;
pageBox.addEventListener("pointerdown", event => { swipe = event.pointerType === "touch" ? { x: event.clientX, y: event.clientY } : null; });
pageBox.addEventListener("pointerup", event => {
  if (!swipe) return;
  const dx = event.clientX - swipe.x; const dy = event.clientY - swipe.y;
  swipe = null;
  if (Math.abs(dx) > 50 && Math.abs(dy) < Math.abs(dx) && getSelection().isCollapsed) turnPage(dx < 0 ? 1 : -1);
});
$("rd-mark").addEventListener("click", () => {
  const key = pageKey();
  if (reader.bookmarks.has(key)) reader.bookmarks.delete(key); else reader.bookmarks.add(key);
  renderPage(0); saveReader();
  $("reader-status").textContent = reader.bookmarks.has(key) ? "Bookmark saved." : "Bookmark removed.";
});
$("rd-aa").addEventListener("click", () => {
  sheet.hidden = !sheet.hidden;
  $("rd-aa").setAttribute("aria-expanded", String(!sheet.hidden));
  hideToolbar();
});
sheet.addEventListener("click", event => {
  const button = event.target.closest("button");
  if (!button) return;
  if (button.dataset.theme) reader.theme = button.dataset.theme;
  if (button.dataset.face) reader.face = button.dataset.face;
  applyReaderLook(); saveReader();
});
$("rd-size").addEventListener("input", event => { reader.size = Number(event.target.value); applyReaderLook(); saveReader(); });
$("rd-leading").addEventListener("input", event => { reader.leading = Number(event.target.value); applyReaderLook(); saveReader(); });

/* Highlighting: select text, then pick a colour. Nothing is saved until a colour is chosen. */
function offsetIn(paragraph, node, offset) {
  const range = document.createRange();
  range.selectNodeContents(paragraph);
  range.setEnd(node, offset);
  return range.toString().length;
}
function showToolbar(rect) {
  const frame = device.getBoundingClientRect();
  toolbar.hidden = false;
  const width = toolbar.offsetWidth; const height = toolbar.offsetHeight;
  toolbar.style.left = clamp(rect.left + rect.width / 2 - frame.left - width / 2 - 9, 6, frame.width - width - 24) + "px";
  const above = rect.top - frame.top - height - 18;
  toolbar.style.top = (above > 56 ? above : rect.bottom - frame.top + 2) + "px";
}
function readSelection() {
  const selection = getSelection();
  if (!selection.rangeCount || selection.isCollapsed) { if (!toolbar.contains(document.activeElement)) hideToolbar(); return; }
  const range = selection.getRangeAt(0);
  const start = range.startContainer.nodeType === 1 ? range.startContainer : range.startContainer.parentElement;
  const paragraph = start && start.closest("#rd-text p");
  if (!paragraph) return;
  const p = Array.prototype.indexOf.call(text.children, paragraph);
  const full = paragraph.textContent;
  let s = offsetIn(paragraph, range.startContainer, range.startOffset);
  let e = paragraph.contains(range.endContainer) ? offsetIn(paragraph, range.endContainer, range.endOffset) : full.length;
  while (s < e && /\s/.test(full[s])) s += 1;
  while (e > s && /\s/.test(full[e - 1])) e -= 1;
  if (e <= s) return;
  reader.pending = { p, s, e };
  showToolbar(range.getBoundingClientRect());
}
let selectionTimer = 0;
document.addEventListener("selectionchange", () => { clearTimeout(selectionTimer); selectionTimer = setTimeout(readSelection, 160); });
text.addEventListener("click", event => {
  const mark = event.target.closest("mark");
  if (!mark || !getSelection().isCollapsed) return;
  reader.pending = { p: Number(mark.dataset.p), s: Number(mark.dataset.s), e: Number(mark.dataset.e) };
  showToolbar(mark.getBoundingClientRect());
});
toolbar.addEventListener("pointerdown", event => event.preventDefault());
toolbar.addEventListener("click", event => {
  const button = event.target.closest("button");
  const range = reader.pending;
  if (!button || !range) return;
  const kept = pageMarks().filter(mark => mark.p !== range.p || mark.e <= range.s || mark.s >= range.e);
  if (button.dataset.color !== "none") kept.push({ p: range.p, s: range.s, e: range.e, c: button.dataset.color });
  if (kept.length) reader.marks[pageKey()] = kept; else delete reader.marks[pageKey()];
  getSelection().removeAllRanges();
  hideToolbar(); renderPage(0); saveReader();
  $("reader-status").textContent = button.dataset.color === "none" ? "Highlight removed." : "Passage marked. It will be here when you come back.";
});

/* Read aloud: one sentence at a time, with whichever voice this browser has. */
const speech = "speechSynthesis" in window ? speechSynthesis : null;
let speechRun = 0; let speechTimer = 0;
function sentencesOf(page) {
  const list = [];
  page.forEach((content, p) => {
    const pattern = /[^.!?”]+[.!?”]*\s*/g;
    let match;
    while ((match = pattern.exec(content))) {
      const body = match[0].trimEnd();
      if (body) list.push({ p, s: match.index, e: match.index + body.length, text: body });
    }
  });
  return list;
}
function stopSpeech() {
  speechRun += 1;
  clearTimeout(speechTimer);
  if (speech) speech.cancel();
  visit.speaking = false;
  if (reader.spoken) { reader.spoken = null; renderPage(0); }
  $("rd-aloud").setAttribute("aria-pressed", "false");
  $("rd-aloud").setAttribute("aria-label", "Read this page aloud");
}
function speakFrom(index, run) {
  if (run !== speechRun) return;
  const list = sentencesOf(books[reader.book].pages[reader.page]);
  if (index >= list.length) {
    if (turnPage(1)) speakFrom(0, run); else { stopSpeech(); $("reader-status").textContent = "End of the sample."; }
    return;
  }
  const sentence = list[index];
  reader.spoken = sentence;
  renderPage(0);
  const follow = text.querySelector(".spoken");
  if (follow && follow.scrollIntoView) follow.scrollIntoView({ block: "nearest", behavior: still() ? "auto" : "smooth" });
  const next = () => speakFrom(index + 1, run);
  const silent = () => { speechTimer = setTimeout(next, 500 + sentence.text.length * 52); };
  if (!speech || !speech.getVoices().length) { silent(); return; }
  const utterance = new SpeechSynthesisUtterance(sentence.text);
  utterance.lang = "en";
  utterance.onend = next;
  utterance.onerror = () => { if (run === speechRun) silent(); };
  speech.speak(utterance);
}
$("rd-aloud").addEventListener("click", () => {
  if (visit.speaking) { stopSpeech(); $("reader-status").textContent = "Stopped reading aloud."; return; }
  speechRun += 1;
  visit.speaking = true;
  hideToolbar();
  $("rd-aloud").setAttribute("aria-pressed", "true");
  $("rd-aloud").setAttribute("aria-label", "Stop reading aloud");
  const voiced = speech && speech.getVoices().length;
  $("reader-status").textContent = voiced
    ? "Reading aloud. Listening counts as reading, so the clock keeps running."
    : "This browser has no voice installed, so the page is followed silently.";
  speakFrom(0, speechRun);
});
if (speech) speech.getVoices();
addEventListener("pagehide", () => { if (speech) speech.cancel(); });

setInterval(() => {
  if (!reader.auto || still() || visit.asleep || visit.speaking || document.hidden || !onScreen(readerSection)) return;
  if (!toolbar.hidden || !sheet.hidden || !getSelection().isCollapsed) return;
  turnPage(1, true);
}, 6500);

const stage = device.parentElement;
const lean = { x: 0, y: 0 };
frames.add((time, dt) => {
  if (!onScreen(readerSection)) return;
  const box = stage.getBoundingClientRect();
  const near = pointer.seen && finePointer.matches && !visit.asleep && pointer.y > box.top - 60 && pointer.y < box.bottom + 60;
  const wantY = near ? clamp((pointer.x - (box.left + box.width / 2)) / box.width, -1.2, 1.2) * 7 : Math.sin(time * .5) * 2.2;
  const wantX = near ? clamp((pointer.y - (box.top + box.height / 2)) / box.height, -1, 1) * -4 : Math.cos(time * .4) * 1.2;
  lean.y += (wantY - lean.y) * Math.min(1, dt * 4);
  lean.x += (wantX - lean.x) * Math.min(1, dt * 4);
  device.style.setProperty("--ry", lean.y.toFixed(2) + "deg");
  device.style.setProperty("--rx", lean.x.toFixed(2) + "deg");
});

/* ---------- The clock panel ---------- */

const timeline = $("timeline");
const timelineBars = [];
function drawTimeline() {
  while (timelineBars.length > visit.segments.length) timelineBars.shift().remove();
  visit.segments.forEach((segment, i) => {
    let bar = timelineBars[i];
    if (!bar) { bar = document.createElement("i"); timeline.append(bar); timelineBars[i] = bar; }
    bar.className = segment.idle ? "idle" : "";
    bar.style.flexGrow = String(Math.max(1, Math.round(segment.ms)));
  });
}
$("idle-choices").addEventListener("click", event => {
  const button = event.target.closest("button");
  if (!button) return;
  visit.idleAfter = Number(button.dataset.idle) * 1000;
  for (const other of $("idle-choices").children) other.setAttribute("aria-checked", String(other === button));
});

/* ---------- The calendar: a sample year you can paint ---------- */

const YEAR = 2026;
const MINUTES = [0, 15, 30, 60, 100];
const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
const DAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
const calGrid = $("cal-grid");
const calPanel = watch($("cal-panel"));
const firstDay = new Date(YEAR, 0, 1);
const lead = (firstDay.getDay() + 6) % 7;
const yearLength = Math.round((new Date(YEAR + 1, 0, 1) - firstDay) / 864e5);
let levels = [];
let streakBefore = 0;
const cells = [];
function sampleYear() {
  let seed = 20261207;
  const random = () => { seed = (seed * 1664525 + 1013904223) >>> 0; return seed / 4294967296; };
  const year = []; let run = 0;
  for (let day = 0; day < yearLength; day += 1) {
    const reads = random() < (run > 0 ? .78 : .5);
    run = reads ? run + 1 : 0;
    year.push(reads ? 1 + Math.floor(random() * random() * 4.2) : 0);
  }
  // Leave one empty day near the end: filling it joins two runs into a week.
  [2, 3, 1, 0, 1, 2, 4, 3].forEach((level, i) => { year[yearLength - 8 + i] = level; });
  return year;
}
function dayLabel(day) {
  const date = new Date(YEAR, 0, 1 + day);
  const minutes = MINUTES[levels[day]];
  return DAYS[(date.getDay() + 6) % 7] + " " + date.getDate() + " " + MONTHS[date.getMonth()] + ", " + (minutes ? minutes + " min read" : "no reading");
}
function calendarStats() {
  let minutes = 0; let days = 0; let best = 0; let run = 0;
  for (const level of levels) {
    minutes += MINUTES[level];
    if (level) { days += 1; run += 1; best = Math.max(best, run); } else run = 0;
  }
  let current = 0;
  for (let day = levels.length - 1; day >= 0 && levels[day]; day -= 1) current += 1;
  return { minutes, days, best, current };
}
function drawCalendar(announce) {
  const stats = calendarStats();
  $("c-time").textContent = Math.floor(stats.minutes / 60) + "h " + (stats.minutes % 60) + "m";
  $("c-days").textContent = String(stats.days);
  $("c-streak").textContent = stats.current + (stats.current === 1 ? " day" : " days");
  $("c-best").textContent = stats.best + " days";
  if (announce && stats.current >= 7 && streakBefore < 7) celebrate(stats.current + " day streak");
  streakBefore = stats.current;
}
function setLevel(day, level) {
  if (levels[day] === level) return;
  levels[day] = level;
  const cell = cells[day];
  cell.dataset.l = String(level);
  cell.setAttribute("aria-label", dayLabel(day));
  cell.classList.remove("bump"); void cell.offsetWidth; cell.classList.add("bump");
  $("cal-day").textContent = dayLabel(day);
  drawCalendar(true);
}
function celebrate(message) {
  $("cal-day").textContent = message + ". In the app this is a full-screen moment.";
  if (still()) return;
  const layer = $("celebrate");
  $("celebrate-text").textContent = message;
  layer.classList.remove("play"); void layer.offsetWidth; layer.classList.add("play");
  setTimeout(() => layer.classList.remove("play"), 2200);
}
function buildCalendar() {
  levels = sampleYear();
  calGrid.replaceChildren(); cells.length = 0;
  for (let slot = 0; slot < 53 * 7; slot += 1) {
    const day = slot - lead;
    const cell = document.createElement("button");
    cell.type = "button";
    cell.style.setProperty("--col", String(Math.floor(slot / 7)));
    cell.style.setProperty("--row", String(slot % 7));
    if (day < 0 || day >= yearLength) { cell.style.visibility = "hidden"; cell.disabled = true; cell.tabIndex = -1; }
    else {
      cell.dataset.day = String(day); cell.dataset.l = String(levels[day]);
      cell.setAttribute("role", "gridcell"); cell.setAttribute("aria-label", dayLabel(day));
      cell.tabIndex = day === yearLength - 5 ? 0 : -1;
      cells[day] = cell;
    }
    calGrid.append(cell);
  }
  const months = $("cal-months");
  months.replaceChildren();
  for (let month = 0; month < 12; month += 1) {
    const offset = Math.round((new Date(YEAR, month, 1) - firstDay) / 864e5) + lead;
    const label = document.createElement("span");
    label.textContent = MONTHS[month];
    label.style.gridColumn = String(Math.floor(offset / 7) + 1);
    months.append(label);
  }
  streakBefore = calendarStats().current;
  drawCalendar(false);
  $("cal-day").textContent = "One empty day stands between this reader and a week-long streak. Find it near the end of December.";
}
let brush = null;
calGrid.addEventListener("pointerdown", event => {
  const cell = event.target.closest("[data-day]");
  if (!cell) return;
  const day = Number(cell.dataset.day);
  brush = (levels[day] + 1) % 5;
  setLevel(day, brush);
  if (event.pointerType !== "mouse") brush = null;
});
calGrid.addEventListener("pointerover", event => {
  const cell = event.target.closest("[data-day]");
  if (!cell) return;
  const day = Number(cell.dataset.day);
  if (brush !== null && event.buttons & 1) setLevel(day, brush); else $("cal-day").textContent = dayLabel(day);
});
addEventListener("pointerup", () => { brush = null; });
calGrid.addEventListener("focusin", event => { if (event.target.dataset.day) $("cal-day").textContent = dayLabel(Number(event.target.dataset.day)); });
calGrid.addEventListener("keydown", event => {
  const cell = event.target.closest("[data-day]");
  if (!cell) return;
  const day = Number(cell.dataset.day);
  const move = { ArrowUp: -1, ArrowDown: 1, ArrowLeft: -7, ArrowRight: 7 }[event.key];
  if (move) {
    event.preventDefault();
    const next = cells[clamp(day + move, 0, yearLength - 1)];
    cell.tabIndex = -1; next.tabIndex = 0; next.focus();
  } else if (event.key === "Enter" || event.key === " ") {
    event.preventDefault();
    setLevel(day, (levels[day] + 1) % 5);
  }
});
$("cal-reset").addEventListener("click", buildCalendar);

/* ---------- The library: a shelf that reads on ---------- */

const libraryStart = [
  ["A Wizard of Earthsea", "Ursula K. Le Guin", "reading", 28, "earthsea"],
  ["Kindred", "Octavia E. Butler", "finished", 100, "kindred"],
  ["Piranesi", "Susanna Clarke", "reading", 71, "piranesi"],
  ["The Fifth Season", "N. K. Jemisin", "paused", 44, "fifth-season"],
  ["The Left Hand of Darkness", "Ursula K. Le Guin", "unread", 0, "left-hand"],
  ["The Well of Ascension", "Brandon Sanderson", "unread", 0, "well-of-ascension"],
  ["Middlemarch", "George Eliot", "reading", 9, "middlemarch"],
  ["The Dispossessed", "Ursula K. Le Guin", "finished", 100, "dispossessed"],
  ["Frankenstein", "Mary Shelley", "unread", 0, "frankenstein"],
  ["Emma", "Jane Austen", "finished", 100, "emma"]
];
const STATE_NAMES = { reading: "reading", finished: "finished", paused: "paused", unread: "not read" };
const libGrid = watch($("lib-grid"));
let library = [];
const lib = { filter: "all", sort: "title" };
function drawCard(book) {
  book.card.dataset.state = book.state;
  book.label.textContent = STATE_NAMES[book.state];
  book.percent.textContent = book.progress ? book.progress + "%" : "";
  book.bar.style.width = book.progress + "%";
}
function buildLibrary() {
  library = libraryStart.map(([title, author, state, progress, cover]) => {
    const card = document.createElement("li");
    card.className = "lib-card";
    const jacket = new Image();
    jacket.className = "lib-cover"; jacket.src = "assets/covers/" + cover + ".svg";
    jacket.alt = title + " by " + author; jacket.loading = "lazy"; jacket.width = 340; jacket.height = 480;
    const row = document.createElement("div"); row.className = "lib-state";
    const label = document.createElement("span");
    const percent = document.createElement("span"); percent.className = "mono";
    row.append(label, percent);
    const track = document.createElement("div"); track.className = "lib-bar";
    const bar = document.createElement("b"); track.append(bar);
    card.append(jacket, row, track);
    const book = { title, author, state, progress, card, label, percent, bar };
    drawCard(book);
    return book;
  });
  arrangeLibrary(false);
}
function arrangeLibrary(animated) {
  const before = new Map(library.map(book => [book, book.card.hidden ? null : book.card.getBoundingClientRect()]));
  const lastName = book => book.author.split(" ").pop();
  const order = library.slice().sort((a, b) => {
    if (lib.sort === "author") return lastName(a).localeCompare(lastName(b)) || a.title.localeCompare(b.title);
    if (lib.sort === "progress") return b.progress - a.progress || a.title.localeCompare(b.title);
    return a.title.replace(/^(The|A) /, "").localeCompare(b.title.replace(/^(The|A) /, ""));
  });
  for (const book of order) {
    book.card.hidden = lib.filter !== "all" && book.state !== lib.filter;
    libGrid.append(book.card);
  }
  if (!animated || still()) return;
  for (const book of order) {
    if (book.card.hidden || !book.card.animate) continue;
    const from = before.get(book);
    const to = book.card.getBoundingClientRect();
    const keyframes = from
      ? [{ transform: "translate(" + (from.left - to.left) + "px," + (from.top - to.top) + "px)" }, { transform: "none" }]
      : [{ opacity: 0, transform: "scale(.86)" }, { opacity: 1, transform: "none" }];
    book.card.animate(keyframes, { duration: 460, easing: "cubic-bezier(.2,.75,.2,1)" });
  }
}
function pickChip(group, button, key, value) {
  for (const other of group.children) other.setAttribute("aria-checked", String(other === button));
  lib[key] = value;
  arrangeLibrary(true);
}
$("lib-filter").addEventListener("click", event => { const b = event.target.closest("button"); if (b) pickChip($("lib-filter"), b, "filter", b.dataset.state); });
$("lib-sort").addEventListener("click", event => { const b = event.target.closest("button"); if (b) pickChip($("lib-sort"), b, "sort", b.dataset.sort); });
setInterval(() => {
  if (still() || visit.asleep || document.hidden || !onScreen(libGrid)) return;
  const reading = library.filter(book => book.state === "reading");
  if (!reading.length) {
    const waiting = library.filter(book => book.state === "unread");
    if (!waiting.length) { buildLibrary(); return; }
    const next = waiting[Math.floor(Math.random() * waiting.length)];
    next.state = "reading"; next.progress = 1; drawCard(next);
    return;
  }
  for (const book of reading) {
    book.progress = Math.min(100, book.progress + 1 + Math.floor(Math.random() * 2));
    if (book.progress === 100) {
      book.state = "finished";
      book.card.classList.remove("flash"); void book.card.offsetWidth; book.card.classList.add("flash");
      const waiting = library.filter(other => other.state === "unread");
      if (waiting.length) { const next = waiting[0]; next.state = "reading"; next.progress = 1; drawCard(next); }
    }
    drawCard(book);
  }
}, 1100);

/* ---------- Privacy counter and download guidance ---------- */

function countOthers() {
  const others = new Set();
  for (const entry of performance.getEntriesByType("resource")) {
    try { const origin = new URL(entry.name).origin; if (origin !== location.origin && origin !== "null") others.add(origin); } catch { /* Not a URL. */ }
  }
  $("net-count").textContent = String(others.size);
}
const APKS = {
  universal: ["deft-<version>.apk", "The universal file works on every supported phone."],
  "arm64-v8a": ["deft-<version>-arm64-v8a.apk", "Most phones from the last several years. A smaller download than the universal file."],
  "armeabi-v7a": ["deft-<version>-armeabi-v7a.apk", "Older and entry-level phones with a 32-bit processor."],
  x86_64: ["deft-<version>-x86_64.apk", "Android emulators and some Chromebooks. An x86 file is published too."]
};
$("apk-choices").addEventListener("click", event => {
  const button = event.target.closest("button");
  if (!button) return;
  for (const other of $("apk-choices").children) other.setAttribute("aria-checked", String(other === button));
  const [file, advice] = APKS[button.dataset.apk];
  const name = document.createElement("b"); name.className = "mono"; name.textContent = file;
  $("apk-advice").replaceChildren(name, " " + advice);
});

/* ---------- Download: open Deft when it is already installed ---------- */

/* On Android, a download button first asks for deft://open. Chrome and the browsers built on it open Deft when
   it is installed and otherwise follow the fallback to GitHub Releases. Other browsers go straight to the releases
   page, since an unknown scheme can leave them on an error page. Without this script the links download as before. */
const RELEASES = "https://github.com/kmab5/deft/releases/latest";
const openDeft = "intent://open#Intent;scheme=deft;package=com.kmab.deft;S.browser_fallback_url=" +
  encodeURIComponent(RELEASES) + ";end";
if (/Android/i.test(navigator.userAgent) && /Chrome\//.test(navigator.userAgent)) {
  for (const link of document.querySelectorAll('a[href="' + RELEASES + '"]')) {
    link.addEventListener("click", event => {
      if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      event.preventDefault();
      location.href = openDeft;
    });
  }
}

/* ---------- The rail: the reader's progress bar, for the page ---------- */

const chapters = Array.from(document.querySelectorAll("[data-chapter]"));
const tocLinks = Array.from(document.querySelectorAll("#rail-toc a"));
const range = $("rail-range");
const seen = new Set([0]);
let ticks = [];
let currentChapter = 0;
let scrubbing = false;
const scrollMax = () => Math.max(1, document.documentElement.scrollHeight - innerHeight);
function placeTicks() {
  const max = scrollMax();
  $("rail-ticks").replaceChildren(...chapters.map(section => {
    const tick = document.createElement("i");
    tick.style.left = "calc(" + (clamp(section.offsetTop / max, 0, 1) * 100).toFixed(2) + "% - 1px)";
    return tick;
  }));
  ticks = Array.from($("rail-ticks").children);
  drawRail();
}
function drawRail() {
  const fraction = clamp(scrollY / scrollMax(), 0, 1);
  if (!scrubbing) range.value = String(Math.round(fraction * 1000));
  $("rail-pct").textContent = Math.round(fraction * 100) + "%";
  const line = scrollY + innerHeight * .45;
  let now = 0;
  chapters.forEach((section, i) => { if (section.offsetTop <= line) now = i; });
  seen.add(now);
  currentChapter = now;
  $("rail-name").textContent = tocLinks[now].textContent;
  $("bar-name").textContent = tocLinks[now].textContent;
  $("bar-pct").textContent = Math.round(fraction * 100) + "%";
  $("bar-progress").style.setProperty("--p", fraction.toFixed(4));
  placeRail();
  ticks.forEach((tick, i) => { tick.classList.toggle("seen", seen.has(i)); tick.classList.toggle("now", i === now); });
  tocLinks.forEach((link, i) => {
    link.classList.toggle("seen", seen.has(i));
    if (i === now) link.setAttribute("aria-current", "true"); else link.removeAttribute("aria-current");
  });
}
/* The rail stays away at the top, tucks itself in on the way down and returns on the way up.
   The two arrow buttons pin it shown or hidden. */
const rail = document.querySelector(".rail");
let railPinned = null; let railHeading = "up";
function placeRail() {
  const busy = scrubbing || rail.contains(document.activeElement) || rail.matches(":hover");
  let state = "open";
  if (scrollY < 24) state = "top";
  else if (railPinned) state = railPinned;
  else if (railHeading === "down" && !(busy && root.dataset.rail === "open")) state = "min";
  if (root.dataset.rail === state) return;
  root.dataset.rail = state;
  if (!toc.hidden) closeToc();
}
let railQueued = false; let lastScroll = scrollY;
addEventListener("scroll", () => {
  const moved = scrollY - lastScroll; lastScroll = scrollY;
  if (Math.abs(moved) > 2) railHeading = moved > 0 ? "down" : "up";
  if (!shelf.dragging && shelf.target === null) shelf.velocity = clamp(shelf.velocity + moved * .012, -3, 3);
  if (railQueued) return;
  railQueued = true;
  requestAnimationFrame(() => { railQueued = false; drawRail(); });
}, { passive: true });
range.addEventListener("input", () => { scrubbing = true; scrollTo({ top: Number(range.value) / 1000 * scrollMax(), behavior: "auto" }); });
range.addEventListener("change", () => { scrubbing = false; });
const toc = $("rail-toc");
let tocOpener = $("rail-chapter");
function closeToc() {
  toc.hidden = true;
  $("rail-chapter").setAttribute("aria-expanded", "false");
  $("bar-chapter").setAttribute("aria-expanded", "false");
}
for (const opener of [$("rail-chapter"), $("bar-chapter")]) {
  opener.addEventListener("click", () => {
    if (!toc.hidden) { closeToc(); return; }
    toc.hidden = false;
    tocOpener = opener;
    opener.setAttribute("aria-expanded", "true");
    tocLinks[currentChapter].focus();
  });
}
$("rail-hide").addEventListener("click", () => { railPinned = "min"; placeRail(); $("rail-show").focus(); });
$("rail-show").addEventListener("click", () => { railPinned = "open"; placeRail(); $("rail-hide").focus(); });
toc.addEventListener("click", event => { if (event.target.closest("a")) closeToc(); });
addEventListener("keydown", event => {
  if (event.key !== "Escape") return;
  if (!toc.hidden) { closeToc(); tocOpener.focus(); }
  if (!sheet.hidden) { sheet.hidden = true; $("rd-aa").setAttribute("aria-expanded", "false"); $("rd-aa").focus(); }
  hideToolbar();
});
addEventListener("pointerdown", event => {
  if (!toc.hidden && !event.target.closest(".rail, .rail-toc, .bar-contents")) closeToc();
  if (!sheet.hidden && !event.target.closest("#rd-sheet, #rd-aa")) { sheet.hidden = true; $("rd-aa").setAttribute("aria-expanded", "false"); }
});

/* ---------- Text that shows the visit ---------- */

let bestVisit = Number(store.get("deft-site-best", 0)) || 0;
function drawVisit() {
  visit.tick();
  const reading = clock(visit.active);
  $("session-time").textContent = reading;
  const state = visit.stopped ? "clock stopped" : visit.asleep ? "paused, not counting" : visit.speaking ? "listening" : "reading this page";
  $("session-state").textContent = state;
  $("clock-big").textContent = reading;
  $("clock-state").textContent = visit.stopped ? "stopped. Start the clock to carry on." : visit.asleep ? "paused. Move to carry on." : visit.speaking ? "listening" : "reading";
  $("t-active").textContent = reading;
  $("t-idle").textContent = clock(visit.idle);
  $("t-sessions").textContent = String(visit.sessions);
  const quiet = performance.now() - visit.lastInput;
  const spent = visit.asleep || visit.stopped || !visit.idleAfter ? 0 : clamp(quiet / visit.idleAfter, 0, 1);
  $("still-ring").style.strokeDashoffset = String(spent * 100);
  drawTimeline();
  $("r-active").textContent = reading;
  $("r-idle").textContent = clock(visit.idle);
  $("r-chapters").textContent = seen.size + " of " + chapters.length;
  $("r-marks").textContent = String(markCount());
  if (visit.active > bestVisit) bestVisit = visit.active;
  $("r-best").textContent = clock(bestVisit);
}
setInterval(drawVisit, 200);
setInterval(() => { store.set("deft-site-best", Math.round(bestVisit)); countOthers(); }, 5000);
addEventListener("pagehide", () => store.set("deft-site-best", Math.round(bestVisit)));

/* ---------- Start ---------- */

root.classList.add("js");
applyMotion();
applyReaderLook();
setAuto(true);
renderPage(0);
buildCalendar();
buildLibrary();
seedMotes();
placeShelf(0);
drawMotes(0, 0);
placeTicks();
drawVisit();
countOthers();
let resizeTimer = 0;
addEventListener("resize", () => {
  clearTimeout(resizeTimer);
  resizeTimer = setTimeout(() => { seedMotes(); placeTicks(); if (still()) { settleShelf(); drawMotes(0, 0); } }, 150);
});
addEventListener("load", () => { placeTicks(); countOthers(); });
reduced.addEventListener("change", () => { if (still()) { settleShelf(); drawMotes(0, 0); } });
$("motion").addEventListener("click", () => { if (still()) { settleShelf(); drawMotes(0, 0); } });
