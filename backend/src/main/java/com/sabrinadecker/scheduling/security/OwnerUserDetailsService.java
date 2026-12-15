package com.sabrinadecker.scheduling.security;

import com.sabrinadecker.scheduling.repository.OwnerUserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class OwnerUserDetailsService implements UserDetailsService {

    private final OwnerUserRepository ownerUserRepository;

    public OwnerUserDetailsService(OwnerUserRepository ownerUserRepository) {
        this.ownerUserRepository = ownerUserRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        return ownerUserRepository
                .findByUsernameIgnoreCase(username)
                .map(OwnerUserDetails::new)
                .orElseThrow(() -> new UsernameNotFoundException("Owner not found: " + username));
    }
}
