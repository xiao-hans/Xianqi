import { rcp } from '@kit.RemoteCommunicationKit';
import { fileIo as fs, picker } from '@kit.CoreFileKit';
import { media } from '@kit.MediaKit';
import nativeHost from 'libentry.so';
import { PlayerSingleton } from './PlayerSingleton';

const ALLOWED_FETCH_HOSTS: string[] = [
  'music.163.com',
  'search.kuwo.cn',
  'antiserver.kuwo.cn',
  'api.bilibili.com',
  'api.audius.co',
  'www.jiosaavn.com',
  'ccmixter.org',
];

const ALLOWED_REFERERS: string[] = [
  'https://www.bilibili.com/',
  'https://ccmixter.org/',
];

const KUWO_VIP_NOTICE_PATH = '/588957081.mp3';
const COVER_MAX_BYTES = 1500000;
const COVER_CACHE_BUDGET_BYTES = 48 * 1024 * 1024;
const LYRICS_CACHE_BUDGET_BYTES = 12 * 1024 * 1024;
const NET_CACHE_TTL_MS = 14 * 24 * 60 * 60 * 1000;
const BASE64_CHARS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';

const AUDIUS_CONTENT_PATH_REGEX = /^\/content\/[A-Za-z0-9_-]{16,128}\/(150x150|480x480|1000x1000)\.(jpg|jpeg|png|webp)$/i;

function isAllowedCoverHost(host: string): boolean {
  const h = host.trim().toLowerCase();
  if (h.length === 0) {
    return false;
  }
  return h.endsWith('.music.126.net') ||
    h.endsWith('.kuwo.cn') ||
    h.endsWith('.hdslb.com') ||
    h.endsWith('.saavncdn.com') ||
    h.endsWith('.audius.co') ||
    h.endsWith('.audius.rocks') ||
    h.endsWith('.creatornode.audius.co') ||
    h.endsWith('.audius-content.xyz') ||
    h.endsWith('.audiusindex.org') ||
    h.endsWith('.open-audio-validator.com') ||
    h.endsWith('.figment.io') ||
    h.endsWith('.monophonic.digital') ||
    h.endsWith('.theblueprint.xyz') ||
    h.endsWith('.staked.cloud') ||
    h.endsWith('.altego.net') ||
    h.endsWith('.soundmaxx.xyz') ||
    h === 'audius-nodes.com' ||
    h.endsWith('.audius-nodes.com') ||
    h.endsWith('.stuffisup.com');
}

function isAudiusArtworkContentUrl(url: string): boolean {
  if (url.indexOf('?') >= 0 || url.indexOf('#') >= 0) {
    return false;
  }
  return AUDIUS_CONTENT_PATH_REGEX.test(extractPath(url));
}

function isAllowedCoverUrl(url: string, host: string): boolean {
  return isAllowedCoverHost(host) || isAudiusArtworkContentUrl(url);
}

function isNeteaseLyricUrl(url: string, host: string): boolean {
  return host === 'music.163.com' && url.includes('/api/song/lyric?');
}

function cacheKeyHex(raw: string): string {
  let h1 = 0x811c9dc5;
  let h2 = 0x9e3779b9;
  for (let i = 0; i < raw.length; i++) {
    const ch = raw.charCodeAt(i);
    h1 ^= ch;
    h1 = Math.imul(h1, 0x01000193) >>> 0;
    h2 ^= (ch + i) & 0xffff;
    h2 = Math.imul(h2, 0x85ebca6b) >>> 0;
  }
  return h1.toString(16).padStart(8, '0') + h2.toString(16).padStart(8, '0');
}

