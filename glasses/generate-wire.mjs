// Generate only the two marked sections. Re-run with --write when changing
// the vocabulary, then rebuild both targets. This file never calls the phone.
import {words,short,alphabet,reserved,spell} from './english-wire.mjs';
import {readFileSync,writeFileSync} from 'node:fs';
import {strict as assert} from 'node:assert';
assert.equal(new Set(words).size,words.length);
assert.equal(new Set(reserved).size,reserved.length);
const quote=JSON.stringify;
const clauses=(chars,nb)=>{
  const list=[];
  for(let n=0;n<chars.length;n+=nb){
    const test=[...chars.slice(n,n+nb)].map(c=>'c == '+quote(c)).join(' || ');
    list.push('  if ('+test+') { return "~" + c; }');
  }
  return list;
};
function wearable(){
  const out=[
    'var step = 0;',
    'fn word(s,i,n,space,plain) {',
    '  step = n;',
    '  if (sub(s,i+n,1) == " ") { step += 1; return space; }',
    '  return plain;',
    '}'
  ];
  const groups=['abcd','efghi','jklm','nopq','rs','tuvw','xyz','ABCDEF','GHIJKLMNOP','QRSTUVWXYZ'];
  const buckets=[];
  for(let j=0;j<groups.length;j++){
    const letters=[...groups[j]].filter(c=>words.some(w=>w[0]===c));
    if(!letters.length)continue;
    out.push('fn enGroup'+j+'(s,i,c) {');
    for(const c of letters){
      out.push('  if (c == '+quote(c)+') {');
      const candidates=words.filter(w=>w[0]===c).sort((a,b)=>b.length-a.length);
      for(const w of candidates){
        assert(/^[A-Za-z']+$/.test(w));
        const id=words.indexOf(w),n=w.length;
        const tail=w.length<=2&&!reserved.includes(w[0])?w:spell(id,false);
        out.push('    if (sub(s,i,'+n+') == '+quote(w)+') { return word(s,i,'+n+','+quote(spell(id,true))+','+quote(tail)+'); }');
      }
      out.push('    return "";','  }');
    }
    out.push('  return "";','}');
    buckets.push('  if ('+letters.map(c=>'c == '+quote(c)).join(' || ')+') { v = enGroup'+j+'(s,i,c); }');
  }
  out.push('fn english(s,i,c) {','  var v = "";',...buckets,
   '  if (v != "") { return v; }',...clauses(reserved,6),'  return c;','}');
  return out.join('\n');
}
function phone(){
  assert.equal(new Set(alphabet).size,alphabet.length);
  return ['  static final String SHORT='+quote(short)+';',
    '  static final String[] WORDS=('+quote(words.join(' '))+').split(" ");'].join('\n');
}
function merge(filename,code){
  const url=new URL(filename,import.meta.url);
  const original=readFileSync(url,'utf8').replaceAll('\r\n','\n');
  const begin='// begin English tokens',end='// end English tokens';
  const at=original.indexOf(begin),last=original.indexOf(end);
  assert(at>0&&last>at);
  const updated=original.slice(0,at+begin.length)+'\n'+code+'\n'+original.slice(last);
  if(process.argv.includes('--write'))writeFileSync(url,updated);
  else assert.equal(original,updated,'Run node glasses/generate-wire.mjs --write');
}
merge('caption/main.ss',wearable());
merge('../android/src/CaptionWire.java',phone());
console.log('Checked English fragments',words.length);
