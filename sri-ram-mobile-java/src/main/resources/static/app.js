let products = [], cart = {}, category = "All", wish = [];
try { cart = JSON.parse(localStorage.getItem("cart")) || {}; } catch (e) {}
const term = (new URLSearchParams(location.search).get("q") || "").toLowerCase();

function save() {
  try { localStorage.setItem("cart", JSON.stringify(cart)); } catch (e) {}
  $("#count").textContent = Object.values(cart).reduce((a, b) => a + b, 0) || "";
}

const price = (p) => `<p><b>${money(p.price)}</b>${p.mrp > p.price
  ? ` <s>${money(p.mrp)}</s> <span class="ok">${Math.round((1 - p.price / p.mrp) * 100)}% off</span>` : ""}</p>`;
const stars = (p) => (p.review_count > 0 ? `<small class="ok">★ ${p.rating} (${p.review_count})</small>` : "");
const picture = (p) => p.image_url ? `<img src="${esc(p.image_url)}" alt="${esc(p.name)}">` : `<div class="noimg">📱</div>`;
const heart = (p) => `<button class="alt" data-wish="${p.id}">${wish.includes(p.id) ? "♥ Saved" : "♡ Wishlist"}</button>`;
const buttons = (p) => (p.stock > 0
  ? `<button data-add="${p.id}">Add to cart</button> <button data-buy="${p.id}">Buy now</button>`
  : `<b class="red">Sold out</b>`) + " " + heart(p);

function renderProducts() {
  if (!$("#products")) return;
  const cats = ["All", ...new Set(products.map((p) => p.category))];
  $("#filters").innerHTML = cats.map((c) => `<button class="${c === category ? "on" : ""}" data-cat="${esc(c)}">${esc(c)}</button>`).join("");
  const brand = $("#brand").value, sort = $("#sort").value;
  $("#brand").innerHTML = `<option value="">All brands</option>` + [...new Set(products.map((p) => p.brand))]
    .map((b) => `<option ${b === brand ? "selected" : ""}>${esc(b)}</option>`).join("");
  const by = { low: (a, b) => a.price - b.price, high: (a, b) => b.price - a.price, rating: (a, b) => (b.rating || 0) - (a.rating || 0) };
  $("#products").innerHTML = products
    .filter((p) => (category === "All" || p.category === category) && (!brand || p.brand === brand)
      && `${p.name} ${p.brand} ${p.category}`.toLowerCase().includes(term))
    .sort(by[sort] || ((a, b) => b.id - a.id))
    .map((p) => `<article><a href="product.html?id=${p.id}">${picture(p)}<h3>${esc(p.name)}</h3></a>
      <small>${esc(p.brand)}</small> ${stars(p)}${price(p)}${buttons(p)}</article>`).join("")
    || "<p>No products found.</p>";
}

async function renderDetail() {
  if (!$("#detail")) return;
  const p = products.find((x) => x.id == new URLSearchParams(location.search).get("id"));
  if (!p) return ($("#detail").textContent = "This product is not available.");
  const reviews = await api("reviews/" + p.id);
  $("#detail").innerHTML = `<article>${picture(p)}<h1>${esc(p.name)}</h1><small>${esc(p.brand)} · ${esc(p.category)}</small> ${stars(p)}
    ${price(p)}<p class="desc">${esc(p.description)}</p>${buttons(p)}</article>
    <h2>Ratings and reviews</h2>${reviews.map((r) => `<div class="row"><span>${"★".repeat(r.rating)} ${esc(r.body)}</span><small>${esc(r.name)}</small></div>`).join("") || "<p>No reviews yet.</p>"}
    <form id="review"><select name="rating"><option value="5">5 stars</option><option value="4">4 stars</option><option value="3">3 stars</option><option value="2">2 stars</option><option value="1">1 star</option></select>
    <textarea name="body" maxlength="500" placeholder="Your review"></textarea><button>Submit review</button></form>`;
  $("#review").onsubmit = async (e) => {
    e.preventDefault();
    if (!user) return (location.href = "auth.html");
    const f = e.target.elements;
    await api("reviews/" + p.id, "POST", { rating: Number(f.rating.value), body: f.body.value });
    location.reload();
  };
}

const lines = () => products.filter((p) => cart[p.id]).map((p) => ({ ...p, qty: cart[p.id] }));

function renderCart() {
  if (!$("#cart")) return;
  const items = lines();
  $("#checkout").hidden = !items.length;
  $("#cart").innerHTML = items.length
    ? items.map((p) => `<div class="row"><span>${esc(p.name)}</span>
        <span><button data-id="${p.id}" data-by="-1">−</button> ${p.qty} <button data-id="${p.id}" data-by="1">+</button></span>
        <b>${money(p.price * p.qty)}</b></div>`).join("")
      + `<h2>Total: ${money(items.reduce((s, p) => s + p.price * p.qty, 0))}</h2>`
    : `<p>Your cart is empty. <a href="index.html">Shop now</a></p>`;
}

