package cl.rankkings.social_service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GatewayTrustFilterTest {
    private final GatewayTrustFilter filter = new GatewayTrustFilter();

    @Test
    void allowsSwaggerPathsOnlyWhenLocalSwaggerAccessIsEnabled() {
        MockHttpServletRequest docsRequest = new MockHttpServletRequest("GET", "/v3/api-docs");
        MockHttpServletRequest uiRequest = new MockHttpServletRequest("GET", "/swagger-ui/index.html");
        MockHttpServletRequest apiRequest = new MockHttpServletRequest("GET", "/posts");

        assertFalse(filter.shouldNotFilter(docsRequest));
        ReflectionTestUtils.setField(filter, "swaggerLocalAccess", true);

        assertTrue(filter.shouldNotFilter(docsRequest));
        assertTrue(filter.shouldNotFilter(uiRequest));
        assertFalse(filter.shouldNotFilter(apiRequest));
    }
}
