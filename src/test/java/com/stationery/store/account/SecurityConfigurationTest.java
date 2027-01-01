package com.stationery.store.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@WebMvcTest(controllers = {LoginController.class, HomeController.class})
@ContextConfiguration(classes = {LoginController.class, HomeController.class, SecurityConfiguration.class,
        SecurityConfigurationTest.PasswordConfiguration.class})
class SecurityConfigurationTest {

    @Autowired MockMvc mvc;
    @Autowired BCryptPasswordEncoder encoder;
    @MockitoBean UserDetailsService users;

    @Test
    void loginPageIsPublicAndInventoryRequiresAuthentication() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/login"));

        mvc.perform(get("/inventory"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void managerCanLogInAndLogOut() throws Exception {
        when(users.loadUserByUsername("manager")).thenReturn(User.withUsername("manager")
                .password(encoder.encode("test-only-password"))
                .roles("MANAGER")
                .build());

        MvcResult loginPage = mvc.perform(get("/login")).andExpect(status().isOk()).andReturn();
        MockHttpSession session = (MockHttpSession) loginPage.getRequest().getSession();
        String csrf = csrfToken(loginPage);

        mvc.perform(post("/login").session(session)
                        .param("username", "manager")
                        .param("password", "test-only-password")
                        .param("_csrf", csrf))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));

        mvc.perform(get("/?continue").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));

        MvcResult secondPage = mvc.perform(get("/login").session(session)).andReturn();
        mvc.perform(post("/logout").session(session)
                        .param("_csrf", csrfToken(secondPage)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));
    }

    @Test
    void staffCannotSubmitStockImport() throws Exception {
        when(users.loadUserByUsername("staff")).thenReturn(User.withUsername("staff")
                .password(encoder.encode("test-only-password"))
                .roles("STAFF")
                .build());
        MvcResult loginPage = mvc.perform(get("/login")).andReturn();
        MockHttpSession session = (MockHttpSession) loginPage.getRequest().getSession();
        mvc.perform(post("/login").session(session)
                        .param("username", "staff")
                        .param("password", "test-only-password")
                        .param("_csrf", csrfToken(loginPage)))
                .andExpect(status().is3xxRedirection());

        MvcResult page = mvc.perform(get("/login").session(session)).andReturn();
        mvc.perform(post("/inventory/import").session(session)
                        .param("_csrf", csrfToken(page)))
                .andExpect(status().isForbidden());
    }

    private String csrfToken(MvcResult page) throws Exception {
        Matcher matcher = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"")
                .matcher(page.getResponse().getContentAsString());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    @Configuration
    static class PasswordConfiguration {
        @Bean BCryptPasswordEncoder encoder() {
            return new BCryptPasswordEncoder();
        }
    }
}
