(function () {
  "use strict";
  const fragment = location.hash.startsWith("#access=") ? location.hash.slice(8) : "";
  let token = /^[A-Za-z0-9_-]{43}$/.test(fragment) ? fragment : "";
  if (fragment) history.replaceState(null, "", location.pathname);
  async function request(path, body) {
    if (!token) throw new Error("Для подключения открой новую ссылку из /riftadmin editor web.");
    const response = await fetch(path, { method: body ? "POST" : "GET", headers: { Authorization: "Bearer " + token, ...(body ? { "Content-Type": "application/json" } : {}) }, body: body ? JSON.stringify(body) : undefined, credentials: "omit", cache: "no-store" });
    const text = await response.text();
    if (response.status === 401) token = "";
    if (!response.ok) throw new Error(text);
    return text;
  }
  window.RiftConnection = {
    available: !!token,
    load: async () => window.RiftEditor.parse(await request("/api/drafts")),
    send: (drafts, replace) => request("/api/import" + (replace ? "?replace=true" : ""), window.RiftEditor.bundle(drafts))
  };
})();
