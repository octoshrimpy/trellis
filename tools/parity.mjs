// Compares the compiled JavaScript with the JVM's answers (studio/build/answers.txt); see gradle :studio:parity.
import { readFileSync, readdirSync } from 'node:fs';
import { resolve } from 'node:path';
const root = resolve(import.meta.dirname, '..') + '/';
const T = await import(root + 'studio/build/generated/teavm/js/trellis-core.js');
T.init(readFileSync(root + 'core/src/main/resources/vanilla-icons.txt', 'utf8'));
const out = [T.info()];
for (const f of readdirSync(root + 'examples').filter(f => f.endsWith('.yml')).sort()) {
  const read = T.read(readFileSync(root + 'examples/' + f, 'utf8'), 'layout'), value = read.slice('{"value":'.length, read.lastIndexOf(',"problems":'));
  out.push(f, value, T.yaml(value).replaceAll('\n', '\\n'), T.open(`{"layouts":{"a:b":${value}}}`, 'a:b', '{}'));
  for (let i = 0; i < 12; i++) out.push(T.click(i));
  out.push(T.vanillaExport(), T.skript('a:b'));
}
const want = readFileSync(root + 'studio/build/answers.txt', 'utf8').split('\n');
const at = want.findIndex((w, i) => w !== out[i]);
if (at >= 0 || want.length !== out.length) { const w = want[at] ?? '', o = out[at] ?? ''; let k = 0; while (w[k] === o[k]) k++; console.error(`answer ${at} differs:\nJVM ${w.slice(Math.max(0, k - 60), k + 100)}\nJS  ${o.slice(Math.max(0, k - 60), k + 100)}`); process.exit(1); }
console.log(`${want.length} answers are the same on the JVM and in JavaScript`);
