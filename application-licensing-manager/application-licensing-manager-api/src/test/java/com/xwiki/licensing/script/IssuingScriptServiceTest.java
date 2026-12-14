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
package com.xwiki.licensing.script;

import java.util.Date;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.context.Execution;
import org.xwiki.context.ExecutionContext;
import org.xwiki.csrf.CSRFToken;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.DocumentReferenceResolver;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xwiki.licensing.internal.issuing.AccountUsage;
import com.xwiki.licensing.internal.issuing.ApiConfiguration;
import com.xwiki.licensing.internal.issuing.ImportResult;
import com.xwiki.licensing.internal.issuing.InstanceImporter;
import com.xwiki.licensing.internal.issuing.OwnerLicenses;
import com.xwiki.licensing.internal.issuing.Policy;
import com.xwiki.licensing.internal.issuing.RenewalDefaults;
import com.xwiki.licensing.internal.issuing.UsageReport;
import com.xwiki.licensing.manager.IssuingException;
import com.xwiki.licensing.manager.rest.model.InstanceLicenses;
import com.xwiki.licensing.manager.rest.model.IssueResponse;
import com.xwiki.licensing.manager.rest.model.PolicyView;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link IssuingScriptService}.
 *
 * @version $Id$
 */
@ComponentTest
class IssuingScriptServiceTest
{
    private static final WikiReference MAIN_WIKI = new WikiReference("xwiki");

    private static final SpaceReference API_SPACE =
        new SpaceReference("API", new SpaceReference("License", MAIN_WIKI));

    private static final DocumentReference ACCOUNT = new DocumentReference("xwiki", "XWiki", "partner");

    private static final String CSV = "00000000-0000-4000-8000-000000000001,prod";

    private static final Date FROM = new Date(1_700_000_000_000L);

    private static final Date TO = new Date(1_800_000_000_000L);

    @InjectMockComponents
    private IssuingScriptService scriptService;

    @MockComponent
    private Execution execution;

    @MockComponent
    private ContextualAuthorizationManager authorization;

    @MockComponent
    private CSRFToken csrfToken;

    @MockComponent
    private DocumentReferenceResolver<String> documentReferenceResolver;

    @MockComponent
    private ApiConfiguration configuration;

    @MockComponent
    private InstanceImporter importer;

    @MockComponent
    private UsageReport usageReport;

    @MockComponent
    private OwnerLicenses ownerLicenses;

    private final ImportResult result = mock(ImportResult.class);

    @BeforeEach
    void setUp()
    {
        when(this.execution.getContext()).thenReturn(new ExecutionContext());
        when(this.configuration.getMainWiki()).thenReturn(MAIN_WIKI);
        when(this.authorization.hasAccess(Right.EDIT, API_SPACE)).thenReturn(true);
        when(this.authorization.hasAccess(Right.PROGRAM)).thenReturn(true);
        when(this.documentReferenceResolver.resolve("XWiki.partner", MAIN_WIKI)).thenReturn(ACCOUNT);
        when(this.csrfToken.isTokenValid("token")).thenReturn(true);
    }

    @Test
    void checkImport() throws Exception
    {
        when(this.importer.importInstances(ACCOUNT, "bundle", CSV, true)).thenReturn(this.result);

        assertSame(this.result, this.scriptService.checkImport("XWiki.partner", "bundle", CSV));
        assertNull(this.scriptService.getLastError());
    }

    @Test
    void importInstances() throws Exception
    {
        when(this.importer.importInstances(ACCOUNT, "bundle", CSV, false)).thenReturn(this.result);

        assertSame(this.result, this.scriptService.importInstances("XWiki.partner", "bundle", CSV, "token"));
    }

    @Test
    void importNeedsAValidFormToken() throws Exception
    {
        assertNull(this.scriptService.importInstances("XWiki.partner", "bundle", CSV, "forged"));

        assertEquals("invalidToken", this.scriptService.getLastError().getCode());
        verify(this.importer, never()).importInstances(any(), any(), any(), anyBoolean());
    }

    @Test
    void importNeedsEditRightsOnTheApiSpace() throws Exception
    {
        when(this.authorization.hasAccess(Right.EDIT, API_SPACE)).thenReturn(false);

        assertNull(this.scriptService.checkImport("XWiki.partner", "bundle", CSV));

        assertEquals(403, this.scriptService.getLastError().getStatus());
        assertEquals("notAllowed", this.scriptService.getLastError().getCode());
        verify(this.importer, never()).importInstances(any(), any(), any(), anyBoolean());
    }

    @Test
    void importAndReportNeedATrustedScriptAuthor() throws Exception
    {
        // The current user can edit License.API, but the calling script isn't written by a user with
        // programming rights.
        when(this.authorization.hasAccess(Right.PROGRAM)).thenReturn(false);

        assertNull(this.scriptService.importInstances("XWiki.partner", "bundle", CSV, "token"));
        assertEquals(403, this.scriptService.getLastError().getStatus());
        assertEquals("scriptNotAllowed", this.scriptService.getLastError().getCode());
        assertNull(this.scriptService.checkImport("XWiki.partner", "bundle", CSV));
        assertNull(this.scriptService.getReportCsv(FROM, TO));
        assertEquals("scriptNotAllowed", this.scriptService.getLastError().getCode());

        verify(this.importer, never()).importInstances(any(), any(), any(), anyBoolean());
        verify(this.usageReport, never()).getReport(any(), any(), any());
    }

