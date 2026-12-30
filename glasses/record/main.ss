// Dedicated instant-start continuous recorder HUD.
// Opening this app immediately starts (or attaches to) Pixel local encrypted recording + live Vosk transcript.
var active = 0;
var running = 0;
var ledger = 0;
var reqKey = 0;
var marker = 1;
var seqno = 0;
var ticket = 0;
var started = 0;
var due = 0;
var valid = 0;
var renew = 0;
var keep = 0;
var wantStop = 0;
var retry = 0;
var beat = 0;
var away = 0;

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

fn showStopped(a, b) {
  running = 0;
  ledger = 0;
  seqno = 0;
  wantStop = 0;
  gray(line0, 185); gray(line1, 255); gray(line2, 220); gray(line3, 185); gray(line4, 165);
  text(line0, "隨行錄音");
  text(line1, a);
  text(line2, b);
  text(line3, "");
  text(line4, "單擊開始新錄音　·　長按退出");
  show(track, 1); show(meter, 0);
  lit();
}

fn doStop() {
  if (!connected() || ledger <= 0 || ledger >= 99998) { return; }
  running = 3;
  wantStop = 0;
  ticket = ledger;
  started = now();
  due = now() + 1000;
  text(line4, "正在停止並加密存檔至手機筆記…");
  seqno = request(endrec, str(ticket));
  if (!seqno) {
    showStopped("未能送出停止指令", "請看手機通知確認錄音狀態");
  }
}

fn beginRecord() {
  if (!connected()) {
    showStopped("尚未連線至手機隨行", "請確認手機已開啟眼鏡連線");
    return;
  }
  running = 1;
  ledger = 0;
  wantStop = 0;
  retry = 0;
  seqno = 0;
  reqKey = 1 + (reqKey + 6151 + rand(89000)) % 97997;
  ticket = reqKey;
  started = now();
  due = now() + 900;
  valid = now() + 8000;
  lit();
  gray(line0, 185); gray(line1, 255); gray(line2, 220); gray(line3, 185); gray(line4, 165);
  text(line0, "●  啟動錄音中   00:00");
  text(line1, "正在啟動 Pixel 麥克風…");
  text(line2, "錄音與逐字稿加密保存在手機");
  text(line3, "");
  text(line4, "單擊停止存檔　·　長按退出(背景續錄)");
  show(track, 1); show(meter, 1); size(meter, 18, 2);
  seqno = request(startrec, str(ticket));
  if (!seqno) {
    showStopped("連線中斷", "單擊表冠重新啟動錄音");
  }
}

on open() {
  active = 1;
  away = 0;
  running = 0;
  ledger = 0;
  wantStop = 0;
  marker = max(1, now() % 190000000);
  timer(0, 200, 1);
  beginRecord();
}

on click() {
  if (!active) { return; }
  if (running == 2) {
    if (ledger > 0 && ledger < 99998 && !seqno) {
      doStop();
    } else {
      wantStop = 1;
      text(line4, "準備停止並加密存檔…");
    }
    return;
  }
  if (running == 1) {
    wantStop = 1;
    text(line4, "啟動完成後立即停止…");
    return;
  }
  if (running == 0) {
    beginRecord();
  }
}

on dblclick() {
  if (!active) { return; }
  if (running == 0) { beginRecord(); }
}

on longpress() {
  active = 0;
  seqno = 0;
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
    showStopped("藍牙連線中斷", "Pixel 若已在錄音會繼續保存");
    return;
  }
  beat = (beat + 1) % 4;
  size(meter, 15 + beat * 15, 2);
  if (running == 3) {
    if (now() - started >= 6000) {
      showStopped("已送出停止請求", "請到隨行「筆記」查看錄音與逐字稿");
    }
    return;
  }
  if (running == 2 && wantStop && ledger > 0 && ledger < 99998 && !seqno) {
    doStop();
    return;
  }
  if (seqno) {
    if (now() - started > 6000) {
      seqno = 0;
      retry += 1;
      if (retry >= 3) { showStopped("手機未回應", "請確認手機已解鎖"); return; }
    }
    return;
  }
  if (running == 1) {
    if (retry < 3 && now() >= due) { beginRecord(); }
    return;
  }
  if (now() < due) { return; }
  started = now();
  due = now() + 1050;
  marker = marker % 190000000 + 1;
  ticket = marker * 4 + 1;
  seqno = request(poller, str(ticket));
  if (!seqno) { retry += 1; }
}

on data(seq) {
  if (!active || !seq || seq != seqno) { return; }
  seqno = 0;
  if (data("tag") != str(ticket)) {
    retry += 1;
    if (retry >= 3) { showStopped("連線異常", "單擊重新連接錄音狀態"); }
    return;
  }
  var info = data("info");
  var s = sub(info, 17, 1);
  if (s == "k") { showStopped("請先解鎖 Pixel 手機", "解鎖後單擊即可開始錄音"); return; }
  if (s == "z") { showStopped(data("r0"), data("r1")); return; }
  if (len(info) != 18 || s != "c") {
    showStopped("錄音已結束", "單擊表冠可開始新錄音");
    return;
  }
  ledger = num(sub(info, 0, 5));
  running = 2;
  retry = 0;
  valid = now() + 4500;
  due = now() + 1050;
  gray(line0, 185); gray(line1, 255); gray(line2, 255); gray(line3, 255); gray(line4, 165);
  text(line0, data("r0"));
  text(line1, data("r1"));
  text(line2, data("r2"));
  text(line3, data("r3"));
  text(line4, "單擊停止存檔　·　長按退出(背景續錄)");
  show(track, 1); show(meter, 1);
  lit();
  if (wantStop && ledger > 0 && ledger < 99998) {
    doStop();
  }
}

on sys(name) {
  if (name == "folded" || name == "worn") { away = sys("folded") == 1 || sys("worn") == 0; }
  if (away) { release(); }
}

on close() {
  active = 0;
  seqno = 0;
  timer(0, 0, 0);
  release();
  text(line0, ""); text(line1, ""); text(line2, ""); text(line3, ""); text(line4, "");
}
