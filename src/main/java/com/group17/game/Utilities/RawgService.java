package com.group17.game.Utilities;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import com.group17.game.Models.RawgGame;
import com.group17.game.Models.RawgGameRepository;
import com.group17.game.Models.RawgSearch;
import com.group17.game.Models.RawgSearchRepository;

import tools.jackson.databind.JsonNode;

// Searches thousands of games through RAWG (US 34).
// Results are saved in rawg_games, and each search text sent to RAWG is saved in rawg_searches,
// so a repeat search is answered from our database without calling RAWG again.
@Service
public class RawgService {
    private static final Logger log = LoggerFactory.getLogger(RawgService.class);

    private static final String BASE_URL = "https://api.rawg.io/api/games";
    static final Duration TIMEOUT = Duration.ofSeconds(3);
    // ask RAWG again after this long, so new releases still show up
    static final Duration REFRESH_AFTER = Duration.ofDays(30);
    static final int PAGE_SIZE = 20;

    private final RawgGameRepository rawgGames;
    private final RawgSearchRepository rawgSearches;
    private final RestTemplate restTemplate;

    // Empty when RAWG_API_KEY isn't set (e.g. in tests): then only saved results are shown.
    @Value("${rawg.api.key:}")
    private String apiKey;

    public RawgService(RawgGameRepository rawgGames, RawgSearchRepository rawgSearches) {
        this.rawgGames = rawgGames;
        this.rawgSearches = rawgSearches;

        // Don't let a slow RAWG hang the search page
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(TIMEOUT);
        requestFactory.setReadTimeout(TIMEOUT);
        this.restTemplate = new RestTemplate(requestFactory);
    }

    public List<RawgGame> search(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String text = query.strip();
        String key = text.toLowerCase(Locale.ROOT);

        if (apiKey != null && !apiKey.isBlank() && needsFetch(key)) {
            try {
                fetchAndSave(text);
                RawgSearch search = rawgSearches.findByQuery(key).orElseGet(() -> new RawgSearch(key, Instant.now()));
                search.setSearchedAt(Instant.now());
                rawgSearches.save(search);
            } catch (Exception e) {
                // RAWG is down, slow or rejected the request (e.g. wrong API key): show what we have saved.
                // The search isn't recorded, so the next one tries RAWG again.
                log.warn("RAWG search for \"{}\" failed: {}", text, e.toString());
            }
        }

        return rawgGames.findTop20ByNameContainingIgnoreCaseOrderByNameAsc(text);
    }

    // Cover, genres and platforms for a game in our list, for its game page (US 35).
    // Uses saved RAWG data when we have it; otherwise searches RAWG once for the name.
    // If RAWG is down, the page simply shows without these details.
    public Optional<RawgGame> details(String gameName) {
        if (gameName == null || gameName.isBlank()) {
            return Optional.empty();
        }
        String name = gameName.strip();
        Optional<RawgGame> saved = rawgGames.findFirstByNameIgnoreCase(name);
        if (saved.isPresent()) {
            return saved;
        }
        search(name);
        return rawgGames.findFirstByNameIgnoreCase(name);
    }

    private boolean needsFetch(String key) {
        Optional<RawgSearch> previous = rawgSearches.findByQuery(key);
        return previous.isEmpty() || previous.get().getSearchedAt().isBefore(Instant.now().minus(REFRESH_AFTER));
    }

    // Titles to suggest while a player types a game request (US 36).
    public List<String> suggestNames(String query) {
        if (query == null || query.strip().length() < 2) {
            return List.of();
        }
        return search(query).stream().map(RawgGame::getName).limit(8).toList();
    }

    // True when RAWG has a title containing the requested name (US 36).
    // If no API key is configured or RAWG cannot be reached, don't claim "not found".
    public boolean hasMatch(String gameName) {
        if (gameName == null || gameName.isBlank() || apiKey == null || apiKey.isBlank()) {
            return true;
        }
        String text = gameName.strip();
        String key = text.toLowerCase(Locale.ROOT);
        boolean refreshRequired = needsFetch(key);
        List<RawgGame> results = search(text);

        // A failed refresh isn't recorded in rawg_searches, so we can distinguish an outage
        // from a successful search that returned no matching title.
        if (refreshRequired && needsFetch(key)) {
            return true;
        }

        String wanted = text.toLowerCase(Locale.ROOT);
        return results.stream()
                .anyMatch(game -> game.getName().toLowerCase(Locale.ROOT).contains(wanted));
    }

    private void fetchAndSave(String query) {
        URI uri = UriComponentsBuilder.fromUriString(BASE_URL)
                .queryParam("key", apiKey)
                .queryParam("search", query)
                .queryParam("page_size", PAGE_SIZE)
                .build()
                .encode()
                .toUri();

        JsonNode root = restTemplate.getForObject(uri, JsonNode.class);
        if (root == null || !root.has("results")) {
            return;
        }

        for (JsonNode item : root.get("results")) {
            long rawgId = item.path("id").asLong();
            String name = item.path("name").asText("").strip();
            if (rawgId <= 0 || name.isBlank()) {
                continue;
            }

            RawgGame game = rawgGames.findByRawgId(rawgId).orElseGet(() -> new RawgGame(rawgId, name));
            game.setName(name);
            game.setCoverUrl(httpsOrNull(item.path("background_image").asText(null)));
            game.setGenres(joinNames(item.path("genres"), null));
            game.setPlatforms(joinNames(item.path("platforms"), "platform"));
            game.setFetchedAt(Instant.now());
            rawgGames.save(game);
        }
    }

    // Only show cover images from normal web addresses
    private static String httpsOrNull(String url) {
        return url != null && url.startsWith("https://") ? url : null;
    }

    // Joins the "name" fields of a JSON array into "A, B, C".
    private static String joinNames(JsonNode array, String nestedField) {
        List<String> names = new ArrayList<>();
        for (JsonNode node : array) {
            JsonNode target = nestedField == null ? node : node.path(nestedField);
            String name = target.path("name").asText("");
            if (!name.isBlank()) {
                names.add(name);
            }
        }
        String joined = String.join(", ", names);
        return joined.length() > 500 ? joined.substring(0, 500) : joined;
    }
}
