const signupConsent = document.getElementById('signup-consent');
const signupForms = document.querySelectorAll('[data-signup-form]');

signupForms.forEach((form) => {
    form.addEventListener('submit', (event) => {
        form.elements.namedItem('profileConsent').value = String(signupConsent.checked);

        if (!signupConsent.checked) {
            event.preventDefault();
            signupConsent.scrollIntoView({ block: 'center' });
            signupConsent.focus({ preventScroll: true });
            signupConsent.reportValidity();
        }
    });
});
