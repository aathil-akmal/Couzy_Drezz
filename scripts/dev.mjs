#!/usr/bin/env node
/**
 * Couzy Drezz — single command local development start.
 *
 *   node scripts/dev.mjs            starts MySQL (Docker Compose), backend, frontend
 *   node scripts/dev.mjs --skip-db  reuses an existing database (skips Compose)
 *   node scripts/dev.mjs --env-file <path>
 *                                   reads an alternate env file instead of root .env
 *
 * Reads the git-ignored root .env (or --env-file) and passes it to the backend.
 * Never prints values, so credentials cannot leak into logs.
 */
import { spawn, spawnSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const rootDir = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const backendDir = resolve(rootDir, 'backend');
const frontendDir = resolve(rootDir, 'frontend');
const isWindows = process.platform === 'win32';
const args = process.argv.slice(2);
const skipDatabase = args.includes('--skip-db');

function optionValue(name) {
  const prefix = `${name}=`;
  const inline = args.find((arg) => arg.startsWith(prefix));
  if (inline) {
    const value = inline.slice(prefix.length);
    if (!value) {
      fail(`Missing path after ${name}.`);
    }
    return value;
  }
  const index = args.indexOf(name);
  if (index >= 0) {
    const value = args[index + 1];
    if (!value || value.startsWith('--')) {
      fail(`Missing path after ${name}.`);
    }
    return value;
  }
  return null;
}

function fail(message) {
  console.error(`\n[dev] ${message}`);
  process.exit(1);
}

function parseEnvFile(path) {
  const values = {};
  for (const rawLine of readFileSync(path, 'utf8').split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line || line.startsWith('#')) continue;
    const separator = line.indexOf('=');
    if (separator < 1) continue;
    const key = line.slice(0, separator).trim();
    let value = line.slice(separator + 1).trim();
    if (
      (value.startsWith('"') && value.endsWith('"')) ||
      (value.startsWith("'") && value.endsWith("'"))
    ) {
      value = value.slice(1, -1);
    }
    values[key] = value;
  }
  return values;
}

const envFileOption = optionValue('--env-file');
const envFilePath = envFileOption
  ? resolve(process.cwd(), envFileOption)
  : resolve(rootDir, '.env');
if (!existsSync(envFilePath)) {
  fail(
    envFileOption
      ? `Environment file not found: ${envFilePath}.`
      : 'Root .env not found. Copy .env.example to .env and fill in the database credentials first.',
  );
}

const fileEnv = parseEnvFile(envFilePath);
const requiredVariables = [
  'DB_URL',
  'DB_APP_USER',
  'DB_APP_PASSWORD',
  'DB_MIGRATION_USER',
  'DB_MIGRATION_PASSWORD',
];
const missing = requiredVariables.filter((key) => !fileEnv[key]);
if (missing.length > 0) {
  fail(
    `${envFileOption ? 'Environment file' : 'Root .env'} is missing values for: ${missing.join(', ')}.`,
  );
}

const backendPort = process.env.BACKEND_PORT || fileEnv.BACKEND_PORT || '8080';

const mergedEnv = {
  ...process.env,
  ...fileEnv,
  BACKEND_PORT: backendPort,
  SPRING_PROFILES_ACTIVE: fileEnv.SPRING_PROFILES_ACTIVE || 'dev',
};

// The browser bundle receives public VITE_* values only; never backend secrets.
// BACKEND_PORT is a non-secret local setting read only by vite.config.ts for the dev proxy.
const frontendEnv = { ...process.env, BACKEND_PORT: backendPort };
for (const key of ['VITE_SITE_ORIGIN', 'VITE_API_BASE_PATH']) {
  if (fileEnv[key]) frontendEnv[key] = fileEnv[key];
}

const children = [];

function runToCompletion(command, args, options) {
  const result = spawnSync(command, args, { stdio: 'inherit', ...options });
  if (result.error) {
    fail(`Could not run ${command}: ${result.error.message}`);
  }
  if (result.status !== 0) {
    fail(`${command} ${args.join(' ')} exited with code ${result.status}.`);
  }
}

if (!skipDatabase) {
  console.log('[dev] Starting MySQL 8 via Docker Compose…');
  runToCompletion('docker', ['compose', 'up', '-d', '--wait', 'mysql'], {
    cwd: rootDir,
  });
} else {
  console.log('[dev] --skip-db: reusing the configured database.');
}

function start(label, command, args, options) {
  const child = spawn(command, args, {
    stdio: 'inherit',
    ...options,
  });
  child.on('exit', (code) => {
    if (!shuttingDown && code !== 0 && code !== null) {
      console.error(`\n[dev] ${label} exited with code ${code}. Stopping.`);
      shutdown(code ?? 1);
    }
  });
  child.on('error', (error) => {
    console.error(`\n[dev] Failed to start ${label}: ${error.message}`);
    shutdown(1);
  });
  children.push({ label, child });
  return child;
}

let shuttingDown = false;

function shutdown(exitCode = 0) {
  if (shuttingDown) return;
  shuttingDown = true;
  for (const { child } of children) {
    if (child.exitCode !== null || child.pid === undefined) continue;
    if (isWindows) {
      spawnSync('taskkill', ['/pid', String(child.pid), '/T', '/F'], {
        stdio: 'ignore',
      });
    } else {
      child.kill('SIGTERM');
    }
  }
  process.exit(exitCode);
}

process.on('SIGINT', () => shutdown(0));
process.on('SIGTERM', () => shutdown(0));

console.log(`[dev] Starting backend on http://localhost:${backendPort} …`);
start(
  'backend',
  isWindows ? 'cmd.exe' : './mvnw',
  isWindows
    ? ['/d', '/s', '/c', 'mvnw.cmd', '-q', 'spring-boot:run']
    : ['-q', 'spring-boot:run'],
  { cwd: backendDir, env: mergedEnv },
);

console.log('[dev] Starting frontend on http://localhost:5173 …');
start(
  'frontend',
  isWindows ? 'cmd.exe' : 'npm',
  isWindows ? ['/d', '/s', '/c', 'npm', 'run', 'dev'] : ['run', 'dev'],
  { cwd: frontendDir, env: frontendEnv },
);

const healthUrl = `http://localhost:${backendPort}/api/v1/health`;

async function announceBackendReady() {
  const deadline = Date.now() + 120_000;
  while (!shuttingDown && Date.now() < deadline) {
    try {
      const response = await fetch(healthUrl);
      if (response.ok) {
        const body = await response.json();
        console.log(
          `[dev] Ready. Backend health: ${body.status} (v${body.version}). Open http://localhost:5173`,
        );
        console.log(
          '[dev] Press Ctrl+C to stop the apps. MySQL keeps running; stop it with "docker compose down".',
        );
        return;
      }
    } catch {
      // Backend still starting.
    }
    await new Promise((resolvePromise) => setTimeout(resolvePromise, 1000));
  }
}

void announceBackendReady();
