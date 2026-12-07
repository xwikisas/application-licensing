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
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.query.Query;
import org.xwiki.query.QueryException;
import org.xwiki.query.QueryManager;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xwiki.licensing.LicenseType;
import com.xwiki.licensing.internal.issuing.LicenseRecordStore.OwnRecordFilter;
import com.xwiki.licensing.manager.IssuingException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.AdditionalMatchers.and;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link VolumeLimits}.
 *
 * @version $Id$
 */
@ComponentTest
class VolumeLimitsTest
{
    private static final DocumentReference ACCOUNT = new DocumentReference("xwiki", "XWiki", "partner");

    private static final Date NOW = new Date(1_800_000_000_000L);

    private static final List<String> ACCOUNT_VALUES = List.of("XWiki.partner", "xwiki:XWiki.partner");

    private static final String PROD = "prod";

    @InjectMockComponents
    private VolumeLimits volumeLimits;

    @MockComponent
    private QueryManager queryManager;

    @MockComponent
    private InstanceRecordStore instanceRecordStore;

    @MockComponent
    private ApiConfiguration configuration;

    private final Query instancesQuery = mock(Query.class, "instances");

    private final Query userCountsQuery = mock(Query.class, "userCounts");

    private final List<Object[]> instances = new ArrayList<>();

    private final List<Object[]> userCounts = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception
    {
        when(this.configuration.getMainWiki()).thenReturn(new WikiReference("xwiki"));
        when(this.instanceRecordStore.getAccountValues(ACCOUNT)).thenReturn(ACCOUNT_VALUES);
        mockQuery("select distinct instance.instanceId, instance.environment", this.instancesQuery, this.instances);
        mockQuery("select instance.instanceId, license.maxUserCount", this.userCountsQuery, this.userCounts);
    }

    @Test
    void getUsage() throws Exception
    {
        // Several licenses of one instance: the largest user limit counts.
        addProd("p1", 100L);
        addUserCount("p1", 200L);
        // Unlimited, and unspecified (licenses issued by Sales).
        addProd("p2", -1L);
        addProd("p3", Long.MAX_VALUE);
        // No user limit in any license.
        this.instances.add(new Object[] { "p4", PROD });
        this.instances.add(new Object[] { "t1", "test" });
        this.instances.add(new Object[] { "x1", "unknown" });

        VolumeUsage usage = this.volumeLimits.getUsage(policy().userCounts(500L, null).build(), NOW);

        assertEquals(4, usage.get(VolumeLimit.ACTIVE_PROD_INSTANCES));
        assertEquals(1, usage.get(VolumeLimit.ACTIVE_TEST_INSTANCES));
        assertEquals(200 + 3 * 500, usage.get(VolumeLimit.TOTAL_USERS));
        // Only the unexpired generated licenses of the account's instances count.
        // Each query runs once per kind of the instances' own licenses (a row counted twice wouldn't matter).
        verify(this.instancesQuery, times(2)).bindValue("accounts", ACCOUNT_VALUES);
        verify(this.instancesQuery, times(2)).bindValue("now", NOW);
        verify(this.queryManager, times(4)).createQuery(
            contains("license.hasLicense = 1 and license.expirationDate > :now"), eq(Query.XWQL));
        // The trials left on a promoted instance don't count in its users.
        verify(this.queryManager, times(2)).createQuery(
            contains("and instance.environment = 'prod' and license.type <> 'trial'"), eq(Query.XWQL));
        // Not the trials that the store issued to whoever knows the instance id.
        for (OwnRecordFilter own : LicenseRecordStore.getOwnRecordFilters("instance.createdDate")) {
            verify(this.queryManager, times(2)).createQuery(
                and(contains("license" + own.getJoin() + ", Document instanceDoc"),
                    endsWith(" and " + own.getCondition())),
                eq(Query.XWQL));
        }
    }

    @Test
    void unlimitedWeight()
    {
        assertEquals(500, VolumeLimits.getUnlimitedWeight(policy().userCounts(500L, null).build()));
        // An unlimited instance alone fills the total.
        assertEquals(5000,
            VolumeLimits.getUnlimitedWeight(policy().userCounts(-1L, null).volumeLimits(null, null, 5000L).build()));
        assertEquals(0, VolumeLimits.getUnlimitedWeight(policy().build()));
    }

