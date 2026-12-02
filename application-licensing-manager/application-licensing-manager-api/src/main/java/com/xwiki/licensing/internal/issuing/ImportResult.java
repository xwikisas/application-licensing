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

import java.util.Arrays;
import java.util.List;

/**
 * The outcome of an instance import (spec 5.4): the checked lines, and the account's volume usage before and after.
 *
 * @version $Id$
 * @since 1.34
 */
public class ImportResult
{
    private final List<ImportEntry> entries;

    private final boolean dryRun;

    private final Policy policy;

    private final VolumeUsage usageBefore;

    private final VolumeUsage usageAfter;

    /**
     * @param entries the checked lines
     * @param dryRun whether nothing was written
     * @param policy the policy of the account
     * @param usageBefore the account's usage before the import
     * @param usageAfter the account's usage once the imported instances count
     */
    public ImportResult(List<ImportEntry> entries, boolean dryRun, Policy policy, VolumeUsage usageBefore,
        VolumeUsage usageAfter)
    {
        this.entries = entries;
        this.dryRun = dryRun;
        this.policy = policy;
        this.usageBefore = usageBefore;
        this.usageAfter = usageAfter;
    }

    /**
     * @return the checked lines, in input order
     */
    public List<ImportEntry> getEntries()
    {
        return this.entries;
    }

    /**
     * @return whether this was a dry run, which writes nothing
     */
    public boolean isDryRun()
    {
        return this.dryRun;
    }

    /**
     * @param status an outcome
     * @return the number of lines with that outcome
     */
    public long getCount(ImportEntry.Status status)
    {
        return this.entries.stream().filter(entry -> entry.getStatus() == status).count();
    }

    /**
     * @return the volume limits, to iterate over in the UI
     */
    public List<VolumeLimit> getVolumeLimits()
    {
        return Arrays.asList(VolumeLimit.values());
    }

    /**
     * @param limit a volume limit
     * @return what the limit counted before the import
     */
    public long getUsageBefore(VolumeLimit limit)
    {
        return this.usageBefore.get(limit);
    }

    /**
     * @param limit a volume limit
     * @return what the limit counts once the imported instances count
     */
    public long getUsageAfter(VolumeLimit limit)
    {
        return this.usageAfter.get(limit);
    }

    /**
     * @param limit a volume limit
     * @return the value of the limit in the account's policy, or {@code null} when it sets none
     */
    public Long getLimit(VolumeLimit limit)
    {
        return limit.getMax(this.policy);
    }
}
