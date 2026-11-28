package com.group17.game.Models;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

public interface SosPostRepository extends JpaRepository<SosPost, Long> {
    List<SosPost> findAllByOrderByCreatedAtDescIdDesc();

    @Transactional
    void deleteByAuthorId(Long authorId);
}