const { chromium, devices } = require('playwright');
// Test navigateur (Playwright). Prérequis : passerelle sur 127.0.0.1:6080 avec les cibles de test,
// x11vnc sur 5901 (mot de passe testpass1), faux serveur ARD sur 5902 (testuser/testpass).
// Usage : REMOTALIS_TOKEN=... node test/e2e-browser.cjs
const token = process.env.REMOTALIS_TOKEN;
if (!token) { console.error('REMOTALIS_TOKEN manquant'); process.exit(1); }
async function connect(page, targetName, creds) {
  await page.goto('http://127.0.0.1:6080/');
  await page.evaluate((t) => localStorage.setItem('remotalis.token', t), token);
  await page.reload();
  await page.waitForSelector('#machine-list li', { timeout: 10000 });
  await page.locator('#machine-list li', { hasText: targetName }).click();
  await page.waitForSelector('#dlg-cred[open]', { timeout: 10000 });
  if (creds.username !== undefined) await page.fill('#form-cred input[name=username]', creds.username);
  await page.fill('#form-cred input[name=password]', creds.password);
  await page.click('#form-cred button[value=ok]');
}
(async () => {
  const browser = await chromium.launch();
  const out = {};
  for (const [label, opts] of [['mac', { viewport: { width: 1440, height: 900 }, deviceScaleFactor: 2 }], ['iphone', devices['iPhone 14']]]) {
    const ctx = await browser.newContext(opts);
    const page = await ctx.newPage();
    const errs = [];
    page.on('pageerror', (e) => errs.push(e.message));
    await connect(page, 'Mac de test', { username: 'testuser', password: 'testpass' });
    await page.waitForFunction(() => document.getElementById('session-state').textContent === 'Connecté', null, { timeout: 15000 });
    await page.waitForTimeout(800);
    await page.screenshot({ path: `/tmp/remotalis-test/${label}-ard-ok.png` });
    out[label + '-ard'] = await page.textContent('#session-state');
    // Retour, puis cible VNC classique avec un bon mot de passe
    await page.click('#btn-back');
    await connect(page, 'Serveur de test', { password: 'testpass1' });
    await page.waitForFunction(() => document.getElementById('session-state').textContent === 'Connecté', null, { timeout: 15000 });
    await page.waitForTimeout(1200);
    await page.screenshot({ path: `/tmp/remotalis-test/${label}-vnc-desktop.png` });
    out[label + '-vnc'] = await page.textContent('#session-state');
    out[label + '-errs'] = errs;
    await ctx.close();
  }
  console.log(JSON.stringify(out));
  await browser.close();
})().catch((e) => { console.error('ECHEC', e.message); process.exit(1); });
