// Full-screen text. No app-owned persistent variables or recording.
var active = 0;
var mode = 0;
var current = 0;
var target = 0;
var total = 0;
var answer = 0;
var serial = 0;
var seqno = 0;
var started = 0;
var due = 0;
var opened = 0;
var hold = 0;
var keep = 0;
var renew = 0;
var autoAt = 0;
var paused = 0;
var reading = 0;
var arm = 0;
var retry = 0;
var beat = 0;
var ticket = 0;
var alternate = 0;
var confirm = 0;
var confirmSeq = 0;
var chain = 0;
var micNext = 0;
var heard = 0;
var keepText = 0;
var permitSeq = 0;
var permitDue = 0;
var requested = 0;
// Parts are full dictation segments; only the phone holds the merged text.
var voiceKey = 0;
var pieces = 0;
var gapUntil = 0;
var gapReady = 0;
var pauseMs = 6000;
var settle = 0;
var stopSeq = 0;
var restarting = 0;
var quick = 0;
var sentAt = 0;
var saved0 = "";
var saved1 = "";
var saved2 = "";
var saved3 = "";
var saved4 = "";
var panel = "";
var marker = 0;
var ledger = 0;
var savedCount = 0;
var closing = 0;
var swapped = 0;
var valid = 0;
var standby = 0;
var minute = -1;
var relay = 0;
var away = 0;
var bilingual = 0;
// A partial is already limited by Spare to 63 UTF-8 bytes. Split long
// English at a space, never through a multibyte glyph.
fn showSource(s) {
  var cut = 39;
  if (len(s) > 40) {
    while (cut >= 24 && sub(s,cut,1) != " ") { cut -= 1; }
    if (cut >= 24) {
      text(line0,sub(s,0,cut)); text(line1,sub(s,cut+1,63)); return;
    }
  }
  text(line0,s); text(line1,"");
}


