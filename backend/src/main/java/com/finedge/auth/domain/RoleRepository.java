package com.finedge.auth.domain;

import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface RoleRepository extends Repository<Role, Short> {

    Optional<Role> findByName(RoleName name);
}
