/* Yallah Nsafro — user administration (admin.html).
   What is shown depends on the signed-in account's permissions, but this is only convenience:
   every action is re-checked by the Java backend (AuthService), which is what actually protects it. */
(function () {
  "use strict";
  const { $, esc, toast, api, can, getUser, openAuth } = window.YN;
  const ROLE_LABEL = { TRAVELER: "Traveler", SUPPORT: "Support", ADMIN: "Administrator" };
  const ROLE_TEXT = {
    TRAVELER: "Searches live prices and manages their own account. Every new sign-up starts here.",
    SUPPORT: "Help desk: can see accounts and unlock accounts locked after too many failed logins.",
    ADMIN: "Everything, including enabling/disabling accounts, assigning roles and reading the audit trail."
  };
  let users = [], roles = [];

  const fmtDate = (iso) => iso ? new Date(iso).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" }) : "—";

  function gate(html) {
    $("#adminGate").innerHTML = html;
    $("#adminGate").hidden = false;
    $("#adminPanel").hidden = true;
  }

  async function start() {
    const me = getUser();
    if (!me) {
      gate(`<h3>Sign in to continue.</h3><p>This page is for the Yallah Nsafro team.</p>
            <button class="btn btn-terra" id="gateLogin" type="button">Sign in</button>`);
      $("#gateLogin").addEventListener("click", () => openAuth("login", "Sign in with a Support or Administrator account."));
      return;
    }
    if (!can("USERS_READ")) {
      gate(`<h3>You don't have access to this page.</h3>
            <p>Your account is a ${esc(ROLE_LABEL[me.role] || me.role)}. Ask an administrator if you need more access.</p>
            <a class="btn btn-ghost" href="index.html">Back to the site</a>`);
      return;
    }
    $("#adminGate").hidden = true;
    $("#adminPanel").hidden = false;
    await loadUsers();
    if (can("AUDIT_READ")) { $("#auditWrap").hidden = false; loadAudit(); }
  }

  async function loadUsers() {
    const r = await api("GET", "/api/admin/users");
    if (!r.ok) { gate(`<h3>Could not load accounts.</h3><p>${esc((r.data && r.data.error) || "Please try again.")}</p>`); return; }
    users = r.data.users || []; roles = r.data.roles || [];
    $("#roleLegend").innerHTML = roles.map((ro) => `<div class="role-card">
        <span class="role-chip role-${esc(ro.name.toLowerCase())}">${esc(ROLE_LABEL[ro.name] || ro.name)}</span>
        <p>${esc(ROLE_TEXT[ro.name] || "")}</p>
        <small>${ro.permissions.map(esc).join(" · ")}</small></div>`).join("");
    renderUsers();
  }

  function renderUsers() {
    const me = getUser(), q = ($("#userFilter").value || "").trim().toLowerCase();
    const list = users.filter((u) => !q || (u.name + " " + u.email + " " + u.role).toLowerCase().includes(q));
    $("#userRows").innerHTML = list.map((u) => {
      const self = me && u.id === me.id;
      const roleCell = can("ROLES_ASSIGN") && !self
        ? `<select data-role="${esc(u.id)}" aria-label="Role for ${esc(u.email)}">${roles.map((ro) =>
            `<option value="${esc(ro.name)}"${ro.name === u.role ? " selected" : ""}>${esc(ROLE_LABEL[ro.name] || ro.name)}</option>`).join("")}</select>`
        : `<span class="role-chip role-${esc(u.role.toLowerCase())}">${esc(ROLE_LABEL[u.role] || u.role)}</span>${self ? " <small>(you)</small>" : ""}`;
      const status = !u.enabled ? `<span class="status-pill off">Disabled</span>`
        : u.locked ? `<span class="status-pill warn">Locked</span>` : `<span class="status-pill on">Active</span>`;
      const actions = [];
      if (u.locked && can("USERS_UNLOCK")) actions.push(`<button class="btn btn-ghost btn-small" data-unlock="${esc(u.id)}" type="button">Unlock</button>`);
      if (can("USERS_MANAGE") && !self) actions.push(u.enabled
        ? `<button class="btn btn-ghost btn-small" data-status="${esc(u.id)}" data-enable="false" type="button">Disable</button>`
        : `<button class="btn btn-dark btn-small" data-status="${esc(u.id)}" data-enable="true" type="button">Enable</button>`);
      return `<tr><td>${esc(u.name)}</td><td>${esc(u.email)}</td><td>${roleCell}</td><td>${status}</td>
        <td>${esc(fmtDate(u.lastLoginAt))}</td><td class="admin-actions">${actions.join(" ")}</td></tr>`;
    }).join("") || `<tr><td colspan="6">No accounts match.</td></tr>`;
  }

  async function loadAudit() {
    const r = await api("GET", "/api/admin/audit");
    if (!r.ok) return;
    $("#auditRows").innerHTML = (r.data.events || []).map((e) => `<tr>
      <td>${esc(fmtDate(e.at))}</td><td><code>${esc(e.action)}</code></td><td>${esc(e.actor || "—")}</td>
      <td>${esc(e.target || "—")}</td><td>${esc(e.ip || "")}</td><td>${esc(e.detail || "")}</td></tr>`).join("");
  }

  function replaceUser(u) {
    users = users.map((x) => (x.id === u.id ? u : x));
    renderUsers();
    if (can("AUDIT_READ")) loadAudit();
  }

  document.addEventListener("DOMContentLoaded", () => {
    $("#userFilter").addEventListener("input", renderUsers);

    $("#userRows").addEventListener("change", async (e) => {
      const sel = e.target.closest("select[data-role]"); if (!sel) return;
      const u = users.find((x) => x.id === sel.dataset.role); if (!u) return;
      const role = sel.value;
      if (!confirm(`Change ${u.email} from ${ROLE_LABEL[u.role] || u.role} to ${ROLE_LABEL[role] || role}?`)) { sel.value = u.role; return; }
      const r = await api("POST", "/api/admin/users/role", { userId: u.id, role });
      if (!r.ok) { sel.value = u.role; toast((r.data && r.data.error) || "Role not changed."); return; }
      replaceUser(r.data.user); toast(`${u.email} is now ${ROLE_LABEL[role] || role}.`);
    });

    $("#userRows").addEventListener("click", async (e) => {
      const unlock = e.target.closest("[data-unlock]");
      const status = e.target.closest("[data-status]");
      if (unlock) {
        const r = await api("POST", "/api/admin/users/unlock", { userId: unlock.dataset.unlock });
        if (!r.ok) { toast((r.data && r.data.error) || "Could not unlock."); return; }
        replaceUser(r.data.user); toast("Account unlocked.");
      } else if (status) {
        const enable = status.dataset.enable === "true";
        const u = users.find((x) => x.id === status.dataset.status); if (!u) return;
        if (!enable && !confirm(`Disable ${u.email}? They are signed out everywhere and can't log in until re-enabled.`)) return;
        const r = await api("POST", "/api/admin/users/status", { userId: u.id, enabled: enable });
        if (!r.ok) { toast((r.data && r.data.error) || "Could not change status."); return; }
        replaceUser(r.data.user); toast(enable ? "Account enabled." : "Account disabled.");
      }
    });

    // Render once the session is known, and again only if a different account signs in or out.
    let shownFor;
    const maybeStart = () => {
      const id = getUser() ? getUser().id : null;
      if (id === shownFor) return;
      shownFor = id; start();
    };
    YN.whenUserReady().then(maybeStart);
    document.addEventListener("yn:user", maybeStart);
  });
})();
