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

import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * The usage of one instance in the usage report: whether it is active, until when, how many users it counts for, and
 * the licenses issued for it in the report period.
 *
 * @version $Id$
 * @since 1.34
 */
public class InstanceUsage
{
    private final InstanceRecord instance;

    private final boolean active;

    private final Date activeUntil;

    private final long users;

    private final List<LicenseRecord> issued;

    /**
     * @param instance the instance record
     * @param licenses the generated licenses of the instance
     * @param from the start of the report period, included
     * @param to the end of the report period, excluded
     * @param now the current date
     * @param unlimited the user count of an instance with unlimited users, see
     *     {@link VolumeLimits#getUnlimitedWeight(Policy)}
     */
    public InstanceUsage(InstanceRecord instance, List<LicenseRecord> licenses, Date from, Date to, Date now,
        long unlimited)
    {
        this.instance = instance;
        this.active = licenses.stream().anyMatch(license -> VolumeLimits.isActive(license, now));
        this.activeUntil = licenses.stream().map(LicenseRecord::getExpirationDate).filter(Objects::nonNull)
            .max(Comparator.naturalOrder()).orElse(null);
        this.users = this.active && instance.getEnvironment() == Environment.PROD
            ? VolumeLimits.getUserCount(licenses, now, unlimited) : 0;
        this.issued = licenses.stream().filter(license -> license.getIssueDate() != null
            && !license.getIssueDate().before(from) && license.getIssueDate().before(to)).collect(Collectors.toList());
    }

    /**
     * @return the instance record
     */
    public InstanceRecord getInstance()
    {
        return this.instance;
    }

    /**
     * @return whether the instance has at least one unexpired license
     */
    public boolean isActive()
    {
        return this.active;
    }

    /**
     * @return the latest expiration date of the instance's licenses, or {@code null} when it has none
     */
    public Date getActiveUntil()
    {
        return this.activeUntil;
    }

    /**
     * @return the users the instance counts for in the account's total: 0 for a test or inactive instance
     */
    public long getUsers()
    {
        return this.users;
    }

    /**
     * @return the licenses of the instance issued in the report period, the latest first
     */
    public List<LicenseRecord> getIssuedLicenses()
    {
        return this.issued;
    }
}
