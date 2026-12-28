// Make the distributable UTF-8 lookup tables from the existing LIFE-OS OpenCC 1.4.2 data.
// Build input is the vendor-opencc directory in the local live-ai-hud project.
import {readFileSync,writeFileSync,mkdirSync,copyFileSync} from 'node:fs';
import {resolve,join} from 'node:path';
import {createHash} from 'node:crypto';
import {fileURLToPath} from 'node:url';
if(!process.argv[2])throw new Error("Pass the source vendor-opencc directory");
const src=resolve(process.argv[2]),dir=fileURLToPath(new URL('../opencc/',import.meta.url));
mkdirSync(dir,{recursive:true});
const license=join(src,'LICENSE.txt');
if(createHash("sha256").update(readFileSync(license)).digest("hex")!=="b534e465949558eec2597b04f5092b5e161236a68dfbfd04d547592ac3964308")throw new Error("Unexpected dictionary license");
copyFileSync(license,join(dir,'LICENSE.txt'));
function table(name,id){
  const source=readFileSync(join(src,'dict-'+name+'.mjs'),'utf8');
  const data=[...source.matchAll(/export const (\w+) = (\[[\s\S]*?\n\]);/g)].find(m=>!id||m[1]===id);
  if(!data)throw new Error(name);
  return JSON.parse(data[2].replace(/,\s*\]$/,']'));
}
const many=(n,name)=>Array.from({length:n},(_,i)=>table(name+'-'+(i+1))).flat();
const maps=[
  table('normalization'),
  [...many(12,'st-phrases'),...table('st-regional'),...many(2,'st-characters')],
  [...table('tw','TWVariantsPhrases'),...table('tw','TWVariants')],
  table('tw','TWPhrases')
];
const out=[];
for(const [i,entries] of maps.entries()){
  const seen=new Set();
  for(const [key,list] of entries){
    if(seen.has(key))continue;
    seen.add(key);
    const replacement=list.split(' ')[0];
    if(!key||!replacement||/[\r\n\t]/.test(key+replacement))throw new Error('Invalid dictionary entry');
    out.push(i+'\t'+key+'\t'+replacement+'\n');
  }
  console.log("Table",i,seen.size,"keys");
}
writeFileSync(join(dir,'tw.tsv'),out.join(''),'utf8');
