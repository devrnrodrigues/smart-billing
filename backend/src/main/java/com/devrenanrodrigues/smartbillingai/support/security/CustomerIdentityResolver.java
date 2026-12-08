package com.devrenanrodrigues.smartbillingai.support.security;

import jakarta.servlet.http.HttpServletRequest;

public interface CustomerIdentityResolver {

    AuthenticatedCustomerPrincipal resolveCurrentCustomer(HttpServletRequest request);
}
