// The studio's page. Layout rules live in T, the server's own code compiled to JavaScript; nothing here repeats them.
const $ = id => document.getElementById(id);
T.init($('icon-table').textContent);
const INFO = JSON.parse(T.info());
const COMP = Object.fromEntries(INFO.components.map(c => [c.name, c]));
const GLYPHS = new Map(INFO.font);
const EXAMPLES = JSON.parse($('examples').textContent);
const KINDS = { layouts: 'layout', components: 'component', themes: 'theme' };

// ---- small helpers ----
function el(tag, props = {}, ...kids) {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) if (k.startsWith('on')) e[k] = v; else if (k in e && k !== 'list') e[k] = v; else e.setAttribute(k, v);
  e.append(...kids.filter(k => k != null));
  return e;
}
const copy = v => structuredClone(v);
const isExpr = v => typeof v === 'string' && v.includes('{{');
const flow = v => v === undefined || v === null ? '' : typeof v === 'object' ? T.yaml(JSON.stringify(v)).trim() : String(v);
const colorHex = n => '#' + (n & 0xffffff).toString(16).padStart(6, '0');

function download(name, data, type = 'application/octet-stream') {
  const a = el('a', { href: URL.createObjectURL(new Blob([data], { type })), download: name });
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 10000);
}

/** Shows a window; `fill(close)` returns its contents. Resolves with what close() is given. */
function modal(title, fill) {
  return new Promise(done => {
    const d = $('modal');
    let result;
    const close = v => { result = v; d.close(); };
    d.replaceChildren(el('h2', { textContent: title }), ...fill(close));
    d.onclose = () => { d.replaceChildren(); done(result); };
    d.showModal();
  });
}
const buttons = (...b) => el('div', { className: 'row' }, ...b);
const tell = (title, text) => modal(title, close => [el('p', { textContent: text }), buttons(el('button', { textContent: 'OK', onclick: () => close() }))]);

// ---- project ----
let project = { layouts: {}, components: {}, themes: {} };
let file = { kind: 'layouts', id: '' }, selected = '', undo = [], redo = [];
const tree = () => project[file.kind][file.id];
const snapshot = () => JSON.stringify({ project, file, selected });

function store() { try { localStorage.setItem('trellis-project', JSON.stringify({ project, file })); } catch { /* full or blocked: the project file still works */ } }

/** Runs a change and redraws; the state before it can be brought back. */
function change(f) {
  if (broken) { say('The source has mistakes. Fix them or press Discard first.'); return; }
  const before = snapshot();
  f();
  if (snapshot() === before) return;
  undo.push(before);
  if (undo.length > 200) undo.shift();
  redo = [];
  refresh();
}
function travel(from, to) {
  if (!from.length) return;
  to.push(snapshot());
  ({ project, file, selected } = JSON.parse(from.pop()));
  broken = false;
  refresh();
}
function say(text) { $('sourceState').textContent = text; $('where').textContent = text; }

function load(p, id) {
  project = { layouts: p.layouts ?? {}, components: p.components ?? {}, themes: p.themes ?? {} };
  const first = id ?? Object.keys(project.layouts)[0];
  if (!first) { project.layouts['my:layout'] = { title: 'My layout', width: 320, body: [{ text: 'Hello' }], actions: [{ button: 'Close' }] }; }
  file = { kind: 'layouts', id: first ?? 'my:layout' };
  selected = '';
}

// ---- the tree of a file ----
// A component is {type: main value, other properties…}; its path is the one the checker reports, like body[0].children[1].
const type = n => Object.keys(n)[0];
const slotOf = n => COMP[type(n)]?.main === 'children' ? type(n) : 'children';
const rootPath = key => file.kind === 'components' ? file.id + '.' + key : key;

/** Calls f(node, path, list, index, depth, part) for every component. */
function walk(f) {
  const go = (list, base, depth, part) => (list ?? []).forEach((n, i) => {
    if (typeof n !== 'object' || !n) return;
    const p = `${base}[${i}]`;
    f(n, p, list, i, depth, part);
    if (COMP[type(n)]?.children) go(n[slotOf(n)], p + '.children', depth + 1, part);
    if (n.else) go(n.else, p + '.else', depth + 1, part);
  });
  go(tree().body, rootPath('body'), 0, 'body');
  if (file.kind === 'layouts') go(tree().actions, 'actions', 0, 'actions');
}
function find(path) {
  let hit = null;
  if (path && file.kind !== 'themes') walk((node, p, list, index) => { if (p === path) hit = { node, path, list, index }; });
  return hit;
}
/** Path of a node after the tree changed. */
function pathOf(node) { let r = ''; walk((n, p) => { if (n === node) r = p; }); return r; }

const SAMPLE = {
  text: 'Text', heading: 'Heading', paragraph: 'A longer text that explains something.', icon: 'apple', item: 'diamond_sword', symbol: 'check', badge: 'New',
  entry: { entry: 'Title', icon: 'book', text: 'What it is about.' }, progress: { progress: 40, label: '40 %' }, meter: 7, button: 'Button', toggle: { toggle: 'Particles', bind: 'particles' },
  checkbox: { checkbox: 'Agree', bind: 'agree' }, select: { select: 'Difficulty', bind: 'difficulty', options: ['Easy', 'Normal', 'Hard'] }, cycle: { cycle: 'Time', bind: 'time', options: ['Day', 'Night'] },
  radio: { radio: 'Team', bind: 'team', options: ['Red', 'Blue'] }, segmented: { segmented: 'Size', bind: 'size', options: ['S', 'M', 'L'] }, slider: { slider: 'Distance', bind: 'distance', range: [2, 16], default: 8 },
  stepper: { stepper: 'Amount', bind: 'amount', range: [1, 64], default: 1 }, input: { input: 'Name', bind: 'name', placeholder: 'Your name' }, textarea: { textarea: 'About', bind: 'about', placeholder: 'A few words' },
  grid: { grid: 2, children: [{ text: 'One' }, { text: 'Two' }] }, tabs: { tabs: [{ tab: 'First', children: [{ text: 'One' }] }, { tab: 'Second', children: [{ text: 'Two' }] }] },
  tab: { tab: 'Tab', children: [] }, list: { list: '[1, 2, 3]', as: 'item', rows: 2, children: [{ text: 'Number {{ item }}' }] }, repeat: { repeat: '3', as: 'n', children: [{ text: 'Number {{ n }}' }] },
  if: { if: 'true', children: [{ text: 'Shown when the condition holds' }] }, breadcrumbs: { breadcrumbs: ['Home', 'Shop'] }, pagination: 3, panel: { panel: 'Panel', children: [{ text: 'Text' }] }, card: { card: [{ text: 'Text' }] }, use: '',
};
function make(name) {
  const s = SAMPLE[name];
  if (s && typeof s === 'object') return copy(s);
  return { [name]: COMP[name].main === 'children' ? [] : s ?? null };
}

function insert(node) {
  change(() => {
    const at = find(selected);
    if (at && COMP[type(at.node)]?.children) (at.node[slotOf(at.node)] ??= []).push(node);
    else if (at) at.list.splice(at.index + 1, 0, node);
    else if (selected === 'actions') (tree().actions ??= []).push(node);
    else (tree().body ??= []).push(node);
    selected = pathOf(node);
  });
}
function remove() {
  const at = find(selected);
  if (at) change(() => { at.list.splice(at.index, 1); const next = at.list[Math.min(at.index, at.list.length - 1)]; selected = next ? pathOf(next) : at.path.replace(/(\.children|\.else)?\[\d+\]$/, ''); });
}
function duplicate() { const at = find(selected); if (at) change(() => { const c = copy(at.node); at.list.splice(at.index + 1, 0, c); selected = pathOf(c); }); }
function move(by) {
  const at = find(selected), to = at && at.index + by;
  if (at && to >= 0 && to < at.list.length) change(() => { at.list.splice(to, 0, ...at.list.splice(at.index, 1)); selected = pathOf(at.node); });
}
function indent() {
  const at = find(selected), before = at?.list[at.index - 1];
  if (before && COMP[type(before)]?.children) change(() => { at.list.splice(at.index, 1); (before[slotOf(before)] ??= []).push(at.node); selected = pathOf(at.node); });
}
function outdent() {
  const at = find(selected), up = at && find(at.path.replace(/(\.children|\.else)\[\d+\]$/, ''));
  if (up && up.path !== at.path) change(() => { at.list.splice(at.index, 1); up.list.splice(up.index + 1, 0, at.node); selected = pathOf(at.node); });
}

