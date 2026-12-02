import express from "express";
import { Octokit } from "@octokit/rest";
import { randomUUID } from "node:crypto";
import fs from "node:fs/promises";
import path from "node:path";

const app = express();
const PORT = Number(process.env.PORT || 8080);
const OWNER = process.env.GITHUB_OWNER;
const REPO = process.env.GITHUB_REPO;
const TOKEN = process.env.GITHUB_APP_TOKEN || process.env.GITHUB_TOKEN;
const ACCESS_CODE = process.env.STUDIO_ACCESS_CODE;
const WORKFLOW = process.env.RENDER_WORKFLOW || "render.yml";
const ROOT = process.env.UPLOAD_DIR || "/tmp/tathya-studio-uploads";
const CHUNK_LIMIT = 20 * 1024 * 1024;

if (!OWNER || !REPO || !TOKEN || !ACCESS_CODE) {
  throw new Error("Missing GITHUB_OWNER, GITHUB_REPO, GITHUB_APP_TOKEN and/or STUDIO_ACCESS_CODE");
}
const gh = new Octokit({ auth: TOKEN });
app.disable("x-powered-by");
app.use((req, res, next) => {
  if (req.path === "/health") return next();
  if (req.get("x-studio-access-code") !== ACCESS_CODE) return res.status(401).json({ error: "অ্যাক্সেস কোড সঠিক নয়" });
  next();
});
app.use(express.json({ limit: "1mb" }));

const jobDir = id => path.join(ROOT, id);
const validId = id => /^[a-f0-9-]{20,40}$/.test(id);
const apiError = (res, e) => res.status(e.status || 500).json({ error: e.message || "সার্ভার সমস্যা" });

