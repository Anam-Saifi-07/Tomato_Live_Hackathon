package com.tomato.auth.service;

import com.tomato.auth.dto.RegisterRequest;
import com.tomato.auth.dto.RegisterResponse;
import com.tomato.auth.entity.Role;
import com.tomato.auth.entity.User;
import com.tomato.auth.repository.UserRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.tomato.comman.exception.EmailAlreadyExistsException;
import com.tomato.comman.exception.ForbiddenOperationException;
import com.tomato.auth.dto.LoginRequest;
import com.tomato.auth.dto.LoginResponse;
import com.tomato.comman.exception.InvalidCredentialsException;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService=jwtService;
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {

        // 1. Prevent public admin registration
        if (request.role() == Role.ADMIN) {
            throw new ForbiddenOperationException(
                    "Admin registration is not allowed"
            );
        }

        // 2. Normalize email
        String email = request.email().trim().toLowerCase();

        // 3. Check whether email already exists
        if (userRepository.existsByEmail(email)) {
            throw new EmailAlreadyExistsException(
                    "Email is already registered"
            );
        }

        // 4. Hash password
        String hashedPassword =
                passwordEncoder.encode(request.password());

        // 5. Create User entity
        User user = User.builder()
                .name(request.name().trim())
                .email(email)
                .passwordHash(hashedPassword)
                .role(request.role())
                .active(true)
                .build();

        // 6. Save user
        User savedUser = userRepository.save(user);

        // 7. Return safe response
        return new RegisterResponse(
                savedUser.getId(),
                savedUser.getName(),
                savedUser.getEmail(),
                savedUser.getRole()
        );
    }


    public LoginResponse login(LoginRequest request) {

        String email = request.email().trim().toLowerCase();

        User user = userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new InvalidCredentialsException(
                                "Invalid email or password"
                        )
                );

        if (!passwordEncoder.matches(
                request.password(),
                user.getPasswordHash()
        )) {
            throw new InvalidCredentialsException(
                    "Invalid email or password"
            );
        }

        if (!user.isActive()) {
            throw new InvalidCredentialsException(
                    "Invalid email or password"
            );
        }

        String accessToken = jwtService.generateAccessToken(user);

        return new LoginResponse(
                accessToken,
                "Bearer",
                jwtService.getExpirationSeconds(),
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole().name()
        );
    }
}