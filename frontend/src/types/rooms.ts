export interface Member {
  membershipId: string;
  displayName: string;
  joinedAt: string;
  owner: boolean;
  online?: boolean;
}
export interface Room {
  roomId: string;
  code: string;
  self: Member;
  createdAt: string;
  expiresAt: string;
  serverTime: string;
  lastSeq: string;
  usedBytes: number;
  reservedBytes: number;
}
export interface Participants {
  items: Member[];
  snapshotAt: string;
  onlineMembershipIds: string[];
}
export interface Session {
  csrfToken: string;
  sessionExpiresAt: string;
  serverTime: string;
}
export type ExitAction = 'leave' | 'close';
