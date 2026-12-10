package com.autopass.modules.user.repository;

import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.enums.UserStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByCpf(String cpf);

    boolean existsByIdAndStatus(Long id, UserStatus status);
}
