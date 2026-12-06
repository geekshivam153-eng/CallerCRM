import { UserRole } from '../utils/jwt';

export interface AuthContext {
  userId: string;
  callerId: string | null;
  branchId: string | null;
  branchCode: string | null;
  tenantSchemaName: string | null;
  role: UserRole;
  deviceId: string | null;
  sessionExpiresAtEpochMs: number;
}

declare global {
  namespace Express {
    interface Request {
      auth?: AuthContext;
      effectiveBranch?: {
        branchId: string;
        branchCode: string;
        branchName: string;
        timezone: string;
        tenantSchemaName: string | null;
      };
    }
  }
}
