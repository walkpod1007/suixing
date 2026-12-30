// Dedicated instant-start bilingual subtitle & offline translation app (JA/EN -> Traditional Chinese).
// Opens directly into hands-free listening without requiring a voice command or double-click.
var active = 0;
var running = 0;
var langMode = 0;
var voiceKey = 0;
var savedCount = 0;
var seqno = 0;
var ticket = 0;
var started = 0;
var due = 0;
var valid = 0;
var renew = 0;
var keep = 0;
var heard = 0;
var retry = 0;
var beat = 0;
var away = 0;
var source0 = "";
var source1 = "";
var lastTranslation = "";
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
  keep = now() + 305000;
}

fn release() {
  if (renew && has("screen")) { screen(0, 0); }
  renew = 0;
  keep = 0;
}

fn langLabel() {
  if (langMode == 1) { return "日文 → 繁中"; }
  if (langMode == 2) { return "英文 → 繁中"; }
  return "日／英自動 → 繁中";
}

fn pauseScreen(a, b) {
  running = 0;
  seqno = 0;
  heard = 0;
  gray(line0, 185); gray(line1, 255); gray(line2, 220); gray(line3, 185); gray(line4, 165);
  text(line0, langLabel());
  text(line1, a);
  text(line2, b);
  text(line3, "");
  text(line4, "單擊繼續翻譯　·　轉表冠切換語言");
  show(track, 1); show(meter, 0);
  lit();
}

fn stopSession() {
  if (running == 2 && heard) { text(line0,source0); text(line1,source1); }
  if ((running == 1 || running == 2) && connected()) {
    if (running == 2 && seqno) { request(cancelmic, "end"); }
    if (voiceKey > 0) { request(closepad, str(voiceKey)); }
  }
  seqno = 0;
  running = 0;
  heard = 0;
}

fn beginTranslate() {
  if (!connected()) {
    pauseScreen("尚未連線至手機隨行", "請確認手機已開啟眼鏡連線");
    return;
  }
  running = 1;
  source0 = ""; source1 = ""; lastTranslation = "";
  savedCount = 0;
  heard = 0;
  retry = 0;
  seqno = 0;
  voiceKey = 1 + (voiceKey + 7919 + rand(89000)) % 97997;
  ticket = langMode * 100000 + voiceKey;
  started = now();
  due = now() + 350;
  valid = now() + 300000;
  lit();
  gray(line0, 185); gray(line1, 255); gray(line2, 220); gray(line3, 185); gray(line4, 165);
  text(line0, langLabel());
  text(line1, "正在啟動即時雙語字幕…");
  text(line2, "請直接讓對方說話");
  text(line3, "手機離線翻譯，聽寫由 Spare 處理");
  text(line4, "● 準備收音　·　單擊暫停　·　表冠切語言");
  show(track, 1); show(meter, 1); size(meter, 16, 2);
  seqno = request(startpad, str(ticket));
  if (!seqno) {
    pauseScreen("連線中斷", "單擊表冠重新開始翻譯");
  }
}

on open() {
  active = 1;
  away = 0;
  langMode = 0;
  running = 0;
  seqno = 0;
  savedCount = 0;
  timer(0, 200, 1);
  beginTranslate();
}

on click() {
  if (!active) { return; }
  if (running == 1 || running == 2) {
    stopSession();
    show(meter, 0);
    if (savedCount == 0) {
      text(line1, "已暫停即時翻譯");
      text(line2, "單擊表冠即可繼續收音");
      text(line3, "");
    }
    text(line4, "已暫停收音　·　單擊繼續　·　表冠切語言");
    lit();
    return;
  }
  beginTranslate();
}

on dblclick() {
  if (!active) { return; }
  if (running == 0) { beginTranslate(); }
}

on crown(d) {
  if (!active || d == 0) { return; }
  if (d > 0) { langMode = (langMode + 1) % 3; }
  else { langMode = (langMode + 2) % 3; }
  stopSession();
  beginTranslate();
}

on longpress() {
  stopSession();
  active = 0;
  timer(0, 0, 0);
  release();
  exit();
}

