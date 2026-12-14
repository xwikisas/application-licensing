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
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.query.QueryException;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.user.UserReference;

import com.xpn.xwiki.XWikiException;
import com.xwiki.licensing.LicenseType;
import com.xwiki.licensing.manager.IssuingException;

import static com.xwiki.licensing.internal.issuing.ImportEntry.Status.FAILED;
import static com.xwiki.licensing.internal.issuing.ImportEntry.Status.IMPORT;
import static com.xwiki.licensing.internal.issuing.ImportEntry.Status.MISMATCH;
import static com.xwiki.licensing.internal.issuing.ImportEntry.Status.SKIP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link InstanceImporter}.
 *
 * @version $Id$
 */
@ComponentTest
class InstanceImporterTest
{
    private static final DocumentReference ACCOUNT = new DocumentReference("xwiki", "XWiki", "partner");

    private static final DocumentReference OTHER_ACCOUNT = new DocumentReference("xwiki", "XWiki", "other");

    private static final String PRODUCT = "bundle";

    private static final String FEATURE = "com.xwiki.pro:xwiki-pro-ui";

    private static final long DAY = 24L * 3600 * 1000;

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    @InjectMockComponents
    private InstanceImporter importer;

    @MockComponent
    private ApiConfiguration configuration;

    @MockComponent
    private LicenseRecordStore licenseRecordStore;

    @MockComponent
    private InstanceRecordStore instanceRecordStore;

    @MockComponent
    private VolumeLimits volumeLimits;

    private Policy policy;

    private final VolumeUsage usage = new VolumeUsage();

    @BeforeEach
    void setUp() throws Exception
    {
        this.policy = Policy.builder(ACCOUNT).products(List.of(PRODUCT)).userCounts(100L, null)
            .volumeLimits(10, null, 1000L).build();
        when(this.configuration.getPolicy(ACCOUNT)).thenReturn(Optional.of(this.policy));
        when(this.configuration.getProduct(PRODUCT))
            .thenReturn(Optional.of(new Product(PRODUCT, List.of(FEATURE), Map.of(), List.of(FEATURE))));
        when(this.configuration.getRecordAuthor()).thenReturn(mock(UserReference.class));
        this.usage.add(id(99), Environment.PROD, 30);
        when(this.volumeLimits.getUsage(eq(this.policy), any(Date.class))).thenReturn(this.usage);
    }