fn lit() {
  if (away) { return; }
  if (has("screen") && now() >= renew) {
    screen(1, 24);
    renew = now() + 10500;
  }
  keep = now() + 75000;
}
fn release() {
  if (renew && has("screen")) { screen(0, 0); }
  renew = 0;
  keep = 0;
}
fn clockface() {
  minute = clock();
  text(watch,pad(minute / 60,2) + ":" + pad(minute % 60,2));
  var left = battery();
  if (left >= 0 && left <= 100) { text(cell,str(left) + "%"); }
  else { text(cell,""); }
}
fn front(v) {
  standby = v && mode != 2 && !arm;
  show(mark,standby); show(watch,standby); show(cell,standby);
  if (standby) { clockface(); }
  var bars = v && !standby;
  show(bar0, bars); show(bar1, bars); show(bar2, bars); show(bar3, bars);
  show(bar4, bars); show(bar5, bars); show(bar6, bars); show(bar7, bars);
  show(lead, v); show(tip, v);
  show(line0, !v); show(line1, !v); show(line2, !v); show(line3, !v); show(line4, !v);
  show(statebar, !v); show(track, !v); show(meter, !v);
  if (v) {
    show(digit0, 0); show(digit1, 0); show(digit2, 0);
    show(digit3, 0); show(digit4, 0); show(digit5, 0);
    show(digit6, 0); show(digit7, 0); show(digit8, 0);
  }
}
fn landing(a, b) {
  front(1);
  text(lead, a); text(tip, b);
}
fn fail(a, b) {
  if (panel != "") { leaveLive(); }
  chain = 0; permitSeq = 0; permitDue = 0; micNext = 0; keepText = 0;
  seqno = 0; arm = 0; mode = 0; reading = 0; target = 0; total = 0;
  current = 0; answer = 0; autoAt = 0; paused = 0;
  landing(a, b);
  lit();
}
fn digit(el, val, at) {
  if (at >= len(val)) { show(el, 0); return; }
  var ch = sub(val, len(val) - 1 - at, 1);
  var index = 10;
  if (ch != "/") { index = num(ch); }
  image(el, index); show(el, 1);
}
fn pageMeter(pos, pages) {
  var counter = str(pos) + "/" + str(pages);
  digit(digit0, counter, 0); digit(digit1, counter, 1); digit(digit2, counter, 2);
  digit(digit3, counter, 3); digit(digit4, counter, 4); digit(digit5, counter, 5);
  digit(digit6, counter, 6); digit(digit7, counter, 7); digit(digit8, counter, 8);
  var at = 451 - len(counter) * 8;
  move(track, at, 181); move(meter, at, 181);
  size(meter, clamp(60 * pos / pages, 2, 60), 2);
}
fn footer() {
  if (mode != 3) { return; }
  var label = 17;
  if (current < answer) {
    label = 11;
    if (reading == 1) { label = 12; }
  } else {
    if (paused) { label = 13; }
    else if (current < total) { label = 14; }
    else if (reading) { label = 15; }
    else if (chain) { label = 16; }
  }
  image(statebar, label);
  var pos = current;
  var pages = max(1,answer-1);
  if (current >= answer) { pos = current - answer + 1; pages = max(1,total-answer+1); }
  pageMeter(pos, pages);
}
fn fetch() {
  if (!active || seqno || arm || mode == 2) { return; }
  if (!connected()) { fail("尚未連線", "請在 Pixel 開啟隨行與 Spare"); return; }
  started = now(); due = now() + 1150;
  requested = target;
  alternate = 1 - alternate;
  ticket = alternate * 1000000000 + serial * 10000 + target + 1;
  seqno = request(readpage, str(ticket));
  if (!seqno) { fail("連線中斷", "單擊重新連線"); }
}
fn disarm() {
  chain = 0; permitSeq = 0; permitDue = 0; arm = 0; micNext = 0;
}
fn clearPieces() {
  pieces = 0; gapUntil = 0; settle = 0; stopSeq = 0; restarting = 0; quick = 0;
}
fn saveBody() {
  saved0 = data("r0"); saved1 = data("r1"); saved2 = data("r2");
  saved3 = data("r3"); saved4 = data("r4");
}
fn showBody() {
  text(line0, saved0); text(line1, saved1); text(line2, saved2);
  text(line3, saved3); text(line4, saved4);
}
fn clearBody() {
  saved0 = ""; saved1 = ""; saved2 = ""; saved3 = ""; saved4 = "";
}
fn abandon() {
  if (pieces && mode == 2 && connected() && now() >= due) { request(dropdraft,str(voiceKey)); }
  clearPieces();
}
fn sendNow() {
  if (mode != 2 || !pieces || !active || !connected()) { return; }
  settle = 0; stopSeq = 0; gapUntil = 0; restarting = 0; mode = 4;
  ticket = pieces * 100000 + voiceKey;
  sentAt = now(); due = now() + 1150;
  seqno = request(senddraft, str(ticket));
  if (!seqno) { fail("尚未送出","雙擊重新提問"); return; }
  show(meter,0); show(track,0); image(statebar,12);
}
fn endPause() {
  if (!settle && mode == 2 && pieces && connected()) {
    if (seqno) { stopSeq = request(cancelmic,"end"); }
    settle = now() + 450; gapUntil = 0;
    size(meter, 2, 2); image(statebar, 12);
  }
}
fn anotherPart() {
  if (!active || !connected() || mode != 2 || !pieces || settle) { return; }
  heard = 0; ticket = pieces * 100000 + voiceKey;
  started = now(); due = now() + 1100;
  if (!gapUntil) { gapUntil = started + pauseMs; gapReady = 0; }
  seqno = request(voice,str(ticket));
  if (!seqno) { fail("未能接續收音", "這句未送出，請再雙擊"); return; }
  image(statebar,22);
  move(track,465,181); move(meter,465,181);
  size(meter,clamp((gapUntil - now()) * 60 / pauseMs,2,60),2);
  show(track,1); show(meter,1);
}
fn tookPart() {
  var info = data("info");
  var count = num(sub(info,5,4));
  if (len(info) != 18 || num(sub(info,0,5)) != voiceKey || count != pieces + 1 || count > 64) {
    fail("這句沒有送出", "請再雙擊重說"); return;
  }
  var waitCode = num(sub(info,13,4));
  if (waitCode >= 1003 && waitCode <= 1015) { pauseMs = (waitCode - 1000) * 1000; }
  else { pauseMs = 6000; }
  pieces = count; mode = 2; stopSeq = 0; settle = 0; restarting = 0;
  heard = 0; gapUntil = 0; micNext = 0; seqno = 0;
  front(1); front(0);
  text(line0, data("r0")); text(line1, data("r1")); text(line2, data("r2"));
  text(line3, data("r3")); text(line4, data("r4"));
  show(track,0); show(meter,0); image(statebar,19); lit();
  if (quick || waitCode == 1001) { settle = max(due, now() + 200); image(statebar,12); return; }
  if (now() >= due) { anotherPart(); }
}
fn quiet(stop) {
  if (stop && mode == 2 && connected()) { request(cancelmic,"stop"); }
  abandon(); disarm(); seqno = 0; confirm = 0; paused = 0; heard = 0;
  due = now() + 1150;
  if (keepText && current > 0) {
    mode = 3; target = current; reading = 0; autoAt = 0;
    front(0); showBody(); footer(); image(statebar, 18); lit();
  } else { fail("已暫停", "雙擊表冠，再次開口"); }
}
fn listen(next) {
  if (!connected()) { fail("尚未連線", "請在 Pixel 開啟隨行與 Spare"); return; }
  if (mode == 2 || arm || mode == 4 || away || (mode == 3 && reading)) { return; }
  keepText = mode == 3 && !reading && current >= answer && current > 0;
  confirm = 0; clearPieces(); permitSeq = 0; permitDue = 0;
  chain = 1; micNext = next; heard = 0;
  lit(); mode = 1; arm = 1; seqno = 0; reading = 0; autoAt = 0; paused = 0;
  if (keepText) { image(statebar, 19); }
  else { landing("準備收音", "看見「請說」再開口"); }
}
fn startMic() {
  if (!active || away || !connected()) { quiet(0); return; }
  arm = 0; mode = 2; retry = 0;
  ticket = 1 + rand(97997);
  if (ticket == serial) { ticket = ticket + 1; }
  voiceKey = ticket;
  started = now(); opened = now(); due = now() + 1100;
  seqno = request(voice, str(ticket));
  if (!seqno) { quiet(0); return; }
  if (keepText) { image(statebar, 20); }
  else { landing("請說", "停頓時可以接著說　·　單擊取消"); }
}
fn accepted() {
  serial = voiceKey; clearPieces(); keepText = 0; micNext = 0; heard = 0;
  current = 0; target = 0; answer = 0; total = 0; mode = 1;
}

