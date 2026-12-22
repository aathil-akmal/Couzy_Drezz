package com.couzydrezz.user.repository;

import com.couzydrezz.user.entity.UserRoleEntity;
import com.couzydrezz.user.entity.UserRoleId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRoleRepository extends JpaRepository<UserRoleEntity, UserRoleId> {

    @Query("""
            select r.name
            from UserRoleEntity ur, RoleEntity r
            where ur.roleId = r.id and ur.userId = :userId
            order by r.name
            """)
    List<String> findRoleNamesByUserId(@Param("userId") Long userId);

    boolean existsByUserIdAndRoleId(Long userId, Long roleId);
}
