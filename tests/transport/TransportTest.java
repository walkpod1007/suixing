package com.dog3c.field;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.*;
import javax.net.ssl.*;
import org.json.*;

/** No network access. Exercise the release HTTP and streaming path with synthetic responses. */
public final class TransportTest {
  static final String FRAME="data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"收到\"}}\n\n";
  static final String STOP="data: {\"type\":\"message_stop\"}\n\n";
  static final String JSON="{\"content\":[{\"type\":\"thinking\",\"thinking\":\"private\"},{\"type\":\"text\",\"text\":\"收到\"}]}";
  static final Deque<Object> responses=new ArrayDeque<>();
  static final List<JSONObject> requests=new ArrayList<>();
  static final List<String> output=new ArrayList<>();
  static int checks;
  static void check(boolean ok,String label){checks++;if(!ok)throw new AssertionError(label);}
  static final class FakeHttps extends HttpsURLConnection {
    final ByteArrayOutputStream payload=new ByteArrayOutputStream();
    Object response;
    FakeHttps(URL url){super(url);}
    public void connect(){}
    public void disconnect(){}
    public boolean usingProxy(){return false;}
    public String getCipherSuite(){return "offline";}
    public Certificate[] getLocalCertificates(){return null;}
    public Certificate[] getServerCertificates(){return null;}
    public OutputStream getOutputStream(){return payload;}
    public int getResponseCode()throws IOException{
      if(getInstanceFollowRedirects())throw new AssertionError("redirect enabled");
      if(!"POST".equals(getRequestMethod()))throw new AssertionError("unexpected HTTP verb");
      if(!Vault.api(null).equals(getRequestProperty("x-api-key")))throw new AssertionError("bad credential");
      requests.add(new JSONObject(payload.toString(StandardCharsets.UTF_8)));
      if(responses.isEmpty())throw new AssertionError("unexpected extra request");
      response=responses.remove();
      if(response instanceof IOException)throw (IOException)response;
      return response instanceof Integer?(Integer)response:200;
    }
    public InputStream getInputStream(){return new ByteArrayInputStream(response.toString().getBytes(StandardCharsets.UTF_8));}
    public String getContentType(){return response.toString().startsWith("{")?"application/json":"text/event-stream; charset=UTF-8";}
  }
  static void setup(Object... values){
    responses.clear();requests.clear();output.clear();Collections.addAll(responses,values);
  }
  static void fails(String code,Object response,ModelStream.Sink sink)throws Exception{
    setup(response);
    try{
      new MiniMax(Model.FLASH).ask(null,"測試","",sink);
      throw new AssertionError("missing "+code);
    }catch(MiniMax.Failure f){
      check(f.code.equals(code),"expected "+code+" got "+f.code);
      check(requests.size()==1&&responses.isEmpty(),"do not repeat "+code);
    }
  }
  public static void main(String[] args)throws Exception {
    URL.setURLStreamHandlerFactory(protocol->new URLStreamHandler(){
      protected URLConnection openConnection(URL u){
        if(!u.toString().equals("https://api.minimax.io/anthropic/v1/messages"))throw new AssertionError("unexpected URL");
        return new FakeHttps(u);
      }
    });
    setup("data: {\"type\":\"message_start\",\"error\":null}\n\n"+FRAME+STOP);
    MiniMax mm=new MiniMax(Model.FLASH);
    check(mm.ask(null,"測試","",output::add).equals("收到")&&output.equals(List.of("收到")),"first stream");
    check(requests.get(0).getString("model").equals("MiniMax-M3.1-Flash"),"real transport model");
    check(mm.status.equals("ok"),"status");
    for(Object bad:new Object[]{"data: {\"type\":\"message_start\"}\n\n","data: bad\n\n",new SocketException()}){
      setup(bad,JSON);
      mm=new MiniMax(Model.FLASH);
      check(mm.ask(null,"測試","日文",output::add).equals("收到")&&output.isEmpty(),"retry returns one answer");
      check(requests.size()==2&&requests.get(0).getBoolean("stream")&&!requests.get(1).getBoolean("stream"),"retry once without streaming");
      check(mm.status.startsWith("recovered_"),"retry visible");
      for(JSONObject req:requests){
        check(req.getString("model").equals("MiniMax-M3.1-Flash"),"no paid model change");
        check(req.getString("system").contains("翻成日文")&&req.getJSONArray("messages").length()==1,"same target and single turn");
      }
    }
    fails("truncated",FRAME,output::add);
    check(output.equals(List.of("收到")),"never replay partial text");
    fails("spare_closed",FRAME+STOP,part->{throw new IOException("synthetic disconnect");});
    fails("limit",429,output::add);
    fails("auth",401,output::add);
    fails("auth",403,output::add);
    fails("http503",503,output::add);
    fails("timeout",new SocketTimeoutException(),output::add);
    fails("dns",new UnknownHostException(),output::add);
    fails("tls",new SSLHandshakeException("test"),output::add);
    fails("limit","data: {\"type\":\"error\",\"error\":{\"type\":\"rate_limit_error\"}}\n\n",output::add);
    fails("provider_busy","data: {\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\"}}\n\n",output::add);
    fails("auth","{\"error\":{\"type\":\"authentication_error\"}}",output::add);
    fails("unsupported",FRAME.replace("收到","<think>hidden</think>")+STOP,output::add);
    check(output.isEmpty(),"no hidden content to wearer");
    setup(JSON);
    check(new MiniMax(Model.M4).ask(null,"測試","").equals("收到"),"regular JSON response");
    check(requests.get(0).getString("model").equals("MiniMax-M4")&&!requests.get(0).getBoolean("stream"),"regular request uses explicit M4");
    System.out.println(checks+" offline transport checks passed");
  }
}
