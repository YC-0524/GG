package com.group17.game.DTOs;

// A RAWG search result on the "Game not found" page (US 34).
// gamePageSlug is set when the game is already in our approved list (link to its page);
// otherwise the player can request it, unless a request is already pending.
public record RawgResult(String name, String coverUrl, String genres, String gamePageSlug, boolean requestPending) {
}
