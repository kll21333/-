package com.just.studymate.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.just.studymate.constant.JwtClaimsConstant;
import com.just.studymate.constant.MessageConstant;
import com.just.studymate.context.BaseContext;
import com.just.studymate.mapper.UserMapper;
import com.just.studymate.pojo.entity.User;
import com.just.studymate.properties.JwtProperties;
import com.just.studymate.result.Result;
import com.just.studymate.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
@Slf4j
public class JwtTokenUserInterceptor implements HandlerInterceptor {

    @Autowired
    private JwtProperties jwtProperties;
    @Autowired
    private UserMapper userMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        BaseContext.removeCurrentId();
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }

        String token = request.getHeader(jwtProperties.getTokenName());
        try {
            Claims claims = JwtUtil.parseJWT(jwtProperties.getSecretKey(), token);
            Long userId = Long.valueOf(claims.get(JwtClaimsConstant.USER_ID).toString());
            User user = userMapper.getById(userId);
            if (user == null) {
                write401(response, MessageConstant.USER_NOT_LOGIN);
                return false;
            }
            if (user.getBanned() != null && user.getBanned() == 1) {
                write401(response, "账号已被封禁，请联系管理员");
                return false;
            }
            BaseContext.setCurrentId(userId);
            return true;
        } catch (ExpiredJwtException ex) {
            log.info("令牌已过期");
            write401(response);
            return false;
        } catch (Exception ex) {
            log.info("无效令牌");
            write401(response);
            return false;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        BaseContext.removeCurrentId();
    }

    private void write401(HttpServletResponse response) throws Exception {
        write401(response, MessageConstant.USER_NOT_LOGIN);
    }

    private void write401(HttpServletResponse response, String message) throws Exception {
        response.setStatus(401);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(new ObjectMapper().writeValueAsString(Result.error(message)));
    }
}