on timer(id) {
  if (!active) { return; }
  if (keep > 0 && now() >= renew && renew && running != 0) { lit(); }
  if (keep > 0 && now() >= keep && running == 0) { release(); }
  if (running == 0) { return; }
  if (!connected()) {
    running = 0; seqno = 0;
    pauseScreen("藍牙或 Agent 連線中斷", "恢復後單擊繼續翻譯");
    return;
  }
  beat = (beat + 1) % 4;
  size(meter, 15 + beat * 15, 2);
  if (now() >= valid) {
    stopSession();
    show(meter, 0);
    text(line4, "靜音滿 5 分鐘已暫停　·　單擊繼續翻譯");
    return;
  }
  if (running == 1) {
    if (seqno && now() - started > 8000) {
      seqno = 0; retry += 1;
      if (retry >= 3) { pauseScreen("手機隨行未回應", "請確認手機已解鎖並啟動連線"); return; }
      started = now(); seqno = request(startpad, str(ticket));
      if (!seqno) { pauseScreen("啟動未完成", "單擊表冠重試"); }
    }
    return;
  }
  if (seqno || now() < due) { return; }
  started = now();
  due = now() + 1050;
  ticket = 400000000 + (savedCount + 1) * 100000 + voiceKey;
  seqno = request(writepad, str(ticket));
  if (!seqno) {
    retry += 1;
    if (retry >= 3) { pauseScreen("收音未啟動", "單擊表冠重新開始"); }
    return;
  }
  text(line4, "● " + langLabel() + "　·　單擊暫停");
}

on data(seq) {
  if (!active) { return; }
  if (!seq) {
    if (running == 2 && seqno && !away && data("st") == "rec" && data("tx") != "") {
      heard = 1; showSource(data("tx")); lit();
      if (lastTranslation != "") {
        text(line2,lastTranslation); text(line4,"● 收音中　·　下方為前句譯文");
      } else { text(line2,""); text(line3,""); text(line4, "● 正在聽取　·　單擊暫停"); }
    }
    return;
  }
  if (seq != seqno) { return; }
  seqno = 0;
  var err = data("_err");
  if (data("tag") != str(ticket)) {
    if (running == 2 && (err == "empty" || ((err == "busy" || err == "timeout") && !heard))) {
      if (heard) {
        heard = 0; text(line0,source0); text(line1,source1); text(line4,"本句未辨識　·　繼續收音");
      }
      due = max(due,now() + 350);
      return;
    }
    if (err == "perm") { pauseScreen("缺少麥克風權限", "請在 Spare 允許眼鏡收音"); return; }
    if (err == "noagent" || err == "auth") { pauseScreen("找不到隨行 Agent", "請確認 Spare 第三方 Agent 設定"); return; }
    retry += 1;
    if (retry < 3 && running == 2 && !heard) { due = max(due,now() + 450); return; }
    stopSession();
    pauseScreen("聽寫暫停", "單擊表冠繼續翻譯");
    return;
  }
  var info = data("info");
  var s = sub(info, 17, 1);
  if (s == "k") { pauseScreen("請先解鎖 Pixel 手機", "解鎖後單擊即可開始翻譯"); return; }
  if (s == "z") { pauseScreen(data("r0"), data("r1")); return; }
  var key = num(sub(info, 0, 5));
  var n = num(sub(info, 5, 4));
  if (len(info) != 18 || s != "b" || key != voiceKey || (running == 1 && n != 0) || (running == 2 && n != savedCount + 1)) {
    stopSession();
    pauseScreen("翻譯狀態已重設", "單擊表冠重新開始");
    return;
  }
  running = 2;
  savedCount = n;
  heard = 0;
  retry = 0;
  valid = now() + 300000;
  due = max(due,now() + 120);
  if (n == 0) {
    gray(line0, 185); gray(line1, 255); gray(line2, 220); gray(line3, 185);
  } else {
    gray(line0, 190); gray(line1, 190); gray(line2, 255); gray(line3, 255);
  }
  gray(line4, 165);
  source0 = data("r0"); source1 = data("r1"); lastTranslation = data("r2");
  if (n == 0) { lastTranslation = ""; }
  else if (lastTranslation == "") { lastTranslation = source1; }
  text(line0, data("r0"));
  text(line1, data("r1"));
  text(line2, data("r2"));
  text(line3, data("r3"));
  text(line4, "● " + langLabel() + "　·　單擊暫停");
  show(track, 1); show(meter, 1);
  lit();
}

on sys(name) {
  if (name == "folded" || name == "worn") { away = sys("folded") == 1 || sys("worn") == 0; }
  if (active && ((name == "folded" && sys("folded") == 1) || (name == "worn" && sys("worn") == 0))) {
    if (running == 1 || running == 2) {
      stopSession();
      show(meter, 0);
      text(line4, "摘下眼鏡已暫停　·　戴回後單擊繼續");
    }
    release();
  }
}

on close() {
  stopSession();
  source0 = ""; source1 = ""; lastTranslation = "";
  active = 0;
  timer(0, 0, 0);
  release();
  text(line0, ""); text(line1, ""); text(line2, ""); text(line3, ""); text(line4, "");
}
