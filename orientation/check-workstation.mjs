#!/usr/bin/env node
// FinFlow workstation check (Orientation, section O.4). Educational simulation: FinFlow moves no real money.
//
//   node orientation/check-workstation.mjs
//
// Reads the version of each tool the labs need and compares it with what the book enforces or was tested with
// (Appendix A). It only runs `--version`-style commands: it installs nothing, changes nothing and never starts
// Docker. Exit code 1 if any required tool fails; warnings do not fail.

import { spawnSync } from 'node:child_process';

const TESTED = {            // Appendix A, A.1 (the versions the labs were run with)
  jdk: ['21.0.12', '25.0.5.1'], node: '24.24.0', npm: '11.21.3', git: '2.55.0', engine: '29.6.2', compose: '5.3.1',
};

function run(cmd, args) {
  const r = spawnSync(cmd, args, { encoding: 'utf8', timeout: 15000, shell: false, windowsHide: true });
  if (r.error) return { ok: false, out: '', why: r.error.code === 'ENOENT' ? 'not found on PATH' : r.error.code || String(r.error) };
  return { ok: r.status === 0, out: `${r.stdout || ''}\n${r.stderr || ''}`, why: r.status === 0 ? '' : `exit ${r.status}` };
}
const nums = (v) => v.split(/[.+]/).map((x) => parseInt(x, 10) || 0);
const cmp = (a, b) => { const x = nums(a), y = nums(b); for (let i = 0; i < Math.max(x.length, y.length); i++) { if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) - (y[i] || 0); } return 0; };
const atLeast = (v, min) => cmp(v, min) >= 0;

const results = [];
const add = (tool, status, version, note, firstNeeded) => results.push({ tool, status, version, note, firstNeeded });

// 1. JDK: Chapter 9's enforcer requires [21,) (§9.5); labs ran on 21.0.12, some also on 25.0.5.1.
{
  const r = run('java', ['-version']);
  const m = r.out.match(/version "([^"]+)"/);
  if (!m) add('JDK', 'FAIL', '-', `java ${r.why || 'printed no version'}; install a JDK 21`, 'Ch 5');
  else {
    const v = m[1];
    if (!atLeast(v, '21')) add('JDK', 'FAIL', v, 'FinFlow needs JDK 21 or later (the Ch 9 enforcer refuses older)', 'Ch 5');
    else if (nums(v)[0] === 21 || nums(v)[0] === 25) add('JDK', 'PASS', v, `tested with ${TESTED.jdk.join(' and ')}`, 'Ch 5');
    else add('JDK', 'WARN', v, `allowed (21 or later) but not tested; the book used ${TESTED.jdk.join(' and ')}`, 'Ch 5');
  }
}

// 2. Node.js: the Angular CLI declares ^22.22.3 || ^24.15.0 || >=26.0.0 (§24.2); every Node lab ran on 24.24.0.
{
  const v = process.versions.node;  // the Node running this script is the one on PATH
  const [maj] = nums(v);
  const allowed = (maj === 22 && atLeast(v, '22.22.3')) || (maj === 24 && atLeast(v, '24.15.0')) || maj >= 26;
  if (!allowed) add('Node.js', 'FAIL', v, 'Angular CLI needs ^22.22.3 || ^24.15.0 || >=26.0.0; install Node.js 24', 'Ch 1');
  else if (maj === 24) add('Node.js', 'PASS', v, `tested with ${TESTED.node}`, 'Ch 1');
  else add('Node.js', 'WARN', v, `allowed by the Angular CLI but not tested; the book used ${TESTED.node}`, 'Ch 1');
}

// 3. npm: comes with Node.js; no minimum is stated in the book.
{
  const r = process.platform === 'win32' ? run('cmd.exe', ['/d', '/s', '/c', 'npm --version']) : run('npm', ['--version']);
  const m = r.out.match(/(\d+\.\d+\.\d+)/);
  if (!r.ok || !m) add('npm', 'FAIL', '-', `npm ${r.why || 'printed no version'}; it comes with Node.js`, 'Ch 1');
  else add('npm', 'PASS', m[1], `tested with ${TESTED.npm}`, 'Ch 1');
}

// 4. Git: Chapter 9 asks for Git 2.x (§9.1 opener); tested with 2.55.0.
{
  const r = run('git', ['--version']);
  const m = r.out.match(/git version (\d+\.\d+\.\d+)/);
  if (!m) add('Git', 'FAIL', '-', `git ${r.why || 'printed no version'}; install Git 2.x`, 'Ch 9');
  else if (nums(m[1])[0] !== 2) add('Git', 'WARN', m[1], 'the book asks for Git 2.x', 'Ch 9');
  else add('Git', 'PASS', m[1], `tested with ${TESTED.git}`, 'Ch 9');
}

// 5. Docker: client, engine and Compose. No minimum is stated; the book ran Engine 29.6.2 and Compose v5.3.1.
{
  const c = run('docker', ['--version']);
  const cm = c.out.match(/version (\d+\.\d+\.\d+)/);
  if (!cm) add('Docker client', 'FAIL', '-', `docker ${c.why || 'printed no version'}; install Docker`, 'Ch 8');
  else {
    add('Docker client', 'PASS', cm[1], 'present', 'Ch 8');
    const e = run('docker', ['version', '--format', '{{.Server.Version}}']);
    const em = e.out.match(/^\s*(\d+\.\d+\.\d+)/m);
    if (!e.ok || !em) add('Docker Engine', 'WARN', '-', 'engine not reachable: start Docker yourself before Chapter 8 (this check never starts it)', 'Ch 8');
    else add('Docker Engine', nums(em[1])[0] === nums(TESTED.engine)[0] ? 'PASS' : 'WARN', em[1], `tested with ${TESTED.engine}`, 'Ch 8');
    const k = run('docker', ['compose', 'version', '--short']);
    const km = k.out.match(/v?(\d+\.\d+\.\d+)/);
    if (!k.ok || !km) add('Docker Compose', 'FAIL', '-', '`docker compose` not available; it is needed from Chapter 8 and for the capstone', 'Ch 8');
    else add('Docker Compose', nums(km[1])[0] === nums(TESTED.compose)[0] ? 'PASS' : 'WARN', km[1], `tested with v${TESTED.compose}`, 'Ch 8');
  }
}

// Maven is not checked: every Java lab uses the Maven Wrapper (./mvnw), which downloads Maven 3.9.16 itself.

const w = (s, n) => String(s).padEnd(n);
console.log('FinFlow workstation check (educational simulation; read-only)\n');
console.log(`${w('Tool', 16)}${w('Status', 8)}${w('Version', 12)}${w('First needed', 14)}Note`);
for (const r of results) console.log(`${w(r.tool, 16)}${w(r.status, 8)}${w(r.version, 12)}${w(r.firstNeeded, 14)}${r.note}`);
const fails = results.filter((r) => r.status === 'FAIL').length, warns = results.filter((r) => r.status === 'WARN').length;
console.log(`\n${fails ? '✘' : '✔'} ${results.length} checks: ${results.length - fails - warns} pass, ${warns} warn, ${fails} fail`);
console.log('Maven: not checked; the labs use ./mvnw, which downloads Maven itself.');
process.exit(fails ? 1 : 0);
