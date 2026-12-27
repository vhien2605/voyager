#!/usr/bin/env node
/**
 * Dựng dữ liệu OSRM (MLD, profile ô tô) cho toàn Việt Nam vào volume `osrm-data` của compose
 * (trip-core ADR-031). Chạy một lần, hoặc khi muốn cập nhật bản đồ:
 *
 *   node infra/osrm/prepare.mjs [đường-dẫn-file.osm.pbf]
 *
 * Không đưa file thì lấy, theo thứ tự: biến OSRM_PBF; file `pbf-*.osm.pbf` mới nhất mà job nạp OSM
 * của place-service đã tải về `<tmp>/voyager-ingest`; cuối cùng tải `vietnam-latest.osm.pbf` từ
 * Geofabrik về `<tmp>/voyager-osrm` và kiểm md5. Cần Docker và `infra/.env` như mọi lệnh compose.
 * Xong thì: `docker compose -f infra/compose.yaml --profile routing up -d osrm`.
 */
import { spawnSync } from "node:child_process";
import { createHash } from "node:crypto";
import {
  createReadStream,
  createWriteStream,
  existsSync,
  mkdirSync,
  readdirSync,
  statSync,
} from "node:fs";
import { tmpdir } from "node:os";
import { basename, dirname, join, resolve } from "node:path";
import { Readable } from "node:stream";
import { pipeline } from "node:stream/promises";
import { fileURLToPath } from "node:url";

const INFRA = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const GEOFABRIK = "https://download.geofabrik.de/asia/vietnam-latest.osm.pbf";

function newestIngestPbf() {
  const dir = join(tmpdir(), "voyager-ingest");
  if (!existsSync(dir)) return null;
  const files = readdirSync(dir)
    .filter((f) => /^pbf-.*\.osm\.pbf$/.test(f))
    .map((f) => join(dir, f))
    .sort((a, b) => statSync(b).mtimeMs - statSync(a).mtimeMs);
  return files[0] ?? null;
}

async function md5(file) {
  const hash = createHash("md5");
  await pipeline(createReadStream(file), hash);
  return hash.digest("hex");
}

async function download() {
  const dir = join(tmpdir(), "voyager-osrm");
  mkdirSync(dir, { recursive: true });
  const target = join(dir, "vietnam-latest.osm.pbf");
  console.log(`[osrm] tải ${GEOFABRIK}`);
  const response = await fetch(GEOFABRIK);
  if (!response.ok) throw new Error(`Geofabrik trả ${response.status}`);
  await pipeline(Readable.fromWeb(response.body), createWriteStream(target));
  const expected = (await (await fetch(`${GEOFABRIK}.md5`)).text()).split(
    /\s+/,
  )[0];
  const actual = await md5(target);
  if (expected !== actual)
    throw new Error(`md5 lệch: ${actual} khác ${expected}`);
  return target;
}

async function main() {
  const pbf =
    process.argv[2] ??
    process.env.OSRM_PBF ??
    newestIngestPbf() ??
    (await download());
  if (!existsSync(pbf)) throw new Error(`không thấy file ${pbf}`);
  console.log(
    `[osrm] dữ liệu: ${pbf} (${Math.round(statSync(pbf).size / 1e6)} MB)`,
  );
  const steps = [
    "set -e",
    `cp "/src/${basename(pbf)}" /data/vietnam-latest.osm.pbf`,
    "osrm-extract -p /opt/car.lua /data/vietnam-latest.osm.pbf",
    "osrm-partition /data/vietnam-latest.osrm",
    "osrm-customize /data/vietnam-latest.osrm",
    "rm /data/vietnam-latest.osm.pbf",
  ].join(" && ");
  const started = Date.now();
  const result = spawnSync(
    "docker",
    [
      "compose",
      "-f",
      join(INFRA, "compose.yaml"),
      "--profile",
      "routing",
      "run",
      "--rm",
      "--no-deps",
      "-v",
      `${dirname(resolve(pbf))}:/src:ro`,
      "--entrypoint",
      "sh",
      "osrm",
      "-c",
      steps,
    ],
    { stdio: "inherit" },
  );
  if (result.status !== 0)
    throw new Error(`docker compose run thoát với mã ${result.status}`);
  console.log(
    `[osrm] xong sau ${Math.round((Date.now() - started) / 1000)} giây`,
  );
}

main().catch((error) => {
  console.error(`[osrm] ${error.message}`);
  process.exit(1);
});
