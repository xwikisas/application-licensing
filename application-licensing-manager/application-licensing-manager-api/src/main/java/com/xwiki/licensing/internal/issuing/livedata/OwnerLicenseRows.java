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
package com.xwiki.licensing.internal.issuing.livedata;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.inject.Inject;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.xwiki.component.annotation.Component;
import org.xwiki.localization.ContextualLocalizationManager;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.xml.XMLUtils;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xwiki.licensing.internal.issuing.ApiConfiguration;
import com.xwiki.licensing.manager.rest.model.InstanceLicenses;
import com.xwiki.licensing.manager.rest.model.LicenseKey;

import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.ACTIONS;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.DOMAIN;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.ENVIRONMENT;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.EXPIRATION_DATE;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.FEATURE_ID;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.INSTANCE_ID;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.ISSUE_DATE;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.LICENSE_ID;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.MAX_USER_COUNT;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.PRODUCTS;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.STATUS;
import static com.xwiki.licensing.internal.issuing.livedata.OwnerLicensesLiveDataSource.TYPE;

/**
 * Turns the licenses of the account's instances into the rows of the {@link OwnerLicensesLiveDataSource}: one row per
 * license, with the raw values (for sorting) and the displayed values.
 *
 * @version $Id$
 * @since 1.34
 */
@Component(roles = OwnerLicenseRows.class)
@Singleton
public class OwnerLicenseRows
{
    /**
     * The page of the account owner, which serves the downloads and the renewal form.
     */
    private static final List<String> OWNER_PAGE_SPACES = List.of("License", "API");

    private static final String OWNER_PAGE_NAME = "WebHome";

    private static final String BUTTON = "<a class=\"btn btn-default btn-xs\" href=\"%s\">%s</a>";

    @Inject
    private Provider<XWikiContext> contextProvider;

    @Inject
    private ContextualLocalizationManager l10n;

    @Inject
    private ApiConfiguration configuration;

    /**
     * A license row.
     */
    public static final class Row
    {
        private final Map<String, Comparable<?>> values = new LinkedHashMap<>();

        private final Map<String, Object> entry = new LinkedHashMap<>();

        /**
         * @param property a property
         * @return the raw value, used for sorting and for the exact matches, or {@code null}
         */
        public Comparable<?> getValue(String property)
        {
            return this.values.get(property);
        }

        /**
         * @return the Live Data entry: the displayed values
         */
        public Map<String, Object> getEntry()
        {
            return this.entry;
        }

        private void put(String property, Comparable<?> value, Object displayed)
        {
            if (value != null) {
                this.values.put(property, value);
            }
            this.entry.put(property, displayed);
        }

        private void put(String property, String value)
        {
            put(property, value, value);
        }
    }

    /**
     * @param instances the account's instances and their licenses
     * @param now the current date, to tell the active licenses from the expired ones
     * @return one row per license
     */
    public List<Row> getRows(List<InstanceLicenses> instances, Date now)
    {
        XWikiContext xcontext = this.contextProvider.get();
        DocumentReference ownerPage =
            new DocumentReference(this.configuration.getMainWiki().getName(), OWNER_PAGE_SPACES, OWNER_PAGE_NAME);
        List<Row> rows = new ArrayList<>();
        for (InstanceLicenses instance : instances) {
            for (LicenseKey license : instance.getLicenses()) {
                Row row = new Row();
                row.put(LICENSE_ID, license.getLicenseId());
                row.put(INSTANCE_ID, instance.getInstanceId());
                row.put(ENVIRONMENT, instance.getEnvironment());
                row.put(PRODUCTS, String.join(", ", instance.getProducts()));
                row.put(DOMAIN, instance.getDomain());
                row.put(FEATURE_ID, license.getFeatureId());
                row.put(TYPE, license.getType());
                putUserCount(row, license.getMaxUserCount());
                Date issueDate = parse(license.getIssueDate());
                Date expirationDate = parse(license.getExpirationDate());
                row.put(ISSUE_DATE, issueDate, format(issueDate, xcontext));
                row.put(EXPIRATION_DATE, expirationDate, format(expirationDate, xcontext));
                String status = expirationDate != null && expirationDate.after(now)
                    ? OwnerLicensesLiveDataProperties.ACTIVE : OwnerLicensesLiveDataProperties.EXPIRED;
                row.put(STATUS, status, this.l10n.getTranslationPlain("licensing.api.owner.status." + status));
                row.entry.put(ACTIONS, getActions(ownerPage, instance.getInstanceId(), license.getLicenseId(),
                    xcontext));
                rows.add(row);
            }
        }
        return rows;
    }

    private void putUserCount(Row row, Long maxUserCount)
    {
        if (maxUserCount == null || maxUserCount < 0 || maxUserCount == Long.MAX_VALUE) {
            row.put(MAX_USER_COUNT, Long.MAX_VALUE, this.l10n.getTranslationPlain("licensing.api.owner.unlimited"));
        } else {
            row.put(MAX_USER_COUNT, maxUserCount, String.valueOf(maxUserCount));
        }
    }

    private String getActions(DocumentReference ownerPage, String instanceId, String licenseId,
        XWikiContext xcontext)
    {
        XWiki xwiki = xcontext.getWiki();
        String download = String.format(BUTTON,
            escape(xwiki.getURL(ownerPage, "get", "action=download&licenseId=" + licenseId, null, xcontext)),
            escape(this.l10n.getTranslationPlain("licensing.api.owner.download")));
        String copyKeys = String.format(
            "<button type=\"button\" class=\"btn btn-default btn-xs licensing-copy-keys\" data-instance-id=\"%s\">"
                + "%s</button>",
            escape(instanceId), escape(this.l10n.getTranslationPlain("licensing.api.owner.copyKeys")));
        String renew = String.format(BUTTON,
            escape(xwiki.getURL(ownerPage, "view", "renew=" + instanceId, "licensing-issue", xcontext)),
            escape(this.l10n.getTranslationPlain("licensing.api.owner.renew")));
        return String.join(" ", download, copyKeys, renew);
    }

    private static String escape(String value)
    {
        return XMLUtils.escape(Objects.toString(value, ""));
    }

    private static Date parse(String date)
    {
        return date != null ? Date.from(Instant.parse(date)) : null;
    }

    private static String format(Date date, XWikiContext xcontext)
    {
        return date != null ? xcontext.getWiki().formatDate(date, null, xcontext) : "";
    }
}
