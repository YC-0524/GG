// Like button on another player's profile (reached from Search Users or Search Games).
// Sends the same Like as the dashboard (US 47); a Like back from them makes it a match.
document.addEventListener("DOMContentLoaded", () => {
    const area = document.getElementById("profile-like");
    const likeButton = document.getElementById("profile-like-button");
    if (!area || !likeButton || likeButton.hidden) return;

    const likedNote = document.getElementById("profile-liked");
    const chatLink = document.getElementById("profile-chat-link");
    const error = document.getElementById("profile-like-error");
    const matchDialog = document.getElementById("match-dialog");

    document.getElementById("match-dialog-close").addEventListener("click", () => matchDialog.close());

    likeButton.addEventListener("click", async () => {
        if (likeButton.disabled) return;
        likeButton.disabled = true;
        likeButton.setAttribute("aria-busy", "true");
        error.textContent = "";

        const token = document.querySelector('meta[name="_csrf"]')?.content;
        const header = document.querySelector('meta[name="_csrf_header"]')?.content;
        try {
            const response = await fetch(`/dashboard/players/${area.dataset.playerId}/like`, {
                method: "POST",
                credentials: "same-origin",
                headers: token && header ? { [header]: token } : {}
            });
            if (!response.ok) throw new Error("Like failed");
            const result = await response.json();

            likeButton.hidden = true;
            if (result.matched) {
                chatLink.href = `/matches/${result.matchId}`;
                chatLink.hidden = false;
                document.getElementById("match-dialog-text").textContent =
                    `You and ${result.username} liked each other.`;
                document.getElementById("match-dialog-link").href = `/matches/${result.matchId}`;
                matchDialog.showModal();
            } else {
                likedNote.hidden = false;
            }
        } catch (e) {
            error.textContent = "Could not save your Like. Please try again or sign in again.";
            likeButton.disabled = false;
        } finally {
            likeButton.removeAttribute("aria-busy");
        }
    });
});
