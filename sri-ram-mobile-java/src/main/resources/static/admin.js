let products = [], slides = [], orders = [];
const list = (rows, empty) => rows.join("") || `<p>${empty}</p>`;
const line = (a, b, cls = "") => `<div class="row"><span>${a}</span><b class="${cls}">${b}</b></div>`;

async function refresh() {
  [products, slides, orders] = await Promise.all([api("admin/products"), api("slides"), api("admin/orders")]);

  const live = orders.filter((o) => o.status !== "Cancelled");
  const sold = {}, byName = {};
  live.forEach((o) => o.items.forEach((i) => {
    sold[i.id] = (sold[i.id] || 0) + i.qty;
    byName[i.name] = (byName[i.name] || 0) + i.qty;
  }));
  const out = products.filter((p) => p.stock === 0), low = products.filter((p) => p.stock > 0 && p.stock <= 5);
  const stat = (icon, colour, label, value) =>
    `<article class="stat"><i class="fa-solid ${icon} ${colour}"></i><div><small>${label}</small><h2>${value}</h2></div></article>`;
  $("#stats").innerHTML =
    stat("fa-indian-rupee-sign", "green", "Total sales", money(live.reduce((s, o) => s + Number(o.total), 0)))
    + stat("fa-bag-shopping", "blue", "Orders (new)", `${orders.length} (${orders.filter((o) => o.status === "New").length})`)
    + stat("fa-box", "yellow", "Units sold", Object.values(sold).reduce((a, b) => a + b, 0))
    + stat("fa-triangle-exclamation", "redbg", "Sold out / low stock", `${out.length} / ${low.length}`);
  $("#best").innerHTML = list(Object.entries(byName).sort((a, b) => b[1] - a[1]).slice(0, 5).map(([n, q]) => line(esc(n), q + " sold")), "No sales yet.");
  $("#restock").innerHTML = list([...out, ...low].map((p) => line(esc(p.name), p.stock ? p.stock + " left" : "Sold out", "red")), "All stocked.");
  $("#recent").innerHTML = list(orders.slice(0, 5).map((o) => line(`#${o.id} ${esc(o.name)} (${esc(o.status)})`, money(o.total))), "No orders yet.");

  $("#orders").innerHTML = list(orders.map((o) => `<div class="row">
    <span><b>#${o.id}</b> ${esc(o.name)}, ${esc(o.phone)}<br>${esc(o.address)}<br>
    ${o.items.map((i) => `${esc(i.name)} × ${i.qty}`).join(", ")} (${esc(o.pay)})</span><b>${money(o.total)}</b>
    <select data-order="${o.id}">${["New", "Shipped", "Delivered", "Cancelled"].map((s) => `<option ${s === o.status ? "selected" : ""}>${s}</option>`).join("")}</select></div>`), "No orders yet.");
  $("#plist").innerHTML = products.map((p) => `<tr>
    <td>${p.image_url ? `<img src="${esc(p.image_url)}" alt="">` : ""}<span>${esc(p.name)}<br><small>${esc(p.brand)} · ${esc(p.category)}</small></span></td>
    <td>${money(p.price)}</td><td>${p.stock}</td><td>${sold[p.id] || 0}</td>
    <td class="${p.active ? "ok" : "red"}">${p.active ? "Visible" : "Hidden"}</td>
    <td><button data-edit="${p.id}" aria-label="Edit"><i class="fa-solid fa-pen"></i></button>
    <button class="alt" data-del="products" data-id="${p.id}" aria-label="Delete"><i class="fa-regular fa-trash-can"></i></button></td></tr>`).join("");
  $("#slist").innerHTML = list(slides.map((s) => `<div class="row"><span>${esc(s.title || "Slide " + s.id)} (${esc(s.kind)})</span>
    <button class="alt" data-del="slides" data-id="${s.id}">Delete</button></div>`), "No slides yet.");
}

function openTab(name) {
  if (!$(`[data-panel="${name}"]`)) name = "overview";
  document.querySelectorAll("[data-panel]").forEach((s) => (s.hidden = s.dataset.panel !== name));
  document.querySelectorAll("[data-tab]").forEach((b) => b.classList.toggle("on", b.dataset.tab === name));
}

function onSave(selector, work) {
  $(selector).onsubmit = async (e) => {
    e.preventDefault();
    const form = e.target, button = form.querySelector("button");
    button.disabled = true; say("Saving...");
    try { await work(form); form.reset(); await refresh(); say("Saved."); }
    finally { button.disabled = false; }
  };
}

(async () => {
  const login = $("#login");
  await ready;
  if (user && !isAdmin) return (location.href = "account.html");
  if (!user) {
    login.hidden = false;
    login.onsubmit = async (e) => {
      e.preventDefault();
      const { admin } = await api("login", "POST", Object.fromEntries(new FormData(login)));
      if (!admin) { await api("logout", "POST"); return say("This account is not an admin."); }
      location.reload();
    };
    $("#forgot").onclick = () => forgotPassword(login.email.value, "admin");
    return;
  }
  $("#panel").hidden = false;
  $("#waform").elements.whatsapp.value = shop.whatsapp || "";
  $("#logout").onclick = async () => { await api("logout", "POST"); location.reload(); };

  onSave("#product", async (f) => {
    const data = new FormData(f);
    if (!data.get("id")) data.delete("id");
    await api("admin/products", "POST", data);
  });
  $("#product").addEventListener("reset", (e) => (e.target.elements.id.value = ""));
  onSave("#slideform", (f) => api("admin/slides", "POST", new FormData(f)));
  onSave("#logoform", async (f) => {
    const { logo_url } = await api("admin/logo", "POST", new FormData(f));
    document.querySelectorAll(".shoplogo").forEach((i) => { i.src = logo_url; i.hidden = false; });
  });
  $("#removelogo").onclick = async () => {
    if (!confirm("Remove the logo?")) return;
    await api("admin/logo", "DELETE");
    document.querySelectorAll(".shoplogo").forEach((i) => (i.hidden = true));
    say("Logo removed.");
  };
  $("#waform").onsubmit = async (e) => {
    e.preventDefault();
    shop.whatsapp = $("#waform").elements.whatsapp.value;
    await api("admin/whatsapp", "PUT", { whatsapp: shop.whatsapp });
    $("#wa").href = "https://wa.me/" + shop.whatsapp;
    say("Saved.");
  };

  $("#panel").addEventListener("click", async (e) => {
    const b = e.target.closest("button");
    if (!b) return;
    const d = b.dataset;
    if (d.tab) openTab(d.tab);
    if (d.edit) {
      const p = products.find((x) => x.id == d.edit), el = $("#product").elements;
      ["id", "name", "brand", "category", "price", "stock", "mrp", "description"].forEach((k) => (el.namedItem(k).value = p[k] ?? ""));
      el.active.checked = p.active; $("#product").scrollIntoView();
    }
    if (d.del && confirm("Delete this?")) { await api(`admin/${d.del}/${d.id}`, "DELETE"); refresh(); }
  });
  $("#panel").addEventListener("change", async (e) => {
    const id = e.target.dataset.order;
    if (id) { try { await api("admin/orders/" + id, "PUT", { status: e.target.value }); } finally { await refresh(); } }
  });
  window.onhashchange = () => openTab(location.hash.slice(1));
  await refresh();
  openTab(location.hash.slice(1));
})();
