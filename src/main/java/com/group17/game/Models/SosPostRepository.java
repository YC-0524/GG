package com.group17.game.Models;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.LockModeType;

public interface SosPostRepository extends JpaRepository<SosPost, Long> {
    List<SosPost> findAllByOrderByCreatedAtDescIdDesc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<SosPost> findWithLockById(Long id);

    @Transactional
    void deleteByAuthorId(Long authorId);
}