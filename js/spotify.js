// Spotify remote control through the Web API, signed in with PKCE so no
// secret lives in the app. Spotify itself plays in the Spotify app.

const CLIENT_ID = "f8051a9ff0dd440cac83d255a3991b56";
const SCOPES = "user-read-playback-state user-modify-playback-state user-read-currently-playing";
const TOKEN_KEY = "c25k-spotify";
const PKCE_KEY = "c25k-spotify-pkce";
const REFRESH_EARLY_MS = 60000;
const RECENT_VOLUME_MS = 3000;
const NO_PLAYER = "Open Spotify on this tablet and start a song first.";

export class SpotifyError extends Error {}

// Must match the address registered with Spotify, so drop any index.html.
function redirectUri() {
  return location.origin + location.pathname.replace(/index\.html$/, "");
}

function base64url(bytes) {
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function randomString(length) {
  return base64url(crypto.getRandomValues(new Uint8Array(length)));
}

function loadTokens() {
  try {
    return JSON.parse(localStorage.getItem(TOKEN_KEY));
  } catch {
    return null;
  }
}

function saveTokens(tokens) {
  try {
    if (tokens) localStorage.setItem(TOKEN_KEY, JSON.stringify(tokens));
    else localStorage.removeItem(TOKEN_KEY);
  } catch {
    // Storage blocked: stays connected until the app closes.
  }
}

export class SpotifyRemote {
  constructor() {
    this.tokens = loadTokens();
  }

  get connected() {
    return Boolean(this.tokens);
  }

  async authorizeUrl() {
    const verifier = randomString(48);
    const state = randomString(16);
    const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(verifier));
    sessionStorage.setItem(PKCE_KEY, JSON.stringify({ verifier, state }));
    const params = new URLSearchParams({
      client_id: CLIENT_ID,
      response_type: "code",
      redirect_uri: redirectUri(),
      scope: SCOPES,
      code_challenge_method: "S256",
      code_challenge: base64url(new Uint8Array(digest)),
      state,
    });
    return `https://accounts.spotify.com/authorize?${params}`;
  }

  async connect() {
    location.assign(await this.authorizeUrl());
  }

  // Run on startup. Returns a message for the runner, or null.
  async finishConnect() {
    const params = new URLSearchParams(location.search);
    if (!params.has("code") && !params.has("error")) return null;
    history.replaceState(null, "", redirectUri());
    let pkce = null;
    try {
      pkce = JSON.parse(sessionStorage.getItem(PKCE_KEY));
    } catch {
      // Treated as a mismatch below.
    }
    sessionStorage.removeItem(PKCE_KEY);
    if (params.has("error")) return "Spotify wasn't connected.";
    if (pkce?.state !== params.get("state")) return "Spotify sign-in didn't match. Try connecting again.";
    try {
      await this.requestToken({
        grant_type: "authorization_code",
        code: params.get("code"),
        redirect_uri: redirectUri(),
        code_verifier: pkce.verifier,
      });
      return "Spotify connected.";
    } catch {
      return "Couldn't finish connecting to Spotify. Try again.";
    }
  }

  async requestToken(fields) {
    const response = await fetch("https://accounts.spotify.com/api/token", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({ client_id: CLIENT_ID, ...fields }),
    });
    if (!response.ok) throw new SpotifyError("Spotify sign-in failed.");
    const body = await response.json();
    this.tokens = {
      access: body.access_token,
      refresh: body.refresh_token ?? this.tokens?.refresh,
      expiresAt: Date.now() + body.expires_in * 1000,
    };
    saveTokens(this.tokens);
  }

  disconnect() {
    this.tokens = null;
    saveTokens(null);
  }

  async accessToken() {
    if (Date.now() > this.tokens.expiresAt - REFRESH_EARLY_MS) {
      try {
        await this.requestToken({ grant_type: "refresh_token", refresh_token: this.tokens.refresh });
      } catch {
        this.disconnect();
        throw new SpotifyError("Spotify needs connecting again, before your next run.");
      }
    }
    return this.tokens.access;
  }

  async call(method, path, retry = true) {
    if (!this.tokens) throw new SpotifyError("Spotify isn't connected.");
    const response = await fetch(`https://api.spotify.com/v1/me/player${path}`, {
      method,
      headers: { Authorization: `Bearer ${await this.accessToken()}` },
    });
    if (response.status === 401 && retry) {
      this.tokens.expiresAt = 0;
      return this.call(method, path, false);
    }
    if (response.ok) {
      const text = await response.text();
      return text ? JSON.parse(text) : null;
    }
    if (response.status === 404) throw new SpotifyError(NO_PLAYER);
    if (response.status === 403) throw new SpotifyError("Spotify didn't allow that on this device.");
    if (response.status === 401) {
      throw new SpotifyError("Spotify sign-in stopped working. Disconnect Spotify, then connect it again.");
    }
    throw new SpotifyError(`Spotify didn't respond (error ${response.status}). Try again.`);
  }

  // Null when nothing is playing on any device.
  state() {
    return this.call("GET", "");
  }

  async togglePlay() {
    const state = await this.state();
    if (!state) throw new SpotifyError(NO_PLAYER);
    await this.call("PUT", state.is_playing ? "/pause" : "/play");
    return !state.is_playing;
  }

  next() {
    return this.call("POST", "/next");
  }

  previous() {
    return this.call("POST", "/previous");
  }

  // Taps queue up, and each builds on the last one sent, because Spotify
  // can report the old volume for a moment after a change.
  changeVolume(change) {
    this.volumeQueue = (this.volumeQueue ?? Promise.resolve())
      .catch(() => {})
      .then(() => this.applyVolume(change));
    return this.volumeQueue;
  }

  async applyVolume(change) {
    const state = await this.state();
    if (!state?.device) throw new SpotifyError(NO_PLAYER);
    if (state.device.supports_volume === false) {
      throw new SpotifyError("This device doesn't allow volume changes from the app. Use the tablet's buttons.");
    }
    const recent = this.lastVolume && Date.now() - this.lastVolume.at < RECENT_VOLUME_MS;
    const current = recent ? this.lastVolume.value : (state.device.volume_percent ?? 50);
    const volume = Math.min(100, Math.max(0, current + change));
    await this.call("PUT", `/volume?volume_percent=${volume}`);
    this.lastVolume = { value: volume, at: Date.now() };
    return volume;
  }
}
