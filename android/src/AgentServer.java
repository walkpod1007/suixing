package com.dog3c.field;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.json.*;

/**
 * Spare Agent Protocol v1. Only accepts authenticated connections on this phone.
 * HTTP is confined to IPv4 loopback. Native Gemini is handled by the foreground Pixel app.
 */
final class AgentServer implements AutoCloseable {
  static final int PORT=18791;
  static final String BASE="http://127.0.0.1:"+PORT;
  // Optional, separately installed SpareScript caption client. It only forwards
  // up to ten bytes per request to an explicitly armed phone.
  private final WorkshopApps apps;
  static final String CHECK_TEXT="只回覆中文字「連線成功」";
  static String hello(Model model){return hello(model.id);}
  static String hello(String model){
    return "{\"protocol\":1,\"name\":\"隨行 · Android\",\"model\":\""+model+"\",\"capabilities\":[\"streaming\",\"actions\",\"apps\",\"events\"]}";
  }
  static final class Reply {
    final String text,icon,title,panel;
    final boolean end,listenNext;
    final CompletableFuture<Reply> preview;
    Reply(String text){this(text,"","",false);}
    Reply(String text,String icon,String title,boolean end){this(text,icon,title,end,false,null,"");}
    private Reply(String text,String icon,String title,boolean end,boolean follow,CompletableFuture<Reply> preview,String panel){
      this.text=text;this.icon=icon;this.title=title;this.end=end;listenNext=follow;this.preview=preview;this.panel=panel;
    }
    static Reply prompt(String text){return new Reply(text,"nav","隨行導航",false,true,null,"");}
    static Reply listen(String text){return new Reply(text,"","",false,true,null,"");}
    static Reply locating(CompletableFuture<Reply> preview){
      return new Reply("Google Maps　·　步行\n正在定位，請在空曠處稍候。\n路線備妥後再說「開始步行」。","nav","隨行導航",true,false,preview,"");
    }
    static Reply navPanel(String text){return new Reply(text,"nav","隨行導航",true,false,null,"n");}
    static Reply recPanel(String text){return new Reply(text,"check","隨行錄音",true,false,null,"c");}
    static Reply failure(String text){return new Reply(text,"alert","隨行",true);}
  }
  interface Handler {
    Model selectedModel();
    default String modelId(){return selectedModel().id;}
    boolean captions();
    String lensApp();
    default String legacyApp(){return "";}
    default boolean readerUnlocked(){return false;}
    default int pauseSeconds(){return 6;}
    default int listenSeconds(){return pauseSeconds()>=9?60:NativeSpeech.LISTEN_SECONDS;}
    default boolean interpreting(){return false;}
    default String routeProgress(){return "";}
    default NativeSpeech.Result nativeSpeech(String text,String session,int order,String prior){
      return NativeSpeech.direct(text);
    }
    default String panel(String preferred)throws Exception{return null;}
    default String pad(String action,int key,int order,String text)throws Exception{return LiveFrame.closed("請更新隨行","雙擊繼續提問");}
    default String caption(boolean close,String text)throws Exception{return LiveFrame.closed("字幕串接未開啟","請先在 Pixel 確認");}
    default String captionReady(String tag,boolean unlocked){return "";}
    default void expirePad(boolean unlocked){}
    default void openReader(){expirePad(false);}
    default long preparedTranslation(){return 0;}
    default String firstTranslation(long selection,int key,String phrase)throws Exception{return LiveFrame.closed("請重新選擇語言","這句沒有送出");}
    default void lensWritten(String response){}
    default void movieText(String text,boolean question,boolean append){}
    default Talk.Pair lastGlassesReply(){return null;}
    default long clockMillis(){return System.currentTimeMillis();}
    JSONObject navigation()throws JSONException;
    void state(String action);
    Reply turn(String utterance,ModelStream.Sink sink,boolean check) throws Exception;
    default Reply readerTurn(String app,String words,ModelStream.Sink sink)throws Exception{return turn(words,sink,false);}
    default void cancelDestination(){}
  }
  private final ThreadPoolExecutor workers=new ThreadPoolExecutor(0,7,25,TimeUnit.SECONDS,new SynchronousQueue<>());
  private final ExecutorService pageWorker=Executors.newSingleThreadExecutor();
  private final ScheduledExecutorService heartbeat=Executors.newSingleThreadScheduledExecutor();
  private final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
  private final ServerSocket server=new ServerSocket();
  private final Handler handler;
  private final byte[] credential;
  private final Semaphore turn=new Semaphore(1,true);
  private final Semaphore waiting=new Semaphore(1);
  private final AtomicLong ids=new AtomicLong(0);
  private volatile EventStream channel;
  private volatile boolean closed;
  private volatile Page page;
  private volatile LensReader.Turn reading;
  private volatile AnswerTiming lastTiming;
  String timingReport(){AnswerTiming t=lastTiming;return t==null?"available=false":"available=true "+t.report();}
  private final Semaphore readerSlots=new Semaphore(2,true);
  // Diagnostics are enum-like constants only. No URL, key, body or transcript.
  volatile String readerRoute="none";
  volatile String readerView="none";
  volatile int readyCount,partCount,joinedCount;
  synchronized void clearReading(){draft=null;lastJoinedTicket=0;reading=null;page=null;handler.cancelDestination();resetProjection();}
  // Pixel owns the text. The only payload cached by Spare is a short changing reference.
  private LensReader.Turn projection;
  private int nextProjection=98000+new java.security.SecureRandom().nextInt(1999);
  private volatile long nudged;
  long displayTicket(){return nudged;}
  volatile String projectionStatus="none";
  private boolean fetched;
  private long lastSignal;
  private int retries;
  synchronized void resetProjection(){
    projection=null;fetched=false;projectionStatus="none";
  }
  // The event only carries a reference. Once the first page has left
  // the phone, it is too late to promise that a wearer won't see it.
  synchronized boolean withdrawProjection(long ticket){
    if(ticket==0||ticket!=nudged||projection==null||fetched||!"queued".equals(projectionStatus))return false;
    resetProjection();
    handler.state("projection_clear");
    return true;
  }
  private void expireProjection(boolean unlocked){
    if(projection!=null&&(!unlocked||!projection.available("0",handler.clockMillis())||
        (!fetched&&System.nanoTime()-projection.born>=TimeUnit.MINUTES.toNanos(3)))){
      resetProjection();handler.state("projection_clear");
    }
  }
  private boolean signalProjection(String ref,long now)throws JSONException{
    EventStream dest=channel;
    if(dest==null||dest.ended||closed)return false;
    JSONObject data=new JSONObject().put("app",apps.field)
      .put("values",new JSONObject().put("relay",ref));
    if(!dest.events.offer("id: "+ids.incrementAndGet()+"\nevent: spare.data\ndata: "+data+"\n\n"))return false;
    lastSignal=now;return true;
  }
  private void repeatSignal(){
    if(projection==null||fetched||retries>=2||!live())return;
    long now=System.nanoTime(),age=now-nudged;
    if(age>TimeUnit.SECONDS.toNanos(17)){retries=2;return;}
    if(age>=TimeUnit.SECONDS.toNanos(retries==0?4:12)&&now-lastSignal>=TimeUnit.MILLISECONDS.toNanos(1150)){
      try{if(signalProjection(projection.id,now))retries++;}
      catch(JSONException ignored){retries=2;}
    }
  }
  synchronized String project(String question,String body){
    if(apps.field.isEmpty())return "unconfigured";
    if(!live())return "offline";
    if(!handler.readerUnlocked())return "locked";
    long now=System.nanoTime();
    if(lastSignal!=0&&now-lastSignal<TimeUnit.MILLISECONDS.toNanos(1150))return "wait";
    if(draft!=null||turn.availablePermits()==0||readerSlots.availablePermits()<2)return "busy";
    String text=body==null?"":body.trim();
    String source=question==null?"":question.trim();
    if(text.isEmpty()||source.length()>2000||text.length()>48000)return "length";
    try{
      if(handler.panel("")!=null)return "busy";
      int n=nextProjection;
      LensReader.Turn packet=new LensReader.Turn(Integer.toString(n),source,false,handler.clockMillis());
      packet.complete(text,false);
      if(packet.view(0,true).getInt("end")>9998)return "length";
      if(!handler.readerUnlocked())return "locked";
      if(!signalProjection(packet.id,now))return "offline";
      projection=packet;fetched=false;retries=0;nudged=now;nextProjection=n==99998?98000:n+1;
      projectionStatus="queued";handler.state("projection_sent");return "queued";
    }catch(Exception e){return "failed";}
  }
  private synchronized boolean confirmProjection(String id){
    expireProjection(handler.readerUnlocked());
    if(projection==null||!fetched||!projection.id.equals(id))return false;
    projectionStatus="read";handler.state("projection_read");return true;
  }
  private long sentAt;
  AgentServer(String token,Handler handler,WorkshopApps apps) throws IOException {
    this.apps=Objects.requireNonNull(apps);
    if(!token.matches("[A-Za-z0-9_-]{32,96}"))throw new IllegalArgumentException();
    this.handler=handler;this.credential=utf("Bearer "+token);
    server.setReuseAddress(true);
    for(int attempt=0;;attempt++){
      try{server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),PORT),6);break;}
      catch(BindException busy){
        if(attempt>=6){server.close();throw busy;}
        try{Thread.sleep(25);}catch(InterruptedException ie){Thread.currentThread().interrupt();server.close();throw busy;}
      }catch(IOException e){server.close();throw e;}
    }
  }
  void start(){
    heartbeat.scheduleWithFixedDelay(this::expireDraft,1,1,TimeUnit.SECONDS);
    new Thread(()->{
      while(!closed)try{
        Socket s=server.accept();
        if(!s.getInetAddress().isLoopbackAddress()||closed){s.close();continue;}
        sockets.add(s);
        try{workers.execute(()->{try{serve(s);}finally{sockets.remove(s);}});}
        catch(RejectedExecutionException e){sockets.remove(s);s.close();}
      }catch(IOException e){if(!closed)handler.state("listen_error");return;}
    },"field-local").start();
  }
  @Override public void close(){
    closed=true;clearReading();
    try{server.close();}catch(IOException ignored){}
    for(Socket s:sockets)try{s.close();}catch(IOException ignored){}
    workers.shutdownNow();pageWorker.shutdownNow();heartbeat.shutdownNow();Arrays.fill(credential,(byte)0);
  }
  boolean live(){return channel!=null&&!closed;}
  // Exercise the real, authenticated phone path without making the glasses listen or reading a prior turn.
  Reply check(ModelStream.Sink sink){
    try(Socket client=new Socket()){
      client.connect(new InetSocketAddress("127.0.0.1",PORT),1800);client.setSoTimeout(30000);
      OutputStream to=client.getOutputStream();
      byte[] payload=utf("{\"model\":\"spare-agent\",\"stream\":true,\"messages\":[{\"role\":\"user\",\"content\":"+JSONObject.quote(CHECK_TEXT)+"}]}");
      to.write(utf("POST /v1/chat/completions HTTP/1.1\r\nHost: 127.0.0.1:"+PORT+"\r\nAuthorization: "));
      to.write(credential);
      to.write(utf("\r\nX-Field-Check: 1\r\nContent-Type: application/json\r\nContent-Length: "+payload.length+"\r\n\r\n"));
      to.write(payload);to.flush();
      BufferedReader from=new BufferedReader(new InputStreamReader(client.getInputStream(),StandardCharsets.UTF_8));
      String status=from.readLine();
      if(status==null||!status.startsWith("HTTP/1.1 200 "))return Reply.failure("本機 Agent 忙碌或無法連線，請稍後測試。");
      StringBuilder text=new StringBuilder();
      boolean failed=false;
      for(int i=0;i<4096;i++){
        String line=from.readLine();
        if(line==null||line.length()>65536||text.length()>8192)break;
        if(!line.startsWith("data:"))continue;
        String v=line.substring(5).trim();
        if(v.equals("[DONE]")&&text.length()>0)return failed?Reply.failure(text.toString()):new Reply(text.toString());
        JSONObject event=new JSONObject(v);
        if("alert".equals(event.optString("icon")))failed=true;
        JSONArray choices=event.optJSONArray("choices");
        if(choices==null||choices.length()==0)continue;
        String chunk=choices.getJSONObject(0).getJSONObject("delta").optString("content","");
        if(!chunk.isEmpty()){text.append(chunk);sink.delta(chunk);}
      }
    }catch(Exception ignored){}
    return Reply.failure("沒有收到完整的本機 Agent 回覆，請再測一次。");
  }
  private static byte[] utf(String s){return s.getBytes(StandardCharsets.UTF_8);}
  private static final class Bad extends IOException {
    final int status;Bad(int status){this.status=status;}
  }
  private static byte[] take(InputStream in,int n) throws IOException{
    byte[] a=new byte[n];
    for(int p=0;p<n;){int r=in.read(a,p,n-p);if(r<0)throw new EOFException();p+=r;}
    return a;
  }
  private static String line(InputStream in,int max) throws IOException {
    StringBuilder b=new StringBuilder();
    while(b.length()<=max){
      int v=in.read();if(v<0)throw new EOFException();
      if(v=='\r'){if(in.read()!='\n')throw new Bad(400);return b.toString();}
      if(v<32||v>126)throw new Bad(400);
      b.append((char)v);
    }
    throw new Bad(431);
  }
  private Map<String,String> headers(InputStream in) throws IOException {
    Map<String,String> h=new HashMap<>();int left=16384;
    for(int i=0;i<64;i++){
      String v=line(in,Math.min(left,4096));left-=v.length()+2;if(v.length()==0)break;
      int split=v.indexOf(':');if(split<=0||left<0||i==63)throw new Bad(400);
      String key=v.substring(0,split).toLowerCase(Locale.ROOT);
      if(!key.matches("[a-z0-9-]+")||h.containsKey(key))throw new Bad(400);
      h.put(key,v.substring(split+1).trim());
    }
    if(!("127.0.0.1:"+PORT).equals(h.get("host"))||h.containsKey("origin"))throw new Bad(403);
    if(!MessageDigest.isEqual(credential,utf(h.getOrDefault("authorization",""))))throw new Bad(401);
    if(h.containsKey("expect")||h.containsKey("content-encoding"))throw new Bad(400);
    return h;
  }
  static byte[] body(InputStream in,Map<String,String> h)throws IOException{
    int max=98304;
    if(h.containsKey("transfer-encoding")){
      if(h.containsKey("content-length")||!"chunked".equalsIgnoreCase(h.get("transfer-encoding")))throw new Bad(400);
      ByteArrayOutputStream buf=new ByteArrayOutputStream();
      for(int i=0;i<256;i++){
        String hex=line(in,16);
        if(!hex.matches("[a-fA-F0-9]{1,6}"))throw new Bad(400);
        int n=Integer.parseInt(hex,16);
        if(n>max-buf.size())throw new Bad(413);
        buf.write(take(in,n));if(!line(in,0).isEmpty())throw new Bad(400);
        if(n==0)return buf.toByteArray();
      }
      throw new Bad(413);
    }
    String size=h.get("content-length");
    if(size==null||!size.matches("[0-9]{1,7}"))throw new Bad(411);
    int n=Integer.parseInt(size);if(n<2||n>max)throw new Bad(413);
    return take(in,n);
  }
  private static void write(OutputStream out,String s)throws IOException{
    synchronized(out){out.write(utf(s));out.flush();}
  }
  private void writeLens(OutputStream out,String obj)throws IOException{
    json(out,200,obj);
    try{handler.lensWritten(obj);}catch(RuntimeException ignored){}
  }
  private void movieText(String text,boolean question,boolean append){
    try{handler.movieText(text,question,append);}catch(RuntimeException ignored){}
  }
  private static void json(OutputStream out,int code,String obj)throws IOException{
    write(out,"HTTP/1.1 "+code+(code==200?" OK":" Error")+"\r\nContent-Type: application/json; charset=utf-8\r\nCache-Control: no-store\r\nConnection: close\r\nContent-Length: "+utf(obj).length+"\r\n\r\n"+obj);
  }
  private static void sse(OutputStream out)throws IOException{
    write(out,"HTTP/1.1 200 OK\r\nContent-Type: text/event-stream; charset=utf-8\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n: ready\n\n");
  }
  private static void delta(OutputStream out,String text)throws IOException{
    write(out,"data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":"+JSONObject.quote(text)+"}}]}\n\n");
  }
  // Plain deltas flow in the same native scrolling transcript as the answer.
  // Never put a permanent card or notification above the next turn.
  static String transcript(String question){
    return "你說　"+Taiwan.spoken(question).replaceAll("[\\s　]+"," ").trim()+"\n\n";
  }
  private static void flow(OutputStream out,String text)throws IOException{
    for(int i=0;i<text.length();){
      int end=Math.min(text.length(),i+28);
      if(end<text.length()&&Character.isHighSurrogate(text.charAt(end-1)))end--;
      delta(out,text.substring(i,end));i=end;
    }
  }
  private static void waitForCaption(long until)throws IOException{
    long left=until-System.nanoTime();
    if(until!=0&&left>0)try{TimeUnit.NANOSECONDS.sleep(left);}
    catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException();}
  }
  private void answer(OutputStream out,Reply reply,boolean streamed,boolean check)throws Exception{
    if(check&&"alert".equals(reply.icon))write(out,"event: field.result\ndata: {\"icon\":\"alert\"}\n\n");
    if(!streamed||!reply.icon.isEmpty())flow(out,reply.text);
    if(!check&&reply.listenNext)write(out,"event: spare.action\ndata: {\"type\":\"keep_listening\",\"seconds\":"+handler.listenSeconds()+"}\n\n");
    if(reply.end)write(out,"event: spare.action\ndata: {\"type\":\"end_conversation\"}\n\n");
    write(out,"data: {\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n");
  }
  private Reply awaitRoute(OutputStream out,CompletableFuture<Reply> result)throws Exception{
    long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(70);
    String last="";
    for(;;){
      long left=until-System.nanoTime();
      if(left<=0||closed)throw new TimeoutException();
      try{return result.get(Math.min(left,TimeUnit.SECONDS.toNanos(3)),TimeUnit.NANOSECONDS);}
      catch(TimeoutException waiting){
        String hint=handler.routeProgress();
        if(!hint.isEmpty()&&!hint.equals(last)&&!result.isDone()){
          write(out,"event: spare.action\ndata: {\"type\":\"progress\",\"text\":"+JSONObject.quote(hint)+"}\n\n");
          last=hint;
        }
      }
    }
  }
  private static final class EventStream {
    final Socket socket;
    final BlockingQueue<String> events=new ArrayBlockingQueue<>(3);
    volatile boolean ended;
    EventStream(Socket s){socket=s;}
  }
  private void listen(Socket socket,InputStream in,OutputStream out)throws Exception{
    EventStream me=new EventStream(socket);
    synchronized(this){
      if(closed)return;
      if(channel!=null)channel.socket.close();
      channel=me;
    }
    try{
      sse(out);socket.setSoTimeout(0);
      // A blocking reader detects EOF immediately, without waking once per second.
      workers.execute(()->{
        try{in.read();}catch(IOException ignored){}
        finally{me.ended=true;me.events.offer("");}
      });
      handler.state("live");
      while(channel==me&&!closed&&!me.ended){
        String event=me.events.poll(18,TimeUnit.SECONDS);
        if(channel!=me||closed||me.ended)break;
        if(event==null)write(out,": ping\n\n");
        else{write(out,event);handler.state("event_sent");}
      }
    }finally{
      synchronized(this){if(channel==me){channel=null;if(!closed)handler.state("offline");}}
    }
  }
  // Only for explicit notification mirroring. AI, navigation, captions and notes never call this.
  String sendNotice(String source,String text){
    try{return push("spare.notify",new JSONObject().put("title",Command.clip(source,18)).put("body",Command.clip(text,55)));}
    catch(JSONException e){return "failed";}
  }
  String showAnswer(String text){
    try{return push("spare.say",new JSONObject().put("text",Command.clip(text,180)).put("listen",false));}
    catch(JSONException e){return "failed";}
  }
  // An explicit phone tap or an isolated keyword in opt-in local standby.
  String listenOnGlasses(){
    try{return push("spare.say",new JSONObject().put("text","請說，我在聽。").put("listen",true));}
    catch(JSONException e){return "failed";}
  }
  private synchronized String push(String event,JSONObject data){
    if(!live())return "offline";
    long now=System.nanoTime();
    if(sentAt!=0&&now-sentAt<TimeUnit.SECONDS.toNanos(10))return "wait";
    if(!channel.events.offer("id: "+ids.incrementAndGet()+"\nevent: "+event+"\ndata: "+data+"\n\n"))return "wait";
    sentAt=now;return "queued";
  }
  static String latest(JSONObject req)throws Bad {
    JSONArray a=req.optJSONArray("messages");
    if(a==null||a.length()==0||a.length()>32)throw new Bad(400);
    JSONObject m=a.optJSONObject(a.length()-1);
    if(m==null||!"user".equals(m.optString("role"))||!(m.opt("content") instanceof String))throw new Bad(400);
    String text=Command.clean(m.optString("content"));
    if(text.isEmpty()||text.length()>2000)throw new Bad(400);
    return text;
  }
  private static boolean ordinary(JSONObject req,Map<String,String> h){
    JSONObject extra=req.optJSONObject("spare");
    String purpose=h.getOrDefault("x-spare-purpose","chat");
    if(!purpose.matches("chat|assistant|conversation|voice"))return false;
    return extra==null||extra.optString("purpose","chat").matches("chat|assistant|conversation|voice");
  }
  private NativeSpeech.Result nativeSpeech(String text,JSONObject req,Map<String,String> h)throws JSONException{
    JSONObject meta=req.optJSONObject("spare");
    String header=h.getOrDefault("x-spare-session","").trim();
    String tag=meta==null?"":meta.optString("session","").trim();
    int order=meta==null?0:Math.max(0,meta.optInt("turn",0));
    String key=header.isEmpty()?tag:header;
    if(!header.isEmpty()&&!tag.isEmpty()&&!header.equals(tag))key=header+"\n"+tag;
    String prior="";
    if(key.isEmpty()){
      JSONArray a=req.getJSONArray("messages");
      for(int i=a.length()-2;i>=0;i--){
        JSONObject item=a.optJSONObject(i);
        if(item!=null&&"user".equals(item.optString("role"))){
          prior=Command.clean(item.optString("content",""));break;
        }
      }
    }
    return handler.nativeSpeech(text,key,order,prior);
  }
  // One more utterance can arrive while the native app finishes a rich answer.
  // Keep the second SSE stream alive. If Spare cancels it, never run a stale command.
  private boolean waitTurn(Socket s,InputStream in,OutputStream out)throws InterruptedException,IOException{
    boolean nativeChat="Gemini-Pixel".equals(handler.modelId());
    long until=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(nativeChat?Talk.REPLY_MS+3000:5000);
    long tick=System.nanoTime();
    s.setSoTimeout(18);
    try{
      while(!closed&&System.nanoTime()<until){
        try{in.read();throw new EOFException("client closed or pipelined request");}
        catch(SocketTimeoutException active){/* this stream still has a reader */}
        if(System.nanoTime()-tick>TimeUnit.SECONDS.toNanos(4)){
          write(out,": waiting\n\n");tick=System.nanoTime();
        }
        if(turn.tryAcquire(140,TimeUnit.MILLISECONDS)){
          try{
            try{in.read();throw new EOFException("cancelled");}
            catch(SocketTimeoutException active){return true;}
          }catch(IOException gone){turn.release();throw gone;}
        }
      }
      return false;
    }finally{try{s.setSoTimeout(5500);}catch(SocketException ignored){}}
  }
  private void serve(Socket socket){
    boolean started=false;
    String phase="request";
    try(Socket s=socket){
      s.setSoTimeout(5500);s.setTcpNoDelay(true);
      InputStream in=new BufferedInputStream(s.getInputStream());OutputStream out=s.getOutputStream();
      try{
        String[] first=line(in,512).split(" ");
        if(first.length!=3||!"HTTP/1.1".equals(first[2]))throw new Bad(400);
        phase="headers";
        Map<String,String> h=headers(in);
        phase="route";
        String path=first[1];
        if("GET".equals(first[0])){
          if(path.equals("/v1/spare/agent")||path.equals("/spare/agent")){
            json(out,200,hello(handler.modelId()));handler.state("handshake");return;
          }
          if(path.equals("/v1/spare/events")){started=true;listen(s,in,out);return;}
          if(path.matches("/v1/spare/app/caption/ready/[1-9][0-9]{0,4}")){
            if(!apps.subtitles(h.get("x-spare-app")))throw new Bad(403);
            String key=path.substring(path.lastIndexOf('/')+1);
            phase=readerRoute="caption_check";
            String lang=handler.captionReady(key,handler.readerUnlocked());
            json(out,200,new JSONObject().put("allow",lang.isEmpty()?"0":key).put("lang",lang).put("pack",CaptionWire.FORMAT).put("lanes","2").toString());return;
          }
          if(path.matches("/v1/spare/app/seen/9[89][0-9]{3}")){
            if(!apps.main(h.get("x-spare-app")))throw new Bad(403);
            boolean seen=confirmProjection(path.substring(path.lastIndexOf('/')+1));
            json(out,200,new JSONObject().put("ack",seen?"1":"0").toString());return;
          }
          if(path.matches("/v1/spare/app/seen/[1-9]")){
            if(!apps.reader(h.get("x-spare-app")))throw new Bad(403);
            int index=path.charAt(path.length()-1)-'0';
            readerView=new String[]{"none","idle","reply","problem","no_tag","net","auth","bad","voice","locked"}[index];
            json(out,200,"{\"ack\":\"1\"}");return;
          }
          if(path.matches("/v1/spare/app/ready/[1-9][0-9]{0,4}")){
            if(!apps.reader(h.get("x-spare-app")))throw new Bad(403);
            String key=path.substring(path.lastIndexOf('/')+1);
            LensReader.Turn active=reading;
            boolean ready=handler.readerUnlocked()&&active!=null&&active.allowNext(key)&&active==reading;
            if(ready){readerView="reply";readyCount++;}
            json(out,200,new JSONObject().put("allow",ready?key:"0").toString());return;
          }
          if(path.matches("/v1/spare/app/hud/[1-9][0-9]{0,8}")){
            String caller=h.get("x-spare-app");
            if(!apps.hudAllowed(caller))throw new Bad(403);
            String arg=path.substring(path.lastIndexOf('/')+1);
            boolean nav=Integer.parseInt(arg)%2==0;
            if(nav&&!apps.reader(caller))throw new Bad(403);
            phase=readerRoute="hud";handler.state("reader_page");
            String packet=handler.panel(nav?(Integer.parseInt(arg)%4==2?"progress":"n"):"c");
            if(packet==null)packet=LiveFrame.closed(nav?"導航頁已結束":"錄音已結束並存檔",
              apps.reader(caller)?"雙擊繼續提問":"單擊開始新錄音");
            writeLens(out,flat(packet,arg,true));return;
          }
          boolean front=path.startsWith("/v1/spare/app/front/");
          boolean dense=front||path.startsWith("/v1/spare/app/lines/");
          if(dense||path.startsWith("/v1/spare/app/read/")){
            if(!apps.reader(h.get("x-spare-app")))throw new Bad(403);
            String arg=path.substring(path.lastIndexOf('/')+1);
            if(!path.equals((front?"/v1/spare/app/front/":dense?"/v1/spare/app/lines/":"/v1/spare/app/read/")+arg))throw new Bad(400);
            phase="read";readerRoute=front?"front":dense?"lines":"read";
            if(!arg.matches("[1-9][0-9]{0,8}|1[0-9]{9}"))throw new Bad(400);
            String index=cursor(Integer.toString(Integer.parseInt(arg)%1000000000));
            if(index==null)throw new Bad(400);
            if(front||dense){
              LensReader.Turn owner=reading;
              String raw=front?readFront(index,apps.main(h.get("x-spare-app"))):readTalk(index,true);
              String reply=flat(raw,arg,true);
              writeLens(out,reply);
              if(owner!=null&&owner==reading&&owner.timing==lastTiming)owner.timing.flushed(owner.id,reply);
            }else json(out,200,flat(readTalk(index,false),arg,false));
            return;
          }
          if(path.startsWith("/v1/spare/app/talk/")||path.equals("/v1/spare/app/talk")){
            if(!apps.reader(h.get("x-spare-app")))throw new Bad(403);
            String arg=path.equals("/v1/spare/app/talk")?"":path.substring("/v1/spare/app/talk/".length());
            phase="page";readerRoute="get";
            String cursor=cursor(arg);
            if(cursor==null){
              readerRoute=arg.indexOf('%')>=0?"page_escape":arg.indexOf('?')>=0?"page_query":
                arg.matches("[0-9.]+")?"page_digits":arg.indexOf('-')>=0?"page_negative":"page_format";
              throw new Bad(400);
            }
            readerRoute=arg.equals(cursor)?"page":"page_normalized";
            json(out,200,readTalk(cursor,false));return;
          }
          if(path.matches("/v1/spare/app/turn/[1-9][0-9]{0,5}")){
            String app=handler.lensApp();
            if(app.isEmpty()||!app.equals(h.get("x-spare-app")))throw new Bad(403);
            String tag=path.substring(path.lastIndexOf('/')+1);
            JSONObject step=handler.navigation().put("tag",tag);
            json(out,200,step.toString());
            try{
              String frame=LiveFrame.route(step);
              if(frame!=null)handler.lensWritten(flat(frame,tag,true));
            }catch(Exception ignored){/* The route was already delivered. Capture is best effort. */}
            return;
          }
          throw new Bad(404);
        }
        if(!first[0].equals("POST"))throw new Bad(405);
        if(!h.getOrDefault("content-type","").toLowerCase(Locale.ROOT).startsWith("application/json"))throw new Bad(415);
        phase="body";
        byte[] bytes=body(in,h);
        phase="json";
        JSONObject req=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        if(closed)return;
        if(path.equals("/v1/spare/app/caption/part")||path.equals("/v1/spare/app/caption/end")){
          if(!apps.subtitles(h.get("x-spare-app"))||!apps.subtitles(req.optString("app","")))throw new Bad(403);
          boolean close=path.endsWith("/end");
          if(!(req.opt("arg") instanceof String)||req.has("text"))throw new Bad(400);
          String value=req.getString("arg");
          if(close?!"stop".equals(value):!CaptionWire.valid(value))throw new Bad(400);
          phase=readerRoute="caption";
          if(!handler.readerUnlocked()){
            handler.expirePad(false);json(out,200,flat(lockedPage(),"lock",true));return;
          }
          String frame=handler.caption(close,value);
          writeLens(out,flat(frame,value,true));return;
        }
        if(path.equals("/v1/spare/app/interpret")){
          String caller=h.get("x-spare-app");
          if(!apps.translator(caller)||!req.optString("app","").equals(caller))throw new Bad(403);
          phase=readerRoute="interpret";
          String tag=req.optString("arg","");
          if(!tag.matches("[1-9][0-9]{0,5}")||req.has("text"))throw new Bad(400);
          int packet=Integer.parseInt(tag),langCode=packet/100000,key=packet%100000;
          if(langCode>2||key==0||key==99999)throw new Bad(400);
          if(!handler.readerUnlocked()){handler.expirePad(false);writeLens(out,flat(lockedPage(),tag,true));return;}
          String lang=langCode==1?"ja":langCode==2?"en":"auto";
          writeLens(out,flat(handler.pad("interpret",key,0,lang),tag,true));return;
        }
        if(path.equals("/v1/spare/app/startrec")){
          String caller=h.get("x-spare-app");
          if(!apps.recorder(caller)||!req.optString("app","").equals(caller))throw new Bad(403);
          phase=readerRoute="startrec";
          String tag=req.optString("arg","");
          if(!tag.matches("[1-9][0-9]{0,4}")||"99999".equals(tag)||req.has("text"))throw new Bad(400);
          if(!handler.readerUnlocked()){writeLens(out,flat(lockedPage(),tag,true));return;}
          writeLens(out,flat(handler.pad("startrec",Integer.parseInt(tag),0,""),tag,true));return;
        }
        if(path.matches("/v1/spare/app/(pad|seal|endrec)")){
          String caller=h.get("x-spare-app");
          phase=readerRoute=path.substring(path.lastIndexOf('/')+1);
          boolean allowed="endrec".equals(phase)?apps.recorder(caller):apps.translator(caller);
          if(!allowed||!req.optString("app","").equals(caller))throw new Bad(403);
          String tag=req.optString("arg","");
          writeLens(out,flat(padRequest(req,phase,tag),tag,true));return;
        }
        if(path.matches("/v1/spare/app/(part|finish|discard|commit)")){
          if(!apps.reader(h.get("x-spare-app"))||!req.optString("app","").equals(h.get("x-spare-app")))throw new Bad(403);
          phase=path.substring(path.lastIndexOf('/')+1);readerRoute=phase;
          String cleaned=flat(collect(req,phase),req.optString("arg",""),true);
        if("commit".equals(phase)||"finish".equals(phase))writeLens(out,cleaned);else json(out,200,cleaned);return;
        }
        boolean compact=path.equals("/v1/spare/app/say5");
        if(compact||path.equals("/v1/spare/app/speak")){
          if(!apps.reader(h.get("x-spare-app"))||!req.optString("app","").equals(h.get("x-spare-app")))throw new Bad(403);
          phase="speak";readerRoute=compact?"say5":"speak";
          String result=flat(askTalk(req,compact),req.optString("arg",""),compact);
          if(compact)writeLens(out,result);else json(out,200,result);
          return;
        }
        if(path.equals("/v1/spare/app/talk")){
          if(!apps.reader(h.get("x-spare-app"))||!req.optString("app","").equals(h.get("x-spare-app")))throw new Bad(403);
          phase="voice";readerRoute="voice";
          json(out,200,askTalk(req,false));return;
        }
        if(path.equals("/v1/spare/app/ask")){
          if(!WorkshopApps.allows(handler.legacyApp(),h.get("x-spare-app"))||!WorkshopApps.allows(handler.legacyApp(),req.optString("app","")))throw new Bad(403);
          json(out,200,page(req));return;
        }
        if(h.containsKey("x-spare-app"))throw new Bad(403);
        if(!path.equals("/v1/chat/completions")&&!path.equals("/chat/completions"))throw new Bad(404);
        if(!ordinary(req,h))throw new Bad(403);
        String text=latest(req);
        boolean check="1".equals(h.get("x-field-check"))&&CHECK_TEXT.equals(text);
        started=true;sse(out);
        boolean acquired=turn.tryAcquire(0,TimeUnit.MILLISECONDS);
        if(!acquired&&!check&&waiting.tryAcquire()){
          handler.state("waiting");
          try{acquired=waitTurn(s,in,out);}
          catch(IOException stopped){handler.state("queue_cancelled");return;}
          finally{waiting.release();}
        }
        if(!acquired){
          handler.state("overlap");
          answer(out,Reply.failure("上一句還在處理，請等一下再說。"),false,check);return;
        }
        try{
          // Verify the reply socket after waiting, before executing any phone command.
          write(out,": working\n\n");
          boolean echo=!check&&handler.captions();
          JSONObject meta=req.optJSONObject("spare");
          boolean followUp=echo&&((meta!=null&&meta.optInt("turn",1)>1)||req.getJSONArray("messages").length()>1);
          NativeSpeech.Result phrase=check?NativeSpeech.direct(text):nativeSpeech(text,req,h);
          if(!phrase.notice.isEmpty()){
            // Spare keeps the glasses mic closed until this SSE reply finishes scrolling.
            // Do not prepend a duplicate partial transcript before "接著說。"; the full
            // merged utterance will be echoed once when committed.
            answer(out,phrase.listen?Reply.listen(phrase.notice):new Reply(phrase.notice,"","",true),false,false);
            handler.state(phrase.listen?"phrase_pending":"phrase_stop");return;
          }
          String utterance=phrase.text;
          boolean interpreting=!check&&handler.interpreting();
          if(echo&&!interpreting){
            flow(out,transcript(utterance));
            movieText(Taiwan.spoken(utterance),true,false);
            handler.state(followUp?"caption_next":"caption");
          }
          long until=echo&&!interpreting?System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(Math.min(1800,650+utterance.length()*34L)):0;
          ScheduledFuture<?> ping=heartbeat.scheduleAtFixedRate(()->{
            try{write(out,": ping\n\n");}catch(IOException gone){try{s.close();}catch(IOException ignored){}}
          },6,6,TimeUnit.SECONDS);
          Reply reply;boolean[] emitted={false};
          try{reply=handler.turn(utterance,part->{
            if(closed)throw new IOException();
            if(!emitted[0])waitForCaption(until);
            flow(out,part);
            if(!check&&!interpreting)movieText(part,false,emitted[0]);
            emitted[0]=true;
          },check);
            // The native assistant has no HUD poll. Keep its reply stream
            // open for the preview so "開始步行" works without the phone.
            if(reply.preview!=null){
              waitForCaption(until);flow(out,reply.text+"\n\n");
              if(!check)movieText(reply.text,false,false);
              emitted[0]=false;
              reply=awaitRoute(out,reply.preview);
              if(!handler.readerUnlocked())reply=Reply.failure("請解鎖手機再查看路線。");
            }
          }catch(TimeoutException e){reply=Reply.failure("等待路線逾時。請說「結束導航」後再試。");}
          catch(Exception e){reply=Reply.failure("這次沒有完成，請再說一次。");}
          finally{ping.cancel(false);}
          if(!closed){
            if(!emitted[0])waitForCaption(until);
            answer(out,reply,emitted[0],check);
            if(!check&&!interpreting&&(!emitted[0]||!reply.icon.isEmpty()))movieText(reply.text,false,false);
            if(!check&&readerSlots.availablePermits()==2)reading=null;
            handler.state(check?"checked":"answered");
          }
        }catch(IOException gone){if(!closed)handler.state("peer_closed");}
        finally{turn.release();}
      }catch(Bad e){if(!started){handler.state("reject_"+e.status+(e.status==400?"_"+phase:""));json(out,e.status,"{}");}}
      catch(JSONException e){if(!started){handler.state("reject_400_"+phase);json(out,400,"{}");}}
    }catch(Exception ignored){/* sockets close on normal client cancellation; never log input */}
  }
  static List<String> rows(String text,int width,int maxRows){
    List<String> result=new ArrayList<>();StringBuilder line=new StringBuilder();int count=0;
    for(int i=0;i<text.length()&&result.size()<maxRows;){
      int cp=text.codePointAt(i);i+=Character.charCount(cp);
      int n=cp<128?1:2;
      if(cp==10||cp==13||count+n>2*width||utf(line.toString()+new String(Character.toChars(cp))).length>63){
        if(line.length()>0)result.add(line.toString());line.setLength(0);count=0;
        if(cp==10||cp==13)continue;
      }
      line.appendCodePoint(cp);count+=n;
    }
    if(line.length()>0&&result.size()<maxRows)result.add(line.toString());
    return result;
  }
  private static String lockedPage()throws JSONException{
    return LensReader.notice("lock","請先解鎖 Pixel\n再雙擊提問").toString();
  }
  // Match the seven top-level strings used by the working navigation reader.
  // The echoed ticket lets the lens distinguish new data from cached errors.
  static String flat(String packet,String tag)throws JSONException{return flat(packet,tag,false);}
  static String flat(String packet,String tag,boolean dense)throws JSONException{
    JSONObject f=new JSONObject(packet);
    String info=String.format(Locale.US,"%05d%04d%04d%04d",f.getInt("key"),f.getInt("pg"),f.getInt("end"),f.getInt("ans"));
    String state=f.getString("mode");
    if(dense)info+=state.equals("lock")?"k":state.substring(0,1);
    JSONObject reply=new JSONObject();if(!dense)reply.put("mode",state);
    reply.put("tag",tag).put("info",info);
    JSONArray rows=f.getJSONArray("rows");
    for(int i=0;i<(dense?LensReader.COMPACT_ROWS:LensReader.ROWS);i++){
      String line=rows.optString(i,"");
      reply.put("r"+i,line.isEmpty()?" ":line);
    }
    return reply.toString();
  }
  // Accept only numeric cursors. Some phone bridges escape the dot as %2E.
  // The alternate integer form uses a 1-based offset to keep zero out of the path.
  static String cursor(String arg){
    if(arg.isEmpty()||"0".equals(arg))return "0.0";
    if(arg.length()>30||!arg.matches("(?:[0-9.]|%2[eE]|%3[0-9])+"))return null;
    String s=arg.replaceAll("%2[eE]",".").replaceAll("%3([0-9])","$1");
    if(s.matches("[0-9]{1,5}\\.[0-9]{1,4}")){
      int dot=s.indexOf('.');
      return Integer.parseInt(s.substring(0,dot))+"."+Integer.parseInt(s.substring(dot+1));
    }
    if(s.matches("[1-9][0-9]{0,8}")){
      int n=Integer.parseInt(s)-1;
      if(n==0||n>=10000)return (n/10000)+"."+(n%10000);
    }
    return null;
  }
  // Spare ends an individual utterance on a short silence. Hold its full
  // transcript locally. Only an explicit finish from this lens can run a turn.
  private static final class Draft {
    final String key,app;
    final long translation;
    final int pauseSeconds;
    final long born=System.nanoTime();
    long last=born;
    final ArrayList<String> parts=new ArrayList<>();
    String phrase="";
    Draft(String id,long selection,String source,int pauseSec){key=id;translation=selection;app=source;pauseSeconds=pauseSec;}
    boolean stale(long now){
      return now-last>TimeUnit.SECONDS.toNanos(48)||now-born>TimeUnit.MINUTES.toNanos(4);
    }
    String append(String piece){
      return NativeSpeech.merge(phrase,piece,translation!=0);
    }
    String preview()throws JSONException{int wait=translation==0&&Command.fastAction(phrase)?1:pauseSeconds;return LensReader.partial(key,phrase,parts.size(),wait).toString();}
  }
  private Draft draft;
  private int lastJoinedTicket;
  private synchronized void expireDraft(){
    boolean unlocked=handler.readerUnlocked();
    if(draft!=null&&(draft.stale(System.nanoTime())||!unlocked))draft=null;
    expireProjection(unlocked);
    if(unlocked)repeatSignal();
    handler.expirePad(unlocked);
  }
  private String padRequest(JSONObject req,String action,String tag)throws Exception{
    if(!tag.matches("[1-9][0-9]{0,8}"))throw new Bad(400);
    boolean writing=action.equals("pad");
    // Keep note tickets disjoint from the previous command. Spare can retain
    // the last successful tag when a subsequent voice request times out.
    int packet=Integer.parseInt(tag)-(writing?400000000:0);
    if(packet<1)throw new Bad(400);
    int order=packet/100000,key=packet%100000;
    if(key==0||key==99999||order>1800||writing!=(order>0)||
       (writing?!(req.opt("text") instanceof String):req.has("text")))throw new Bad(400);
    if(!handler.readerUnlocked()){handler.expirePad(false);return lockedPage();}
    String text=writing?Command.clean(req.getString("text")):"";
    if(writing&&(text.isEmpty()||text.length()>2000))throw new Bad(400);
    return handler.pad(action,key,order,text);
  }
  private static String draftError(String text)throws JSONException{
    return LensReader.notice("error",text).toString();
  }
  private synchronized String collect(JSONObject req,String route)throws Exception{
    String arg=req.optString("arg","");
    if(!arg.matches("[1-9][0-9]{0,6}"))throw new Bad(400);
    int token=Integer.parseInt(arg),number=token/100000,id=token%100000;
    if(id==0||id==99999||number>64)throw new Bad(400);
    String key=Integer.toString(id);
    String app=req.getString("app");
    boolean adding=route.equals("part");
    if(adding?!(req.opt("text") instanceof String):req.has("text"))throw new Bad(400);
    if(!handler.readerUnlocked()){draft=null;return lockedPage();}
    expireDraft();
    if(adding)resetProjection();
    if(route.equals("discard")){
      if(draft!=null&&draft.key.equals(key)&&draft.app.equals(app)){draft=null;readerView="paused";handler.cancelDestination();}
      return LensReader.notice("stop","已取消").toString();
    }
    if(!adding){
      if(number==0)throw new Bad(400);
      LensReader.Turn current=reading;
      if(draft==null&&token==lastJoinedTicket&&current!=null&&current.id.equals(key)&&!current.expired())
        return current.view(0,true).toString();
      if(draft==null||!draft.key.equals(key)||!draft.app.equals(app))return draftError("這一句已取消，請重新提問。");
      // The last recognizer result raced with the end-of-speech control.
      // Return that newer draft for one more pause, never cut it off.
      if(number<draft.parts.size())return draft.preview();
      if(number!=draft.parts.size())return draftError("收音不完整，請再試一次。");
      String phrase=draft.phrase;
      long lastPart=draft.last;
      long selection=draft.translation;
      draft=null;
      // An utterance that was reserved for translation must never fall through
      // to a chat, notebook or Android action if the phone cancels mid-sentence.
      if(selection!=0||handler.preparedTranslation()!=0){
        handler.cancelDestination();
        lastJoinedTicket=0;readerView="interpreting";
        if(selection==0||!"commit".equals(route))return LiveFrame.closed("已切換模式","請雙擊後重新說一次");
        return handler.firstTranslation(selection,id,phrase);
      }
      Command instruction=Command.parse(phrase,"繁體中文","walking");
      if("commit".equals(route)&&instruction.kind==Command.Kind.INTERPRET){
        handler.cancelDestination();
        lastJoinedTicket=0;readerView="interpreting";
        return handler.pad("interpret",id,0,instruction.option);
      }
      if("commit".equals(route)&&instruction.kind==Command.Kind.LIVE_NOTE){
        handler.cancelDestination();
        lastJoinedTicket=0;readerView="notebook";
        return handler.pad("begin",id,0,"");
      }
      String result=askTalk(new JSONObject().put("arg",key).put("app",app).put("text",phrase),true,lastPart);
      if(reading!=null&&key.equals(reading.id)){
        lastJoinedTicket=token;if(number>1)joinedCount++;
      }
      return result;
    }
    String part=Command.clean(req.getString("text"));
    if(part.isEmpty())return draftError("沒有聽清楚，請重新提問。");
    if(number==0&&(draft==null||!draft.key.equals(key))){
      if(reading!=null&&reading.id.equals(key)&&!reading.expired())
        return draftError("這一句已送出，請重新提問。");
      draft=new Draft(key,handler.preparedTranslation(),app,handler.pauseSeconds());
    }
    if(draft==null||!draft.key.equals(key)||!draft.app.equals(app))return draftError("這一句已取消，請重新提問。");
    if(number<draft.parts.size()){
      if(draft.parts.get(number).equals(part))return draft.preview();
      return draftError("這一段已經收到，請再試一次。");
    }
    if(number!=draft.parts.size())return draftError("收音不完整，請再試一次。");
    if(draft.translation==0&&Command.parse(part,"繁體中文","walking").kind==Command.Kind.END){
      draft=null;readerView="paused";handler.cancelDestination();
      return LensReader.notice("stop","已暫停聆聽").toString();
    }
    String next=draft.append(part);
    if(next.length()>2000||number>=64){
      draft=null;return draftError("請分次說，每次最多 2000 字。");
    }
    draft.parts.add(part);draft.phrase=next;draft.last=System.nanoTime();
    if(!handler.readerUnlocked()){draft=null;return lockedPage();}
    partCount++;readerView="collecting";
    return draft.preview();
  }
  // Only a newly opened reader or the matching successful tool invocation may
  // enter a live view. Generated model text never selects a panel.
  private synchronized String readFront(String index,boolean field)throws Exception{
    boolean open="0.0".equals(index);
    if(open){
      draft=null;handler.openReader();
      // A failure belongs only to its originating ticket. Reopening the
      // reader must not present the old failure as a new connection error.
      if(reading!=null&&(reading.failed()||reading.transientPrompt()))reading=null;
    }
    LensReader.Turn t=reading;
    String mode=t==null?"":t.panel(index.substring(0,index.indexOf('.')));
    if(open||!mode.isEmpty()){
      String packet=handler.panel(mode);
      if(packet!=null){handler.state("reader_page");return packet;}
    }
    if(field){
      boolean unlocked=handler.readerUnlocked();expireProjection(unlocked);
      if(!unlocked)return lockedPage();
      int cut=index.indexOf('.');
      if(projection!=null&&(open||projection.id.equals(index.substring(0,cut)))){
        String response=projection.view(Integer.parseInt(index.substring(cut+1)),true).toString();
        if(!handler.readerUnlocked()){resetProjection();return lockedPage();}
        if(!fetched){fetched=true;projectionStatus="fetched";handler.state("projection_fetched");}
        handler.state("reader_page");return response;
      }
    }
    return readTalk(index,true);
  }
  private synchronized String readTalk(String arg,boolean dense)throws Exception{
    if(!arg.matches("(0|[1-9][0-9]{0,4})\\.(0|[1-9][0-9]{0,3})"))throw new Bad(400);
    if(!handler.readerUnlocked())return lockedPage();
    String[] parts=arg.split("\\.");
    if("0".equals(parts[0]))draft=null;
    int requested=Integer.parseInt(parts[1]);
    handler.state("reader_page");
    long now=handler.clockMillis();
    LensReader.Turn t=reading;
    if(t!=null&&!t.available(parts[0],now)){reading=null;t=null;}
    if(t==null&&parts[0].equals("0")){
      Talk.Pair prior=handler.lastGlassesReply();
      if(prior!=null&&prior.glasses&&Talk.within24h(prior.at,now)){
        t=new LensReader.Turn("99999",prior.question,false,prior.at);
        t.complete(prior.answer,false);reading=t;
      }
    }
    if(!handler.readerUnlocked())return lockedPage();
    if(t==null||(!"0".equals(parts[0])&&!t.id.equals(parts[0])))
      return LensReader.notice("idle","隨行對話\n雙擊表冠，說出問題").toString();
    if(t.transientPrompt())t.routeProgress(handler.routeProgress());
    return t.view(requested,dense).toString();
  }
  private synchronized String askTalk(JSONObject req,boolean dense)throws Exception{
    return askTalk(req,dense,null);
  }
  private synchronized String askTalk(JSONObject req,boolean dense,Long lastPart)throws Exception{
    String id=req.optString("arg","");
    if(!id.matches("[1-9][0-9]{0,4}")||id.equals("99999")){
      readerRoute=id.isEmpty()?"voice_empty_id":id.startsWith("-")?"voice_negative":id.matches("[0-9]+")?"voice_digits":"voice_format";
      throw new Bad(400);
    }
    if(!(req.opt("text") instanceof String)){readerRoute="voice_missing_text";throw new Bad(400);}
    if(!handler.readerUnlocked())return lockedPage();
    String q=Command.clean(req.getString("text"));
    if(q.isEmpty()||q.length()>2000)return LensReader.notice("error","請再說一次，最多 2000 字。").toString();
    if(dense&&Command.parse(q,"繁體中文","walking").kind==Command.Kind.END){
      handler.cancelDestination();readerView="paused";return LensReader.notice("stop","已暫停聆聽").toString();
    }
    LensReader.Turn old=reading;
    if(old!=null&&!old.expired()&&old.id.equals(id)&&old.prompt.equals(q))return old.view(0,dense).toString();
    if(!readerSlots.tryAcquire())return LensReader.notice("error","已有一句追問，請等它回答。").toString();
    resetProjection();
    LensReader.Turn t=new LensReader.Turn(id,q,dense,handler.clockMillis());
    if(lastPart!=null)t.timing.lastPart(lastPart);
    lastTiming=t.timing;
    readerView="waiting";
    reading=t;handler.state("reader_ask");
    String first=t.view(0,dense).toString();
    pageWorker.execute(()->{
      boolean acquired=false;
      try{
        acquired=turn.tryAcquire(Talk.REPLY_MS+3000,TimeUnit.MILLISECONDS);
        if(!acquired||closed||!handler.readerUnlocked()||t.expired()){
          t.complete("這次沒有送出，請解鎖後再試。",true);return;
        }
        t.timing.begin();
        Reply result=handler.readerTurn(req.getString("app"),q,t.timing.observe(t::delta));
        t.complete(result);
        if(reading==t)handler.state("reader_answer");
      }catch(Exception interrupted){t.complete("這次沒有完成，請再說一次。",true);}
      finally{if(acquired)turn.release();readerSlots.release();}
    });
    return first;
  }
  private static final class Page {
    final String key,input;
    final long expires=System.nanoTime()+TimeUnit.MINUTES.toNanos(3);
    volatile List<String> lines;
    Page(String k,String s){key=k;input=s;}
  }
  // Existing LIFE-OS .ask micro-app polls the same turn four lines at a time.
  private synchronized String page(JSONObject req)throws Exception{
    String arg=req.optString("arg",""),app=req.optString("app","");
    if(!WorkshopApps.allows(handler.legacyApp(),app)||!arg.matches("[1-9][0-9]{0,6}\\.[1-9][0-9]?"))throw new Bad(400);
    String[] parts=arg.split("\\.");String key=app+"#"+parts[0];int index=Integer.parseInt(parts[1]);
    String prompt=Command.clean(req.optString("text",""));
    if(page!=null&&System.nanoTime()>page.expires)page=null;
    if(!prompt.isEmpty()&&(page==null||!page.key.equals(key)||!page.input.equals(prompt))){
      if(index!=1||prompt.length()>2000)throw new Bad(400);
      if(!turn.tryAcquire())throw new Bad(429);
      Page p=new Page(key,prompt);page=p;
      pageWorker.execute(()->{
        try{if(!closed)p.lines=rows(handler.turn(prompt,null,false).text,17,396);}
        catch(Exception e){p.lines=Collections.singletonList("請再說一次。");}
        finally{turn.release();}
      });
    }
    if(page==null||!page.key.equals(key))throw new Bad(404);
    List<String> lines=page.lines;
    int pages=lines==null?1:Math.max(1,(lines.size()+3)/4),start=(Math.min(pages,index)-1)*4;
    JSONArray a=new JSONArray();
    for(int i=0;i<4;i++)a.put(lines!=null&&start+i<lines.size()?lines.get(start+i):"");
    return new JSONObject().put("question",Command.clip(Taiwan.spoken(page.input),15)).put("status",lines==null?"wait":"done")
      .put("pages",pages).put("answer",a).toString();
  }
}
