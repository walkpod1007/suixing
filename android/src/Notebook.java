package com.dog3c.field;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.security.keystore.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Only this app can access the encrypted notebook. One authenticated block per line or second.
 * Keys never enter the app backup. Deleting one book cascades to its text and audio. */
final class Notebook extends SQLiteOpenHelper {
  static final int TEXT=0,VOICE=1;
  static final int LENS=1,PHONE=2,AUDIO=3;
  private static final String ALIAS="field.capture.1";
  private static Notebook instance;
  static synchronized Notebook get(Context c){
    if(instance==null)instance=new Notebook(c.getApplicationContext());
    return instance;
  }
  private Notebook(Context c){super(c,"field-notes.db",null,1);}
  @Override public void onConfigure(SQLiteDatabase db){db.setForeignKeyConstraintsEnabled(true);}
  @Override public void onCreate(SQLiteDatabase db){
    db.execSQL("CREATE TABLE take (id TEXT PRIMARY KEY, started INTEGER NOT NULL, kind INTEGER NOT NULL, elapsed INTEGER NOT NULL DEFAULT 0, done INTEGER NOT NULL DEFAULT 0)");
    db.execSQL("CREATE TABLE block (owner TEXT NOT NULL REFERENCES take(id) ON DELETE CASCADE,kind INTEGER NOT NULL, seq INTEGER NOT NULL, ms INTEGER NOT NULL, iv BLOB NOT NULL, data BLOB NOT NULL, PRIMARY KEY(owner,kind,seq))");
  }
  @Override public void onUpgrade(SQLiteDatabase db,int old,int next){throw new IllegalStateException("notebook version");}
  private Key cached;
  private synchronized Key key(boolean create)throws Exception{
    if(cached!=null)return cached;
    KeyStore s=KeyStore.getInstance("AndroidKeyStore");s.load(null);
    Key k=s.getKey(ALIAS,null);
    if(k==null&&create){
      if(android.database.DatabaseUtils.queryNumEntries(getReadableDatabase(),"block")!=0)
        throw new GeneralSecurityException("old key missing");
      KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
      g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setKeySize(256)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
      k=g.generateKey();
    }
    if(k==null)throw new GeneralSecurityException("missing key");cached=k;return k;
  }
  static String clock(long ms){
    long sec=Math.max(0,ms/1000);
    if(sec>=3600)return String.format(Locale.US,"%d:%02d:%02d",sec/3600,(sec/60)%60,sec%60);
    return String.format(Locale.US,"%02d:%02d",sec/60,sec%60);
  }
  static final class Book {
    String id;long at,elapsed;int kind,n,seconds;boolean done;String snippet="";
    String source(){return kind==LENS?"眼鏡筆記":kind==PHONE?"手機筆記":"錄音與逐字稿";}
  }
  String begin(int kind)throws Exception{
    if(kind<LENS||kind>AUDIO)throw new IllegalArgumentException();
    key(true);
    String id=UUID.randomUUID().toString();
    ContentValues v=new ContentValues();v.put("id",id);v.put("kind",kind);v.put("started",System.currentTimeMillis());
    getWritableDatabase().insertOrThrow("take",null,v);return id;
  }
  private static byte[] tag(String id,int kind,int seq,long ms){
    return ("1/"+id+"/"+kind+"/"+seq+"/"+ms).getBytes(StandardCharsets.UTF_8);
  }
  void put(String id,int kind,int seq,long ms,byte[] data)throws Exception{
    if(data==null||data.length==0||data.length>512*1024||seq<0||ms<0)throw new IllegalArgumentException();
    Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE,key(false));c.updateAAD(tag(id,kind,seq,ms));
    ContentValues v=new ContentValues();v.put("owner",id);v.put("kind",kind);v.put("seq",seq);v.put("ms",ms);
    v.put("iv",c.getIV());v.put("data",c.doFinal(data));
    SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
    try{
      db.insertOrThrow("block",null,v);
      db.execSQL("UPDATE take SET elapsed=max(elapsed,?) WHERE id=?",new Object[]{ms,id});
      db.setTransactionSuccessful();
    }finally{db.endTransaction();}
  }
  void line(String id,int seq,long ms,String text)throws Exception{
    put(id,TEXT,seq,ms,text.getBytes(StandardCharsets.UTF_8));
  }
  private byte[] read(String id,int kind,Cursor r)throws Exception{
    Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,r.getBlob(2)));
    c.updateAAD(tag(id,kind,r.getInt(0),r.getLong(1)));return c.doFinal(r.getBlob(3));
  }
  void complete(String id,long ms){
    if(id==null)return;SQLiteDatabase db=getWritableDatabase();
    db.execSQL("UPDATE take SET done=1,elapsed=max(elapsed,?) WHERE id=?",new Object[]{ms,id});
    db.delete("take","id=? AND NOT EXISTS (SELECT 1 FROM block WHERE owner=?)",new String[]{id,id});
  }
  boolean erase(String id){
    if(id==null||CaptureService.owns(id)||GlassPad.owns(id))return false;
    return getWritableDatabase().delete("take","id=?",new String[]{id})==1;
  }
  int today(){
    Calendar date=Calendar.getInstance();
    date.set(Calendar.HOUR_OF_DAY,0);date.set(Calendar.MINUTE,0);date.set(Calendar.SECOND,0);date.set(Calendar.MILLISECOND,0);
    return (int)android.database.DatabaseUtils.queryNumEntries(getReadableDatabase(),"take",
      "started>=? AND EXISTS (SELECT 1 FROM block WHERE owner=take.id)",new String[]{Long.toString(date.getTimeInMillis())});
  }
  List<Book> list(int offset)throws Exception{
    List<Book> all=new ArrayList<>();SQLiteDatabase db=getReadableDatabase();
    try(Cursor r=db.rawQuery("SELECT id,started,kind,elapsed,done,(SELECT count(1) FROM block WHERE owner=id AND kind=0),"+
        "(SELECT count(1) FROM block WHERE owner=id AND kind=1) FROM take WHERE EXISTS(SELECT 1 FROM block WHERE owner=id) ORDER BY started DESC,id DESC LIMIT 12 OFFSET ?",
        new String[]{Integer.toString(Math.max(0,offset))})){
      while(r.moveToNext()){
        Book b=new Book();b.id=r.getString(0);b.at=r.getLong(1);b.kind=r.getInt(2);b.elapsed=r.getLong(3);
        b.done=r.getInt(4)!=0;b.n=r.getInt(5);b.seconds=r.getInt(6);
        if(b.n>0){
          try(Cursor line=db.rawQuery("SELECT seq,ms,iv,data FROM block WHERE owner=? AND kind=0 ORDER BY seq LIMIT 1",new String[]{b.id})){
            if(line.moveToFirst())b.snippet=Command.clip(new String(read(b.id,TEXT,line),StandardCharsets.UTF_8),80);
          }
        }
        all.add(b);
      }
    }
    return all;
  }
  String contents(String id)throws Exception{
    StringBuilder out=new StringBuilder();
    try(Cursor r=getReadableDatabase().rawQuery("SELECT seq,ms,iv,data FROM block WHERE owner=? AND kind=0 ORDER BY seq",new String[]{id})){
      while(r.moveToNext()){
        if(out.length()>0)out.append('\n');
        out.append(clock(r.getLong(1))).append("   ").append(new String(read(id,TEXT,r),StandardCharsets.UTF_8));
      }
    }
    return out.toString();
  }
  byte[] sound(String id,int i)throws Exception{
    try(Cursor r=getReadableDatabase().rawQuery("SELECT seq,ms,iv,data FROM block WHERE owner=? AND kind=1 AND seq=?",new String[]{id,Integer.toString(i)})){
      return r.moveToFirst()?read(id,VOICE,r):null;
    }
  }
}
