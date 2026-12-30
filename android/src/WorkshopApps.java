package com.dog3c.field;

import java.util.HashSet;
import java.util.Set;

/**
 * Immutable, per-link allowlist. No account secrets or automatic enrolment.
 * Supports full-screen field, standalone translate (instant bilingual subtitles),
 * standalone record (instant continuous recorder), standalone turn, caption, and legacy talk.
 */
final class WorkshopApps {
  final String field,caption,turn,talk,translate,record;
  private final Set<String> assigned=new HashSet<>();

  WorkshopApps(String field,String caption,String turn,String talk){
    this(field,caption,turn,talk,"","");
  }

  WorkshopApps(String field,String caption,String turn,String talk,String translate,String record){
    this.field=check(field);
    this.caption=check(caption);
    this.turn=check(turn);
    this.talk=check(talk);
    this.translate=check(translate);
    this.record=check(record);
  }

  private String check(String value){
    if(value==null)throw new IllegalArgumentException("missing value");
    String id=value.trim();
    if(id.isEmpty())return "";
    if(id.length()>96||!id.matches("[a-zA-Z][a-zA-Z0-9_-]*(\\.[a-zA-Z0-9_-]+)+")
       ||id.startsWith("dev.example.")||!assigned.add(id))
      throw new IllegalArgumentException("invalid or duplicate app ID");
    return id;
  }
  static boolean allows(String want,String actual){
    return !want.isEmpty()&&want.equals(actual);
  }
  boolean main(String app){return allows(field,app);}
  boolean reader(String app){return main(app)||allows(talk,app);}
  boolean subtitles(String app){return allows(caption,app);}
  boolean translator(String app){return allows(translate,app)||reader(app);}
  boolean recorder(String app){return allows(record,app)||reader(app);}
  boolean hudAllowed(String app){return reader(app)||allows(record,app);}
}
