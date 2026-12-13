package com.nikhilamin.cooknote.account;

import java.io.Serial;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * The signed-in account as stored in the session (data-model.md, Non-persistent models). It holds
 * no username and no password, so a rename never leaves stale data in a session. Its name is the
 * internal ID, which makes the Spring Session principal-name index the account ID (research R2).
 */
public record AccountPrincipal(UUID id, String role) implements UserDetails {

    @Serial
    private static final long serialVersionUID = 1L;

    public boolean isAdmin() {
        return UserAccount.ROLE_ADMIN.equals(role);
    }

    @Override
    public String getUsername() {
        return id.toString();
    }

    /** Never holds a password; verification uses the stored hash at login only. */
    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
