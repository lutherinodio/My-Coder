// NVIDIA NIM API integration (https://integrate.api.nvidia.com/v1): a small decision model and an
// embedding model, exposed to agents through the My Coder extension host's MCP tools.
// The API key comes from NVIDIA_API_KEY in the environment or a local 0600 config file — never from source.
import fs from 'node:fs';
import path from 'node:path';
import { randomUUID } from 'node:crypto';

export const NVIDIA_BASE_URL = 'https://integrate.api.nvidia.com/v1';
export const NVIDIA_DECISION_MODEL = 'nvidia/nemotron-3.5-bolt-e4b';
export const NVIDIA_EMBEDDING_MODEL = 'nvidia/nemotron-3.5-embed-1b';

export class NvidiaService {
  constructor(stateRoot) {
    this.stateRoot = stateRoot;
    this.configPath = path.join(stateRoot, 'nvidia.json');
    this.indexPath = path.join(stateRoot, 'nvidia-index.json');
    /** LRU of recent query embeddings (model|type|text → result); the API is not called twice for the same text. */
    this.embedCache = new Map();
  }

  config() {
    let saved = {};
    try { saved = JSON.parse(fs.readFileSync(this.configPath, 'utf8')); } catch {}
    const api_key = process.env.NVIDIA_API_KEY || saved.api_key || '';
    return {
      api_key,
      base_url: process.env.NVIDIA_BASE_URL || saved.base_url || NVIDIA_BASE_URL,
      decision_model: process.env.NVIDIA_DECISION_MODEL || saved.decision_model || NVIDIA_DECISION_MODEL,
      embedding_model: process.env.NVIDIA_EMBEDDING_MODEL || saved.embedding_model || NVIDIA_EMBEDDING_MODEL,
    };
  }

  configure(patch = {}) {
    const current = this.config();
    const next = {
      api_key: typeof patch.api_key === 'string' && patch.api_key.trim() ? patch.api_key.trim() : current.api_key,
      base_url: typeof patch.base_url === 'string' && /^https?:\/\//.test(patch.base_url) ? patch.base_url.replace(/\/+$/, '') : current.base_url,
      decision_model: typeof patch.decision_model === 'string' && patch.decision_model.trim() ? patch.decision_model.trim() : current.decision_model,
      embedding_model: typeof patch.embedding_model === 'string' && patch.embedding_model.trim() ? patch.embedding_model.trim() : current.embedding_model,
    };
    fs.mkdirSync(this.stateRoot, { recursive: true, mode: 0o700 });
    const tmp = this.configPath + '.' + randomUUID() + '.tmp';
    fs.writeFileSync(tmp, JSON.stringify(next), { mode: 0o600 });
    fs.renameSync(tmp, this.configPath);
    try { fs.chmodSync(this.configPath, 0o600); } catch {}
    return this.status();
  }

  status() {
    const c = this.config();
    return {
      configured: !!c.api_key,
      key_hint: c.api_key ? '…' + c.api_key.slice(-4) : '',
      base_url: c.base_url,
      decision_model: c.decision_model,
      embedding_model: c.embedding_model,
    };
  }

  async request(endpoint, body) {
    return this.requestWithRetry(() => this.requestOnce(endpoint, body));
  }

  /** Retry transient failures (5xx, 429, 408, network errors) with jittered backoff, honoring Retry-After. */
  async requestWithRetry(fn, { retries = 2, baseDelay = 800 } = {}) {
    const RETRYABLE_STATUS = new Set([408, 429, 500, 502, 503, 504]);
    let lastError;
    for (let attempt = 0; attempt <= retries; attempt++) {
      try { return await fn(); }
      catch (e) {
        lastError = e;
        const retryable = e.status ? RETRYABLE_STATUS.has(e.status) : /fetch failed|timeout|ECONNRESET|ENOTFOUND|socket hang up|network/i.test(e.message);
        if (!retryable || attempt === retries) throw e;
        // the server's Retry-After wins; otherwise full jitter over the exponential curve
        const waitMs = e.retryAfterMs ?? Math.floor(Math.random() * baseDelay * 2 ** attempt) + 250;
        await new Promise(r => setTimeout(r, waitMs));
      }
    }
    throw lastError;
  }

