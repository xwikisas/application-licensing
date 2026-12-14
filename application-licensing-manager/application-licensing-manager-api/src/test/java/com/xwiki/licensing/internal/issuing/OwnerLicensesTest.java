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

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import javax.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.ArgumentCaptor;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.query.QueryException;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;
import com.xwiki.licensing.manager.IssuingException;
import com.xwiki.licensing.manager.LicenseIssuingService;
import com.xwiki.licensing.manager.rest.model.InstanceLicenses;
import com.xwiki.licensing.manager.rest.model.IssueRequest;
import com.xwiki.licensing.manager.rest.model.IssueResponse;
import com.xwiki.licensing.manager.rest.model.LicenseKey;
import com.xwiki.licensing.manager.rest.model.LicenseList;
import com.xwiki.licensing.manager.rest.model.PolicyView;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link OwnerLicenses}.
 *
 * @version $Id$
 */
@ComponentTest
class OwnerLicensesTest
{
    private static final DocumentReference ACCOUNT = new DocumentReference("xwiki", "XWiki", "partner");

    private static final String INSTANCE_ID = "11111111-0000-4000-8000-000000000001";

    private static final String LICENSE_ID = "a0000000-0000-4000-8000-000000000001";

    @InjectMockComponents
    private OwnerLicenses ownerLicenses;

    @MockComponent
    private Provider<XWikiContext> contextProvider;

    @MockComponent
    private LicenseIssuingService issuingService;

    @MockComponent
    private PolicyValidator validator;

    @MockComponent
    private LicenseViews views;

    @MockComponent
    private LicenseRecordStore licenseRecordStore;

    @MockComponent
    private ApiConfiguration configuration;

    private final InstanceRecord instance =
        new InstanceRecord(INSTANCE_ID, ACCOUNT, Environment.PROD, null, List.of("bundle"), InstanceRecord.Origin.API,
            null);

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    private final XWikiContext xcontext = mock(XWikiContext.class);

    @BeforeEach
    void setUp()
    {
        when(this.contextProvider.get()).thenReturn(this.xcontext);
        when(this.xcontext.getUserReference()).thenReturn(ACCOUNT);
    }

    @Test
    void guestIsRefused() throws Exception
    {
        when(this.xcontext.getUserReference()).thenReturn(null);

        IssuingException error = assertThrows(IssuingException.class, () -> this.ownerLicenses.getPolicy());

        assertEquals(401, error.getStatus());
        assertEquals("unauthenticated", error.getCode());
        verify(this.issuingService, never()).getPolicy(any());
    }

    @Test
    void getPolicy() throws Exception
    {
        PolicyView policy = new PolicyView();
        when(this.issuingService.getPolicy(ACCOUNT)).thenReturn(policy);

        assertSame(policy, this.ownerLicenses.getPolicy());
    }

    @Test
    void getInstance() throws Exception
    {
        InstanceLicenses instance = new InstanceLicenses();
        when(this.issuingService.list(ACCOUNT, INSTANCE_ID, null, null, false, 0, 1)).thenReturn(response(instance));

        assertSame(instance, this.ownerLicenses.getInstance(INSTANCE_ID));
    }

    @Test
    void getInstanceNotFound() throws Exception
    {
        when(this.issuingService.list(ACCOUNT, INSTANCE_ID, null, null, false, 0, 1)).thenReturn(response());

        assertEquals(404, assertThrows(IssuingException.class,
            () -> this.ownerLicenses.getInstance(INSTANCE_ID)).getStatus());
        assertEquals(404, assertThrows(IssuingException.class,
            () -> this.ownerLicenses.getInstance("../other")).getStatus());
        assertEquals(404, assertThrows(IssuingException.class,
            () -> this.ownerLicenses.getInstance(null)).getStatus());

        when(this.issuingService.list(ACCOUNT, INSTANCE_ID, null, null, false, 0, 1)).thenReturn(new LicenseList());
        IssuingException error =
            assertThrows(IssuingException.class, () -> this.ownerLicenses.getInstance(INSTANCE_ID));
        assertEquals("No instance [11111111-0000-4000-8000-000000000001] among the instances of the account.",
            error.getMessage());
    }