    @Test
    void dryRunChecksEveryLine() throws Exception
    {
        // Imported: an active production instance, and an expired test instance licensed through a dependency.
        licenses(1, license(LicenseType.PAID, FEATURE, true, 50L));
        LicenseRecord dependent = license(LicenseType.TRIAL, "com.xwiki.pro:other", false, null);
        dependent.setDependentFeatureIds(List.of(FEATURE));
        licenses(2, dependent);
        when(this.configuration.getInstance(id(3))).thenReturn(Optional.of(instance(3, ACCOUNT)));
        when(this.configuration.getInstance(id(4))).thenReturn(Optional.of(instance(4, OTHER_ACCOUNT)));
        licenses(6, license(LicenseType.PAID, FEATURE, true, null));
        licenses(7, license(LicenseType.TRIAL, FEATURE, true, null), license(LicenseType.FREE, FEATURE, true, null));
        licenses(8, license(LicenseType.PAID, "com.xwiki.pro:other", true, null));
        when(this.licenseRecordStore.getAllGenerated(id(10))).thenThrow(new QueryException("failed", null, null));

        String csv = String.join("\n", "instanceId,environment,domain", "# exported by hand", "",
            id(1) + ",prod,wiki.example.com", id(2) + ", TEST ", id(1) + ",prod", id(3) + ";prod", id(4) + "\tprod",
            id(5) + ",prod", id(6) + ",test", id(7) + ",prod", id(8) + ",prod", "not-a-uuid,prod", id(9) + ",staging",
            id(9) + ",prod,a,b", id(9) + ",prod," + StringUtils.repeat('a', 256), id(9), id(10) + ",prod");
        ImportResult result = this.importer.importInstances(ACCOUNT, PRODUCT, csv, true);

        assertTrue(result.isDryRun());
        assertEquals(List.of("4 IMPORT null", "5 IMPORT null", "6 MISMATCH duplicate", "7 SKIP alreadyImported",
            "8 MISMATCH instanceIdTaken", "9 MISMATCH noLicense", "10 MISMATCH environmentConflict",
            "11 MISMATCH environmentConflict", "12 MISMATCH productConflict", "13 MISMATCH invalidEntry",
            "14 MISMATCH invalidEntry", "15 MISMATCH invalidEntry", "16 MISMATCH invalidEntry",
            "17 MISMATCH invalidEntry", "18 FAILED internalError"), summarize(result));
        ImportEntry first = result.getEntries().get(0);
        assertEquals(id(1), first.getInstanceId());
        assertEquals("prod", first.getEnvironment());
        assertEquals("wiki.example.com", first.getDomain());
        assertNull(first.getMessage());
        assertEquals("test", result.getEntries().get(1).getEnvironment());
        assertNull(result.getEntries().get(1).getDomain());
        assertEquals("The instance belongs to [xwiki:XWiki.other].", result.getEntries().get(4).getMessage());
        assertEquals(2, result.getCount(IMPORT));
        assertEquals(1, result.getCount(SKIP));
        assertEquals(11, result.getCount(MISMATCH));
        assertEquals(1, result.getCount(FAILED));
        assertEquals("Failed to read the records of the instance [" + id(10) + "].", this.logCapture.getMessage(0));

        // Only the active production instance adds to the usage.
        assertEquals(List.copyOf(List.of(VolumeLimit.values())), result.getVolumeLimits());
        assertEquals(1, result.getUsageBefore(VolumeLimit.ACTIVE_PROD_INSTANCES));
        assertEquals(2, result.getUsageAfter(VolumeLimit.ACTIVE_PROD_INSTANCES));
        assertEquals(0, result.getUsageAfter(VolumeLimit.ACTIVE_TEST_INSTANCES));
        assertEquals(30, result.getUsageBefore(VolumeLimit.TOTAL_USERS));
        assertEquals(80, result.getUsageAfter(VolumeLimit.TOTAL_USERS));
        assertEquals(10L, result.getLimit(VolumeLimit.ACTIVE_PROD_INSTANCES));
        assertNull(result.getLimit(VolumeLimit.ACTIVE_TEST_INSTANCES));

        verify(this.instanceRecordStore, never()).create(any());
        verify(this.configuration, never()).getRecordAuthor();
    }

    @Test
    void instanceIdsAreLowerCased() throws Exception
    {
        // The signed licenses hold the ids in lower case, so the records use it too.
        String upper = "ABCDEF00-0000-4000-8000-000000000001";
        String lower = upper.toLowerCase(Locale.ROOT);
        when(this.licenseRecordStore.getAllGenerated(lower))
            .thenReturn(List.of(license(LicenseType.PAID, FEATURE, true, 50L)));

        ImportResult result = this.importer.importInstances(ACCOUNT, PRODUCT, upper + ",prod\n" + lower + ",prod", true);

        assertEquals(List.of("1 IMPORT null", "2 MISMATCH duplicate"), summarize(result));
        assertEquals(lower, result.getEntries().get(0).getInstanceId());
    }

