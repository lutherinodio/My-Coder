// Custom search provider for agents: SearxNG, Brave Search API, or any OpenAI-style JSON search endpoint.
// Config lives in a local 0600 file or SEARCH_* environment variables; API keys are never logged or returned.
import fs from 'node:fs';
import path from 'node:path';
import { randomUUID } from 'node:crypto';

export const SEARCH_DEFAULTS = {
  provider: 'searxng', // 'searxng' | 'brave' | 'custom'
  base_url: '',
  api_key: '',
  max_results: 8,
  allowed_hosts: [],
};

export class SearchService {
  constructor(stateRoot) {
    this.stateRoot = stateRoot;
    this.configPath = path.join(stateRoot, 'search.json');
    /** Recent results (provider|query|limit → { at, results }); a repeated search inside the TTL skips the network. */
    this.cache = new Map();
  }

  config() {
    let saved = {};
    try { saved = JSON.parse(fs.readFileSync(this.configPath, 'utf8')); } catch {}
    return {
      provider: process.env.SEARCH_PROVIDER || saved.provider || SEARCH_DEFAULTS.provider,
      base_url: process.env.SEARCH_BASE_URL || saved.base_url || SEARCH_DEFAULTS.base_url,
      api_key: process.env.SEARCH_API_KEY || saved.api_key || SEARCH_DEFAULTS.api_key,
      max_results: Number(process.env.SEARCH_MAX_RESULTS || saved.max_results || SEARCH_DEFAULTS.max_results),
      allowed_hosts: process.env.SEARCH_ALLOWED_HOSTS
        ? process.env.SEARCH_ALLOWED_HOSTS.split(',').map(s => s.trim()).filter(Boolean)
        : (Array.isArray(saved.allowed_hosts) ? saved.allowed_hosts : []),
    };
  }

  configure(patch = {}) {
    const c = this.config();
    const provider = ['searxng', 'brave', 'custom'].includes(patch.provider) ? patch.provider : c.provider;
    const next = {
      provider,
      base_url: typeof patch.base_url === 'string' && /^https?:\/\//.test(patch.base_url) ? patch.base_url.replace(/\/+$/, '') : c.base_url,
      api_key: typeof patch.api_key === 'string' && patch.api_key.trim() ? patch.api_key.trim() : c.api_key,
      max_results: Number.isFinite(Number(patch.max_results)) ? Math.min(20, Math.max(1, Number(patch.max_results))) : c.max_results,
      allowed_hosts: Array.isArray(patch.allowed_hosts) ? patch.allowed_hosts.map(String).filter(Boolean) : c.allowed_hosts,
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
      configured: !!c.base_url,
      provider: c.provider,
      base_url: c.base_url,
      key_hint: c.api_key ? '…' + c.api_key.slice(-4) : '',
      max_results: c.max_results,
      allowed_hosts: c.allowed_hosts,
    };
  }

