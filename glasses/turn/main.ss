// Only a matching fresh reply can put an arrow on the screen.
var pending = 0;
var ticket = 0;
var started = 0;
var active = 0;
var largeTurn = 0;
var kind = 0;
var wording = "";
var meters = "";
var street = "";
var sample = 0;
var lit = 0;
var renewal = 0;

fn lightOn() {
  if (has("screen") && (lit == 0 || now() >= renewal)) {
    screen(1, 24);
    lit = 1;
    renewal = now() + 10000;
  }
}

fn lightOff() {
  if (lit == 1) { screen(0, 0); }
  lit = 0;
  renewal = 0;
}

fn glyph(k) {
  show(g_pause, k == 0);
  show(g_straight, k == 1);
  show(g_left, k == 2);
  show(g_right, k == 3);
  show(g_stayleft, k == 4 || k == 9);
  show(g_stayright, k == 5 || k == 10);
  show(g_uturn, k == 6);
  show(g_circle, k == 7);
  show(g_pin, k == 8);
}

fn clearTurn(head, hint) {
  timer(1, 0, 0);
  kind = 0;
  wording = "";
  meters = "";
  street = "";
  sample = 0;
  show(source, 0);
  glyph(0);
  text(label, "隨行導航");
  text(big, head);
  text(roadline, hint);
}

fn renderTurn() {
  if (kind == 0) { return; }
  glyph(kind);
  show(source, !sample);
  var top = wording;
  var main = meters;
  if (meters == "" || largeTurn == 1 || len(meters) > 12) {
    main = wording;
    top = meters;
    if (top == "") { top = "隨行導航"; }
  }
  if (sample == 1) { top = "示範  ·  " + top; }
  text(label, top);
  text(big, main);
  text(roadline, street);
}

fn fetchTurn() {
  if (!connected()) {
    pending = 0;
    clearTurn("等待連線", "請確認手機藍牙");
    return;
  }
  if (pending != 0) {
    if (now() - started < 2800) { return; }
    clearTurn("訊號中斷", "請看手機地圖");
  }
  started = now();
  ticket = ticket % 999999 + 1;
  pending = request(route, str(ticket));
  if (pending == 0) { clearTurn("等待連線", "請開啟隨行"); }
}

on open() {
  active = 1;
  lightOn();
  pending = 0;
  ticket = num(data("tag"));
  largeTurn = 0;
  clearTurn("連線中", "正在確認手機連線");
  fetchTurn();
  timer(0, 1150, 1);
}

on timer(id) {
  if (!active) { return; }
  if (id == 0) { fetchTurn(); }
  if (id == 1) { clearTurn("等待更新", "請看手機地圖"); }
}

on data(seq) {
  if (!active || seq == 0 || seq != pending) { return; }
  pending = 0;
  var elapsed = now() - started;
  if (!connected() || elapsed < 0 || elapsed > 2700) {
    clearTurn("等待連線", "請看手機地圖");
    return;
  }
  // Spare can retain an earlier error in the data table. Never replay a cached turn.
  if (data("tag") != str(ticket)) {
    if (data("_err") == "noagent") {
      clearTurn("尚未連接", "請在 Spare 接上隨行");
    } else {
      clearTurn("無法更新", "請確認隨行連線");
    }
    return;
  }
  var style = data("mode");
  var nextKind = num(data("dir"));
  var valid = min(20, num(data("ttl"))) * 1000 - elapsed;
  if (style == "route" && nextKind == 0 && valid >= 150) {
    var head = data("turn");
    var note = data("road");
    var eyebrow = data("dist");
    if (head == "" || head == "請看手機") {
      clearTurn("請看手機", "請確認步行指示");
    } else {
      if (len(head) > 18) { head = sub(head, 0, 18); }
      if (len(note) > 27) { note = sub(note, 0, 27) + "…"; }
      if (note == "") { note = "請確認步行指示"; }
      clearTurn(head, note);
      if (eyebrow != "") {
        if (len(eyebrow) > 33) { eyebrow = sub(eyebrow, 0, 33); }
        text(label, eyebrow);
      }
    }
    show(source, 1);
    lightOn();
    timer(1, min(3500, valid), 0);
    return;
  }
  if ((style != "route" && style != "demo") || nextKind < 1 || nextKind > 10 || valid < 150 || data("turn") == "") {
    if (kind != 0) { lightOff(); }
    clearTurn("等待導航", "請在隨行確認步行路線");
    return;
  }
  lightOn();
  kind = nextKind;
  sample = style == "demo";
  meters = data("dist");
  wording = data("turn");
  street = data("road");
  if (len(street) > 27) { street = sub(street, 0, 27) + "…"; }
  if (street == "") { street = "請以手機地圖為準"; }
  if (kind == 8 && meters == "") { street = "請確認所在位置"; }
  renderTurn();
  timer(1, min(3500, valid), 0);
}

on click() {
  if (active && kind != 0) {
    largeTurn = 1 - largeTurn;
    renderTurn();
  }
}

on close() {
  active = 0;
  lightOff();
  timer(0, 0, 0);
  pending = 0;
  clearTurn("已關閉", "");
}
