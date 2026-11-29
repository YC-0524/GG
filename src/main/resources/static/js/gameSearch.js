document.addEventListener("DOMContentLoaded", () => {
    const form = document.getElementById("game-search");
    const input = document.getElementById("game-search-input");
    const panel = document.getElementById("game-search-panel");
    const empty = document.getElementById("game-search-empty");
    const requestLink = document.getElementById("game-request-link");
    const rawgLink = document.getElementById("game-rawg-link");
    const requestShortcut = document.getElementById("game-request-shortcut");
    const requestShortcutUrl = requestShortcut.href;
    const pendingNote = document.getElementById("pending-request-note");
    const pendingRequests = (form.dataset.pendingRequests || "").split("|").filter(Boolean);
    // Our own games; the RAWG section is filled separately below
    const groups = Array.from(panel.querySelectorAll(".game-group:not(.rawg-group)"));

    const visibleOptions = () =>
        Array.from(panel.querySelectorAll(".game-option"))
            .filter(option => !option.parentElement.hidden && !option.closest("section").hidden);

    // More games from RAWG while typing (US 34)
    const rawgGroup = document.getElementById("rawg-group");
    const rawgList = document.getElementById("rawg-results");
    const rawgStatus = document.getElementById("rawg-status");
    const RAWG_MIN_LENGTH = 3;
    const RAWG_DELAY_MS = 350;
    let rawgTimer;
    let rawgRequest;

    function openPanel() {
        panel.hidden = false;
        input.setAttribute("aria-expanded", "true");
    }

    function closePanel() {
        panel.hidden = true;
        input.setAttribute("aria-expanded", "false");
    }

    // Show three recommendations by default; typing searches the entire catalog.
    function filter() {
        const typedName = input.value.trim();
        const query = typedName.toLowerCase();
        const requestUrl = new URL(requestShortcutUrl);
        if (typedName) requestUrl.searchParams.set("gameName", typedName);
        requestShortcut.href = requestUrl.href;
        let anyMatch = false;

        groups.forEach(group => {
            let groupMatch = false;
            const recommendations = group.hasAttribute("data-recommendations");
            const items = Array.from(group.querySelectorAll("li"));
            if (recommendations) {
                group.querySelector("h3").textContent = query ? "Other games" : "Recommended games";
                items.sort((a, b) => query
                    ? a.querySelector(".game-option").dataset.name.localeCompare(b.querySelector(".game-option").dataset.name)
                    : Number(a.dataset.recommendationOrder) - Number(b.dataset.recommendationOrder));
                items.forEach(item => group.querySelector("ul").appendChild(item));
            }
            items.forEach(item => {
                const name = item.querySelector(".game-option").dataset.name.toLowerCase();
                const match = query
                    ? name.includes(query)
                    : !recommendations || Number(item.dataset.recommendationOrder) >= 0;
                item.hidden = !match;
                groupMatch = groupMatch || match;
            });
            group.hidden = !groupMatch;
            anyMatch = anyMatch || groupMatch;
        });

        empty.hidden = anyMatch;
        // Nothing matches: let the player request the game they typed,
        // unless it is already waiting for a moderator (US 26-27)
        const pending = pendingRequests.includes(query);
        requestLink.href = "/game-requests/new?gameName=" + encodeURIComponent(input.value.trim()) + "&from=search";
        requestLink.hidden = !query || pending;
        pendingNote.hidden = !query || !pending;
    }

    // Waits until the player stops typing, then asks our server for RAWG games.
    // Our server answers from saved results when it can, so repeat searches don't call RAWG.
    function scheduleRawgSearch() {
        clearTimeout(rawgTimer);
        rawgRequest?.abort();
        const typed = input.value.trim();
        if (typed.length < RAWG_MIN_LENGTH) {
            rawgGroup.hidden = true;
            rawgList.replaceChildren();
            return;
        }
        rawgLink.href = "/search?game=" + encodeURIComponent(typed);
        rawgTimer = setTimeout(() => searchRawg(typed), RAWG_DELAY_MS);
    }

    async function searchRawg(typed) {
        rawgRequest = new AbortController();
        showRawgStatus("Searching more games…");
        try {
            const response = await fetch("/search/rawg?q=" + encodeURIComponent(typed), {
                headers: { Accept: "application/json" },
                signal: rawgRequest.signal
            });
            const type = response.headers.get("Content-Type") || "";
            if (!response.ok || !type.includes("application/json")) throw new Error("RAWG search failed");
            showRawgResults(await response.json());
        } catch (error) {
            if (error.name === "AbortError") return;
            rawgGroup.hidden = true;
        }
    }

    function showRawgStatus(text) {
        rawgStatus.textContent = text;
        rawgStatus.hidden = false;
        rawgGroup.hidden = false;
    }

    function showRawgResults(results) {
        rawgStatus.hidden = true;
        rawgList.replaceChildren(...results.map(rawgItem));
        rawgGroup.hidden = results.length === 0;
    }

    // One RAWG game: cover, name and genres, linking to "Request this game"
    // (or marked as already requested). Built with textContent, never as HTML.
    function rawgItem(game) {
        const item = document.createElement("li");
        const row = document.createElement(game.requestPending ? "div" : "a");
        // an already-requested game isn't a link, so arrow keys skip it
        row.className = game.requestPending ? "rawg-option is-pending" : "game-option rawg-option";
        if (!game.requestPending) {
            row.href = "/game-requests/new?gameName=" + encodeURIComponent(game.name) + "&from=search";
        }

        const cover = document.createElement("span");
        cover.className = "rawg-cover";
        cover.setAttribute("aria-hidden", "true");
        if (game.coverUrl) {
            const image = document.createElement("img");
            image.src = game.coverUrl;
            image.alt = "";
            image.loading = "lazy";
            image.referrerPolicy = "no-referrer";
            image.addEventListener("error", () => image.remove());
            cover.appendChild(image);
        }

        const text = document.createElement("span");
        text.className = "rawg-option-text";
        const name = document.createElement("span");
        name.className = "rawg-option-name";
        name.textContent = game.name;
        text.appendChild(name);
        if (game.genres) {
            const genres = document.createElement("span");
            genres.className = "rawg-option-genres";
            genres.textContent = game.genres;
            text.appendChild(genres);
        }

        const action = document.createElement("span");
        action.className = "rawg-option-action";
        action.textContent = game.requestPending ? "Requested" : "Request";

        row.append(cover, text, action);
        item.appendChild(row);
        return item;
    }

    input.addEventListener("focus", openPanel);
    input.addEventListener("click", openPanel);
    input.addEventListener("input", () => {
        filter();
        scheduleRawgSearch();
        openPanel();
    });

    // Enter opens the first of our games still in the list, or searches for what was typed.
    form.addEventListener("submit", event => {
        const first = visibleOptions().find(option => !option.classList.contains("rawg-option"));
        const query = input.value.trim();
        event.preventDefault();
        if (!query) return;
        if (first) window.location.href = first.href;
        else window.location.href = "/search?game=" + encodeURIComponent(query);
    });

    // Arrow keys move through the list; Escape closes it.
    form.addEventListener("keydown", event => {
        if (event.key === "Escape") {
            input.focus();
            closePanel();
            return;
        }
        if (event.key !== "ArrowDown" && event.key !== "ArrowUp") return;

        const options = visibleOptions();
        if (options.length === 0) return;
        event.preventDefault();
        openPanel();

        const index = options.indexOf(document.activeElement);
        if (event.key === "ArrowDown") {
            options[index < options.length - 1 ? index + 1 : 0].focus();
        } else if (index <= 0) {
            input.focus();
        } else {
            options[index - 1].focus();
        }
    });

    // Clicking anywhere else closes the list.
    document.addEventListener("click", event => {
        if (!form.contains(event.target)) closePanel();
    });

    filter();
    if (document.activeElement === input) openPanel();
});