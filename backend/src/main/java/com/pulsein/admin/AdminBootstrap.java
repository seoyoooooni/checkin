package com.pulsein.admin;

import com.pulsein.user.Role;
import com.pulsein.user.User;
import com.pulsein.user.UserNumbers;
import com.pulsein.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(2)
public class AdminBootstrap implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final String number;
    private final String password;

    public AdminBootstrap(UserRepository users, PasswordEncoder passwordEncoder,
                          @Value("${app.admin.number}") String number,
                          @Value("${app.admin.password}") String password) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.number = UserNumbers.normalize(number);
        this.password = password == null ? "" : password;
    }

    @Override
    public void run(String... args) {
        if (number.isEmpty()) {
            return;
        }
        if (password.length() < 8) {
            log.warn("ADMIN_PASSWORD가 8자보다 짧아서 관리자 계정을 만들지 않았어요");
            return;
        }
        if (users.findByNumber(number).isPresent()) {
            return;
        }
        users.save(new User(number, "관리자", Role.ADMIN, passwordEncoder.encode(password)));
        log.info("관리자 계정 {}을 만들었어요", number);
    }
}
