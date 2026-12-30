package com.gaurav.ticketing.service;

import com.gaurav.ticketing.dto.auth.AuthResponse;
import com.gaurav.ticketing.dto.auth.LoginRequest;
import com.gaurav.ticketing.dto.auth.RegisterRequest;
import com.gaurav.ticketing.dto.auth.RegisterResponse;
import com.gaurav.ticketing.entity.AppUser;
import com.gaurav.ticketing.entity.UserRole;
import com.gaurav.ticketing.exception.ConflictException;
import com.gaurav.ticketing.repository.AppUserRepository;
import com.gaurav.ticketing.security.JwtService;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthService(
            AppUserRepository appUserRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtService jwtService
    ) {
        this.appUserRepository = appUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (appUserRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException(
                    "EMAIL_ALREADY_REGISTERED",
                    "An account with this email already exists"
            );
        }

        String passwordHash = passwordEncoder.encode(request.password());
        AppUser user = AppUser.create(normalizedEmail, passwordHash, UserRole.USER);

        try {
            AppUser saved = appUserRepository.saveAndFlush(user);
            return RegisterResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(
                    "EMAIL_ALREADY_REGISTERED",
                    "An account with this email already exists"
            );
        }
    }

    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
        );
        UserDetails principal = (UserDetails) authentication.getPrincipal();
        String token = jwtService.generateAccessToken(principal);
        return AuthResponse.bearer(token, jwtService.getExpirationMs());
    }
}
