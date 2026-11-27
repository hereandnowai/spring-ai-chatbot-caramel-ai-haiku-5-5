#!/usr/bin/env node
// Fails if the built frontend contains the provider key or a key-shaped string (Constitution II).
// Run after `npm run build`. The real key is never in this repository, so a clean build passes.
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { extname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

// VERIFY_DIST_DIR and VERIFY_SRC_DIR let tests point the scan at temporary directories.
const DIST = process.env.VERIFY_DIST_DIR
  ? resolve(process.env.VERIFY_DIST_DIR)
  : fileURLToPath(new URL('../dist/', import.meta.url));
const SRC = process.env.VERIFY_SRC_DIR
  ? resolve(process.env.VERIFY_SRC_DIR)
  : fileURLToPath(new URL('../src/', import.meta.url));
// Constitution VI: the browser must not hold credentials. Source files may not use web storage.
const SOURCE_EXTENSIONS = new Set(['.ts', '.tsx', '.js', '.jsx']);
const WEB_STORAGE = /\b(localStorage|sessionStorage)\b/;
const FORBIDDEN = [
  { label: 'variable name GOOGLE_API_KEY', pattern: /GOOGLE_API_KEY/ },
  // Google API keys start with "AIza" followed by 35 URL-safe characters.
  { label: 'Google API key shape', pattern: /AIza[0-9A-Za-z_-]{35}/ },
];
// If the real key is provided in the environment, it must not appear in the bundle either.
const liveKey = process.env.GOOGLE_API_KEY;

function* files(dir) {
  for (const name of readdirSync(dir)) {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) {
      yield* files(path);
    } else {
      yield path;
    }
  }
}

function requireDirectory(dir, hint) {
  let stat;
  try {
    stat = statSync(dir);
  } catch {
    console.error(`verify-no-secrets: ${dir} not found. ${hint}`);
    process.exit(2);
  }
  if (!stat.isDirectory()) {
    console.error(`verify-no-secrets: ${dir} is not a directory.`);
    process.exit(2);
  }
}

requireDirectory(DIST, 'Run "npm run build" first.');
requireDirectory(SRC, 'Set VERIFY_SRC_DIR or run from the frontend directory.');

const findings = [];
for (const file of files(SRC)) {
  if (!SOURCE_EXTENSIONS.has(extname(file))) {
    continue;
  }
  if (WEB_STORAGE.test(readFileSync(file, 'utf8'))) {
    findings.push(`${file}: uses localStorage or sessionStorage (Constitution VI)`);
  }
}

for (const file of files(DIST)) {
  const text = readFileSync(file, 'utf8');
  for (const { label, pattern } of FORBIDDEN) {
    if (pattern.test(text)) {
      findings.push(`${file}: ${label}`);
    }
  }
  if (liveKey && liveKey.length > 0 && text.includes(liveKey)) {
    findings.push(`${file}: the configured GOOGLE_API_KEY value`);
  }
}

if (findings.length > 0) {
  console.error('verify-no-secrets: FAILED');
  for (const finding of findings) {
    console.error(`  ${finding}`);
  }
  process.exit(1);
}
console.log('verify-no-secrets: OK (no provider key or key-shaped string in frontend/dist)');