  async requestOnce(endpoint, body) {
    const c = this.config();
    if (!c.api_key) throw new Error('NVIDIA_API_KEY is not set: configure it with platform_nvidia_configure or in the environment');
    const response = await fetch(c.base_url.replace(/\/+$/, '') + endpoint, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + c.api_key, Accept: 'application/json' },
      body: JSON.stringify(body),
      signal: AbortSignal.timeout(45000),
    });
    const text = await response.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch {}
    if (!response.ok) {
      const err = new Error(`NVIDIA API HTTP ${response.status}: ${data?.error?.message || data?.message || text.slice(0, 300)}`);
      err.status = response.status;
      const ra = Number(response.headers?.get?.('retry-after'));
      if (Number.isFinite(ra) && ra > 0) err.retryAfterMs = Math.min(ra * 1000, 30_000);
      throw err;
    }
    return data;
  }

  /** One-shot decision/classification through the hosted decision model (temperature 0, deterministic). */
  async decide({ prompt, options, system, max_tokens = 256 }) {
    const c = this.config();
    const messages = [];
    if (system) messages.push({ role: 'system', content: String(system) });
    else if (Array.isArray(options) && options.length) messages.push({ role: 'system', content: 'Decide using only the allowed options. Reply with exactly one option and no explanation.' });
    messages.push({ role: 'user', content: Array.isArray(options) && options.length
      ? `${prompt}\n\nAllowed options: ${options.join(' | ')}`
      : String(prompt || '') });
    const data = await this.request('/chat/completions', {
      model: c.decision_model, messages, temperature: 0, max_tokens,
      chat_template_kwargs: { enable_thinking: false },
    });
    const content = data?.choices?.[0]?.message?.content;
    if (content == null) throw new Error('NVIDIA decision call returned no content');
    const decision = typeof content === 'string' ? content.trim() : JSON.stringify(content);
    return { decision, model: data.model || c.decision_model, usage: data.usage || null };
  }

  /** One text embedding. E5/Nemotron models require query vs passage mode for correct retrieval.
   *  Query embeddings are cached (LRU, 256): repeated semantic searches skip the API round trip. */
  async embed(text, input_type = 'query') {
    const c = this.config();
    const body = {
      model: c.embedding_model,
      input: [String(text || '')],
      input_type: input_type === 'passage' ? 'passage' : 'query',
      encoding_format: 'float',
    };
    const key = `${body.model}|${body.input_type}|${body.input[0]}`;
    const cached = this.embedCache.get(key);
    if (cached) { this.embedCache.delete(key); this.embedCache.set(key, cached); return cached; }
    const data = await this.request('/embeddings', body);
    const vec = data?.data?.[0]?.embedding;
    if (!Array.isArray(vec)) throw new Error('NVIDIA embedding call returned no vector');
    const out = { embedding: vec, model: data.model || c.embedding_model, dims: vec.length };
    this.embedCache.set(key, out);
    if (this.embedCache.size > 256) this.embedCache.delete(this.embedCache.keys().next().value);
    return out;
  }

  loadIndex() {
    try {
      const docs = JSON.parse(fs.readFileSync(this.indexPath, 'utf8'));
      return Array.isArray(docs) ? docs : [];
    } catch { return []; }
  }

  saveIndex(docs) {
    fs.mkdirSync(this.stateRoot, { recursive: true, mode: 0o700 });
    const tmp = this.indexPath + '.' + randomUUID() + '.tmp';
    fs.writeFileSync(tmp, JSON.stringify(docs), { mode: 0o600 });
    fs.renameSync(tmp, this.indexPath);
  }

  /** Build or replace the local passage index used by platform_semantic_search. */
  async index(documents) {
    if (!Array.isArray(documents)) throw new Error('documents must be an array of { id, text }');
    const docs = documents.filter(d => d && typeof d.text === 'string' && d.text.trim()).map((d, i) => ({
      id: String(d.id ?? i), text: d.text.trim(),
    })).slice(0, 2000);
    const vectors = [];
    // NVIDIA hosted APIs can rate-limit large batches; send 32 texts per request.
    for (let i = 0; i < docs.length; i += 32) {
      const chunk = docs.slice(i, i + 32);
      const c = this.config();
      const data = await this.request('/embeddings', {
        model: c.embedding_model, input: chunk.map(d => d.text),
        input_type: 'passage', encoding_format: 'float',
      });
      const rows = [...(data?.data || [])].sort((a, b) => a.index - b.index);
      for (let j = 0; j < chunk.length; j++) vectors.push(rows[j]?.embedding);
    }
    const indexed = docs.filter((_, i) => Array.isArray(vectors[i])).map((d, i) => ({ ...d, vector: vectors[i] }));
    this.saveIndex(indexed);
    return { indexed: indexed.length };
  }

  /** Cosine similarity search over the indexed passages (or inline passages) using the hosted embedding model.
   *  Indexed passages already carry their vector: only inline passages without one are embedded, so a search
   *  over the stored index costs one query embedding and no passage round trips at all. */
  async search({ query, k = 5, passages }) {
    if (!query || !String(query).trim()) throw new Error('query is required');
    const q = (await this.embed(String(query).trim(), 'query')).embedding;
    const inline = Array.isArray(passages) && passages.length;
    let candidates = inline
      ? passages.filter(d => d && typeof d.text === 'string').map((d, i) => ({ id: String(d.id ?? i), text: d.text.trim(), vector: Array.isArray(d.vector) ? d.vector : null }))
      : this.loadIndex().map(d => ({ ...d, vector: Array.isArray(d.vector) ? d.vector : null }));
    if (!candidates.length) return { query, results: [], note: 'No passages indexed. Use platform_index or pass passages.' };
    const c = this.config();
    // embed only what has no stored vector, 32 texts per request (the API rate-limits large batches)
    const missing = candidates.filter(d => !d.vector).map(d => d.text);
    const vectors = new Array(candidates.length).fill(null);
    if (missing.length) {
      const fetched = [];
      for (let i = 0; i < missing.length; i += 32) {
        const chunk = missing.slice(i, i + 32);
        const data = await this.request('/embeddings', {
          model: c.embedding_model, input: chunk,
          input_type: 'passage', encoding_format: 'float',
        });
        const rows = [...(data?.data || [])].sort((a, b) => a.index - b.index);
        for (let j = 0; j < chunk.length; j++) fetched.push(rows[j]?.embedding);
      }
      let f = 0;
      for (let i = 0; i < candidates.length; i++) if (!candidates[i].vector) vectors[i] = fetched[f++];
    } else {
      for (let i = 0; i < candidates.length; i++) vectors[i] = candidates[i].vector;
    }
    const dot = (a, b) => { let s = 0, na = 0, nb = 0; const n = Math.min(a.length, b.length); for (let i = 0; i < n; i++) { s += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i]; } return s / (Math.sqrt(na * nb) || 1); };
    const scored = candidates.map((d, i) => ({ id: d.id, text: d.text, score: Array.isArray(vectors[i]) ? dot(q, vectors[i]) : 0 }))
      .sort((a, b) => b.score - a.score).slice(0, Math.min(50, Math.max(1, Number(k) || 5)));
    return { query, model: c.embedding_model, results: scored };
  }
}
