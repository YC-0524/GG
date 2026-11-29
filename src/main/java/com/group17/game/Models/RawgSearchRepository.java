package com.group17.game.Models;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RawgSearchRepository extends JpaRepository<RawgSearch, Long> {
    Optional<RawgSearch> findByQuery(String query);
}
