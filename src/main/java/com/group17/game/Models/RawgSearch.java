package com.group17.game.Models;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

// A search text already sent to RAWG (US 34), so the same search isn't sent again,
// while a different search (e.g. "Call" after "Call of Duty") still asks RAWG.
@Entity
@Table(name = "rawg_searches")
public class RawgSearch {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // lower case and trimmed, so "Hollow" and " hollow " count as the same search
    @Column(name = "search_text", nullable = false, unique = true)
    private String query;

    @Column(nullable = false)
    private Instant searchedAt;

    protected RawgSearch() {}

    public RawgSearch(String query, Instant searchedAt) {
        this.query = query;
        this.searchedAt = searchedAt;
    }

    public Long getId() {
        return id;
    }

    public String getQuery() {
        return query;
    }

    public Instant getSearchedAt() {
        return searchedAt;
    }

    public void setSearchedAt(Instant searchedAt) {
        this.searchedAt = searchedAt;
    }
}
