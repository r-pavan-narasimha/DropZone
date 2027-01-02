package com.dropzone.membership.dto;

import java.util.UUID;

public record MembershipChange(UUID roomId, UUID membershipId, String displayName, boolean joined) {}
