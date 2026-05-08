/**
 * MinIO artifact upload for test execution outputs (US-4.7).
 *
 * Bucket layout:
 *   nova-artifacts/
 *     executions/{executionId}/
 *       screenshot-{stepIdx}.png
 *       trace.zip
 *       video.webm
 *
 * The bucket is initialized by infra/docker-compose minio-init service.
 */

import { Client } from 'minio';
import { readFile, readdir } from 'node:fs/promises';
import { join } from 'node:path';
import pino from 'pino';

const log = pino({ name: 'artifacts' });

export interface UploadedArtifact {
  type: 'screenshot' | 'trace' | 'video' | 'log';
  filename: string;
  bucketKey: string;
  bytes: number;
  /** Pre-signed download URL valid for 24h. */
  url: string;
}

interface MinioConfig {
  endPoint: string;
  port: number;
  useSSL: boolean;
  accessKey: string;
  secretKey: string;
  bucket: string;
}

let _client: Client | null = null;
let _config: MinioConfig | null = null;

function loadConfig(): MinioConfig {
  if (_config) return _config;
  const endpoint = process.env.MINIO_ENDPOINT ?? 'localhost';
  const port = Number(process.env.MINIO_PORT ?? 9000);
  const useSSL = (process.env.MINIO_USE_SSL ?? 'false').toLowerCase() === 'true';
  _config = {
    endPoint: endpoint,
    port,
    useSSL,
    accessKey: process.env.MINIO_ACCESS_KEY ?? 'novaminio',
    secretKey: process.env.MINIO_SECRET_KEY ?? 'novaminio123',
    bucket: process.env.MINIO_ARTIFACTS_BUCKET ?? 'nova-artifacts',
  };
  return _config;
}

function client(): Client {
  if (_client) return _client;
  const c = loadConfig();
  _client = new Client({
    endPoint: c.endPoint,
    port: c.port,
    useSSL: c.useSSL,
    accessKey: c.accessKey,
    secretKey: c.secretKey,
  });
  return _client;
}

/**
 * Upload every screenshot file produced by a Playwright run. Looks for
 * .png / .jpg files at the root of the execution dir and inside any
 * test-results subdirectory (Playwright's default location).
 */
export async function uploadExecutionArtifacts(
  executionId: string,
  workspaceDir: string,
): Promise<UploadedArtifact[]> {
  const cfg = loadConfig();
  const c = client();
  const uploaded: UploadedArtifact[] = [];

  let bucketExists = false;
  try {
    bucketExists = await c.bucketExists(cfg.bucket);
  } catch (err) {
    log.warn({ err, bucket: cfg.bucket }, 'minio bucketExists failed — skipping upload');
    return uploaded;
  }
  if (!bucketExists) {
    log.warn({ bucket: cfg.bucket }, 'minio bucket missing — skipping upload');
    return uploaded;
  }

  const candidates = await collectArtifactFiles(workspaceDir);
  for (const candidate of candidates) {
    try {
      const buf = await readFile(candidate.absPath);
      const key = `executions/${executionId}/${candidate.relName}`;
      await c.putObject(cfg.bucket, key, buf, buf.byteLength, {
        'Content-Type': contentType(candidate.relName),
      });
      const url = await c.presignedGetObject(cfg.bucket, key, 24 * 60 * 60);
      uploaded.push({
        type: candidate.kind,
        filename: candidate.relName,
        bucketKey: key,
        bytes: buf.byteLength,
        url,
      });
    } catch (err) {
      log.warn({ err, file: candidate.absPath }, 'artifact upload failed');
    }
  }
  return uploaded;
}

interface ArtifactCandidate {
  absPath: string;
  relName: string;
  kind: UploadedArtifact['type'];
}

async function collectArtifactFiles(root: string): Promise<ArtifactCandidate[]> {
  const out: ArtifactCandidate[] = [];
  await walkDir(root, root, out);
  return out;
}

async function walkDir(
  current: string,
  base: string,
  out: ArtifactCandidate[],
): Promise<void> {
  let entries;
  try {
    entries = await readdir(current, { withFileTypes: true });
  } catch {
    return;
  }
  for (const e of entries) {
    const full = join(current, e.name);
    if (e.isDirectory()) {
      // Skip node_modules and Playwright internal caches.
      if (e.name === 'node_modules' || e.name === '.cache') continue;
      await walkDir(full, base, out);
      continue;
    }
    const rel = full.slice(base.length + 1).replace(/\\/g, '/');
    const lower = e.name.toLowerCase();
    if (lower.endsWith('.png') || lower.endsWith('.jpg') || lower.endsWith('.jpeg')) {
      out.push({ absPath: full, relName: rel, kind: 'screenshot' });
    } else if (lower.endsWith('.webm')) {
      out.push({ absPath: full, relName: rel, kind: 'video' });
    } else if (lower === 'trace.zip' || lower.endsWith('.trace.zip')) {
      out.push({ absPath: full, relName: rel, kind: 'trace' });
    }
  }
}

function contentType(name: string): string {
  const lower = name.toLowerCase();
  if (lower.endsWith('.png')) return 'image/png';
  if (lower.endsWith('.jpg') || lower.endsWith('.jpeg')) return 'image/jpeg';
  if (lower.endsWith('.webm')) return 'video/webm';
  if (lower.endsWith('.zip')) return 'application/zip';
  return 'application/octet-stream';
}
