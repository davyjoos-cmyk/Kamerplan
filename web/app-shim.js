// Alleen in de Android-app: geeft de webpagina dezelfde bewaarfunctie als op claude.ai,
// maar dan via Android (map Download/Kamerplan).
(() => {
  const A = window.KamerAndroid;
  if (!A) return;
  const b64 = u => { let s = ''; for (let i = 0; i < u.length; i += 8190) s += String.fromCharCode.apply(null, u.subarray(i, i + 8190)); return btoa(s); };
  let busy = Promise.resolve(), saving = 0;
  const save = ({ filename, data }) => { saving++; return busy = busy.catch(() => {}).then(async () => {
    const u = new Uint8Array(await new Blob([data]).arrayBuffer());
    const fail = () => { throw new Error('unavailable'); };
    if (!A.begin(String(filename))) fail();
    for (let i = 0; i < u.length; i += 1572864) {           // veelvoud van 3: geen opvulling in base64
      if (!A.chunk(b64(u.subarray(i, i + 1572864)))) { A.abort(); fail(); }
      await new Promise(r => setTimeout(r));
    }
    if (!A.finish()) fail();
    return { status: 'saved' };
  }).finally(() => saving--); };
  // Automatische back-up: stil op de achtergrond, vervangt het bestand van dezelfde weekdag.
  window.kamerAuto = (name, text) => {
    if (saving || !A.beginAuto) return false;
    try {
      const u = new TextEncoder().encode(text);
      if (!A.beginAuto(name)) return false;
      for (let i = 0; i < u.length; i += 1572864) if (!A.chunk(b64(u.subarray(i, i + 1572864)))) { A.abort(); return false; }
      return !!A.finish();
    } catch (e) { return false; }
  };
  window.claude = { use: async n => n === 'downloads' ? { save } : null };
})();
