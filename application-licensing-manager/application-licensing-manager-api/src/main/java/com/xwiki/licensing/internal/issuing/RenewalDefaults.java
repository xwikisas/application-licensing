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
        Long maxUserCount = inheritMaxUserCount(current, policy);
        if (maxUserCount == null || maxUserCount <= 0) {
            maxUserCount = policy.getDefaultUserCount();
        }
        String support = inheritSupport(current, policy);
        Policy.LicenseeMode mode = inheritLicenseeMode(current, policy);
        if (mode == null) {
            mode = policy.getDefaultLicenseeMode();
        }
        return new RenewalDefaults(maxUserCount, support != null ? support : policy.getDefaultSupport(), mode,
            mode == Policy.LicenseeMode.CUSTOMER ? getLicensee(current) : null);
    }

    /**
     * @param current the record of the current license of an instance
     * @param policy the policy of the account
     * @return the user limit of the current license if the policy still allows it (a positive value up to the policy
     *     maximum, or unlimited when the policy has no maximum), {@code null} otherwise
     */
    static Long inheritMaxUserCount(LicenseRecord current, Policy policy)
    {
        Long count = current.getMaxUserCount();
        Long max = policy.getMaxUserCount() != null && policy.getMaxUserCount() >= 0 ? policy.getMaxUserCount() : null;
        if (count == null || (max == null ? count == 0 || count < IssuingPlan.UNLIMITED : count < 1 || count > max)) {
            return null;
        }
        return count;
    }

    /**
     * @param current the record of the current license of an instance
     * @param policy the policy of the account
     * @return the support level of the current license if the policy still allows it, {@code null} otherwise
     */
    static String inheritSupport(LicenseRecord current, Policy policy)
    {
        String support = current.getSupport();
        return support != null && policy.getSupportLevels().contains(support) ? support : null;
    }

    /**
     * @param current the record of the current license of an instance
     * @param policy the policy of the account
     * @return the licensee mode of the current license ({@code partner} when its licensee is the partner of the
     *     policy, {@code none} when it has none, {@code customer} otherwise) if the policy still allows it,
     *     {@code null} otherwise
     */
    static Policy.LicenseeMode inheritLicenseeMode(LicenseRecord current, Policy policy)
    {
        Policy.Licensee licensee = getLicensee(current);
        Policy.Licensee partner = policy.getLicensee();
        Policy.LicenseeMode mode;
        if (StringUtils.isAllBlank(licensee.getFirstName(), licensee.getLastName(), licensee.getEmail())) {
            mode = Policy.LicenseeMode.NONE;
        } else if (partner != null && Objects.equals(licensee.getFirstName(), partner.getFirstName())
            && Objects.equals(licensee.getLastName(), partner.getLastName())
            && StringUtils.equalsIgnoreCase(licensee.getEmail(), partner.getEmail()))
        {
            mode = Policy.LicenseeMode.PARTNER;
        } else {
            mode = Policy.LicenseeMode.CUSTOMER;
        }
        return policy.getLicenseeModes().contains(mode) ? mode : null;
    }

    /**
     * @param current the record of a license
     * @return the licensee of the license
     */
    static Policy.Licensee getLicensee(LicenseRecord current)
    {
        return new Policy.Licensee(current.getFirstName(), current.getLastName(), current.getEmail());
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
