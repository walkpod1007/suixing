// Preserve the pixels of each simulator screenshot and fit a static host's 512 KiB cap.
const { writeFileSync } = require('node:fs');
const { join } = require('node:path');
const sharp = require('sharp');
async function build(){
  let html=(await import('../glasses/lens-preview.mjs')).preview();
  const screenshots=[...new Set(html.match(/data:image\/png;base64,[A-Za-z0-9+/=]{5000,}/g))];
  for(const image of screenshots){
    const input=Buffer.from(image.slice(image.indexOf(',')+1),'base64');
    const output=await sharp(input).webp({lossless:true,effort:5}).toBuffer();
    const rgba=bytes=>sharp(bytes).ensureAlpha().raw().toBuffer();
    if(!(await rgba(input)).equals(await rgba(output)))throw Error('Unexpected pixel change');
    html=html.replaceAll(image,'data:image/webp;base64,'+output.toString('base64'));
  }
  if(Buffer.byteLength(html)>512*1024)throw Error('Preview exceeds host file limit');
  writeFileSync(join(__dirname,'..','web','preview.html'),html);
  console.log('Lens preview built from',screenshots.length,'pixel-verified images');
}
build().catch(error=>{console.error(error);process.exitCode=1;});