    @Test
    void ownerMethodsNeedATrustedScriptAuthor() throws Exception
    {
        when(this.authorization.hasAccess(Right.PROGRAM)).thenReturn(false);

        assertNull(this.scriptService.getPolicy());
        assertEquals("scriptNotAllowed", this.scriptService.getLastError().getCode());
        assertNull(this.scriptService.getInstance("id"));
        assertNull(this.scriptService.getRenewalDefaults("id"));
        assertNull(this.scriptService.getLicenseFile("license"));
        assertNull(this.scriptService.issue(Map.of("product", "bundle"), "token"));
        assertEquals(403, this.scriptService.getLastError().getStatus());
        assertEquals("scriptNotAllowed", this.scriptService.getLastError().getCode());

        verify(this.ownerLicenses, never()).getPolicy();
        verify(this.ownerLicenses, never()).getInstance(any());
        verify(this.ownerLicenses, never()).getRenewalDefaults(any());
        verify(this.ownerLicenses, never()).getLicenseFile(any());
        verify(this.ownerLicenses, never()).issue(any());
    }

    @Test
    void importErrors() throws Exception
    {
        assertNull(this.scriptService.checkImport(" ", "bundle", CSV));
        assertEquals("invalidRequest", this.scriptService.getLastError().getCode());

        IssuingException error = new IssuingException(400, "noPolicy", "No policy");
        when(this.importer.importInstances(eq(ACCOUNT), any(), any(), anyBoolean())).thenThrow(error);
        assertNull(this.scriptService.checkImport("XWiki.partner", "bundle", CSV));
        assertSame(error, this.scriptService.getLastError());
    }

    @Test
    void getReport() throws Exception
    {
        List<AccountUsage> report = List.of(mock(AccountUsage.class));
        when(this.usageReport.getReport(eq(FROM), eq(TO), any(Date.class))).thenReturn(report);
        when(this.usageReport.toCsv(report)).thenReturn("csv");

        assertSame(report, this.scriptService.getReport(FROM, TO));
        assertEquals("csv", this.scriptService.getReportCsv(FROM, TO));
    }

    @Test
    void getReportErrors() throws Exception
    {
        IssuingException error = new IssuingException(500, "internalError", "Failed");
        when(this.usageReport.getReport(eq(FROM), eq(TO), any(Date.class))).thenThrow(error);
        assertNull(this.scriptService.getReport(FROM, TO));
        assertSame(error, this.scriptService.getLastError());

        when(this.authorization.hasAccess(Right.EDIT, API_SPACE)).thenReturn(false);
        assertNull(this.scriptService.getReportCsv(FROM, TO));
        assertEquals("notAllowed", this.scriptService.getLastError().getCode());
        verify(this.usageReport, never()).toCsv(any());
    }

    @Test
    void ownerReads() throws Exception
    {
        PolicyView policy = new PolicyView();
        InstanceLicenses instance = new InstanceLicenses();
        byte[] file = { 1, 2 };
        when(this.ownerLicenses.getPolicy()).thenReturn(policy);
        when(this.ownerLicenses.getInstance("id")).thenReturn(instance);
        when(this.ownerLicenses.getLicenseFile("license")).thenReturn(file);
        RenewalDefaults renewalDefaults = RenewalDefaults.of(null, Policy.builder(null).build());
        when(this.ownerLicenses.getRenewalDefaults("id")).thenReturn(renewalDefaults);

        assertSame(policy, this.scriptService.getPolicy());
        assertSame(instance, this.scriptService.getInstance("id"));
        assertSame(file, this.scriptService.getLicenseFile("license"));
        assertSame(renewalDefaults, this.scriptService.getRenewalDefaults("id"));
        assertNull(this.scriptService.getLastError());
    }

    @Test
    void ownerErrors() throws Exception
    {
        IssuingException error = new IssuingException(403, "noPolicy", "No policy");
        when(this.ownerLicenses.getPolicy()).thenThrow(error);
        when(this.ownerLicenses.getInstance("id")).thenReturn(new InstanceLicenses());

        assertNull(this.scriptService.getPolicy());
        assertSame(error, this.scriptService.getLastError());

        // A successful call clears the error of the previous one.
        this.scriptService.getInstance("id");
        assertNull(this.scriptService.getLastError());
    }

    @Test
    void issue() throws Exception
    {
        IssueResponse response = new IssueResponse();
        Map<String, Object> fields = Map.of("product", "bundle");
        when(this.ownerLicenses.issue(fields)).thenReturn(response);

        assertSame(response, this.scriptService.issue(fields, "token"));
    }

    @Test
    void issueNeedsAValidFormToken() throws Exception
    {
        assertNull(this.scriptService.issue(Map.of(), "forged"));

        assertEquals(403, this.scriptService.getLastError().getStatus());
        assertEquals("invalidToken", this.scriptService.getLastError().getCode());
        verify(this.ownerLicenses, never()).issue(any());
    }
}
