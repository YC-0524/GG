package com.group17.game.Models;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

// A game found through RAWG (US 34). Kept apart from catalog_games, which only holds
// moderator-approved games, so search results never become playable games without approval.
@Entity
@Table(name = "rawg_games")
public class RawgGame {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private Long rawgId;

    @Column(nullable = false)
    private String name;

    @Column(length = 1000)
    private String coverUrl;

    @Column(length = 500)
    private String genres;

    @Column(length = 500)
    private String platforms;

    @Column(nullable = false)
    private Instant fetchedAt = Instant.now();

    protected RawgGame() {}

    public RawgGame(Long rawgId, String name) {
        this.rawgId = rawgId;
        this.name = name;
    }

    public Long getId() {
        return id;
    }

    public Long getRawgId() {
        return rawgId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCoverUrl() {
        return coverUrl;
    }

    public void setCoverUrl(String coverUrl) {
        this.coverUrl = coverUrl;
    }

    public String getGenres() {
        return genres;
    }

    public void setGenres(String genres) {
        this.genres = genres;
    }

    public String getPlatforms() {
        return platforms;
    }

    public void setPlatforms(String platforms) {
        this.platforms = platforms;
    }

    public Instant getFetchedAt() {
        return fetchedAt;
    }

    public void setFetchedAt(Instant fetchedAt) {
        this.fetchedAt = fetchedAt;
    }
}
