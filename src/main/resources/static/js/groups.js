// Group pickers (US 49): once the limit is reached, the other checkboxes are disabled
document.querySelectorAll(".group-picker").forEach((picker) => {
    const max = Number(picker.dataset.max);
    const boxes = picker.querySelectorAll("input[type=checkbox]");

    function update() {
        const checked = picker.querySelectorAll("input[type=checkbox]:checked").length;
        boxes.forEach((box) => { box.disabled = !box.checked && checked >= max; });
    }

    boxes.forEach((box) => box.addEventListener("change", update));
    update();
});