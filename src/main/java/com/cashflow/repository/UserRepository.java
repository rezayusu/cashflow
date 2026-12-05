package com.cashflow.repository;

import com.cashflow.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    @Query("SELECT u FROM User u JOIN FETCH u.business JOIN FETCH u.role WHERE LOWER(u.username) = LOWER(:login) OR LOWER(u.email) = LOWER(:login)")
    List<User> findByLoginWithDetails(@Param("login") String login);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByEmailIgnoreCase(String email);

    List<User> findByBusinessIdOrderByCreatedAtDesc(Long businessId);

    Optional<User> findByIdAndBusinessId(Long id, Long businessId);

    boolean existsByBusinessIdAndUsernameIgnoreCaseAndIdNot(Long businessId, String username, Long id);

    boolean existsByBusinessIdAndEmailIgnoreCaseAndIdNot(Long businessId, String email, Long id);
}