function bytesToBase64(buffer: ArrayBuffer): string {
  const bytes = new Uint8Array(buffer);
  const len = bytes.length;
  let out = '';
  for (let i = 0; i < len; i += 3) {
    const b0 = bytes[i];
    const b1 = i + 1 < len ? bytes[i + 1] : 0;
    const b2 = i + 2 < len ? bytes[i + 2] : 0;
    const triplet = (b0 << 16) | (b1 << 8) | b2;
    out += BASE64_CHARS.charAt((triplet >>> 18) & 0x3f);
    out += BASE64_CHARS.charAt((triplet >>> 12) & 0x3f);
    out += i + 1 < len ? BASE64_CHARS.charAt((triplet >>> 6) & 0x3f) : '=';
    out += i + 2 < len ? BASE64_CHARS.charAt(triplet & 0x3f) : '=';
  }
  return out;
}

function getHeaderValueIgnoreCase(headers: rcp.ResponseHeaders | undefined, name: string): string {
  if (headers === undefined) {
    return '';
  }
  const target = name.toLowerCase();
  const keys = Object.keys(headers);
  for (const k of keys) {
    if (k.toLowerCase() === target) {
      const value = headers[k];
      if (typeof value === 'string') {
        return value;
      }
      if (Array.isArray(value) && value.length > 0 && typeof value[0] === 'string') {
        return value[0];
      }
    }
  }
  return '';
}

interface FetchSpecPayload {
  url?: string;
  mode?: string;
  headers?: Record<string, string>;
}

function extractHost(url: string): string | null {
  const lower = url.toLowerCase();
  if (!lower.startsWith('https://') && !lower.startsWith('http://')) {
    return null;
  }
  const rest = lower.startsWith('https://') ? url.substring(8) : url.substring(7);
  let end = rest.length;
  for (const sep of ['/', '?', '#']) {
    const idx = rest.indexOf(sep);
    if (idx >= 0 && idx < end) {
      end = idx;
    }
  }
  const authority = rest.substring(0, end);
  if (authority.length === 0 || authority.indexOf('@') >= 0) {
    return null;
  }
  if (authority.startsWith('[')) {
    const closeIdx = authority.indexOf(']');
    if (closeIdx < 0) {
      return null;
    }
    return authority.substring(0, closeIdx + 1).toLowerCase();
  }
  const colonIdx = authority.indexOf(':');
  return (colonIdx >= 0 ? authority.substring(0, colonIdx) : authority).toLowerCase();
}

function extractPath(url: string): string {
  const schemeEnd = url.indexOf('://');
  if (schemeEnd < 0) {
    return '';
  }
  const rest = url.substring(schemeEnd + 3);
  const slashIdx = rest.indexOf('/');
  if (slashIdx < 0) {
    return '';
  }
  let path = rest.substring(slashIdx);
  for (const sep of ['?', '#']) {
    const idx = path.indexOf(sep);
    if (idx >= 0) {
      path = path.substring(0, idx);
    }
  }
  return path;
}

function isSafePublicHttpsUrl(url: string): boolean {
  if (!url.startsWith('https://')) {
    return false;
  }
  const host = extractHost(url);
  if (host === null || host.length === 0) {
    return false;
  }
  if (host === 'localhost' || host.endsWith('.localhost') ||
    host === '0.0.0.0' || host === '[::1]' || host === '[::]') {
    return false;
  }
  if (host.startsWith('127.') || host.startsWith('10.') ||
    host.startsWith('192.168.') || host.startsWith('169.254.')) {
    return false;
  }
  if (host.startsWith('172.')) {
    const parts = host.split('.');
    if (parts.length >= 2) {
      const second = Number(parts[1]);
      if (Number.isFinite(second) && second >= 16 && second <= 31) {
        return false;
      }
    }
  }
  return true;
}

function sanitizeHeaders(
  raw: Record<string, string> | undefined,
  host: string | null,
  allowCookie: boolean
): Record<string, string> {
  const clean: Record<string, string> = {};
  if (!raw) {
    return clean;
  }
  const keys = Object.keys(raw);
  for (const key of keys) {
    const rawVal = raw[key];
    if (typeof rawVal !== 'string') {
      continue;
    }
    const value = rawVal.trim();
    if (value.length === 0) {
      continue;
    }
    const lower = key.toLowerCase();
    if (lower === 'user-agent') {
      clean['User-Agent'] = value;
    } else if (lower === 'referer' && ALLOWED_REFERERS.includes(value)) {
      clean['Referer'] = value;
    } else if (lower === 'cookie' && allowCookie && host === 'api.bilibili.com' && value.startsWith('buvid3=')) {
      clean['Cookie'] = value;
    }
  }
  return clean;
}

