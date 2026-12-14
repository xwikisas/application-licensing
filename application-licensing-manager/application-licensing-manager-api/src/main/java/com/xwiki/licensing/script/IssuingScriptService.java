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

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;

import org.apache.commons.lang3.StringUtils;
import org.xwiki.component.annotation.Component;
import org.xwiki.context.Execution;
import org.xwiki.csrf.CSRFToken;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.DocumentReferenceResolver;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.script.service.ScriptService;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.stability.Unstable;

import com.xwiki.licensing.internal.issuing.AccountUsage;
import com.xwiki.licensing.internal.issuing.ApiConfiguration;
import com.xwiki.licensing.internal.issuing.ImportResult;
import com.xwiki.licensing.internal.issuing.InstanceImporter;
import com.xwiki.licensing.internal.issuing.IssuingErrors;
import com.xwiki.licensing.internal.issuing.OwnerLicenses;
import com.xwiki.licensing.internal.issuing.RenewalDefaults;
import com.xwiki.licensing.internal.issuing.UsageReport;
import com.xwiki.licensing.manager.IssuingException;
import com.xwiki.licensing.manager.rest.model.InstanceLicenses;
import com.xwiki.licensing.manager.rest.model.IssueResponse;
import com.xwiki.licensing.manager.rest.model.PolicyView;

/**
 * Script service of the License Issuing API store pages ({@code License.API.*}), reached as
 * {@code $services.licensing.manager.issuing}. The import and the usage report need edit rights on the
 * {@code License.API} space of the main wiki, where the instance records, the import and the report are.
 * The account owner methods ({@link #getPolicy()}, {@link #getInstance(String)}, {@link #getLicenseFile(String)},
 * {@link #issue(Map, String)}) act for the current user, within the current user's policy, as the REST API does.
 * All the methods need the calling script to be written by a user with programming rights (the {@code License.API.*}
 * pages are). Errors are not thrown: the methods return {@code null} and the error is available from
 * {@link #getLastError()}.
 * Some results are internal classes, meant for the {@code License.API.*} pages only.
 *
 * @version $Id$
 * @since 1.34
 */
@Component
@Named(IssuingScriptService.ROLE_HINT)
@Singleton
@Unstable
public class IssuingScriptService implements ScriptService
{
    /**
     * The hint of this script service.
     */
    public static final String ROLE_HINT = "licensing.manager.issuing";

    private static final String ERROR_KEY = "scriptservice." + ROLE_HINT + ".error";

    /**
     * The parent space of the License Issuing API pages.
     */
    private static final String LICENSE_SPACE = "License";

    /**
     * The space of the License Issuing API pages, whose edit right gives access to the import and the usage report.
     */
    private static final String API_SPACE = "API";

    @Inject
    private Execution execution;

    @Inject
    private ContextualAuthorizationManager authorization;

    @Inject
    private CSRFToken csrfToken;

    @Inject
    private DocumentReferenceResolver<String> documentReferenceResolver;

    @Inject
    private ApiConfiguration configuration;

    @Inject
    private InstanceImporter importer;

    @Inject
    private UsageReport usageReport;

    @Inject
    private OwnerLicenses ownerLicenses;

    /**
     * Checks a list of instances to import, without writing anything (dry run).
     *
     * @param account the account the instances are imported for, relative to the main wiki
     * @param productId the product the instances are licensed for, or empty to record for each instance the products
     *     of the account's policy that its licenses cover
     * @param csv one {@code instanceId,environment[,domain]} per line
     * @return the outcome of each line, or {@code null} if the import can't run (see {@link #getLastError()})
     */
    public ImportResult checkImport(String account, String productId, String csv)
    {
        return importInstances(account, productId, csv, true);
    }

    /**
     * Imports a list of instances: creates the instance records of the lines that pass the checks.
     *
     * @param account the account the instances are imported for, relative to the main wiki
     * @param productId the product the instances are licensed for, or empty to record for each instance the products
     *     of the account's policy that its licenses cover
     * @param csv one {@code instanceId,environment[,domain]} per line
     * @param formToken the CSRF token of the form
     * @return the outcome of each line, or {@code null} if the import can't run (see {@link #getLastError()})
     */
    public ImportResult importInstances(String account, String productId, String csv, String formToken)
    {
        if (!this.csrfToken.isTokenValid(formToken)) {
            setError(invalidToken());
            return null;
        }
        return importInstances(account, productId, csv, false);
    }

    /**
     * @param from the start of the period, included
     * @param to the end of the period, excluded
     * @return the usage of each account, or {@code null} on error (see {@link #getLastError()})
     */
    public List<AccountUsage> getReport(Date from, Date to)
    {
        try {
            checkApiEditor();
            return this.usageReport.getReport(from, to, new Date());
        } catch (IssuingException e) {
            setError(e);
            return null;
        }
    }

