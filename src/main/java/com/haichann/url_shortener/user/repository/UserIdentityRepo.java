package com.haichann.url_shortener.user.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.haichann.url_shortener.common.base.BaseRepository;
import com.haichann.url_shortener.user.entity.UserIdentity;
import com.haichann.url_shortener.user.enums.AuthProvider;

@Repository
public interface UserIdentityRepo extends BaseRepository<UserIdentity, Long> {

    @Query("select i.user.id from UserIdentity i where i.provider = :provider and i.providerUserId = :providerUserId")
    Optional<Long> findUserIdByProviderAndProviderUserId(
            @Param("provider") AuthProvider provider, @Param("providerUserId") String providerUserId);

    Optional<UserIdentity> findByUserIdAndProvider(Long userId, AuthProvider provider);

    boolean existsByUserIdAndProvider(Long userId, AuthProvider provider);

    List<UserIdentity> findByUserId(Long userId);
}
