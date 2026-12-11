import fs from "node:fs";
import path from "node:path";

function loadLocalProperties(): Record<string, string> {
  const result: Record<string, string> = {};
  const propsPath = path.resolve(process.cwd(), "../../local.properties");
  if (!fs.existsSync(propsPath)) return result;
  const raw = fs.readFileSync(propsPath, "utf8");
  for (const line of raw.split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith("#") || trimmed.startsWith("!")) continue;
    const sep = trimmed.indexOf("=");
    if (sep <= 0) continue;
    const key = trimmed.slice(0, sep).trim();
    const value = trimmed.slice(sep + 1).trim();
    result[key] = value;
  }
  return result;
}

const localProps = loadLocalProperties();
const workerName =
  process.env.CLOUDFLARE_WORKER_NAME ||
  localProps["cloudflare.workerName"] ||
  "samedream-web";
const rawDomains =
  process.env.CLOUDFLARE_DOMAIN || localProps["cloudflare.domain"] || "";
const domains = rawDomains
  .split(",")
  .map((d) => d.trim())
  .filter(Boolean);
const workersDevRaw =
  process.env.CLOUDFLARE_WORKERS_DEV || localProps["cloudflare.workersDev"];
const workersDev =
  workersDevRaw !== undefined
    ? workersDevRaw.toLowerCase() === "true"
    : domains.length === 0;

export default {
  worker: {
    name: workerName,
    entrypoint: "src/worker.ts",
    compatibilityDate: "2026-09-21",
    workersDev,
    ...(domains.length > 0 ? { domains } : {}),
    assets: {
      notFoundHandling: "single-page-application",
      runWorkerFirst: ["/api/*", "/ws/*", "/agent", "/agent/*"],
    },
    env: {
      ASSETS: { type: "assets" },
      ROOMS: {
        type: "durable-object",
        worker: workerName,
        exportName: "RoomDurableObject",
      },
      CATALOG: {
        type: "durable-object",
        worker: workerName,
        exportName: "LevelCatalogDurableObject",
      },
    },
    exports: {
      RoomDurableObject: {
        type: "durable-object",
        state: "created",
        storage: "sqlite",
      },
      LevelCatalogDurableObject: {
        type: "durable-object",
        state: "created",
        storage: "sqlite",
      },
    },
    observability: {
      enabled: true,
    },
  },
};
