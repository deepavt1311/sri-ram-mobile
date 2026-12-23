window.API_BASE = window.location.hostname === "localhost" && window.location.protocol === "http:"
    ? ""
    : "https://sri-ram-mobile.onrender.com";

const $ = (s) => document.querySelector(s);
const money = (n) => "₹" + Number(n).toLocaleString("en-IN");
// Escape all database text before putting it in the page.
const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
// Calls the Java backend. An object body is sent as JSON, FormData as a file upload.
async function api(path, method = "GET", body) {
  const headers = { "X-Requested-With": "fetch" };
  if (body && !(body instanceof FormData)) { headers["Content-Type"] = "application/json"; body = JSON.stringify(body); }
  const res = await fetch(window.API_BASE + "/api/" + path, { method, headers, body, credentials: "include" });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) { say(data.error || "Something went wrong"); throw new Error(data.error); }
  return data;
}
const say = (t) => { const m = $("#msg"); if (m) m.textContent = t; };
let shop = {}, user = null, isAdmin = false;

$("header").innerHTML = `
  <a class="logo" href="index.html"><img class="shoplogo" src="logo.png" alt="">Sri Ram Mobile</a>
  <form action="index.html" class="search"><input name="q" type="search" placeholder="Search for mobiles, brands and more"></form>
  <nav>
    <a id="bell" href="account.html" aria-label="Notifications"><i class="fa-regular fa-bell"></i><sup></sup></a>
    <a id="authlink" href="auth.html"><i class="fa-regular fa-user"></i> Login</a>
    <a id="adminlink" href="admin.html" hidden><i class="fa-solid fa-table-cells-large"></i> Admin</a>
    <a href="cart.html"><i class="fa-solid fa-cart-shopping"></i> Cart <span id="count"></span></a>
  </nav>`;
document.body.insertAdjacentHTML("beforeend",
    `<a id="wa" href="#" target="_blank" rel="noopener" aria-label="Chat with us on WhatsApp"><i class="fa-brands fa-whatsapp"></i></a>`);
$("#wa").onclick = (e) => {
  if (!shop.whatsapp) { e.preventDefault(); alert("The shop's WhatsApp number is not set yet."); }
};

const ready = (async () => {
  shop = await api("shop");
  if (shop.logo_url === "") document.querySelectorAll(".shoplogo").forEach((i) => (i.hidden = true));
  if (shop.logo_url) document.querySelectorAll(".shoplogo").forEach((i) => (i.src = shop.logo_url));
  if (shop.whatsapp) $("#wa").href = `https://wa.me/${shop.whatsapp}?text=${encodeURIComponent("Hello Sri Ram Mobile, I need help.")}`;
  const me = await api("me");
  if (!me.email) return;
  user = me; isAdmin = me.admin;
  $("#authlink").innerHTML = `<i class="fa-regular fa-user"></i> Account`;
  $("#authlink").href = "account.html";
  $("#adminlink").hidden = !isAdmin;
  if (isAdmin) {
    const orders = await api("admin/orders");
    $("#bell sup").textContent = orders.filter((o) => o.status === "New").length || "";
    $("#bell").href = "admin.html#orders";
  } else {
    $("#bell sup").textContent = (await api("notifications")).unread || "";
  }
})();

async function forgotPassword(email, from) {
  if (!email) return say("Type your email first, then press Forgot password.");
  say((await api("forgot", "POST", { email, from })).message);
}
