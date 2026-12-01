package com.group17.game.Controllers;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriUtils;
import org.springframework.ui.Model;

import com.group17.game.DTOs.DiscordTokenResponse;
import com.group17.game.DTOs.DiscordUserResponse;
import com.group17.game.Models.ChangePasswordFlow;
import com.group17.game.Models.ChangePasswordFlowRepository;
import com.group17.game.Models.CurrentUser;
import com.group17.game.Models.LoginConnection;
import com.group17.game.Models.LoginConnectionRepository;
import com.group17.game.Models.LoginMethod;
import com.group17.game.Models.SecurityAnswer;
import com.group17.game.Models.SecurityAnswerRepository;
import com.group17.game.Models.User;
import com.group17.game.Models.UserRepository;
import com.group17.game.Utilities.HashUtil;
import com.group17.game.Utilities.SignupConsent;
import com.group17.game.Utilities.PasswordPolicy;
import com.group17.game.Utilities.SecurityQuestions;
import com.group17.game.Models.UserStatus;

import jakarta.annotation.Nullable;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolationException;


@Controller
@RequestMapping("/auth") // just prefixes /auth to other routes in here
public class AuthController {
    private final UserRepository userRepository;
    private final LoginConnectionRepository loginConnectionRepository;
    private final ChangePasswordFlowRepository changePasswordFlowRepository;
    private final SecurityAnswerRepository securityAnswerRepository;
    private final TransactionTemplate transactionTemplate;
    private SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

    // https://stackoverflow.com/questions/30528255/how-to-access-a-value-defined-in-the-application-properties-file-in-spring-boot
    @Value("${discord.oauth.client_id}")
    private String DISCORD_CLIENT_ID;
    @Value("${discord.oauth.client_secret}")
    private String DISCORD_CLIENT_SECRET;
    @Value("${discord.oauth.redirect_uri}")
    private String DISCORD_REDIRECT_URI;
    @Value("${discord.oauth.oauth_uri}")
    private String DISCORD_OAUTH_URI;

    public AuthController(
        UserRepository userRepo, 
        LoginConnectionRepository connectionRepository, 
        ChangePasswordFlowRepository changePasswordFlowRepository,
        SecurityAnswerRepository securityAnswerRepository,
        TransactionTemplate transactionTemplate
    ) {
        this.userRepository = userRepo;
        this.loginConnectionRepository = connectionRepository;
        this.changePasswordFlowRepository = changePasswordFlowRepository;
        this.securityAnswerRepository = securityAnswerRepository;
        this.transactionTemplate = transactionTemplate;
    }

    @Bean
    public SecurityContext securityContextHolderStrategy() throws Exception {
        return SecurityContextHolder.createEmptyContext();
    }