    @Test
    void getInstanceInAnyCase() throws Exception
    {
        InstanceLicenses instanceLicenses = new InstanceLicenses();
        when(this.issuingService.list(ACCOUNT, INSTANCE_ID, null, null, false, 0, 1))
            .thenReturn(response(instanceLicenses));

        assertSame(instanceLicenses, this.ownerLicenses.getInstance(INSTANCE_ID.toUpperCase(Locale.ROOT)));
    }

    @Test
    void getRenewalDefaults() throws Exception
    {
        when(this.issuingService.list(ACCOUNT, INSTANCE_ID, null, null, false, 0, 1))
            .thenReturn(response(new InstanceLicenses()));
        when(this.configuration.getInstance(INSTANCE_ID)).thenReturn(Optional.of(this.instance));
        when(this.validator.getPolicy(ACCOUNT)).thenReturn(Policy.builder(ACCOUNT).userCounts(100L, 20L).build());
        LicenseRecord latest = new LicenseRecord();
        latest.setMaxUserCount(15L);
        LicenseRecord older = new LicenseRecord();
        older.setMaxUserCount(10L);
        when(this.licenseRecordStore.getGenerated(this.instance)).thenReturn(List.of(latest, older));

        assertEquals(15L, this.ownerLicenses.getRenewalDefaults(INSTANCE_ID).getMaxUserCount());

        // Without licenses, the defaults of the policy.
        when(this.licenseRecordStore.getGenerated(this.instance)).thenReturn(List.of());
        assertEquals(20L, this.ownerLicenses.getRenewalDefaults(INSTANCE_ID).getMaxUserCount());

        // The instance record was deleted since the ownership check.
        when(this.configuration.getInstance(INSTANCE_ID)).thenReturn(Optional.empty());
        assertEquals(20L, this.ownerLicenses.getRenewalDefaults(INSTANCE_ID).getMaxUserCount());
    }

    @Test
    void getRenewalDefaultsOfAnotherInstance() throws Exception
    {
        when(this.issuingService.list(ACCOUNT, INSTANCE_ID, null, null, false, 0, 1)).thenReturn(response());

        assertEquals(404, assertThrows(IssuingException.class,
            () -> this.ownerLicenses.getRenewalDefaults(INSTANCE_ID)).getStatus());
        verify(this.licenseRecordStore, never()).getGenerated(any(InstanceRecord.class));
    }

    @Test
    void getRenewalDefaultsFailure() throws Exception
    {
        when(this.issuingService.list(ACCOUNT, INSTANCE_ID, null, null, false, 0, 1))
            .thenReturn(response(new InstanceLicenses()));
        when(this.validator.getPolicy(ACCOUNT)).thenReturn(Policy.builder(ACCOUNT).build());
        when(this.configuration.getInstance(INSTANCE_ID)).thenReturn(Optional.of(this.instance));
        when(this.licenseRecordStore.getGenerated(this.instance)).thenThrow(new QueryException("broken", null, null));

        IssuingException error =
            assertThrows(IssuingException.class, () -> this.ownerLicenses.getRenewalDefaults(INSTANCE_ID));

        assertEquals(500, error.getStatus());
        assertEquals("License Issuing API call of [xwiki:XWiki.partner] failed: Failed to read the licenses of the"
            + " instance [11111111-0000-4000-8000-000000000001].", this.logCapture.getMessage(0));
    }

    @Test
    void getLicenseFile() throws Exception
    {
        byte[] content = "signed license".getBytes(StandardCharsets.UTF_8);
        LicenseKey license = new LicenseKey();
        license.setKey(Base64.getEncoder().encodeToString(content));
        when(this.issuingService.get(ACCOUNT, LICENSE_ID)).thenReturn(license);

        assertArrayEquals(content, this.ownerLicenses.getLicenseFile(LICENSE_ID));
    }

    @Test
    void getLicenseFileMissing() throws Exception
    {
        when(this.issuingService.get(ACCOUNT, LICENSE_ID)).thenReturn(new LicenseKey());

        IssuingException error =
            assertThrows(IssuingException.class, () -> this.ownerLicenses.getLicenseFile(LICENSE_ID));

        assertEquals(404, error.getStatus());
        assertEquals("The file of the license [a0000000-0000-4000-8000-000000000001] is missing.",
            error.getMessage());
    }

