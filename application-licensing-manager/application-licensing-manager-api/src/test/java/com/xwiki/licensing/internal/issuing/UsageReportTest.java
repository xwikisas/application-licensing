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
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import javax.inject.Named;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.DocumentReferenceResolver;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.query.Query;
import org.xwiki.query.QueryException;
import org.xwiki.query.QueryManager;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xwiki.licensing.LicenseType;
import com.xwiki.licensing.manager.IssuingException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link UsageReport}.
 *
 * @version $Id$
 */
@ComponentTest
class UsageReportTest
{
    private static final WikiReference MAIN_WIKI = new WikiReference("xwiki");

    private static final DocumentReference PARTNER = new DocumentReference("xwiki", "XWiki", "partner");

    private static final DocumentReference OTHER = new DocumentReference("xwiki", "XWiki", "other");

    private static final DocumentReference GHOST = new DocumentReference("xwiki", "XWiki", "ghost");

    private static final long DAY = 24L * 3600 * 1000;

    private static final Date NOW = new Date(1_800_000_000_000L);

    private static final Date FROM = new Date(NOW.getTime() - 30 * DAY);

    private static final Date TO = new Date(NOW.getTime() - DAY);

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    @InjectMockComponents
    private UsageReport usageReport;

    @MockComponent
    private ApiConfiguration configuration;

    @MockComponent
    private InstanceRecordStore instanceRecordStore;

    @MockComponent
    private LicenseRecordStore licenseRecordStore;

    @MockComponent
    private QueryManager queryManager;

    @MockComponent
    private DocumentReferenceResolver<String> documentReferenceResolver;

    @MockComponent
    @Named("compactwiki")
    private EntityReferenceSerializer<String> compactSerializer;

    private final Query policiesQuery = mock(Query.class);

    @BeforeEach
    void setUp() throws Exception
    {
        when(this.configuration.getMainWiki()).thenReturn(MAIN_WIKI);
        when(this.queryManager.createQuery("select distinct policy.account from Document doc, "
            + "doc.object(License.Code.API.PolicyClass) policy", Query.XWQL)).thenReturn(this.policiesQuery);
        when(this.policiesQuery.setWiki("xwiki")).thenReturn(this.policiesQuery);
        when(this.policiesQuery.execute()).thenReturn(Arrays.asList("XWiki.partner", "", null, "XWiki.ghost"));
        when(this.documentReferenceResolver.resolve("XWiki.partner", MAIN_WIKI)).thenReturn(PARTNER);
        when(this.documentReferenceResolver.resolve("XWiki.ghost", MAIN_WIKI)).thenReturn(GHOST);
        when(this.compactSerializer.serialize(PARTNER, MAIN_WIKI)).thenReturn("XWiki.partner");
        when(this.compactSerializer.serialize(OTHER, MAIN_WIKI)).thenReturn("XWiki.other");
        Policy policy = Policy.builder(PARTNER).products(List.of("bundle")).userCounts(100L, null)
            .volumeLimits(10, 5, null).build();
        when(this.configuration.getPolicy(PARTNER)).thenReturn(Optional.of(policy));
    }

    @Test
    void getReport() throws Exception
    {
        // Two licenses: one issued in the period (included at its start), one before it.
        LicenseRecord renewed = license("p1-new", FROM, NOW.getTime() + 300 * DAY, 20L);
        LicenseRecord original = license("p1-old", new Date(FROM.getTime() - 1), NOW.getTime() + 10 * DAY, 10L);
        List<InstanceRecord> instances = new ArrayList<>();
        instances.add(instance("p1", PARTNER, Environment.PROD, renewed, original));
        // Unlimited users, issued at the end of the period (excluded).
        instances.add(instance("p2", PARTNER, Environment.PROD, license("p2", TO, NOW.getTime() + DAY, -1L)));
        instances.add(instance("t1", PARTNER, Environment.TEST,
            license("t1", new Date(TO.getTime() - 1), NOW.getTime() + DAY, 5L)));
        instances.add(instance("e1", PARTNER, Environment.PROD, license("e1", null, NOW.getTime() - DAY, 10L)));
        instances.add(instance("x1", PARTNER, null, license("x1", null, NOW.getTime() + DAY, null)));
        instances.add(instance("o1", OTHER, Environment.PROD, license("o1", null, NOW.getTime() + DAY, null)));
        instances.add(instance("o2", OTHER, Environment.TEST));
        instances.add(new InstanceRecord("n1", null, Environment.PROD, null, List.of("bundle"), InstanceRecord.Origin.API,
            NOW));
        when(this.instanceRecordStore.getAllInstances()).thenReturn(instances);

        List<AccountUsage> report = this.usageReport.getReport(FROM, TO, NOW);

        // The ghost account's policy page names another account, and it has no instances.
        assertEquals(List.of(OTHER, PARTNER),
            report.stream().map(AccountUsage::getAccount).collect(Collectors.toList()));
        assertEquals("The instance record [n1] has no account.", this.logCapture.getMessage(0));

        AccountUsage other = report.get(0);
        assertEquals("XWiki.other", other.getAccountName());
        assertNull(other.getPolicy());
        assertNull(other.getLimit(VolumeLimit.ACTIVE_PROD_INSTANCES));
        // Without a policy, an unlimited instance counts for no users.
        assertEquals(1, other.getUsage(VolumeLimit.ACTIVE_PROD_INSTANCES));
        assertEquals(0, other.getUsage(VolumeLimit.TOTAL_USERS));
        InstanceUsage o2 = other.getInstances().get(1);
        assertFalse(o2.isActive());
        assertNull(o2.getActiveUntil());

        AccountUsage partner = report.get(1);
        assertEquals("XWiki.partner", partner.getAccountName());
        assertEquals(List.of("p1", "p2"), ids(partner.getActiveProdInstances()));
        assertEquals(List.of("t1"), ids(partner.getActiveTestInstances()));
        assertEquals(5, partner.getInstances().size());
        assertEquals(2, partner.getUsage(VolumeLimit.ACTIVE_PROD_INSTANCES));
        assertEquals(1, partner.getUsage(VolumeLimit.ACTIVE_TEST_INSTANCES));
        assertEquals(120, partner.getUsage(VolumeLimit.TOTAL_USERS));
        assertEquals(10L, partner.getLimit(VolumeLimit.ACTIVE_PROD_INSTANCES));
        assertNull(partner.getLimit(VolumeLimit.TOTAL_USERS));
        assertEquals(List.of(VolumeLimit.values()), partner.getVolumeLimits());
        assertEquals(List.of("t1", "p1-new"),
            partner.getIssuedLicenses().stream().map(LicenseRecord::getLicenseId).collect(Collectors.toList()));

        InstanceUsage p1 = partner.getInstances().get(0);
        assertEquals(renewed.getExpirationDate(), p1.getActiveUntil());
        assertEquals(20, p1.getUsers());
        assertEquals(List.of(renewed), p1.getIssuedLicenses());
        // A test instance and an expired one count for no users.
        assertEquals(0, partner.getInstances().get(2).getUsers());
        InstanceUsage e1 = partner.getInstances().get(3);
        assertFalse(e1.isActive());
        assertEquals(0, e1.getUsers());
        // An instance without environment is active but not counted.
        assertTrue(partner.getInstances().get(4).isActive());
    }

