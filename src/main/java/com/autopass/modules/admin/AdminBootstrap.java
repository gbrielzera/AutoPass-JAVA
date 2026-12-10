package com.autopass.modules.admin;

import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.enums.Role;
import com.autopass.modules.user.repository.UserRepository;
import com.autopass.modules.user.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Creates the first administrator from environment configuration, when both an email and a
 * password are provided. Credentials never live in the repository.
 */
@Component
@ConditionalOnExpression("!'${autopass.admin.email:}'.isEmpty() && !'${autopass.admin.password:}'.isEmpty()")
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
    /** Administrators have no real CPF; this reserved placeholder keeps the NOT NULL/UNIQUE column valid. */
    private static final String ADMIN_CPF_PLACEHOLDER = "00000000000";

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;

    public AdminBootstrap(UserRepository users, PasswordEncoder passwordEncoder,
                          @Value("${autopass.admin.email}") String email,
                          @Value("${autopass.admin.password}") String password) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.email = UserService.normalizeEmail(email);
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.existsByEmail(email)) {
            return;
        }
        users.save(new User("Administrator", email, passwordEncoder.encode(password),
                ADMIN_CPF_PLACEHOLDER, Role.ADMIN));
        log.info("Administrator account created for {}", email);
    }
}
