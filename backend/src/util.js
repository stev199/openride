import crypto from 'node:crypto';

// Tiny in-memory rate limiter: key -> array of timestamps
const buckets = new Map();

export function rateLimit({ windowMs = 60_000, max = 30 } = {}) {
  return (req, res, next) => {
    const key = req.ip || 'anon';
    const now = Date.now();
    const arr = (buckets.get(key) || []).filter((t) => now - t < windowMs);
    if (arr.length >= max) {
      return res.status(429).json({ error: 'Too many requests. Try again later.' });
    }
    arr.push(now);
    buckets.set(key, arr);
    next();
  };
}

// In dev/CI mode the OTP is returned in the response so the demo app and
// instrumented tests can complete login without an SMS gateway.
export function makeOtp(devMode) {
  const code = String(100000 + Math.floor(Math.random() * 900000));
  return { code, devReturn: !!devMode };
}

export function makeToken(len = 24) {
  return crypto.randomBytes(len).toString('hex');
}

export function makePin() {
  return String(1000 + Math.floor(Math.random() * 9000));
}

export function nowSec() {
  return Math.floor(Date.now() / 1000);
}

// Simple fixed-lag JWT (HS256) without external deps in hot path — we sign with crypto.
const SECRET = process.env.JWT_SECRET || 'openride-dev-secret';

function b64url(buf) {
  return Buffer.from(buf).toString('base64').replace(/=+$/, '').replace(/\+/g, '-').replace(/\//g, '_');
}

export function signJwt(payload) {
  const header = b64url(JSON.stringify({ alg: 'HS256', typ: 'JWT' }));
  const body = b64url(JSON.stringify({ ...payload, iat: Math.floor(Date.now() / 1000) }));
  const sig = b64url(crypto.createHmac('sha256', SECRET).update(`${header}.${body}`).digest());
  return `${header}.${body}.${sig}`;
}

export function verifyJwt(token) {
  try {
    const [header, body, sig] = token.split('.');
    const expect = b64url(crypto.createHmac('sha256', SECRET).update(`${header}.${body}`).digest());
    if (sig !== expect) return null;
    const payload = JSON.parse(Buffer.from(body.replace(/-/g, '+').replace(/_/g, '/'), 'base64').toString());
    if (payload.exp && payload.exp < Math.floor(Date.now() / 1000)) return null;
    return payload;
  } catch {
    return null;
  }
}
