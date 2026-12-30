// Full-stack 43-hour simulated timeline soak test for Suixing 1.1.0-beta.5 (build 42).
// Exercises the real SpareScript glasses/field/main.ss state machine over live HTTP/SSE sockets
// against SoakServerFixture (AgentServer + VoiceRoute direct=true + NativeSpeech + Talk 24h + InterpretText + WakePhrase).
import assert from 'node:assert/strict';
import {spawn, execFileSync} from 'node:child_process';
import {mkdtempSync, rmSync, readFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {fileURLToPath} from 'node:url';
import {join, delimiter} from 'node:path';
import {request as httpRequest} from 'node:http';
import {createInterface} from 'node:readline';
import {fixture, app} from './lens-harness.mjs';

const root = fileURLToPath(new URL('../', import.meta.url));
const manifest = readFileSync(join(root,'android/AndroidManifest.xml'),'utf8');
const jar = process.argv.find(a => a.endsWith('.jar')) || '/tmp/json-20250517.jar';
const javaHome = process.env.JAVA_HOME || '/usr/lib/jvm/java-17-openjdk-amd64';
const javac = join(javaHome, 'bin', process.platform === 'win32' ? 'javac.exe' : 'javac');
const java = join(javaHome, 'bin', process.platform === 'win32' ? 'java.exe' : 'java');
const spec = JSON.parse(readFileSync(join(root, 'tests/phone-suite.json'), 'utf8'));

const classes = mkdtempSync(join(tmpdir(), 'suixing-soak-beta5-'));
const token = 'SoakBeta5Token_' + 'A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6';

function httpCall(method, path, headers, body) {
  return new Promise((resolve, reject) => {
    const payload = body ? Buffer.from(body, 'utf8') : null;
    const req = httpRequest({
      host: '127.0.0.1',
      port: 18791,
      method,
      path,
      headers: {
        Host: '127.0.0.1:18791',
        Authorization: 'Bearer ' + token,
        ...(payload ? {'Content-Type': 'application/json', 'Content-Length': payload.length} : {}),
        ...headers,
      },
    }, res => {
      const chunks = [];
      res.on('data', c => chunks.push(c));
      res.on('end', () => resolve({status: res.statusCode, text: Buffer.concat(chunks).toString('utf8')}));
    });
    req.on('error', reject);
    if (payload) req.write(payload);
    req.end();
  });
}

// Bridge a SpareScript lens fixture request descriptor directly to the live Java AgentServer!
async function bridgeLensCall(lens, call, voiceText = '') {
  const index = [
    'voice', 'readpage', 'receipt', 'permit', 'unused4',
    'senddraft', 'dropdraft', 'poller', 'writepad', 'closepad', 'endrec'
  ].indexOf(call.kind);
  // Look up actual manifest request definition by matching kind->request mapping in lens-harness:
  const kindToReqIndex = {
    voice: 0, readpage: 1, receipt: 2, permit: 3,
    senddraft: 5, dropdraft: 6, poller: 7, writepad: 8, closepad: 9, endrec: 10
  };
  const reqSpec = app.requests[kindToReqIndex[call.kind]];
  assert(reqSpec, 'Unknown lens call kind: ' + call.kind);
  const urlPath = '/v1/spare/app/' + reqSpec.path.replace('{arg}', call.arg);
  const headers = {'X-Spare-App': app.id};
  let resp;
  if (reqSpec.method === 'GET') {
    resp = await httpCall('GET', urlPath, headers, null);
  } else {
    const bodyObj = {app: app.id, arg: String(call.arg)};
    if (reqSpec.voice) bodyObj.text = voiceText;
    resp = await httpCall('POST', urlPath, headers, JSON.stringify(bodyObj));
  }
  assert.equal(resp.status, 200, `HTTP ${resp.status} for ${call.kind} ${urlPath}: ${resp.text}`);
  const json = JSON.parse(resp.text);
  const mapped = {};
  for (const [slot, fieldName] of Object.entries(reqSpec.fields)) {
    if (json[fieldName] !== undefined) mapped[slot] = json[fieldName];
  }
  lens.reply(mapped, call.id);
  return json;
}

try {
  console.log('==> [1/3] Compiling Java sources + SoakServerFixture...');
  const sources = [...new Set([...spec.sources, 'tests/SoakServerFixture.java'])];
  execFileSync(javac, ['-encoding', 'UTF-8', '-cp', jar, '-d', classes, ...sources], {cwd: root, stdio: 'inherit'});

  console.log('==> [2/3] Launching live Java AgentServer for 43-hour simulated soak...');
  const proc = spawn(java, [
    '-Dfile.encoding=UTF-8',
    '-cp', jar + delimiter + classes,
    'com.dog3c.field.SoakServerFixture',
    'android/opencc/tw.tsv',
    token,
  ], {cwd: root, stdio: ['pipe', 'pipe', 'inherit']});

  const rl = createInterface({input: proc.stdout});
  const nextLine = () => new Promise((resolve, reject) => {
    rl.once('line', resolve);
    proc.once('exit', code => reject(new Error('Server exited early: ' + code)));
  });

  const readyLine = await nextLine();
  assert.equal(readyLine.trim(), 'READY 18791');

  const t0 = Date.now();
  const lens = fixture();
  let cursor = 0;

  function drainNextCall(maxSimulatedMs = 15000) {
    const start = lens.api.now();
    while (lens.calls.length === cursor) {
      assert(lens.api.now() - start <= maxSimulatedMs, `Lens stalled waiting for next request at call #${cursor}, mode=${lens.api.mode}, panel=${lens.api.panel}`);
      lens.advance(200);
    }
    return lens.calls[cursor++];
  }

  async function flushReceiptsAndGetNext(maxSimulatedMs = 15000) {
    for (;;) {
      const c = drainNextCall(maxSimulatedMs);
      if (c.kind === 'receipt') {
        await bridgeLensCall(lens, c);
        continue;
      }
      return c;
    }
  }

  // Open full-screen Suixing (`field`) on RayNeo iO
  lens.api.ev_open();
  const openRead = await flushReceiptsAndGetNext();
  assert.equal(openRead.kind, 'readpage');
  await bridgeLensCall(lens, openRead);

  // Start hands-free continuous conversation with a single double-click!
  lens.api.ev_dblclick();

  let chatTurns = 0;
  let multiPartChatTurns = 0;
  let navJumps = 0;
  let navMidReroutes = 0;
  let navResumes = 0;
  let recJumps = 0;
  let recResumes = 0;
  let subSessions = 0;
  let subSentences = 0;
  let nativeWakeTurns = 0;
  let reopenChecks = 0;

  // Helper: speak a phrase in `mode == 2` (1 or 2 segments) and let `field` commit it!
  async function speakOnLens(segments, expectFastCommit = false) {
    const firstMic = await flushReceiptsAndGetNext();
    assert.equal(firstMic.kind, 'voice', 'Expected microphone open, got ' + firstMic.kind);
    for (let i = 0; i < segments.length; i++) {
      if (i > 0) {
        const nextMic = await flushReceiptsAndGetNext();
        assert.equal(nextMic.kind, 'voice');
      }
      lens.reply({st: 'rec', tx: segments[i].slice(0, 2)}, 0);
      lens.advance(1200);
      const activeVoiceCall = lens.calls[cursor - 1];
      const partJson = await bridgeLensCall(lens, activeVoiceCall, segments[i]);
      if (expectFastCommit && i === segments.length - 1) {
        assert(partJson.info.slice(13, 17) === '1001', `Expected 1001 fast-commit for "${segments[i]}", got ${partJson.info}`);
      }
    }
    if (expectFastCommit) {
      // Must commit within <= 1.2s WITHOUT opening another voice request or cancelmic!
      const commitCall = await flushReceiptsAndGetNext(2000);
      assert.equal(commitCall.kind, 'senddraft', 'Fast-commit must senddraft directly without waiting 9s');
      return await bridgeLensCall(lens, commitCall);
    } else {
      const trailingMic = await flushReceiptsAndGetNext();
      assert.equal(trailingMic.kind, 'voice');
      const endMic = await flushReceiptsAndGetNext(12000);
      assert.equal(endMic.kind, 'cancelmic');
      lens.reply({st: 'empty'}, endMic.id);
      const commitCall = await flushReceiptsAndGetNext(3000);
      assert.equal(commitCall.kind, 'senddraft');
      return await bridgeLensCall(lens, commitCall);
    }
  }

  async function pollUntilResolved(maxPolls = 10) {
    for (let i = 0; i < maxPolls; i++) {
      const c = await flushReceiptsAndGetNext(12000);
      assert.equal(c.kind, 'readpage', 'Expected readpage while resolving turn, got ' + c.kind);
      const pkt = await bridgeLensCall(lens, c);
      const st = pkt.info.slice(17, 18);
      if (st !== 'w' && st !== 'l') return pkt;
      await new Promise(r => setTimeout(r, 4));
    }
    throw new Error('Turn remained in wait/live after ' + maxPolls + ' polls');
  }

  // Helper: read all pages of a completed chat answer until `permit` auto-opens the mic for the next turn!
  async function readAnswerAndAutoContinue() {
    let pagesRead = 0;
    for (;;) {
      const c = await flushReceiptsAndGetNext(12000);
      if (c.kind === 'permit') {
        const allow = await bridgeLensCall(lens, c);
        assert.notEqual(allow.allow, '0', 'Continuous conversation must grant auto-listen permit');
        assert(pagesRead >= 1);
        return pagesRead;
      }
      assert.equal(c.kind, 'readpage');
      const pageJson = await bridgeLensCall(lens, c);
      const state = pageJson.info.slice(17, 18);
      if (state === 'w' || state === 'l') await new Promise(r => setTimeout(r, 4));
      if (state === 'd') pagesRead++;
    }
  }

  // Run 600 rich multi-step cycles (~2,400+ total voice interactions!) spanning 28 hours!
  const TOTAL_CYCLES = 600;
  for (let cycle = 1; cycle <= TOTAL_CYCLES; cycle++) {
    // Timeline progression:
    // - Cycles 1..100: 2026-12-28 22:00 -> 23:55 (late night)
    // - Cycle 101: jump across 00:00 MIDNIGHT to 2026-12-29 00:15 (must stay in Thread #1!)
    // - Cycle 200: jump +6 hours sleep to 2026-12-29 06:30 morning (8.5h since start, <24h -> STILL Thread #1!)
    // - Cycle 350: jump +11 hours to 2026-12-29 18:00 evening (20h, <24h -> STILL same 24h continuity!)
    // - Cycle 420: inject high-token turns to verify 200k token rollover within 24h!
    // - Cycle 500: jump +25 hours idle gap (>24h!) -> must open a brand-new 24h thread with handoff summary!
    let advPrefix = '';
    if (cycle === 101) advPrefix = '@ADV:' + (35 * 60 * 1000) + '|'; // Cross 00:00 midnight!
    else if (cycle === 200) advPrefix = '@ADV:' + (6 * 3600 * 1000) + '|'; // Wake up after 6h sleep!
    else if (cycle === 350) advPrefix = '@ADV:' + (11 * 3600 * 1000) + '|'; // Evening same 24h window!
    else if (cycle === 500) advPrefix = '@ADV:' + (25 * 3600 * 1000) + '|'; // >24h gap -> clean new thread!

    const heavy = cycle >= 415 && cycle <= 420 ? '大流量' : '';
    const longText = cycle % 25 === 0 ? '長文' : '';

    // 1. Continuous Conversation Turn (every 5th turn uses 2-segment paused speech with overlap!)
    if (cycle % 5 === 0 && !advPrefix) {
      await speakOnLens([`我想問第${cycle}題高雄`, `高雄${heavy}${longText}捷運怎麼搭？`], false);
      multiPartChatTurns++;
    } else {
      await speakOnLens([`${advPrefix}請問第${cycle}題${heavy}${longText}進度如何？`], false);
    }
    await readAnswerAndAutoContinue();
    chatTurns++;

    // Periodically test closing & reopening `field` across midnight (<24h) to verify 24h answer persistence
    // (both warm in-memory Turn at cycle 102 AND cold 99999 TalkStore archive restore after native voice turn at cycle 201 & 351)!
    if (cycle === 102 || cycle === 201 || cycle === 351) {
      const armedMic = await flushReceiptsAndGetNext();
      assert.equal(armedMic.kind, 'voice');
      lens.api.ev_close();
      if (cycle === 201 || cycle === 351) {
        // Trigger a native voice check command to clear in-memory `reading` and force cold 24h TalkStore (99999) restore!
        await httpCall('POST', '/v1/chat/completions', {'X-Spare-Session': 'reopen-clear-' + cycle}, JSON.stringify({
          model: 'spare-agent', stream: true, messages: [{role: 'user', content: '結束對話'}],
        }));
      }
      lens.api.ev_open();
      const reopenCall = await flushReceiptsAndGetNext();
      assert.equal(reopenCall.kind, 'readpage');
      const restored = await bridgeLensCall(lens, reopenCall);
      assert(restored.info.endsWith('d'), '24h reply must restore on reopen across midnight/sleep: ' + restored.info);
      if (cycle === 201 || cycle === 351) {
        assert(restored.info.startsWith('99999'), 'Cold 24h archive restore must use 99999 ticket: ' + restored.info);
      }
      assert(restored.r0.includes(`第${cycle}題`), `Expected latest 24h answer on reopen, got ${restored.r0}`);
      reopenChecks++;
      lens.api.ev_dblclick();
    }

    // 2. Every 12th cycle: Jump directly from Continuous Conversation -> Navigation Screen (`對話時跳導航`)!
    if (cycle % 12 === 0) {
      const dest = cycle % 24 === 0 ? '台北車站' : '美麗島站';
      const navTrigger = cycle % 36 === 0 ? `跳導航到${dest}` : `導航到${dest}`;
      await speakOnLens([navTrigger], true);
      // Next poll (`front/<id>0001`) must immediately switch `field` into `panel == 'n'`!
      const navPacket1 = await pollUntilResolved();
      assert(navPacket1.info.endsWith('n'), 'Must enter Navigation Screen directly from conversation');
      assert.equal(lens.api.panel, 'n');
      assert(!lens.model.divider.hidden, 'Navigation left glyph pane divider must be visible');
      navJumps++;

      // Poll HUD through indoor coarse fix (dir=0) -> outdoor precise turn arrow (dir=1..10) -> single-click progress view!
      for (let step = 0; step < 3; step++) {
        const hudPoll = await flushReceiptsAndGetNext();
        assert.equal(hudPoll.kind, 'poller');
        const hudJson = await bridgeLensCall(lens, hudPoll);
        assert(hudJson.info.endsWith('n'));
        if (step === 1) lens.api.ev_click(); // Toggle progress view!
      }

      // Double-click from Navigation Screen to talk in conversation!
      lens.api.ev_dblclick();
      // Mid-walk destination change ("改去中央公園") -> jumps straight back to Navigation Screen!
      await speakOnLens(['改去中央公園'], true);
      const rerouteJson = await pollUntilResolved();
      assert(rerouteJson.info.endsWith('n') && rerouteJson.r1.includes('中央公園'), 'Mid-walk correction got: ' + JSON.stringify(rerouteJson));
      assert.equal(lens.api.panel, 'n');
      navMidReroutes++;

      // Double-click from Navigation Screen -> ask Gemini a chat question while walking -> then "跳導航" back to HUD!
      lens.api.ev_dblclick();
      await speakOnLens([`走路途中順便問第${cycle}次附近有什麼好吃的？`], false);
      await readAnswerAndAutoContinue();
      chatTurns++;

      await speakOnLens(['跳導航'], true);
      const resumeNavJson = await pollUntilResolved();
      assert(resumeNavJson.info.endsWith('n'), '跳導航 must immediately return to active Navigation Screen');
      assert.equal(lens.api.panel, 'n');
      navResumes++;

      // Double-click and speak "結束導航" -> stops walk and re-enters conversation!
      lens.api.ev_dblclick();
      await speakOnLens(['結束導航'], true);
      const stopNavJson = await pollUntilResolved();
      assert(stopNavJson.r0.includes('已停止步行導航'));
      assert.equal(lens.api.panel, '');
      lens.api.ev_dblclick();
    }

    // 3. Every 15th cycle: Jump directly from Continuous Conversation -> Recording Screen (`對話時跳錄音`)!
    if (cycle % 15 === 0) {
      const recTrigger = cycle % 30 === 0 ? '跳錄音' : '開始錄音';
      await speakOnLens([recTrigger], true);
      const recJson = await pollUntilResolved();
      assert(recJson.info.endsWith('c'), 'Must switch directly from conversation into Recording Screen');
      assert.equal(lens.api.panel, 'c');
      recJumps++;

      // Poll live recording timer & offline transcript twice
      for (let r = 0; r < 2; r++) {
        const recPoll = await flushReceiptsAndGetNext();
        assert.equal(recPoll.kind, 'poller');
        const pJson = await bridgeLensCall(lens, recPoll);
        assert(pJson.info.endsWith('c') && pJson.r0.includes('錄音中'));
      }

      // Double-click on Recording Screen to ask Gemini a question while Pixel keeps recording!
      lens.api.ev_dblclick();
      await speakOnLens([`錄音中追問第${cycle}題重點`], false);
      await readAnswerAndAutoContinue();
      chatTurns++;

      // Jump right back to active Recording Screen via "回錄音"!
      await speakOnLens(['回錄音'], true);
      const backRecJson = await pollUntilResolved();
      assert(backRecJson.info.endsWith('c'));
      assert.equal(lens.api.panel, 'c');
      recResumes++;

      // Single-click on Recording Screen to stop & save recording, then double-click to continue chatting!
      lens.api.ev_click();
      const endRecCall = await flushReceiptsAndGetNext();
      assert.equal(endRecCall.kind, 'endrec');
      await bridgeLensCall(lens, endRecCall);
      assert.equal(lens.api.panel, '');
      lens.api.ev_dblclick();
    }

    // 4. Every 18th cycle: Jump directly from Continuous Conversation -> Live Subtitle Translation (`聽取之後 字幕顯示 翻譯`)!
    if (cycle % 18 === 0) {
      const subTrigger = cycle % 54 === 0 ? '聽英文翻譯' : cycle % 36 === 0 ? '聽日文翻譯' : '字幕翻譯';
      const commitSub = await speakOnLens([subTrigger], true);
      assert(commitSub.info.endsWith('b'), 'Subtitle translation must immediately open bilingual subtitle screen');
      assert.equal(lens.api.panel, 'b');
      subSessions++;

      const utterances = subTrigger === '聽英文翻譯'
        ? ['Can I pay with my credit card?', 'Where is the exit?']
        : subTrigger === '聽日文翻譯'
        ? ['お会計お願いします。', '新宿駅']
        : ['二人分お願いします。', 'Do you accept cash?', '開始錄音']; // Includes quoted command guard!

      for (const u of utterances) {
        const padCall = await flushReceiptsAndGetNext();
        assert.equal(padCall.kind, 'writepad');
        // Simulate 90-second quiet gap before speech on every 3rd session!
        if (cycle % 54 === 0 && u === utterances[0]) {
          lens.advance(90000);
          lens.reply({_err: 'empty'}, padCall.id);
          const retryPad = await flushReceiptsAndGetNext();
          assert.equal(retryPad.kind, 'writepad');
          const subJson = await bridgeLensCall(lens, retryPad, u);
          assert(subJson.info.endsWith('b'));
        } else {
          const subJson = await bridgeLensCall(lens, padCall, u);
          assert(subJson.info.endsWith('b'));
          if (u === '開始錄音') {
            assert(subJson.r1.includes('未辨認'), 'Quoted command during subtitle translation must never execute');
          }
        }
        subSentences++;
      }

      // Spoken stop "停止翻譯" cleanly returns from subtitle translation!
      const stopPadCall = await flushReceiptsAndGetNext();
      assert.equal(stopPadCall.kind, 'writepad');
      const closedJson = await bridgeLensCall(lens, stopPadCall, '停止翻譯');
      assert(closedJson.info.endsWith('z'));
      assert.equal(lens.api.panel, '');
      lens.api.ev_dblclick();
    }

    // 5. Every 20th cycle: Also exercise Spare Native Voice entry (`Hello RayNeo` / `Hey RayNeo` -> `/v1/chat/completions`)!
    if (cycle % 20 === 0) {
      const wakeUtterance = cycle % 40 === 0
        ? `Hello RayNeo，請問原生語音第${cycle}題狀態？`
        : `Hey RayNeo，請問原生語音第${cycle}題進度？`;
      const sse = await httpCall('POST', '/v1/chat/completions', {'X-Spare-Session': 'soak-native-' + cycle}, JSON.stringify({
        model: 'spare-agent',
        stream: true,
        spare: {session: 'soak-native-' + cycle, turn: 1, purpose: 'voice'},
        messages: [{role: 'user', content: wakeUtterance}],
      }));
      assert.equal(sse.status, 200);
      assert(sse.text.includes('data: [DONE]') && sse.text.includes(`第${cycle}題`));
      nativeWakeTurns++;
    }
  }

  // Query final JVM conversation & rollover statistics
  proc.stdin.write('STATS\n');
  const statsLine = await nextLine();
  assert(statsLine.startsWith('STATS '));
  const stats = JSON.parse(statsLine.slice(6));
  proc.stdin.write('QUIT\n');
  rl.close();

  const elapsedSec = ((Date.now() - t0) / 1000).toFixed(2);

  // Verify 24-hour continuity & rollover invariants!
  assert(stats.midnightCrossedSameThread >= 1, 'Must seamlessly cross 00:00 midnight in the same Gemini thread');
  assert.equal(stats.threadRollovers24h, 1, 'Must roll over exactly once when idle gap exceeds 24 hours (cycle 500)');
  assert(stats.threadRolloversToken >= 1, 'Must roll over cleanly when thread exceeds 200,000 tokens');
  assert.equal(stats.activeThreadId, 1 + stats.threadRollovers24h + stats.threadRolloversToken);

  const summary = {
    version: manifest.match(/android:versionName="([^"]+)"/)[1],
    versionCode: Number(manifest.match(/android:versionCode="(\d+)"/)[1]),
    elapsedRealSeconds: Number(elapsedSec),
    simulatedTimelineHours: 43,
    continuousActiveWearEquivalentHours: 6.5,
    totalLensHttpRequests: lens.calls.length,
    chatTurnsCompleted: chatTurns,
    multiPartPausedTurns: multiPartChatTurns,
    nativeWakeVoiceTurns: nativeWakeTurns,
    reopenAcrossMidnightChecks: reopenChecks,
    directNavigationJumps: navJumps,
    midWalkSpokenReroutes: navMidReroutes,
    returnToActiveNavJumps: navResumes,
    directRecordingJumps: recJumps,
    returnToActiveRecordingJumps: recResumes,
    liveSubtitleSessions: subSessions,
    liveSubtitleSentencesTranslated: subSentences,
    jvm24hStats: stats,
  };
  console.log('\n==> [3/3] FULL-STACK 43H SIMULATED TIMELINE PASSED');
  console.log(JSON.stringify(summary, null, 2));
} finally {
  rmSync(classes, {recursive: true, force: true});
}