function headerFirst(headers: rcp.ResponseHeaders, name: string): string {
  const val = headers[name];
  if (typeof val === 'string') {
    return val;
  }
  if (Array.isArray(val) && val.length > 0 && typeof val[0] === 'string') {
    return val[0];
  }
  return '';
}

function resolveLocation(baseUrl: string, location: string): string | null {
  const loc = location.trim();
  if (loc.length === 0) {
    return null;
  }
  if (loc.startsWith('https://') || loc.startsWith('http://')) {
    return loc;
  }
  if (loc.startsWith('//')) {
    return `https:${loc}`;
  }
  const host = extractHost(baseUrl);
  if (host === null) {
    return null;
  }
  if (loc.startsWith('/')) {
    return `https://${host}${loc}`;
  }
  return null;
}

interface ActiveRcpRequest {
  session: rcp.Session;
  request: rcp.Request;
}

interface CacheFileEntry {
  path: string;
  size: number;
  mtime: number;
}

class CatalogHost {
  private files: string[] = [];
  private file: fs.File | null = null;
  private ticket: string = '';
  private operations: Promise<void> = Promise.resolve();
  private lastPositionSentAt: number = 0;
  private fetchSession: rcp.Session | null = null;
  private redirectSession: rcp.Session | null = null;
  private activeRequests: Map<string, ActiveRcpRequest> = new Map();
  private cancelledKeys: Set<string> = new Set();
  private cacheDir: string = '';

  setCacheDir(dir: string): void {
    if (dir.trim().length > 0) {
      this.cacheDir = dir;
    }
  }

  private ensureSubDir(subDir: string): string | null {
    if (this.cacheDir.length === 0) {
      return null;
    }
    const base = `${this.cacheDir}/xianqi_net_cache`;
    const target = `${base}/${subDir}`;
    try {
      if (!fs.accessSync(base)) {
        fs.mkdirSync(base);
      }
      if (!fs.accessSync(target)) {
        fs.mkdirSync(target);
      }
      return target;
    } catch (_) {
      return null;
    }
  }

  private readCacheBytes(subDir: string, fileName: string): ArrayBuffer | null {
    if (this.cacheDir.length === 0) {
      return null;
    }
    const path = `${this.cacheDir}/xianqi_net_cache/${subDir}/${fileName}`;
    try {
      if (!fs.accessSync(path)) {
        return null;
      }
      const stat = fs.statSync(path);
      const ageMs = Date.now() - stat.mtime * 1000;
      if (stat.size <= 0 || ageMs < 0 || ageMs > NET_CACHE_TTL_MS) {
        fs.unlinkSync(path);
        return null;
      }
      const file = fs.openSync(path, fs.OpenMode.READ_ONLY);
      try {
        const buffer = new ArrayBuffer(stat.size);
        fs.readSync(file.fd, buffer);
        return buffer;
      } finally {
        fs.closeSync(file.fd);
      }
    } catch (_) {
      return null;
    }
  }

  private writeCacheBytes(subDir: string, fileName: string, data: ArrayBuffer, maxBytes: number): void {
    const dir = this.ensureSubDir(subDir);
    if (dir === null || data.byteLength <= 0) {
      return;
    }
    const target = `${dir}/${fileName}`;
    const tmp = `${target}.${Date.now()}.tmp`;
    try {
      const file = fs.openSync(tmp, fs.OpenMode.READ_WRITE | fs.OpenMode.CREATE | fs.OpenMode.TRUNC);
      try {
        fs.writeSync(file.fd, data);
      } finally {
        fs.closeSync(file.fd);
      }
      fs.renameSync(tmp, target);
      this.pruneCacheDir(dir, maxBytes);
    } catch (_) {
      try {
        if (fs.accessSync(tmp)) {
          fs.unlinkSync(tmp);
        }
      } catch (_ignored) {
      }
    }
  }

