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

import java.util.function.Function;

/**
 * The volume limits of a policy (spec 3.7).
 *
 * @version $Id$
 * @since 1.34
 */
public enum VolumeLimit
{
    /**
     * The production instances with at least one unexpired license.
     */
    ACTIVE_PROD_INSTANCES("active production instances", policy -> toLong(policy.getMaxActiveProdInstances())),

    /**
     * The test instances with at least one unexpired license.
     */
    ACTIVE_TEST_INSTANCES("active test instances", policy -> toLong(policy.getMaxActiveTestInstances())),

    /**
     * The sum of the user limits of the active production instances.
     */
    TOTAL_USERS("users on active production instances", Policy::getMaxTotalUsers);

    private final String label;

    private final Function<Policy, Long> max;

    VolumeLimit(String label, Function<Policy, Long> max)
    {
        this.label = label;
        this.max = max;
    }

    /**
     * @return what the limit counts, for messages
     */
    public String getLabel()
    {
        return this.label;
    }

    /**
     * @param policy a policy
     * @return the value of this limit in the policy, or {@code null} when the policy sets no limit
     */
    public Long getMax(Policy policy)
    {
        return this.max.apply(policy);
    }

    private static Long toLong(Integer value)
    {
        return value != null ? value.longValue() : null;
    }
}
