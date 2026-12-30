// Local-only onboarding. Node alone can run the lens checks. The optional
// phone checks also need JDK 21 and the same pinned jar as run-phone.ps1.
import {readFileSync, mkdtempSync, rmSync} from 'node:fs';
import {execFileSync} from 'node:child_process';
import {createHash} from 'node:crypto';
import {tmpdir} from 'node:os';
import {delimiter, dirname, join, resolve, basename} from 'node:path';
import {fileURLToPath} from 'node:url';
import assert from 'node:assert/strict';

const root = fileURLToPath(new URL('../', import.meta.url));
const args = process.argv.slice(2);
const spec = JSON.parse(readFileSync(join(root, 'tests/phone-suite.json'), 'utf8'));
const usage = 'node tools/check-handoff.mjs [--phone PATH_TO_JSON_JAR]';
if (args.length && (args.length !== 2 || args[0] !== '--phone' || !args[1])) {
  console.error(usage);
  process.exit(2);
}
const jar = args.length ? resolve(args[1]) : '';
if (jar) {
  const digest = createHash('sha256').update(readFileSync(jar)).digest('hex');
  assert.equal(digest.toUpperCase(), spec.sha256, 'Unexpected org.json jar. See tests/phone-suite.json');
}

function run(binary, ...argv) {
  execFileSync(binary, argv, {cwd: root, stdio: 'inherit', windowsHide: true});
}
function test(script, ...argv) {
  console.log('\n• ' + script + (argv.includes('--field') ? ' (field)' : ''));
  run(process.execPath, 'tests/' + script, ...argv);
}

test('talk-lens.mjs', '--field');
test('talk-lens.mjs');
test('lens.mjs');
test('caption.mjs');
test('dedicated-apps.mjs');
for (const trace of ['beta-40.csv', 'release-36.csv']) {
  console.log('Replaying ' + trace + ' with a fresh lens session.');
  test('lens-continuity.mjs', '--field', 'tests/emulator/' + trace, '720');
}

if (jar) {
  const javaTool = tool => process.env.JAVA_HOME
    ? join(process.env.JAVA_HOME, 'bin', tool + (process.platform === 'win32' ? '.exe' : ''))
    : tool;
  const temp = resolve(tmpdir());
  const classes = mkdtempSync(join(temp, 'suixing-test-'));
  try {
    console.log('\n• JVM fixtures with simulated chat, routing and translation');
    const cp = jar + delimiter + classes;
    const phone = (name, ...argv) => run(javaTool('java'), '-Dfile.encoding=UTF-8',
      '-cp', cp, 'com.dog3c.field.' + name, ...argv);
    run(javaTool('javac'), '-encoding', 'UTF-8', '-cp', jar, '-d', classes, ...spec.sources);
    phone('PhoneTest', 'android/opencc/tw.tsv');
    const pages = join(classes, 'pages.txt');
    phone('LensScenario', pages);
    const read = file => readFileSync(file, 'utf8').replace(/\r\n/g, '\n');
    assert.equal(read(pages), read(join(root, 'tests/geometry/pages.txt')), 'Lens layout changed');
    phone('TransportTest');
    if (process.env.JAVA_HOME) test('wire-interop.mjs', process.env.JAVA_HOME, classes);
    else console.log('Set JAVA_HOME to also run the Java and SpareScript wire comparison.');
  } finally {
    assert.equal(dirname(classes), temp);
    assert.ok(basename(classes).startsWith('suixing-test-'));
    rmSync(classes, {recursive: true, force: true});
  }
}
console.log(jar ? '\nLens and JVM checks passed.' : '\nLens checks passed. JVM checks skipped. ' + usage);
console.log('Replayed two synthetic 720-turn timing files independently. No real account, device or live route was used.');
