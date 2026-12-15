package com.sabrinadecker.scheduling.security;

import com.sabrinadecker.scheduling.domain.OwnerUser;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public class OwnerUserDetails implements UserDetails {

    private final OwnerUser owner;
    private final String passwordHash;

    public OwnerUserDetails(OwnerUser owner) {
        this.owner = owner;
        // Never null for Spring Security matching; empty hash cannot match a real password.
        this.passwordHash = owner.getPasswordHash() != null ? owner.getPasswordHash() : "";
    }

    public OwnerUser getOwner() {
        return owner;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_OWNER"));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return owner.getUsername();
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}
