package com.kulvriksha.user;

/** Authenticated caller, reloaded from the database on every request so role/active changes apply immediately. */
public record UserPrincipal(Long id, String phone, Role role, Long personId) {
    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public static UserPrincipal of(User u) {
        return new UserPrincipal(u.getId(), u.getPhone(), u.getRole(), u.getPersonId());
    }
}
