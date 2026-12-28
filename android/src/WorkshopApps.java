package com.dog3c.field;

import java.util.HashSet;
import java.util.Set;

/**
 * Immutable, per-link allowlist. No account secrets or automatic enrolment.
 * The main voice assistant works with all entries empty. Changing IDs requires
 * closing the current local server first, including any pending lens pages.
 */
final class WorkshopApps {
  final String field,caption,turn,talk;
  private final Set<String> assigned=new HashSet<>();

  WorkshopApps(String field,String caption,String turn,String talk){
    this.field=check(field);
    this.caption=check(caption);
    this.turn=check(turn);
    this.talk=check(talk);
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
}
