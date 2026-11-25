package pe.collectioneer.identity.infrastructure.oauth;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import pe.collectioneer.identity.interfaces.rest.OAuthStartController;

@Component
@ConditionalOnProperty(name = "oauth.enabled", havingValue = "true")
public class OAuthLoginSuccessHandler implements AuthenticationSuccessHandler {
    private static final Logger log = LoggerFactory.getLogger(OAuthLoginSuccessHandler.class);
    private final OAuthAccountService accounts;
    private final OAuthTicketService tickets;
    private final GitHubEmailService gitHubEmails;
    private final OAuth2AuthorizedClientService clients;
    private final URI frontendCallback;

    /** Fixed deep link handled only by the Collectionner app; never taken from the request. */
    public static final String MOBILE_CALLBACK = "collectionner://oauth/callback";

    public OAuthLoginSuccessHandler(OAuthAccountService accounts, OAuthTicketService tickets,
                                    GitHubEmailService gitHubEmails,
                                    OAuth2AuthorizedClientService clients,
                                    @Value("${frontend.url:http://localhost:3000}") String frontendUrl) {
        this.accounts = accounts;
        this.tickets = tickets;
        this.gitHubEmails = gitHubEmails;
        this.clients = clients;
        URI origin = URI.create(frontendUrl);
        if (origin.getHost() == null || origin.getUserInfo() != null || origin.getQuery() != null
                || origin.getFragment() != null || (origin.getPath() != null && !origin.getPath().isBlank() && !origin.getPath().equals("/"))
                || !("https".equals(origin.getScheme()) || ("http".equals(origin.getScheme())
                && ("localhost".equals(origin.getHost()) || "127.0.0.1".equals(origin.getHost()))))) {
            throw new IllegalStateException("FRONTEND_URL must be an HTTPS origin or local HTTP origin");
        }
        this.frontendCallback = URI.create(frontendUrl.replaceAll("/$", "") + "/api/auth/oauth/callback");
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException, ServletException {
        OAuth2AuthenticationToken authenticatedToken = authentication instanceof OAuth2AuthenticationToken oauth ? oauth : null;
        try {
            if (authenticatedToken == null) {
                throw new BadCredentialsException("Autenticación OAuth inválida");
            }
            OAuth2AuthenticationToken token = authenticatedToken;
            String provider = token.getAuthorizedClientRegistrationId();
            OAuth2User principal = token.getPrincipal();
            String subject;
            String email;
            boolean verified;
            String name;
            String avatar;
            if ("google".equals(provider) && principal instanceof OidcUser oidc) {
                subject = oidc.getSubject();
                email = oidc.getEmail();
                verified = Boolean.TRUE.equals(oidc.getEmailVerified());
                name = oidc.getFullName();
                avatar = oidc.getPicture();
            } else if ("github".equals(provider)) {
                Object id = principal.getAttribute("id");
                subject = id == null ? null : id.toString();
                var client = clients.loadAuthorizedClient(provider, token.getName());
                if (client == null) throw new BadCredentialsException("Cliente GitHub no disponible");
                email = gitHubEmails.verifiedEmail(client.getAccessToken().getTokenValue());
                verified = true;
                name = principal.getAttribute("name");
                if (name == null || name.isBlank()) name = principal.getAttribute("login");
                avatar = principal.getAttribute("avatar_url");
            } else {
                throw new BadCredentialsException("Proveedor OAuth no soportado");
            }
            Object flowValue = request.getSession(false) == null ? null : request.getSession(false).getAttribute(OAuthStartController.FLOW_SESSION_KEY);
            if (!(flowValue instanceof String flow) || !flow.matches("[0-9a-fA-F-]{36}")) {
                throw new BadCredentialsException("Flujo OAuth no iniciado desde la interfaz");
            }
            String callback = callbackFor(request);
            var user = accounts.resolveOrCreate(provider, subject, email, verified, name, avatar);
            String ticket = tickets.issue(user.getId());
            if (request.getSession(false) != null) request.getSession(false).invalidate();
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("Referrer-Policy", "no-referrer");
            response.setStatus(HttpServletResponse.SC_SEE_OTHER);
            response.setHeader("Location", callback + "?ticket=" + ticket + "&flow=" + flow);
        } catch (RuntimeException e) {
            log.warn("OAuth login rejected (provider={}, cause={})",
                    authenticatedToken == null ? "unknown" : authenticatedToken.getAuthorizedClientRegistrationId(),
                    e.getClass().getSimpleName());
            String callback = callbackFor(request);
            if (request.getSession(false) != null) request.getSession(false).invalidate();
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("Referrer-Policy", "no-referrer");
            response.setStatus(HttpServletResponse.SC_SEE_OTHER);
            response.setHeader("Location", callback + "?error=oauth_failed");
        } finally {
            if (authenticatedToken != null) {
                try {
                    clients.removeAuthorizedClient(authenticatedToken.getAuthorizedClientRegistrationId(),
                            authenticatedToken.getName());
                } catch (RuntimeException cleanupFailure) {
                    log.warn("OAuth authorized client cleanup failed (provider={})",
                            authenticatedToken.getAuthorizedClientRegistrationId());
                }
            }
        }
    }

    /** Where to send the browser once the provider returns: the app deep link for flows started by the app. */
    public String callbackFor(HttpServletRequest request) {
        var session = request.getSession(false);
        Object client = session == null ? null : session.getAttribute(OAuthStartController.CLIENT_SESSION_KEY);
        return "mobile".equals(client) ? MOBILE_CALLBACK : frontendCallback.toString();
    }
}
