package pe.collectioneer.identity.interfaces.rest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "oauth.enabled=true", "GOOGLE_CLIENT_ID=test-google", "GOOGLE_CLIENT_SECRET=test-google-secret",
        "GITHUB_CLIENT_ID=test-github", "GITHUB_CLIENT_SECRET=test-github-secret"
})
@AutoConfigureMockMvc
class OAuthEnabledConfigurationTest {
    @Autowired MockMvc mvc;

    @Test
    void googleAuthorizationUsesProviderAndSessionState() throws Exception {
        mvc.perform(get("/oauth2/authorization/google"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("accounts.google.com")))
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("state=")));
    }

    @Test
    void githubAuthorizationUsesOnlyIdentityScopes() throws Exception {
        mvc.perform(get("/oauth2/authorization/github"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("github.com/login/oauth/authorize")))
                .andExpect(header().string("Location", org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("repo"))));
    }

    @Test
    void frontendStartBindsFlowToServerSession() throws Exception {
        String flow = UUID.randomUUID().toString();
        mvc.perform(get("/api/v1/auth/oauth/start/google").param("flow", flow))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "/oauth2/authorization/google"))
                .andExpect(request().sessionAttribute(OAuthStartController.FLOW_SESSION_KEY, flow));
        mvc.perform(get("/api/v1/auth/oauth/start/google").param("flow", "invalid"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/auth/oauth/start/other").param("flow", flow))
                .andExpect(status().isBadRequest());
    }

    @Test
    void mobileStartRecordsClientAndRejectsUnknownClients() throws Exception {
        String flow = UUID.randomUUID().toString();
        mvc.perform(get("/api/v1/auth/oauth/start/google").param("flow", flow).param("client", "mobile"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "/oauth2/authorization/google"))
                .andExpect(request().sessionAttribute(OAuthStartController.CLIENT_SESSION_KEY, "mobile"));
        mvc.perform(get("/api/v1/auth/oauth/start/google").param("flow", flow).param("client", "evil.example"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void mobileCallbackIsTheFixedAppSchemeAndWebStaysOnFrontend() {
        var handler = new pe.collectioneer.identity.infrastructure.oauth.OAuthLoginSuccessHandler(
                null, null, null, null, "http://localhost:3000");
        var mobile = new org.springframework.mock.web.MockHttpServletRequest();
        mobile.getSession(true).setAttribute(OAuthStartController.CLIENT_SESSION_KEY, "mobile");
        org.junit.jupiter.api.Assertions.assertEquals("collectionner://oauth/callback", handler.callbackFor(mobile));
        var web = new org.springframework.mock.web.MockHttpServletRequest();
        org.junit.jupiter.api.Assertions.assertEquals(
                "http://localhost:3000/api/auth/oauth/callback", handler.callbackFor(web));
    }

    @Test
    void providersReportsEnabledState() throws Exception {
        mvc.perform(get("/api/v1/auth/oauth/providers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.google").value(true));
    }
}
