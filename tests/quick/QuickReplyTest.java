package com.dog3c.field;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;
import static com.dog3c.field.PhoneTest.check;

/** Synthetic fixtures. No provider account, network, device or microphone. */
final class QuickReplyTest {
  private static final String ALIAS="小幫手";
  private static final String QUESTION="札幌在哪裡？";
  private static QuickReply route(String text){
    return QuickReply.route(Command.parse(text,"繁體中文","walking"),ALIAS);
  }
  private static LensReader.Turn lens(){return new LensReader.Turn("71",QUESTION,true);}
  private static String row(LensReader.Turn turn)throws Exception{
    return turn.view(0,true).getJSONArray("rows").getString(0);
  }
  private static String packet(String text,String reason,boolean thought)throws Exception{
    JSONObject part=new JSONObject().put("text",text);
    if(thought)part.put("thought",true);
    JSONObject c=new JSONObject().put("content",new JSONObject().put("role","model").put("parts",new JSONArray().put(part)));
    if(!reason.isEmpty())c.put("finishReason",reason);
    return "data: "+new JSONObject().put("candidates",new JSONArray().put(c))+"\r\n\r\n";
  }
  // Every read is a byte, including mid-codepoint and between CR and LF.
  private static final class Script extends InputStream implements QuickReply.Inputs {
    final byte[] bytes;
    int index,at=-1,google,assistant;
    String sent="";
    boolean closed;
    Runnable hook;
    Script(String wire){bytes=wire.getBytes(StandardCharsets.UTF_8);}
    public int read(){
      if(index==at&&hook!=null)hook.run();
      return index==bytes.length?-1:(bytes[index++]&255);
    }
    public int read(byte[] out,int from,int count){
      if(count==0)return 0;
      int c=read();if(c<0)return -1;out[from]=(byte)c;return 1;
    }
    public void close(){closed=true;}
    public InputStream gemini(JSONObject body){google++;sent=body.toString();return this;}
    public InputStream assistant(String q){assistant++;sent=q;return this;}
  }
  public static void run()throws Exception{
    for(String text:List.of("導航到台北車站","開始錄音","開始日文翻譯","測試連線","/new")){
      Script unused=new Script("");
      QuickReply q=route(text);
      check(q.path==QuickReply.Path.LOCAL&&!q.play(unused,lens(),()->true)&&unused.google+unused.assistant==0,
        "local commands never enter the experiment: "+text);
    }
    check(route("小幫手").path==QuickReply.Path.CLARIFY&&route("小幫手，開始錄音").path==QuickReply.Path.CLARIFY,
      "ambiguous requests and prefixed tools need clarification");
    check(route("有誰是我的小幫手").path==QuickReply.Path.GEMINI&&route("問小幫手"+QUESTION).path==QuickReply.Path.ASSISTANT,
      "the alias is an address at the start only");
    LensReader.Turn t=lens();
    QuickReply g=route(QUESTION);
    String start=": ping\r\n\r\ndata: {\"usageMetadata\":\r\ndata: {}}\r\n\r\n"+
      packet("非公開過程。","",true)+packet("札幌位於","",false)+packet("北海道。","",false);
    Script gemini=new Script(start+packet("可以搭火車。","STOP",false));
    gemini.at=start.getBytes(StandardCharsets.UTF_8).length;
    AtomicBoolean saw=new AtomicBoolean();
    gemini.hook=()->{
      try{
        check(row(t).equals("札幌位於北海道。")&&t.view(0,true).getString("mode").equals("live"),
          "first readable sentence is visible before the final packet is read");
        check(!t.allowNext("71"),"a live preview never opens the mic");
        saw.set(true);
      }catch(Exception e){throw new AssertionError(e);}
    };
    check(g.play(gemini,t,()->true)&&saw.get()&&gemini.closed,"streamed a byte at a time through the existing reader");
    check(row(t).equals("札幌位於北海道。可以搭火車。")&&t.allowNext("71")&&!t.allowNext("71"),
      "no repeated words, no thoughts, one next-turn permit");
    JSONObject request=new JSONObject(gemini.sent);
    check(request.getJSONArray("contents").length()==1&&request.getJSONArray("contents").getJSONObject(0)
      .getJSONArray("parts").getJSONObject(0).getString("text").equals(QUESTION)&&!request.has("tools"),
      "only one fresh text message, no account history or tools");
    check(!g.play(gemini,t,()->true)&&gemini.google==1&&gemini.assistant==0,"no duplicate submission on repeated ticket");
    Script assistant=new Script("{\"reply\":\"開始錄音\",\"action\":\"record\"}");
    LensReader.Turn voice=lens();
    check(route(ALIAS+"，"+QUESTION).play(assistant,voice,()->true)&&assistant.assistant==1&&assistant.google==0&&
      assistant.sent.equals(QUESTION)&&assistant.closed,"addressed text goes only to the selected assistant without the prefix");
    check(row(voice).equals("開始錄音")&&voice.panel("71").isEmpty(),"agent reply text cannot start a recording");
    for(String broken:List.of("{}", "{\"reply\":4}", "{\"reply\":\"\"}","{\"error\":\"no\",\"reply\":\"ok\"}")){
      Script bad=new Script(broken);
      LensReader.Turn error=lens();
      check(!route(ALIAS+"，"+QUESTION).play(bad,error,()->true)&&error.failed()&&bad.closed&&bad.google==0,
        "assistant failure is not replayed elsewhere");
    }
    for(String broken:List.of(start, start+"data: {\n\n",packet("隱藏。","STOP",true),
        packet("受限。","SAFETY",false),packet("不完整。","MAX_TOKENS",false),
        "data: {\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}\n\n"+packet("錯誤。","STOP",false),
        "data: {\"candidates\":[{\"content\":{\"parts\":[{\"functionCall\":{},\"text\":\"命令\"}]},\"finishReason\":\"STOP\"}]}\n\n",
        "data: "+"x".repeat(66000)+"\n\n")){
      Script bad=new Script(broken);LensReader.Turn error=lens();
      check(!route(QUESTION).play(bad,error,()->true)&&bad.google==1&&bad.assistant==0&&error.failed()&&
        !error.allowNext("71")&&bad.closed&&row(error).startsWith("回答中斷"),"no failover, false success, or replay after interruption");
    }
    Script locked=new Script(start);
    check(!route(QUESTION).play(locked,lens(),()->false)&&locked.google+locked.assistant==0,"locked before sending");
    AtomicBoolean active=new AtomicBoolean(true);
    Script lost=new Script(start+packet("不可顯示。","STOP",false));
    lost.at=start.getBytes(StandardCharsets.UTF_8).length;lost.hook=()->active.set(false);
    LensReader.Turn aborted=lens();
    check(!route(QUESTION).play(lost,aborted,active::get)&&aborted.failed()&&lost.closed&&!aborted.allowNext("71"),
      "lock during the stream replaces partial text with an error and stops follow-up");
  }
}
