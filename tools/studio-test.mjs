// Drives the built studio in a headless Chromium through its debugging port; needs no packages.
// node tools/studio-test.mjs <chromium> [screenshot folder] [client.jar]
import { spawn } from 'node:child_process';
import { mkdtempSync, writeFileSync, readFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import assert from 'node:assert/strict';

const [, , browser, shots, jar] = process.argv, root = resolve(import.meta.dirname, '..');
const profile = mkdtempSync(join(tmpdir(), 'trellis-studio-'));
const p = spawn(browser, ['--headless', '--remote-debugging-port=0', '--user-data-dir=' + profile, '--window-size=1400,900', '--no-first-run', 'about:blank'], { stdio: ['ignore', 'ignore', 'pipe'] });
const url = await new Promise((ok, no) => { let s = ''; p.stderr.on('data', d => { s += d; const m = s.match(/ws:\/\/\S+/); if (m) ok(m[0]); }); p.on('exit', () => no(new Error(s))); });
const ws = new WebSocket(url); await new Promise(ok => ws.onopen = ok);
let n = 0, session; const waiting = new Map(), errors = [], requests = [];
ws.onmessage = e => {
  const m = JSON.parse(e.data);
  if (m.id) { const [ok, no] = waiting.get(m.id); waiting.delete(m.id); m.error ? no(new Error(m.error.message)) : ok(m.result); }
  else if (m.method === 'Runtime.exceptionThrown') errors.push(m.params.exceptionDetails.exception?.description ?? m.params.exceptionDetails.text);
  else if (m.method === 'Network.requestWillBeSent') requests.push(m.params.request.url);
};
const send = (method, params = {}) => new Promise((ok, no) => { waiting.set(++n, [ok, no]); ws.send(JSON.stringify({ id: n, method, params, sessionId: session })); });
const js = async code => { const r = await send('Runtime.evaluate', { expression: `(async()=>{const $=i=>document.getElementById(i),wait=ms=>new Promise(r=>setTimeout(r,ms)),press=t=>{const b=[...document.querySelectorAll('#modal button')].find(b=>b.textContent.startsWith(t));if(!b)throw new Error('no button '+t);b.click();};${code}})()`, awaitPromise: true, returnByValue: true }); if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description); return r.result.value; };
const shot = async name => { if (shots) writeFileSync(join(shots, name + '.png'), Buffer.from((await send('Page.captureScreenshot')).data, 'base64')); };

let failed = 0;
async function test(name, f) { try { await f(); console.log('ok   ' + name); } catch (e) { failed++; console.log('FAIL ' + name + '\n     ' + e.message.split('\n').slice(0, 12).join('\n     ')); } }

