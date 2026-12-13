package com.dispatchx.auth.service;

import com.dispatchx.auth.dto.AuthResponse;
import com.dispatchx.auth.dto.LoginRequest;
import com.dispatchx.auth.dto.RegisterRequest;
import com.dispatchx.auth.dto.UserProfileResponse;
import com.dispatchx.auth.security.JwtService;
import com.dispatchx.auth.security.UserPrincipal;
import com.dispatchx.common.exception.DuplicateResourceException;
import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.customer.entity.Customer;
import com.dispatchx.customer.repository.CustomerRepository;
import com.dispatchx.delivery.entity.DeliveryPartner;
import com.dispatchx.delivery.repository.DeliveryPartnerRepository;
import com.dispatchx.user.entity.Role;
import com.dispatchx.user.entity.User;
import com.dispatchx.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;
    private final DeliveryPartnerRepository deliveryPartnerRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            CustomerRepository customerRepository,
            DeliveryPartnerRepository deliveryPartnerRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtService jwtService
    ) {
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
        this.deliveryPartnerRepository = deliveryPartnerRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse registerCustomer(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new DuplicateResourceException("An account with email " + normalizedEmail + " already exists");
        }

        User user = new User(
                normalizedEmail,
                passwordEncoder.encode(request.password()),
                request.fullName().trim(),
                request.phone().trim(),
                Role.CUSTOMER
        );
        user = userRepository.save(user);

        Customer customer = new Customer(
                user,
                request.defaultAddress() != null ? request.defaultAddress().trim() : "Mumbai",
                request.zone() != null ? request.zone().trim() : "Bandra",
                request.latitude() != null ? request.latitude() : 19.0607,
                request.longitude() != null ? request.longitude() : 72.8295
        );
        customer = customerRepository.save(customer);

        UserPrincipal principal = new UserPrincipal(user);
        String token = jwtService.generateToken(principal);
        log.info("Registered new customer userId={} email={}", user.getId(), user.getEmail());

        UserProfileResponse profile = new UserProfileResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getPhone(),
                user.getRole(),
                customer.getId(),
                null,
                customer.getZone()
        );
        return AuthResponse.bearer(token, profile);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.email().trim().toLowerCase(), request.password())
        );

        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        String token = jwtService.generateToken(principal);
        UserProfileResponse profile = buildUserProfile(principal.getId());
        log.info("User authenticated userId={} role={}", profile.userId(), profile.role());
        return AuthResponse.bearer(token, profile);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentProfile(Long userId) {
        return buildUserProfile(userId);
    }

    private UserProfileResponse buildUserProfile(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Long customerId = null;
        Long deliveryPartnerId = null;
        String zone = null;

        if (user.getRole() == Role.CUSTOMER) {
            Customer customer = customerRepository.findByUserId(userId).orElse(null);
            if (customer != null) {
                customerId = customer.getId();
                zone = customer.getZone();
            }
        } else if (user.getRole() == Role.DELIVERY_PARTNER) {
            DeliveryPartner partner = deliveryPartnerRepository.findByUserId(userId).orElse(null);
            if (partner != null) {
                deliveryPartnerId = partner.getId();
                zone = partner.getZone();
            }
        }

        return new UserProfileResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getPhone(),
                user.getRole(),
                customerId,
                deliveryPartnerId,
                zone
        );
    }
}
