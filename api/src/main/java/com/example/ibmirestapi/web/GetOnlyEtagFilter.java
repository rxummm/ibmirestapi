package com.example.ibmirestapi.web;

import org.springframework.web.filter.ShallowEtagHeaderFilter;

import javax.servlet.http.HttpServletRequest;

/**
 * Adds an ETag header to GET responses so clients can revalidate with
 * {@code If-None-Match} and get a 304 without a body.
 */
public class GetOnlyEtagFilter extends ShallowEtagHeaderFilter {

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"GET".equalsIgnoreCase(request.getMethod());
    }
}