// Live pages use the same 18 px text rows and never open a notification.
// On runtime 4, narrow rectangles also work as a large monochrome arrow.
fn box(el, x, y, w, h) {
  move(el, x, y); size(el, w, h); show(el, 1);
}
fn sliceHead(el, d, i) {
  if (d == 2 || d == 3) {
    if (d == 2) { box(el, 25 + i * 3, 70 - i * 3, 4, 6 + i * 6); }
    else { box(el, 145 - i * 3, 70 - i * 3, 4, 6 + i * 6); }
  } else if (d == 1 || d == 6) {
    if (d == 1) { box(el, 84 - i * 3, 34 + i * 3, 6 + i * 6, 4); }
    else { box(el, 47 - i * 3, 142 - i * 3, 6 + i * 6, 4); }
  } else if (d == 4 || d == 9) {
    box(el, 44 + i * 6, 42 + i * 6, 8, 26);
  } else if (d == 5 || d == 10) {
    box(el, 124 - i * 6, 42 + i * 6, 8, 26);
  } else { show(el, 0); }
}
fn glyph(d) {
  show(elbow, 0); show(shaft, 0); show(tail, 0);
  show(halo, d == 7 || d == 8);
  if (d == 1) { box(shaft, 78, 68, 18, 88); }
  if (d == 2) { box(elbow, 57, 64, 69, 18); box(shaft, 108, 74, 18, 77); }
  if (d == 3) { box(elbow, 48, 64, 69, 18); box(shaft, 48, 74, 18, 77); }
  if (d == 4 || d == 9) { box(shaft, 40, 38, 18, 67); box(elbow, 42, 38, 63, 18); }
  if (d == 5 || d == 10) { box(shaft, 118, 38, 18, 67); box(elbow, 71, 38, 63, 18); }
  if (d == 6) { box(shaft, 41, 48, 18, 65); box(elbow, 41, 39, 92, 18); box(tail, 115, 50, 18, 106); }
  if (d == 7) { box(shaft, 81, 135, 12, 28); }
  if (d == 8) { box(shaft, 72, 81, 30, 30); }
  if (d == 0) { box(shaft, 63, 63, 15, 65); box(tail, 96, 63, 15, 65); }
  sliceHead(fin0,d,0); sliceHead(fin1,d,1); sliceHead(fin2,d,2);
  sliceHead(fin3,d,3); sliceHead(fin4,d,4); sliceHead(fin5,d,5);
  sliceHead(fin6,d,6); sliceHead(fin7,d,7); sliceHead(fin8,d,8);
  sliceHead(fin9,d,9); sliceHead(fin10,d,10); sliceHead(fin11,d,11); sliceHead(fin12,d,12);
}
fn inset(v) {
  var x = 14;
  if (v) { x = 184; }
  move(line0,x,3); move(line1,x,36); move(line2,x,69);
  move(line3,x,102); move(line4,x,135); show(divider,v);
}
fn leaveLive() {
  if (panel == "n") { glyph(-1); inset(0); }
  bilingual = 0;
  panel = ""; seqno = 0; valid = 0; closing = 0; swapped = 0;
  settle = 0; heard = 0; retry = 0;
  gray(line0,248); gray(line1,248); gray(line2,248); gray(line3,248); gray(line4,248);
}
fn stopPad() {
  if (panel == "b" && connected()) {
    if (seqno) { request(cancelmic,"stop"); }
    request(closepad,str(ledger));
  }
}
fn liveFrame(s) {
  var info = data("info");
  var key = num(sub(info,0,5));
  var n = num(sub(info,5,4));
  var ttl = num(sub(info,9,4));
  var age = now() - started;
  var restore = !valid;
  if (s == "z") { fail(data("r0"),data("r1")); return; }
  if (len(info) != 18 || (panel != "" && panel != s) || (s == "b" && (key != voiceKey || (panel == "" && n != 0) || (panel == "b" && n != savedCount + 1)))) {
    fail("狀態已變更","請重新開啟"); return;
  }
  if (s == "b") {
    ledger = key; savedCount = n; heard = 0; valid = now() + 41000; settle = 0;
    bilingual = num(sub(info,13,4)) > 0;
    if (bilingual) { valid = now() + 300000; }
  } else {
    valid = started + min(2750, ttl * 1000);
    if (age < 0 || now() + 150 >= valid || (s == "n" && n > 10)) {
      fail("等待更新","請先看手機"); return;
    }
    ledger = key;
  }
  if (mode != 5 || restore) {
    disarm(); clearPieces(); clearBody(); front(1); front(0);
    show(track,0); show(meter,0); show(statebar,0);
    gray(line0,185); gray(line4,165); gray(line1,255); gray(line2,255);
    if (s == "n") { inset(1); }
  }
  mode = 5; panel = s; confirm = 0; reading = 0; retry = 0; keepText = 0;
  if (s == "n") { glyph(n); }
  saveBody(); showBody(); lit();
  if (bilingual) {
    gray(line0,190); gray(line1,190); gray(line2,255); gray(line3,255);
  }
}
fn liveClick() {
  if (panel == "n") {
    if (valid && num(sub(data("info"),5,4)) > 0) { swapped = !swapped; text(line4,"正在切換…"); }
    return;
  }
  if (panel == "x" || closing) { return; }
  if (panel == "c" && !ledger) { fail("已離開顯示","錄音狀態請看 Pixel"); return; }
  closing = 1;
  if (panel == "b" && seqno) { request(cancelmic,"end"); settle = now() + 1900; }
  else { seqno = 0; }
  text(line4,"正在結束，請稍候");
}
fn liveTick() {
  if (!connected()) { fail("連線中斷","請先看手機"); return; }
  if (panel == "x") {
    if (now() - started >= 5000) { fail("請在 Pixel 確認","查看錄音與筆記狀態"); }
    return;
  }
  if (closing) {
    if (now() < settle || now() < due) { return; }
    ticket = ledger; started = now();
    if (panel == "b") { seqno = request(closepad,str(ticket)); }
    else { seqno = request(endrec,str(ticket)); }
    panel = "x"; return;
  }
  if (now() >= valid) {
    if (panel == "b") { stopPad(); fail("聽寫已暫停","已存內容請到手機查看"); return; }
    if (valid) { glyph(-1); inset(0); landing("正在重連","請先看手機"); valid = 0; }
    if (seqno && now() - started > 2700) { seqno = 0; retry += 1; }
  }
  if (retry >= 3) { fail("連線中斷","請先看手機"); return; }
  if (seqno || now() < due) { return; }
  started = now(); due = now() + 1100;
  if (panel == "b") {
    ticket = 400000000 + (savedCount + 1) * 100000 + ledger;
    seqno = request(writepad,str(ticket));
    if (bilingual) { text(line4,"● 眼鏡收音　·　單擊結束"); }
    else { text(line4,"● 請說　·　單擊結束"); }
  } else {
    marker = marker % 200000000 + 1; ticket = marker * 4 + swapped * 2;
    if (panel == "c") { ticket += 1; }
    seqno = request(poller,str(ticket));
  }
  if (!seqno) { retry += 1; }
}

