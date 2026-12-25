// Faux serveur VNC avec authentification Apple Remote Desktop (type 30), pour les tests uniquement.
// Protocole : voir ardAuth() dans l'appli Android et _negotiateARDAuth() dans noVNC.
// Usage : node test/fake-ard-server.mjs <port> <utilisateur> <mot_de_passe>
import net from 'node:net';
import crypto from 'node:crypto';

const [port = 5902, expectUser = 'testuser', expectPass = 'testpass'] = process.argv.slice(2);
const KEY_LEN = 16; // 128 bits : longueur de clé usuelle côté Mac

// Nombre premier de 128 bits généré une fois, et générateur 2.
const PRIME = crypto.generatePrimeSync(128, { bigint: true });
const GEN = 2n;

function toBytes(n, len) {
  const hex = n.toString(16).padStart(len * 2, '0');
  return Buffer.from(hex, 'hex');
}
function fromBytes(buf) { return BigInt('0x' + buf.toString('hex')); }
function modpow(b, e, m) {
  let r = 1n; b %= m;
  while (e > 0n) { if (e & 1n) r = (r * b) % m; b = (b * b) % m; e >>= 1n; }
  return r;
}

const server = net.createServer((sock) => {
  let buf = Buffer.alloc(0);
  let stage = 'clientver';
  sock.write('RFB 003.889\n'); // le serveur parle en premier
  let priv, pub;
  const need = (n) => buf.length >= n;
  const take = (n) => { const out = buf.subarray(0, n); buf = buf.subarray(n); return out; };

  const pump = () => {
    for (;;) {
      if (stage === 'clientver') {
        if (!need(12)) return;
        take(12);
        sock.write(Buffer.from([1, 30])); // une seule méthode : ARD
        stage = 'type';
      } else if (stage === 'type') {
        if (!need(1)) return;
        const t = take(1)[0];
        if (t !== 30) { console.log('FAIL type ' + t); sock.destroy(); return; }
        priv = BigInt('0x' + crypto.randomBytes(KEY_LEN).toString('hex')) % PRIME;
        pub = modpow(GEN, priv, PRIME);
        const hdr = Buffer.alloc(4); hdr.writeUInt16BE(Number(GEN), 0); hdr.writeUInt16BE(KEY_LEN, 2);
        sock.write(Buffer.concat([hdr, toBytes(PRIME, KEY_LEN), toBytes(pub, KEY_LEN)]));
        stage = 'creds';
      } else if (stage === 'creds') {
        if (!need(128 + KEY_LEN)) return;
        const enc = take(128);
        const clientPub = fromBytes(take(KEY_LEN));
        const shared = modpow(clientPub, priv, PRIME);
        const key = crypto.createHash('md5').update(toBytes(shared, KEY_LEN)).digest();
        const decipher = crypto.createDecipheriv('aes-128-ecb', key, null);
        decipher.setAutoPadding(false);
        const plain = Buffer.concat([decipher.update(enc), decipher.final()]);
        const user = plain.subarray(0, 64).toString('utf8').split('\0')[0];
        const pass = plain.subarray(64, 128).toString('utf8').split('\0')[0];
        const ok = user === expectUser && pass === expectPass;
        console.log(ok ? 'AUTH OK' : `AUTH FAIL (${user})`);
        const res = Buffer.alloc(4); res.writeUInt32BE(ok ? 0 : 1, 0);
        sock.write(res);
        if (!ok) { sock.destroy(); return; }
        stage = 'init';
      } else if (stage === 'init') {
        if (!need(1)) return;
        take(1); // ClientInit
        const head = Buffer.alloc(4); head.writeUInt16BE(640, 0); head.writeUInt16BE(480, 2);
        const pf = Buffer.from([32, 24, 0, 1, 0, 255, 0, 255, 0, 255, 16, 8, 0, 0, 0, 0]);
        const name = Buffer.from('fake-ard');
        const nl = Buffer.alloc(4); nl.writeUInt32BE(name.length, 0);
        sock.write(Buffer.concat([head, pf, nl, name]));
        stage = 'done';
      } else {
        // Le client envoie ses messages ; on les ignore.
        if (buf.length) buf = Buffer.alloc(0);
        return;
      }
    }
  };
  sock.on('data', (d) => { buf = Buffer.concat([buf, d]); pump(); });
  sock.on('error', () => {});
});

server.listen(Number(port), '127.0.0.1', () => console.log(`fake ARD sur ${port}`));