    @Test
    void importCreatesTheRecords() throws Exception
    {
        licenses(1, license(LicenseType.PAID, FEATURE, true, -1L));
        licenses(2, license(LicenseType.TRIAL, FEATURE, true, null));
        licenses(3, license(LicenseType.PAID, FEATURE, true, 20L));
        doThrow(new XWikiException()).when(this.instanceRecordStore)
            .create(argThat(instance -> id(3).equals(instance.getInstanceId())));

        ImportResult result = this.importer.importInstances(ACCOUNT, PRODUCT,
            id(1) + ",prod,wiki.example.com\r\n" + id(2) + ",test\r" + id(3) + ",prod", false);

        assertFalse(result.isDryRun());
        assertEquals(List.of("1 IMPORT null", "2 IMPORT null", "3 FAILED internalError"), summarize(result));
        ArgumentCaptor<InstanceRecord> captor = ArgumentCaptor.forClass(InstanceRecord.class);
        verify(this.instanceRecordStore, times(3)).create(captor.capture());
        InstanceRecord imported = captor.getAllValues().get(0);
        assertEquals(id(1), imported.getInstanceId());
        assertEquals(ACCOUNT, imported.getAccount());
        assertEquals(Environment.PROD, imported.getEnvironment());
        assertEquals("wiki.example.com", imported.getDomain());
        assertEquals(List.of(PRODUCT), imported.getProducts());
        assertEquals(InstanceRecord.Origin.IMPORT, imported.getOrigin());
        assertEquals(Environment.TEST, captor.getAllValues().get(1).getEnvironment());
        assertEquals("Failed to import the instance [" + id(3) + "].", this.logCapture.getMessage(0));

        // The unlimited instance counts as the policy maximum; the failed one doesn't count.
        assertEquals(2, result.getUsageAfter(VolumeLimit.ACTIVE_PROD_INSTANCES));
        assertEquals(1, result.getUsageAfter(VolumeLimit.ACTIVE_TEST_INSTANCES));
        assertEquals(130, result.getUsageAfter(VolumeLimit.TOTAL_USERS));
    }

    @Test
    void importWithoutAProduct() throws Exception
    {
        String migrator = "com.xwiki:migrator";
        this.policy = Policy.builder(ACCOUNT).products(List.of(PRODUCT, "migrator", "removed")).build();
        when(this.configuration.getPolicy(ACCOUNT)).thenReturn(Optional.of(this.policy));
        when(this.volumeLimits.getUsage(eq(this.policy), any(Date.class))).thenReturn(this.usage);
        when(this.configuration.getProduct("migrator"))
            .thenReturn(Optional.of(new Product("migrator", List.of(migrator), Map.of(), List.of(migrator))));
        when(this.configuration.getProduct("removed")).thenReturn(Optional.empty());
        licenses(1, license(LicenseType.PAID, FEATURE, true, 10L));
        licenses(2, license(LicenseType.PAID, FEATURE, true, 10L), license(LicenseType.PAID, migrator, true, 10L));
        licenses(3, license(LicenseType.PAID, "com.xwiki:other", true, 10L));

        ImportResult result =
            this.importer.importInstances(ACCOUNT, " ", id(1) + ",prod\n" + id(2) + ",prod\n" + id(3) + ",prod", false);

        // Each instance gets the products of the policy that its licenses cover; the products that don't exist are
        // left out.
        assertEquals(List.of("1 IMPORT null", "2 IMPORT null", "3 MISMATCH productConflict"), summarize(result));
        assertEquals(List.of(PRODUCT), result.getEntries().get(0).getProducts());
        assertEquals(List.of(PRODUCT, "migrator"), result.getEntries().get(1).getProducts());
        assertEquals(List.of(), result.getEntries().get(2).getProducts());
        assertEquals("No license of the instance covers a feature of the products [bundle, migrator].",
            result.getEntries().get(2).getMessage());
        ArgumentCaptor<InstanceRecord> captor = ArgumentCaptor.forClass(InstanceRecord.class);
        verify(this.instanceRecordStore, times(2)).create(captor.capture());
        assertEquals(List.of(PRODUCT), captor.getAllValues().get(0).getProducts());
        assertEquals(List.of(PRODUCT, "migrator"), captor.getAllValues().get(1).getProducts());

        // The same without any product parameter.
        assertEquals(List.of(PRODUCT),
            this.importer.importInstances(ACCOUNT, null, id(1) + ",prod", true).getEntries().get(0).getProducts());

        when(this.configuration.getProduct("migrator")).thenThrow(new XWikiException());
        assertError(500, IssuingErrors.INTERNAL_ERROR,
            () -> this.importer.importInstances(ACCOUNT, null, id(1) + ",prod", true));
    }