  private pruneCacheDir(dir: string, maxBytes: number): void {
    try {
      const names = fs.listFileSync(dir);
      const entries: CacheFileEntry[] = [];
      let total = 0;
      for (const name of names) {
        if (name.endsWith('.tmp')) {
          continue;
        }
        const path = `${dir}/${name}`;
        try {
          const stat = fs.statSync(path);
          total += stat.size;
          entries.push({ path, size: stat.size, mtime: stat.mtime });
        } catch (_) {
        }
      }
      if (total <= maxBytes) {
        return;
      }
      entries.sort((a, b) => a.mtime - b.mtime);
      for (const entry of entries) {
        try {
          fs.unlinkSync(entry.path);
          total -= entry.size;
          if (total <= maxBytes) {
            break;
          }
        } catch (_) {
        }
      }
    } catch (_) {
    }
  }

  private getFetchSession(): rcp.Session {
    if (this.fetchSession === null) {
      this.fetchSession = rcp.createSession({
        connectionConfiguration: {
          maxConnectionsPerHost: 6,
          maxTotalConnections: 16,
        },
        requestConfiguration: {
          transfer: {
            autoRedirect: false,
            timeout: { connectMs: 6000, transferMs: 10000 },
          },
        },
      });
    }
    return this.fetchSession;
  }

  private getRedirectSession(): rcp.Session {
    if (this.redirectSession === null) {
      this.redirectSession = rcp.createSession({
        connectionConfiguration: {
          maxConnectionsPerHost: 6,
          maxTotalConnections: 8,
        },
        requestConfiguration: {
          transfer: {
            autoRedirect: false,
            timeout: { connectMs: 6000, transferMs: 8000 },
          },
        },
      });
    }
    return this.redirectSession;
  }

  send(command: string, key: string, value: string): void {
    if (command === 'search') {
      const emptyHeaders: Record<string, string> = {};
      const searchHost = extractHost(value) ?? '';
      this.fetchBody('search', key, value, searchHost, emptyHeaders).catch(() => {
        if (!this.cancelledKeys.delete(key)) {
          nativeHost.catalogEvent('search', key, '');
        }
      });
    } else if (command === 'fetch') {
      this.handleFetch(key, value).catch(() => {
        if (!this.cancelledKeys.delete(key)) {
          nativeHost.catalogEvent('fetch', key, '');
        }
      });
    } else if (command === 'cancelFetch') {
      const active = this.activeRequests.get(key);
      if (active !== undefined) {
        this.cancelledKeys.add(key);
        this.activeRequests.delete(key);
        try {
          active.session.cancel(active.request);
        } catch (_) {
          // Ignore already-finished request cancellation errors.
        }
      }
    } else if (command === 'pick') {
      this.pick().catch(() => nativeHost.catalogEvent('pickerError', '', ''));
    } else if (command === 'play' || command === 'playUrl' || command === 'pause' || command === 'resume') {
      if (command === 'play' || command === 'playUrl') {
        this.ticket = key;
      }
      this.operations = this.operations.then(() => this.control(command, key, value))
        .catch(() => this.finish(key, 'failed'));
    }
  }

