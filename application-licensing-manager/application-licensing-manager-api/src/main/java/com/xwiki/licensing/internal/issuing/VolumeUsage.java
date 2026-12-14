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

import java.util.HashMap;
import java.util.Map;

/**
 * The active instances of an account and their user limits, counted against the volume limits (spec 3.7). An
 * instance is active when it has at least one unexpired generated license.
 *
 * @version $Id$
 * @since 1.34
 */
public final class VolumeUsage
{
    private final Map<String, Environment> environments = new HashMap<>();

    private final Map<String, Long> users = new HashMap<>();

    /**
     * Counts an active instance. Adding the same instance again keeps the larger user limit, since its licenses with
     * the larger limit are still valid.
     *
     * @param instanceId the instance id
     * @param environment the environment of the instance
     * @param userCount the user limit counted for the instance; only production instances count against the total
     */
    public void add(String instanceId, Environment environment, long userCount)
    {
        this.environments.put(instanceId, environment);
        if (environment == Environment.PROD) {
            this.users.merge(instanceId, userCount, Math::max);
        }
    }

    /**
     * @param limit a volume limit
     * @return the current value of what the limit counts
     */
    public long get(VolumeLimit limit)
    {
        switch (limit) {
            case ACTIVE_PROD_INSTANCES:
                return count(Environment.PROD);
            case ACTIVE_TEST_INSTANCES:
                return count(Environment.TEST);
            default:
                return this.users.values().stream().mapToLong(Long::longValue).sum();
        }
    }

    /**
     * @return a copy, to compute the usage after an issuance
     */
    public VolumeUsage copy()
    {
        VolumeUsage copy = new VolumeUsage();
        copy.environments.putAll(this.environments);
        copy.users.putAll(this.users);
        return copy;
    }

    private long count(Environment environment)
    {
        return this.environments.values().stream().filter(environment::equals).count();
    }
}