    @Test
    void importNeedsAPolicyAndAnAllowedProduct() throws Exception
    {
        String csv = id(1) + ",prod";
        assertError(400, IssuingErrors.NO_POLICY,
            () -> this.importer.importInstances(OTHER_ACCOUNT, PRODUCT, csv, true));
        assertError(400, IssuingErrors.PRODUCT_NOT_ALLOWED,
            () -> this.importer.importInstances(ACCOUNT, "other", csv, true));
        when(this.configuration.getProduct(PRODUCT)).thenReturn(Optional.empty());
        assertError(400, IssuingErrors.UNKNOWN_PRODUCT,
            () -> this.importer.importInstances(ACCOUNT, PRODUCT, csv, true));

        when(this.configuration.getProduct(PRODUCT)).thenThrow(new XWikiException());
        assertError(500, IssuingErrors.INTERNAL_ERROR,
            () -> this.importer.importInstances(ACCOUNT, PRODUCT, csv, true));
        when(this.configuration.getPolicy(ACCOUNT)).thenThrow(new XWikiException());
        assertError(500, IssuingErrors.INTERNAL_ERROR,
            () -> this.importer.importInstances(ACCOUNT, PRODUCT, csv, true));
    }

    @Test
    void importNeedsInstances()
    {
        assertError(400, IssuingErrors.INVALID_REQUEST,
            () -> this.importer.importInstances(ACCOUNT, PRODUCT, null, true));
        assertError(400, IssuingErrors.INVALID_REQUEST,
            () -> this.importer.importInstances(ACCOUNT, PRODUCT, "instanceId,environment\n# nothing", true));

        List<String> lines = new ArrayList<>();
        for (int i = 0; i <= InstanceImporter.MAX_ENTRIES; i++) {
            lines.add(id(i) + ",prod");
        }
        IssuingException error = assertError(400, IssuingErrors.INVALID_REQUEST,
            () -> this.importer.importInstances(ACCOUNT, PRODUCT, String.join("\n", lines), true));
        assertEquals("The list has more than 1000 instances.", error.getMessage());
    }

    @Test
    void importNeedsTheRecordAuthor() throws Exception
    {
        String csv = id(1) + ",prod";
        when(this.configuration.getRecordAuthor()).thenReturn(null);
        assertError(500, IssuingErrors.INTERNAL_ERROR,
            () -> this.importer.importInstances(ACCOUNT, PRODUCT, csv, false));
        when(this.configuration.getRecordAuthor()).thenThrow(new XWikiException());
        assertError(500, IssuingErrors.INTERNAL_ERROR,
            () -> this.importer.importInstances(ACCOUNT, PRODUCT, csv, false));
        verify(this.instanceRecordStore, never()).create(any());
    }

    private static IssuingException assertError(int status, String code,
        Executable executable)
    {
        IssuingException error = assertThrows(IssuingException.class, executable);
        assertEquals(status, error.getStatus());
        assertEquals(code, error.getCode());
        return error;
    }

    private static List<String> summarize(ImportResult result)
    {
        return result.getEntries().stream()
            .map(entry -> entry.getLine() + " " + entry.getStatus() + " " + entry.getReason())
            .collect(Collectors.toList());
    }

    private void licenses(int instance, LicenseRecord... licenses) throws Exception
    {
        when(this.licenseRecordStore.getAllGenerated(id(instance))).thenReturn(List.of(licenses));
    }

    private static LicenseRecord license(LicenseType type, String featureId, boolean active, Long maxUserCount)
    {
        LicenseRecord license = new LicenseRecord();
        license.setType(type);
        license.setFeatureId(featureId);
        license.setMaxUserCount(maxUserCount);
        license.setExpirationDate(new Date(System.currentTimeMillis() + (active ? DAY : -DAY)));
        return license;
    }

    private static InstanceRecord instance(int instance, DocumentReference account)
    {
        return new InstanceRecord(id(instance), account, Environment.PROD, null, List.of(PRODUCT),
            InstanceRecord.Origin.API, new Date());
    }

    private static String id(int instance)
    {
        return String.format("00000000-0000-4000-8000-%012d", instance);
    }
}
