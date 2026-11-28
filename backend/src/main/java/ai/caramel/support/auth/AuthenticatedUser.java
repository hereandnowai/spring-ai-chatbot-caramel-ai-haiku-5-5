package ai.caramel.support.auth;

import java.util.UUID;

/**
 * The signed-in principal (002 data model). Immutable. Only {@link #id()} is passed to the chat
 * service (Constitution V); the email is for the page header and never for logs.
 */
public record AuthenticatedUser(UUID id, String email) {
}
