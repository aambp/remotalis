// Prototype : liste de machines locale, sans mot de passe. La connexion à la passerelle reste à brancher.
const KEY_MACHINES = 'remotalis.machines';
const KEY_GATEWAY = 'remotalis.gateway';

const $ = (id) => document.getElementById(id);
const load = (k, d) => { try { return JSON.parse(localStorage.getItem(k)) ?? d; } catch { return d; } };
const save = (k, v) => localStorage.setItem(k, JSON.stringify(v));
let machines = load(KEY_MACHINES, []);
let editing = -1;

const DEFAULT_PORTS = { vnc: 5900, rdp: 3389, ssh: 22 };
const PROTO = { vnc: 'VNC', rdp: 'RDP', ssh: 'SSH' };

function render() {
  const list = $('machine-list');
  list.replaceChildren();
  $('empty').hidden = machines.length > 0;
  machines.forEach((m, i) => {
    const li = document.createElement('li');
    const left = document.createElement('div');
    const name = document.createElement('div');
    name.textContent = m.name;
    const sub = document.createElement('div');
    sub.className = 'sub';
    sub.textContent = `${PROTO[m.protocol]} · ${m.host}:${m.port || DEFAULT_PORTS[m.protocol]}`;
    left.append(name, sub);
    const edit = document.createElement('button');
    edit.className = 'ghost';
    edit.textContent = 'Modifier';
    edit.addEventListener('click', (e) => { e.stopPropagation(); openMachine(i); });
    li.append(left, edit);
    li.addEventListener('click', () => connect(i));
    list.append(li);
  });
}

function openMachine(i) {
  editing = i;
  const form = $('form-machine');
  form.reset();
  const m = i >= 0 ? machines[i] : { protocol: 'vnc' };
  for (const [k, v] of Object.entries(m)) if (form.elements[k]) form.elements[k].value = v ?? '';
  $('dlg-machine').showModal();
}

$('btn-add').addEventListener('click', () => openMachine(-1));
$('btn-save').addEventListener('click', (e) => {
  const f = $('form-machine');
  if (!f.reportValidity()) { e.preventDefault(); return; }
  const data = Object.fromEntries(new FormData(f));
  data.port = data.port ? Number(data.port) : '';
  if (editing >= 0) machines[editing] = data; else machines.push(data);
  save(KEY_MACHINES, machines);
  render();
});

function connect(i) {
  const m = machines[i];
  $('machines').hidden = true;
  $('session').hidden = false;
  $('session-title').textContent = m.name;
  $('session-state').textContent = 'Hors ligne';
  // TODO : ouvrir la connexion WebSocket vers la passerelle (réglage gateway) et transmettre le protocole.
}

$('btn-back').addEventListener('click', () => {
  $('session').hidden = true;
  $('machines').hidden = false;
});

$('btn-settings').addEventListener('click', () => {
  $('dlg-settings').querySelector('input[name=gateway]').value = localStorage.getItem(KEY_GATEWAY) || '';
  $('dlg-settings').showModal();
});
$('btn-save-settings').addEventListener('click', () => {
  const v = $('dlg-settings').querySelector('input[name=gateway]').value.trim();
  if (v) localStorage.setItem(KEY_GATEWAY, v); else localStorage.removeItem(KEY_GATEWAY);
});

if ('serviceWorker' in navigator) {
  navigator.serviceWorker.register('sw.js').catch(() => {});
}
render();
