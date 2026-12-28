// Only replaces literal substrings, never selects a translation.
// A word followed by a space can include that space in its symbol.
// The 43 most common such pieces need a single byte, other pieces need two.
// All punctuation or capitals that conflict with framing use a literal escape.
export const words=["the","to","a","of","and","in","you","is","for","I","it","that","on","can","this","we","have","do","are","be","at","with","not","from","me","my","your","there","what","when","where","how","does","please","next","want","like","Can","Where","When","What","How","Could","should","could","will","about","time","just","all","any","an","our","or","later","more","right","left","here","now","go","get","take","same","by","only","down","up","last","us","but","too","need","find","new","near","very","out","some","good","know","has","ask","one","two","three","first","after","before","much","then","around","them","back","over","day","today","help","may","many","why","tell","call","which","again","another","see","really","little","well","morning","evening","because","don't","give","make","come","long","buy","You're","I'm","Let","It's","Please","Do","Are","Is","Hi","Hello","Thank","Thanks","Yes","No","We","You","station","train","bus","ticket","hotel","room","airport","subway","nearest","stop","platform","entrance","exit","leave","arrive","change","far","minute","minutes","hours","hour","car","tonight","tomorrow","direct","line","flight","seat","late","speak","slower","slowly","understand","English","Japanese","say","repeat","sorry","wait","price","cost","pay","card","credit","cash","accept","water","table","food","order","coffee","restaurant","lunch","dinner","eat","menu","book","reservation","number","check","open","closed","close","luggage","baggage","restroom","bathroom","address","street","turn","walk","shop","store","tickets","toilet","map","per","person","soon","taxi","charge","total","way","phone"];
export const short="ABCDEFGHIJKLMNOPQRSTUVWXYZ%&()*+:;<=>[]_`{}";
export const alphabet="abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789!#$%&()*+,-./:;<=>?@[]^_`{";
export const reserved=short+'@#^$|~';
export const spell=(i,space)=>{
  if(space&&i<short.length)return short[i];
  const j=space?i-short.length:i;
  const prefix=(space?'@#':'^$|')[Math.floor(j/alphabet.length)];
  if(prefix===undefined)throw new Error('English codebook exhausted');
  return prefix+alphabet[j%alphabet.length];
};
export function expandEnglish(s){
  let output='';
  for(let i=0;i<s.length;i++){
    const c=s[i];
    if(c==='~'){if(++i===s.length)throw new Error('Missing literal');output+=s[i];continue;}
    let j=short.indexOf(c),space=true;
    if(j===-1){
      const group='@#^$|'.indexOf(c);
      if(group===-1){output+=c;continue;}
      const k=alphabet.indexOf(s[++i]);if(k===-1)throw new Error('Bad suffix');
      space=group<2;
      j=k+(space?short.length+group*alphabet.length:(group-2)*alphabet.length);
    }
    if(j>=words.length)throw new Error('Bad token');
    output+=words[j]+(space?' ':'');
  }
  return output;
}
