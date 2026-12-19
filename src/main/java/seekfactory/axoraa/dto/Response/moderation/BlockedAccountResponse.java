package seekfactory.axoraa.dto.Response.moderation;

import java.time.Instant;

/** An account the signed-in user blocked; manufacturer fields are set when it owns a factory. */
public record BlockedAccountResponse(String userId, String name, String avatarUrl,
                                     String manufacturerId, String manufacturerName, Instant blockedAt) {}