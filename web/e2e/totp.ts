import { createHmac } from 'node:crypto';

/** What an authenticator app shows for [base32] (RFC 6238: HMAC-SHA1, 6 digits, 30 s), [offset] steps from now. */
export function totp(base32: string, offset = 0): string {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  let bits = '';
  for (const char of base32.replace(/\s/g, '')) bits += alphabet.indexOf(char).toString(2).padStart(5, '0');
  const key = Buffer.from(bits.match(/.{8}/g)?.map((byte) => parseInt(byte, 2)) ?? []);
  const step = Buffer.alloc(8);
  step.writeBigUInt64BE(BigInt(Math.floor(Date.now() / 30_000) + offset));
  const hash = createHmac('sha1', key).update(step).digest();
  const start = (hash[hash.length - 1] ?? 0) & 0x0f;
  return ((hash.readUInt32BE(start) & 0x7fffffff) % 1_000_000).toString().padStart(6, '0');
}
