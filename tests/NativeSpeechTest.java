package com.dog3c.field;

import static com.dog3c.field.PhoneTest.check;

final class NativeSpeechTest {
  private static final NativeSpeech mic=new NativeSpeech();
  static NativeSpeech.Result part(String words,String id,int turn,long now){
    return mic.accept(words,id,turn,"",now,s->Command.parse(s,"英文","walking").kind);
  }
  static NativeSpeech.Result partRelaxed(String words,String id,int turn,long now){
    return mic.accept(words,id,turn,"",now,true,s->Command.parse(s,"英文","walking").kind);
  }
  static NativeSpeech.Result say(String words,int turn){
    return part(words,"session-a",turn,turn*6000L);
  }
  static void run(){
    for(String s:new String[]{"我想問一下。","我想請你","我現在想知道","我想知道日本的","可以幫我","幫我查一下。",
        "请帮我查一下","我想問的是","如果我明天","我想知道日本有沒有","因為我剛剛","那日本的","請幫我把","因為","那個","我剛想問，但是","我要說的是","Could you please?",
        "不好意思，","對不起，","如果明天去京都的話","搭新幹線去東京的時候","關於明天去京都","至於北海道的","針對這個問題",
        "從台北車站到","跟大阪比起來","我想了解一下","我想確認一下","而且","不過","另外，","還是說","換句話說","順便問一下"}){
      mic.clear();
      check(say(s,1).listen&&mic.pending(),"native incomplete: "+s);
    }
    mic.clear();
    for(String s:new String[]{"日本有下雪嗎？","不是啦，我是說現在","我是說現在。","我想問一下京都冬天會下雪嗎？","我想問札幌在哪",
        "這是真的","有沒有？","他是不是？","那你呢？","今天星期幾","在不在","我想知道為什麼","幫我查一下台北天氣","導航","導航到示範公園","停止翻譯",
        "翻成日文，請幫我","語音筆記，幫我查一下","開啟相機","開始錄音","結束導航","停止連續對話","測試連線",
        "什麼時候？","這班車是什麼時候？","這封信怎麼送出？"}){
      check(say(s,1).text.equals(s)&&!mic.pending(),"native complete or command: "+s);
    }
    check(say("我想問一下。",1).listen,"native wait");
    check(say("我想問一下。",1).listen,"same request ignored");
    check(say("如果我明天",2).listen,"chain another fragment");
    check(say("去京都會下雪嗎？",3).text.equals("我想問一下如果我明天去京都會下雪嗎？"),"three phrases one answer");
    check(mic.commits==1&&!mic.pending(),"one commit");
    for(String prefix:new String[]{"Hello RayNeo，","hello ray neo ","嘿，Ray-Neo！","隨行，","随行，","Hey Nova, "}){
      check(say(prefix+"先聽我說",1).listen&&say("我明天要去京都",2).listen,"addressed manual hold: "+prefix);
      check(say(prefix+"說完了",3).text.equals("我明天要去京都"),"addressed finish: "+prefix);
      check(say(prefix+"如果我明天",1).listen&&say("去京都要帶傘嗎？",2).text.equals("如果我明天去京都要帶傘嗎？"),"addressed fragment: "+prefix);
      check(say(prefix+"先聽我說",1).listen&&say(prefix+"取消",2).text.isEmpty()&&!mic.pending(),"addressed cancel: "+prefix);
      check(say(prefix+"我要導航",1).text.equals(prefix+"我要導航"),"direct route stays direct: "+prefix);
    }
    check(say("我想問一下。",1).listen&&say("我想問一下京都會下雪嗎？",2).text.equals("我想問一下京都會下雪嗎？"),"replacement dictation does not repeat an unfinished opener");
    check(say("如果我明天",1).listen&&say("如果我明天去京都呢？",2).text.equals("如果我明天去京都呢？"),"restarted conditional");
    // Overlap deduplication when Spare re-recognizes trailing syllables across a pause cutoff.
    check(NativeSpeech.merge("我想問明天去京都。","去京都會下雪嗎？",false).equals("我想問明天去京都會下雪嗎？"),"CJK tail-head overlap dedup even with ASR period");
    check(NativeSpeech.merge("Excuse me where is the","where is the nearest station?",false).equals("Excuse me where is the nearest station?"),"ASCII word-boundary overlap dedup");
    check(NativeSpeech.merge("我想問明天去京都","我想問明天去京都",false).equals("我想問明天去京都"),"exact duplicate segment collapsed");
    check(NativeSpeech.merge("你要去京都嗎？","京都冬天會下雪嗎？",false).equals("你要去京都嗎？京都冬天會下雪嗎？"),"question boundary preserves separate sentence");
    check(NativeSpeech.merge("謝謝","謝謝你的幫忙",true).equals("謝謝謝謝你的幫忙"),"verbatim mode preserves deliberate repetition");
    check(say("如果我明天去京都。",1).listen&&say("去京都會下雪嗎？",2).text.equals("如果我明天去京都會下雪嗎？"),"live auto-hold overlap dedup");
    check(say("先聽我說",1).listen&&say("謝謝",2).listen&&say("謝謝你的幫忙",3).listen&&say("說完了",4).text.equals("謝謝謝謝你的幫忙"),"keep deliberate repetitions in manual mode");
    check(say("先聽我說",1).listen&&say("我想問一下",2).listen&&say("我想問一下這句話怎麼翻？",3).listen&&say("送出",4).text.equals("我想問一下我想問一下這句話怎麼翻？"),"manual speech remains verbatim");
    check(say("先聽我說",1).listen&&say("這封信怎麼送出",2).listen&&say("現在送出",3).text.equals("這封信怎麼送出"),"mid-sentence 送出 not misparsed as finish");
    check(say("先聽我說",1).listen&&say("我明天去京都，送出。",2).text.equals("我明天去京都"),"inline finish suffix with 送出");
    check(say("先聽我說",1).listen&&say("Hello RayNeo，開始錄音",2).text.isEmpty()&&!mic.pending(),"an addressed device command cannot be assembled from a draft");
    check(say("Hello RayNeo，先聽我說",1).listen&&say("你知道 Hello RayNeo 是什麼嗎？",2).listen&&say("送出",3).text.equals("你知道 Hello RayNeo 是什麼嗎？"),"inner wake words stay in the question");
    check(say("先聽我說。",1).listen,"manual mode");
    check(say("日本",2).listen&&say("有下雪嗎？",3).listen,"hold complete question");
    check(say("說完了。",4).text.equals("日本有下雪嗎？"),"finish once");
    check(say("說完了。",5).text.isEmpty(),"no orphan finish");
    check(say("先听我说，我想问",1).listen&&say("京都有什么景点，说完了。",2).text.equals("我想问京都有什么景点"),"simplified ASR controls");
    check(say("等我講完",1).listen&&say("Where is",2).listen&&say("the station?",3).listen,"manual English");
    check(say("送出",4).text.equals("Where is the station?"),"word boundaries");
    // Relaxed pause preference (>= 9s) holds one first-person setup statement without requiring 先聽我說.
    mic.clear();
    check(partRelaxed("我明天要去京都出差","rel-1",1,1000).listen&&mic.pending(),"relaxed mode holds declarative setup clause");
    check(partRelaxed("那邊會下雪嗎？","rel-1",2,4000).text.equals("我明天要去京都出差那邊會下雪嗎？")&&!mic.pending(),"relaxed setup merges natural follow-up question");
    check(partRelaxed("我是說現在。","rel-2",1,6000).text.equals("我是說現在。")&&!mic.pending(),"relaxed mode never holds short clarification");
    check(partRelaxed("日本有下雪嗎？","rel-3",1,8000).text.equals("日本有下雪嗎？")&&!mic.pending(),"relaxed mode never holds complete question");
    check(partRelaxed("導航到台北車站","rel-4",1,9000).text.equals("導航到台北車站")&&!mic.pending(),"relaxed mode never holds navigation command");
    for(String stop:new String[]{"取消","暫停","算了","不用了","先不要","停止連續對話"}){
      say("我想問一下",1);
      check(!say(stop,2).listen&&!mic.pending()&&say("台灣",3).text.equals("台灣"),"discard on "+stop);
    }
    for(String cmd:new String[]{"開啟相機","導航到示範公園","開始錄音","請幫我開始即時筆記","翻成英文，東京","確認規劃"}){
      say("先聽我說",1);
      check(say(cmd,2).text.isEmpty()&&!mic.pending(),"no command from draft: "+cmd);
    }
    say("先聽我說",1);say("開",2);say("始錄音",3);
    check(say("送出",4).text.isEmpty()&&!mic.pending(),"never execute a joined recording command");
    for(String stop:new String[]{"停止錄音","結束導航","停止翻譯"}){
      say("等我說完",1);check(say(stop,2).text.equals(stop)&&!mic.pending(),"stop controls remain available");
    }
    say("我想問一下",1);
    check(part("京都","session-b",2,9000).text.equals("京都"),"session boundary");
    say("先聽我說",1);say("東京",2);
    check(part("京都","session-a",1,14000).text.equals("京都"),"reset turn number");
    say("我想問一下",1);
    check(part("京都","session-a",2,66000).text.equals("京都")&&mic.expired>0,"idle discard");
    part("先聽我說","fixed",1,1);
    for(int i=2;i<=5;i++)check(part("早安","fixed",i,50000L*(i-1)).listen,"active manual");
    check(part("京都","fixed",6,240001).text.equals("京都"),"total duration bounded");
    say("等我說完",1);say("正".repeat(1700),2);
    check(say("文".repeat(400),3).text.isEmpty()&&!mic.pending(),"no truncation or overflow");
    say("幫我查一下",1);mic.clear();
    check(say("京都",2).text.equals("京都"),"screen lock and reader clear");
    part("幫我查一下","",0,20);
    check(part("別的問題","",0,2000).text.equals("別的問題"),"no accidental merge without session");
    part("幫我查一下","",0,2400);
    check(mic.accept("京都","",0,"幫我查一下",3000,s->Command.Kind.ASK).text.equals("幫我查一下京都"),"legacy continuity");
    mic.clear();
  }
}