  private async handleFetch(key: string, rawPayload: string): Promise<void> {
    const spec = JSON.parse(rawPayload) as FetchSpecPayload;
    const url = typeof spec.url === 'string' ? spec.url : '';
    const mode = typeof spec.mode === 'string' ? spec.mode : 'body';
    if (!isSafePublicHttpsUrl(url)) {
      throw new Error('Unsafe URL');
    }
    const host = extractHost(url);
    const isCoverFetch = mode === 'base64';
    if (host === null || (isCoverFetch ? !isAllowedCoverUrl(url, host) : !ALLOWED_FETCH_HOSTS.includes(host))) {
      throw new Error('Unknown catalog');
    }
    const headers = sanitizeHeaders(spec.headers, host, !isCoverFetch);
    if (mode === 'resolve_redirect') {
      const resolved = await this.resolveRedirect(key, url, headers);
      if (this.cancelledKeys.delete(key)) {
        return;
      }
      nativeHost.catalogEvent('fetch', key, resolved);
    } else if (isCoverFetch) {
      await this.fetchCoverBase64('fetch', key, url, headers);
    } else {
      await this.fetchBody('fetch', key, url, host, headers);
    }
  }

  private async fetchCoverBase64(
    eventName: string,
    key: string,
    url: string,
    headers: Record<string, string>
  ): Promise<void> {
    if (this.cancelledKeys.delete(key)) {
      return;
    }
    const fileName = `${cacheKeyHex(url)}.img`;
    const cached = this.readCacheBytes('covers', fileName);
    if (cached !== null) {
      if (this.cancelledKeys.delete(key)) {
        return;
      }
      nativeHost.catalogEvent(eventName, key, bytesToBase64(cached));
      return;
    }
    const session = this.getFetchSession();
    const reqHeaders: rcp.RequestHeaders = {};
    for (const k of Object.keys(headers)) {
      reqHeaders[k] = headers[k];
    }
    const request = new rcp.Request(url, 'GET', reqHeaders);
    this.activeRequests.set(key, { session, request });
    try {
      const response = await session.fetch(request);
      if (this.cancelledKeys.delete(key)) {
        return;
      }
      let body = '';
      if (response.statusCode === 200 && response.body !== undefined) {
        const mime = getHeaderValueIgnoreCase(response.headers, 'content-type').toLowerCase();
        const mimeOk = mime.length === 0 || mime.startsWith('image/') || mime.startsWith('application/octet-stream');
        if (mimeOk && response.body.byteLength > 0 && response.body.byteLength <= COVER_MAX_BYTES) {
          this.writeCacheBytes('covers', fileName, response.body, COVER_CACHE_BUDGET_BYTES);
          body = bytesToBase64(response.body);
        }
      }
      nativeHost.catalogEvent(eventName, key, body);
    } finally {
      const current = this.activeRequests.get(key);
      if (current !== undefined && current.request === request) {
        this.activeRequests.delete(key);
      }
    }
  }

  private async fetchBody(
    eventName: string,
    key: string,
    url: string,
    host: string,
    headers: Record<string, string>
  ): Promise<void> {
    if (!isSafePublicHttpsUrl(url)) {
      throw new Error('Unsafe URL');
    }
    if (!ALLOWED_FETCH_HOSTS.includes(host)) {
      throw new Error('Unknown catalog');
    }
    if (this.cancelledKeys.delete(key)) {
      return;
    }
    const isLyric = isNeteaseLyricUrl(url, host);
    const lyricFile = isLyric ? `${cacheKeyHex(url)}.lrc` : '';
    if (isLyric) {
      const cached = this.readCacheBytes('lyrics', lyricFile);
      if (cached !== null) {
        const text = this.decodeUtf8(cached);
        if (text.length > 0) {
          if (this.cancelledKeys.delete(key)) {
            return;
          }
          nativeHost.catalogEvent(eventName, key, text);
          return;
        }
      }
    }
    const session = this.getFetchSession();
    const reqHeaders: rcp.RequestHeaders = {};
    for (const k of Object.keys(headers)) {
      reqHeaders[k] = headers[k];
    }
    const request = new rcp.Request(url, 'GET', reqHeaders);
    this.activeRequests.set(key, { session, request });
    try {
      const response = await session.fetch(request);
      if (this.cancelledKeys.delete(key)) {
        return;
      }
      let body = '';
      if (response.statusCode === 200 &&
        (response.body === undefined || response.body.byteLength <= 2000000)) {
        body = response.toString() ?? '';
        if (isLyric && response.body !== undefined && body.includes('"lrc"')) {
          this.writeCacheBytes('lyrics', lyricFile, response.body, LYRICS_CACHE_BUDGET_BYTES);
        }
      }
      nativeHost.catalogEvent(eventName, key, body);
    } finally {
      const current = this.activeRequests.get(key);
      if (current !== undefined && current.request === request) {
        this.activeRequests.delete(key);
      }
    }
  }

