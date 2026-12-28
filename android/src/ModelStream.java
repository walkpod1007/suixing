package com.dog3c.field;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.json.*;

/** Read the public text blocks only. Never forward reasoning, signatures or tool events. */
final class ModelStream {
  interface Sink {void delta(String text)throws IOException;}
  static final class ProviderError extends IOException {
    final String code;
    ProviderError(JSONObject obj){
      super("provider");
      JSONObject error=obj.optJSONObject("error");
      String type=error==null?"":error.optString("type");
      switch(type){
        case "authentication_error":case "permission_error":code="auth";break;
        case "rate_limit_error":code="limit";break;
        case "overloaded_error":case "api_error":code="provider_busy";break;
        case "invalid_request_error":code="request";break;
        default:code="provider_error";break;
      }
    }
  }
  static final class InvalidText extends IOException {
    InvalidText(){super("unsupported text");}
  }
  static String read(InputStream source,Sink sink)throws IOException,JSONException{
    BufferedReader in=new BufferedReader(new InputStreamReader(source,StandardCharsets.UTF_8));
    StringBuilder answer=new StringBuilder();
    long start=System.nanoTime();
    int size=0;boolean done=false;
    while(!done){
      String line=in.readLine();
      if(line==null)break;
      size+=line.length()+1;
      if(size>524288||line.length()>65536||System.nanoTime()-start>TimeUnit.SECONDS.toNanos(35))throw new IOException("limit");
      if(!line.startsWith("data:"))continue;
      String data=line.substring(5).trim();
      if(data.isEmpty())continue;
      if(data.equals("[DONE]")){done=true;break;}
      JSONObject item=new JSONObject(data);
      String type=item.optString("type");
      if(type.equals("error")||!item.isNull("error"))throw new ProviderError(item);
      if(type.equals("message_stop")){done=true;break;}
      JSONObject part;
      if(type.equals("content_block_start")){
        part=item.optJSONObject("content_block");
        if(part==null||!"text".equals(part.optString("type")))continue;
      }else if(type.equals("content_block_delta")){
        part=item.optJSONObject("delta");
        if(part==null||!"text_delta".equals(part.optString("type")))continue;
      }else continue;
      String delta=part.optString("text","");
      if(delta.isEmpty())continue;
      answer.append(delta);
      if(answer.length()>8192||answer.indexOf("<think>")>=0||answer.indexOf("</think>")>=0)throw new InvalidText();
      sink.delta(delta);
    }
    if(!done||answer.toString().trim().isEmpty())throw new EOFException("incomplete");
    return answer.toString().trim();
  }
}
