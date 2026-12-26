package com.dropzone.membership.dto;

import java.util.UUID;

/** Internal identity resolved by a trusted caller, never a client credential. */
public record MemberScope(UUID roomId, UUID sessionId, UUID membershipId) {
}
