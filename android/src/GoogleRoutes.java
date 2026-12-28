package com.dog3c.field;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** HTTPS only. Never write URLs with keys, route geometry, addresses or API response bodies to logs. */
final class GoogleRoutes {
  static final String URL_V2="https://routes.googleapis.com/directions/v2:computeRoutes";
  static final String MASK="routes.distanceMeters,routes.duration,routes.warnings,routes.legs.steps.distanceMeters,"+
    "routes.legs.steps.navigationInstruction,routes.legs.steps.polyline.encodedPolyline,geocodingResults.destination.partialMatch";
  private volatile HttpsURLConnection current;
  private volatile boolean stopped;
  static final class Problem extends Exception {
    final String code;
    Problem(String id,String message){super(message);code=id;}
  }
  void cancel(){stopped=true;HttpsURLConnection c=current;if(c!=null)c.disconnect();}
  @SuppressWarnings("deprecation")
  private static String cert(Context c)throws Exception{
    PackageManager pm=c.getPackageManager();
    Signature[] signers;
    if(Build.VERSION.SDK_INT>=28){
      PackageInfo info=pm.getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
      signers=info.signingInfo.getApkContentsSigners();
    }else signers=pm.getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNATURES).signatures;
    if(signers==null||signers.length!=1)throw new IOException("signer");
    // This is Google's Android application identity header, not a secret.
    byte[] hash=MessageDigest.getInstance("SHA-1").digest(signers[0].toByteArray());
    StringBuilder hex=new StringBuilder(40);
    for(byte b:hash)hex.append(String.format(Locale.ROOT,"%02X",b&255));
    return hex.toString();
  }
  private static JSONObject response(InputStream input)throws Exception{
    if(input==null)return new JSONObject();
    try(InputStream in=input;ByteArrayOutputStream body=new ByteArrayOutputStream()){
      byte[] buf=new byte[8192];int n;
      while((n=in.read(buf))!=-1){
        if(n+body.size()>1048576)throw new Problem("too_large","步行路線太長，請分段規劃。");
        body.write(buf,0,n);
      }
      return new JSONObject(body.toString("UTF-8"));
    }
  }
  WalkRoute plan(Context context,WalkRoute.Point from,String destination)throws Problem{
    if(!Vault.routesPresent(context))throw new Problem("no_key","請先設定 Google Routes API 金鑰。");
    HttpsURLConnection conn=null;
    try{
      byte[] body=WalkRoute.query(from,destination).toString().getBytes(StandardCharsets.UTF_8);
      conn=(HttpsURLConnection)new URL(URL_V2).openConnection();
      conn.setConnectTimeout(7000);conn.setReadTimeout(13500);conn.setRequestMethod("POST");
      conn.setUseCaches(false);conn.setInstanceFollowRedirects(false);
      conn.setRequestProperty("Content-Type","application/json; charset=utf-8");
      conn.setRequestProperty("Accept","application/json");
      conn.setRequestProperty("Cache-Control","no-store");
      conn.setRequestProperty("X-Goog-Api-Key",Vault.routes(context));
      conn.setRequestProperty("X-Android-Package",context.getPackageName());
      conn.setRequestProperty("X-Android-Cert",cert(context));
      conn.setRequestProperty("X-Goog-FieldMask",MASK);
      conn.setDoOutput(true);conn.setFixedLengthStreamingMode(body.length);
      current=conn;
      if(stopped)throw new InterruptedIOException();
      try(OutputStream out=conn.getOutputStream()){out.write(body);}
      int status=conn.getResponseCode();
      if(status!=200){
        String reason="";
        try{
          JSONObject err=response(conn.getErrorStream()).optJSONObject("error");
          JSONArray details=err==null?null:err.optJSONArray("details");
          if(details!=null)for(int i=0;i<details.length();i++){
            String why=details.getJSONObject(i).optString("reason","");
            if(why.matches("API_KEY_ANDROID_APP_BLOCKED|API_KEY_SERVICE_BLOCKED|API_KEY_INVALID|SERVICE_DISABLED|BILLING_DISABLED|RATE_LIMIT_EXCEEDED"))reason="_"+why;
          }
        }catch(Exception ignored){}
        throw new Problem("http_"+status+reason,status==403?"Google 拒絕此 App 的路線請求，請檢查金鑰限制。":
          status==429?"Google 路線額度或要求次數已達上限。":status==400?"無法規劃，請確認目的地後重試。":"Google 路線暫時無法使用。");
      }
      JSONObject json=response(conn.getInputStream());
      JSONObject geo=json.optJSONObject("geocodingResults");
      JSONObject match=geo==null?null:geo.optJSONObject("destination");
      if(match!=null&&match.optBoolean("partialMatch"))throw new Problem("partial","地點只符合部分名稱，請補上縣市或完整地址。");
      if(stopped)throw new InterruptedIOException();
      WalkRoute plan=WalkRoute.parse(json);
      if(plan.first.meters(from)>90)throw new Problem("not_near","步行起點離定位太遠，請移到可通行道路後重算。");
      return plan;
    }catch(Problem e){throw e;}
    catch(SocketTimeoutException e){throw new Problem("timeout","規劃逾時，請確認網路後重試。");}
    catch(IOException e){throw new Problem(stopped?"cancelled":"network",stopped?"已停止規劃。":"無法連線至 Google，請確認手機網路。");}
    catch(JSONException|IllegalArgumentException e){throw new Problem("no_route","找不到完整步行路線，請確認目的地或改用 Google 地圖。");}
    catch(Exception e){throw new Problem("local","無法讀取路線，請檢查金鑰和連線。");}
    finally{current=null;if(conn!=null)conn.disconnect();}
  }
}
