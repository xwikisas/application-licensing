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

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.inject.Inject;
import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.query.Query;
import org.xwiki.query.QueryException;
import org.xwiki.query.QueryManager;

import com.xwiki.licensing.LicenseType;
import com.xwiki.licensing.internal.issuing.LicenseRecordStore.OwnRecordFilter;
import com.xwiki.licensing.manager.IssuingException;

/**
 * Counts the active instances of an account and checks the volume limits of its policy (spec 3.7). Usage is counted
 * from the generated, unexpired licenses, because the store can't see the deployments. The {@code quotaPeriod} of
 * the policy isn't applied yet: usage is always the current active instances.
 *
 * @version $Id$
 * @since 1.34
 */
@Component(roles = VolumeLimits.class)
@Singleton
public class VolumeLimits
{
    /**
     * The thresholds that send an alert, in percent of a limit, largest first.
     */
    static final int[] THRESHOLDS = {100, 80};

    private static final long PERCENT = 100;

    private static final String INSTANCE_CREATED_DATE = "instance.createdDate";

    private static final String ACTIVE_LICENSES = "from Document doc, "
        + "doc.object(License.Code.LicenseDetailsClass) license%s, Document instanceDoc, "
        + "instanceDoc.object(License.Code.API.InstanceClass) instance "
        + "where license.instanceId = instance.instanceId and instance.account in (:accounts) "
        + "and license.hasLicense = 1 and license.expirationDate > :now";

    /**
     * The active instances of the account and their environment.
     */
    private static final String ACTIVE_INSTANCES_QUERY =
        "select distinct instance.instanceId, instance.environment " + ACTIVE_LICENSES;

    /**
     * The user limits of the unexpired licenses of the account's production instances. A separate query, because a
     * license without a user limit has no {@code maxUserCount} property, and selecting it would leave the license
     * out. The trials left from before a promotion don't count.
     */
    private static final String USER_COUNTS_QUERY = "select instance.instanceId, license.maxUserCount "
        + ACTIVE_LICENSES + " and instance.environment = 'prod' and license.type <> 'trial'";

    @Inject
    private QueryManager queryManager;

    @Inject
    private InstanceRecordStore instanceRecordStore;

    @Inject
    private ApiConfiguration configuration;

    /**
     * @param policy the policy of the account
     * @param now the current date
     * @return the active instances of the account and their user limits
     * @throws IssuingException if the licenses can't be counted
     */
    public VolumeUsage getUsage(Policy policy, Date now) throws IssuingException
    {
        try {
            long unlimited = getUnlimitedWeight(policy);
            VolumeUsage usage = new VolumeUsage();
            Set<String> counted = new HashSet<>();
            for (Object[] row : execute(USER_COUNTS_QUERY, policy, now)) {
                usage.add((String) row[0], Environment.PROD, getWeight((Number) row[1], unlimited));
                counted.add((String) row[0]);
            }
            for (Object[] row : execute(ACTIVE_INSTANCES_QUERY, policy, now)) {
                String instanceId = (String) row[0];
                Environment environment = Environment.fromValue((String) row[1]).orElse(null);
                // A production instance whose licenses have no user limit counts as unlimited.
                boolean uncounted = environment == Environment.PROD && !counted.contains(instanceId);
                if (environment == Environment.TEST || uncounted) {
                    usage.add(instanceId, environment, unlimited);
                }
            }
            return usage;
        } catch (QueryException e) {
            throw IssuingErrors.internal("Failed to count the active instances of the account.", e);
        }
    }

    /**
     * Checks the volume limits that the issuance would change. Renewing an active instance only counts if it raises
     * the instance's user limit; renewing an inactive one makes it active again; promoting one moves it from the test
     * instances to the production ones.
     *
     * @param plan the validated and classified request
     * @param now the issue date
     * @return the thresholds the issuance crosses (at most one per limit, the largest), to alert once it succeeded
     * @throws IssuingException 403 {@code quotaExceeded} if the issuance takes the account over a limit and the
     *     policy's quota mode is {@code reject}
     */
    public List<VolumeAlert> check(IssuingPlan plan, Date now) throws IssuingException
    {
        Policy policy = plan.getPolicy();
        List<VolumeAlert> alerts = new ArrayList<>();
        if (hasLimits(policy)) {
            VolumeUsage before = getUsage(policy, now);
            VolumeUsage after = getUsageAfter(plan, before);
            for (VolumeLimit limit : VolumeLimit.values()) {
                checkLimit(policy, limit, before.get(limit), after.get(limit)).ifPresent(alerts::add);
            }
        }
        return alerts;
    }

