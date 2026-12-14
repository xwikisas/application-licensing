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
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import org.xwiki.model.reference.DocumentReference;

/**
 * The usage of one account in the usage report (spec 6): its active instances, the licenses issued in the report
 * period, and its volume usage against its policy limits.
 *
 * @version $Id$
 * @since 1.34
 */
public class AccountUsage
{
    private final DocumentReference account;

    private final String accountName;

    private final Policy policy;

    private final List<InstanceUsage> instances;

    private final VolumeUsage usage;

    /**
     * @param account the account
     * @param accountName the account, serialized relative to the main wiki
     * @param policy the policy of the account, or {@code null} when it has none
     * @param instances the instances of the account
     * @param usage the volume usage of the account
     */
    public AccountUsage(DocumentReference account, String accountName, Policy policy, List<InstanceUsage> instances,
        VolumeUsage usage)
    {
        this.account = account;
        this.accountName = accountName;
        this.policy = policy;
        this.instances = instances;
        this.usage = usage;
    }

    /**
     * @return the account
     */
    public DocumentReference getAccount()
    {
        return this.account;
    }

    /**
     * @return the account, serialized relative to the main wiki
     */
    public String getAccountName()
    {
        return this.accountName;
    }

    /**
     * @return the policy of the account, or {@code null} when it has none
     */
    public Policy getPolicy()
    {
        return this.policy;
    }

    /**
     * @return all the instances of the account, ordered by instance id
     */
    public List<InstanceUsage> getInstances()
    {
        return this.instances;
    }

    /**
     * @return the active production instances
     */
    public List<InstanceUsage> getActiveProdInstances()
    {
        return getActiveInstances(Environment.PROD);
    }

    /**
     * @return the active test instances
     */
    public List<InstanceUsage> getActiveTestInstances()
    {
        return getActiveInstances(Environment.TEST);
    }

    /**
     * @return the licenses issued in the report period for the account's instances, the latest first
     */
    public List<LicenseRecord> getIssuedLicenses()
    {
        return this.instances.stream().flatMap(instance -> instance.getIssuedLicenses().stream())
            .sorted(Comparator.comparing(LicenseRecord::getIssueDate).reversed()).collect(Collectors.toList());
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
     * @return what the limit counts for the account
     */
    public long getUsage(VolumeLimit limit)
    {
        return this.usage.get(limit);
    }

    /**
     * @param limit a volume limit
     * @return the value of the limit in the account's policy, or {@code null} when it sets none or there is no policy
     */
    public Long getLimit(VolumeLimit limit)
    {
        return this.policy != null ? limit.getMax(this.policy) : null;
    }

    private List<InstanceUsage> getActiveInstances(Environment environment)
    {
        return this.instances.stream()
            .filter(instance -> instance.isActive() && instance.getInstance().getEnvironment() == environment)
            .collect(Collectors.toList());
    }
}
