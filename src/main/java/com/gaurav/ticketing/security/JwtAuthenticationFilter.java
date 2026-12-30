package com.gaurav.ticketing.security;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.AccountStatusUserDetailsChecker;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final AccountStatusUserDetailsChecker accountChecker = new AccountStatusUserDetailsChecker();

    public JwtAuthenticationFilter(JwtService jwtService, UserDetailsService userDetailsService) {
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        boolean isBearer = header != null && (header.equalsIgnoreCase("Bearer")
                || header.regionMatches(true, 0, "Bearer ", 0, 7));
        if (!isBearer) {
            filterChain.doFilter(request, response);
            return;
        }

        final String username;
        try {
            String token = header.length() > 6 ? header.substring(7).trim() : "";
            username = jwtService.validateAccessTokenAndGetSubject(token);
        } catch (JwtException | IllegalArgumentException ex) {
            rejectUnauthorized(response);
            return;
        }

        final UserDetails user;
        try {
            user = userDetailsService.loadUserByUsername(username);
            accountChecker.check(user);
        } catch (UsernameNotFoundException | AccountStatusException ex) {
            rejectUnauthorized(response);
            return;
        }

        if (!username.equalsIgnoreCase(user.getUsername())) {
            rejectUnauthorized(response);
            return;
        }

        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                user, null, user.getAuthorities()
        );
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);

        filterChain.doFilter(request, response);
    }

    private void rejectUnauthorized(HttpServletResponse response) throws IOException {
        SecurityContextHolder.clearContext();
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setHeader("WWW-Authenticate", "Bearer error=\"invalid_token\"");
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write(
                "{\"type\":\"about:blank\",\"title\":\"Unauthorized\",\"status\":401,\"detail\":\"Invalid or expired bearer token\",\"errorCode\":\"INVALID_TOKEN\"}"
        );
    }
}
