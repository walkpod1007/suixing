package com.dog3c.field;

import android.content.*;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.*;

/** Publish only our own completed movies. No gallery enumeration or storage grants. */
final class MovieAlbum {
  static final String PATH=Environment.DIRECTORY_MOVIES+"/隨行";
  static boolean supported(){return Build.VERSION.SDK_INT>=29;}
  private static SharedPreferences receipts(Context c){
    return c.getSharedPreferences("album-receipts",Context.MODE_PRIVATE);
  }
  static Uri receipt(Context c,File file){
    String v=receipts(c).getString(file.getName(),"");
    return v.startsWith("content://media/")?Uri.parse(v):null;
  }
  static void forget(Context c,File file){receipts(c).edit().remove(file.getName()).apply();}
  // Check only the specific item we published. A Gallery user can remove a
  // copy or replace it outside the app. Never share a stale, recycled URI.
  static boolean matches(Context c,Uri uri,File file){
    String[] columns={MediaStore.Video.Media.DISPLAY_NAME,MediaStore.Video.Media.SIZE,MediaStore.Video.Media.IS_PENDING};
    try(android.database.Cursor row=c.getContentResolver().query(uri,columns,null,null,null)){
      return row!=null&&row.moveToFirst()&&("Suixing-"+file.getName()).equals(row.getString(0))
        &&file.length()>0&&row.getLong(1)==file.length()&&row.getInt(2)==0;
    }catch(RuntimeException missing){return false;}
  }
  static void copy(Context c,File source,Uri target)throws IOException{
    long count=0;
    try(InputStream in=new BufferedInputStream(new FileInputStream(source));
        OutputStream out=c.getContentResolver().openOutputStream(target,"w")){
      if(out==null)throw new IOException("no destination");
      byte[] buf=new byte[65536];
      for(int n;(n=in.read(buf))!=-1;){out.write(buf,0,n);count+=n;}
      out.flush();
    }
    if(count==0||count!=source.length())throw new IOException("short copy");
  }
  static synchronized Uri publish(Context c,File file){
    if(!supported()||!LensFilm.history(c).contains(file))return null;
    ContentResolver resolver=c.getContentResolver();
    Uri previous=receipt(c,file);
    if(previous!=null){
      if(matches(c,previous,file))return previous;
      forget(c,file);
    }
    Uri target=null;boolean published=false;
    try{
      ContentValues meta=new ContentValues();
      meta.put(MediaStore.Video.Media.DISPLAY_NAME,"Suixing-"+file.getName());
      meta.put(MediaStore.Video.Media.MIME_TYPE,LensFilm.mode(file).mime);
      meta.put(MediaStore.Video.Media.RELATIVE_PATH,PATH);
      meta.put(MediaStore.Video.Media.DATE_TAKEN,file.lastModified());
      meta.put(MediaStore.Video.Media.IS_PENDING,1);
      target=resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),meta);
      if(target==null)return null;
      copy(c,file,target);
      meta.clear();meta.put(MediaStore.Video.Media.IS_PENDING,0);
      if(resolver.update(target,meta,null,null)!=1)return null;
      published=true;
      receipts(c).edit().putString(file.getName(),target.toString()).apply();
      return target;
    }catch(IOException|RuntimeException e){return null;}
    finally{
      if(!published&&target!=null)try{resolver.delete(target,null,null);}catch(RuntimeException ignored){}
    }
  }
}
