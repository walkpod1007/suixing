// Optional client for finalized native Spare captions. Never requests
// microphone or networking permissions. Source and target are not saved.
var active = 0;
var state = 0;
var ticket = 0;
var job = 0;
var after = 0;
var until = 0;
var keep = 0;
var next = "";
var second = "";
var tail = "";
var latest = "";
var translated = "";
var more = "";
var fixed = 0;
var sent = "";
var previous = "";
var began = 0;
var last = 0;
var missed = 0;
var cancelling = 0;
var proof = "";
var check = 0;
var ping = 0;
var title = "";
var waiting = 0;

// Single-letter sequence number plus at most nine UTF-8 payload bytes.
// Lowercase means more pieces, uppercase completes the current sentence.
// Kana tokens use one byte. ASCII in Japanese mode is escaped with ~.
// Alphabet and symbols are shared with CaptionWire.java on Pixel.
var symbols = 0;
var narrow = 0;
var japanese = 0;
var position = 0;
var piece = 0;
var outgoing = "";
var completes = 0;

fn ascii(h) {
  if (h == " " || h == "!" || h == "\"" || h == "#" || h == "$") { return 1; }
  if (h == "%" || h == "&" || h == "'" || h == "(" || h == ")") { return 1; }
  if (h == "*" || h == "+" || h == "," || h == "-" || h == ".") { return 1; }
  if (h == "/" || h == "0" || h == "1" || h == "2" || h == "3") { return 1; }
  if (h == "4" || h == "5" || h == "6" || h == "7" || h == "8") { return 1; }
  if (h == "9" || h == ":" || h == ";" || h == "<" || h == "=") { return 1; }
  if (h == ">" || h == "?" || h == "@" || h == "A" || h == "B") { return 1; }
  if (h == "C" || h == "D" || h == "E" || h == "F" || h == "G") { return 1; }
  if (h == "H" || h == "I" || h == "J" || h == "K" || h == "L") { return 1; }
  if (h == "M" || h == "N" || h == "O" || h == "P" || h == "Q") { return 1; }
  if (h == "R" || h == "S" || h == "T" || h == "U" || h == "V") { return 1; }
  if (h == "W" || h == "X" || h == "Y" || h == "Z" || h == "[") { return 1; }
  if (h == "\\" || h == "]" || h == "^" || h == "_" || h == "`") { return 1; }
  if (h == "a" || h == "b" || h == "c" || h == "d" || h == "e") { return 1; }
  if (h == "f" || h == "g" || h == "h" || h == "i" || h == "j") { return 1; }
  if (h == "k" || h == "l" || h == "m" || h == "n" || h == "o") { return 1; }
  if (h == "p" || h == "q" || h == "r" || h == "s" || h == "t") { return 1; }
  if (h == "u" || h == "v" || h == "w" || h == "x" || h == "y") { return 1; }
  if (h == "z" || h == "{" || h == "|" || h == "}" || h == "~") { return 1; }
  return 0;
}
fn letter(s,i) {
  var h = sub(s,i,1);
  if (symbols) { return h; }
  // Runtimes that round a partial UTF-8 slice down to a whole character.
  if (h == "" || h == "�") {
    h = sub(s,i,2); if (h != "" && h != "�") { return h; }
    h = sub(s,i,3); if (h != "" && h != "�") { return h; }
    return sub(s,i,4);
  }
  if (len(h) > 1) { return h; }
  // Byte-indexed sub() may instead return a single lead byte. Recognise
  // all three-byte lead values E0..EF, then supplementary planes F0..F4.
  if (h == sub("अ",0,1) || h == sub("ጄ",0,1) || h == sub("⌄",0,1) || h == sub("㌄",0,1) || h == sub("䌄",0,1)) { return sub(s,i,3); }
  if (h == sub("匄",0,1) || h == sub("挄",0,1) || h == sub("猄",0,1) || h == sub("茄",0,1) || h == sub("錄",0,1)) { return sub(s,i,3); }
  if (h == sub("ꌄ",0,1) || h == sub("댄",0,1) || h == sub("쌄",0,1) || h == sub("툀",0,1) || h == sub("",0,1)) { return sub(s,i,3); }
  if (h == sub("",0,1)) { return sub(s,i,3); }
  if (h == sub("𠮷",0,1) || h == sub("񄈈",0,1) || h == sub("򄈈",0,1) || h == sub("󄈈",0,1) || h == sub("􀙖",0,1)) { return sub(s,i,4); }
  if (ascii(h)) { return h; }
  return sub(s,i,2);
}
fn jp(c) {
  if (c == "ぁ") { return "a"; }
  if (c == "あ") { return "b"; }
  if (c == "ぃ") { return "c"; }
  if (c == "い") { return "d"; }
  if (c == "ぅ") { return "e"; }
  if (c == "う") { return "f"; }
  if (c == "ぇ") { return "g"; }
  if (c == "え") { return "h"; }
  if (c == "ぉ") { return "i"; }
  if (c == "お") { return "j"; }
  if (c == "か") { return "k"; }
  if (c == "が") { return "l"; }
  if (c == "き") { return "m"; }
  if (c == "ぎ") { return "n"; }
  if (c == "く") { return "o"; }
  if (c == "ぐ") { return "p"; }
  if (c == "け") { return "q"; }
  if (c == "げ") { return "r"; }
  if (c == "こ") { return "s"; }
  if (c == "ご") { return "t"; }
  if (c == "さ") { return "u"; }
  if (c == "ざ") { return "v"; }
  if (c == "し") { return "w"; }
  if (c == "じ") { return "x"; }
  if (c == "す") { return "y"; }
  if (c == "ず") { return "z"; }
  if (c == "せ") { return "A"; }
  if (c == "ぜ") { return "B"; }
  if (c == "そ") { return "C"; }
  if (c == "ぞ") { return "D"; }
  if (c == "た") { return "E"; }
  if (c == "だ") { return "F"; }
  if (c == "ち") { return "G"; }
  if (c == "ぢ") { return "H"; }
  if (c == "っ") { return "I"; }
  if (c == "つ") { return "J"; }
  if (c == "づ") { return "K"; }
  if (c == "て") { return "L"; }
  if (c == "で") { return "M"; }
  if (c == "と") { return "N"; }
  if (c == "ど") { return "O"; }
  if (c == "な") { return "P"; }
  if (c == "に") { return "Q"; }
  if (c == "ぬ") { return "R"; }
  if (c == "ね") { return "S"; }
  if (c == "の") { return "T"; }
  if (c == "は") { return "U"; }
  if (c == "ば") { return "V"; }
  if (c == "ぱ") { return "W"; }
  if (c == "ひ") { return "X"; }
  if (c == "び") { return "Y"; }
  if (c == "ぴ") { return "Z"; }
  if (c == "ふ") { return "0"; }
  if (c == "ぶ") { return "1"; }
  if (c == "ぷ") { return "2"; }
  if (c == "へ") { return "3"; }
  if (c == "べ") { return "4"; }
  if (c == "ぺ") { return "5"; }
  if (c == "ほ") { return "6"; }
  if (c == "ぼ") { return "7"; }
  if (c == "ぽ") { return "8"; }
  if (c == "ま") { return "9"; }
  if (c == "み") { return "!"; }
  if (c == "む") { return "#"; }
  if (c == "め") { return "$"; }
  if (c == "も") { return "%"; }
  if (c == "ゃ") { return "&"; }
  if (c == "や") { return "("; }
  if (c == "ゅ") { return ")"; }
  if (c == "ゆ") { return "*"; }
  if (c == "ょ") { return "+"; }
  if (c == "よ") { return ","; }
  if (c == "ら") { return "-"; }
  if (c == "り") { return "."; }
  if (c == "る") { return "/"; }
  if (c == "れ") { return ":"; }
  if (c == "ろ") { return sub(";x",0,1); }
  if (c == "ゎ") { return "<"; }
  if (c == "わ") { return "="; }
  if (c == "ゐ") { return ">"; }
  if (c == "ゑ") { return "?"; }
  if (c == "を") { return "@"; }
  if (c == "ん") { return "["; }
  if (c == "ー") { return "]"; }
  if (c == "。") { return "^"; }
  if (c == "、") { return "_"; }
  if (c == "？") { return "`"; }
  if (c == "！") { return "{"; }
  if (ascii(c)) { return "~" + c; }
  return c;
}
// Regenerate this vocabulary using node glasses/generate-wire.mjs --write.
// begin English tokens
var step = 0;
fn word(s,i,n,space,plain) {
  step = n;
  if (sub(s,i+n,1) == " ") { step += 1; return space; }
  return plain;
}
fn enGroup0(s,i,c) {
  if (c == "a") {
    if (sub(s,i,7) == "another") { return word(s,i,7,"@!","$r"); }
    if (sub(s,i,7) == "airport") { return word(s,i,7,"#k","$1"); }
    if (sub(s,i,7) == "address") { return word(s,i,7,"#,","|A"); }
    if (sub(s,i,6) == "around") { return word(s,i,6,"@W","$d"); }
    if (sub(s,i,6) == "arrive") { return word(s,i,6,"#s","$9"); }
    if (sub(s,i,6) == "accept") { return word(s,i,6,"#X","|e"); }
    if (sub(s,i,5) == "about") { return word(s,i,5,"@d","^U"); }
    if (sub(s,i,5) == "after") { return word(s,i,5,"@S","^{"); }
    if (sub(s,i,5) == "again") { return word(s,i,5,"@9","$q"); }
    if (sub(s,i,3) == "and") { return word(s,i,3,"E","^e"); }
    if (sub(s,i,3) == "are") { return word(s,i,3,"S","^s"); }
    if (sub(s,i,3) == "all") { return word(s,i,3,"@g","^X"); }
    if (sub(s,i,3) == "any") { return word(s,i,3,"@h","^Y"); }
    if (sub(s,i,3) == "ask") { return word(s,i,3,"@N","^["); }
    if (sub(s,i,2) == "at") { return word(s,i,2,"U","at"); }
    if (sub(s,i,2) == "an") { return word(s,i,2,"@i","an"); }
    if (sub(s,i,1) == "a") { return word(s,i,1,"C","a"); }
    return "";
  }
  if (c == "b") {
    if (sub(s,i,8) == "bathroom") { return word(s,i,8,"#+","|z"); }
    if (sub(s,i,7) == "because") { return word(s,i,7,"@*","$y"); }
    if (sub(s,i,7) == "baggage") { return word(s,i,7,"#)","|x"); }
    if (sub(s,i,6) == "before") { return word(s,i,6,"@T","$a"); }
    if (sub(s,i,4) == "back") { return word(s,i,4,"@Y","$f"); }
    if (sub(s,i,4) == "book") { return word(s,i,4,"#8","|p"); }
    if (sub(s,i,3) == "but") { return word(s,i,3,"@B","^+"); }
    if (sub(s,i,3) == "buy") { return word(s,i,3,"@:","$E"); }
    if (sub(s,i,3) == "bus") { return word(s,i,3,"#g","$X"); }
    if (sub(s,i,2) == "be") { return word(s,i,2,"T","be"); }
    if (sub(s,i,2) == "by") { return word(s,i,2,"@v","by"); }
    return "";
  }
  if (c == "c") {
    if (sub(s,i,6) == "change") { return word(s,i,6,"#t","$!"); }
    if (sub(s,i,6) == "credit") { return word(s,i,6,"#V","|c"); }
    if (sub(s,i,6) == "coffee") { return word(s,i,6,"#2","|j"); }
    if (sub(s,i,6) == "closed") { return word(s,i,6,"#%","|u"); }
    if (sub(s,i,6) == "charge") { return word(s,i,6,"#^","|N"); }
    if (sub(s,i,5) == "could") { return word(s,i,5,"@b","^S"); }
    if (sub(s,i,5) == "check") { return word(s,i,5,"##","|s"); }
    if (sub(s,i,5) == "close") { return word(s,i,5,"#&","|v"); }
    if (sub(s,i,4) == "call") { return word(s,i,4,"@7","$o"); }
    if (sub(s,i,4) == "come") { return word(s,i,4,"@.","$C"); }
    if (sub(s,i,4) == "cost") { return word(s,i,4,"#S","${"); }
    if (sub(s,i,4) == "card") { return word(s,i,4,"#U","|b"); }
    if (sub(s,i,4) == "cash") { return word(s,i,4,"#W","|d"); }
    if (sub(s,i,3) == "can") { return word(s,i,3,"N","^n"); }
    if (sub(s,i,3) == "car") { return word(s,i,3,"#z","$)"); }
    return "";
  }
  if (c == "d") {
    if (sub(s,i,6) == "direct") { return word(s,i,6,"#C","$,"); }
    if (sub(s,i,6) == "dinner") { return word(s,i,6,"#5","|m"); }
    if (sub(s,i,5) == "don't") { return word(s,i,5,"@+","$z"); }
    if (sub(s,i,4) == "does") { return word(s,i,4,":","^G"); }
    if (sub(s,i,4) == "down") { return word(s,i,4,"@x","^&"); }
    if (sub(s,i,3) == "day") { return word(s,i,3,"@0","$h"); }
    if (sub(s,i,2) == "do") { return word(s,i,2,"R","do"); }
    return "";
  }
  return "";
}
fn enGroup1(s,i,c) {
  if (c == "e") {
    if (sub(s,i,8) == "entrance") { return word(s,i,8,"#p","$6"); }
    if (sub(s,i,7) == "evening") { return word(s,i,7,"@)","$x"); }
    if (sub(s,i,4) == "exit") { return word(s,i,4,"#q","$7"); }
    if (sub(s,i,3) == "eat") { return word(s,i,3,"#6","|n"); }
    return "";
  }
  if (c == "f") {
    if (sub(s,i,6) == "flight") { return word(s,i,6,"#E","$."); }
    if (sub(s,i,5) == "first") { return word(s,i,5,"@R","^`"); }
    if (sub(s,i,4) == "from") { return word(s,i,4,"X","^x"); }
    if (sub(s,i,4) == "find") { return word(s,i,4,"@E","^."); }
    if (sub(s,i,4) == "food") { return word(s,i,4,"#0","|h"); }
    if (sub(s,i,3) == "for") { return word(s,i,3,"I","^i"); }
    if (sub(s,i,3) == "far") { return word(s,i,3,"#u","$#"); }
    return "";
  }
  if (c == "g") {
    if (sub(s,i,4) == "good") { return word(s,i,4,"@K","^>"); }
    if (sub(s,i,4) == "give") { return word(s,i,4,"@,","$A"); }
    if (sub(s,i,3) == "get") { return word(s,i,3,"@s","^9"); }
    if (sub(s,i,2) == "go") { return word(s,i,2,"@r","go"); }
    return "";
  }
  if (c == "h") {
    if (sub(s,i,5) == "hotel") { return word(s,i,5,"#i","$Z"); }
    if (sub(s,i,5) == "hours") { return word(s,i,5,"#x","$&"); }
    if (sub(s,i,4) == "have") { return word(s,i,4,"Q","^q"); }
    if (sub(s,i,4) == "here") { return word(s,i,4,"@p","^6"); }
    if (sub(s,i,4) == "help") { return word(s,i,4,"@2","$j"); }
    if (sub(s,i,4) == "hour") { return word(s,i,4,"#y","$("); }
    if (sub(s,i,3) == "how") { return word(s,i,3,"+","^F"); }
    if (sub(s,i,3) == "has") { return word(s,i,3,"@M","^@"); }
    return "";
  }
  if (c == "i") {
    if (sub(s,i,2) == "in") { return word(s,i,2,"F","in"); }
    if (sub(s,i,2) == "is") { return word(s,i,2,"H","is"); }
    if (sub(s,i,2) == "it") { return word(s,i,2,"K","it"); }
    return "";
  }
  return "";
}
fn enGroup2(s,i,c) {
  if (c == "j") {
    if (sub(s,i,4) == "just") { return word(s,i,4,"@f","^W"); }
    return "";
  }
  if (c == "k") {
    if (sub(s,i,4) == "know") { return word(s,i,4,"@L","^?"); }
    return "";
  }
  if (c == "l") {
    if (sub(s,i,7) == "luggage") { return word(s,i,7,"#(","|w"); }
    if (sub(s,i,6) == "little") { return word(s,i,6,"@%","$u"); }
    if (sub(s,i,5) == "later") { return word(s,i,5,"@l","^2"); }
    if (sub(s,i,5) == "leave") { return word(s,i,5,"#r","$8"); }
    if (sub(s,i,5) == "lunch") { return word(s,i,5,"#4","|l"); }
    if (sub(s,i,4) == "like") { return word(s,i,4,">","^K"); }
    if (sub(s,i,4) == "left") { return word(s,i,4,"@o","^5"); }
    if (sub(s,i,4) == "last") { return word(s,i,4,"@z","^)"); }
    if (sub(s,i,4) == "long") { return word(s,i,4,"@/","$D"); }
    if (sub(s,i,4) == "line") { return word(s,i,4,"#D","$-"); }
    if (sub(s,i,4) == "late") { return word(s,i,4,"#G","$:"); }
    return "";
  }
  if (c == "m") {
    if (sub(s,i,7) == "morning") { return word(s,i,7,"@(","$w"); }
    if (sub(s,i,7) == "minutes") { return word(s,i,7,"#w","$%"); }
    if (sub(s,i,6) == "minute") { return word(s,i,6,"#v","$$"); }
    if (sub(s,i,4) == "more") { return word(s,i,4,"@m","^3"); }
    if (sub(s,i,4) == "much") { return word(s,i,4,"@U","$b"); }
    if (sub(s,i,4) == "many") { return word(s,i,4,"@4","$l"); }
    if (sub(s,i,4) == "make") { return word(s,i,4,"@-","$B"); }
    if (sub(s,i,4) == "menu") { return word(s,i,4,"#7","|o"); }
    if (sub(s,i,3) == "may") { return word(s,i,3,"@3","$k"); }
    if (sub(s,i,3) == "map") { return word(s,i,3,"#>","|I"); }
    if (sub(s,i,2) == "me") { return word(s,i,2,"Y","me"); }
    if (sub(s,i,2) == "my") { return word(s,i,2,"Z","my"); }
    return "";
  }
  return "";
}
fn enGroup3(s,i,c) {
  if (c == "n") {
    if (sub(s,i,7) == "nearest") { return word(s,i,7,"#m","$3"); }
    if (sub(s,i,6) == "number") { return word(s,i,6,"#!","|r"); }
    if (sub(s,i,4) == "next") { return word(s,i,4,"<","^I"); }
    if (sub(s,i,4) == "need") { return word(s,i,4,"@D","^-"); }
    if (sub(s,i,4) == "near") { return word(s,i,4,"@G","^:"); }
    if (sub(s,i,3) == "not") { return word(s,i,3,"W","^w"); }
    if (sub(s,i,3) == "now") { return word(s,i,3,"@q","^7"); }
    if (sub(s,i,3) == "new") { return word(s,i,3,"@F","^/"); }
    return "";
  }
  if (c == "o") {
    if (sub(s,i,5) == "order") { return word(s,i,5,"#1","|i"); }
    if (sub(s,i,4) == "only") { return word(s,i,4,"@w","^%"); }
    if (sub(s,i,4) == "over") { return word(s,i,4,"@Z","$g"); }
    if (sub(s,i,4) == "open") { return word(s,i,4,"#$","|t"); }
    if (sub(s,i,3) == "our") { return word(s,i,3,"@j","^0"); }
    if (sub(s,i,3) == "out") { return word(s,i,3,"@I","^<"); }
    if (sub(s,i,3) == "one") { return word(s,i,3,"@O","^]"); }
    if (sub(s,i,2) == "of") { return word(s,i,2,"D","of"); }
    if (sub(s,i,2) == "on") { return word(s,i,2,"M","on"); }
    if (sub(s,i,2) == "or") { return word(s,i,2,"@k","or"); }
    return "";
  }
  if (c == "p") {
    if (sub(s,i,8) == "platform") { return word(s,i,8,"#o","$5"); }
    if (sub(s,i,6) == "please") { return word(s,i,6,";","^H"); }
    if (sub(s,i,6) == "person") { return word(s,i,6,"#@","|K"); }
    if (sub(s,i,5) == "price") { return word(s,i,5,"#R","$`"); }
    if (sub(s,i,5) == "phone") { return word(s,i,5,"#{","|Q"); }
    if (sub(s,i,3) == "pay") { return word(s,i,3,"#T","|a"); }
    if (sub(s,i,3) == "per") { return word(s,i,3,"#?","|J"); }
    return "";
  }
  return "";
}
fn enGroup4(s,i,c) {
  if (c == "r") {
    if (sub(s,i,11) == "reservation") { return word(s,i,11,"#9","|q"); }
    if (sub(s,i,10) == "restaurant") { return word(s,i,10,"#3","|k"); }
    if (sub(s,i,8) == "restroom") { return word(s,i,8,"#*","|y"); }
    if (sub(s,i,6) == "really") { return word(s,i,6,"@$","$t"); }
    if (sub(s,i,6) == "repeat") { return word(s,i,6,"#O","$]"); }
    if (sub(s,i,5) == "right") { return word(s,i,5,"@n","^4"); }
    if (sub(s,i,4) == "room") { return word(s,i,4,"#j","$0"); }
    return "";
  }
  if (c == "s") {
    if (sub(s,i,7) == "station") { return word(s,i,7,"#e","$V"); }
    if (sub(s,i,6) == "should") { return word(s,i,6,"@a","^R"); }
    if (sub(s,i,6) == "subway") { return word(s,i,6,"#l","$2"); }
    if (sub(s,i,6) == "slower") { return word(s,i,6,"#I","$<"); }
    if (sub(s,i,6) == "slowly") { return word(s,i,6,"#J","$="); }
    if (sub(s,i,6) == "street") { return word(s,i,6,"#-","|B"); }
    if (sub(s,i,5) == "speak") { return word(s,i,5,"#H","$;"); }
    if (sub(s,i,5) == "sorry") { return word(s,i,5,"#P","$^"); }
    if (sub(s,i,5) == "store") { return word(s,i,5,"#;","|F"); }
    if (sub(s,i,4) == "same") { return word(s,i,4,"@u","^#"); }
    if (sub(s,i,4) == "some") { return word(s,i,4,"@J","^="); }
    if (sub(s,i,4) == "stop") { return word(s,i,4,"#n","$4"); }
    if (sub(s,i,4) == "seat") { return word(s,i,4,"#F","$/"); }
    if (sub(s,i,4) == "shop") { return word(s,i,4,"#:","|E"); }
    if (sub(s,i,4) == "soon") { return word(s,i,4,"#[","|L"); }
    if (sub(s,i,3) == "see") { return word(s,i,3,"@#","$s"); }
    if (sub(s,i,3) == "say") { return word(s,i,3,"#N","$["); }
    return "";
  }
  return "";
}
fn enGroup5(s,i,c) {
  if (c == "t") {
    if (sub(s,i,8) == "tomorrow") { return word(s,i,8,"#B","$+"); }
    if (sub(s,i,7) == "tonight") { return word(s,i,7,"#A","$*"); }
    if (sub(s,i,7) == "tickets") { return word(s,i,7,"#<","|G"); }
    if (sub(s,i,6) == "ticket") { return word(s,i,6,"#h","$Y"); }
    if (sub(s,i,6) == "toilet") { return word(s,i,6,"#=","|H"); }
    if (sub(s,i,5) == "there") { return word(s,i,5,"&","^B"); }
    if (sub(s,i,5) == "three") { return word(s,i,5,"@Q","^_"); }
    if (sub(s,i,5) == "today") { return word(s,i,5,"@1","$i"); }
    if (sub(s,i,5) == "train") { return word(s,i,5,"#f","$W"); }
    if (sub(s,i,5) == "table") { return word(s,i,5,"#Z","|g"); }
    if (sub(s,i,5) == "total") { return word(s,i,5,"#_","|O"); }
    if (sub(s,i,4) == "that") { return word(s,i,4,"L","^l"); }
    if (sub(s,i,4) == "this") { return word(s,i,4,"O","^o"); }
    if (sub(s,i,4) == "time") { return word(s,i,4,"@e","^V"); }
    if (sub(s,i,4) == "take") { return word(s,i,4,"@t","^!"); }
    if (sub(s,i,4) == "then") { return word(s,i,4,"@V","$c"); }
    if (sub(s,i,4) == "them") { return word(s,i,4,"@X","$e"); }
    if (sub(s,i,4) == "tell") { return word(s,i,4,"@6","$n"); }
    if (sub(s,i,4) == "turn") { return word(s,i,4,"#.","|C"); }
    if (sub(s,i,4) == "taxi") { return word(s,i,4,"#]","|M"); }
    if (sub(s,i,3) == "the") { return word(s,i,3,"A","^a"); }
    if (sub(s,i,3) == "too") { return word(s,i,3,"@C","^,"); }
    if (sub(s,i,3) == "two") { return word(s,i,3,"@P","^^"); }
    if (sub(s,i,2) == "to") { return word(s,i,2,"B","to"); }
    return "";
  }
  if (c == "u") {
    if (sub(s,i,10) == "understand") { return word(s,i,10,"#K","$>"); }
    if (sub(s,i,2) == "up") { return word(s,i,2,"@y","up"); }
    if (sub(s,i,2) == "us") { return word(s,i,2,"@A","us"); }
    return "";
  }
  if (c == "v") {
    if (sub(s,i,4) == "very") { return word(s,i,4,"@H","^;"); }
    return "";
  }
  if (c == "w") {
    if (sub(s,i,5) == "where") { return word(s,i,5,"*","^E"); }
    if (sub(s,i,5) == "which") { return word(s,i,5,"@8","$p"); }
    if (sub(s,i,5) == "water") { return word(s,i,5,"#Y","|f"); }
    if (sub(s,i,4) == "with") { return word(s,i,4,"V","^v"); }
    if (sub(s,i,4) == "what") { return word(s,i,4,"(","^C"); }
    if (sub(s,i,4) == "when") { return word(s,i,4,")","^D"); }
    if (sub(s,i,4) == "want") { return word(s,i,4,"=","^J"); }
    if (sub(s,i,4) == "will") { return word(s,i,4,"@c","^T"); }
    if (sub(s,i,4) == "well") { return word(s,i,4,"@&","$v"); }
    if (sub(s,i,4) == "wait") { return word(s,i,4,"#Q","$_"); }
    if (sub(s,i,4) == "walk") { return word(s,i,4,"#/","|D"); }
    if (sub(s,i,3) == "why") { return word(s,i,3,"@5","$m"); }
    if (sub(s,i,3) == "way") { return word(s,i,3,"#`","|P"); }
    if (sub(s,i,2) == "we") { return word(s,i,2,"P","we"); }
    return "";
  }
  return "";
}
fn enGroup6(s,i,c) {
  if (c == "y") {
    if (sub(s,i,4) == "your") { return word(s,i,4,"%","^A"); }
    if (sub(s,i,3) == "you") { return word(s,i,3,"G","^g"); }
    return "";
  }
  return "";
}
fn enGroup7(s,i,c) {
  if (c == "A") {
    if (sub(s,i,3) == "Are") { return word(s,i,3,"@[","$L"); }
    return "";
  }
  if (c == "C") {
    if (sub(s,i,5) == "Could") { return word(s,i,5,"}","^Q"); }
    if (sub(s,i,3) == "Can") { return word(s,i,3,"[","^L"); }
    return "";
  }
  if (c == "D") {
    if (sub(s,i,2) == "Do") { return word(s,i,2,"@@","$K"); }
    return "";
  }
  if (c == "E") {
    if (sub(s,i,7) == "English") { return word(s,i,7,"#L","$?"); }
    return "";
  }
  return "";
}
fn enGroup8(s,i,c) {
  if (c == "H") {
    if (sub(s,i,5) == "Hello") { return word(s,i,5,"@_","$O"); }
    if (sub(s,i,3) == "How") { return word(s,i,3,"{","^P"); }
    if (sub(s,i,2) == "Hi") { return word(s,i,2,"@^","$N"); }
    return "";
  }
  if (c == "I") {
    if (sub(s,i,4) == "It's") { return word(s,i,4,"@>","$I"); }
    if (sub(s,i,3) == "I'm") { return word(s,i,3,"@<","$G"); }
    if (sub(s,i,2) == "Is") { return word(s,i,2,"@]","$M"); }
    if (sub(s,i,1) == "I") { return word(s,i,1,"J","^j"); }
    return "";
  }
  if (c == "J") {
    if (sub(s,i,8) == "Japanese") { return word(s,i,8,"#M","$@"); }
    return "";
  }
  if (c == "L") {
    if (sub(s,i,3) == "Let") { return word(s,i,3,"@=","$H"); }
    return "";
  }
  if (c == "N") {
    if (sub(s,i,2) == "No") { return word(s,i,2,"#b","$S"); }
    return "";
  }
  if (c == "P") {
    if (sub(s,i,6) == "Please") { return word(s,i,6,"@?","$J"); }
    return "";
  }
  return "";
}
fn enGroup9(s,i,c) {
  if (c == "T") {
    if (sub(s,i,6) == "Thanks") { return word(s,i,6,"@{","$Q"); }
    if (sub(s,i,5) == "Thank") { return word(s,i,5,"@`","$P"); }
    return "";
  }
  if (c == "W") {
    if (sub(s,i,5) == "Where") { return word(s,i,5,"]","^M"); }
    if (sub(s,i,4) == "When") { return word(s,i,4,"_","^N"); }
    if (sub(s,i,4) == "What") { return word(s,i,4,"`","^O"); }
    if (sub(s,i,2) == "We") { return word(s,i,2,"#c","$T"); }
    return "";
  }
  if (c == "Y") {
    if (sub(s,i,6) == "You're") { return word(s,i,6,"@;","$F"); }
    if (sub(s,i,3) == "Yes") { return word(s,i,3,"#a","$R"); }
    if (sub(s,i,3) == "You") { return word(s,i,3,"#d","$U"); }
    return "";
  }
  return "";
}
fn english(s,i,c) {
  var v = "";
  if (c == "a" || c == "b" || c == "c" || c == "d") { v = enGroup0(s,i,c); }
  if (c == "e" || c == "f" || c == "g" || c == "h" || c == "i") { v = enGroup1(s,i,c); }
  if (c == "j" || c == "k" || c == "l" || c == "m") { v = enGroup2(s,i,c); }
  if (c == "n" || c == "o" || c == "p") { v = enGroup3(s,i,c); }
  if (c == "r" || c == "s") { v = enGroup4(s,i,c); }
  if (c == "t" || c == "u" || c == "v" || c == "w") { v = enGroup5(s,i,c); }
  if (c == "y") { v = enGroup6(s,i,c); }
  if (c == "A" || c == "C" || c == "D" || c == "E") { v = enGroup7(s,i,c); }
  if (c == "H" || c == "I" || c == "J" || c == "L" || c == "N" || c == "P") { v = enGroup8(s,i,c); }
  if (c == "T" || c == "W" || c == "Y") { v = enGroup9(s,i,c); }
  if (v != "") { return v; }
  if (c == "A" || c == "B" || c == "C" || c == "D" || c == "E" || c == "F") { return "~" + c; }
  if (c == "G" || c == "H" || c == "I" || c == "J" || c == "K" || c == "L") { return "~" + c; }
  if (c == "M" || c == "N" || c == "O" || c == "P" || c == "Q" || c == "R") { return "~" + c; }
  if (c == "S" || c == "T" || c == "U" || c == "V" || c == "W" || c == "X") { return "~" + c; }
  if (c == "Y" || c == "Z" || c == "%" || c == "&" || c == "(" || c == ")") { return "~" + c; }
  if (c == "*" || c == "+" || c == ":" || c == ";" || c == "<" || c == "=") { return "~" + c; }
  if (c == ">" || c == "[" || c == "]" || c == "_" || c == "`" || c == "{") { return "~" + c; }
  if (c == "}" || c == "@" || c == "#" || c == "^" || c == "$" || c == "|") { return "~" + c; }
  if (c == "~") { return "~" + c; }
  return c;
}
// end English tokens
fn splitPacket(s) {
  var bytes = 0;
  var payload = "";
  var count = 0;
  while (position < len(s) && bytes < 9 && count < 9) {
    var c = letter(s,position);
    if (c == "" || c == "�") { return ""; }
    var v = c;
    step = 0;
    if (japanese) { v = jp(c); } else { v = english(s,position,c); }
    var width = len(v);
    if (narrow && width == 1 && !ascii(v)) { width = 4; }
    if (bytes + width > 9) { break; }
    bytes += width; payload = payload + v; count += 1;
    if (step) { position += step; }
    else { if (symbols) { position += 1; } else { position += len(c); } }
    if (symbols && !narrow && sub(s,position,1) == "") { position = len(s); }
  }
  if (!bytes || piece >= 26) { return ""; }
  completes = position >= len(s);
  var header = "abcdefghijklmnopqrstuvwxyz";
  if (completes) { header = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"; }
  return sub(header,piece,1) + payload;
}

fn page(a,b,c,d,e) {
  text(row0,a); text(row1,b); text(row2,c); text(row3,d); text(row4,e);
}
// A caption is already limited by Spare to 63 UTF-8 bytes. Split long
// English at a space, never through a multibyte glyph.
fn showSource(s) {
  var cut = 39;
  if (len(s) > 40) {
    while (cut >= 24 && sub(s,cut,1) != " ") { cut -= 1; }
    if (cut >= 24) {
      text(row0,sub(s,0,cut)); text(row1,sub(s,cut+1,63)); return;
    }
  }
  text(row0,s); text(row1,"");
}
fn pending() {
  showSource(latest); text(row2,translated); text(row3,more);
  if (missed) { text(row4,"語速較快　·　部分原文已略過"); }
  else if (translated != "") { text(row4,"翻譯中　·　下方為前句譯文"); }
  else { text(row4,"翻譯中　·　單擊結束"); }
}
fn light() {
  if (has("screen") && now() >= keep) {
    screen(1,22); keep = now() + 10000;
  }
}
fn clearState() {
  japanese = 0; position = 0; piece = 0; outgoing = ""; completes = 0;
  ticket = 0; job = 0; next = ""; sent = ""; previous = "";
  second = ""; tail = ""; latest = ""; translated = ""; more = ""; fixed = 0;
  check = 0; ping = 0; proof = ""; title = ""; waiting = 0;
  missed = 0; state = 0; after = 0; began = 0; last = 0;
}
fn finish(message,detail) {
  if ((state == 1 || state == 2) && connected()) { request(subtitles,"stop"); }
  clearState();
  page(message,detail,"","","雙擊可重新串接");
  until = now() + 18000;
}
fn begin() {
  if (state || !active || cancelling) { return; }
  if (!connected()) { finish("尚未連線","請先連接 Pixel"); return; }
  // Ask only the authenticated phone if a capture is selected. Spare
  // enforces captions and agent at request time and returns _err on denial.
  clearState(); state = 3; light();
  began = now(); last = began; until = now() + 6500;
  page("隨行字幕","等候 Pixel 確認","","","單擊停止");
  proof = str(1 + rand(99997));
  check = request(probe,proof);
  if (!check) { finish("找不到隨行","請確認 Pixel 連線"); }
}
fn stop() {
  if (!state) { return; }
  var armed = state != 3;
  finish("字幕串接已停止","原生字幕請另行關閉");
  if (armed && connected()) { cancelling = now() + 1150; }
}
on open() {
  symbols = sub("月Q",1,1) == "Q"; narrow = len("月") == 1;
  clearState(); active = 1; keep = 0; cancelling = 0;
  timer(0,200,1); light(); until = now() + 20000;
  // Probe for the phone's explicit consent only. No audio is started here.
  begin();
}
on dblclick() { begin(); }
on click() { stop(); }
on longpress() { stop(); exit(); }
on timer(id) {
  if (!active) { return; }
  if (cancelling && now() >= cancelling) {
    cancelling = 0;
    if (connected()) { request(endlink,"stop"); }
  }
  if (!state) {
    if (keep && now() >= until && has("screen")) { screen(0,0); keep = 0; }
    return;
  }
  if (!connected()) { finish("連線已中斷","請重新連線"); return; }
  if (now() - began >= 1800000 || now() - last >= 120000) { stop(); return; }
  light();
  if (check && now() >= until) { finish("Pixel 沒有回應","請開啟隨行的即時翻譯"); return; }
  if (state == 3 && !check && now() >= after) {
    state = 1; until = now() + 6500;
    ticket = request(subtitles,"");
    if (!ticket) { finish("字幕未接上","請稍後再試"); }
    return;
  }
  if (state == 1 && now() >= until) { finish("字幕沒有回應","請確認原生字幕已開啟"); return; }
  if (job && now() >= until) { finish("翻譯逾時","請確認 Pixel 狀態"); return; }
  if (state != 2 || job || check || now() < after) { return; }
  if (waiting && now() - last > 12500) {
    page(title,"還沒收到原文","請檢查 Spare 字幕及語言","每句說完再顯示譯文","單擊結束串接");
    waiting = 0;
  }
  if (sent == "" && next == "") {
    if (now() >= ping) {
      proof = str(1 + rand(99997)); check = request(probe,proof); until = now() + 6500;
      if (!check) { finish("請確認手機連線","雙擊再試"); }
    }
    return;
  }
  if (sent == "") {
    sent = next; next = second; second = tail; tail = "";
    position = 0; piece = 0;
  }
  outgoing = splitPacket(sent);
  if (outgoing == "") { finish("字幕格式不符","請先嘗試短句"); return; }
  job = request(interpret,outgoing); after = now() + 1050; until = now() + 12000;
  if (!job) { finish("尚未送出","請稍後再試"); }
}
on data(seq) {
  if (!active || !state) { return; }
  if (!seq) {
    if ((state != 1 && state != 2) || data("cap") == "" || data("n") == "") { return; }
    if (previous != "" && num(data("n")) <= num(previous)) { return; }
    previous = data("n"); last = now();
    latest = data("cap"); waiting = 0;
    // Never cancel an in-flight packet. Three waiting finals absorb short
    // bursts. Under sustained overload preserve the newest three and signal it.
    if (next == "") { next = latest; }
    else if (second == "") { second = latest; }
    else if (tail == "") { tail = latest; }
    else { next = second; second = tail; tail = latest; missed = 1; }
    pending();
    return;
  }
  if (check && seq == check) {
    check = 0;
    if (data("_err") == "noagent") { finish("尚未接上隨行","請檢查 Spare 的 Agent"); return; }
    if (data("_err") == "perm") { finish("缺少連線權限","請檢查 Spare 權限"); return; }
    if (data("_err") != "") { finish("Pixel 未連上","請確認已更新隨行"); return; }
    if (data("allow") != proof || (data("lang") != "en" && data("lang") != "ja")) {
      finish("手機未開放字幕","Pixel 請先同意接收字幕"); return;
    }
    if (data("pack") != "2") { finish("請更新隨行","需要新版字幕接收"); return; }
    if (state == 2 && japanese != (data("lang") == "ja")) { finish("語言已變更","雙擊重新串接"); return; }
    japanese = data("lang") == "ja";
    fixed = data("lanes") == "2";
    if (data("lang") == "en") { title = "英文 → 繁中"; } else { title = "日文 → 繁中"; }
    after = now() + 1050; ping = now() + 5500;
    if (state == 3) { page(title,"正在串接原文","","","單擊結束串接"); }
    return;
  }
  if (ticket && seq == ticket) {
    ticket = 0;
    if (data("_err") == "perm") { finish("缺少字幕權限","請檢查 Spare 權限"); return; }
    if (data("_err") != "" || (data("st") != "on" && data("st") != "idle")) {
      finish("字幕未接上","檢查版本、權限及連線"); return;
    }
    state = 2; after = now() + 1100; last = now(); waiting = 1; ping = now() + 5500;
    if (next != "") { waiting = 0; return; }
    if (data("st") == "idle") { page("還沒有字幕","請開啟 Spare 即時字幕","","","單擊結束串接"); }
    else { page(title,"原文字幕已接上","說完一句後顯示翻譯","","單擊結束串接"); }
    return;
  }
  if (!job || seq != job) { return; }
  job = 0;
  var info = data("info");
  var flag = sub(info,17,1);
  if (flag == "k") { finish("手機已鎖定","請先解鎖 Pixel"); return; }
  if (data("_err") != "" || data("tag") != outgoing || len(info) != 18) {
    finish("沒有收到翻譯","請檢查手機的隨行連線"); return;
  }
  if (flag == "z") { finish(data("r0"),data("r1")); return; }
  if (!completes) {
    if (flag != "s" || sub(info,0,5) != "99999" || num(sub(info,5,4)) != piece + 1) {
      finish("字幕分段未收到","雙擊重新串接"); return;
    }
    piece += 1;
    if (next == "" && translated == "") { text(row4,"正在傳送原文　·　單擊結束"); }
    return;
  }
  if (flag != "b" || sub(info,0,5) != "99999") { finish("畫面已過期","請再試一次"); return; }
  translated = data("r2"); more = data("r3");
  if (!fixed && data("r1") != "" && (data("r2") == "" || data("r0") == sent)) {
    // Older phones used a variable-height source. Keep a one-line source
    // separate from its translation during the next transfer too.
    translated = data("r1"); more = data("r2");
  }
  sent = "";
  ping = now() + 5500;
  if (next != "") {
    pending(); return;
  }
  if (!fixed && data("r1") != "" && data("r2") == "") {
    page(data("r0"),"",translated,"",data("r4"));
  } else { page(data("r0"),data("r1"),data("r2"),data("r3"),data("r4")); }
  if (missed) { text(row4,"語速較快　·　顯示最新句"); missed = 0; }
}
on sys(name) {
  if (active && ((name == "folded" && sys("folded") == 1) || (name == "worn" && sys("worn") == 0))) {
    stop(); page("已停止接收","Spare 收音請另行停止","","","雙擊重新串接");
    if (keep && has("screen")) { screen(0,0); }
    keep = 0;
  }
}
on close() {
  if ((state == 1 || state == 2) && connected()) { request(subtitles,"stop"); }
  active = 0; cancelling = 0; clearState(); timer(0,0,0);
  if (keep && has("screen")) { screen(0,0); }
  keep = 0; page("","","","","");
}
