"use strict";

const books = [
  {
    title: "The Night Garden", cover: "garden", art: "Flowers beneath a golden moon", chapter: "Through the gate",
    pages: [
      ["At dusk the little iron gate began to tick. Mara had always thought it was the latch cooling in the evening air. Tonight, with her ear against the metal, she could hear footsteps on the other side.", "She pushed it open. Every flower in the garden had turned toward the moon."],
      ["The path ended at a bench she had never seen before. On the seat lay a pair of gardening gloves, warm inside, and a packet of seeds. Someone had drawn a tiny constellation on the envelope.", "Above her, between the apple branches, there was a patch of sky with precisely that shape missing."],
      ["Mara pressed the first seed into the black earth. Far above the gate a point of light blinked on. Then another.", "By the time the streetlamps went out, the packet was empty and the garden was bright enough to read by."]
    ]
  },
  {
    title: "A Tidal Atlas", cover: "tide", art: "Etched teal waves beneath a copper sun", chapter: "The chartmaker",
    pages: [
      ["Each morning the chartmaker walked the length of the quay with a stick of blue chalk. Where the tide touched the stone, she drew a line. The harbour slowly filled with a handwriting nobody else could read.", "On Tuesday the water stopped one step short of yesterday’s mark."],
      ["By noon a sandbar had appeared beyond the ferry posts. A child went out in yellow boots and came back carrying a teacup. It had a painted handle and a chip along the rim.", "The chartmaker recognised it. She had dropped it from her father’s boat forty years ago."],
      ["She rinsed it in a bucket and brewed some tea. The water climbed back up the quay, washing her morning mark away.", "In the margin of the atlas she drew a cup, exactly large enough to hold the afternoon."]
    ]
  },
  {
    title: "After Hours", cover: "hours", art: "Violet rooftops with glowing apartment windows", chapter: "The last tram",
    pages: [
      ["From his window above the bakery, Leo counted the lit windows across the square. The seamstress was awake. So was the old man with the telescope. Beyond them the last tram waited on its tracks.", "Its destination board simply read Home."],
      ["He pulled on his shoes and hurried down. The driver nodded as if someone had reserved the front seat for him. The tram moved so quietly that the pigeons stayed asleep on the wires.", "At each crossing another kitchen light came on."],
      ["When the tram stopped, dawn had turned the windows silver. The bakery door was open and someone was setting warm rolls on the counter.", "Leo crossed the square with two rolls in a paper bag. Upstairs, for the first time all night, he turned on his own light."]
    ]
  }
];

const screens = [
  ["library", "Library · Ink", "Deft library in Ink with book covers in a grid", "violet"],
  ["reader", "Reader · Paper", "Reading controls above a chapter in Paper", "paper"],
  ["book", "Book details · Paper", "Book details showing a saved position and rating", "paper"],
  ["statistics", "Reading calendar · Ink", "Reading time, streak and daily activity calendar", "ink"]
];

const byId = id => document.getElementById(id);
const root = document.documentElement;
const dialog = byId("reader");
let bookIndex = 0;
let page = 0;
const positions = books.map(() => 0);
const marks = books.map(() => new Set());
try {
  const saved = JSON.parse(localStorage.getItem("deft-sample-library") || "[]");
  books.forEach((book, index) => {
    const entry = saved[index];
    const isPage = n => Number.isInteger(n) && n >= 0 && n < book.pages.length;
    if (!entry || !isPage(entry.page)) return;
    positions[index] = entry.page;
    if (Array.isArray(entry.marks)) entry.marks.filter(isPage).forEach(n => marks[index].add(n));
  });
} catch { /* New or unavailable browser storage. */ }
function saveShelf() {
  try {
    const shelf = positions.map((page, i) => ({ page, marks: Array.from(marks[i]) }));
    localStorage.setItem("deft-sample-library", JSON.stringify(shelf));
  } catch { /* The shelf remains usable in memory. */ }
}
const prefersStill = matchMedia("(prefers-reduced-motion: reduce)");
const finePointer = matchMedia("(hover: hover) and (pointer: fine)");
let paused = false;
try { paused = localStorage.getItem("deft-motion") === "paused"; } catch { /* Storage is optional. */ }

function still() { return paused || prefersStill.matches; }
function animate(element, frames, duration) {
  if (!still() && element.animate) element.animate(frames, { duration, easing: "cubic-bezier(.2,.75,.2,1)" });
}
function applyMotion() {
  root.dataset.still = String(still());
  const motion = byId("motion");
  motion.hidden = prefersStill.matches;
  motion.textContent = paused ? "▷" : "Ⅱ";
  motion.setAttribute("aria-pressed", String(paused));
  motion.title = paused ? "Resume motion" : "Pause motion";
  motion.setAttribute("aria-label", motion.title);
  resetTilt();
}
byId("motion").addEventListener("click", () => {
  paused = !paused;
  try { localStorage.setItem("deft-motion", paused ? "paused" : "playing"); } catch { /* Use the current session. */ }
  applyMotion();
});
prefersStill.addEventListener("change", applyMotion);