// No controls: videos start by themselves, cannot be stopped, and move on when finished.
// The user can swipe (touch or trackpad) or drag with the mouse to change slide.
function slider(slides) {
  if (!$("#slider") || !slides.length) return;
  const track = $("#track");
  track.innerHTML = slides.map((s) => `<div class="slide">${s.kind === "video"
    ? `<video src="${esc(s.url)}" muted playsinline preload="metadata" disablepictureinpicture disableremoteplayback></video>`
    : `<img src="${esc(s.url)}" alt="${esc(s.title)}" draggable="false">`}
    ${s.title ? `<p>${esc(s.title)}</p>` : ""}</div>`).join("");
  $("#slider").hidden = false;
  const items = [...track.children];
  let current = -1, timer;

  const go = (n) => track.scrollTo({ left: ((n + slides.length) % slides.length) * track.clientWidth, behavior: "smooth" });
  const play = (v) => { v.muted = true; v.play().catch(() => {}); };
  const activate = (n) => {
    if (n === current || !items[n]) return;
    current = n;
    clearTimeout(timer);
    items.forEach((item, i) => {
      const v = item.querySelector("video");
      if (v && i !== n) { v.pause(); v.currentTime = 0; }
    });
    const v = items[n].querySelector("video");
    if (v) { v.loop = slides.length === 1; play(v); }
    else if (slides.length > 1) timer = setTimeout(() => go(n + 1), 5000);
  };

  track.querySelectorAll("video").forEach((v) => {
    const active = () => items[current]?.contains(v);
    v.addEventListener("ended", () => { if (active()) go(current + 1); });
    // If anything pauses the visible video, start it again.
    v.addEventListener("pause", () => { if (active() && !v.ended && !document.hidden) play(v); });
  });
  document.addEventListener("visibilitychange", () => {
    const v = items[current]?.querySelector("video");
    if (v && !document.hidden) play(v);
  });
  // Some phones (battery saver) only allow playing after the first touch.
  document.addEventListener("pointerdown", () => {
    const v = items[current]?.querySelector("video");
    if (v && v.paused) play(v);
  });
  track.addEventListener("contextmenu", (e) => e.preventDefault());
  track.addEventListener("scroll", () => activate(Math.round(track.scrollLeft / track.clientWidth)), { passive: true });

  let startX = null, startLeft = 0;
  track.addEventListener("pointerdown", (e) => {
    if (e.pointerType !== "mouse") return;
    startX = e.clientX; startLeft = track.scrollLeft;
    track.setPointerCapture(e.pointerId);
    track.classList.add("dragging");
  });
  track.addEventListener("pointermove", (e) => { if (startX !== null) track.scrollLeft = startLeft + startX - e.clientX; });
  const release = (e) => {
    if (startX === null) return;
    const moved = startX - e.clientX, from = Math.round(startLeft / track.clientWidth);
    startX = null;
    track.classList.remove("dragging");
    go(Math.abs(moved) > 50 ? Math.min(Math.max(from + Math.sign(moved), 0), slides.length - 1) : from);
  };
  track.addEventListener("pointerup", release);
  track.addEventListener("pointercancel", release);
  activate(0);
}

document.addEventListener("click", async (e) => {
  const d = e.target.dataset;
  if (d.cat) { category = d.cat; renderProducts(); }
  if (d.add || d.buy) {
    const p = products.find((x) => x.id == (d.add || d.buy));
    cart[p.id] = Math.min((cart[p.id] || 0) + 1, p.stock); save();
    if (d.buy) location.href = "cart.html"; else e.target.textContent = "Added ✓";
  }
  if (d.wish) {
    if (!user) return (location.href = "auth.html");
    const id = Number(d.wish), saved = wish.includes(id);
    await api("wishlist/" + id, saved ? "DELETE" : "POST");
    wish = saved ? wish.filter((x) => x !== id) : [...wish, id];
    e.target.textContent = saved ? "♡ Wishlist" : "♥ Saved";
  }
  if (d.by) {
    const p = products.find((x) => x.id == d.id);
    cart[d.id] = Math.min((cart[d.id] || 0) + Number(d.by), p.stock);
    if (cart[d.id] <= 0) delete cart[d.id];
    save(); renderCart();
  }
});
["#brand", "#sort"].forEach((s) => $(s)?.addEventListener("change", renderProducts));

async function load() {
  products = await api("products");
  save(); renderProducts(); renderCart();
}

$("#checkout")?.addEventListener("submit", async (e) => {
  e.preventDefault();
  if (!user) return (location.href = "auth.html");
  const f = Object.fromEntries(new FormData(e.target));
  const button = e.target.querySelector("button");
  button.disabled = true;
  // Only ids and quantities are sent. The server sets the price and checks stock.
  let id;
  try {
    ({ id } = await api("orders", "POST", { ...f, items: lines().map((p) => ({ id: p.id, qty: p.qty })) }));
  } finally { button.disabled = false; }
  cart = {}; await load();
  say(`Order #${id} placed. We will call you to confirm.`);
});

(async () => {
  await ready;
  if (user) wish = await api("wishlist");
  await load();
  await renderDetail();
  if (user && $("#checkout")) {
    const last = (await api("orders"))[0];
    if (last) ["name", "phone", "address"].forEach((k) => ($("#checkout").elements.namedItem(k).value = last[k]));
  }
  if ($("#slider")) slider(await api("slides"));
})();
