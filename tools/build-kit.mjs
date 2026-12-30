// Rebuild the static, local-only Workshop packager from checked-in source.
import {readFileSync,writeFileSync,readdirSync,lstatSync} from 'node:fs';
import {join,relative,sep} from 'node:path';
import {fileURLToPath} from 'node:url';

const directory = fileURLToPath(new URL('../glasses/',import.meta.url));
const bundle = {};
const accepted = /^(?:app\.json|main\.ss|icon\.png|assets\/[a-z0-9_-]+\.png|scenarios\/[a-z0-9_-]+\.txt)$/i;
for(const app of ['field','translate','record','turn','caption']){
  const folder=join(directory,app);
  const entries={};
  for(const file of readdirSync(folder,{recursive:true}).sort()){
    const path=join(folder,file), key=relative(folder,path).split(sep).join('/');
    if(!accepted.test(key))continue;
    if(!lstatSync(path).isFile())throw Error('Expected source file');
    const data=readFileSync(path);
    if(key==='app.json'){
      const manifest=JSON.parse(data);
      if(manifest.id!=='dev.fixture.'+app)throw Error('Expected a template ID');
      delete manifest.id;
      entries[key]=manifest;
    }else entries[key]=data.toString('base64');
  }
  if(!entries['main.ss']||!entries['app.json']||!entries['icon.png'])throw Error('Incomplete app');
  bundle[app]=entries;
}
writeFileSync(new URL('../web/kit.js',import.meta.url),
  '// Generated with node tools/build-kit.mjs. App code, icons and test scenarios only.\nconst modules = '+JSON.stringify(bundle)+';\n');
