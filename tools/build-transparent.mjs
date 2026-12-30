// Build a portable file:// tool, optionally with a synthetic demonstration.
import {readFile, writeFile} from 'node:fs/promises';
import {resolve, extname} from 'node:path';

const [dest, fixture] = process.argv.slice(2);
if (!dest || extname(dest).toLowerCase() !== '.html') {
  throw new Error('node tools/build-transparent.mjs <output.html> [synthetic-alpha.mov]');
}
const source = name => readFile(new URL('../web/' + name, import.meta.url), 'utf8');
let html = await source('transparent.html');
if (fixture) {
  const sample = await readFile(fixture);
  if (sample.length > 2 * 1024 * 1024 || sample.toString('ascii', 4, 12) !== 'ftypqt  ') {
    throw new Error('Use a small synthetic alpha MOV recorded with the test package.');
  }
  if (!html.includes("const demoBase64 = '';")) throw new Error('Missing demo slot.');
  html = html.replace("const demoBase64 = '';", "const demoBase64 = '" + sample.toString('base64') + "';");
}
await writeFile(resolve(dest), html, {flag: 'wx'});
