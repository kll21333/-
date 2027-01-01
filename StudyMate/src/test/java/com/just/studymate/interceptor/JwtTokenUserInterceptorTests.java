package com.just.studymate.interceptor;

import com.just.studymate.context.BaseContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;

class JwtTokenUserInterceptorTests {

    private final JwtTokenUserInterceptor interceptor = new JwtTokenUserInterceptor();

    @AfterEach
    void clearUser() {
        BaseContext.removeCurrentId();
    }

    @Test
    void clearsPreviousUserBeforeHandlingNextRequest() throws Exception {
        BaseContext.setCurrentId(10L);
        assertTrue(interceptor.preHandle(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object()));
        assertNull(BaseContext.getCurrentId());
    }

    @Test
    void clearsUserAfterRequestIncludingExceptionalCompletion() {
        BaseContext.setCurrentId(10L);
        interceptor.afterCompletion(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object(), new RuntimeException("test"));
        assertNull(BaseContext.getCurrentId());
    }
}
