package com.finedge.customer.api;

import java.util.UUID;

/**
 * A question the customer module needs answered, but not by itself: only the auth module knows roles.
 * This module owns the interface and auth implements it, so customer still does not depend on auth
 * (dependency inversion, the D in SOLID).
 */
public interface StaffDirectory {

    boolean isActiveBankEmployee(UUID userId);
}
