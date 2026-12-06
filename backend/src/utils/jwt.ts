import jwt from 'jsonwebtoken';
import { env } from '../config/env';

export type UserRole = 'SUPER_ADMIN' | 'BRANCH_ADMIN' | 'CALLER';

export interface AccessTokenClaims {
  sub: string; // user_id
  callerId: string | null;
  branchId: string | null;
  branchCode: string | null;
  role: UserRole;
  deviceId: string | null;
  sessionExpiresAtEpochMs: number;
  iat?: number;
  exp?: number;
}

export function signAccessToken(claims: Omit<AccessTokenClaims, 'iat' | 'exp'>): string {
  const nowSec = Math.floor(Date.now() / 1000);
  const expiresSec = Math.max(nowSec + 60, Math.floor(claims.sessionExpiresAtEpochMs / 1000));
  const ttlSec = expiresSec - nowSec;

  return jwt.sign(claims, env.JWT_SECRET, {
    algorithm: 'HS256',
    expiresIn: ttlSec,
  });
}

export function verifyAccessToken(token: string): AccessTokenClaims {
  return jwt.verify(token, env.JWT_SECRET, {
    algorithms: ['HS256'],
  }) as AccessTokenClaims;
}
