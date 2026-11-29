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
    const groups = Array.from(panel.querySelectorAll(".game-group"));

    const visibleOptions = () =>
        Array.from(panel.querySelectorAll(".game-option")).filter(option => !option.parentElement.hidden);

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
        // Searching all games shows matches from RAWG on the "Game not found" page (US 34)
        rawgLink.href = "/search?game=" + encodeURIComponent(input.value.trim());
        rawgLink.hidden = !query;
        pendingNote.hidden = !query || !pending;
    }

    input.addEventListener("focus", openPanel);
    input.addEventListener("click", openPanel);
    input.addEventListener("input", () => {
        filter();
        openPanel();
    });

    // Enter opens the first game still in the list, or searches for what was typed.
    form.addEventListener("submit", event => {
        const first = visibleOptions()[0];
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