    @Test
    void issue() throws Exception
    {
        IssueResponse response = new IssueResponse();
        ArgumentCaptor<IssueRequest> request = ArgumentCaptor.forClass(IssueRequest.class);
        when(this.issuingService.issue(eq(ACCOUNT), request.capture())).thenReturn(response);
        Map<String, Object> fields = new HashMap<>();
        fields.put("product", " bundle ");
        fields.put("environment", "prod");
        fields.put("count", "2");
        fields.put("maxUserCount", "100");
        fields.put("instanceId", "");
        fields.put("domain", null);
        fields.put("licenseeMode", "customer");
        fields.put("licensee", Map.of("firstName", "Ada", "lastName", " ", "email", "ada@example.com"));

        assertSame(response, this.ownerLicenses.issue(fields));

        IssueRequest issued = request.getValue();
        assertEquals("bundle", issued.getProduct());
        assertEquals("prod", issued.getEnvironment());
        assertEquals(2, issued.getCount());
        assertEquals(100L, issued.getMaxUserCount());
        assertNull(issued.getInstanceId());
        assertNull(issued.getDomain());
        assertEquals("Ada", issued.getLicensee().getFirstName());
        assertNull(issued.getLicensee().getLastName());
        assertEquals("ada@example.com", issued.getLicensee().getEmail());
    }

    @Test
    void issueWithoutFields() throws Exception
    {
        ArgumentCaptor<IssueRequest> request = ArgumentCaptor.forClass(IssueRequest.class);
        when(this.issuingService.issue(eq(ACCOUNT), request.capture())).thenReturn(new LicenseList());

        this.ownerLicenses.issue(null);
        assertNull(request.getValue().getProduct());

        // A licensee with blank fields only is left out.
        this.ownerLicenses.issue(Map.of("licensee", Map.of("email", "")));
        assertNull(request.getValue().getLicensee());
    }

    @Test
    void issueWithUnknownField() throws Exception
    {
        IssuingException error =
            assertThrows(IssuingException.class, () -> this.ownerLicenses.issue(Map.of("users", "5")));

        assertEquals(400, error.getStatus());
        assertEquals("invalidRequest", error.getCode());
        assertTrue(error.getMessage().startsWith("Invalid request: Unrecognized field \"users\""));
        verify(this.issuingService, never()).issue(any(), any());
    }

    @Test
    void issueErrorWithCauseIsLogged() throws Exception
    {
        IssuingException error = IssuingErrors.internal("Failed to sign.", new RuntimeException("keystore"));
        when(this.issuingService.issue(eq(ACCOUNT), any())).thenThrow(error);

        assertSame(error, assertThrows(IssuingException.class, () -> this.ownerLicenses.issue(Map.of())));

        assertEquals("License Issuing API call of [xwiki:XWiki.partner] failed: Failed to sign.",
            this.logCapture.getMessage(0));
    }

    @Test
    void listWithoutKeys() throws Exception
    {
        List<InstanceLicenses> instances = List.of(new InstanceLicenses());
        when(this.views.list(ACCOUNT, null, null, null, false, false)).thenReturn(instances);

        assertSame(instances, this.ownerLicenses.listWithoutKeys());
        verify(this.validator).getPolicy(ACCOUNT);
    }

    @Test
    void listWithoutKeysNeedsAnEnabledPolicy() throws Exception
    {
        IssuingException error = new IssuingException(403, "policyDisabled", "Disabled");
        when(this.validator.getPolicy(ACCOUNT)).thenThrow(error);

        assertSame(error, assertThrows(IssuingException.class, () -> this.ownerLicenses.listWithoutKeys()));
        verify(this.views, never()).list(any(), any(), any(), any(), anyBoolean(), anyBoolean());
    }

    private static LicenseList response(InstanceLicenses... instances)
    {
        LicenseList response = new LicenseList();
        response.setInstances(List.of(instances));
        return response;
    }
}
