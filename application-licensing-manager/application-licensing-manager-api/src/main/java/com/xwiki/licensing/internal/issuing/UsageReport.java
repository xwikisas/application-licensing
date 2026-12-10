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

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.DocumentReferenceResolver;
import org.xwiki.model.reference.EntityReferenceSerializer;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.query.Query;
import org.xwiki.query.QueryException;
import org.xwiki.query.QueryManager;

import com.xpn.xwiki.XWikiException;
import com.xwiki.licensing.internal.issuing.model.PolicyClassInitializer;
import com.xwiki.licensing.manager.IssuingException;

/**
 * Builds the usage report of the License Issuing API (spec 6), from which XWiki SAS bills the accounts: per account,
 * its active production and test instances and the licenses issued over a period. The instances are the instance
 * records (created through the API or imported), and their usage is counted from their generated licenses, including
 * the licenses Sales generated for the imported instances.
 *
 * @version $Id$
 * @since 1.34
 */
@Component(roles = UsageReport.class)
@Singleton
public class UsageReport
{
    private static final String POLICY_ACCOUNTS_QUERY = "select distinct policy." + PolicyClassInitializer.ACCOUNT
        + " from Document doc, doc.object(" + PolicyClassInitializer.CLASS_NAME + ") policy";

    private static final String CSV_HEADER = "account,policyEnabled,instanceId,environment,domain,products,origin,"
        + "active,activeUntil,users,licensesIssued";

    private static final char QUOTE = '"';

    @Inject
    private Logger logger;

    @Inject
    private ApiConfiguration configuration;

    @Inject
    private InstanceRecordStore instanceRecordStore;

    @Inject
    private LicenseRecordStore licenseRecordStore;

    @Inject
    private QueryManager queryManager;

    @Inject
    private DocumentReferenceResolver<String> documentReferenceResolver;

    @Inject
    @Named("compactwiki")
    private EntityReferenceSerializer<String> compactSerializer;

    /**
     * @param from the start of the period, included
     * @param to the end of the period, excluded
     * @param now the current date, which decides which instances are active
     * @return the usage of each account that has a policy or instances, ordered by account
     * @throws IssuingException if the records can't be read
     */
    public List<AccountUsage> getReport(Date from, Date to, Date now) throws IssuingException
    {
        try {
            WikiReference mainWiki = this.configuration.getMainWiki();
            Map<DocumentReference, List<InstanceRecord>> accounts = new TreeMap<>();
            for (Object value : this.queryManager.createQuery(POLICY_ACCOUNTS_QUERY, Query.XWQL)
                .setWiki(mainWiki.getName()).execute()) {
                if (StringUtils.isNotBlank((String) value)) {
                    accounts.put(this.documentReferenceResolver.resolve((String) value, mainWiki), new ArrayList<>());
                }
            }
            for (InstanceRecord instance : this.instanceRecordStore.getAllInstances()) {
                if (instance.getAccount() == null) {
                    this.logger.warn("The instance record [{}] has no account.", instance.getInstanceId());
                } else {
                    accounts.computeIfAbsent(instance.getAccount(), key -> new ArrayList<>()).add(instance);
                }
            }

            List<AccountUsage> report = new ArrayList<>();
            for (Map.Entry<DocumentReference, List<InstanceRecord>> account : accounts.entrySet()) {
                Policy policy = this.configuration.getPolicy(account.getKey()).orElse(null);
                // A policy page naming another account than its page name is ignored, as by the API.
                if (policy != null || !account.getValue().isEmpty()) {
                    report.add(getAccountUsage(account.getKey(), policy, account.getValue(), from, to, now));
                }
            }
            return report;
        } catch (XWikiException | QueryException e) {
            throw IssuingErrors.internal("Failed to build the usage report.", e);
        }
    }

    private AccountUsage getAccountUsage(DocumentReference account, Policy policy, List<InstanceRecord> instances,
        Date from, Date to, Date now) throws XWikiException, QueryException
    {
        long unlimited = policy != null ? VolumeLimits.getUnlimitedWeight(policy) : 0;
        List<InstanceUsage> instanceUsages = new ArrayList<>();
        VolumeUsage usage = new VolumeUsage();
        for (InstanceRecord instance : instances) {
            InstanceUsage instanceUsage = new InstanceUsage(instance,
                this.licenseRecordStore.getGenerated(instance), from, to, now, unlimited);
            instanceUsages.add(instanceUsage);
            if (instanceUsage.isActive() && instance.getEnvironment() != null) {
                usage.add(instance.getInstanceId(), instance.getEnvironment(), instanceUsage.getUsers());
            }
        }
        return new AccountUsage(account, this.compactSerializer.serialize(account, this.configuration.getMainWiki()),
            policy, instanceUsages, usage);
    }

    /**
     * @param report a usage report
     * @return the report as CSV, one line per instance, for billing; the products of an instance are separated by
     *     spaces
     */
    public String toCsv(List<AccountUsage> report)
    {
        StringBuilder csv = new StringBuilder(CSV_HEADER).append('\n');
        for (AccountUsage account : report) {
            for (InstanceUsage usage : account.getInstances()) {
                InstanceRecord instance = usage.getInstance();
                appendRow(csv, account.getAccountName(),
                    account.getPolicy() != null ? String.valueOf(account.getPolicy().isEnabled()) : "",
                    instance.getInstanceId(),
                    instance.getEnvironment() != null ? instance.getEnvironment().getValue() : "",
                    instance.getDomain(), String.join(" ", instance.getProducts()),
                    instance.getOrigin() != null ? instance.getOrigin().name().toLowerCase(Locale.ROOT) : "",
                    String.valueOf(usage.isActive()), format(usage.getActiveUntil()),
                    String.valueOf(usage.getUsers()), String.valueOf(usage.getIssuedLicenses().size()));
            }
        }
        return csv.toString();
    }

    private static void appendRow(StringBuilder csv, String... values)
    {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                csv.append(',');
            }
            csv.append(escape(values[i]));
        }
        csv.append('\n');
    }

    /**
     * Quotes a CSV value when needed, and neutralizes the values that a spreadsheet would run as a formula (the
     * domain is sent by the client). The values holding a semicolon or a tab are quoted too, since a spreadsheet may
     * use them as separator (depending on the locale), which would start a new cell inside the value.
     */
    static String escape(String value)
    {
        String escaped = StringUtils.defaultString(value);
        if (StringUtils.startsWithAny(escaped, "=", "+", "-", "@", "\t", "\r")) {
            escaped = "'" + escaped;
        }
        if (StringUtils.containsAny(escaped, ',', QUOTE, '\n', '\r', ';', '\t')) {
            escaped = QUOTE + escaped.replace("\"", "\"\"") + QUOTE;
        }
        return escaped;
    }

    private static String format(Date date)
    {
        return date != null ? DateTimeFormatter.ISO_INSTANT.format(date.toInstant()) : "";
    }
}