fn draw() {
  var info = data("info");
  var s = sub(info, 17, 1);
  if (s == "n" || s == "b" || s == "c" || s == "z") { liveFrame(s); return; }
  if (s == "k") { confirm = 9; fail("請解鎖 Pixel", "再雙擊表冠提問"); return; }
  if (s == "i") { confirm = 1; fail("隨行  ·  Gemini", "雙擊表冠開始，答完接著說"); return; }
  var ident = num(sub(info, 0, 5));
  if (s == "e" && ident == 0) { confirm = 3; fail("請再試一次", data("r0")); return; }
  if (s != "w" && s != "l" && s != "d" && s != "e") {
    fail("請更新隨行", "確認 Pixel 上的版本"); return;
  }
  if (serial != 0 && serial != ident) { confirm = 4; fail("已切換對話", "單擊讀取最新內容"); return; }
  serial = ident;
  if (serial < 1 || len(info) != 18) {
    confirm = 4; fail("頁碼無法辨識", "單擊重試"); return;
  }
  var old = current;
  var prev = reading;
  current = num(sub(info, 5, 4));
  total = num(sub(info, 9, 4));
  answer = num(sub(info, 13, 4));
  if (current < 1 || total < current || answer < 1 || answer > total + 1) {
    confirm = 4; fail("讀取頁碼有誤", "單擊重新連線"); return;
  }
  reading = 0;
  if (s == "w") { reading = 1; }
  if (s == "l") { reading = 2; }
  if (s == "e") { disarm(); }
  mode = 3; retry = 0;
  if (old != current || prev != reading || !autoAt) { autoAt = now() + 7600; }
  if (paused && target != requested) { target = clamp(target, 1, total); }
  else if (!paused && current < answer && reading == 1) { target = 0; }
  else { target = current; }
  front(0); saveBody(); showBody();
  footer(); lit();
  if (s == "d" && current >= answer) { confirm = 2; }
  if (s == "e") { confirm = 3; }
}
on open() {
  leaveLive(); marker = max(1, now() % 300000000);
  disarm(); keepText = 0; heard = 0; current = 0; answer = 0; total = 0;
  away = 0; relay = num(data("relay"));
  active = 1; mode = 1; seqno = 0; target = 0; serial = 0;
  alternate = 1; retry = 0; clearPieces(); clearBody(); confirm = 0; confirmSeq = 0; arm = 0; reading = 0; paused = 0; autoAt = 0;
  if (data("tag") == "1") { alternate = 0; }
  opened = now(); lit(); landing("隨行", "正在接回今天的對話");
  timer(0, 200, 1);
  fetch();
}
on dblclick() {
  if (!active) { return; }
  if (mode == 5) {
    if (panel != "n" && panel != "c") { return; }
    leaveLive();
  }
  if (mode == 2 && pieces && !settle && !heard) {
    quick = 1; endPause(); return;
  }
  listen(0);
}
on click() {
  if (!active) { return; }
  if (mode == 5) { liveClick(); return; }
  if (mode == 2 || arm) { quiet(1); return; }
  if (mode == 3 && chain && !reading && current == total && current >= answer) {
    disarm(); confirm = 0; footer(); image(statebar, 18); lit(); return;
  }
  disarm();
  if (mode == 0) {
    if (!connected()) { fail("尚未連線", "請先接上手機"); return; }
    mode = 1; serial = 0; target = 0; retry = 0; opened = now();
    landing("隨行", "正在接回今天的對話"); return;
  }
  if (mode != 3) { return; }
  lit();
  if (paused) {
    paused = 0; autoAt = now() + 7600;
    if (current < answer && total >= answer) { target = answer; }
    else if (current < answer) { target = 0; }
  } else if (current >= total && !reading && answer > 1) {
    paused = 1; target = 1;
  } else { paused = 1; }
  footer();
}
on longpress() { stopPad(); leaveLive(); abandon(); disarm(); active = 0; release(); exit(); }
on crown(d) {
  if (!active) { return; }
  if ((mode == 2 || arm) && (keepText || pieces)) { quiet(1); }
  if (mode != 3 || total < 1) { return; }
  disarm();
  lit(); paused = 1;
  target = clamp(max(1,target) + d, 1, total);
  footer();
}
on timer(id) {
  if (!active) { return; }
  if (standby && minute != clock()) { clockface(); }
  if (keep > 0 && now() >= keep && !reading && !arm && mode != 2) { release(); }
  else if (keep > 0 && now() >= renew && renew) {
    hold = keep; lit(); keep = hold;
  }
  if (mode == 5) { liveTick(); return; }
  if (arm) {
    if (now() >= due) { startMic(); }
    return;
  }
  if (mode == 4) {
    if (!connected()) { fail("連線中斷", "重新打開查看結果"); return; }
    if (now() - sentAt > 11500) {
      seqno = 0; accepted(); due = now(); landing("確認本次提問", "正在讀取回答");
    }
    return;
  }
  if (mode == 2) {
    if (!connected()) { quiet(0); return; }
    if (pieces) {
      if (settle) {
        if (now() >= settle && now() >= due) { sendNow(); }
        return;
      }
      if (!seqno) {
        if (gapUntil && now() >= gapUntil) { endPause(); return; }
        if (now() >= due) { anotherPart(); }
        return;
      }
      if (gapUntil && !heard) {
        if (now() >= gapUntil) { endPause(); return; }
        size(meter,clamp((gapUntil - now()) * 60 / pauseMs,2,60),2);
      }
      if (now() - started > 41000) { quiet(1); }
      return;
    }
    if (micNext && !heard && now() - started >= 25000) { quiet(1); return; }
    if (now() - started > 41000) { quiet(1); return; }
    beat = (beat + 1) % 4;
    if (!keepText) { gray(bar2, 100 + beat * 45); gray(bar4, 244 - beat * 43); }
    return;
  }
  if (permitSeq && (now() >= permitDue || !connected())) {
    disarm(); footer();
  }
  if (mode == 3 && chain && !paused && !reading && current >= answer && current == total && target == current && !seqno && !permitSeq && now() >= due && connected()) {
    confirm = 0; permitSeq = request(permit, str(serial)); permitDue = now() + 4200; due = now() + 1100;
    if (!permitSeq) { disarm(); footer(); }
    return;
  }
  if (confirm && !seqno && now() >= due && connected() && (mode == 0 || (mode == 3 && target == current && !reading))) {
    if (confirm == 2 && serial >= 98000 && serial < 99999) { confirm = serial; }
    confirmSeq = request(receipt, str(confirm));
    confirm = 0; due = now() + 1100;
  }
  if (mode == 0) { return; }
  if (!connected()) { fail("連線暫停", "請確認手機藍牙"); return; }
  if (reading && now() - opened > 317000) { fail("等待時間過長", "請確認 Pixel 上的 Gemini"); return; }
  if (seqno) {
    if (now() - started < 11200) { return; }
    seqno = 0; retry += 1;
    if (retry > 2) { fail("請確認連線", "雙擊重新提問"); return; }
  }
  if (!paused && mode == 3 && current < total && current >= answer && now() >= autoAt) {
    target = current + 1; autoAt = now() + 7600;
  }
  if (now() >= due && (reading || mode == 1 || target != current)) { fetch(); }
}
on data(seq) {
  if (!active) { return; }
  if (!seq) {
    // A push carries only a page reference. Always fetch text through the Agent.
    var ref = num(data("relay"));
    if (ref >= 98000 && ref < 100000 && ref != relay) {
      if (mode == 2 || mode == 4 || arm || chain || panel != "") { relay = ref; return; }
      if (!away && !reading && !seqno && !paused && connected() && (mode == 0 || mode == 3)) {
        relay = ref; confirm = 0; serial = ref; target = 0; retry = 0; opened = now(); mode = 1;
        if (now() >= due) { fetch(); }
      }
      return;
    }
    if (panel == "b" && seqno && !closing && !away && data("st") == "rec" && data("tx") != "") {
      heard = 1;
      if (bilingual) {
        showSource(data("tx")); lit();
        if (savedCount == 0 && saved1 == "請讓對方說話") {
          text(line2,""); text(line3,""); text(line4,"● 正在聽　·　單擊結束");
        } else if (saved2 != "") { text(line4,"● 收音中　·　下方為前句譯文"); }
        else if (saved1 != "" && savedCount > 0) {
          text(line2,saved1); text(line4,"● 收音中　·　下方為前句譯文");
        } else { text(line4,"● 正在聽　·　單擊結束"); }
      } else { text(line4,"● 正在聽　·　單擊結束"); }
    }
    // Allow the microphone to open. Repeated empty callbacks cannot prolong a turn.
    if (mode == 2 && seqno && pieces && !settle && !heard && gapUntil && !gapReady && data("st") == "rec" && data("tx") == "") {
      gapReady = 1; gapUntil = min(started + pauseMs + 1400,now() + pauseMs);
    }
    if (mode == 2 && data("st") == "rec" && data("tx") != "") {
      heard = 1;
      if (pieces) {
        gapUntil = 0;
        if (settle) { settle = now() + 2400; }
        show(track,0); show(meter,0); image(statebar,21);
      } else if (keepText) { image(statebar, 21); }
      else { landing("正在聽", "可以停頓，再接著說"); }
    }
    return;
  }
  if (stopSeq && seq == stopSeq) {
    stopSeq = 0;
    if (mode == 2 && settle && data("st") == "done" && data("tx") != "") { settle = now() + 1400; }
    return;
  }
  if (permitSeq && seq == permitSeq) {
    permitSeq = 0;
    if (active && connected() && chain && mode == 3 && !paused && !reading && target == current && current == total && data("allow") == str(serial) && now() < permitDue) {
      listen(1);
    } else { disarm(); footer(); }
    return;
  }
  if (seq != seqno) { return; }
  seqno = 0;
  var err = data("_err");
  if (data("tag") != str(ticket)) {
    if (mode == 5) {
      if (closing) { return; }
      if (panel == "b") {
        if ((err == "empty" || err == "busy" || err == "timeout") && !heard) { due = max(due,now() + 350); return; }
        if (bilingual && err == "empty") {
          heard = 0; showBody(); text(line4,"本句未辨識　·　繼續收音");
          due = max(due,now() + 350); return;
        }
        stopPad(); fail("最後一段未確認","請在 Pixel 查看"); return;
      }
      valid = now(); retry += 1; return;
    }
    if (err == "noagent" || err == "auth") { confirm = 6; fail("找不到隨行", "請確認第三方 Agent 設定"); return; }
    if (mode == 2 && pieces) {
      if (settle) { return; }
      if (err == "busy" && !restarting && !heard) {
        restarting = 1; due = now() + 1100; gapUntil = 0;
        show(track,0); show(meter,0); image(statebar,19); return;
      }
      if (err == "empty" && !heard) {
        // Some phones end a silent dictation early. Reopen within the original window once.
        if (!restarting && gapUntil > now() + 1400) {
          restarting = 1; gapReady = 1; due = max(due,now() + 200); image(statebar,19); return;
        }
        settle = max(now() + 200,gapUntil); gapUntil = 0;
        image(statebar,12); show(track,0); show(meter,0); return;
      }
      fail("沒收到完整句子", "這句未送出，請再雙擊"); return;
    }
    if (mode == 4) {
      accepted(); due = now() + 1250; landing("確認本次提問", "正在讀取回答"); return;
    }
    if (err == "empty" || err == "busy") {
      if (mode == 2 && keepText) { quiet(0); return; }
      fail("沒有聽清楚", "雙擊重新提問"); return;
    }
    if (err == "perm") { confirm = 8; fail("無法聽寫", "請在 Spare 確認麥克風權限"); return; }
    if (mode == 2 && micNext && !heard) { quiet(0); return; }
    if ((mode == 1 || mode == 3) && retry < 2) { retry += 1; due = now() + 1300; return; }
    confirm = 4;
    if (err == "net") { confirm = 5; }
    if (err == "bad") { confirm = 7; }
    if (mode == 2) { fail("聽寫沒有送達", "請確認手機連線再雙擊"); return; }
    if (mode == 1) { fail("讀取中斷", "可雙擊提問　·　" + err); return; }
    fail("沒有讀到回答", "單擊重試　·　" + err); return;
  }
  if (!connected()) { fail("連線暫停", "請確認手機藍牙"); return; }
  if (sub(data("info"),17,1) == "b" && mode != 4 && panel != "b") {
    fail("請雙擊開始筆記","未啟動聽寫"); return;
  }
  if (mode == 5 && sub(data("info"),17,1) != panel && sub(data("info"),17,1) != "z" && sub(data("info"),17,1) != "k") {
    fail("狀態已變更","請在手機確認"); return;
  }
  if (mode == 2 || mode == 4) {
    if (sub(data("info"),17,1) == "p") { tookPart(); return; }
    if (sub(data("info"),17,1) == "s") { quiet(0); return; }
    accepted();
  }
  draw();
}
on sys(name) {
  if (name == "folded" || name == "worn") { away = sys("folded") == 1 || sys("worn") == 0; }
  if (active && ((name == "folded" && sys("folded") == 1) || (name == "worn" && sys("worn") == 0))) {
    if (panel == "b") { stopPad(); fail("聽寫已暫停","請在手機確認"); release(); }
    if (mode == 2 || arm) { quiet(1); release(); }
    disarm(); release();
  }
}
on close() {
  stopPad(); leaveLive(); abandon(); clearBody(); disarm(); keepText = 0; heard = 0;
  active = 0; mode = 0; seqno = 0; arm = 0; timer(0,0,0); release();
  text(line0,""); text(line1,""); text(line2,""); text(line3,""); text(line4,"");
}