  private decodeUtf8(buffer: ArrayBuffer): string {
    const bytes = new Uint8Array(buffer);
    let out = '';
    let i = 0;
    while (i < bytes.length) {
      const b0 = bytes[i++];
      if (b0 < 0x80) {
        out += String.fromCharCode(b0);
      } else if ((b0 & 0xe0) === 0xc0 && i < bytes.length) {
        const b1 = bytes[i++];
        out += String.fromCharCode(((b0 & 0x1f) << 6) | (b1 & 0x3f));
      } else if ((b0 & 0xf0) === 0xe0 && i + 1 < bytes.length) {
        const b1 = bytes[i++];
        const b2 = bytes[i++];
        out += String.fromCharCode(((b0 & 0x0f) << 12) | ((b1 & 0x3f) << 6) | (b2 & 0x3f));
      } else if ((b0 & 0xf8) === 0xf0 && i + 2 < bytes.length) {
        const b1 = bytes[i++];
        const b2 = bytes[i++];
        const b3 = bytes[i++];
        const cp = ((b0 & 0x07) << 18) | ((b1 & 0x3f) << 12) | ((b2 & 0x3f) << 6) | (b3 & 0x3f);
        const offset = cp - 0x10000;
        out += String.fromCharCode(0xd800 + (offset >>> 10), 0xdc00 + (offset & 0x3ff));
      }
    }
    return out;
  }

  private async resolveRedirect(key: string, initialUrl: string, headers: Record<string, string>): Promise<string> {
    const session = this.getRedirectSession();
    let current = initialUrl;
    for (let hop = 0; hop < 5; hop++) {
      if (this.cancelledKeys.has(key) || !isSafePublicHttpsUrl(current)) {
        return '';
      }
      const reqHeaders: rcp.RequestHeaders = { 'Range': 'bytes=0-255' };
      for (const k of Object.keys(headers)) {
        reqHeaders[k] = headers[k];
      }
      const request = new rcp.Request(current, 'GET', reqHeaders);
      this.activeRequests.set(key, { session, request });
      let response: rcp.Response;
      try {
        response = await session.fetch(request);
      } finally {
        const active = this.activeRequests.get(key);
        if (active !== undefined && active.request === request) {
          this.activeRequests.delete(key);
        }
      }
      if (this.cancelledKeys.has(key)) {
        return '';
      }
      const code = response.statusCode;
      if (code === 200 || code === 206) {
        const contentType = headerFirst(response.headers, 'content-type').toLowerCase().split(';')[0];
        const okType = contentType.startsWith('audio/') || contentType === 'application/octet-stream';
        const hasBytes = response.body !== undefined && response.body.byteLength > 0;
        return okType && hasBytes ? current : '';
      }
      if (code === 301 || code === 302 || code === 303 || code === 307 || code === 308) {
        const location = headerFirst(response.headers, 'location');
        const nextRaw = resolveLocation(current, location);
        if (nextRaw === null) {
          return '';
        }
        const nextHost = extractHost(nextRaw);
        if (nextHost === null || (!nextHost.endsWith('.music.126.net') && !nextHost.endsWith('.music.163.com'))) {
          return '';
        }
        const upgraded = nextRaw.startsWith('http://') ? `https://${nextRaw.substring(7)}` : nextRaw;
        if (!isSafePublicHttpsUrl(upgraded)) {
          return '';
        }
        current = upgraded;
        continue;
      }
      return '';
    }
    return '';
  }

