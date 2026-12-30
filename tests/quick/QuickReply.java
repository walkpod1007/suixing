package com.dog3c.field;

import java.io.*;
import java.nio.charset.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.json.*;

/**
 * Offline provider experiment. No Android entry point, URL, auth or socket.
 * The real reader owns paging and permission for the next hands-free turn.
 */
final class QuickReply {
  interface Inputs {
    InputStream gemini(JSONObject body)throws IOException;
    InputStream assistant(String question)throws IOException;
  }
  enum Path { LOCAL, GEMINI, ASSISTANT, CLARIFY }
  final Path path;
  final String question;
  private final AtomicBoolean used=new AtomicBoolean();
  private QuickReply(Path p,String q){path=p;question=q;}
  static QuickReply route(Command cmd,String alias){
    // Production would call this *after* resolving active local tools.
    if(cmd.kind!=Command.Kind.ASK)return new QuickReply(Path.LOCAL,"");
    String value=Command.clean(cmd.value);
    if(value.isEmpty()||value.length()>4096)return new QuickReply(Path.CLARIFY,"");
    if(alias.isEmpty())return new QuickReply(Path.GEMINI,value);
    String explicit="問"+alias;
    if(!value.startsWith(alias)&&!value.startsWith(explicit))return new QuickReply(Path.GEMINI,value);
    boolean ask=value.startsWith(explicit);
    String rest=value.substring(ask?explicit.length():alias.length());
    if(!ask&&!rest.matches("(?s)^[，,、:：\\s　].*")&&!rest.startsWith("幫我"))
      return new QuickReply(Path.CLARIFY,"");
    rest=rest.replaceFirst("^[，,、:：\\s　]+","").trim();
    if(rest.isEmpty()||Command.parse(rest,"繁體中文","walking").kind!=Command.Kind.ASK)
      return new QuickReply(Path.CLARIFY,"");
    return new QuickReply(Path.ASSISTANT,rest);
  }

  // Transmit one text turn. No cross-provider chat, native UI text or voice.
  JSONObject request()throws JSONException{
    return new JSONObject()
      .put("systemInstruction",new JSONObject().put("parts",parts(Talk.STYLE)))
      .put("contents",new JSONArray().put(new JSONObject().put("role","user").put("parts",parts(question))))
      .put("generationConfig",new JSONObject().put("candidateCount",1));
  }
  private static JSONArray parts(String text)throws JSONException{
    return new JSONArray().put(new JSONObject().put("text",text));
  }
  boolean play(Inputs input,LensReader.Turn turn,BooleanSupplier active){
    if(path==Path.LOCAL||path==Path.CLARIFY||!used.compareAndSet(false,true))return false;
    try{
      require(active.getAsBoolean()&&!turn.expired());
      turn.timing.begin();
      String answer;
      try(InputStream data=path==Path.ASSISTANT?input.assistant(question):input.gemini(request());
          Reader in=new BufferedReader(new InputStreamReader(data,StandardCharsets.UTF_8.newDecoder()))){
        if(path==Path.ASSISTANT){
          StringBuilder body=new StringBuilder();
          for(int c;(c=in.read())>=0;){
            require(body.length()<65536&&active.getAsBoolean());
            body.append((char)c);
          }
          JSONObject reply=new JSONObject(body.toString());
          require(!reply.has("error")&&reply.opt("reply") instanceof String);
          answer=reply.getString("reply");
          require(answer.length()<=24000);
        }else{
          Taiwan.Stream tw=new Taiwan.Stream(turn.timing.observe(turn::delta));
          StringBuilder all=new StringBuilder();
          Events stream=new Events(in);
          boolean stopped=false;
          while(!stopped){
            require(active.getAsBoolean()&&!turn.expired());
            JSONObject packet=stream.next();
            require(!packet.has("error"));
            JSONObject feedback=packet.optJSONObject("promptFeedback");
            require(feedback==null||!feedback.has("blockReason"));
            JSONArray list=packet.optJSONArray("candidates");
            if(list==null||list.length()==0)continue;
            require(list.length()==1);
            JSONObject candidate=list.getJSONObject(0);
            require(candidate.optInt("index",0)==0);
            String reason=candidate.optString("finishReason","");
            stopped=reason.equals("STOP");
            require(stopped||reason.isEmpty()||reason.equals("FINISH_REASON_UNSPECIFIED"));
            JSONArray ratings=candidate.optJSONArray("safetyRatings");
            for(int i=0;ratings!=null&&i<ratings.length();i++)require(!ratings.getJSONObject(i).optBoolean("blocked"));
            JSONObject content=candidate.optJSONObject("content");
            if(content==null)continue;
            require("model".equals(content.optString("role","model")));
            JSONArray parts=content.optJSONArray("parts");
            for(int i=0;parts!=null&&i<parts.length();i++){
              JSONObject part=parts.getJSONObject(i);
              if(part.has("thought")&&!Boolean.FALSE.equals(part.opt("thought")))continue;
              require(!part.has("functionCall")&&!part.has("executableCode")&&!part.has("functionResponse"));
              if(!part.has("text"))continue;
              require(part.opt("text") instanceof String);
              String text=part.getString("text");
              require(all.length()+text.length()<=24000&&active.getAsBoolean()&&!turn.expired());
              all.append(text);
              if(!text.trim().isEmpty())turn.timing.sourceText();
              tw.delta(text);
            }
          }
          require(active.getAsBoolean()&&!turn.expired());
          answer=tw.finish(all.toString());
        }
      }
      answer=Talk.prose(answer,true);
      require(!answer.isEmpty()&&active.getAsBoolean()&&!turn.expired());
      if(path==Path.ASSISTANT)turn.timing.sourceText();
      // Generated content is always text. Never parse it as a local action.
      turn.complete(answer,false);
      return true;
    }catch(Exception ignored){
      turn.complete("回答中斷，這一題沒有重送。",true);
      return false;
    }
  }
  private static void require(boolean ok)throws IOException{
    if(!ok)throw new IOException("invalid or interrupted response");
  }
  private static final class Events {
    final Reader reader;
    int remaining=524288;
    boolean cr;
    Events(Reader reader){this.reader=reader;}
    JSONObject next()throws IOException,JSONException{
      StringBuilder data=new StringBuilder(),line=new StringBuilder();
      while(remaining-->0){
        int c=reader.read();
        require(c>=0);
        boolean pair=cr&&c=='\n';cr=c=='\r';
        if(pair)continue;
        if(c!='\n'&&!cr){
          require(line.length()<65536);
          line.append((char)c);continue;
        }
        if(line.length()==0&&data.length()>0)return new JSONObject(data.toString());
        if(line.indexOf("data:")==0){
          require(data.length()+line.length()<=65536);
          if(data.length()>0)data.append('\n');
          data.append(line.substring(5));
        }
        line.setLength(0);
      }
      throw new IOException("stream limit");
    }
  }
}
