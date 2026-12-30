// Bedient de echte app in een emulator via de WebView-debugger en controleert of ze werkt.
const list = await (await fetch('http://127.0.0.1:9222/json')).json();
const t = list.find(x => x.url.includes('/assets/www/')); if (!t) throw Error('pagina niet gevonden: ' + JSON.stringify(list));
const ws = new WebSocket(t.webSocketDebuggerUrl); await new Promise((r, j) => { ws.onopen = r; ws.onerror = j; });
let id = 0; const wait = new Map(), errors = [];
ws.onmessage = m => { const d = JSON.parse(m.data); if (d.id) wait.get(d.id)(d); else if (d.method === 'Runtime.exceptionThrown') errors.push(d.params.exceptionDetails.exception?.description || d.params.exceptionDetails.text); };
const send = (method, params = {}) => new Promise(r => { wait.set(++id, r); ws.send(JSON.stringify({ id, method, params })); });
const run = async e => { const r = await send('Runtime.evaluate', { expression: `(async()=>{${e}})()`, awaitPromise: true, returnByValue: true, userGesture: true }); if (r.result.exceptionDetails) throw Error(e + ' -> ' + (r.result.exceptionDetails.exception?.description || r.result.exceptionDetails.text)); return r.result.result.value; };
const sleep = ms => new Promise(r => setTimeout(r, ms)), ok = (n, v) => { console.log((v ? 'ok    ' : 'FOUT  ') + n); if (!v) process.exitCode = 1; };
const text = async (q, re, sec = 30) => { let m = ''; for (let i = 0; i < sec * 2; i++) { try { m = await run(`return document.querySelector('${q}')?.textContent||''`); } catch {} if (re.test(m)) return m; await sleep(500); } return 'TE LAAT: ' + m; };
const click = q => run(`const b=document.querySelector('${q}');if(!b)throw Error('knop ontbreekt: ${q}');b.click()`);
await send('Runtime.enable');
if (process.argv[2] === 'update') {
  await run(`KamerUpdater.pretend(0)`); await click('#menu'); await click('[data-x=upd]');
  let t = await text('#updt', /is er$/); ok('nieuwe versie gevonden: ' + t, /is er$/.test(t));
  await click('#updgo'); t = await text('#updt', /Bevestig|lukte/, 60);
  ok('opgehaald: ' + t, /Bevestig/.test(t)); ws.close(); process.exit();
}
if (process.argv[2] === 'drive1') { await click('#menu'); await click('[data-x=dvc]'); ws.close(); process.exit(); }
if (process.argv[2] === 'drive2') { let m = await text('#dvs', /^Gelijk/, 30); ok('bestand via Android gekozen: ' + m, /^Gelijk/.test(m)); ws.close(); process.exit(); }
if (process.argv[2] === 'drive3') {
  await run(`document.querySelector('[data-x=dvn]')||document.getElementById('menu').click()`); await click('[data-x=dvn]');
  let v = false; for (let i = 0; i < 30 && !v; i++) { await sleep(500); v = await run(`return JSON.parse(localStorage.getItem('kamerplan1')).rooms.some(r=>r.name==='Van toestel 2')`); }
  ok('kamer van een ander toestel overgenomen', v); await sleep(1500); ok('geen fouten ' + errors.join(' / '), !errors.length); await run(`document.getElementById('dx').click()`); ws.close(); process.exit();
}
if (process.argv[2] === 'artest') { await run(`KamerAr.test()`); console.log('proefmeting gestart'); ws.close(); process.exit(); }
if (process.argv[2] === 'ar') { await run(`KamerAr.start()`); console.log('camera gestart'); ws.close(); process.exit(); }
if (process.argv[2] === 'ai') {
  const J = JSON.stringify({ hoogte: 250, muren: ['A', 'B', 'C', 'D'].map((l, i) => ({ letter: l, lengte: i % 2 ? 300 : 400, hoek: 'rechts' })), op_de_muur: [{ muur: 'A', soort: 'Raam', van_links: 100, breedte: 150, hoogte: 120, vanaf_vloer: 90, zeker: true }], meubels: [{ soort: 'Bed 160', naam: 'Bed', muur: 'C', van_links: 100, breedte: 160, diepte: 200, hoogte: 50, zeker: true }] });
  await run(`if(document.getElementById('dlg').open)document.getElementById('dx').click()`); await click('#menu'); await click('[data-x=new]'); await click('[data-ob=ai]');
  ok('opdracht naar een AI-app', await run(`return !!document.querySelector('[data-x=stuur]')&&typeof KamerAndroid.sendText==='function'`));
  await run(`document.getElementById('at').value=${JSON.stringify(J)}`); await click('[data-x=kijk]'); await sleep(800); await click('[data-x=maak]'); await sleep(500);
  await run(`kamerAr({ok:true,h:251,pts:[[0,0],[410,2],[411,300],[1,301]]})`); await click('[data-x=maak]'); await sleep(300); ok('meting met de camera overgenomen', await run(`const r=JSON.parse(localStorage.getItem('kamerplan1')).rooms.at(-1);return r.h===251&&r.pts.length===4&&!!window.KamerAr`));
  ok('kamer uit foto\'s', await run(`const d=JSON.parse(localStorage.getItem('kamerplan1')),r=d.rooms.find(r=>r.h===250);return !!r&&r.open.length===1&&r.vars[0].items.length===1&&r.h===250`));
  await run(`document.querySelector('[data-o]')`); ok('geen fouten ' + errors.join(' / '), !errors.length); ws.close(); process.exit();
}
if (process.argv[2] === 'gedeeld') {
  const m = await text('#ar', /250 hoog/, 15); ok('gedeelde tekst komt aan: ' + m.slice(0, 60), /250 hoog/.test(m) && await run(`return document.getElementById('dlg').open`));
  await run(`document.getElementById('dx').click()`); ok('geen fouten ' + errors.join(' / '), !errors.length); ws.close(); process.exit();
}
if (process.argv[2] === 'kleur') {
  await run(`if(document.getElementById('dlg').open)document.getElementById('dx').click()`); await click('[data-mode=room]'); await click('[data-a=kleurf]'); ok('kleur uit foto', await run(`return /wit blad/.test(document.getElementById('db').textContent)`));
  await click('[data-x=live]'); { const m = await text('#kz', /^#[0-9a-f]{6}$/, 25); ok('kleur live met de camera: ' + m, /^#/.test(m)); if (!/^#/.test(m)) console.log('melding: ' + await run(`return document.getElementById('toast').textContent+' / '+(document.getElementById('kt9')?.textContent||'')`)); }
  await run(`document.getElementById('dx').click()`); await sleep(500); await click('[data-a=kleurf]'); ok('geen fouten ' + errors.join(' / '), !errors.length);
  await click('[data-x=maak]'); ws.close(); process.exit();
}
if (process.argv[2] === 'claude' || process.argv[2] === 'claude2') {
  const two = process.argv[2] === 'claude2', K = 'sk-ant-api03-' + 'nietecht'.repeat(6);
  await run(`if(document.getElementById('dlg').open)document.getElementById('dx').click()`);
  if (!two) ok('eerst geen sleutel', await run(`return KamerAi.hasKey()===false`));
  await click('#menu'); await click('[data-x=claude]');
  if (!two) { await run(`document.getElementById('ck').value='${K}';document.querySelector('#db form').requestSubmit()`); } else { ok('sleutel bewaard na herstart', await run(`return KamerAi.hasKey()===true`)); await click('[data-x=ctest]'); }
  const m = await text('#cr', /klopt niet|werkt|verbinding met/i, 40); ok('Claude antwoordt dat de testsleutel niet klopt: ' + m, /sleutel klopt niet/.test(m));
  ok('sleutel niet in de pagina', await run(`return !JSON.stringify({...localStorage}).includes('nietecht')&&!document.body.innerHTML.includes('nietecht')`));
  if (two) { await run(`KamerAi.clearKey()`); ok('sleutel gewist', await run(`return KamerAi.hasKey()===false`)); }
  await run(`document.getElementById('dx').click()`); ok('geen fouten ' + errors.join(' / '), !errors.length); ws.close(); process.exit();
}
if (process.argv[2] === 'tablet') {
  await run(`if(document.getElementById('dlg').open)document.getElementById('dx').click()`); await click('[data-mode=plan]'); await sleep(6000);
  ok('scherm ' + await run(`return innerWidth+' x '+innerHeight`), await run(`return document.body.classList.contains('tab')`));
  ok('meubelbak', await run(`return document.querySelectorAll('#lbl button').length>10`)); ok('3D naast het plan', await run(`return !!document.querySelector('#pv3 canvas')&&document.getElementById('plan').clientWidth>200`));
  ok('geen fouten ' + errors.join(' / '), !errors.length); ws.close(); process.exit();
}
if (process.argv[2] === 'telefoon') { ok('terug naar telefoon', await run(`return !document.body.classList.contains('tab')&&document.getElementById('lib').hidden`)); ok('geen fouten ' + errors.join(' / '), !errors.length); ws.close(); process.exit(); }
if (process.argv[2] === 'prijzen') {
  await run(`if(document.getElementById('dlg').open)document.getElementById('dx').click()`); await click('[data-mode=plan]'); await click('[data-a=prijs]'); ok('prijzen op één scherm', await run(`return document.querySelectorAll('[data-pq]').length>0`));
  await run(`const o=document.getElementById('po');if(o?.checked)o.click()`); ok('alle prijzen', await run(`return document.querySelectorAll('[data-pq]').length>150`)); await run(`document.getElementById('dx').click()`);
  await click('[data-mode=room]'); ok('stappen op Kamer', await run(`return document.querySelectorAll('.stapr button').length===4||!!document.querySelector('#panel')?.textContent.match(/voorbeeld/i)`)); ws.close(); process.exit();
}
if (process.argv[2] === 'foto') {
  await run(`if(document.getElementById('dlg').open)document.getElementById('dx').click()`); await click('[data-mode="3d"]'); await sleep(4000); await click('[data-a=photo]'); await sleep(2500);
  ok('foto: standpunten en beeld', await run(`return document.querySelectorAll('[data-vw] img').length>0&&document.getElementById('fi').src.length>20000&&/realistische interieurfoto/.test(document.getElementById('fp').value)`));
  await run(`for(const[k,v]of[['l','goud'],['f','breed'],['s','film']]){const e=document.getElementById('fo_'+k);e.value=v;e.dispatchEvent(new Event('change'))}`); ok('foto: keuzes in de opdracht', await run(`return /goudkleurig/.test(document.getElementById('fp').value)&&/16:9/.test(document.getElementById('fp').value)&&/analoge film/.test(document.getElementById('fp').value)`));
  await click('[data-x=deel]'); await sleep(2500); ok('geen fouten ' + errors.join(' / '), !errors.length); ws.close(); process.exit();
}
console.log(await run('return navigator.userAgent'));
ok('lettertypes uit de app', await run(`await document.fonts.ready;return [...document.fonts].some(f=>f.status==='loaded')`));
ok('plattegrond getekend', await run(`return document.querySelectorAll('#plan [data-i]').length>4`));
await click('[data-a=add]'); ok('IKEA-lijst', await run(`return document.querySelectorAll('.ik').length>30`)); await click('[data-t=gen]'); await click('[data-k=plant]');
ok('meubel toegevoegd en gekozen', /Plant/.test(await text('#panel h2', /Plant/, 5)));
ok('bewaard op het toestel', await run(`return JSON.parse(localStorage.getItem('kamerplan1')).rooms[0].vars.some(v=>v.items.filter(i=>i.kind==='plant').length>1)`));
await run(`document.querySelector('[data-a=r45]').click();document.querySelector('[data-a=r90]').click()`);
ok('meubel gedraaid', await run(`return document.getElementById('ia').value==='180'`));
await click('[data-mode="3d"]'); await sleep(5000);
ok('3D zonder internet', await run(`return !!window.THREE&&!!document.querySelector('#gl canvas')`));
await click('[data-a=eye]'); await sleep(1500); ok('rondkijken', await run(`return !!document.querySelector('[data-a=fwd]')`));
await click('[data-mode=plan]');
for (const x of ['json', 'png']) { await click('#menu'); await click(`[data-x=${x}]`); const m = await text('#dt', /geslaagd|opgeslagen/); ok(x + ': ' + m, /geslaagd$|^Afbeelding opgeslagen$/.test(m)); await click('[data-x=ok]'); }
await click('[data-mode=room]'); await click('[data-a=pdf]'); await click('#db button[type=submit]'); { const m = await text('#dt', /opgeslagen/); ok('pdf: ' + m, /^PDF opgeslagen$/.test(m)); } await click('[data-x=ok]');
await click('[data-mode=room]'); await click('[data-a=nameet]'); await click('[data-ok="w:0"]'); ok('nameten', /^1 van/.test(await text('#nmH b', /^1 van/, 5))); await run(`document.getElementById('dx').click()`);
ok('databank voor foto\'s', await run(`return (await indexedDB.databases()).some(d=>d.name==='kamerplan')`));
await click('[data-mode=plan]'); await click('[data-a=check]'); await click('[data-x=go]'); { const m = await text('#dt', /opgeslagen/); ok('controleplan: ' + m, /^Controleplan opgeslagen$/.test(m)); } await click('[data-x=ok]');
await click('[data-mode=room]'); await click('[data-a=sunon]'); ok('zonlicht', /Zon op/.test(await text('#suni', /Zon op/, 5))); await click('[data-a=sunoff]');
await click('[data-mode=plan]'); await click('[data-a=help]'); ok('indelingshulp', /Voorstel 1/.test(await text('.cmp', /Voorstel 1/, 60))); await click('[data-h="0"]');
await click('[data-mode=house]'); await sleep(500); ok('huisplan', await run(`return document.querySelectorAll('#plan [data-h]').length===1`)); await click('[data-mode=plan]');
await click('[data-a=add]'); await run(`[...document.querySelectorAll('#db [data-t]')].find(b=>b.textContent==='IKEA').click()`); await click('[data-g=Hanglampen]'); await click('.ik button'); ok('IKEA-lamp uit de lijst', /SINNERLIG/.test(await text('#panel h2', /SINNERLIG/, 5)));
await click('[data-mode=room]'); await click('[data-wall="0"]'); await click('[data-a=front]'); await run(`const e=document.getElementById('ftl');e.value='schouw';e.dispatchEvent(new Event('change'))`); await sleep(400);
await run(`const s=document.getElementById('fsv'),b=s.getBoundingClientRect(),f=(t,x,y)=>s.dispatchEvent(new PointerEvent(t,{pointerId:1,bubbles:true,clientX:b.left+b.width*x,clientY:b.top+b.height*y}));s.setPointerCapture=()=>{};f('pointerdown',.3,.9);f('pointermove',.5,.4);f('pointermove',.6,.2);f('pointerup',.6,.2)`);
ok('schouw getekend', /Schouw/.test(await text('#ff h2', /Schouw/, 5))); await click('[data-x=fok]');
await click('[data-mode="3d"]'); await sleep(3000); await run(`const b=document.querySelector('[data-a=oall]');if(!b)throw Error('knop Kasten openen ontbreekt');b.click()`); await sleep(1200); ok('kasten open in 3D', /sluiten/.test(await text('[data-a=oall]', /sluiten/, 5)));
await click('[data-a=stl]'); await click('[data-pr=mini]'); await text('[data-pl]', /opslaan/, 20); await click('[data-pl="0"]'); { const m = await text('#dt', /opgeslagen/); ok('mini-meubels: ' + m, /^Mini-meubels opgeslagen$/.test(m)); } await click('[data-x=ok]');
await click('[data-mode=room]'); await run(`document.querySelector('[data-a=none]')?.click()`); await click('[data-a=poster]'); await sleep(1000); await click('[data-x=pdf]'); { const m = await text('#dt', /opgeslagen/, 40); ok('poster: ' + m, /^Poster opgeslagen$/.test(m)); } await click('[data-x=ok]');
await click('[data-mode=plan]'); await run(`document.querySelector('[data-a=none]')?.click()`); await click('[data-a=cost]'); await click('[data-x=all]'); ok('kostenraming', /€/.test(await text('#cs b', /€/, 5))); await click('[data-x=pdf]'); { const m = await text('#dt', /opgeslagen/); ok('raming: ' + m, /^Raming opgeslagen$/.test(m)); } await click('[data-x=ok]');
await click('[data-mode=plan]'); await click('[data-a=list]'); await click('[data-li]'); ok('lijst wijst aan', await run(`return document.querySelectorAll('.ping').length===2`)); await click('[data-a=none]');
await click('[data-mode=plan]'); await click('[data-a=own]'); ok('beste zonder kopen', /Nu:|vrije loopvloer/.test(await text('#db', /vrije loopvloer/, 90))); await run(`document.getElementById('dx').click()`);
await click('[data-a=review]'); ok('laten nakijken', /Vraag het aan de AI/.test(await text('#db', /Vraag het/, 5))); await run(`document.getElementById('dx').click()`);
await click('[data-mode="3d"]'); await sleep(2500); await click('[data-a=glb]'); await click('[data-x=kijk]'); { const m = await text('#dt', /opgeslagen/, 40); ok('kijkbestand: ' + m, /^Kijkbestand opgeslagen$/.test(m)); } await click('[data-x=ok]'); await click('[data-a=glb]'); await click('[data-x=glb]'); { const m = await text('#dt', /opgeslagen/, 40); ok('Blender: ' + m, /^3D-bestand opgeslagen$/.test(m)); } await click('[data-x=ok]');
await run(`document.querySelector('[data-a=eye]')?.click()`); await sleep(800); ok('joystick', await run(`const j=document.getElementById('joy');return !j.hidden&&j.getBoundingClientRect().width>100`)); await click('[data-a=eyeoff]');
await run(`kamerAr({ok:true,h:251,pts:[[0,0],[410,2],[411,300],[1,301]],el:[{k:'win',w:0,t0:100,t1:220,z0:90,z1:210},{k:'sock',w:1,t0:50,t1:50,z0:30,z1:30}],fu:[{p:[[100,240],[200,240],[100,299]],h:75}]})`); await click('[data-x=maak]'); await sleep(400); ok('ramen en meubels met de camera', await run(`const r=JSON.parse(localStorage.getItem('kamerplan1')).rooms.at(-1);return r.open.length===2&&r.vars[0].items.length===1`));
await run(`kamerAr({ok:true,h:250,pts:[[0,0],[250,0],[250,300],[0,300]],el:[{k:'rad',w:1,t0:50,t1:150,z0:10,z1:70,d:11}],fu:[],ph:[{w:0,q:[[50,50,100,900],[150,50,500,900],[150,150,500,500],[50,150,100,500]]}]})`); await run(`const e=document.getElementById('gt');e.value='vast';e.dispatchEvent(new Event('change'))`); await click('[data-x=maak]'); await sleep(500); ok('kamer in twee delen', await run(`const r=JSON.parse(localStorage.getItem('kamerplan1')).rooms.at(-1);return / samen$/.test(r.name)&&r.open.some(o=>o.type==='rad'&&o.dep===11)&&KamerAr.photo(0)===''`));
await run(`kamerAr({ok:true,proef:[82,83.5]})`); ok('proefmeting', await run(`const e=document.getElementById('pl');e.value='83';e.dispatchEvent(new Event('input'));return /Goed genoeg|Bruikbaar/.test(document.getElementById('pr').textContent)`)); await run(`document.getElementById('dx').click()`);
await run(`document.dispatchEvent(new Event('visibilitychange'))`);
await click('#menu');
ok('geen fouten ' + errors.join(' / '), !errors.length);
ws.close();
