package com.logifleet.auth;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User,Long>
{
	Optional<User> findByUsername(String username);
	List<User> findAllByOrderByUsernameAsc();
}
