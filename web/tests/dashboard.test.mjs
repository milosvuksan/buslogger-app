import assert from "node:assert/strict";
import { access, readFile } from "node:fs/promises";
import test from "node:test";

test("dashboard exposes community and personal product surfaces", async () => {
  const source = await readFile(new URL("../app/components/BusPlatform.tsx", import.meta.url), "utf8");
  assert.match(source, /Community dashboard/);
  assert.match(source, /Recently spotted/);
  assert.match(source, /Public accounts/);
  assert.match(source, /Your personal statistics/);
  assert.match(source, /Log bus/);
});

test("project uses the standard self-hosted Next.js runtime", async () => {
  const packageJson = await readFile(new URL("../package.json", import.meta.url), "utf8");
  assert.match(packageJson, /"next": "16\.2\.6"/);
  await assert.rejects(access(new URL("../vite.config.ts", import.meta.url)));
});