try {
  const { targetId } = await send('Target.createTarget', { url: 'about:blank' });
  session = (await send('Target.attachToTarget', { targetId, flatten: true })).sessionId;
  for (const d of ['Runtime', 'Page', 'Network', 'DOM']) await send(d + '.enable');
  const go = async () => { await send('Page.navigate', { url: 'file://' + (process.env.PAGE ?? root + '/studio/build/trellis-studio.html') }); await js(`for(let i=0;i<100&&!document.querySelector('#tree .node');i++)await wait(50);await wait(200)`); };
  await go();

  await test('starts with the changelog and no problems', async () => {
    assert.match(await js(`return $('tree').innerText`), /changelog[\s\S]*entry/);
    assert.equal(await js(`return $('notes').innerText`), '');
    assert.match(await js(`return $('level').textContent`), /Works without the plugin/);
    await shot('start');
  });
  await test('adds, edits, moves, wraps, undoes', async () => {
    const r = await js(`
      $('fileNew').click(); await wait(50); press('Empty'); await wait(50); $('modal').querySelector('input').value='t:one'; press('OK'); await wait(50);
      const add=async n=>{ $('add').click(); await wait(20); const s=$('modal').querySelector('input'); [...document.querySelectorAll('.palette button')].find(b=>b.textContent===n).click(); await wait(20); };
      await add('text'); const i=[...document.querySelectorAll('.prop textarea')][0]; i.value='Edited'; i.onchange(); await add('row'); await add('button'); $('out').click();
      const a=$('text').value; $('wrap').value='card'; $('wrap').onchange({target:$('wrap')}); const b=$('text').value; $('undo').click(); const c=$('text').value;
      $('up').click(); const d=$('text').value; $('dup').click(); $('del').click(); const e=$('text').value; $('undo').click(); $('undo').click(); $('undo').click(); $('redo').click(); return [a,b,c,d,e,$('text').value];`);
    assert.match(r[0], /- text: Edited\n\s+- row:.*\n\s+- button: Button/);
    assert.match(r[1], /card:\n\s+- button: Button/);
    assert.equal(r[2], r[0]);
    assert.match(r[3], /- button: Button\n\s+- row/);
    assert.equal(r[4], r[3]);
    assert.equal(r[5], r[3]);
  });
  await test('source and tree stay the same thing', async () => {
    const r = await js(`$('sourceToggle').click(); const t=$('text'); const put=async v=>{t.value=v;t.oninput();await wait(400);};
      await put('title: X\\nbody:\\n  - select: S\\n    options: {b: B, "2": Two, "1": One}\\n  - txt: y'); const bad=$('sourceState').textContent; const same=$('tree').innerText;
      await put('title: X\\nbody:\\n  - select: S\\n    options: {b: B, "2": Two, "1": One}'); const good=$('tree').innerText; $('asJson').click(); const j=t.value; $('asYaml').click(); return [bad,same,good,j,t.value];`);
    assert.match(r[0], /Line 5.*unknown component 'txt'/);
    assert.doesNotMatch(r[1], /select/);
    assert.match(r[2], /select/);
    assert.deepEqual([...r[3].matchAll(/"(b|1|2)":/g)].map(m => m[1]), ['b', '2', '1'], 'order of options');
    assert.match(r[4], /b: B[\s\S]*Two[\s\S]*One/);
    await shot('source');
  });
  await test('trying controls runs the real logic', async () => {
    const r = await js(`$('fileNew').click(); await wait(50); [...document.querySelectorAll('#modal button')].find(b=>b.textContent.includes('Example: settings')).click(); await wait(50); press('OK'); await wait(100); $('modeTry').click(); $('zoom').value=1; $('zoom').onchange(); $('showHits').click();
      const c=$('view'), g=c.getContext('2d'), log=[];
      const areas=()=>{const d=g.getImageData(0,0,c.width,c.height);return d;};
      return [$('level').textContent,$('notes').innerText];`);
    assert.equal(r[0], 'Needs the plugin');
    assert.match(r[1], /values/);
    // click every control: scan the preview for the pointer cursor, which marks click areas
    const q = await js(`const c=$('view'),b=c.getBoundingClientRect(),seen=[];
      for(let y=34;y<230;y+=6)for(let x=90;x<390;x+=12){const at={clientX:b.left+x,clientY:b.top+y,bubbles:true,pointerId:1};c.dispatchEvent(new PointerEvent('pointermove',at));if(c.style.cursor==='pointer')seen.push([x,y]);}
      const first=seen[0],at={clientX:b.left+first[0],clientY:b.top+first[1],bubbles:true,pointerId:1};const before=$('notes').innerText;c.dispatchEvent(new PointerEvent('pointerdown',at));await wait(50);return [seen.length,before,$('notes').innerText];`);
    assert.ok(q[0] > 10, 'click areas: ' + q[0]);
    assert.notEqual(q[1], q[2]);
    assert.match(q[2], /change /);
    await shot('try');
  });
  await test('projects are kept, saved and opened again', async () => {
    const before = await js(`return localStorage.getItem('trellis-project')`);
    await go();
    assert.equal(await js(`return localStorage.getItem('trellis-project')`), before);
  });
  const file = async (...paths) => { const { root: r } = await send('DOM.getDocument'); const { nodeId } = await send('DOM.querySelector', { nodeId: r.nodeId, selector: '#pick' }); await send('DOM.setFileInputFiles', { nodeId, files: paths }); await js(`for(let i=0;i<600&&!$('modal').open;i++)await wait(100)`); return js(`const t=$('modal').innerText;press('OK');await wait(100);return t`); };
  await test('refuses bad files', async () => {
    const z = join(profile, 'bad.zip'), y = join(profile, 'bad.yml'), g = join(profile, 'x.png');
    writeFileSync(z, 'PKnot a zip'); writeFileSync(y, 'body: [tetx: a]'); writeFileSync(g, 'no');
    const t = await file(z, y, g);
    assert.match(t, /bad.zip can't be read/); assert.match(t, /did you mean 'text'/); assert.match(t, /x.png can't be read/);
  });
  if (jar) await test('uses the game\'s textures', async () => {
    assert.match(await file(jar), /textures are used/);
    await js(`const o=[...$('file').options].find(o=>o.value.includes('changelog'));$('file').value=o.value;$('file').onchange({target:$('file')});$('modeSelect').click();await wait(1500)`);
    await shot('textures');
  });
  await test('exports', async () => {
    const r = await js(`const o=[...$('file').options].find(o=>o.value.includes('changelog'));$('file').value=o.value;$('file').onchange({target:$('file')}); const out=[]; const made=[]; const u=URL.createObjectURL; URL.createObjectURL=b=>{made.push(b);return u.call(URL,b)}; HTMLAnchorElement.prototype.click=function(){};
      for(const n of ['Layout as YAML','Layout as JSON','Skript','Minecraft dialog JSON']){ $('export').click(); await wait(50); press(n); await wait(150); out.push($('modal').querySelector('pre')?.textContent??$('modal').innerText); press('Close'); await wait(50);}
      for(const n of ['Datapack for','Vanilla','Resource','Pack files']){ $('export').click(); await wait(50); press(n); await wait(400);}
      const heads=[]; for(const b of made) heads.push([b.size,...new Uint8Array(await b.slice(0,4).arrayBuffer())]); return [out,heads];`);
    assert.match(r[0][0], /^title:/); JSON.parse(r[0][1]); assert.match(r[0][2], /create layout dialog/); assert.equal(JSON.parse(r[0][3]).type, 'minecraft:multi_action');
    assert.equal(r[1].length, 4);
    for (const h of r[1]) { assert.deepEqual(h.slice(1), [80, 75, 3, 4]); assert.ok(h[0] > 400); }
  });
  await test('nothing is loaded from anywhere', async () => assert.deepEqual(requests.filter(u => !/^(file|blob|data|about):/.test(u)), []));
  await test('no script errors', async () => assert.deepEqual(errors, []));
} finally { ws.close(); p.kill(); await new Promise(ok => p.exitCode === null ? p.on('exit', ok) : ok()); rmSync(profile, { recursive: true, force: true }); }
process.exit(failed ? 1 : 0);
