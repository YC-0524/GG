// Group chat page (US 49): keeps the newest message in view, shows local times,
// counts characters, and checks for new messages every few seconds
const POLL_MS = 4000;
const MESSAGE_OVERLAP_MS = 2 * 60 * 1000;

const chat = document.getElementById("chat");
const list = document.getElementById("chat-messages");
const empty = document.getElementById("chat-empty");
const form = document.getElementById("chat-form");
const input = document.getElementById("chat-input");
const count = document.getElementById("chat-count");
const closedNotice = document.getElementById("chat-closed");
const groupId = chat.dataset.groupId;
const maxLength = Number(input.getAttribute("maxlength"));
const timeFormat = new Intl.DateTimeFormat("en-US", { month: "short", day: "numeric", hour: "numeric", minute: "2-digit" });

function showLocalTime(time) {
    const date = new Date(time.getAttribute("datetime"));
    if (!Number.isNaN(date.getTime())) {
        time.textContent = timeFormat.format(date);
    }
}

function lastMessageTime() {
    const times = list.querySelectorAll("time[datetime]");
    if (times.length === 0) return null;
    return times[times.length - 1].getAttribute("datetime");
}

function addMessage(message) {
    // The overlap poll can return messages we've already rendered. Deduplicate by stable DB id.
    if (list.querySelector(`[data-message-id="${CSS.escape(String(message.id))}"]`)) return;

    const item = document.createElement("li");
    item.className = `chat-message ${message.mine ? "mine" : "theirs"}`;
    item.dataset.messageId = message.id;

    if (!message.mine) {
        const sender = document.createElement("span");
        sender.className = "group-sender";
        sender.textContent = message.senderName;
        item.append(sender);
    }

    const who = document.createElement("span");
    who.className = "visually-hidden";
    who.textContent = message.mine ? "You:" : `${message.senderName}:`;

    const bubble = document.createElement("p");
    bubble.className = "chat-bubble";
    bubble.textContent = message.body;

    const time = document.createElement("time");
    time.setAttribute("datetime", message.sentAtIso);
    time.textContent = message.sentAt;
    showLocalTime(time);

    item.append(who, bubble, time);

    // Delayed commits can surface an older message after newer ones. Keep the display chronological.
    const itemTime = Date.parse(message.sentAtIso);
    const itemId = Number(message.id);
    const before = Array.from(list.children).find((existing) => {
        const existingTime = Date.parse(existing.querySelector("time").getAttribute("datetime"));
        const existingId = Number(existing.dataset.messageId);
        return existingTime > itemTime || (existingTime === itemTime && existingId > itemId);
    });
    list.insertBefore(item, before || null);
    empty.hidden = true;
}

function closeChat() {
    closedNotice.hidden = false;
    form.querySelectorAll("textarea, button").forEach((element) => { element.disabled = true; });
    clearInterval(poller);
}

async function checkForMessages() {
    try {
        const lastTime = lastMessageTime();
        const params = new URLSearchParams();
        if (lastTime) {
            // Re-query a short window so lower-ID messages committed late are still discovered.
            params.set("afterCreatedAt", new Date(Date.parse(lastTime) - MESSAGE_OVERLAP_MS).toISOString());
        }
        const response = await fetch(`/groups/${groupId}/messages?${params}`, {
            credentials: "same-origin",
            headers: { Accept: "application/json" }
        });
        if (response.status === 404 || response.status === 410) {
            closeChat();
            return;
        }
        if (!response.ok) return;
        const messages = await response.json();
        const nearBottom = list.scrollHeight - list.scrollTop - list.clientHeight < 80;
        messages.forEach(addMessage);
        if (messages.length > 0 && nearBottom) scrollToNewest();
    } catch (error) {
        // offline for a moment; try again on the next check
    }
}

function scrollToNewest() {
    list.scrollTop = list.scrollHeight;
}

function updateCount() {
    count.textContent = `${input.value.length} / ${maxLength}`;
}

list.querySelectorAll("time").forEach(showLocalTime);
scrollToNewest();
updateCount();
input.addEventListener("input", updateCount);

// Enter sends, Shift+Enter adds a new line
input.addEventListener("keydown", (event) => {
    if (event.key === "Enter" && !event.shiftKey && !event.isComposing) {
        event.preventDefault();
        if (input.value.trim()) form.requestSubmit();
    }
});

// ask before leaving
const leaveForm = document.querySelector(".leave-form");
if (leaveForm) {
    leaveForm.addEventListener("submit", (event) => {
        if (!window.confirm(`Leave ${leaveForm.dataset.groupName}? You won't see this chat any more.`)) {
            event.preventDefault();
        }
    });
}

const poller = setInterval(checkForMessages, POLL_MS);
