// Draw the same original monochrome symbols for Spare (8-bit) and the Android preview.
const fs=require('node:fs'),path=require('node:path'),sharp=require('sharp');
const root=path.resolve(__dirname,'../..');
const res=path.join(root,'android/res/drawable-nodpi'),lens=path.join(root,'glasses/turn');
for(const dir of [res,path.join(lens,'assets')])fs.mkdirSync(dir,{recursive:true});
const white='#fff',muted='#949494';
const line=(p,w=17,stroke=white)=>'<path fill="none" d="'+p+'" stroke="'+stroke+'" stroke-width="'+w+'" stroke-linecap="round" stroke-linejoin="round"/>';
const fill=(p,color=white)=>'<path d="'+p+'" fill="'+color+'"/>';
const circle=(x,y,r,stroke=white,w=7)=>'<circle cx="'+x+'" cy="'+y+'" r="'+r+'" fill="none" stroke="'+stroke+'" stroke-width="'+w+'"/>';
const flip=body=>'<g transform="translate(128 0) scale(-1 1)">'+body+'</g>';
const right=line("M25 111V72Q25 42 55 42H89",19)+fill("M75 7L121 42 75 77Z");
const slight=line("M31 112V84Q31 72 41 62L86 29",18)+fill("M61 16L119 7 103 64Z");
const icons={
  pause:circle(64,64,46,muted,4)+fill("M35 94L56 51 95 30 76 73Z")+fill("M44 85L60 60 69 69Z","#151515"),
  straight:line("M64 111V43",21)+fill("M25 55L64 5 103 55Z"),
  left:flip(right),right,
  stayleft:flip(slight),stayright:slight,
  uturn:line("M99 111V53A33 33 0 0 0 33 53V67",17)+fill("M3 59H63L33 99Z"),
  circle:circle(64,56,35,white,12)+line("M64 93V116",13)+line("M64 4V19M9 56H25M103 56H119",8,muted),
  pin:fill("M64 119C49 99 19 72 19 49A45 45 0 0 1 109 49C109 72 79 99 64 119Z")+circle(64,49,14,"#000",13)
};
async function render(body,size){
  let svg='<svg xmlns="http://www.w3.org/2000/svg" width="'+size+'" height="'+size+'" viewBox="0 0 128 128"><rect width="128" height="128" fill="black"/>'+body+'</svg>';
  return sharp(Buffer.from(svg)).removeAlpha().toColourspace('b-w').png({compressionLevel:9}).toBuffer();
}
(async()=>{
  // Spare packs two pixels per byte. Budget the 32 KiB for all images and the program.
  const lensSize={pause:44,straight:76,left:88,right:88,stayleft:72,stayright:72,uturn:72,circle:50,pin:52};
  for(const [name,body] of Object.entries(icons)){
    const png=await render(body,128);
    fs.writeFileSync(path.join(res,'hud_'+name+'.png'),png);
    fs.writeFileSync(path.join(lens,'assets',name+'.png'),await render(body,lensSize[name]));
  }
  fs.writeFileSync(path.join(lens,'icon.png'),await render(right,44));
})();