    public void buildPersistence(User user, HttpServletRequest request,
            HttpServletResponse response) {
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                user.getId(),
                user.getPasswordHash(),
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()))); 

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
    }

    // returns why login was blocked
    private String getLoginBlockReason(User user) {
        if (user.getStatus() == UserStatus.SUSPENDED) {
            return "Account suspended";
        }

        if (user.getStatus() == UserStatus.TIMED_OUT) {
            Instant until = user.getTimeoutUntil();
            if (until != null && Instant.now().isBefore(until)) {
                return "Account timed out";
            }

            user.setStatus(UserStatus.ACTIVE);
            user.setTimeoutUntil(null);
            userRepository.save(user);
        }

        return null;
    }

    public void forceResetPasswordFlow(User user) {
        ChangePasswordFlow newFlow = new ChangePasswordFlow(
            user.getId(), 
            true, 
            HashUtil.sha256Hash(HashUtil.generateRandomHash())
        );

        changePasswordFlowRepository.save(newFlow);
    }

    @GetMapping("/login")
    public String loginPage() {
        return "login";
    }

    @GetMapping("/register")
    public String registerPage(Model model) {
        model.addAttribute("securityQuestions", SecurityQuestions.QUESTIONS);
        model.addAttribute("requiredCount", SecurityQuestions.REQUIRED_COUNT);
        return "register";
    }

    @GetMapping("/set-password")
    public String passwordFlowPage() {
        return "passwordFlow";
    }

    @PostMapping("/set-password")
    public String updatePasswordFromFlow(
        @RequestParam String newPassword, 
        @RequestParam String confirmPassword,
        @RequestParam String secretKey) {

        ChangePasswordFlow flow = changePasswordFlowRepository.findBySecretKey(secretKey);
        if (flow == null || !flow.isActive()) {
            return "redirect:/";
        }  

        // check if this request is actually a one we can verify
        if (!flow.getSecretKey().equals(secretKey)) {
            return "redirect:/";
        }

        // uri utils helps build the urls
        // optional: essentially a box that either holds 1 value or holds nothing (stronger than just = null;)
        Optional<String> passwordProblem = PasswordPolicy.validate(newPassword, confirmPassword);
        if (passwordProblem.isPresent()) {
            return "redirect:/auth/set-password?key=" + UriUtils.encodeQueryParam(secretKey, StandardCharsets.UTF_8) 
                    + "&error=" + UriUtils.encodeQueryParam(passwordProblem.get(), StandardCharsets.UTF_8);
        }

        // find the user from the request, not the session
        User user = userRepository.findById(flow.getUserID()).orElse(null);
        if (user == null) {
            return "redirect:/";
        }

        // we know that this is the actual user now, so lets set a new password
        user.setPasswordHash(HashUtil.sha256Hash(newPassword));
        flow.setActive(false);
        userRepository.save(user);
        changePasswordFlowRepository.save(flow);

        return "redirect:/dashboard";
    }

    @GetMapping("/change-password")
    public String changePasswordPage(@Nullable @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        return "changePassword";
    }

    @PostMapping("/change-password")
    public String changePassword(@Nullable @CurrentUser User currentUser, @RequestParam String currentPassword, @RequestParam String newPassword, @RequestParam String confirmPassword) {
        if (currentUser == null) {
            return "redirect:/auth/login";
        }

        User user = userRepository.findById(currentUser.getId()).orElse(null);
        if (user == null) {
            return "redirect:/auth/login";
        }

        if (!HashUtil.sha256Hash(currentPassword).equals(user.getPasswordHash())) {
            return "redirect:/auth/change-password?error=" + UriUtils.encodeQueryParam("Current password is incorrect.", StandardCharsets.UTF_8);
        }

        Optional<String> passwordProblem = PasswordPolicy.validate(newPassword, confirmPassword);
        if (passwordProblem.isPresent()) {
            return "redirect:/auth/change-password?error=" + UriUtils.encodeQueryParam(passwordProblem.get(), StandardCharsets.UTF_8);
        }

        if (HashUtil.sha256Hash(newPassword).equals(user.getPasswordHash())) {
            return "redirect:/auth/change-password?error=" + UriUtils.encodeQueryParam("New password must be different from old one.", StandardCharsets.UTF_8);
        }

        user.setPasswordHash(HashUtil.sha256Hash(newPassword));
        userRepository.save(user);
        
        return "redirect:/profile/" + user.getId() + "?passwordChanged";
    }
    
    

    @PostMapping("/register-social")
    public String registerSocial(@RequestParam LoginMethod provider,
            @RequestParam(defaultValue = "false") boolean profileConsent, HttpServletRequest request) {
        if (!profileConsent) {
            return "redirect:" + SignupConsent.REQUIRED_REDIRECT;
        }
        return switch (provider) {
            case GOOGLE -> {
                SignupConsent.start(request, provider);
                yield "redirect:/oauth2/authorization/google";
            }
            case DISCORD -> {
                SignupConsent.start(request, provider);
                yield "redirect:" + DISCORD_OAUTH_URI;
            }
            default -> "redirect:/auth/register";
        };
    }

    @PostMapping("/register-email")
    public String registerNewAccountViaEmail(
            @RequestParam String username,
            @RequestParam String email,
            @RequestParam String password,
            @RequestParam String confirmPassword,
            @RequestParam(defaultValue = "false") boolean profileConsent,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (!profileConsent) {
            return "redirect:" + SignupConsent.REQUIRED_REDIRECT;
        }
        try {
            if (userRepository.findByEmail(email) != null) {
                return "redirect:/auth/register?error=Email already registered";
            }

            Optional<String> passwordProblem = PasswordPolicy.validate(password, confirmPassword);
            if (passwordProblem.isPresent()) {
                return "redirect:/auth/register?error=" + UriUtils.encodeQueryParam(passwordProblem.get(), StandardCharsets.UTF_8);
            }

            List<String> questions = SecurityQuestions.formValues(request, "questions");
            List<String> answers = SecurityQuestions.formValues(request, "answers");
            Optional<String> questionProblem = SecurityQuestions.validate(questions, answers);
            if (questionProblem.isPresent()) {
                return "redirect:/auth/register?error=" + UriUtils.encodeQueryParam(questionProblem.get(), StandardCharsets.UTF_8);
            }

            // converts plain text into something more secure
            String passwordHash = HashUtil.sha256Hash(password);

            // saves user into one transaction
            // if anything fails, everything is rolled back
            User newUser = transactionTemplate.execute(status -> {
                User user = new User(username, email, passwordHash);
                user.recordProfileConsent();
                User savedUser = userRepository.save(user);

                for (int i = 0; i < questions.size(); i++) {
                    String answerHash = SecurityQuestions.hashAnswer(savedUser.getId(), answers.get(i));
                    securityAnswerRepository.save(new SecurityAnswer(savedUser.getId(), questions.get(i), answerHash));
                }

                return savedUser;
            });

            // Generate token based off password
            buildPersistence(newUser, request, response);

            return "redirect:/dashboard";
        } catch (ConstraintViolationException ex) {
            // maybe make errors a little more clear
            System.out.println("Register account exception: " + ex);
            return "redirect:/auth/register?error=Invalid user details";
        }
    }

    static final String DISCORD_CANCELLED = "Discord login was cancelled. Try again or choose another way to log in.";
    static final String DISCORD_FAILED = "Discord login failed. Please try again or choose another way to log in.";
    static final String DISCORD_NO_EMAIL = "Your Discord account needs a verified email. Add one in Discord or choose another way to log in.";

    // Sends the player back to the login page with a message instead of an error page (US 32).
    private static String loginError(String message) {
        return "redirect:/auth/login?error=" + UriUtils.encodeQueryParam(message, StandardCharsets.UTF_8);
    }

    @GetMapping("/discord")
    public String redirectToDiscord() {
        return "redirect:" + DISCORD_OAUTH_URI;
    }

    @GetMapping("/discord/callback")
    public String loginWithDiscord(@Nullable @RequestParam("code") String code, HttpServletRequest request,
            HttpServletResponse response, @Nullable @RequestParam("error") String error) {  
        boolean consented = SignupConsent.consume(request, LoginMethod.DISCORD);
        if (error != null || code == null) {
            return loginError(DISCORD_CANCELLED);
        }

        RestClient restClient = RestClient.create();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();

        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("client_id", DISCORD_CLIENT_ID);
        form.add("client_secret", DISCORD_CLIENT_SECRET);
        form.add("redirect_uri", DISCORD_REDIRECT_URI);

        DiscordUserResponse discordUser;
        try {
            DiscordTokenResponse tokenResponse = restClient.post()
                    .uri("https://discord.com/api/v10/oauth2/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(DiscordTokenResponse.class);

            if (tokenResponse == null || tokenResponse.getAccessToken() == null) {
                return loginError(DISCORD_FAILED);
            }

            // 2. Use that token to get the User's info
            discordUser = restClient.get()
                    .uri("https://discord.com/api/users/@me")
                    .header("Authorization", "Bearer " + tokenResponse.getAccessToken())
                    .retrieve()
                    .body(DiscordUserResponse.class);
        } catch (RestClientException ex) {
            // Expired or reused code, or Discord is unreachable: show a message, not an error page.
            System.out.println("Discord login failed: " + ex.getMessage());
            return loginError(DISCORD_FAILED);
        }

        if (discordUser == null || discordUser.getEmail() == null || discordUser.getEmail().isBlank()) {
            return loginError(DISCORD_NO_EMAIL);
        }

        User user = userRepository.findByEmail(discordUser.getEmail());
        if (user == null) {
            if (!consented) {
                return "redirect:" + SignupConsent.REQUIRED_REDIRECT;
            }
            try {
                user = new User(discordUser.getUsername(), discordUser.getEmail(),
                        HashUtil.sha256Hash(HashUtil.generateRandomHash()));
                // https://docs.discord.com/developers/reference#image-formatting
                user.setAvatar(
                        "https://cdn.discordapp.com/avatars/" + discordUser.getId() + "/" + discordUser.getAvatar());
                user.recordProfileConsent();
                userRepository.save(user);

                forceResetPasswordFlow(user);
            } catch (ConstraintViolationException ex) {
                return "redirect:/auth/login?error=Failed to create user";
            }
        }

        String blockReason = getLoginBlockReason(user);
        if (blockReason != null) {
            return "redirect:/auth/login?error=" + blockReason;
        }

        // Generate token based off password
        buildPersistence(user, request, response);

        String loginID = "discord-" + discordUser.getId();
        LoginConnection connection = loginConnectionRepository.findByLoginID(loginID);
        if (connection == null) {
            try {
                connection = new LoginConnection(loginID, user.getId(), user.getEmail(), LoginMethod.DISCORD,
                        new Date());
                loginConnectionRepository.save(connection);
            } catch (ConstraintViolationException ex) {
                return "redirect:/auth/login?error=Failed to create connection";
            }
        }

        return user.needsPlayerSetup() ? "redirect:/player-setup" : "redirect:/dashboard";
    }

    @PostMapping("/login-email")
    public String registerNewAccountViaEmail(
            @RequestParam String email,
            @RequestParam String password,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (password.length() < User.MINIMUM_PASSWORD_LENGTH) {
            return "redirect:/auth/login?error=Invalid password";
        }

        User user = userRepository.findByEmail(email.trim());
        if (user == null) {
            return "redirect:/auth/login?error=Account not found";
        }

        String hash = HashUtil.sha256Hash(password);
        if (!hash.equals(user.getPasswordHash())) {
            return "redirect:/auth/login?error=Invalid credentials";
        }

        buildPersistence(user, request, response);
        return "redirect:/dashboard";
    }
}
