package com.group17.game.Config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import com.group17.game.Models.ChangePasswordFlowRepository;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(
            HttpSecurity http,
            ChangePasswordFlowRepository passwordFlowRepository,
            GoogleLoginSuccessHandler googleLoginSuccessHandler,
            GoogleLoginFailureHandler googleLoginFailureHandler) throws Exception {

        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/games", "/games/**", "/player-setup", "/game-requests/**").authenticated()
                        .requestMatchers("/auth/**", "/profile/**").permitAll()
                        .requestMatchers("/me", "/profile/me", "/profile/me/status").authenticated()
                        .anyRequest().permitAll())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint("/auth/login")))
                .addFilterBefore(new PasswordResetFilter(passwordFlowRepository),
                        UsernamePasswordAuthenticationFilter.class)
                .logout(logout -> logout
                        .logoutUrl("/auth/logout")
                        .logoutSuccessUrl("/auth/login")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID"))
                .oauth2Login(oauth -> oauth
                        .successHandler(googleLoginSuccessHandler)
                        .failureHandler(googleLoginFailureHandler));

        return http.build();
    }
}
