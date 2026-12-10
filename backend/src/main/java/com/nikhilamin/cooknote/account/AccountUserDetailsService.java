package com.nikhilamin.cooknote.account;

import java.io.Serial;
import java.util.Collection;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads an account for login by username, ignoring case (FR-007). The returned details carry the
 * stored hash only so the {@code DaoAuthenticationProvider} can verify the password; the session
 * receives just the {@link AccountPrincipal} (see {@code SessionSignIn}).
 */
@Service
public class AccountUserDetailsService implements UserDetailsService {

    private final UserAccountRepository accounts;

    public AccountUserDetailsService(UserAccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) {
        return accounts.findByUsernameIgnoreCase(username)
                .map(account -> new VerifiableAccount(
                        new AccountPrincipal(account.getId(), account.getRole()),
                        account.getUsername(),
                        account.getPasswordHash()))
                .orElseThrow(() -> new UsernameNotFoundException("Unknown account"));
    }

    /** Principal plus stored hash, used only during authentication. The hash is erased afterwards. */
    public static final class VerifiableAccount implements UserDetails, CredentialsContainer {

        @Serial
        private static final long serialVersionUID = 1L;

        private final AccountPrincipal principal;
        private final String storedUsername;
        private String passwordHash;

        VerifiableAccount(AccountPrincipal principal, String storedUsername, String passwordHash) {
            this.principal = principal;
            this.storedUsername = storedUsername;
            this.passwordHash = passwordHash;
        }

        public AccountPrincipal principal() {
            return principal;
        }

        /** The username as stored (e.g. "Cook_Book" for a login typed as "cook_book"). */
        public String storedUsername() {
            return storedUsername;
        }

        @Override
        public String getUsername() {
            return principal.getUsername();
        }

        @Override
        public String getPassword() {
            return passwordHash;
        }

        @Override
        public Collection<? extends GrantedAuthority> getAuthorities() {
            return principal.getAuthorities();
        }

        @Override
        public void eraseCredentials() {
            passwordHash = null;
        }

        @Override
        public String toString() {
            return "VerifiableAccount[id=" + principal.id() + "]";
        }
    }
}
