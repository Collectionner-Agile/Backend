package pe.collectioneer.shared.infrastructure.security;

import pe.collectioneer.identity.infrastructure.oauth.OAuthLoginSuccessHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthFilter;
    private final CustomUserDetailsService userDetailsService;
    private final String allowedOrigins;
    private final ObjectProvider<ClientRegistrationRepository> oauthRegistrations;
    private final ObjectProvider<AuthenticationSuccessHandler> oauthSuccessHandler;
    private final String frontendUrl;
    private final boolean oauthEnabled;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthFilter,
            CustomUserDetailsService userDetailsService,
            @Value("${cors.allowed-origins:http://localhost:3000,http://127.0.0.1:3000,https://collectioneer.pe}") String allowedOrigins,
            ObjectProvider<ClientRegistrationRepository> oauthRegistrations,
            ObjectProvider<AuthenticationSuccessHandler> oauthSuccessHandler,
            @Value("${frontend.url:http://localhost:3000}") String frontendUrl,
            @Value("${oauth.enabled:false}") boolean oauthEnabled) {
        this.jwtAuthFilter = jwtAuthFilter;
        this.userDetailsService = userDetailsService;
        this.allowedOrigins = allowedOrigins;
        this.oauthRegistrations = oauthRegistrations;
        this.oauthSuccessHandler = oauthSuccessHandler;
        this.frontendUrl = frontendUrl.replaceAll("/$", "");
        this.oauthEnabled = oauthEnabled;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider();
        authProvider.setUserDetailsService(userDetailsService);
        authProvider.setPasswordEncoder(passwordEncoder());
        return authProvider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(
                        !oauthEnabled
                                ? SessionCreationPolicy.STATELESS : SessionCreationPolicy.IF_REQUIRED))
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .headers(headers -> headers
                        .frameOptions(HeadersConfigurer.FrameOptionsConfig::deny)
                        .contentTypeOptions(Customizer.withDefaults())
                )
                .authorizeHttpRequests(auth -> auth
                        // Public documentation and actuator
                        .requestMatchers(
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**",
                                "/actuator/health",
                                "/actuator/info"
                        ).permitAll()
                        // Metrics and the rest of the server's internals: anyone can register.
                        .requestMatchers("/actuator/**").hasRole("ADMIN")

                        // Authentication endpoints (both canonical and legacy)
                        .requestMatchers(
                                "/login",
                                "/register-user",
                                "/forgot-password",
                                "/change-password",
                                "/api/v1/auth/login",
                                "/api/v1/auth/register",
                                "/api/v1/auth/forgot-password",
                                "/api/v1/auth/reset-password",
                                "/api/v1/auth/oauth/exchange",
                                "/api/v1/auth/oauth/start/*"
                        ).permitAll()

                        // The user's own auctions are private even though other auction reads are public.
                        .requestMatchers(HttpMethod.GET, "/api/v1/auctions/mine").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/sales/mine").authenticated()

                        // Read-only catalog, communities, auctions, posts, comments
                        .requestMatchers(HttpMethod.GET,
                                "/user/*",
                                "/api/v1/users/*",
                                "/api/v1/users/*/reputation",
                                "/collectibles/**",
                                "/api/v1/collectibles/**",
                                "/media/**",
                                "/api/v1/media/**",
                                "/auctions/**",
                                "/api/v1/auctions/**",
                                "/api/v1/sales",
                                "/api/v1/sales/*",
                                "/communities/**",
                                "/api/v1/communities/**",
                                "/search/communities",
                                "/api/v1/communities/search",
                                "/*/feed",
                                "/api/v1/communities/*/feed",
                                "/community/*/search",
                                "/posts/**",
                                "/api/v1/posts/**",
                                "/collectible/*/comments",
                                "/post/*/comments",
                                "/collectible/*/reviews",
                                "/api/v1/recognition/status",
                                "/api/v1/categories",
                                "/api/v1/auth/oauth/providers",
                                "/api/v1/auth/features"
                        ).permitAll()

                        // Protected writes
                        .anyRequest().authenticated()
                )
                .authenticationProvider(authenticationProvider())
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        if (oauthEnabled) {
            oauthRegistrations.getObject();
            http.oauth2Login(oauth -> oauth
                    .successHandler(oauthSuccessHandler.getObject())
                    .failureHandler((request, response, exception) -> {
                        String callback = oauthSuccessHandler.getObject() instanceof OAuthLoginSuccessHandler handler
                                ? handler.callbackFor(request)
                                : frontendUrl + "/api/auth/oauth/callback";
                        if (request.getSession(false) != null) request.getSession(false).invalidate();
                        response.setHeader("Cache-Control", "no-store");
                        response.setHeader("Referrer-Policy", "no-referrer");
                        response.setStatus(HttpStatus.SEE_OTHER.value());
                        response.setHeader("Location", callback + "?error=oauth_failed");
                    }));
        }

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();

        configuration.setAllowedOrigins(origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        // Idempotency-Key: the scanner and the condition rating send it, and a browser refuses unlisted headers.
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "Origin", "X-Requested-With",
                "Idempotency-Key"));
        configuration.setExposedHeaders(List.of("Location", "Authorization"));
        // Browser cookies terminate at the same-origin Astro BFF; Spring remains bearer-only.
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
