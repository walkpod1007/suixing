package com.dog3c.field;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.security.keystore.*;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Seven-day rolling archive for Field's own questions. No microphone, location or other chat scraping. */
final class TalkStore extends SQLiteOpenHelper {
  static final String ALIAS="field.dialogues.v1";
  static final int CHAT=1, HANDOFF=2, EMPTY=3, OPENED=4;
  static final String NAME="field-talk.db";
  private static TalkStore instance;
  private long generation;
  private TalkStore(Context c){super(c.getApplicationContext(),NAME,null,1);}
  static synchronized TalkStore get(Context c){
    if(instance==null)instance=new TalkStore(c);return instance;
  }
  @Override public void onCreate(SQLiteDatabase db){
    db.execSQL("CREATE TABLE entries (id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER NOT NULL, kind INTEGER NOT NULL, units INTEGER NOT NULL, iv BLOB, content BLOB)");
    db.execSQL("CREATE INDEX age ON entries(at)");
  }
  @Override public void onUpgrade(SQLiteDatabase db,int from,int to){throw new IllegalStateException("unsupported archive");}
  static final class Snapshot {
    final long version;
    final Talk.Plan plan;
    Snapshot(long version,Talk.Plan plan){this.version=version;this.plan=plan;}
  }
  static final class Page {
    final List<Talk.Pair> rows=new ArrayList<>();
    long nextId,units;
    int count;
    boolean pending;
  }
  private KeyStore store()throws Exception{
    KeyStore s=KeyStore.getInstance("AndroidKeyStore");s.load(null);return s;
  }
  private Key getKey(boolean create)throws Exception{
    Key k=store().getKey(ALIAS,null);
    if(k==null&&create){
      KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
      g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setKeySize(256)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
      k=g.generateKey();
    }
    if(k==null)throw new IllegalStateException("history key unavailable");
    return k;
  }
  private static byte[] tag(long at,int kind,int units){
    return ("field-talk-v1/"+at+"/"+kind+"/"+units).getBytes(StandardCharsets.US_ASCII);
  }
  private static Talk.Pair read(Cursor c,Key key)throws Exception{
    long when=c.getLong(1);int kind=c.getInt(2),units=c.getInt(3);
    Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,c.getBlob(4)));
    cipher.updateAAD(tag(when,kind,units));
    byte[] bytes=cipher.doFinal(c.getBlob(5));
    try{return Talk.Pair.unpack(when,bytes);}finally{Arrays.fill(bytes,(byte)0);}
  }
  synchronized void prune(long now){
    getWritableDatabase().delete("entries","at<=?",new String[]{Long.toString(now-Talk.KEEP_MS)});
  }
  private long scalar(String sql){
    try(Cursor c=getReadableDatabase().rawQuery(sql,null)){return c.moveToNext()?c.getLong(0):0;}
  }
  private long estimate(){
    return scalar("SELECT COALESCE(SUM(units),0) FROM entries WHERE id > (SELECT COALESCE(MAX(id),0) FROM entries WHERE kind<>1)");
  }
  private boolean pending(){
    return scalar("SELECT kind FROM entries ORDER BY id DESC LIMIT 1")==HANDOFF;
  }
  /** Only a bounded set of matching, still-live rows is decrypted, never Gemini's own archive. */
  synchronized Snapshot begin(String question,long now)throws Exception{
    prune(now);
    List<Talk.Pair> pairs=new ArrayList<>();
    String sql="SELECT id,at,kind,units,iv,content FROM entries WHERE kind=1 AND at<=? AND id>(SELECT COALESCE(MAX(id),0) FROM entries WHERE kind=3) ORDER BY id DESC LIMIT 16";
    try(Cursor c=getReadableDatabase().rawQuery(sql,new String[]{Long.toString(now)})){
      Key key=null;
      while(c.moveToNext()){
        if(key==null)key=getKey(false);
        pairs.add(read(c,key));
      }
    }
    Collections.reverse(pairs);
    return new Snapshot(generation,new Talk.Plan(pairs,estimate(),question,pending(),now));
  }
  // A phone-only answer must never appear on the glasses. Check the current part
  // only, including if the most recent question was typed on the handset.
  synchronized Talk.Pair lastGlasses(long now)throws Exception{
    prune(now);
    String sql="SELECT id,at,kind,units,iv,content FROM entries WHERE kind=1 AND at<=? AND id>(SELECT COALESCE(MAX(id),0) FROM entries WHERE kind<>1) ORDER BY id DESC LIMIT 16";
    try(Cursor c=getReadableDatabase().rawQuery(sql,new String[]{Long.toString(now)})){
      Key key=null;String day=Talk.day(now);
      while(c.moveToNext()){
        if(!day.equals(Talk.day(c.getLong(1))))break;
        if(key==null)key=getKey(false);
        Talk.Pair p=read(c,key);
        if(p.glasses)return p;
      }
    }
    return null;
  }
  private void mark(SQLiteDatabase db,int kind,long now){
    ContentValues v=new ContentValues();v.put("at",now);v.put("kind",kind);v.put("units",0);
    db.insertOrThrow("entries",null,v);
  }
  synchronized void separate(boolean carry,long now){
    prune(now);
    mark(getWritableDatabase(),carry?HANDOFF:EMPTY,now);generation++;
  }
  // A translation or an interrupted response can be the first submission on
  // a new part. Record the boundary without archiving a question or an answer.
  synchronized void acknowledgeOpening(Snapshot s,long now){
    if(!valid(s)||!(s.plan.manual||s.plan.rollover||s.plan.newDay))return;
    mark(getWritableDatabase(),OPENED,now);generation++;
  }
  synchronized boolean valid(Snapshot s){return s!=null&&s.version==generation;}
  /** Never re-insert a previously pending turn after erase or a new-conversation boundary. */
  synchronized boolean save(Snapshot s,Talk.Pair pair,String sent,boolean opened)throws Exception{
    if(!valid(s)||pair.question.isEmpty()||pair.answer.isEmpty())return false;
    if(pair.at<=System.currentTimeMillis()-Talk.KEEP_MS)return false;
    int cost=Talk.estimate(sent)+Talk.estimate(pair.answer);
    byte[] clear=pair.pack();
    ContentValues row=new ContentValues();
    try{
      Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE,getKey(true));
      cipher.updateAAD(tag(pair.at,CHAT,cost));
      row.put("at",pair.at);row.put("kind",CHAT);row.put("units",cost);
      row.put("iv",cipher.getIV());row.put("content",cipher.doFinal(clear));
    }finally{Arrays.fill(clear,(byte)0);}
    SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
    try{
      if(s.plan.newDay||s.plan.rollover||opened&&!s.plan.fresh())mark(db,OPENED,pair.at);
      db.insertOrThrow("entries",null,row);db.setTransactionSuccessful();generation++;return true;
    }finally{db.endTransaction();}
  }
  synchronized Page page(long before,long now)throws Exception{
    prune(now);
    Page page=new Page();page.count=(int)scalar("SELECT COUNT(*) FROM entries WHERE kind=1");
    page.units=estimate();page.pending=pending();
    String sql="SELECT id,at,kind,units,iv,content FROM entries WHERE kind=1 AND id<? AND at<=? ORDER BY id DESC LIMIT 16";
    try(Cursor c=getReadableDatabase().rawQuery(sql,new String[]{Long.toString(before),Long.toString(now)})){
      Key key=null;long last=0;
      while(c.moveToNext()){
        if(page.rows.size()==15){page.nextId=last;break;}
        if(key==null)key=getKey(false);
        page.rows.add(read(c,key));last=c.getLong(0);
      }
    }
    return page;
  }
  synchronized void clear()throws Exception{
    generation++;getWritableDatabase().delete("entries",null,null);
    store().deleteEntry(ALIAS);
  }
}