const label = n => { const t = type(n), v = COMP[t]?.main === 'children' ? n.id : n[t] ?? n.id; return v == null ? '' : typeof v === 'object' ? JSON.stringify(v) : String(v); };

function drawTree() {
  const rows = [], bad = new Set((frame?.problems ?? []).filter(p => p.error).map(p => p.path.replace(/\.[a-zA-Z]+$/, '')));
  const row = (path, name, text, depth, cls = '') => rows.push(el('div', {
    className: 'node ' + cls + (bad.has(path) ? ' bad' : ''), role: 'treeitem', ariaSelected: String(selected === path), style: `padding-left:${8 + depth * 14}px`, title: text, onclick: () => { selected = path; drawSide(); },
  }, el('b', { textContent: name }), el('span', { textContent: text })));
  row('', KINDS[file.kind], file.id, 0);
  if (file.kind !== 'themes') {
    let part = 'body';
    walk((n, p, l, i, depth, where) => {
      if (where !== part) { part = where; row('actions', 'actions', 'buttons at the bottom', 1); }
      row(p, type(n) + (p.endsWith(`.else[${i}]`) ? ' (else)' : ''), label(n), depth + (where === 'actions' ? 2 : 1));
    });
    if (part === 'body' && file.kind === 'layouts') row('actions', 'actions', 'buttons at the bottom', 1);
  }
  $('tree').replaceChildren(...rows);
  $('tree').querySelector('[aria-selected=true]')?.scrollIntoView({ block: 'nearest' });
  const at = find(selected);
  for (const b of ['dup', 'del', 'up', 'down', 'in', 'out', 'wrap']) $(b).disabled = !at;
  $('add').disabled = file.kind === 'themes';
}

// ---- properties ----
function parse(text) {
  const r = JSON.parse(T.read(text, 'any'));
  if (r.problems.length) throw new Error(r.problems[0].message);
  return r.value;
}