  private async pick(): Promise<void> {
    const selection = await new picker.AudioViewPicker().select({ maxSelectNumber: 20 });
    for (const uri of selection) {
      if (this.files.includes(uri)) {
        continue;
      }
      const file = await fs.open(uri, fs.OpenMode.READ_ONLY);
      try {
        this.files.push(uri);
        nativeHost.catalogEvent('file', this.files.length.toString(), file.name);
      } finally {
        await fs.close(file);
      }
    }
  }

  private async reset(player: media.AVPlayer): Promise<void> {
    player.off('stateChange');
    player.off('error');
    player.off('timeUpdate');
    this.lastPositionSentAt = 0;
    try {
      if (player.state !== 'idle') {
        await player.reset();
      }
    } finally {
      const file = this.file;
      this.file = null;
      if (file !== null) {
        await fs.close(file);
      }
    }
  }

  private finish(key: string, state: string): void {
    if (this.ticket !== key) {
      return;
    }
    this.ticket = '';
    nativeHost.catalogEvent('state', key, state);
    const player = PlayerSingleton.getInstance().getCurrentPlayer();
    if (player !== null) {
      this.operations = this.operations.then(() => this.reset(player)).catch(() => {});
    }
  }

  private attachListeners(player: media.AVPlayer, key: string): void {
    player.on('error', () => this.finish(key, 'failed'));
    player.on('timeUpdate', (timeMs: number) => {
      if (key !== this.ticket || !Number.isFinite(timeMs)) {
        return;
      }
      const now = Date.now();
      if (now - this.lastPositionSentAt < 400) {
        return;
      }
      this.lastPositionSentAt = now;
      nativeHost.catalogEvent('position', key, Math.max(0, Math.floor(timeMs)).toString());
    });
    player.on('stateChange', (state: media.AVPlayerState) => {
      if (key !== this.ticket) {
        return;
      }
      if (state === 'initialized') {
        player.prepare().catch(() => this.finish(key, 'failed'));
      } else if (state === 'prepared') {
        player.play().catch(() => this.finish(key, 'failed'));
      } else if (state === 'paused' || state === 'playing') {
        nativeHost.catalogEvent('state', key, state);
      } else if (state === 'completed' || state === 'error') {
        this.finish(key, state === 'completed' ? 'ended' : 'failed');
      }
    });
  }

  private async control(command: string, key: string, value: string): Promise<void> {
    const player = await PlayerSingleton.getInstance().getOrCreatePlayer();
    if (key !== this.ticket) {
      return;
    }
    if (command === 'pause') {
      if (player.state === 'playing') {
        await player.pause();
      }
      return;
    }
    if (command === 'resume') {
      if (player.state === 'paused') {
        await player.play();
      }
      return;
    }
    await this.reset(player);
    if (key !== this.ticket) {
      return;
    }
    if (command === 'playUrl') {
      const spec = JSON.parse(value) as FetchSpecPayload;
      const url = typeof spec.url === 'string' ? spec.url : '';
      if (!isSafePublicHttpsUrl(url) || extractPath(url).endsWith(KUWO_VIP_NOTICE_PATH)) {
        throw new Error('Unsafe stream URL');
      }
      const headers = sanitizeHeaders(spec.headers, extractHost(url), false);
      this.attachListeners(player, key);
      if (Object.keys(headers).length > 0) {
        const mediaSource = media.createMediaSourceWithUrl(url, headers);
        await player.setMediaSource(mediaSource);
      } else {
        player.url = url;
      }
      return;
    }
    const uri = this.files[Number(value) - 1];
    if (!uri) {
      throw new Error('File unavailable');
    }
    this.file = await fs.open(uri, fs.OpenMode.READ_ONLY);
    if (key !== this.ticket) {
      return;
    }
    this.attachListeners(player, key);
    player.fdSrc = { fd: this.file.fd };
  }
}

export const catalogHost = new CatalogHost();
