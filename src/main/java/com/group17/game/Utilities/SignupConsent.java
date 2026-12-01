package com.group17.game.Utilities;

import com.group17.game.Models.LoginMethod;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

public final class SignupConsent {
    public static final String REQUIRED_REDIRECT = "/auth/register?error=Consent+is+required+to+create+an+account.";
    private static final String SESSION_KEY = SignupConsent.class.getName();

    private SignupConsent() {
    }

    public static void start(HttpServletRequest request, LoginMethod method) {
        request.getSession().setAttribute(SESSION_KEY, method);
    }

    public static boolean consume(HttpServletRequest request, LoginMethod method) {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute(SESSION_KEY) != method) {
            return false;
        }
        session.removeAttribute(SESSION_KEY);
        return true;
    }
}
