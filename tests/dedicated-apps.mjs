// Offline contract, optical geometry, and state-machine verification for
// dedicated standalone glasses apps: 隨行翻譯 (glasses/translate) & 隨行錄音 (glasses/record).
import assert from 'node:assert/strict';
import vm from 'node:vm';
import {readFileSync} from 'node:fs';

function loadDedicatedApp(slug) {
  const read = f => readFileSync(new URL(`../glasses/${slug}/${f}`, import.meta.url));
  const manifest = JSON.parse(read('app.json'));
  const code = read('main.ss').toString();
  const icon = read('icon.png');

  // Verify manifest & icon hardware constraints
  assert.equal(manifest.id, 'dev.fixture.' + slug);
  assert(Buffer.byteLength(manifest.id) <= 31 && Buffer.byteLength(manifest.name) <= 23);
  assert.equal(manifest.min_api, 4);
  assert.equal(icon.readUInt32BE(16), 44, slug + ' icon width must be 44');
  assert.equal(icon.readUInt32BE(20), 44, slug + ' icon height must be 44');
  assert.equal(icon[25], 0, slug + ' icon must be 8-bit grayscale PNG (color_type 0)');
  assert(!/persist\s|save\(|https?:/.test(code));

  // Verify 18 px 5-row non-overlapping optical layout
  const texts = manifest.ui.filter(e => e.type === 'text');
  assert.equal(texts.length, 5);
  for (let i = 0; i < 5; i++) {
    assert.equal(texts[i].id, 'line' + i);
    assert.equal(texts[i].size, 18);
    assert.equal(texts[i].x, 14);
    assert.equal(texts[i].y, 3 + i * 33);
    assert.equal(texts[i].w, 512);
    assert.equal(texts[i].h, 33);
  }
  for (const item of manifest.ui) {
    assert(item.x >= 0 && item.y >= 0 && item.x + item.w <= 540 && item.y + item.h <= 195);
  }

  const layout = Object.fromEntries(manifest.ui.map(el => [el.id, el]));
  const jsSource = code.replace(/^fn /gm, 'function ').replace(/^on /gm, 'function ev_');

  function mount({online = true, screen = true} = {}) {
    const model = JSON.parse(JSON.stringify(layout));
    const calls = [], holds = [];
    let ticks = 0, packet = {}, requestId = 0, period = 0, exited = false, folded = 0, worn = 1;
    const ui = name => { assert(model[name], name); return model[name]; };
    const api = {
      clock: () => 600 + Math.floor(ticks / 60000),
      battery: () => 85,
      pad: (n, w) => String(Math.trunc(n)).padStart(w, '0'),
      len: s => Buffer.byteLength(s),
      sub: (s, start, n) => s.slice(start, start + n),
      num: s => parseInt(s, 10) || 0,
      str: String,
      now: () => ticks,
      min: Math.min,
      max: Math.max,
      clamp: (n, a, b) => Math.max(a, Math.min(b, Math.trunc(n))),
      connected: () => +online,
      has: k => +(k === 'screen' && screen),
      data: k => packet[k] ?? '',
      rand: n => (requestId * 3761 + 782) % n,
      sys: k => k === 'folded' ? folded : k === 'worn' ? worn : 0,
      exit() { exited = true; },
      screen: (mode, seconds) => { assert(screen); holds.push([ticks, mode, seconds]); },
      text: (id, v) => { ui(id).text = String(v); },
      show: (id, v) => { ui(id).hidden = !v; },
      move: (id, x, y) => { ui(id).x = x; ui(id).y = y; },
      gray: (id, v) => { ui(id).gray = v; },
      size: (id, w, h) => { ui(id).w = w; ui(id).h = h; },
      timer: (id, ms) => { assert.equal(id, 0); assert(ms === 0 || ms === 200); period = ms; },
      request: (kind, arg) => {
        if (!online) return 0;
        requestId = requestId % 255 + 1;
        calls.push({ms: ticks, id: requestId, kind, arg});
        return requestId;
      }
    };
    for (const id of [...Object.keys(layout), ...manifest.requests.map(r => r.name)]) api[id] = id;
    vm.runInNewContext(jsSource, api, {timeout: 1000});
    return {
      api, calls, model, holds,
      get exited() { return exited; },
      get last() { return calls.at(-1); },
      advance(ms) {
        assert.equal(ms % 200, 0);
        for (let i = 0; i < ms; i += 200) { ticks += 200; if (period) api.ev_timer(0); }
      },
      reply(fields, seq = requestId) {
        const orig = calls.findLast(c => c.id === seq);
        const tagged = orig && !fields._err && orig.kind !== 'cancelmic';
        packet = {...packet, ...(tagged ? {tag: orig.arg} : {}), ...fields};
        api.ev_data(seq);
      },
      setOnline(v) { online = v; },
      setWorn(w, f = 0) { worn = w; folded = f; api.ev_sys('worn'); }
    };
  }
  return {manifest, mount};
}

// === Test 1: 隨行翻譯 (glasses/translate) — Instant-open bilingual subtitle translation ===
{
  const tr = loadDedicatedApp('translate');
  const g = tr.mount();
  g.api.ev_open();
  // Immediately sends startpad WITHOUT needing any double-click or spoken command!
  assert.equal(g.last.kind, 'startpad');
  const key0 = parseInt(g.last.arg, 10);
  assert(key0 >= 1 && key0 < 99999, 'Default langMode=0 auto key');
  const keyStr = String(key0).padStart(5, '0');
  g.reply({
    info: `${keyStr}000000060001b`,
    r0: '日／英自動 → 繁中',
    r1: '請讓對方說話',
    r2: '每段結束後顯示翻譯',
    r3: '原音不存到隨行',
    r4: '● 請說'
  });

  // Within 400ms, automatically opens writepad mic!
  g.advance(400);
  assert.equal(g.last.kind, 'writepad');
  assert.equal(g.last.arg, String(400000000 + 100000 + key0));

  // Partial speech indicator updates footer without wiping previous rows
  g.reply({st: 'rec', tx: '新宿駅'}, 0);
  assert(g.model.line4.text.includes('正在聽取'));
  assert.equal(g.model.line0.text,'新宿駅');
  assert.equal(g.model.line2.text,'');

  // Sentence 1 translated
  g.reply({
    info: `${keyStr}000100060001b`,
    r0: '新宿駅はどこですか',
    r1: '請問新宿車站在哪裡',
    r2: '',
    r3: '',
    r4: ''
  });
  assert.equal(g.model.line0.text, '新宿駅はどこですか');
  assert.equal(g.model.line1.text, '請問新宿車站在哪裡');

  // Survives 2 minutes (120,000 ms) of empty quiet timeouts without dropping out!
  g.advance(1400);
  assert.equal(g.last.kind, 'writepad');
  g.reply({st:'rec',tx:'次の電車'},0);
  assert.equal(g.model.line0.text,'次の電車');
  assert.equal(g.model.line2.text,'請問新宿車站在哪裡');
  assert.match(g.model.line4.text,/前句/);
  g.reply({_err:'empty'});g.advance(1200);
  assert.equal(g.model.line0.text,'新宿駅はどこですか');
  for (let q = 0; q < 4; q++) {
    g.advance(30000);
    g.reply({_err: 'empty'});
    g.advance(400);
    assert.equal(g.last.kind, 'writepad', 'Must keep listening across quiet gaps up to 5 min');
  }
  // Previous subtitle STILL preserved on screen during silence!
  assert.equal(g.model.line1.text, '請問新宿車站在哪裡');

  // Crown turn switches language mode -> auto (0) -> Japanese (1 -> 100000 + key) -> English (2 -> 200000 + key)!
  g.api.ev_crown(1);
  assert.equal(g.last.kind, 'startpad');
  const jaArg = parseInt(g.last.arg, 10);
  assert(jaArg > 100000 && jaArg < 200000, 'Crown +1 must switch to Japanese (100000+key)');
  assert(g.model.line0.text.includes('日文'));

  // Single-click pauses, keeping subtitle visible; single-click again resumes!
  const jaKeyStr = String(jaArg % 100000).padStart(5, '0');
  g.reply({info: `${jaKeyStr}000000060001b`, r0: '日文 → 繁中', r1: '請說話', r2: '', r3: '', r4: ''});
  g.advance(400);
  assert.equal(g.last.kind, 'writepad');
  g.api.ev_click();
  assert(g.model.line4.text.includes('已暫停'));
  g.api.ev_click();
  assert.equal(g.last.kind, 'startpad', 'Single-click when paused must resume immediately');

  // Long-press exits cleanly and releases screen wake lock
  g.api.ev_longpress();
  assert.equal(g.exited, true);
  assert.equal(g.holds.at(-1)[1], 0);
}

// === Test 2: 隨行錄音 (glasses/record) — Instant-open continuous Pixel recording ===
{
  const rec = loadDedicatedApp('record');
  const g = rec.mount();
  g.api.ev_open();
  // Immediately sends startrec on open ("點進去就可以開著錄音")!
  assert.equal(g.last.kind, 'startrec');
  assert(g.model.line0.text.includes('啟動錄音中'));

  // Case A: Phone returns 99998 warmup frame first while Vosk loads, then real panelKey 42319 on next poll!
  g.reply({
    info: '99998000000030000c',
    r0: '●  準備錄音   00:00',
    r1: 'Pixel 麥克風啟動中',
    r2: '正在載入離線聽寫模型',
    r3: '',
    r4: ''
  });
  assert.equal(g.model.line0.text, '●  準備錄音   00:00');

  g.advance(1200);
  assert.equal(g.last.kind, 'poller');
  assert.equal(parseInt(g.last.arg, 10) % 2, 1, 'Poller ticket must be odd for recording HUD');
  g.reply({
    info: '42319000200030000c',
    r0: '●  錄音中   00:08',
    r1: 'Pixel 麥克風  ·  2 段',
    r2: '第一段會議討論重點',
    r3: '第二段待辦事項整理',
    r4: ''
  });
  assert.equal(g.model.line0.text, '●  錄音中   00:08');
  assert.equal(g.model.line2.text, '第一段會議討論重點');

  // Single-click stops and encrypts/saves the recording using exact ledger=42319!
  g.api.ev_click();
  assert.equal(g.last.kind, 'endrec');
  assert.equal(g.last.arg, '42319');
  g.reply({
    info: '00000000100000000z',
    r0: '已停止錄音並加密存檔',
    r1: '請到隨行的筆記頁查看',
    r2: '',
    r3: '',
    r4: ''
  });
  assert.equal(g.model.line1.text, '已停止錄音並加密存檔');
  assert(g.model.line4.text.includes('單擊開始新錄音'));

  // Single-click again while stopped immediately starts a brand-new recording!
  g.api.ev_click();
  assert.equal(g.last.kind, 'startrec');
  g.reply({
    info: '51204000100030000c',
    r0: '●  錄音中   00:01',
    r1: 'Pixel 麥克風  ·  1 段',
    r2: '新的一段錄音開始',
    r3: '',
    r4: ''
  });

  // Long-press exits lens UI WITHOUT sending endrec (Pixel continues recording in pocket!)
  const callsBeforeExit = g.calls.length;
  g.api.ev_longpress();
  assert.equal(g.exited, true);
  assert.equal(g.calls.length, callsBeforeExit, 'Long-press exit must keep background recording running');
  assert.equal(g.holds.at(-1)[1], 0);
}

console.log('Dedicated apps passed: 隨行翻譯 (instant-open bilingual subtitles) & 隨行錄音 (instant-open continuous recording) verified.');
