import type { Member } from './rooms';

export interface ChatMessage {
  messageId: string;
  clientMessageId: string;
  roomId: string;
  seq: string;
  author: Member;
  text: string;
  createdAt: string;
}

export interface History {
  items: ChatMessage[];
  highWaterSeq: string;
  hasMore: boolean;
}

export type ChatEvent = { roomId: string; occurredAt: string } & (
  | { type: 'MESSAGE_CREATED'; data: ChatMessage }
  | {
      type: 'PRESENCE_CHANGED';
      data: {
        membershipId: string;
        status: 'ONLINE' | 'OFFLINE' | 'JOINED' | 'LEFT';
        displayName: string | null;
      };
    }
  | {
      type: 'MESSAGE_ACCEPTED';
      data: { clientMessageId: string; messageId: string; seq: string };
    }
  | {
      type: 'MESSAGE_REJECTED';
      data: {
        clientMessageId: string;
        code: string;
        retryAfterSeconds?: number;
      };
    }
);
