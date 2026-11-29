package com.group17.game.Models;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RawgGameRepository extends JpaRepository<RawgGame, Long> {
    Optional<RawgGame> findByRawgId(Long rawgId);

    Optional<RawgGame> findFirstByNameIgnoreCase(String name);

    List<RawgGame> findTop20ByNameContainingIgnoreCaseOrderByNameAsc(String name);
}