function selectBook(offset) {
  bookIndex = (bookIndex + offset + books.length) % books.length;
  const book = books[bookIndex];
  for (const [image, shift] of [["cover", 0], ["near", 1], ["far", 2]]) {
    byId(image).src = "assets/" + books[(bookIndex + shift) % books.length].cover + ".webp";
  }
  byId("cover").alt = book.title + ". " + book.art;
  byId("jacket").setAttribute("aria-label", "Read " + book.title);
  byId("shelf-title").textContent = book.title;
  animate(byId("stage"), [{ opacity: .72, translate: (offset * 12) + "px 2px" }, { opacity: 1, translate: "0 0" }], 360);
}
byId("previous-book").addEventListener("click", () => selectBook(-1));
byId("next-book").addEventListener("click", () => selectBook(1));
byId("exhibit").addEventListener("keydown", event => {
  if (!["ArrowLeft", "ArrowRight"].includes(event.key)) return;
  event.preventDefault(); selectBook(event.key === "ArrowRight" ? 1 : -1);
});
const exhibit = byId("exhibit");
function resetTilt() {
  exhibit.style.removeProperty("--turn"); exhibit.style.removeProperty("--pitch");
}
exhibit.addEventListener("pointermove", event => {
  if (still() || !finePointer.matches) return;
  const box = exhibit.getBoundingClientRect();
  exhibit.style.setProperty("--turn", ((event.clientX - box.left) / box.width * 14 - 7) + "deg");
  exhibit.style.setProperty("--pitch", (4 - (event.clientY - box.top) / box.height * 8) + "deg");
});
exhibit.addEventListener("pointerleave", resetTilt);
let touchStart;
let swipedAt = -Infinity;
const stage = byId("stage");
stage.addEventListener("pointerdown", event => {
  if (event.pointerType === "touch") touchStart = { x: event.clientX, y: event.clientY };
});
stage.addEventListener("pointercancel", () => { touchStart = null; });
stage.addEventListener("pointerup", event => {
  if (!touchStart) return;
  const dx = event.clientX - touchStart.x;
  const dy = event.clientY - touchStart.y;
  touchStart = null;
  if (Math.abs(dx) < 45 || Math.abs(dy) >= Math.abs(dx)) return;
  swipedAt = performance.now();
  selectBook(dx < 0 ? 1 : -1);
});

function displayPage(direction = 0) {
  const book = books[bookIndex];
  byId("book-title").textContent = book.title;
  byId("book-section").textContent = book.chapter;
  const paragraphs = book.pages[page].map(text => {
    const p = document.createElement("p"); p.textContent = text; return p;
  });
  byId("passage").replaceChildren(...paragraphs);
  byId("page-number").textContent = (page + 1) + " / " + book.pages.length;
  byId("prev").disabled = page === 0;
  byId("next").disabled = page === book.pages.length - 1;
  const marked = marks[bookIndex].has(page);
  byId("bookmark").textContent = marked ? "Bookmarked ✓" : "Bookmark";
  byId("bookmark").setAttribute("aria-pressed", String(marked));
  dialog.querySelector(".sheet").scrollTop = 0;
  positions[bookIndex] = page;
  saveShelf();
  if (direction) animate(byId("passage"), [{ opacity: .3, translate: (direction * 10) + "px 0" }, { opacity: 1, translate: "0 0" }], 230);
}
function turn(direction) {
  const target = page + direction;
  if (target >= 0 && target < books[bookIndex].pages.length) { page = target; displayPage(direction); }
}
byId("jacket").addEventListener("click", event => {
  if (event.detail && performance.now() - swipedAt < 400) return;
  page = positions[bookIndex]; displayPage(); dialog.showModal(); byId("close").focus();
  animate(dialog, [{ opacity: 0, translate: "0 10px" }, { opacity: 1, translate: "0 0" }], 210);
});
byId("close").addEventListener("click", () => dialog.close());
dialog.addEventListener("click", event => {
  if (event.target !== dialog) return;
  const b = dialog.getBoundingClientRect();
  if (event.clientX < b.left || event.clientX > b.right || event.clientY < b.top || event.clientY > b.bottom) dialog.close();
});
dialog.addEventListener("close", () => byId("jacket").focus({ preventScroll: true }));
dialog.addEventListener("keydown", event => {
  if (event.key === "ArrowLeft" || event.key === "ArrowRight") {
    event.preventDefault(); turn(event.key === "ArrowRight" ? 1 : -1);
  }
});
byId("prev").addEventListener("click", () => turn(-1));
byId("next").addEventListener("click", () => turn(1));
byId("bookmark").addEventListener("click", () => {
  const saved = marks[bookIndex];
  if (saved.has(page)) saved.delete(page); else saved.add(page);
  displayPage();
});
for (const [id, className] of [["type", "large"], ["theme", "ink"]]) {
  byId(id).addEventListener("click", () => {
    byId(id).setAttribute("aria-pressed", String(dialog.classList.toggle(className)));
  });
}
for (const button of document.querySelectorAll(".choice")) {
  button.addEventListener("click", () => {
    const [asset, caption, alt, tone] = screens[Number(button.dataset.view)];
    document.querySelectorAll(".choice").forEach(other => other.setAttribute("aria-expanded", String(other === button)));
    byId("screen").src = "assets/" + asset + ".png";
    byId("screen").alt = alt;
    byId("screenshot-link").href = byId("screen").src;
    byId("screenshot-link").setAttribute("aria-label", "View full " + caption.split(" · ")[0].toLowerCase() + " screenshot");
    byId("caption").textContent = caption;
    byId("tour-image").dataset.tone = tone;
    animate(byId("screen"), [{ opacity: .3, translate: "0 7px" }, { opacity: 1, translate: "0 0" }], 300);
  });
}
if ("IntersectionObserver" in window) {
  const reveals = new IntersectionObserver(entries => {
    for (const entry of entries) if (entry.isIntersecting) {
      animate(entry.target, [{ opacity: .55, translate: "0 13px" }, { opacity: 1, translate: "0 0" }], 480);
      reveals.unobserve(entry.target);
    }
  }, { threshold: .12 });
  document.querySelectorAll(".tour-head,.choices,.screen-display,.install-grid").forEach(el => reveals.observe(el));
}
applyMotion();
root.classList.add("js");
