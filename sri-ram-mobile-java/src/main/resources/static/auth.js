(async () => {
  await ready;
  const login = $("#login"), reset = $("#newpass");
  if (login) {
    if (user) return (location.href = isAdmin ? "admin.html" : "index.html");
    login.onsubmit = async (e) => {
      e.preventDefault();
      const path = e.submitter?.value === "signup" ? "signup" : "login";
      const { admin } = await api(path, "POST", Object.fromEntries(new FormData(login)));
      location.href = admin ? "admin.html" : "index.html";
    };
    $("#forgot").onclick = () => forgotPassword(login.email.value);
  }
  if ($("#myorders")) {
    if (!user) return (location.href = "auth.html");
    $("#who").textContent = "User ID: " + user.email;
    $("#logout").onclick = async () => { await api("logout", "POST"); location.href = "index.html"; };
    const [notes, wish, products, orders] = await Promise.all([api("notifications"), api("wishlist"), api("products"), api("orders")]);
    const link = (id, text) => `<div class="row"><a href="product.html?id=${id}">${esc(text)}</a></div>`;
    $("#notelist").innerHTML = notes.items.map((n) => link(n.product_id, n.message)).join("") || "<p>No notifications yet.</p>";
    await api("notifications/read", "POST");
    $("#wishlist").innerHTML = products.filter((p) => wish.includes(p.id)).map((p) => link(p.id, p.name + " - " + money(p.price))).join("") || "<p>Your wishlist is empty.</p>";
    const steps = ["New", "Shipped", "Delivered"];
    $("#myorders").innerHTML = orders.map((o) => `<div class="row"><span><b>#${o.id}</b> ${o.items.map((i) => `<a href="product.html?id=${i.id}">${esc(i.name)}</a> × ${i.qty}`).join(", ")}<br>
      <small>${o.status === "Cancelled" ? "Cancelled" : steps.map((s, i) => (i <= steps.indexOf(o.status) ? "● " : "○ ") + (s === "New" ? "Ordered" : s)).join(" — ")}</small></span>
      <b>${money(o.total)}</b>${o.status === "New" ? `<button class="alt" data-cancel="${o.id}">Cancel order</button>` : ""}</div>`).join("") || "<p>No orders yet.</p>";
    $("#myorders").onclick = async (e) => {
      const id = e.target.dataset.cancel;
      if (id && confirm("Cancel this order?")) { await api(`orders/${id}/cancel`, "POST"); location.reload(); }
    };
  }
  if (reset) reset.onsubmit = async (e) => {
    e.preventDefault();
    const q = new URLSearchParams(location.search);
    await api("reset", "POST", { token: q.get("token"), password: reset.password.value });
    say("Password changed.");
    setTimeout(() => (location.href = q.get("from") === "admin" ? "admin.html" : "auth.html"), 1500);
  };
})();
