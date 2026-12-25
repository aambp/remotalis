// Version web : liste des cibles autorisées par la passerelle, puis session VNC via noVNC.
// Le jeton et les identifiants restent sur l'appareil ou sont saisis à chaque connexion.
const KEY_TOKEN = 'remotalis.token';
const $ = (id) => document.getElementById(id);
let RFB = null;
let rfb = null;

async function loadRfb() {
  if (!RFB) RFB = (await import('./vendor/novnc/core/rfb.js')).default;
  return RFB;
}

function setStatus(text) { $('status').textContent = text; }

async function loadTargets() {
  const token = localStorage.getItem(KEY_TOKEN);
  const list = $('machine-list');
  list.replaceChildren();
  $('empty').hidden = true;
  if (!token) { setStatus('Ajoute le jeton d\'accès dans les réglages.'); return; }
  setStatus('Chargement…');
  try {
    const res = await fetch('api/targets', { headers: { Authorization: `Bearer ${token}` }, cache: 'no-store' });
    if (res.status === 401) { setStatus('Jeton refusé par la passerelle.'); return; }
    if (!res.ok) { setStatus(`Passerelle indisponible (${res.status}).`); return; }
    const targets = await res.json();
    setStatus('');
    $('empty').hidden = targets.length > 0;
    for (const t of targets) {
      const li = document.createElement('li');
      const name = document.createElement('div');
      name.textContent = t.name;
      const sub = document.createElement('div');
      sub.className = 'sub';
      sub.textContent = 'Partage d\'écran (VNC)';
      li.append(name, sub);
      li.tabIndex = 0;
      li.addEventListener('click', () => openSession(t));
      li.addEventListener('keydown', (e) => { if (e.key === 'Enter') openSession(t); });
      list.append(li);
    }
  } catch {
    setStatus('Passerelle injoignable. Vérifie le réseau ou le VPN.');
  }
}

function askCredentials(types) {
  return new Promise((resolve) => {
    const dlg = $('dlg-cred');
    const form = $('form-cred');
    form.reset();
    form.elements.username.closest('label').hidden = !types.includes('username');
    dlg.onclose = () => resolve(dlg.returnValue === 'ok' ? { username: form.elements.username.value, password: form.elements.password.value } : null);
    dlg.showModal();
  });
}

async function openSession(target) {
  $('machines').hidden = true;
  $('session').hidden = false;
  $('session-title').textContent = target.name;
  setState('Connexion…');
  const RFBClass = await loadRfb();
  const token = localStorage.getItem(KEY_TOKEN) || '';
  const scheme = location.protocol === 'https:' ? 'wss:' : 'ws:';
  const url = `${scheme}//${location.host}/ws/vnc/${encodeURIComponent(target.id)}?token=${encodeURIComponent(token)}`;
  if (rfb) rfb.disconnect();
  rfb = new RFBClass($('screen'), url, { wsProtocols: ['binary'] });
  // Cible Mac avec compte : n'accepter que l'authentification Apple (type 30), sinon échec explicite.
  if (target.auth === 'ard') rfb._isSupportedSecurityType = (t) => t === 30;
  rfb.scaleViewport = true;
  rfb.resizeSession = false;
  rfb.addEventListener('credentialsrequired', async (e) => {
    const creds = await askCredentials(e.detail.types);
    if (creds) rfb.sendCredentials(creds); else rfb.disconnect();
  });
  rfb.addEventListener('connect', () => setState('Connecté'));
  rfb.addEventListener('securityfailure', (e) => setState(`Échec d'authentification (${e.detail.reason || 'refusé'})`));
  rfb.addEventListener('disconnect', (e) => setState(e.detail.clean ? 'Déconnecté' : 'Connexion perdue'));
}

function setState(text) { $('session-state').textContent = text; }

$('btn-back').addEventListener('click', () => {
  if (rfb) rfb.disconnect();
  rfb = null;
  $('session').hidden = true;
  $('machines').hidden = false;
});

$('btn-settings').addEventListener('click', () => {
  $('dlg-settings').querySelector('input[name=token]').value = localStorage.getItem(KEY_TOKEN) || '';
  $('dlg-settings').showModal();
});
$('btn-save-settings').addEventListener('click', () => {
  const v = $('dlg-settings').querySelector('input[name=token]').value.trim();
  if (v) localStorage.setItem(KEY_TOKEN, v); else localStorage.removeItem(KEY_TOKEN);
  setTimeout(loadTargets, 0);
});

if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
loadTargets();
