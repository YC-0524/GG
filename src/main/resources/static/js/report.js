function displayReport(button) {
    button.closest(".report-wrapper")
        .querySelector(".report-popup").style.display = "grid";
}

function hideReport(button) {
    button.closest(".report-popup").style.display = "none";
}

function displayBlock(button) {
    button.closest(".block-wrapper")
        .querySelector(".block-popup").style.display = "grid";
}

function hideBlock(button) {
    button.closest(".block-popup").style.display = "none";
}

function displayUnblock(button) {
    button.closest(".unblock-wrapper")
        .querySelector(".unblock-popup").style.display = "grid";
}

function hideUnblock(button) {
    button.closest(".unblock-popup").style.display = "none";
}