  /**
   * Normalize results from a provider into { title, url, snippet }.
   * Never returns raw provider errors containing the API key.
   */
  async search(query, maxResults) {
    const c = this.config();
    const q = String(query || '').trim();
    if (!q) throw new Error('query is required');
    if (!c.base_url && c.provider !== 'brave') throw new Error('Search provider is not configured: call platform_search_configure with base_url');
    const limit = Math.min(20, Math.max(1, Number(maxResults) || c.max_results));
    // a cached result from the last 5 minutes is fresh enough for research and saves the rate limit
    const cacheKey = `${c.provider}|${c.base_url}|${q}|${limit}`;
    const hit = this.cache.get(cacheKey);
    if (hit && Date.now() - hit.at < 5 * 60_000) return { ...hit.value, cached: true };
    let url, headers = { Accept: 'application/json' };

    if (c.provider === 'searxng') {
      url = new URL(c.base_url.replace(/\/+$/, '') + '/search');
      url.searchParams.set('q', q);
      url.searchParams.set('format', 'json');
      url.searchParams.set('language', 'en');
      if (c.api_key) headers.Authorization = 'Bearer ' + c.api_key;
    } else if (c.provider === 'brave') {
      url = new URL(c.base_url || 'https://api.search.brave.com/res/v1/web/search');
      url.searchParams.set('q', q);
      url.searchParams.set('count', String(limit));
      if (c.api_key) headers['X-Subscription-Token'] = c.api_key;
    } else {
      url = new URL(c.base_url);
    }

    // Retry transient failures (5xx, 429, 408, network errors) with exponential backoff.
    const RETRYABLE_STATUS = new Set([408, 429, 500, 502, 503, 504]);
    let response = null, data = null, text = '';
    for (let attempt = 0; ; attempt++) {
      try {
        response = await fetch(url, {
          method: c.provider === 'custom' ? 'POST' : 'GET',
          headers: c.provider === 'custom' ? { ...headers, 'Content-Type': 'application/json', ...(c.api_key ? { Authorization: 'Bearer ' + c.api_key } : {}) } : headers,
          body: c.provider === 'custom' ? JSON.stringify({ query: q, max_results: limit }) : undefined,
          signal: AbortSignal.timeout(30000),
        });
        text = await response.text();
        try { data = text ? JSON.parse(text) : null; } catch {}
        if (!response.ok) {
          const msg = (data?.error?.message || data?.message || text.slice(0, 200));
          const err = new Error(`Search provider HTTP ${response.status}: ${c.api_key ? msg.replaceAll(c.api_key, '[redacted]') : msg}`);
          err.status = response.status;
          const ra = Number(response.headers?.get?.('retry-after'));
          if (Number.isFinite(ra) && ra > 0) err.retryAfterMs = Math.min(ra * 1000, 30_000);
          throw err;
        }
        break;
      } catch (e) {
        const retryable = e.status ? RETRYABLE_STATUS.has(e.status) : /fetch failed|timeout|ECONNRESET|ENOTFOUND|socket hang up|network/i.test(e.message);
        if (!retryable || attempt >= 2) throw e;
        const waitMs = e.retryAfterMs ?? Math.floor(Math.random() * 800 * 2 ** attempt) + 250;
        await new Promise(r => setTimeout(r, waitMs));
      }
    }

    const rows = c.provider === 'brave' ? (data?.web?.results || []) : (Array.isArray(data?.results) ? data.results : (Array.isArray(data) ? data : []));
    const seen = new Set();
    const results = rows.map(r => ({
      title: String(r?.title || r?.name || ''),
      url: String(r?.url || r?.link || ''),
      snippet: String(r?.snippet || r?.content || r?.description || ''),
    })).filter(r => {
      if (!r.url || !/^https?:\/\//.test(r.url)) return false;
      const bare = r.url.replace(/[#?].*$/, '').replace(/\/+$/, '');
      if (seen.has(bare)) return false;
      seen.add(bare);
      return true;
    }).slice(0, limit);
    const value = { query: q, provider: c.provider, results };
    this.cache.set(cacheKey, { at: Date.now(), value });
    if (this.cache.size > 64) this.cache.delete(this.cache.keys().next().value);
    return value;
  }

  /** Strip HTML to readable text with a hard cap, for agent research without raw markup. */
  static readableText(html, maxChars = 12000) {
    return String(html || '')
      .replace(/<(script|style|noscript|svg|iframe)\b[^>]*>[\s\S]*?<\/\1>/gi, ' ')
      .replace(/<br\s*\/?>|<\/(p|div|li|h[1-6]|tr)>/gi, '\n')
      .replace(/<[^>]+>/g, ' ')
      .replace(/&nbsp;/g, ' ').replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"')
      .replace(/[ \t]+/g, ' ').replace(/\n{3,}/g, '\n\n').trim().slice(0, maxChars);
  }
}