    /**
     * @param from the start of the period, included
     * @param to the end of the period, excluded
     * @return the usage report as CSV, one line per instance, or {@code null} on error (see {@link #getLastError()})
     */
    public String getReportCsv(Date from, Date to)
    {
        List<AccountUsage> report = getReport(from, to);
        return report != null ? this.usageReport.toCsv(report) : null;
    }

    /**
     * @return the policy of the current user and its usage, or {@code null} if the current user has no enabled policy
     *     (see {@link #getLastError()})
     */
    public PolicyView getPolicy()
    {
        return call(this.ownerLicenses::getPolicy);
    }

    /**
     * @param instanceId an instance id
     * @return the instance and all its licenses, with their keys, or {@code null} if the instance doesn't belong to the
     *     current user (see {@link #getLastError()})
     */
    public InstanceLicenses getInstance(String instanceId)
    {
        return call(() -> this.ownerLicenses.getInstance(instanceId));
    }

    /**
     * @param instanceId an instance id
     * @return the values the renewal form starts with, taken from the latest license of the instance, or {@code null}
     *     if the instance doesn't belong to the current user (see {@link #getLastError()})
     */
    public RenewalDefaults getRenewalDefaults(String instanceId)
    {
        return call(() -> this.ownerLicenses.getRenewalDefaults(instanceId));
    }

    /**
     * @param licenseId a license id
     * @return the signed license file, or {@code null} if the license doesn't belong to one of the current user's
     *     instances (see {@link #getLastError()})
     */
    public byte[] getLicenseFile(String licenseId)
    {
        return call(() -> this.ownerLicenses.getLicenseFile(licenseId));
    }

    /**
     * Issues or renews licenses for the current user, within the current user's policy.
     *
     * @param fields the fields of the request, named as in the REST API ({@code licensee} is a map with
     *     {@code firstName}, {@code lastName} and {@code email}); the blank values are left out
     * @param formToken the CSRF token of the form
     * @return the issued licenses, or {@code null} if they can't be issued (see {@link #getLastError()})
     */
    public IssueResponse issue(Map<String, Object> fields, String formToken)
    {
        return call(() -> {
            if (!this.csrfToken.isTokenValid(formToken)) {
                throw invalidToken();
            }
            return this.ownerLicenses.issue(fields);
        });
    }

    /**
     * @return the error of the last call of this script service in the current request, or {@code null}
     */
    public IssuingException getLastError()
    {
        return (IssuingException) this.execution.getContext().getProperty(ERROR_KEY);
    }

    private ImportResult importInstances(String account, String productId, String csv, boolean dryRun)
    {
        try {
            checkApiEditor();
            if (StringUtils.isBlank(account)) {
                throw IssuingErrors.badRequest(IssuingErrors.INVALID_REQUEST, "The account is required.");
            }
            DocumentReference accountReference =
                this.documentReferenceResolver.resolve(account, this.configuration.getMainWiki());
            return this.importer.importInstances(accountReference, productId, csv, dryRun);
        } catch (IssuingException e) {
            setError(e);
            return null;
        }
    }

    /**
     * The import and the report are for the people who manage the partners' instances, so they need edit rights on
     * {@code License.API}, where the instance records are: neither admin rights nor rights on the rest of the
     * {@code License} space, which holds the signing configuration.
     */
    private void checkApiEditor() throws IssuingException
    {
        this.execution.getContext().removeProperty(ERROR_KEY);
        checkScriptAuthor();
        SpaceReference apiSpace =
            new SpaceReference(API_SPACE, new SpaceReference(LICENSE_SPACE, this.configuration.getMainWiki()));
        if (!this.authorization.hasAccess(Right.EDIT, apiSpace)) {
            throw IssuingErrors.forbidden("notAllowed",
                "Only users who can edit the License.API space of the main wiki can import instances and see the "
                    + "usage report.");
        }
    }

    /**
     * The methods act for the current user (and the import and the report need the current user to be able to edit
     * the {@code License.API} space), so the script calling them must be trusted too: otherwise any script would act
     * for whoever views its page, with the viewer's form token. The current user's checks don't replace this one.
     */
    private void checkScriptAuthor() throws IssuingException
    {
        if (!this.authorization.hasAccess(Right.PROGRAM)) {
            throw IssuingErrors.forbidden("scriptNotAllowed",
                "Only scripts written by a user with programming rights can call the License Issuing API.");
        }
    }

    private <T> T call(OwnerCall<T> call)
    {
        this.execution.getContext().removeProperty(ERROR_KEY);
        try {
            checkScriptAuthor();
            return call.call();
        } catch (IssuingException e) {
            setError(e);
            return null;
        }
    }

    private static IssuingException invalidToken()
    {
        return IssuingErrors.forbidden("invalidToken", "The form token is invalid.");
    }

    private void setError(IssuingException error)
    {
        this.execution.getContext().setProperty(ERROR_KEY, error);
    }

    @FunctionalInterface
    private interface OwnerCall<T>
    {
        T call() throws IssuingException;
    }
}
