/*
 * See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
package com.xwiki.licensing.internal.issuing;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;

/**
 * The values the renewal form of the owner page starts with: the ones of the current license of the instance, so that
 * a renewal keeps its user limit, support level and licensee unless the owner changes them. A value the policy doesn't
 * allow anymore is replaced by the default of the policy.
 *
 * @version $Id$
 * @since 1.34
 */
public final class RenewalDefaults
{
    private final Long maxUserCount;

    private final String support;

    private final String licenseeMode;

    private final Map<String, String> customer = new LinkedHashMap<>();

    private RenewalDefaults(Long maxUserCount, String support, Policy.LicenseeMode licenseeMode,
        Policy.Licensee customer)
    {
        this.maxUserCount = maxUserCount;
        this.support = support;
        this.licenseeMode = licenseeMode.name().toLowerCase(Locale.ROOT);
        if (customer != null) {
            this.customer.put("firstName", customer.getFirstName());
            this.customer.put("lastName", customer.getLastName());
            this.customer.put("email", customer.getEmail());
        }
    }

    /**
     * @param current the record of the current license of the instance, {@code null} if it has none
     * @param policy the policy of the account
     * @return the values of the renewal form
     */
    public static RenewalDefaults of(LicenseRecord current, Policy policy)
    {
        if (current == null) {
            return new RenewalDefaults(policy.getDefaultUserCount(), policy.getDefaultSupport(),
                policy.getDefaultLicenseeMode(), null);
        }

        // An unlimited license (-1) gets the default of the policy: the form accepts positive values only.
        Long maxUserCount = current.getMaxUserCount() != null && current.getMaxUserCount() > 0
            ? current.getMaxUserCount() : policy.getDefaultUserCount();
        String support = current.getSupport() != null && policy.getSupportLevels().contains(current.getSupport())
            ? current.getSupport() : policy.getDefaultSupport();

        Policy.Licensee licensee =
            new Policy.Licensee(current.getFirstName(), current.getLastName(), current.getEmail());
        Policy.LicenseeMode mode = getLicenseeMode(licensee, policy);
        if (!policy.getLicenseeModes().contains(mode)) {
            mode = policy.getDefaultLicenseeMode();
        }
        return new RenewalDefaults(maxUserCount, support, mode, mode == Policy.LicenseeMode.CUSTOMER ? licensee : null);
    }

    private static Policy.LicenseeMode getLicenseeMode(Policy.Licensee licensee, Policy policy)
    {
        if (StringUtils.isAllBlank(licensee.getFirstName(), licensee.getLastName(), licensee.getEmail())) {
            return Policy.LicenseeMode.NONE;
        }
        Policy.Licensee partner = policy.getLicensee();
        if (Objects.equals(licensee.getFirstName(), partner.getFirstName())
            && Objects.equals(licensee.getLastName(), partner.getLastName())
            && StringUtils.equalsIgnoreCase(licensee.getEmail(), partner.getEmail()))
        {
            return Policy.LicenseeMode.PARTNER;
        }
        return Policy.LicenseeMode.CUSTOMER;
    }

    /**
     * @return the user limit, {@code null} when the policy has no default
     */
    public Long getMaxUserCount()
    {
        return this.maxUserCount;
    }

    /**
     * @return the support level, {@code null} when the policy has no default
     */
    public String getSupport()
    {
        return this.support;
    }

    /**
     * @return the licensee mode, as in the requests ({@code partner}, {@code customer} or {@code none})
     */
    public String getLicenseeMode()
    {
        return this.licenseeMode;
    }

    /**
     * @return the customer licensed by the current license ({@code firstName}, {@code lastName} and {@code email}, as
     *     the fields of the form), empty unless the licensee mode is {@code customer}
     */
    public Map<String, String> getCustomer()
    {
        return Collections.unmodifiableMap(this.customer);
    }
}
