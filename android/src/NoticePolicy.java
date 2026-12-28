package com.dog3c.field;

import java.util.*;
import java.util.regex.Pattern;

/** Selection and display are independent. Only the explicit preview option may use notification text. */
final class NoticePolicy {
  static final String ENABLED="mirrorNotices",SOURCES="noticeSources",PREVIEW="noticePreview";
  static final String GENERIC="有新通知";
  // Android may replace one-time codes with a system privacy message before delivery.
  // Keep those placeholders out of the preview, even for explicitly public sources.
  private static final Pattern PRIVATE=Pattern.compile("(?iu)sensitive notification|content hidden|hidden content|redacted|敏感|隱藏|隐藏|非表示|機密|認証|確認コード|パスワード|驗證|验证|檢核碼|登入|登录|密碼|密码|安全碼|安全码|認證|认证|一次性|otp|2fa|code|passw|pin\\b|sign[ -]?in|verif|\\p{Nd}(?:[\\p{Zs}.-]*\\p{Nd}){3,}|https?://");
  static boolean eligible(boolean enabled,Set<String> selected,String origin,boolean unlocked,
      boolean visible,boolean blocked,boolean occupied){
    return enabled&&unlocked&&visible&&!blocked&&!occupied&&origin!=null&&selected!=null&&selected.contains(origin);
  }
  static String plain(String value,int n){
    if(value==null)return "";
    String s=value.replaceAll("[\\p{Cc}\\p{Cf}]+"," ").replaceAll("\\s+"," ").trim();
    return s.codePointCount(0,s.length())<=n?s:s.substring(0,s.offsetByCodePoints(0,n-1))+"…";
  }
  static String message(boolean preview,String title,String body){
    if(!preview)return GENERIC;
    String who=plain(title,1000),what=plain(body,1000);
    String val=who.isEmpty()?what:what.isEmpty()||who.equals(what)?who:who+"　"+what;
    return val.isEmpty()||PRIVATE.matcher(val).find()?GENERIC:plain(val,54);
  }
}
