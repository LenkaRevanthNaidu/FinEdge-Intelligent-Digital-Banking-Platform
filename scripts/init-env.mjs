// Creates .env from .env.example with random secrets. Works on Windows, macOS and Linux.
import { randomBytes } from 'node:crypto';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const path = (name) => fileURLToPath(new URL(`../${name}`, import.meta.url));
const secrets = {
  DB_PASSWORD: randomBytes(18).toString('base64url'),
  JWT_SECRET: randomBytes(48).toString('base64'),
  BOOTSTRAP_ADMIN_PASSWORD: `Fe1!${randomBytes(12).toString('base64url')}`,
};

let content = readFileSync(path('.env.example'), 'utf8').replace(/^# Template only.*\r?\n/, '');
for (const [key, value] of Object.entries(secrets)) {
  content = content.replace(new RegExp(`^${key}=.*$`, 'm'), () => `${key}=${value}`);
}

// For KYC documents. Created here, because on Linux Docker would create it for root only.
mkdirSync(path('storage/kyc'), { recursive: true });

try {
  // "wx" fails if the file exists, so existing secrets are never overwritten.
  writeFileSync(path('.env'), content, { flag: 'wx', mode: 0o600 });
  console.log('Created .env. The admin login is in BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD.');
} catch (error) {
  if (error.code !== 'EEXIST') throw error;
  console.error('.env already exists, so nothing was changed.');
  process.exitCode = 1;
}