app.get("/health", (_req, res) => res.json({ ok: true, service: "Tathya Studio Gateway", chunkSize: CHUNK_LIMIT }));
app.post("/api/jobs", async (_req, res) => {
  try {
    const id = randomUUID();
    await fs.mkdir(jobDir(id), { recursive: true });
    await fs.writeFile(path.join(jobDir(id), "job.json"), JSON.stringify({ id, createdAt: Date.now(), status: "uploading", chunks: [] }));
    res.json({ id, chunkSize: CHUNK_LIMIT });
  } catch (e) { apiError(res, e); }
});
app.put("/api/jobs/:id/chunks/:index", express.raw({ type: "application/octet-stream", limit: "21mb" }), async (req, res) => {
  try {
    const { id, index } = req.params;
    if (!validId(id) || !/^\d{1,4}$/.test(index) || !Buffer.isBuffer(req.body)) return res.status(400).json({ error: "অবৈধ chunk" });
    if (req.body.length < 1 || req.body.length > CHUNK_LIMIT) return res.status(413).json({ error: "Chunk ২০ MB-এর বেশি হতে পারবে না" });
    const dir = jobDir(id);
    const metaPath = path.join(dir, "job.json");
    const meta = JSON.parse(await fs.readFile(metaPath, "utf8"));
    const file = path.join(dir, `part_${String(Number(index)).padStart(4, "0")}.bin`);
    await fs.writeFile(file, req.body);
    meta.chunks = [...new Set([...(meta.chunks || []), Number(index)])].sort((a,b)=>a-b);
    meta.updatedAt = Date.now();
    await fs.writeFile(metaPath, JSON.stringify(meta));
    res.json({ received: Number(index), bytes: req.body.length });
  } catch (e) { apiError(res, e); }
});
app.post("/api/jobs/:id/finalize", async (req, res) => {
  try {
    const { id } = req.params;
    if (!validId(id)) return res.status(400).json({ error: "অবৈধ Job ID" });
    const dir = jobDir(id);
    const metaPath = path.join(dir, "job.json");
    const meta = JSON.parse(await fs.readFile(metaPath, "utf8"));
    const indexes = [...(meta.chunks || [])].sort((a,b)=>a-b);
    if (!indexes.length || indexes.some((n,i)=>n!==i)) return res.status(400).json({ error: "সব Chunk পাওয়া যায়নি" });

    const repo = await gh.rest.repos.get({ owner: OWNER, repo: REPO });
    const base = await gh.rest.git.getRef({ owner: OWNER, repo: REPO, ref: "heads/main" });
    const baseCommit = await gh.rest.git.getCommit({ owner: OWNER, repo: REPO, commit_sha: base.data.object.sha });
    const entries = [];
    for (const n of indexes) {
      const filename = `part_${String(n).padStart(4, "0")}.bin`;
      const bytes = await fs.readFile(path.join(dir, filename));
      const blob = await gh.rest.git.createBlob({ owner: OWNER, repo: REPO, content: bytes.toString("base64"), encoding: "base64" });
      entries.push({ path: `.render_tmp/${id}/${filename}`, mode: "100644", type: "blob", sha: blob.data.sha });
    }
    const tree = await gh.rest.git.createTree({ owner: OWNER, repo: REPO, base_tree: baseCommit.data.tree.sha, tree: entries });
    const commit = await gh.rest.git.createCommit({ owner: OWNER, repo: REPO, message: `Upload render source ${id}`, tree: tree.data.sha, parents: [base.data.object.sha] });
    const branch = `studio-upload-${id}`;
    await gh.rest.git.createRef({ owner: OWNER, repo: REPO, ref: `refs/heads/${branch}`, sha: commit.data.sha });

    const tag = `src-${id}`;
    await gh.rest.repos.createRelease({ owner: OWNER, repo: REPO, tag_name: tag, name: `Render source ${id}`, body: JSON.stringify({ progress: { percent: 2, stage: "আপলোড সম্পন্ন", detail: "রেন্ডার কিউতে পাঠানো হচ্ছে", status: "queued", updatedAt: Date.now() } }), draft: false, prerelease: true });
    await gh.rest.actions.createWorkflowDispatch({ owner: OWNER, repo: REPO, workflow_id: WORKFLOW, ref: "main", inputs: { render_id: id, upload_branch: branch, zip_url: "", composition_id: req.body?.compositionId || "Main", crf: String(req.body?.crf || "20") } });
    meta.status = "queued"; meta.branch = branch; meta.updatedAt = Date.now();
    await fs.writeFile(metaPath, JSON.stringify(meta));
    res.json({ id, status: "queued" });
  } catch (e) { apiError(res, e); }
});
app.get("/api/jobs/:id", async (req, res) => {
  try {
    const { id } = req.params;
    if (!validId(id)) return res.status(400).json({ error: "অবৈধ Job ID" });
    const release = await gh.rest.repos.getReleaseByTag({ owner: OWNER, repo: REPO, tag: `src-${id}` });
    let meta = {};
    try { meta = JSON.parse(release.data.body || "{}"); } catch {}
    const p = meta.progress || { percent: 0, stage: "কিউতে আছে", detail: "", status: "queued" };
    let video = null;
    if (p.status === "success") {
      try {
        const out = await gh.rest.repos.getReleaseByTag({ owner: OWNER, repo: REPO, tag: `render-${id}` });
        const asset = out.data.assets.find(a => a.name.endsWith(".mp4"));
        if (asset) video = `/api/jobs/${id}/video`;
      } catch {}
    }
    res.json({ id, ...p, video });
  } catch (e) { apiError(res, e); }
});
app.get("/api/jobs/:id/video", async (req, res) => {
  try {
    const release = await gh.rest.repos.getReleaseByTag({ owner: OWNER, repo: REPO, tag: `render-${req.params.id}` });
    const asset = release.data.assets.find(a => a.name.endsWith(".mp4"));
    if (!asset) return res.status(404).json({ error: "MP4 পাওয়া যায়নি" });
    const response = await fetch(asset.url, { headers: { Authorization: `Bearer ${TOKEN}`, Accept: "application/octet-stream", "X-GitHub-Api-Version": "2022-11-28" } });
    if (!response.ok) return res.status(response.status).end();
    res.setHeader("Content-Type", "video/mp4");
    res.setHeader("Content-Disposition", `attachment; filename="TathyaStudio-${req.params.id}.mp4"`);
    response.body.pipeTo(new WritableStream({ write(chunk) { res.write(Buffer.from(chunk)); }, close() { res.end(); }, abort() { res.end(); } }));
  } catch (e) { apiError(res, e); }
});
app.delete("/api/jobs/:id", async (req, res) => {
  try {
    const id = req.params.id;
    for (const tag of [`src-${id}`, `render-${id}`]) {
      try { const r = await gh.rest.repos.getReleaseByTag({ owner: OWNER, repo: REPO, tag }); await gh.rest.repos.deleteRelease({ owner: OWNER, repo: REPO, release_id: r.data.id }); await gh.rest.git.deleteRef({ owner: OWNER, repo: REPO, ref: `tags/${tag}` }); } catch {}
    }
    try { await gh.rest.git.deleteRef({ owner: OWNER, repo: REPO, ref: `heads/studio-upload-${id}` }); } catch {}
    await fs.rm(jobDir(id), { recursive: true, force: true });
    res.json({ deleted: true });
  } catch (e) { apiError(res, e); }
});
app.listen(PORT, () => console.log(`Tathya Studio Gateway listening on ${PORT}`));
