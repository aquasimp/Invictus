import fs from 'node:fs';
const assets={'/invictus-preview.jpg':fs.readFileSync('preview.jpg','base64')};
for(const file of fs.readdirSync('public',{recursive:true})){
 if(!fs.statSync('public/'+file).isFile())continue;
 const binary=/\.(woff2|jpg|png|webp)$/.test(file);
 assets['/'+file.replaceAll('\\','/')]=fs.readFileSync('public/'+file,binary?'base64':'utf8');
}
fs.mkdirSync('dist/server',{recursive:true});
fs.writeFileSync('dist/server/index.js','const assets='+JSON.stringify(assets)+';\n'+fs.readFileSync('worker.mjs','utf8'));
