package com.payflow.service;

import com.payflow.domain.entity.User;
import com.payflow.domain.enums.Role;
import com.payflow.dto.AuthDtos.*;
import com.payflow.repository.UserRepository;
import com.payflow.security.JwtTokenProvider;
import com.payflow.security.PayflowUserDetails;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider jwtTokenProvider;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtTokenProvider jwtTokenProvider) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtTokenProvider = jwtTokenProvider;
    }

    public AuthResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.email().toLowerCase().trim(), request.password())
        );
        PayflowUserDetails principal = (PayflowUserDetails) authentication.getPrincipal();
        String token = jwtTokenProvider.generateToken(principal);
        return new AuthResponse(
                token,
                "Bearer",
                jwtTokenProvider.getExpirationMs(),
                new UserProfile(principal.getUserId(), principal.getEmail(), principal.getFullName(),
                        principal.getRole(), principal.getMerchantId())
        );
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().toLowerCase().trim();
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException("An account with this email already exists");
        }
        String merchantId = StringUtils.hasText(request.merchantId())
                ? request.merchantId().trim()
                : "merch_" + UUID.randomUUID().toString().substring(0, 8);

        User user = new User(
                UUID.randomUUID(),
                normalizedEmail,
                passwordEncoder.encode(request.password()),
                request.fullName().trim(),
                Role.MERCHANT,
                merchantId,
                Instant.now()
        );
        userRepository.save(user);

        PayflowUserDetails principal = new PayflowUserDetails(
                user.getId(), user.getEmail(), user.getPasswordHash(),
                user.getFullName(), user.getRole(), user.getMerchantId()
        );
        String token = jwtTokenProvider.generateToken(principal);
        return new AuthResponse(
                token,
                "Bearer",
                jwtTokenProvider.getExpirationMs(),
                new UserProfile(user.getId(), user.getEmail(), user.getFullName(), user.getRole(), user.getMerchantId())
        );
    }

    public UserProfile getCurrentProfile(PayflowUserDetails principal) {
        return new UserProfile(
                principal.getUserId(),
                principal.getEmail(),
                principal.getFullName(),
                principal.getRole(),
                principal.getMerchantId()
        );
    }
}