    private static VolumeUsage getUsageAfter(IssuingPlan plan, VolumeUsage before)
    {
        VolumeUsage after = before.copy();
        long userCount = getWeight(plan.getMaxUserCount(), getUnlimitedWeight(plan.getPolicy()));
        if (plan.isRenewal()) {
            after.add(plan.getExistingInstance().getInstanceId(), plan.getEnvironment(), userCount);
        } else {
            for (int i = 0; i < plan.getCount(); i++) {
                // Placeholder ids: the real ones are generated when the licenses are built.
                after.add("new:" + i, plan.getEnvironment(), userCount);
            }
        }
        return after;
    }

    private static Optional<VolumeAlert> checkLimit(Policy policy, VolumeLimit limit, long oldValue, long newValue)
        throws IssuingException
    {
        Long max = limit.getMax(policy);
        if (max == null || newValue <= oldValue) {
            return Optional.empty();
        }
        if (policy.getQuotaMode() == Policy.QuotaMode.REJECT && newValue > max) {
            throw IssuingErrors.forbidden(IssuingErrors.QUOTA_EXCEEDED, String.format(
                "The request would take the account to %d %s, over the limit of %d.", newValue, limit.getLabel(), max));
        }
        for (int threshold : THRESHOLDS) {
            if (newValue * PERCENT >= threshold * max && oldValue * PERCENT < threshold * max) {
                return Optional.of(new VolumeAlert(limit, threshold, newValue, max));
            }
        }
        return Optional.empty();
    }

    /**
     * Runs the statement once per filter of {@link LicenseRecordStore#getOwnRecordFilters(String)}, so that only
     * the instances' own licenses count (not the trials that the store issued to whoever knows the instance id). The
     * results don't overlap, and counting a row twice wouldn't matter anyway ({@link VolumeUsage#add} keeps one value
     * per instance).
     */
    private List<Object[]> execute(String statement, Policy policy, Date now) throws QueryException
    {
        List<Object[]> rows = new ArrayList<>();
        for (OwnRecordFilter own : LicenseRecordStore.getOwnRecordFilters(INSTANCE_CREATED_DATE)) {
            String ownStatement = String.format(statement, own.getJoin()) + " and " + own.getCondition();
            rows.addAll(this.queryManager.createQuery(ownStatement, Query.XWQL)
                .setWiki(this.configuration.getMainWiki().getName())
                .bindValue("accounts", this.instanceRecordStore.getAccountValues(policy.getAccount()))
                .bindValue("now", now).<Object[]>execute());
        }
        return rows;
    }

    private static boolean hasLimits(Policy policy)
    {
        for (VolumeLimit limit : VolumeLimit.values()) {
            if (limit.getMax(policy) != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param license a generated license
     * @param now the current date
     * @return whether the license is unexpired, which makes its instance active
     */
    static boolean isActive(LicenseRecord license, Date now)
    {
        return license.getExpirationDate() != null && license.getExpirationDate().after(now);
    }

    /**
     * Computes the user count of a production instance from its licenses, the way {@link #getUsage(Policy, Date)}
     * counts it from the store: the largest user limit among the unexpired licenses that have one (the trials left from
     * before a promotion aside), or the unlimited weight when none has one.
     *
     * @param licenses the generated licenses of the instance
     * @param now the current date
     * @param unlimited the weight of an unlimited instance, see {@link #getUnlimitedWeight(Policy)}
     * @return the user count of the instance in the total
     */
    static long getUserCount(List<LicenseRecord> licenses, Date now, long unlimited)
    {
        return licenses.stream().filter(license -> isActive(license, now) && license.getMaxUserCount() != null
            && license.getType() != LicenseType.TRIAL)
            .mapToLong(license -> getWeight(license.getMaxUserCount(), unlimited)).max().orElse(unlimited);
    }

    /**
     * @param userCount the user limit of a license: negative for unlimited, {@link Long#MAX_VALUE} or {@code null}
     *     when unspecified
     * @param unlimited the weight of an unlimited instance
     * @return the user count of the instance in the total
     */
    private static long getWeight(Number userCount, long unlimited)
    {
        if (userCount == null || userCount.longValue() < 0 || userCount.longValue() == Long.MAX_VALUE) {
            return unlimited;
        }
        return userCount.longValue();
    }

    /**
     * @param policy a policy
     * @return the user count of an unlimited instance in the total: the policy's maximum per instance, else the whole
     *     total limit (an unlimited instance alone fills it), else nothing (there is no total to compare with)
     */
    static long getUnlimitedWeight(Policy policy)
    {
        if (policy.getMaxUserCount() != null && policy.getMaxUserCount() >= 0) {
            return policy.getMaxUserCount();
        }
        return policy.getMaxTotalUsers() != null ? policy.getMaxTotalUsers() : 0;
    }
}
