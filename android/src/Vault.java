package com.dog3c.field;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Private to this app's UID. No cleartext API key in backups, APK or intent extras. */
final class Vault {
  private static final String ALIAS="field.minimax.v1";
  private static final String ROUTES="field.google.routes.v1";
  private static SharedPreferences store(Context c){return c.getSharedPreferences("vault",0);}
  static boolean present(Context c){return store(c).contains("api");}
  static boolean routesPresent(Context c){return store(c).contains("routes.api");}
  private static KeyStore keystore() throws Exception {
    KeyStore s=KeyStore.getInstance("AndroidKeyStore");s.load(null);return s;
  }
  static synchronized void remove(Context c) throws Exception {
    if(!store(c).edit().remove("api").remove("iv").commit())throw new IllegalStateException();
    keystore().deleteEntry(ALIAS);
  }
  static synchronized void removeRoutes(Context c) throws Exception {
    if(!store(c).edit().remove("routes.api").remove("routes.iv").commit())throw new IllegalStateException();
    keystore().deleteEntry(ROUTES);
  }
  static synchronized void save(Context c,byte[] raw) throws Exception {
    seal(c,raw,ALIAS,"");
  }
  static synchronized void saveRoutes(Context c,byte[] raw) throws Exception {
    if(!new String(raw,StandardCharsets.US_ASCII).matches("AIza[0-9A-Za-z_-]{35}"))throw new IllegalArgumentException();
    seal(c,raw,ROUTES,"routes.");
  }
  private static void seal(Context c,byte[] raw,String alias,String prefix) throws Exception {
    if(raw.length<16||raw.length>1024)throw new IllegalArgumentException();
    for(byte b:raw)if(b<33||b>126)throw new IllegalArgumentException();
    KeyStore s=keystore();
    Key key=s.getKey(alias,null);
    if(key==null){
      KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
      gen.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setKeySize(256)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
      key=gen.generateKey();
    }
    Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.ENCRYPT_MODE,key);
    String sealed=Base64.encodeToString(cipher.doFinal(raw),Base64.NO_WRAP);
    String iv=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP);
    if(!store(c).edit().putString(prefix+"iv",iv).putString(prefix+"api",sealed).commit())throw new IllegalStateException();
  }
  static synchronized String api(Context c) throws Exception {
    return open(c,ALIAS,"");
  }
  static synchronized String routes(Context c) throws Exception {
    return open(c,ROUTES,"routes.");
  }
  private static String open(Context c,String alias,String prefix) throws Exception {
    SharedPreferences s=store(c);
    Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.DECRYPT_MODE,keystore().getKey(alias,null),
      new GCMParameterSpec(128,Base64.decode(s.getString(prefix+"iv",""),Base64.NO_WRAP)));
    byte[] raw=cipher.doFinal(Base64.decode(s.getString(prefix+"api",""),Base64.NO_WRAP));
    try{return new String(raw,StandardCharsets.US_ASCII);}finally{Arrays.fill(raw,(byte)0);}
  }
}
