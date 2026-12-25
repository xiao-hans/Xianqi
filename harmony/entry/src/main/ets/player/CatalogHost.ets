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
      this.fetchBody('search', key, value, {}).catch(() => {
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
    if (host === null || !ALLOWED_FETCH_HOSTS.includes(host)) {
      throw new Error('Unknown catalog');
    }
    const headers = sanitizeHeaders(spec.headers, host, true);
    if (mode === 'resolve_redirect') {
      const resolved = await this.resolveRedirect(key, url, headers);
      if (this.cancelledKeys.delete(key)) {
        return;
      }
      nativeHost.catalogEvent('fetch', key, resolved);
    } else {
      await this.fetchBody('fetch', key, url, headers);
    }
  }

  private async fetchBody(
    eventName: string,
    key: string,
    url: string,
    headers: Record<string, string>
  ): Promise<void> {
    if (!isSafePublicHttpsUrl(url)) {
      throw new Error('Unsafe URL');
    }
    const host = extractHost(url);
    if (host === null || !ALLOWED_FETCH_HOSTS.includes(host)) {
      throw new Error('Unknown catalog');
    }
    if (this.cancelledKeys.delete(key)) {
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
      if (response.statusCode === 200 &&
        (response.body === undefined || response.body.byteLength <= 2000000)) {
        body = response.toString() ?? '';
      }
      nativeHost.catalogEvent(eventName, key, body);
    } finally {
      const current = this.activeRequests.get(key);
      if (current !== undefined && current.request === request) {
        this.activeRequests.delete(key);
      }
    }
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
