package com.dog3c.field;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLException;
import org.json.*;

/** Only user text goes out. No tools, activity names, stored notes or history in the request. */
final class MiniMax {
  private final Model model;
  MiniMax(Model model){this.model=model;}
  private static final String URL_STRING="https://api.minimax.io/anthropic/v1/messages";
  static final class Failure extends Exception {
    final String code;
    Failure(String code,String message){super(message);this.code=code;}
  }
  private static final class ReceiverGone extends IOException {}
  private boolean sent;
  String status="idle";
  private volatile HttpsURLConnection active;
  private volatile boolean cancelled;
  void cancel(){cancelled=true;HttpsURLConnection c=active;if(c!=null)c.disconnect();}
  static String result(String body) throws Exception {
    JSONObject o=new JSONObject(body);
    if(!o.isNull("error"))throw new ModelStream.ProviderError(o);
    JSONArray a=o.optJSONArray("content");StringBuilder answer=new StringBuilder();
    if(a!=null)for(int i=0;i<a.length();i++){
      JSONObject item=a.optJSONObject(i);
      if(item!=null&&"text".equals(item.optString("type")))answer.append(item.optString("text",""));
    }
    String s=answer.toString().trim();
    if(s.isEmpty()||s.contains("<think>")||s.contains("</think>"))throw new Failure("empty","MiniMax 沒有回傳答案，請再說一次。");
    return s;
  }
  String ask(Context c,String text,String target) throws Failure {
    return ask(c,text,target,null);
  }
  String ask(Context c,String text,String target,ModelStream.Sink sink) throws Failure {
    if(!Vault.present(c))throw new Failure("key","請到「設定」填入 MiniMax 金鑰。");
    String key;
    try{key=Vault.api(c);}catch(Exception e){throw new Failure("vault","讀不到手機金鑰，請重新設定。");}
    sent=false;
    try{
      String answer=exchange(key,text,target,sink);
      status="ok";return answer;
    }catch(Failure e){
      // Retry only a truncated transport before any answer was forwarded. Never replay an Android action.
      if(cancelled||sent||sink==null||!e.code.matches("truncated|socket|bad_json"))throw e;
      String answer=exchange(key,text,target,null);
      status="recovered_"+e.code;return answer;
    }
  }
  private String exchange(String key,String text,String target,ModelStream.Sink sink)throws Failure{
    try{
      JSONObject request=model.request(text,target,sink!=null);
      byte[] bytes=request.toString().getBytes(StandardCharsets.UTF_8);
      HttpsURLConnection conn=(HttpsURLConnection)new URL(URL_STRING).openConnection();active=conn;
      if(cancelled)throw new InterruptedIOException();
      conn.setRequestMethod("POST");conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);
      conn.setConnectTimeout(8500);conn.setReadTimeout(24000);
      conn.setRequestProperty("Content-Type","application/json; charset=utf-8");
      conn.setRequestProperty("Accept",sink==null?"application/json":"text/event-stream");conn.setRequestProperty("x-api-key",key);
      conn.setRequestProperty("anthropic-version","2023-06-01");conn.setDoOutput(true);conn.setFixedLengthStreamingMode(bytes.length);
      try(OutputStream out=conn.getOutputStream()){out.write(bytes);}
      int status=conn.getResponseCode();
      if(status==401||status==403)throw new Failure("auth","MiniMax 拒絕連線，請確認金鑰及模型使用權。");
      if(status==429)throw new Failure("limit","MiniMax 已達用量限制，請稍後重試。");
      if(status!=200)throw new Failure("http"+status,"MiniMax 連線失敗（"+status+"）。");
      ByteArrayOutputStream data=new ByteArrayOutputStream();
      try(InputStream in=conn.getInputStream()){
        if(sink!=null&&String.valueOf(conn.getContentType()).startsWith("text/event-stream")){
          return ModelStream.read(in,delta->{
            if(cancelled)throw new InterruptedIOException();
            try{sink.delta(delta);sent=true;}catch(IOException lost){throw new ReceiverGone();}
          });
        }
        byte[] buffer=new byte[4096];int n;
        while((n=in.read(buffer))!=-1){
          if(cancelled||data.size()+n>512*1024)throw new IOException();
          data.write(buffer,0,n);
        }
      }
      return result(data.toString("UTF-8"));
    }catch(Failure e){throw e;}
    catch(ReceiverGone e){throw new Failure("spare_closed","眼鏡已結束這次提問，請重新長按語音鍵。");}
    catch(ModelStream.ProviderError e){
      String message=e.code.equals("limit")?"MiniMax 已達用量限制，請稍後重試。":
        e.code.equals("auth")?"MiniMax 拒絕連線，請確認金鑰及模型使用權。":
        e.code.equals("request")?"MiniMax 不接受這次請求。請到隨行設定測試模型。":"MiniMax 暫時無法回答，請稍後再問。";
      throw new Failure(e.code,message);
    }
    catch(ModelStream.InvalidText e){throw new Failure("unsupported","MiniMax 沒有傳回可顯示的短答，請簡短再問一次。");}
    catch(UnknownHostException e){throw new Failure("dns","手機找不到 MiniMax 主機，請確認網路。");}
    catch(SSLException e){throw new Failure("tls","手機無法建立 MiniMax 安全連線，請稍後再試。");}
    catch(SocketTimeoutException e){throw new Failure("timeout","MiniMax 回應逾時，請再試一次。");}
    catch(EOFException e){throw new Failure("truncated","MiniMax 回覆中斷，請再問一次。");}
    catch(JSONException e){throw new Failure("bad_json","MiniMax 回傳格式有誤，請再試一次。");}
    catch(SocketException e){throw new Failure("socket","手機與 MiniMax 的連線中斷，請再試一次。");}
    catch(InterruptedIOException e){throw new Failure("cancelled","提問已暫停。");}
    catch(IOException e){throw new Failure("io","讀取 MiniMax 回覆時出錯，請稍後再試。");}
    catch(Exception e){throw new Failure("network","請確認手機能上網，再試一次。");}
    finally{HttpsURLConnection conn=active;active=null;if(conn!=null)conn.disconnect();}
  }
}
