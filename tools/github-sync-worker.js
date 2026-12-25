/**
 * Cloudflare Worker: HGH Translator Safe GitHub Dataset Sync Cloud
 *
 * Deploy steps (takes ~1 minute, free tier):
 * 1. Open Cloudflare Dashboard -> Workers & Pages -> Create -> Create Worker
 * 2. Name the Worker: hgh-dataset-sync
 *    (Your URL will automatically be: https://hgh-dataset-sync.temu838655.workers.dev)
 * 3. Paste this entire file into worker.js and click Deploy.
 * 4. Go to Worker -> Settings -> Variables and Secrets -> Add Secret:
 *    - Name:  GITHUB_TOKEN
 *    - Value: Your GitHub Fine-Grained Token (repo: temu838655-dev/HGH-TRANSLATIONS,
 *             Permissions: Contents = Read & Write, Pull requests = Read & Write)
 *
 * Security:
 * - Token lives ONLY in Cloudflare Worker Secrets (never inside the APK/IPA or Git repo).
 * - Locked strictly to repo temu838655-dev/HGH-TRANSLATIONS.
 * - Always creates an isolated dataset/<slug>-<timestamp> branch and opens a Pull Request
 *   against main (never force-pushes or overwrites main directly).
 */

const ALLOWED_REPO = "temu838655-dev/HGH-TRANSLATIONS";
const BASE_BRANCH = "main";
const MAX_ENTRIES = 50000;

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") {
      return cors(new Response(null, { status: 204 }));
    }

    if (request.method === "GET") {
      return jsonResponse({
        ok: true,
        service: "hgh-dataset-sync",
        repo: ALLOWED_REPO,
        configured: Boolean(env.GITHUB_TOKEN),
      });
    }

    if (request.method !== "POST") {
      return jsonResponse({ error: "Method not allowed" }, 405);
    }

    const token = (env.GITHUB_TOKEN || "").trim();
    if (!token) {
      return jsonResponse(
        { error: "Cloud Worker chưa cấu hình Secret GITHUB_TOKEN trong Cloudflare." },
        503
      );
    }

    let body;
    try {
      body = await request.json();
    } catch {
      return jsonResponse({ error: "JSON payload không hợp lệ." }, 400);
    }

    const slug = String(body.slug || "")
      .trim()
      .toLowerCase()
      .replace(/[^a-z0-9_]+/g, "_")
      .replace(/^_+|_+$/g, "")
      .slice(0, 64);
    if (!slug) {
      return jsonResponse({ error: "Thiếu mã game (slug) hợp lệ." }, 400);
    }

    const gameId = String(body.gameId || slug).trim().slice(0, 80);
    const title = String(body.title || slug).trim().slice(0, 120);
    const overwrite = Boolean(body.overwrite);
    const rawEntries = body.entries;
    if (!rawEntries || typeof rawEntries !== "object" || Array.isArray(rawEntries)) {
      return jsonResponse({ error: "Thiếu dữ liệu entries." }, 400);
    }

    const incoming = {};
    let incomingCount = 0;
    for (const [k, v] of Object.entries(rawEntries)) {
      const src = String(k || "").trim();
      const dst = String(v || "").trim();
      if (!src || !dst) continue;
      incoming[src] = dst;
      incomingCount++;
      if (incomingCount > MAX_ENTRIES) {
        return jsonResponse({ error: `Vượt quá giới hạn ${MAX_ENTRIES} mục.` }, 413);
      }
    }
    if (incomingCount === 0) {
      return jsonResponse({ error: "Không có cặp dịch hợp lệ để đồng bộ." }, 400);
    }

    const apiBase = `https://api.github.com/repos/${ALLOWED_REPO}`;

    try {
      // 1. Get latest main SHA
      const refObj = await ghJson("GET", `${apiBase}/git/ref/heads/${BASE_BRANCH}`, token);
      const baseSha = refObj.object.sha;

      // 2. Create isolated dataset/<slug>-<timestamp> branch
      const now = new Date();
      const stamp = now.toISOString().replace(/[-:]/g, "").replace(/\.\d+Z$/, "").replace("T", "-");
      const branch = `dataset/${slug}-${stamp}`;
      await ghJson("POST", `${apiBase}/git/refs`, token, {
        ref: `refs/heads/${branch}`,
        sha: baseSha,
      });

      // 3. Merge with existing remote localization_vi.json unless overwrite == true
      const datasetPath = `app/catalog/game_datasets/${slug}/localization_vi.json`;
      const existingFile = await ghJsonAllow404(
        "GET",
        `${apiBase}/contents/${datasetPath}?ref=${encodeURIComponent(branch)}`,
        token
      );

      let finalEntries = {};
      let existingDatasetSha = null;
      if (existingFile) {
        existingDatasetSha = existingFile.sha || null;
        if (!overwrite && existingFile.content) {
          try {
            const remoteObj = JSON.parse(decodeBase64Utf8(existingFile.content));
            const remoteMap = remoteObj.entries && typeof remoteObj.entries === "object"
              ? remoteObj.entries
              : remoteObj;
            for (const [k, v] of Object.entries(remoteMap)) {
              if (typeof v === "string" && k.trim() && v.trim()) {
                finalEntries[k.trim()] = v.trim();
              }
            }
          } catch {
            // Keep incoming entries if remote file was non-standard
          }
        }
      }
      finalEntries = { ...finalEntries, ...incoming };
      const totalEntries = Object.keys(finalEntries).length;

      // 4. Commit localization_vi.json
      const datasetPayload = JSON.stringify(
        {
          game: slug,
          title,
          language: "vi",
          entries: finalEntries,
        },
        null,
        2
      ) + "\n";

      const putDataset = {
        message: `dataset(${slug}): cập nhật ${totalEntries} mục cho ${title}`,
        content: encodeBase64Utf8(datasetPayload),
        branch,
      };
      if (existingDatasetSha) putDataset.sha = existingDatasetSha;
      await ghJson("PUT", `${apiBase}/contents/${datasetPath}`, token, putDataset);

      // 5. Update app/catalog/game_datasets/manifest.json
      const manifestPath = "app/catalog/game_datasets/manifest.json";
      const manifestFile = await ghJsonAllow404(
        "GET",
        `${apiBase}/contents/${manifestPath}?ref=${encodeURIComponent(branch)}`,
        token
      );
      if (manifestFile && manifestFile.content) {
        const manifest = JSON.parse(decodeBase64Utf8(manifestFile.content));
        if (!Array.isArray(manifest.games)) manifest.games = [];
        let found = manifest.games.find((g) => g && g.slug === slug);
        if (!found) {
          found = {
            slug,
            title,
            ids: gameId && gameId !== "default" ? [gameId] : [],
            aliases: [title.toLowerCase()],
            file: `${slug}/localization_vi.json`,
          };
          manifest.games.push(found);
        } else {
          found.title = title;
          found.file = `${slug}/localization_vi.json`;
          if (!Array.isArray(found.ids)) found.ids = [];
          if (gameId && gameId !== "default" && !found.ids.includes(gameId)) {
            found.ids.push(gameId);
          }
        }
        found.entries = totalEntries;
        manifest.datasetVersion = (Number(manifest.datasetVersion) || 1) + 1;

        await ghJson("PUT", `${apiBase}/contents/${manifestPath}`, token, {
          message: `dataset(${slug}): cập nhật manifest (${totalEntries} mục)`,
          content: encodeBase64Utf8(JSON.stringify(manifest, null, 2) + "\n"),
          branch,
          sha: manifestFile.sha,
        });
      }

      // 6. Open Pull Request into main
      const pr = await ghJson("POST", `${apiBase}/pulls`, token, {
        title: `Cập nhật dữ liệu dịch ${title} (${totalEntries} mục)`,
        head: branch,
        base: BASE_BRANCH,
        body: [
          `Đồng bộ tự động từ **HGH Translator** qua Cloudflare Worker cho game **${title}** (\`${slug}\`).`,
          "",
          `- Đường dẫn: \`${datasetPath}\``,
          `- Tổng số cặp dịch: **${totalEntries}**`,
          `- Chế độ: ${overwrite ? "Ghi đè (đã xác nhận)" : "Gộp thêm an toàn"}`,
        ].join("\n"),
      });

      return jsonResponse({
        ok: true,
        branch,
        prUrl: pr.html_url || `https://github.com/${ALLOWED_REPO}/pulls`,
        count: totalEntries,
      });
    } catch (err) {
      return jsonResponse(
        { error: err instanceof Error ? err.message : "Lỗi đồng bộ GitHub" },
        502
      );
    }
  },
};