/** One line of the property panel. `set(undefined)` takes the property away. */
function field(p, value, set) {
  const row = el('div', { className: 'prop' + (value === undefined ? '' : ' set') });
  const name = el('label', { textContent: p.name, title: p.doc + (p.def == null || p.def === '' ? '' : `\nDefault: ${flow(p.def)}`) });
  const box = el('div', { className: 'in' });
  const apply = (input, read) => () => {
    try { const v = input.value === '' ? undefined : read(input.value); input.classList.remove('wrong'); input.title = ''; set(v); }
    catch (e) { input.classList.add('wrong'); input.title = e.message; }
  };
  const text = (read, opts = {}) => { const i = el('input', { type: 'text', value: flow(value), placeholder: p.def == null ? '' : flow(p.def), ...opts }); i.onchange = apply(i, read); return i; };
  const area = read => { const v = flow(value), i = el('textarea', { value: v, rows: Math.min(10, v.split('\n').length), spellcheck: false }); i.onchange = apply(i, read); return i; };
  const toggleExpr = () => el('button', { className: 'fx', textContent: '{{ }}', title: 'Use an expression', onclick: () => { const i = text(v => v); i.value = isExpr(value) ? value : '{{  }}'; box.replaceChildren(i); i.focus(); i.setSelectionRange(3, 3); } });
  const numberOr = v => v.includes('{{') ? v : parse(v);

  if (isExpr(value) && !['ANY', 'OPTIONS', 'LIST', 'TEXT'].includes(p.kind)) box.append(text(v => v));
  else if (p.kind === 'BOOL' || p.kind === 'CHOICE') {
    const choices = p.kind === 'BOOL' ? ['true', 'false'] : p.choices;
    const s = el('select', {}, el('option', { value: '', textContent: p.def == null ? '' : `${flow(p.def)} (default)` }), ...choices.map(c => el('option', { value: c, textContent: c })));
    s.value = value === undefined ? '' : String(value);
    s.onchange = apply(s, v => p.kind === 'BOOL' ? v === 'true' : v);
    box.append(s, toggleExpr());
  } else if (['INT', 'NUMBER'].includes(p.kind)) { const i = text(numberOr, { type: 'number', step: p.kind === 'INT' ? 1 : 'any' }); box.append(i, toggleExpr()); }
  else if (p.kind === 'COLOR') {
    const pick = el('input', { type: 'color', value: /^#[0-9a-f]{6}$/i.test(value) ? value : colorHex(0xffffff), title: 'Pick a color' });
    pick.onchange = () => set(pick.value);
    box.append(text(v => v, { list: 'colors' }), pick);
  } else if (p.kind === 'ITEM') box.append(text(v => v, { list: 'icons' }));
  else if (p.kind === 'TEXT') { const a = area(v => v); box.append(a); }
  else if (p.kind === 'STYLE') box.append(text(v => v.includes('[') ? parse(v) : v, { list: 'styles' }));
  else if (['KEY', 'EXPR'].includes(p.kind)) box.append(text(v => v));
  else if (['SIZE', 'INSETS', 'RANGE'].includes(p.kind)) box.append(text(numberOr));
  else box.append(area(v => v.includes('{{') && !/[\n:[]/.test(v.replace(/{{.*?}}/g, '')) ? v : parse(v)));
  row.append(name, box);
  return row;
}

function group(title, fields, open) { const d = el('details', { open }, el('summary', { textContent: title }), ...fields); d.ontoggle = () => { opened[title] = d.open; }; return d; }
const opened = {};

function drawProps() {
  const out = [], t = tree();
  const setter = (o, k) => v => change(() => { if (v === undefined) delete o[k]; else o[k] = v; });
  const at = find(selected);
  if (at) {
    const n = at.node, name = type(n), c = COMP[name];
    out.push(el('h2', { textContent: name }), el('p', { textContent: c.doc }));
    if (['input', 'textarea', 'slider', 'stepper'].includes(name)) out.push(el('p', { textContent: name === 'slider' || name === 'stepper' ? 'Drawn by Trellis. Clicking the number opens Minecraft\'s own slider.' : 'Drawn by Trellis. Typing happens on a screen of Minecraft\'s own, which opens on a click.' }));
    else if (c.control && name !== 'button') out.push(el('p', { textContent: 'Drawn by Trellis; needs the plugin, because the server keeps its value.' }));
    for (const p of c.props) {
      if (p.name === 'else' || p.kind === 'NODES') continue;
      const main = p.name === c.main;
      out.push(field(main && p.kind === 'TEXT' ? { ...p, name: p.name } : p, main ? n[name] ?? undefined : n[p.name], main ? v => change(() => { n[name] = v ?? null; }) : setter(n, p.name)));
    }
    if (name === 'use') {
      const params = project.components[n.use.includes(':') ? n.use : file.id.split(':')[0] + ':' + n.use]?.params ?? t.components?.[n.use]?.params ?? [];
      for (const k of Array.isArray(params) ? params : Object.keys(params)) out.push(field({ name: k, kind: 'ANY', def: Array.isArray(params) ? null : params[k], doc: 'Parameter of ' + n.use }, n[k], setter(n, k)));
    }
    out.push(actions(n, name));
    const shared = INFO.shared.filter(p => p.name !== 'on' && !c.props.some(q => q.name === p.name));
    const size = ['width', 'height', 'minWidth', 'maxWidth', 'minHeight', 'maxHeight', 'grow', 'shrink', 'padding', 'margin', 'gap', 'align', 'justify', 'columnSpan', 'rowSpan', 'x', 'y'];
    const rows = l => l.map(p => field(p, n[p.name], setter(n, p.name)));
    out.push(group('General', rows(shared.filter(p => !size.includes(p.name))), opened.General ?? true), group('Size and place', rows(shared.filter(p => size.includes(p.name))), opened['Size and place'] ?? size.some(k => k in n)));
  } else if (file.kind === 'layouts') {
    out.push(el('h2', { textContent: file.id }), el('p', { textContent: 'The whole layout. Select a component on the left or in the preview to edit it.' }));
    for (const p of INFO.layout) if (p.kind !== 'NODES' && p.name !== 'components') out.push(field(p, t[p.name], setter(t, p.name)));
    out.push(field(INFO.layout.find(p => p.name === 'components'), t.components, setter(t, 'components')));
  } else if (file.kind === 'components') {
    out.push(el('h2', { textContent: file.id }), el('p', { textContent: 'A reusable component. Layouts insert it with "use"; its parameters are values inside {{ }}.' }),
      field({ name: 'params', kind: 'ANY', doc: 'A list of names, or a map of names to defaults. The preview uses the defaults.' }, t.params, setter(t, 'params')));
  } else {
    const tokens = t.tokens ?? {};
    out.push(el('h2', { textContent: file.id }), el('p', { textContent: 'A theme: tokens change the looks of everything, styles are used by name. A style named like a component applies to all of them.' }));
    for (const [k, def] of Object.entries(INFO.tokens)) out.push(field({ name: k, kind: typeof def === 'number' ? 'INT' : typeof def === 'boolean' ? 'BOOL' : k === 'frameBlock' ? 'ENUM' : 'COLOR', choices: k === 'frameBlock' ? INFO.frameBlocks : undefined, def, doc: 'Theme token' }, tokens[k],
      v => change(() => { const m = t.tokens ??= {}; if (v === undefined) delete m[k]; else m[k] = v; })));
    out.push(field({ name: 'styles', kind: 'ANY', doc: 'Named styles: a map of names to properties.' }, t.styles, setter(t, 'styles')));
  }
  const keep = $('right').scrollTop;
  $('props').replaceChildren(...out);
  $('right').scrollTop = keep;
}

function actions(n, name) {
  const on = { name: 'on', kind: 'ANY', doc: 'Actions per event, such as:\nclick: close\n\n' + Object.entries(INFO.actions).map(([k, v]) => `${k}: ${v}`).join('\n') };
  const rows = [];
  if (name === 'button' || name === 'card') {
    const now = n.on?.click?.length === 1 ? Object.keys(n.on.click[0])[0] : '';
    const s = el('select', {}, el('option', { value: '', textContent: n.on?.click?.length > 1 ? 'several' : find(selected).path.startsWith('actions') ? 'close (default)' : 'none' }), ...Object.keys(INFO.actions).map(a => el('option', { value: a, textContent: a })));
    s.value = now;
    s.onchange = () => change(() => {
      if (!s.value) { delete n.on; return; }
      const start = { open: Object.keys(project.layouts)[0], set: { name: 'value' }, toggle: 'name', emit: 'event', command: 'say hi', console: 'say hi', function: 'my:function' }[s.value];
      n.on = { ...n.on, click: [{ [s.value]: start ?? true }] };
    });
    rows.push(el('div', { className: 'prop' + (now ? ' set' : '') }, el('label', { textContent: 'on click', title: INFO.actions[now] ?? '' }), el('div', { className: 'in' }, s)));
    if (now && n.on.click[0][now] !== true) rows.push(field({ name: now, kind: now === 'set' ? 'ANY' : 'KEY', doc: INFO.actions[now] }, n.on.click[0][now], v => change(() => { n.on.click[0][now] = v ?? ''; })));
    if (now === 'emit' || now === 'function') rows.push(field({ name: 'args', kind: 'ANY', doc: now === 'emit' ? 'What the event carries, as a map.' : 'Macro arguments of the function, as a map.' }, n.on.click[0].args, v => change(() => { if (v === undefined) delete n.on.click[0].args; else n.on.click[0].args = v; })));
  }
  rows.push(field(on, n.on, v => change(() => { if (v === undefined) delete n.on; else { const r = JSON.parse(T.read(JSON.stringify({ body: [{ [name]: n[name], on: v }] }), 'layout')); if (r.problems.length) { say(r.problems[0].message); return; } n.on = r.value.body[0].on; } })));
  return group('Actions', rows, opened.Actions ?? Boolean(n.on || name === 'button'));
}

// ---- preview ----
const SCREENS = [[427, 240, 'GUI scale 3, 1280 × 720'], [480, 270, 'GUI scale 4, 1920 × 1080'], [640, 360, 'GUI scale 3, 1920 × 1080'], [640, 360, 'GUI scale 4, 2560 × 1440'], [320, 240, 'smallest window'], [960, 540, 'GUI scale 2, 1920 × 1080']];
let frame = null, shown = '', trail = [], mode = 'select', scroll = 0, closed = false, hover = null, log = [], origin = { x: 0, y: 0 }, spots = [];
const screen = () => SCREENS[$('screen').value];
const zoom = () => Number($('zoom').value) || Math.max(1, Math.floor(Math.min(($('stage').clientWidth - 24) / screen()[0], ($('stage').clientHeight - 24) / screen()[1]) * 2) / 2);

/** A layout that shows the file being edited: itself, or a page that uses the component or theme. */
function previewProject() {
  if (file.kind === 'layouts') return [project, shown || file.id];
  const t = tree();
  const body = file.kind === 'components' ? [{ use: file.id }] : [{ heading: 'Heading' }, { text: 'Text', tooltip: 'Tooltip' }, { paragraph: 'A quieter text.' }, { row: [{ button: 'Button', emit: 'x' }, { button: 'Selected', selected: true, emit: 'x' }, { button: 'Disabled', enabled: false, emit: 'x' }] },
    { toggle: 'Toggle', default: true }, { select: 'Select', options: ['One', 'Two'], default: 'One' }, { slider: 'Slider', range: [0, 10], default: 4 }, { card: [{ text: 'Card' }, { progress: 40 }] }];
  return [{ ...project, layouts: { 'studio:preview': { title: file.id, width: 280, ...(file.kind === 'themes' ? { theme: file.id } : {}), ...(t.data ? { data: t.data } : {}), body } } }, 'studio:preview'];
}

function open(keep) {
  const [p, id] = previewProject();
  closed = false;
  try { show(JSON.parse(T.open(JSON.stringify(p), id, JSON.stringify(keep && frame?.values || {})))); }
  catch (e) { show({ failed: String(e), problems: [] }); }
}
function show(f) { if (f.failed && frame) f = { ...frame, failed: f.failed, problems: f.problems }; frame = f; drawView(); drawNotes(); }

/** Everything after a click: events for the log, and what the plugin would do with them. */
function follow(r) {
  for (const e of r.effects) {
    if (e.kind !== 'EDIT') log.unshift(`${e.kind.toLowerCase()} ${e.name ?? ''} ${e.value == null ? '' : JSON.stringify(e.value)}`);
    if (e.kind === 'CLOSE') closed = true;
    if (e.kind === 'OPEN') { if (project.layouts[e.name]) { trail.push(shown || file.id); shown = e.name; r.frame = null; scroll = 0; open(); } else log.unshift(`there is no layout '${e.name}' in this project`); }
    if (e.kind === 'BACK') { if (trail.length) { shown = trail.pop(); r.frame = null; open(); } else closed = true; }
  }
  log.length = Math.min(log.length, 50);
  if (r.edit) ask(r.edit); else if (r.frame) show(r.frame); else { drawView(); drawNotes(); }
}

/** Stands in for the screen Minecraft opens when a value has to be typed. */
async function ask(e) {
  const v = await modal('Minecraft\'s own input', close => {
    const i = e.number ? el('input', { type: 'range', min: e.min, max: e.max, step: e.step, value: e.value }) : el(e.multiline ? 'textarea' : 'input', { value: e.value ?? '', maxLength: e.maxLength, ...(e.multiline ? {} : { type: 'text' }) });
    const n = el('output', { textContent: e.number ? e.value : '' });
    i.oninput = () => { if (e.number) n.textContent = i.value; };
    return [el('p', { textContent: 'In the game this is a separate screen. Afterwards the layout comes back with all other values kept.' }), el('div', { className: 'field' }, el('label', {}, `${e.label} `, n), i),
      buttons(el('button', { textContent: 'Cancel', onclick: () => close() }), el('button', { textContent: 'Done', onclick: () => close([e.number ? Number(i.value) : i.value]) }))];
  });
  follow(JSON.parse(T.finish(v ? JSON.stringify(v[0]) : 'null')));
}

// -- drawing --
const glyphWidth = cp => { const g = GLYPHS.get(cp); return g ? Math.max(0, ...g.map(r => 32 - Math.clz32(r))) : 0; };
const advance = cp => cp === 32 ? INFO.space : GLYPHS.has(cp) ? glyphWidth(cp) + 1 : 0;
const textWidth = s => [...s].reduce((w, c) => w + advance(c.codePointAt(0)), 0);

function glyph(g, cp, x, y, color, flags) {
  const rows = GLYPHS.get(cp);
  if (!rows) return;
  for (let pass = flags & 1 ? 0 : 1; pass < 2; pass++) {
    const o = pass ? 0 : 1;
    g.fillStyle = colorHex(pass ? color : color >> 2 & 0x3f3f3f);
    rows.forEach((bits, r) => { for (let c = 0; bits >> c; c++) if (bits >> c & 1) g.fillRect(x + c + o + (flags & 4 ? (10 - r) >> 2 : 0), y + r + o, flags & 2 ? 2 : 1, 1); });
  }
}
function write(g, s, x, y, color = 0xffffff, flags = 1) { for (const c of s) { const cp = c.codePointAt(0); if (cp !== 32) glyph(g, cp, x, y, color, flags); x += advance(cp); } }

function button(g, b, x, y, w) {
  g.fillStyle = '#000'; g.fillRect(x, y, w, 20);
  g.fillStyle = b.action < 0 ? '#2c2c2c' : '#6f6f6f'; g.fillRect(x + 1, y + 1, w - 2, 18);
  write(g, b.label, x + ((w - textWidth(b.label)) >> 1), y + 4, b.action < 0 ? 0xa0a0a0 : 0xffffff);
  spots.push({ x, y, w, h: 20, action: b.action, tooltip: b.tooltip });
}

function drawView() {
  const c = $('view'), g = c.getContext('2d'), [W, H] = screen(), z = zoom(), f = frame;
  c.width = W; c.height = H; c.style.width = W * z + 'px'; c.style.height = H * z + 'px';
  g.fillStyle = '#23272e'; g.fillRect(0, 0, W, H);
  spots = [];
  if (!f?.ops) return;
  if (closed) { write(g, 'The dialog was closed. Press Restart.', 20, 20, 0xa0a0a0); return; }
  // Minecraft puts the exit button below the scrolling part and all other buttons at its end
  const exit = f.footer.find(b => b.exit), others = f.footer.filter(b => !b.exit), bottom = exit ? 33 : 5, top = 33, room = H - top - bottom;
  const rows = []; for (let i = 0; i < others.length; i += f.footerColumns) rows.push(others.slice(i, i + f.footerColumns));
  const content = f.outer + (rows.length ? rows.length * 22 + 8 : 0);
  scroll = Math.max(0, Math.min(scroll, content - room));
  const ox = (W - f.width) >> 1, oy = top + 10 + (content < room ? 0 : -scroll);
  origin = { x: ox, y: oy };
  g.save(); g.beginPath(); g.rect(0, top, W, room); g.clip();
  for (const o of f.ops) {
    const x = o[1] + ox, y = o[2] + oy;
    if (o[0] === 'r') { g.fillStyle = colorHex(o[5]); g.fillRect(x, y, o[3], o[4]); }
    else if (o[0] === 'g') glyph(g, o[3], x, y, o[4], o[5]);
    else if (o[0] === 't') texture(g, o[3], x, y, o[4], o[5], o[6]);
    else if (o[5] >= 0 || o[6]) { const last = spots.at(-1); if (last && last.layout && last.action === o[5] && last.tooltip === o[6] && last.y === y && last.h === o[4] && last.x + last.w >= x - 1) last.w = x + o[3] - last.x; else spots.push({ x, y, w: o[3], h: o[4], action: o[5], tooltip: o[6], layout: true }); }
  }
  let y = oy - 10 + f.outer + 8;
  for (const r of rows) { const w = r.reduce((a, b) => a + b.width, 0) + 2 * (r.length - 1); let x = (W - w) >> 1; for (const b of r) { button(g, b, x, y, b.width); x += b.width + 2; } y += 22; }
  g.restore();
  g.fillStyle = '#ffffff30'; g.fillRect(0, top - 1, W, 1); g.fillRect(0, H - bottom, W, 1);
  if (content > room) { const h = Math.max(16, room * room / content); g.fillStyle = '#8b8b8b'; g.fillRect(Math.min(W - 6, ox + f.width + 14), top + (room - h) * scroll / (content - room), 6, h); }
  write(g, f.title, (W - textWidth(f.title)) >> 1, 10);
  if (exit) button(g, exit, (W - exit.width) >> 1, H - 27, exit.width);

  const outline = (b, color) => { g.strokeStyle = color; g.strokeRect(ox + b[3] + .5, oy + b[4] + .5, Math.max(1, b[5] - 1), Math.max(1, b[6] - 1)); };
  if ($('showBounds').checked) f.boxes.forEach(b => outline(b, '#5aa9ff60'));
  if ($('showHits').checked) { g.fillStyle = '#ff9a2e50'; spots.filter(s => s.action >= 0).forEach(s => g.fillRect(s.x, s.y, s.w, s.h)); }
  const bad = f.problems.filter(p => p.path).map(p => p.path);
  f.boxes.filter(b => bad.includes(b[0])).forEach(b => outline(b, '#ff5f52'));
  if (W - f.width < 20) { g.fillStyle = '#ff5f52'; g.fillRect(0, 0, 1, H); g.fillRect(W - 1, 0, 1, H); }
  if (mode === 'select') f.boxes.filter(b => b[0] === selected && selected).forEach(b => outline(b, '#ffffff'));
  if (mode === 'try' && hover) tooltip(g, W, H);
}
function tooltip(g, W, H) {
  const s = spots.findLast(s => s.tooltip && inside(s, hover)); // like the client: what has no tooltip doesn't hide one below
  if (!s) return;
  const lines = s.tooltip.replace(/<\/?[#a-z0-9]*>/gi, '').split('\n'), w = Math.max(...lines.map(textWidth)) + 8, h = lines.length * 10 + 8, x = Math.min(W - w - 2, hover.x + 10), y = Math.max(2, Math.min(H - h, hover.y - 12));
  g.fillStyle = '#100010f0'; g.fillRect(x, y, w, h); g.strokeStyle = '#5000ff80'; g.strokeRect(x + .5, y + .5, w - 1, h - 1);
  lines.forEach((l, i) => write(g, l, x + 4, y + 3 + i * 10));
}

// -- textures from the user's own game or packs --
const sources = [], bitmaps = new Map(); // sources: [{read(path)}]
function texture(g, id, x, y, w, h, tint) {
  const key = id + tint, b = bitmaps.get(key);
  if (b) { g.drawImage(b, 0, 0, w, h, x, y, w, h); return; }
  if (b === undefined && sources.length) { bitmaps.set(key, null); loadTexture(id, w, h, tint).then(b => { if (b) { bitmaps.set(key, b); later(); } }); }
  // without the game's files: a box with the start of the name
  const name = id.split('/').pop().replace('.png', '');
  g.fillStyle = '#4b5563'; g.fillRect(x + 1, y + 1, w - 2, h - 2);
  if (w >= 14) write(g, name.slice(0, 2), x + 3, y + ((h - 12) >> 1), 0xc5cbd3, 0);
}
let timer;
const later = () => { clearTimeout(timer); timer = setTimeout(drawView, 60); };
async function loadTexture(id, w, h, tint) {
  const path = 'assets/' + id.replace(':', '/textures/');
  for (const s of sources.toReversed()) {
    const data = await s.read(path).catch(() => null);
    if (!data) continue;
    const img = await createImageBitmap(new Blob([data], { type: 'image/png' })), c = new OffscreenCanvas(w, h), g = c.getContext('2d');
    g.imageSmoothingEnabled = false;
    g.drawImage(img, 0, 0, img.width, img.width * h / w, 0, 0, w, h); // the first picture of an animation
    if ((tint & 0xffffff) !== 0xffffff) { g.globalCompositeOperation = 'multiply'; g.fillStyle = colorHex(tint); g.fillRect(0, 0, w, h); g.globalCompositeOperation = 'destination-in'; g.drawImage(img, 0, 0, img.width, img.width * h / w, 0, 0, w, h); }
    return c;
  }
  return null;
}

// -- mouse --
const inside = (b, p) => p.x >= b.x && p.y >= b.y && p.x < b.x + b.w && p.y < b.y + b.h;
function point(e) { const r = $('view').getBoundingClientRect(), z = zoom(); return { x: Math.floor((e.clientX - r.left) / z), y: Math.floor((e.clientY - r.top) / z) }; }
/** The innermost component of this file at a point. */
function boxAt(p) {
  return (frame?.boxes ?? []).filter(b => b[0] && inside({ x: origin.x + b[3], y: origin.y + b[4], w: b[5], h: b[6] }, p)).sort((a, b) => a[5] * a[6] - b[5] * b[6]).find(b => find(b[0]));
}
let drag = null;
$('view').onpointerdown = e => {
  const p = point(e);
  if (mode === 'try') { const s = spots.findLast(s => inside(s, p) && (s.action >= 0 || s.layout)); if (s?.action >= 0) follow(JSON.parse(T.click(s.action))); return; }
  const b = boxAt(p);
  selected = b?.[0] ?? '';
  drawSide();
  const at = b && find(b[0]), up = at && find(at.path.replace(/\.children\[\d+\]$/, ''));
  if (up && type(up.node) === 'canvas') { drag = { p, node: at.node, x: at.node.x ?? 0, y: at.node.y ?? 0, before: snapshot() }; $('view').setPointerCapture(e.pointerId); }
};
$('view').onpointermove = e => {
  const p = hover = point(e);
  if (drag && typeof drag.x === 'number' && typeof drag.y === 'number') { drag.node.x = Math.max(0, drag.x + p.x - drag.p.x); drag.node.y = Math.max(0, drag.y + p.y - drag.p.y); open(true); return; }
  const b = boxAt(p), s = spots.findLast(s => inside(s, p));
  $('where').textContent = b ? `${b[1]}${b[2] ? ' #' + b[2] : ''}  x ${b[3]}  y ${b[4]}  ${b[5]} × ${b[6]}` : frame ? `${frame.width} × ${frame.height}` : '';
  $('view').style.cursor = mode === 'try' && s?.action >= 0 ? 'pointer' : 'default';
  if (mode === 'try') later();
};
$('view').onpointerup = () => { if (drag && snapshot() !== drag.before) { undo.push(drag.before); redo = []; drag = null; refresh(); } drag = null; };
$('view').onpointerleave = () => { hover = null; later(); };
$('view').addEventListener('wheel', e => { scroll += Math.sign(e.deltaY) * 20; drawView(); e.preventDefault(); }, { passive: false });

function drawNotes() {
  const rows = [];
  if (frame?.failed) rows.push(el('div', { className: 'error', textContent: 'This can\'t be drawn: ' + frame.failed }));
  if (frame && screen()[0] - frame.width < 20) rows.push(el('div', { className: 'warning', textContent: `The layout is ${frame.width} px wide and doesn't fit into this window. A server can't see how large a player's window is.` }));
  for (const p of frame?.problems ?? []) rows.push(el('div', { className: p.error ? 'error' : 'warning', textContent: (p.path ? p.path + ': ' : '') + p.message, onclick: () => { for (let q = p.path; q; q = q.replace(/(\.[^.[]*|\[\d+\])$/, '')) { if (find(q)) { selected = q; drawSide(); break; } if (!/[.[]/.test(q)) break; } } }));
  if (mode === 'try' && frame?.values) rows.push(el('div', { className: 'event', textContent: 'values ' + JSON.stringify(frame.values) + (frame.drafts ? ', not submitted ' + JSON.stringify(frame.pending) : '') }));
  for (const l of mode === 'try' ? log : []) rows.push(el('div', { className: 'event', textContent: l }));
  $('notes').replaceChildren(...rows);
  if (file.kind !== 'layouts' || !frame?.ops) { $('level').textContent = ''; return; }
  const r = JSON.parse(T.vanillaExport());
  $('level').textContent = r.level === 'RUNTIME' ? 'Needs the plugin' : r.level === 'NATIVE' ? 'Works without the plugin, with Minecraft\'s actions' : 'Works without the plugin';
  $('level').title = [...r.reasons, ...r.notes].join('\n');
}

// ---- source ----
let asJson = false, broken = false, typing;
function drawSource() { if (!broken) { $('text').value = asJson ? T.json(JSON.stringify(tree())) : T.yaml(JSON.stringify(tree())); $('sourceState').textContent = ''; } $('discard').hidden = !broken; }
$('text').oninput = () => { clearTimeout(typing); typing = setTimeout(readSource, 300); };
function readSource() {
  const r = JSON.parse(T.read($('text').value, KINDS[file.kind])), bad = r.problems.find(p => p.error);
  broken = Boolean(bad);
  $('discard').hidden = !broken;
  $('sourceState').textContent = bad ? `${bad.line ? 'Line ' + bad.line + ': ' : ''}${bad.path ? bad.path + ': ' : ''}${bad.message}` : '';
  if (bad || JSON.stringify(r.value) === JSON.stringify(tree())) return;
  const before = snapshot();
  project[file.kind][file.id] = r.value;
  undo.push(before);
  redo = [];
  store(); open(true); drawSide(); buttonsState();
}
$('discard').onclick = () => { broken = false; drawSource(); };

// ---- all of it ----
function drawSide() { drawTree(); drawProps(); drawView(); }
function buttonsState() { $('undo').disabled = !undo.length; $('redo').disabled = !redo.length; $('fileDelete').disabled = Object.values(project).reduce((n, k) => n + Object.keys(k).length, 0) < 2; }
function refresh() {
  if (!tree()) { const kind = Object.keys(project).find(k => Object.keys(project[k]).length) ?? 'layouts'; file = { kind, id: Object.keys(project[kind])[0] }; }
  $('file').replaceChildren(...Object.keys(KINDS).filter(k => Object.keys(project[k]).length).map(k => el('optgroup', { label: k }, ...Object.keys(project[k]).map(id => el('option', { value: k + ' ' + id, textContent: id, selected: k === file.kind && id === file.id })))));
  store(); open(true); drawSide(); drawSource(); buttonsState();
}

// ---- files ----
const ID = /^[a-z0-9_.-]+:[a-z0-9_./-]+$/;
async function askId(title, value, kinds) {
  return modal(title, close => {
    const i = el('input', { type: 'text', value, spellcheck: false }), k = kinds && el('select', {}, ...kinds.map(x => el('option', { value: x, textContent: KINDS[x] }))), note = el('p', { textContent: 'namespace:name, with a-z, 0-9, _, - and .' });
    const ok = () => { if (!ID.test(i.value)) { note.textContent = 'That is not an id such as shop:main.'; return; } close({ id: i.value, kind: k?.value }); };
    i.onkeydown = e => { if (e.key === 'Enter') ok(); };
    return [note, el('div', { className: 'field' }, i), ...(k ? [el('div', { className: 'field' }, k)] : []), buttons(el('button', { textContent: 'Cancel', onclick: () => close() }), el('button', { textContent: 'OK', onclick: ok }))];
  });
}
$('file').onchange = e => { const [kind, ...id] = e.target.value.split(' '); file = { kind, id: id.join(' ') }; selected = ''; shown = ''; trail = []; broken = false; frame = null; scroll = 0; refresh(); };
$('fileNew').onclick = async () => {
  const how = await modal('New', close => [el('div', { className: 'list' }, el('button', { onclick: () => close('empty') }, 'Empty file', el('small', { textContent: 'A layout, a reusable component or a theme' })), ...Object.entries(EXAMPLES).map(([k, v]) => el('button', { onclick: () => close(k) }, v.title, el('small', { textContent: 'Example: ' + k }))))]);
  if (!how) return;
  const r = await askId(how === 'empty' ? 'New file' : 'Name of the copy', how === 'empty' ? 'my:new' : 'my:' + how.replace('-', '_'), how === 'empty' ? Object.keys(KINDS) : null);
  if (!r) return;
  const kind = r.kind ?? 'layouts';
  if (project[kind][r.id]) { tell('Already there', `There is a ${KINDS[kind]} called ${r.id}.`); return; }
  const empty = { layouts: { title: 'New layout', width: 320, body: [], actions: [{ button: 'Close' }] }, components: { params: { title: 'Title' }, body: [{ card: [{ text: '{{ title }}' }] }] }, themes: { tokens: {}, styles: {} } };
  change(() => { project[kind][r.id] = how === 'empty' ? empty[kind] : JSON.parse(T.read(JSON.stringify(EXAMPLES[how]), 'layout')).value; file = { kind, id: r.id }; selected = ''; shown = ''; frame = null; });
};
$('fileRename').onclick = async () => {
  const r = await askId('Rename', file.id);
  if (!r || r.id === file.id) return;
  if (project[file.kind][r.id]) { tell('Already there', `There is another ${r.id}.`); return; }
  change(() => { project[file.kind] = Object.fromEntries(Object.entries(project[file.kind]).map(([k, v]) => [k === file.id ? r.id : k, v])); file = { ...file, id: r.id }; shown = ''; });
};
$('fileDelete').onclick = () => change(() => { delete project[file.kind][file.id]; selected = ''; shown = ''; frame = null; });

// ---- import ----
const LIMIT = { files: 60000, bytes: 400e6, one: 32e6 };
/** Reads a ZIP's list of files; contents are unpacked one by one when they are asked for, never more than the limits. */
async function unzip(blob) {
  const tail = new DataView(await blob.slice(Math.max(0, blob.size - 65558)).arrayBuffer());
  let e = tail.byteLength - 22;
  while (e >= 0 && tail.getUint32(e, true) !== 0x06054b50) e--;
  if (e < 0) throw new Error('not a ZIP file');
  const count = tail.getUint16(e + 10, true), size = tail.getUint32(e + 12, true), at = tail.getUint32(e + 16, true);
  if (count > LIMIT.files || at + size > blob.size) throw new Error('damaged, or more files than this page reads');
  const v = new DataView(await blob.slice(at, at + size).arrayBuffer()), files = new Map(), dec = new TextDecoder();
  for (let p = 0, i = 0; i < count; i++) {
    if (p + 46 > v.byteLength || v.getUint32(p, true) !== 0x02014b50) throw new Error('damaged ZIP file');
    const n = v.getUint16(p + 28, true), name = dec.decode(new Uint8Array(v.buffer, p + 46, n));
    const bad = name.startsWith('/') || /[\\:\0]/.test(name) || name.split('/').includes('..');
    if (!bad && !name.endsWith('/')) files.set(name, { method: v.getUint16(p + 10, true), packed: v.getUint32(p + 20, true), offset: v.getUint32(p + 42, true) });
    p += 46 + n + v.getUint16(p + 30, true) + v.getUint16(p + 32, true);
  }
  let total = 0;
  return { files, async read(name) {
    const f = files.get(name);
    if (!f) return null;
    const h = new DataView(await blob.slice(f.offset, f.offset + 30).arrayBuffer());
    if (h.byteLength < 30 || h.getUint32(0, true) !== 0x04034b50) throw new Error('damaged ZIP file');
    const start = f.offset + 30 + h.getUint16(26, true) + h.getUint16(28, true), raw = blob.slice(start, start + f.packed);
    if (f.method !== 0 && f.method !== 8) throw new Error('unknown compression');
    const r = (f.method ? raw.stream().pipeThrough(new DecompressionStream('deflate-raw')) : raw.stream()).getReader(), parts = [];
    for (let sum = 0; ;) {
      const { done, value } = await r.read();
      if (done) break;
      sum += value.length; total += value.length;
      if (sum > LIMIT.one || total > LIMIT.bytes) { r.cancel(); throw new Error('unpacks to more than this page reads'); }
      parts.push(value);
    }
    return new Uint8Array(await new Blob(parts).arrayBuffer());
  } };
}
async function pixels(data) {
  const i = await createImageBitmap(new Blob([data], { type: 'image/png' }));
  if (i.width > 1024 || i.height > 16384) return null;
  const g = new OffscreenCanvas(i.width, i.height).getContext('2d');
  g.drawImage(i, 0, 0);
  const d = g.getImageData(0, 0, i.width, i.height).data, out = new Int32Array(i.width * i.height);
  for (let k = 0; k < out.length; k++) out[k] = d[k * 4 + 3] << 24 | d[k * 4] << 16 | d[k * 4 + 1] << 8 | d[k * 4 + 2];
  return { w: i.width, h: i.height, argb: out };
}

/** The game's jar or a resource pack: its textures are drawn in the preview, and the icons of its own items become usable. */
async function addAssets(blob) {
  const z = await unzip(blob), names = [...z.files.keys()];
  if (!names.some(n => n.startsWith('assets/'))) throw new Error('there is no assets folder in it');
  const game = names.includes('version.json') && names.some(n => n.startsWith('net/minecraft/') || n.startsWith('assets/minecraft/textures/item/apple'));
  let found = 0;
  if (!game) {
    const dec = new TextDecoder();
    for (const n of names) {
      if (!n.startsWith('assets/') || n.startsWith('assets/trellis/')) continue;
      if (/^assets\/[^/]+\/(items|models)\/.*\.json$/.test(n) || /gui\/sprites\/.*\.mcmeta$/.test(n)) T.packText(n, dec.decode(await z.read(n)));
      else if (/^assets\/[^/]+\/textures\/.*\.png$/.test(n)) { const p = await z.read(n).then(pixels).catch(() => null); if (p) T.packImage(n, p.w, p.h, p.argb); }
    }
    found = T.packDone();
  }
  sources.push(z);
  bitmaps.clear();
  return game ? 'The game\'s textures are used in the preview.' : `A resource pack with ${found} icons.`;
}

// what was imported stays in this browser, so it doesn't have to be picked again
function db(mode, f) {
  return new Promise((ok, no) => {
    const r = indexedDB.open('trellis', 1);
    r.onupgradeneeded = () => r.result.createObjectStore('assets');
    r.onerror = () => no(r.error);
    r.onsuccess = () => { const t = r.result.transaction('assets', mode), q = f(t.objectStore('assets')); t.oncomplete = () => { ok(q?.result); r.result.close(); }; t.onerror = () => no(t.error); };
  });
}

async function importFiles(list) {
  const notes = [];
  for (const f of list) {
    try {
      const name = f.name.toLowerCase();
      if (name.endsWith('.png')) {
        const id = name.slice(0, -4).replace(/[^a-z0-9_.-]/g, '_'), data = new Uint8Array(await f.arrayBuffer()), p = await pixels(data);
        if (!p || !T.picture(id, p.w, p.h, p.argb, new Int8Array(data.buffer))) throw new Error('a picture has to be 7 to 256 pixels high, at most 256 wide, and not empty');
        sources.push({ read: async n => n === `assets/trellis/textures/image/${id}.png` ? data : null });
        bitmaps.clear();
        await db('readwrite', s => s.put(f, 'picture ' + f.name)).catch(() => {});
        notes.push(`${f.name}: use it as trellis:${id}. The exported resource pack has it; with the plugin, put it into plugins/Trellis/images.`);
      } else if (name.endsWith('.jar') || name.endsWith('.zip')) {
        const z = await unzip(f), own = [...z.files.keys()].filter(n => /^data\/[^/]+\/(layouts|components|themes)\/.+\.(json|ya?ml)$/.test(n));
        if (own.length) {
          const add = [];
          for (const n of own) {
            const [, ns, kind, ...rest] = n.split('/'), r = JSON.parse(T.read(new TextDecoder().decode(await z.read(n)), KINDS[kind])), bad = r.problems.find(p => p.error);
            if (bad) notes.push(`${n}, line ${bad.line}: ${bad.message}`); else add.push([kind, ns + ':' + rest.join('/').replace(/\.[a-z]+$/, ''), r.value]);
          }
          change(() => { for (const [k, id, v] of add) { project[k][id] = v; file = { kind: k, id }; } selected = ''; });
          notes.push(`${f.name}: ${add.length} files added.`);
        } else { notes.push(`${f.name}: ${await addAssets(f)}`); await db('readwrite', s => s.put(f, 'assets ' + f.name)).catch(() => {}); }
      } else {
        if (f.size > 20e6) throw new Error('the file is too large');
        const text = await f.text();
        let p = null;
        try { p = JSON.parse(text); } catch { /* YAML */ }
        if (p?.trellis === 1) {
          const bad = [];
          for (const k of Object.keys(KINDS)) for (const [id, v] of Object.entries(p[k] ?? {})) { const r = JSON.parse(T.read(JSON.stringify(v), KINDS[k])); const e = r.problems.find(x => x.error); if (!ID.test(id) || e) bad.push(`${id}: ${e?.message ?? 'not an id'}`); else p[k][id] = r.value; }
          if (bad.length) throw new Error(bad.join('; '));
          undo.push(snapshot()); redo = []; load(p); broken = false; frame = null; refresh();
          notes.push(`${f.name}: opened.`);
        } else {
          const r = JSON.parse(T.read(text, 'layout')), e = r.problems.find(x => x.error);
          if (e) throw new Error(`line ${e.line}: ${e.message}`);
          let id = 'my:' + name.replace(/\.[a-z]+$/, '').replace(/[^a-z0-9_.-]/g, '_');
          while (project.layouts[id]) id += '_';
          change(() => { project.layouts[id] = r.value; file = { kind: 'layouts', id }; selected = ''; frame = null; });
          notes.push(`${f.name}: added as ${id}.`);
        }
      }
    } catch (e) { notes.push(`${f.name} can't be read: ${e.message}`); }
  }
  iconList(); refresh();
  if (notes.length) modal('Import', close => [el('ul', {}, ...notes.map(n => el('li', { textContent: n }))), buttons(el('button', { textContent: 'OK', onclick: () => close() }))]);
}
function iconList() { $('icons').replaceChildren(...JSON.parse(T.iconIds()).map(i => el('option', { value: i }))); }

$('import').onclick = () => modal('Import', close => [
  el('p', { textContent: 'Files are only read inside this page and never sent anywhere. You can also drop them onto the window.' }),
  el('ul', {}, ...['A saved project, or a layout as JSON or YAML', 'A datapack (.zip) with layouts, components and themes', 'Minecraft\'s client .jar, to see the real item pictures', 'A resource pack (.zip), such as the one CraftEngine makes, to use its items', 'Your own pictures (.png)'].map(t => el('li', { textContent: t }))),
  buttons(el('button', { textContent: 'Forget imported assets', onclick: async () => { await db('readwrite', s => s.clear()).catch(() => {}); location.reload(); } }), el('button', { textContent: 'Cancel', onclick: () => close() }), el('button', { textContent: 'Choose files', onclick: () => { close(); $('pick').click(); } }))]);
$('pick').onchange = e => { const f = [...e.target.files]; e.target.value = ''; importFiles(f); };
addEventListener('dragover', e => e.preventDefault());
addEventListener('drop', e => { e.preventDefault(); if (e.dataTransfer.files.length) importFiles([...e.dataTransfer.files]); });

// ---- export ----
const projectFile = () => T.json(JSON.stringify({ trellis: 1, ...project }));
const baseName = () => file.id.replace(/[:/]/g, '_');
function showText(title, text, name, note) {
  return modal(title, close => [note ? el('p', { textContent: note }) : null, el('pre', { textContent: text }), buttons(el('button', { textContent: 'Copy', onclick: e => navigator.clipboard.writeText(text).then(() => { e.target.textContent = 'Copied'; }, () => { e.target.textContent = 'Not allowed here'; }) }), el('button', { textContent: 'Download', onclick: () => download(name, text, 'text/plain') }), el('button', { textContent: 'Close', onclick: () => close() }))].filter(Boolean));
}
const refused = (title, why, list) => modal(title, close => [el('p', { textContent: why }), el('ul', {}, ...list.map(x => el('li', { textContent: x }))), buttons(el('button', { textContent: 'OK', onclick: () => close() }))]);
function vanilla() {
  open();
  const r = JSON.parse(T.vanillaExport());
  if (!r.dialog) { refused('This layout needs the plugin', 'Minecraft alone can\'t do everything in it:', r.reasons); return null; }
  return r;
}
const EXPORTS = [
  ['Layout as YAML', 'For plugins/Trellis/layouts or a datapack', () => showText('YAML', T.yaml(JSON.stringify(tree())), baseName() + '.yml')],
  ['Layout as JSON', 'The same as JSON', () => showText('JSON', T.json(JSON.stringify(tree())), baseName() + '.json')],
  ['Datapack for the plugin', 'All layouts, components and themes of this project', () => download('trellis-layouts.zip', T.project(JSON.stringify(project)))],
  ['Skript', 'A command that builds this layout, to edit further. Skript can\'t be imported again.', () => { open(); const r = JSON.parse(T.skript(file.id)); return r.code ? showText('Skript', r.code, baseName() + '.sk') : refused('This can\'t be written as Skript', 'Skript has no words for:', r.problems); }, true],
  ['Minecraft dialog JSON', 'The finished dialog, which works without the plugin', () => { const r = vanilla(); return r && showText('Minecraft dialog', r.dialog, file.id.split(':').pop().replaceAll('/', '_') + '.json', ['Players need the resource pack.', ...r.notes].join(' ')); }, true],
  ['Vanilla datapack', 'The same as a datapack; open it with /dialog show', () => { if (vanilla()) download(baseName() + '-datapack.zip', T.datapack(file.id)); }, true],
  ['Resource pack', 'Fonts for every layout, with your own pictures', () => download('trellis-pack.zip', T.pack(true))],
  ['Pack files for CraftEngine', 'The same without pack.mcmeta: unpack it into a resourcepack folder of CraftEngine. With the plugin this happens by itself.', () => download('trellis-craftengine.zip', T.pack(false))],
];
$('export').onclick = async () => {
  const f = await modal('Export', close => [el('div', { className: 'list' }, ...EXPORTS.map(([t, d, run, only]) => el('button', { disabled: only && file.kind !== 'layouts', onclick: () => close(run) }, t, el('small', { textContent: d }))))]);
  if (f) { shown = ''; await f(); refresh(); }
};
$('save').onclick = () => download('trellis-project.json', projectFile(), 'application/json');

// ---- buttons and keys ----
$('add').onclick = async () => {
  const name = await modal('Add a component', close => {
    const groups = Object.entries(Object.groupBy(INFO.components, c => c.group));
    const list = el('div', { className: 'palette' }), search = el('input', { type: 'text', placeholder: 'Search' });
    const draw = () => list.replaceChildren(...groups.map(([g, l]) => [g, l.filter(c => (c.name + c.doc).toLowerCase().includes(search.value.toLowerCase()))]).filter(([, l]) => l.length).map(([g, l]) => el('section', {}, el('h3', { textContent: g }), ...l.map(c => el('button', { textContent: c.name, title: c.doc, onclick: () => close(c.name) })))));
    search.oninput = draw;
    search.onkeydown = e => { if (e.key === 'Enter') { e.preventDefault(); list.querySelector('button')?.click(); } };
    draw();
    return [el('div', { className: 'field' }, search), list];
  });
  if (name) insert(make(name));
};
$('dup').onclick = duplicate; $('del').onclick = remove; $('up').onclick = () => move(-1); $('down').onclick = () => move(1); $('in').onclick = indent; $('out').onclick = outdent;
$('wrap').append(...['row', 'column', 'grid', 'card', 'panel', 'stack', 'if', 'repeat'].map(w => el('option', { value: w, textContent: w })));
$('wrap').onchange = e => {
  const w = e.target.value, at = find(selected);
  e.target.value = '';
  if (at && w) change(() => { const n = make(w); n[slotOf(n)] = [at.node]; at.list[at.index] = n; selected = pathOf(n); });
};
$('undo').onclick = () => travel(undo, redo); $('redo').onclick = () => travel(redo, undo);
function setMode(m) { mode = m; $('modeSelect').ariaPressed = String(m === 'select'); $('modeTry').ariaPressed = String(m === 'try'); drawView(); drawNotes(); }
$('modeSelect').onclick = () => setMode('select'); $('modeTry').onclick = () => setMode('try');
$('reset').onclick = () => { shown = ''; trail = []; log = []; scroll = 0; frame = null; open(); };
$('screen').append(...SCREENS.map(([w, h, t], i) => el('option', { value: i, textContent: `${w} × ${h}`, title: t })));
$('screen').value = 1;
for (const i of ['screen', 'zoom', 'showBounds', 'showHits']) $(i).onchange = () => { drawView(); drawNotes(); };
$('sourceToggle').onclick = () => { const on = $('source').hidden; $('source').hidden = !on; $('sourceToggle').ariaPressed = String(on); drawView(); };
addEventListener('resize', () => later());
const format = j => { asJson = j; $('asJson').ariaPressed = String(j); $('asYaml').ariaPressed = String(!j); drawSource(); };
$('asYaml').onclick = () => format(false); $('asJson').onclick = () => format(true);
const look = l => { document.documentElement.dataset.look = l; try { localStorage.setItem('trellis-look', l); } catch { /* not kept then */ } };
$('look').onclick = () => look(document.documentElement.dataset.look === 'dark' ? 'light' : 'dark');

addEventListener('keydown', e => {
  if ($('modal').open) return;
  const typing = /^(INPUT|TEXTAREA|SELECT)$/.test(e.target.tagName), ctrl = e.ctrlKey || e.metaKey, k = e.key.toLowerCase();
  const run = f => { e.preventDefault(); f(); };
  if (ctrl && k === 's') return run($('save').onclick);
  if (typing) return;
  if (ctrl && k === 'z') return run(() => e.shiftKey ? travel(redo, undo) : travel(undo, redo));
  if (ctrl && k === 'y') return run(() => travel(redo, undo));
  if (ctrl && k === 'd') return run(duplicate);
  if (e.altKey && e.key === 'ArrowUp') return run(() => move(-1));
  if (e.altKey && e.key === 'ArrowDown') return run(() => move(1));
  if (e.altKey && e.key === 'ArrowRight') return run(indent);
  if (e.altKey && e.key === 'ArrowLeft') return run(outdent);
  if (e.key === 'Delete' || e.key === 'Backspace') return run(remove);
  if ((e.key === 'ArrowUp' || e.key === 'ArrowDown') && document.activeElement === $('tree')) run(() => { const l = ['']; if (file.kind !== 'themes') walk((n, p) => l.push(p)); selected = l[Math.max(0, Math.min(l.length - 1, l.indexOf(selected) + (e.key === 'ArrowUp' ? -1 : 1)))]; drawSide(); });
});

// ---- start ----
look((() => { try { return localStorage.getItem('trellis-look'); } catch { return null; } })() ?? (matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'));
iconList();
$('colors').append(...[...Object.keys(INFO.tokens).filter(k => typeof INFO.tokens[k] === 'string' && k !== 'frameBlock'), 'white', 'gray', 'dark_gray', 'black', 'yellow', 'gold', 'green', 'dark_green', 'aqua', 'dark_aqua', 'blue', 'red', 'dark_red', 'light_purple', 'dark_purple'].map(c => el('option', { value: c })));
$('styles').append(...INFO.styles.map(s => el('option', { value: s })));
let saved = null;
try { saved = JSON.parse(localStorage.getItem('trellis-project')); } catch { /* nothing usable */ }
if (saved?.project?.layouts) { load(saved.project); if (saved.project[saved.file?.kind]?.[saved.file.id]) file = saved.file; }
else load({ layouts: { 'example:changelog': JSON.parse(T.read(JSON.stringify(EXAMPLES.changelog), 'layout')).value } });
refresh();
db('readonly', s => s.getAllKeys()).then(async keys => {
  for (const k of keys ?? []) {
    const f = await db('readonly', s => s.get(k));
    try {
      if (k.startsWith('assets ')) await addAssets(f);
      else { const id = f.name.toLowerCase().slice(0, -4).replace(/[^a-z0-9_.-]/g, '_'), data = new Uint8Array(await f.arrayBuffer()), p = await pixels(data); if (p && T.picture(id, p.w, p.h, p.argb, new Int8Array(data.buffer))) sources.push({ read: async n => n === `assets/trellis/textures/image/${id}.png` ? data : null }); }
    } catch { /* a file that can't be read any more is left out */ }
  }
  if (keys?.length) { iconList(); bitmaps.clear(); open(true); }
}).catch(() => {});
