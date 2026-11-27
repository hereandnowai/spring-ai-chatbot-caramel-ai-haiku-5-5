// @vitest-environment node
import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import process from 'node:process';
import { fileURLToPath } from 'node:url';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';

// The script lives in frontend/scripts; the test runs it with cwd set to frontend/.
const frontendDir = fileURLToPath(new URL('../../', import.meta.url));

let root: string;
let distDir: string;
let srcDir: string;

function runScript() {
  const result = spawnSync(process.execPath, ['scripts/verify-no-secrets.mjs'], {
    cwd: frontendDir,
    encoding: 'utf8',
    env: {
      ...process.env,
      VERIFY_DIST_DIR: distDir,
      VERIFY_SRC_DIR: srcDir,
    },
  });
  return {
    status: result.status,
    output: `${result.stdout}${result.stderr}`,
  };
}

beforeEach(() => {
  root = mkdtempSync(path.join(os.tmpdir(), 'verify-no-secrets-'));
  distDir = path.join(root, 'dist');
  srcDir = path.join(root, 'src');
  mkdirSync(distDir);
  mkdirSync(srcDir);
  writeFileSync(path.join(distDir, 'index.js'), 'console.log("hello");\n');
});

afterEach(() => {
  rmSync(root, { recursive: true, force: true });
});

describe('verify-no-secrets source scan', () => {
  it('fails and names the file when src uses localStorage', () => {
    writeFileSync(path.join(srcDir, 'a.ts'), "localStorage.setItem('token', 'x');\n");
    const { status, output } = runScript();
    expect(status).toBe(1);
    expect(output).toContain('a.ts');
  });

  it('fails when src uses sessionStorage', () => {
    writeFileSync(path.join(srcDir, 'b.tsx'), "sessionStorage.getItem('token');\n");
    const { status, output } = runScript();
    expect(status).toBe(1);
    expect(output).toContain('b.tsx');
  });

  it('passes when the dist and src directories are clean', () => {
    writeFileSync(path.join(srcDir, 'clean.ts'), 'export const value = 1;\n');
    const { status } = runScript();
    expect(status).toBe(0);
  });
});