function cors(resp) {
  resp.headers.set("Access-Control-Allow-Origin", "*");
  resp.headers.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  resp.headers.set("Access-Control-Allow-Headers", "Content-Type");
  return resp;
}

function jsonResponse(obj, status = 200) {
  return cors(
    new Response(JSON.stringify(obj), {
      status,
      headers: { "Content-Type": "application/json; charset=utf-8" },
    })
  );
}

async function ghJson(method, url, token, body) {
  const res = await fetch(url, {
    method,
    headers: {
      Accept: "application/vnd.github+json",
      Authorization: `Bearer ${token}`,
      "User-Agent": "HGH-Translations-Cloud-Worker",
      "X-GitHub-Api-Version": "2022-11-28",
      ...(body ? { "Content-Type": "application/json; charset=utf-8" } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let parsed = {};
  try {
    parsed = text ? JSON.parse(text) : {};
  } catch {
    parsed = { message: text };
  }
  if (!res.ok) {
    throw new Error(`GitHub HTTP ${res.status}: ${parsed.message || text.slice(0, 160)}`);
  }
  return parsed;
}

async function ghJsonAllow404(method, url, token) {
  const res = await fetch(url, {
    method,
    headers: {
      Accept: "application/vnd.github+json",
      Authorization: `Bearer ${token}`,
      "User-Agent": "HGH-Translations-Cloud-Worker",
      "X-GitHub-Api-Version": "2022-11-28",
    },
  });
  if (res.status === 404) return null;
  const text = await res.text();
  const parsed = text ? JSON.parse(text) : {};
  if (!res.ok) {
    throw new Error(`GitHub HTTP ${res.status}: ${parsed.message || text.slice(0, 160)}`);
  }
  return parsed;
}

function encodeBase64Utf8(str) {
  const bytes = new TextEncoder().encode(str);
  let binary = "";
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunk));
  }
  return btoa(binary);
}

function decodeBase64Utf8(b64) {
  const clean = String(b64).replace(/\s+/g, "");
  const binary = atob(clean);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return new TextDecoder().decode(bytes);
}