    @Test
    void checkWithoutLimits() throws Exception
    {
        assertEquals(List.of(), this.volumeLimits.check(newInstances(policy().build(), 3), NOW));

        verify(this.queryManager, never()).createQuery(anyString(), anyString());
    }

    @Test
    void checkCrossesEightyPercent() throws Exception
    {
        addProdInstances(3);

        List<VolumeAlert> alerts =
            this.volumeLimits.check(newInstances(policy().volumeLimits(5, null, null).build(), 1), NOW);

        assertEquals(1, alerts.size());
        assertEquals(VolumeLimit.ACTIVE_PROD_INSTANCES, alerts.get(0).getLimit());
        assertEquals(80, alerts.get(0).getThreshold());
        assertEquals(4, alerts.get(0).getValue());
        assertEquals(5, alerts.get(0).getMax());
    }

    @Test
    void checkReportsOnlyTheLargestThreshold() throws Exception
    {
        addProdInstances(3);

        List<VolumeAlert> alerts =
            this.volumeLimits.check(newInstances(policy().volumeLimits(5, null, null).build(), 2), NOW);

        assertEquals(1, alerts.size());
        assertEquals(100, alerts.get(0).getThreshold());
    }

    @Test
    void checkUnderTheThresholds() throws Exception
    {
        assertEquals(List.of(),
            this.volumeLimits.check(newInstances(policy().volumeLimits(10, null, null).build(), 2), NOW));
    }

    @Test
    void checkAlreadyOverAThreshold() throws Exception
    {
        addProdInstances(4);

        // Alert mode: the request goes through, and the 100% alert was already sent.
        assertEquals(List.of(),
            this.volumeLimits.check(newInstances(policy().volumeLimits(3, null, null).build(), 1), NOW));
    }

    @Test
    void checkTestInstancesAndUsers() throws Exception
    {
        this.instances.add(new Object[] { "t1", "test" });
        IssuingPlan plan = newInstances(policy().volumeLimits(null, 2, 1000L).build(), 1);
        plan.setEnvironment(Environment.TEST);

        List<VolumeAlert> alerts = this.volumeLimits.check(plan, NOW);

        // Test instances don't count in the users.
        assertEquals(1, alerts.size());
        assertEquals(VolumeLimit.ACTIVE_TEST_INSTANCES, alerts.get(0).getLimit());
        assertEquals(100, alerts.get(0).getThreshold());
    }

    @Test
    void quotaExceeded() throws Exception
    {
        addProdInstances(4);
        Policy policy = policy().volumeLimits(5, null, null).quota(Policy.QuotaMode.REJECT, null, null).build();

        // Reaching the limit is allowed.
        assertEquals(100, this.volumeLimits.check(newInstances(policy, 1), NOW).get(0).getThreshold());

        IssuingException exception =
            assertThrows(IssuingException.class, () -> this.volumeLimits.check(newInstances(policy, 2), NOW));
        assertEquals(403, exception.getStatus());
        assertEquals("quotaExceeded", exception.getCode());
        assertEquals("The request would take the account to 6 active production instances, over the limit of 5.",
            exception.getMessage());
    }

    @Test
    void renewingAnActiveInstanceDoesNotCount() throws Exception
    {
        addProdInstances(6);
        Policy policy = policy().volumeLimits(5, null, 1000L).quota(Policy.QuotaMode.REJECT, null, null).build();

        // Already over the limit (imported instances), but the renewal adds nothing.
        assertEquals(List.of(), this.volumeLimits.check(renewal(policy, "p0", 100), NOW));
    }

    @Test
    void renewalRaisingTheUserCount() throws Exception
    {
        addProdInstances(2);
        Policy policy = policy().volumeLimits(null, null, 500L).quota(Policy.QuotaMode.REJECT, null, null).build();

        // 100 + 100 users, then 100 + 300.
        List<VolumeAlert> alerts = this.volumeLimits.check(renewal(policy, "p0", 300), NOW);

        assertEquals(VolumeLimit.TOTAL_USERS, alerts.get(0).getLimit());
        assertEquals(80, alerts.get(0).getThreshold());
        assertEquals(400, alerts.get(0).getValue());
        assertEquals("quotaExceeded",
            assertThrows(IssuingException.class, () -> this.volumeLimits.check(renewal(policy, "p0", 500), NOW))
                .getCode());
    }