    @Test
    void getReportFails() throws Exception
    {
        when(this.instanceRecordStore.getAllInstances()).thenThrow(new QueryException("failed", null, null));

        IssuingException error = assertThrows(IssuingException.class,
            () -> this.usageReport.getReport(FROM, TO, NOW));

        assertEquals(500, error.getStatus());
        assertEquals("Failed to build the usage report.", error.getMessage());
    }

    @Test
    void toCsv() throws Exception
    {
        Date expiration = new Date(1_800_000_000_000L);
        InstanceRecord p1 = new InstanceRecord("p1", PARTNER, Environment.PROD, "=1+1,\"wiki\"", List.of("bundle"),
            InstanceRecord.Origin.IMPORT, NOW);
        InstanceRecord x1 = new InstanceRecord("x1", PARTNER, null, null, List.of("bundle"), null, NOW);
        LicenseRecord license = license("l1", FROM, expiration.getTime(), 20L);
        Policy disabled = Policy.builder(PARTNER).enabled(false).build();
        AccountUsage partner = new AccountUsage(PARTNER, "XWiki.partner", disabled,
            List.of(new InstanceUsage(p1, List.of(license), FROM, TO, FROM, 0),
                new InstanceUsage(x1, List.of(), FROM, TO, FROM, 0)), new VolumeUsage());
        InstanceRecord o1 = new InstanceRecord("o1", OTHER, Environment.TEST, null, List.of("bundle"),
            InstanceRecord.Origin.API, NOW);
        AccountUsage other = new AccountUsage(OTHER, "XWiki.other", null,
            List.of(new InstanceUsage(o1, List.of(), FROM, TO, FROM, 0)), new VolumeUsage());

        assertEquals("account,policyEnabled,instanceId,environment,domain,products,origin,active,activeUntil,users,"
            + "licensesIssued\n"
            + "XWiki.partner,false,p1,prod,\"'=1+1,\"\"wiki\"\"\",bundle,import,true,2027-01-15T08:00:00Z,20,1\n"
            + "XWiki.partner,false,x1,,,bundle,,false,,0,0\n"
            + "XWiki.other,,o1,test,,bundle,api,false,,0,0\n", this.usageReport.toCsv(List.of(partner, other)));
    }

    @Test
    void escape()
    {
        assertEquals("", UsageReport.escape(null));
        assertEquals("wiki.example.com", UsageReport.escape("wiki.example.com"));
        assertEquals("'+1", UsageReport.escape("+1"));
        assertEquals("'-1", UsageReport.escape("-1"));
        assertEquals("'@sum", UsageReport.escape("@sum"));
        assertEquals("\"'\ta\"", UsageReport.escape("\ta"));
        assertEquals("\"a\nb\"", UsageReport.escape("a\nb"));
        assertEquals("\"'\rb\"", UsageReport.escape("\rb"));
        // A spreadsheet using the semicolon (or the tab) as separator would start a cell with the formula.
        assertEquals("\"a;=1+1\"", UsageReport.escape("a;=1+1"));
        assertEquals("\"a\t=1+1\"", UsageReport.escape("a\t=1+1"));
    }

    private InstanceRecord instance(String instanceId, DocumentReference account, Environment environment,
        LicenseRecord... licenses) throws Exception
    {
        InstanceRecord instance =
            new InstanceRecord(instanceId, account, environment, null, List.of("bundle"), InstanceRecord.Origin.API, NOW);
        when(this.licenseRecordStore.getGenerated(instance)).thenReturn(List.of(licenses));
        return instance;
    }

    private static List<String> ids(List<InstanceUsage> instances)
    {
        return instances.stream().map(usage -> usage.getInstance().getInstanceId()).collect(Collectors.toList());
    }

    private static LicenseRecord license(String licenseId, Date issueDate, long expiration, Long maxUserCount)
    {
        LicenseRecord license = new LicenseRecord();
        license.setLicenseId(licenseId);
        license.setType(LicenseType.PAID);
        license.setIssueDate(issueDate);
        license.setExpirationDate(new Date(expiration));
        license.setMaxUserCount(maxUserCount);
        return license;
    }
}