    @Test
    void renewingAnExpiredInstanceCountsAgain() throws Exception
    {
        addProdInstances(4);

        List<VolumeAlert> alerts =
            this.volumeLimits.check(renewal(policy().volumeLimits(5, null, null).build(), "expired", 100), NOW);

        assertEquals(VolumeLimit.ACTIVE_PROD_INSTANCES, alerts.get(0).getLimit());
        assertEquals(5, alerts.get(0).getValue());
    }

    @Test
    void promotingAnInstanceCountsItInProduction() throws Exception
    {
        addProdInstances(4);
        this.instances.add(new Object[] { "t1", "test" });
        Policy policy = policy().volumeLimits(5, 1, null).build();
        IssuingPlan plan = newInstances(policy, 1);
        plan.setExistingInstance(new InstanceRecord("t1", ACCOUNT, Environment.TEST, null, List.of("bundle"),
            InstanceRecord.Origin.API, new Date(0)));

        List<VolumeAlert> alerts = this.volumeLimits.check(plan, NOW);

        // It moves from the test instances to the production ones.
        assertEquals(1, alerts.size());
        assertEquals(VolumeLimit.ACTIVE_PROD_INSTANCES, alerts.get(0).getLimit());
        assertEquals(5, alerts.get(0).getValue());
    }

    @Test
    void userCountLeavesOutTheTrials()
    {
        LicenseRecord paid = license(LicenseType.PAID, 50L);
        LicenseRecord trial = license(LicenseType.TRIAL, 500L);

        assertEquals(50, VolumeLimits.getUserCount(List.of(paid, trial), NOW, 1000));
        // Only trials: no user limit is known, so the instance counts as unlimited.
        assertEquals(1000, VolumeLimits.getUserCount(List.of(trial), NOW, 1000));
    }

    @Test
    void queryFailure() throws Exception
    {
        when(this.userCountsQuery.execute()).thenThrow(new QueryException("failed", null, null));

        IssuingException exception =
            assertThrows(IssuingException.class, () -> this.volumeLimits.getUsage(policy().build(), NOW));

        assertEquals(500, exception.getStatus());
    }

    private void mockQuery(String select, Query query, List<Object[]> rows) throws Exception
    {
        when(this.queryManager.createQuery(contains(select), eq(Query.XWQL))).thenReturn(query);
        when(query.setWiki("xwiki")).thenReturn(query);
        when(query.bindValue(anyString(), any())).thenReturn(query);
        when(query.execute()).thenAnswer(invocation -> rows);
    }

    private void addProd(String instanceId, Long userCount)
    {
        this.instances.add(new Object[] { instanceId, PROD });
        addUserCount(instanceId, userCount);
    }

    private void addUserCount(String instanceId, Long userCount)
    {
        this.userCounts.add(new Object[] { instanceId, userCount });
    }

    private void addProdInstances(int count)
    {
        for (int i = 0; i < count; i++) {
            addProd("p" + i, 100L);
        }
    }

    private static LicenseRecord license(LicenseType type, long maxUserCount)
    {
        LicenseRecord license = new LicenseRecord();
        license.setType(type);
        license.setMaxUserCount(maxUserCount);
        license.setExpirationDate(new Date(NOW.getTime() + 1000));
        return license;
    }

    private static Policy.Builder policy()
    {
        return Policy.builder(ACCOUNT);
    }

    private static IssuingPlan newInstances(Policy policy, int count)
    {
        IssuingPlan plan = new IssuingPlan();
        plan.setPolicy(policy);
        plan.setEnvironment(Environment.PROD);
        plan.setCount(count);
        plan.setMaxUserCount(100);
        return plan;
    }

    private static IssuingPlan renewal(Policy policy, String instanceId, long userCount)
    {
        IssuingPlan plan = newInstances(policy, 1);
        plan.setMaxUserCount(userCount);
        plan.setExistingInstance(new InstanceRecord(instanceId, ACCOUNT, Environment.PROD, null, List.of("bundle"),
            InstanceRecord.Origin.API, new Date(0)));
        return plan;
    }
}
